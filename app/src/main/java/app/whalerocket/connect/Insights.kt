package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.util.Locale

/* ============================================================================
 * Histórico: 1 h detalhada (cada leitura) + 24 h por minuto (média). Só em memória e em arquivo local.
 * ========================================================================== */

enum class Metric(val label: String, val unit: String) {
    CpuUsage("CPU", "%"),
    CpuTemp("Temperatura da CPU", "°C"),
    GpuUsage("GPU", "%"),
    GpuTemp("Temperatura da GPU", "°C"),
    RamUsage("Memória RAM", "%"),
    NetDown("Download", "B/s"),
    NetUp("Upload", "B/s"),
}

enum class HistRange(val label: String, val ms: Long) {
    Hour("Última hora", 3_600_000L),
    Day("Últimas 24 h", 86_400_000L),
}

data class Sample(
    val ts: Long,
    val cpu: Float? = null,
    val cpuTemp: Float? = null,
    val gpu: Float? = null,
    val gpuTemp: Float? = null,
    val ram: Float? = null,
    val rx: Float? = null,
    val tx: Float? = null,
) {
    fun value(m: Metric): Float? = when (m) {
        Metric.CpuUsage -> cpu
        Metric.CpuTemp -> cpuTemp
        Metric.GpuUsage -> gpu
        Metric.GpuTemp -> gpuTemp
        Metric.RamUsage -> ram
        Metric.NetDown -> rx
        Metric.NetUp -> tx
    }

    companion object {
        fun from(s: Snapshot, ts: Long): Sample = Sample(
            ts, s.cpuUsage?.toFloat(), s.cpuTempC?.toFloat(), s.gpuUsage?.toFloat(), s.gpuTempC?.toFloat(),
            s.ramUsage?.toFloat(), s.netRx?.toFloat(), s.netTx?.toFloat(),
        )
    }
}

data class Stats(val min: Float, val avg: Float, val max: Float)

fun statsOf(points: List<Pair<Long, Float>>): Stats? {
    if (points.isEmpty()) return null
    var mn = Float.MAX_VALUE
    var mx = -Float.MAX_VALUE
    var sum = 0.0
    for ((_, v) in points) {
        if (v < mn) mn = v
        if (v > mx) mx = v
        sum += v
    }
    return Stats(mn, (sum / points.size).toFloat(), mx)
}

/** Reduz para no máximo [max] pontos, tirando a média de cada faixa de tempo. */
fun downsample(points: List<Pair<Long, Float>>, max: Int): List<Pair<Long, Float>> {
    if (points.size <= max || max < 2) return points
    val out = ArrayList<Pair<Long, Float>>(max)
    val size = points.size.toDouble() / max
    for (i in 0 until max) {
        val from = (i * size).toInt()
        val to = ((i + 1) * size).toInt().coerceAtMost(points.size).coerceAtLeast(from + 1)
        val slice = points.subList(from, to)
        out.add(slice[slice.size / 2].first to (slice.sumOf { it.second.toDouble() } / slice.size).toFloat())
    }
    return out
}

