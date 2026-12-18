package app.whalerocket.connect

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

/** Depois deste tempo sem leitura nova, os widgets mostram "PC offline" em vez do dado antigo. */
const val WIDGET_STALE_MS = 20_000L

/**
 * Último dado que os widgets da tela inicial mostram. Só números e nomes curtos (nada de processos,
 * jogos ou rede), guardado no aparelho para o widget funcionar com o app fechado.
 */
@Serializable
data class WidgetData(
    val ts: Long = 0L,
    val pcName: String = "",
    val cpu: Double? = null,
    val cpuTempC: Double? = null,
    val hasGpu: Boolean = false,
    val gpu: Double? = null,
    val gpuTempC: Double? = null,
    val ram: Double? = null,
    val ramUsedBytes: Double? = null,
    val ramTotalBytes: Double? = null,
    /** Disco mais cheio (letra e uso em %). */
    val diskMount: String? = null,
    val disk: Double? = null,
    val netRx: Double? = null,
    val netTx: Double? = null,
    val uptime: Long? = null,
    val battery: Double? = null,
    val charging: Boolean? = null,
) {
    fun isStale(now: Long): Boolean = ts <= 0L || now - ts > WIDGET_STALE_MS || now < ts - 5_000L

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun from(s: Snapshot, pcName: String, now: Long): WidgetData {
            val fullest = s.disks.filter { it.usage != null }.maxByOrNull { it.usage!! }
            return WidgetData(
                ts = now, pcName = pcName.take(40),
                cpu = s.cpuUsage, cpuTempC = s.cpuTempC?.takeIf { it > 0 },
                hasGpu = s.hasGpu, gpu = s.gpuUsage, gpuTempC = s.gpuTempC?.takeIf { it > 0 },
                ram = s.ramUsage, ramUsedBytes = s.ramUsedBytes, ramTotalBytes = s.ramTotalBytes,
                diskMount = fullest?.mount, disk = fullest?.usage,
                netRx = s.netRx, netTx = s.netTx, uptime = s.uptime,
                battery = s.batteryPercent, charging = s.batteryCharging,
            )
        }

        fun fromJson(text: String?): WidgetData? {
            if (text.isNullOrBlank()) return null
            return try { json.decodeFromString(serializer(), text) } catch (_: Exception) { null }
        }
    }
}

/** Ajustes dos widgets: valem para todos (opacidade 15–100% e "sem fundo", como nos cards do app). */
@Serializable
data class WidgetSettings(
    val opacity: Int = 100,
    val noBackground: Boolean = false,
    /** Serviço em segundo plano (notificação fixa) para manter os widgets e os alertas atualizados. */
    val keepAlive: Boolean = false,
) {
    fun sanitized() = copy(opacity = opacity.coerceIn(MIN_OPACITY, 100))

    fun toJson(): String = json.encodeToString(serializer(), sanitized())

    companion object {
        fun fromJson(text: String?): WidgetSettings {
            if (text.isNullOrBlank()) return WidgetSettings()
            return try { json.decodeFromString(serializer(), text).sanitized() } catch (_: Exception) { WidgetSettings() }
        }
    }
}

/** Texto curto de tempo ligado para o widget ("2d 4h", "3h 10min"). */
fun widgetUptime(sec: Long?): String = if (sec == null) "—" else fmtUptime(sec)

/**
 * Coordena quem segura a conexão com o PC: o app aberto ou o serviço. Os dois nunca conectam ao mesmo tempo.
 */
object Foreground {
    @Volatile
    var visible: Boolean = false
}