class History(
    private val fineLimitMs: Long = HistRange.Hour.ms,
    private val coarseLimitMs: Long = HistRange.Day.ms,
) {
    private val fine = ArrayDeque<Sample>()
    private val coarse = ArrayDeque<Sample>()

    private var bucket = -1L
    private var count = 0
    private val sums = DoubleArray(Metric.values().size)
    private val counts = IntArray(Metric.values().size)

    val size: Int get() = fine.size + coarse.size

    @Synchronized
    fun add(s: Sample) {
        fine.addLast(s)
        while (fine.isNotEmpty() && s.ts - fine.first().ts > fineLimitMs) fine.removeFirst()

        val b = s.ts / 60_000L
        if (bucket != -1L && b != bucket) flushBucket()
        bucket = b
        count += 1
        for (m in Metric.values()) {
            s.value(m)?.let { sums[m.ordinal] += it.toDouble(); counts[m.ordinal] += 1 }
        }
    }

    private fun flushBucket() {
        if (count == 0 || bucket == -1L) return
        fun avg(m: Metric): Float? = if (counts[m.ordinal] == 0) null else (sums[m.ordinal] / counts[m.ordinal]).toFloat()
        val ts = bucket * 60_000L + 30_000L
        coarse.addLast(
            Sample(ts, avg(Metric.CpuUsage), avg(Metric.CpuTemp), avg(Metric.GpuUsage), avg(Metric.GpuTemp), avg(Metric.RamUsage), avg(Metric.NetDown), avg(Metric.NetUp)),
        )
        while (coarse.isNotEmpty() && ts - coarse.first().ts > coarseLimitMs) coarse.removeFirst()
        count = 0
        sums.fill(0.0)
        counts.fill(0)
    }

    /** Pontos (instante, valor) da métrica dentro da janela, em ordem de tempo. */
    @Synchronized
    fun series(range: HistRange, metric: Metric, now: Long): List<Pair<Long, Float>> {
        val since = now - range.ms
        val out = ArrayList<Pair<Long, Float>>()
        val firstFine = fine.firstOrNull()?.ts ?: Long.MAX_VALUE
        // Leituras antigas (por minuto) cobrem o que a série detalhada já não tem (ou o que veio do arquivo).
        val coarseLimit = if (range == HistRange.Hour) firstFine else Long.MAX_VALUE
        for (s in coarse) {
            if (s.ts < since || s.ts >= coarseLimit) continue
            s.value(metric)?.let { out.add(s.ts to it) }
        }
        if (range == HistRange.Hour) {
            for (s in fine) if (s.ts >= since) s.value(metric)?.let { out.add(s.ts to it) }
        } else {
            // Nas 24 h, o minuto em andamento e o que ainda não virou média entram pela série detalhada.
            // `ts` da média é o meio do minuto; o minuto inteiro já está contado até 30 s depois.
            val coveredUntil = (coarse.lastOrNull()?.ts ?: Long.MIN_VALUE / 2) + 30_000L
            for (s in fine) if (s.ts >= coveredUntil && s.ts >= since) s.value(metric)?.let { out.add(s.ts to it) }
        }
        return out
    }

    /** Guarda só as médias por minuto (o arquivo fica pequeno). */
    @Synchronized
    fun toJson(): String {
        val arr = buildJsonArray {
            for (s in coarse) {
                add(
                    buildJsonArray {
                        add(JsonPrimitive(s.ts))
                        for (m in Metric.values()) add(s.value(m)?.let { JsonPrimitive(Math.round(it * 10f) / 10f) } ?: JsonNull)
                    },
                )
            }
        }
        return buildJsonObject { put("v", 1); put("coarse", arr) }.toString()
    }

    companion object {
        private val parser = Json { ignoreUnknownKeys = true }

        /** Lê um arquivo salvo. Qualquer problema vira histórico vazio (nunca lança). */
        fun fromJson(text: String?, now: Long): History {
            val h = History()
            if (text.isNullOrBlank()) return h
            try {
                val root = parser.parseToJsonElement(text) as? JsonObject ?: return h
                val rows = root["coarse"] as? JsonArray ?: return h
                for (row in rows) {
                    val r = row as? JsonArray ?: continue
                    val ts = (r.getOrNull(0) as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: continue
                    if (now - ts > HistRange.Day.ms || ts > now + 60_000L) continue
                    fun f(i: Int) = (r.getOrNull(i + 1) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.toFloatOrNull()
                    h.coarse.addLast(Sample(ts, f(0), f(1), f(2), f(3), f(4), f(5), f(6)))
                }
            } catch (_: Exception) {
                return History()
            }
            return h
        }
    }
}

/* ============================================================================
 * Alertas configuráveis no celular
 * ========================================================================== */

data class AlertRule(val on: Boolean, val limit: Int)

data class AlertSettings(
    val enabled: Boolean = true,
    val cpuTemp: AlertRule = AlertRule(true, 90),
    val gpuTemp: AlertRule = AlertRule(true, 85),
    val cpuUsage: AlertRule = AlertRule(false, 95),
    val ramUsage: AlertRule = AlertRule(true, 90),
    val diskUsage: AlertRule = AlertRule(true, 90),
    val gameEnd: Boolean = true,
    /** Também mostra os alertas fixos que o próprio PC envia (temperatura alta). */
    val pcAlerts: Boolean = false,
) {
    fun toJson(): String = buildJsonObject {
        put("enabled", enabled)
        put("gameEnd", gameEnd)
        put("pcAlerts", pcAlerts)
        for ((k, r) in listOf("cpuTemp" to cpuTemp, "gpuTemp" to gpuTemp, "cpuUsage" to cpuUsage, "ramUsage" to ramUsage, "diskUsage" to diskUsage)) {
            put(k, buildJsonObject { put("on", r.on); put("limit", r.limit) })
        }
    }.toString()

    companion object {
        private val parser = Json { ignoreUnknownKeys = true }
        private val limits = mapOf("cpuTemp" to 60..110, "gpuTemp" to 60..110, "cpuUsage" to 50..100, "ramUsage" to 50..100, "diskUsage" to 50..100)

        /** Lê as preferências salvas; valores fora da faixa voltam ao padrão. Nunca lança. */
        fun fromJson(text: String?): AlertSettings {
            val d = AlertSettings()
            if (text.isNullOrBlank()) return d
            return try {
                val o = parser.parseToJsonElement(text) as? JsonObject ?: return d
                fun flag(k: String, def: Boolean) = (o[k] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: def
                fun rule(k: String, def: AlertRule): AlertRule {
                    val r = o[k] as? JsonObject ?: return def
                    val on = (r["on"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: def.on
                    val lim = (r["limit"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.takeIf { it in limits.getValue(k) } ?: def.limit
                    return AlertRule(on, lim)
                }
                AlertSettings(
                    enabled = flag("enabled", d.enabled),
                    cpuTemp = rule("cpuTemp", d.cpuTemp), gpuTemp = rule("gpuTemp", d.gpuTemp),
                    cpuUsage = rule("cpuUsage", d.cpuUsage), ramUsage = rule("ramUsage", d.ramUsage),
                    diskUsage = rule("diskUsage", d.diskUsage),
                    gameEnd = flag("gameEnd", d.gameEnd), pcAlerts = flag("pcAlerts", d.pcAlerts),
                )
            } catch (_: Exception) {
                d
            }
        }
    }
}

/** Decide quais alertas disparar a cada leitura, com intervalo mínimo entre alertas iguais. */
class AlertEngine(private val cooldownMs: Long = 300_000L, private val sustained: Int = 5) {
    private val last = HashMap<String, Long>()
    private val streak = HashMap<String, Int>()

    fun reset() {
        last.clear()
        streak.clear()
    }

    private fun check(key: String, hit: Boolean, now: Long, need: Int): Boolean {
        val n = if (hit) (streak[key] ?: 0) + 1 else 0
        streak[key] = n
        if (!hit || n < need) return false
        val prev = last[key]
        if (prev != null && now - prev < cooldownMs) return false
        last[key] = now
        return true
    }

    fun evaluate(s: Snapshot, st: AlertSettings, now: Long): List<String> {
        if (!st.enabled) return emptyList()
        val out = ArrayList<String>()
        fun pct(v: Double) = String.format(Locale("pt", "BR"), "%.0f", v)
        if (st.cpuTemp.on) {
            val v = s.cpuTempC
            if (check("cpuTemp", v != null && v >= st.cpuTemp.limit, now, 1)) out.add("O processador está a ${pct(v!!)} °C (limite ${st.cpuTemp.limit} °C).")
        }
        if (st.gpuTemp.on) {
            val v = s.gpuTempC
            if (check("gpuTemp", v != null && v >= st.gpuTemp.limit, now, 1)) out.add("A placa de vídeo está a ${pct(v!!)} °C (limite ${st.gpuTemp.limit} °C).")
        }
        if (st.cpuUsage.on) {
            val v = s.cpuUsage
            if (check("cpuUsage", v != null && v >= st.cpuUsage.limit, now, sustained)) out.add("O processador está com ${pct(v!!)}% de uso há alguns segundos.")
        }
        if (st.ramUsage.on) {
            val v = s.ramUsage
            if (check("ramUsage", v != null && v >= st.ramUsage.limit, now, sustained)) out.add("A memória RAM está com ${pct(v!!)}% de uso.")
        }
        if (st.diskUsage.on) {
            val full = s.disks.filter { (it.usage ?: 0.0) >= st.diskUsage.limit }.maxByOrNull { it.usage ?: 0.0 }
            if (check("diskUsage", full != null, now, 1)) out.add("O disco ${full!!.mount} está ${pct(full.usage ?: 0.0)}% cheio.")
        }
        return out
    }
}

/* ============================================================================
 * Sessões de jogo
 * ========================================================================== */

data class GameSummary(
    val game: String,
    val startedAt: Long,
    val endedAt: Long,
    val avgFps: Double?,
    val low1: Double?,
    val peakCpuTempC: Double?,
    val peakGpuTempC: Double?,
) {
    val durationMs: Long get() = (endedAt - startedAt).coerceAtLeast(0)
}

/** Acompanha o bloco `gaming` e devolve o resumo quando o jogo termina. */
class SessionTracker {
    private var game: String? = null
    private var startedAt = 0L
    private var avgFps: Double? = null
    private var low1: Double? = null
    private var peakCpu: Double? = null
    private var peakGpu: Double? = null

    private fun maxOf(a: Double?, b: Double?): Double? = if (a == null) b else if (b == null) a else kotlin.math.max(a, b)

    fun observe(g: GamingInfo?, now: Long): GameSummary? {
        if (g != null) {
            if (game == null) {
                game = g.game
                startedAt = g.startedAt?.takeIf { it > 0 } ?: now
                peakCpu = null
                peakGpu = null
            }
            if ((g.avgFps ?: 0.0) > 0) avgFps = g.avgFps
            if ((g.low1 ?: 0.0) > 0) low1 = g.low1
            peakCpu = maxOf(peakCpu, g.peakCpuTempC)
            peakGpu = maxOf(peakGpu, g.peakGpuTempC)
            return null
        }
        val name = game ?: return null
        val summary = GameSummary(name, startedAt, now, avgFps, low1, peakCpu, peakGpu)
        game = null
        avgFps = null
        low1 = null
        peakCpu = null
        peakGpu = null
        return summary
    }

    val active: Boolean get() = game != null
}

fun List<GameSummary>.toJson(): String = buildJsonArray {
    for (s in this@toJson) {
        add(
            buildJsonObject {
                put("game", s.game); put("startedAt", s.startedAt); put("endedAt", s.endedAt)
                s.avgFps?.let { put("avgFps", it) }
                s.low1?.let { put("low1", it) }
                s.peakCpuTempC?.let { put("peakCpu", it) }
                s.peakGpuTempC?.let { put("peakGpu", it) }
            },
        )
    }
}.toString()

fun parseSessions(text: String?): List<GameSummary> {
    if (text.isNullOrBlank()) return emptyList()
    return try {
        val arr = Json.parseToJsonElement(text) as? JsonArray ?: return emptyList()
        arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            GameSummary(
                o.str("game") ?: return@mapNotNull null,
                o.lng("startedAt") ?: return@mapNotNull null,
                o.lng("endedAt") ?: return@mapNotNull null,
                o.dbl("avgFps"), o.dbl("low1"), o.dbl("peakCpu"), o.dbl("peakGpu"),
            )
        }.takeLast(10)
    } catch (_: Exception) {
        emptyList()
    }
}

fun fmtDuration(ms: Long): String {
    val min = ms / 60_000
    val h = min / 60
    return if (h > 0) "${h} h ${min % 60} min" else "${maxOf(min, 0L)} min"
}
