package app.whalerocket.connect

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Cards do painel e a personalização deles (0.3.0). Lógica pura, sem Android, para testar na JVM.
 * Os ids de telemetria seguem os do app do PC (`cpu-card`, `gpu-card`, `ram-card`, `disk-card`,
 * `network-graph`, `sonar-score`); os demais são do celular.
 */
object CardIds {
    const val GAMING = "gaming-card"
    const val CPU = "cpu-card"
    const val GPU = "gpu-card"
    const val RAM = "ram-card"
    const val DISK = "disk-card"
    const val NETWORK = "network-graph"
    const val PROCESSES = "processes-card"
    const val SCORE = "sonar-score"
    const val SESSIONS = "sessions-card"
    const val CLOCK = "clock-hero"
    const val NOTES = "notes-card"
    const val COUNTDOWN = "countdown-card"

    /** Ordem padrão e nome de cada card. Os três últimos rodam só no celular e começam desligados. */
    val all: List<Pair<String, String>> = listOf(
        GAMING to "WR Gaming ao vivo",
        CPU to "Processador (CPU)",
        GPU to "Placa de vídeo (GPU)",
        RAM to "Memória RAM",
        DISK to "Discos",
        NETWORK to "Rede e energia",
        PROCESSES to "Maiores consumidores",
        SCORE to "WR Score",
        SESSIONS to "Sessões de jogo",
        CLOCK to "Relógio",
        NOTES to "Notas",
        COUNTDOWN to "Contagem regressiva",
    )
    val localOnly = setOf(CLOCK, NOTES, COUNTDOWN)

    fun label(id: String): String = all.firstOrNull { it.first == id }?.second ?: id
}

const val MIN_OPACITY = 15
const val MAX_PROFILES = 5

@Serializable
data class CardPref(
    val id: String,
    val enabled: Boolean = true,
    /** Opacidade do fundo do card, de 15 a 100. */
    val opacity: Int = 100,
    /** Sem fundo nem borda: só o conteúdo. */
    val noBackground: Boolean = false,
    /** Versão enxuta (sem gráfico e legenda nos medidores). */
    val compact: Boolean = false,
)

enum class StylePreset(val id: String, val label: String, val opacity: Int) {
    App("app", "Tema do app", 100),
    Minimal("minimal", "Minimal", 55),
    Soft("soft", "Suave", 80),
    ;

    companion object {
        fun byId(id: String?) = values().firstOrNull { it.id == id }
    }
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

@Serializable
data class LayoutConfig(
    val cards: List<CardPref> = defaultCards(),
    val preset: String = StylePreset.App.id,
) {
    fun pref(id: String): CardPref = cards.firstOrNull { it.id == id } ?: CardPref(id)

    fun update(id: String, f: (CardPref) -> CardPref): LayoutConfig =
        copy(cards = cards.map { if (it.id == id) f(it).sanitized() else it })

    /** Sobe (-1) ou desce (+1) o card na ordem. */
    fun move(id: String, delta: Int): LayoutConfig {
        val i = cards.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in cards.indices) return this
        val list = cards.toMutableList()
        list[i] = list[j].also { list[j] = list[i] }
        return copy(cards = list)
    }

    /** Aplica um estilo a todos os cards, sem mexer em ordem nem em quais estão ligados. */
    fun withPreset(p: StylePreset): LayoutConfig =
        copy(preset = p.id, cards = cards.map { it.copy(opacity = p.opacity, noBackground = false) })

    /** Corrige o que veio de fora: ids desconhecidos saem, repetidos saem, faltantes entram no fim. */
    fun normalized(): LayoutConfig {
        val known = CardIds.all.map { it.first }.toSet()
        val seen = HashSet<String>()
        val kept = cards.filter { it.id in known && seen.add(it.id) }.map { it.sanitized() }
        val missing = defaultCards().filter { it.id !in seen }
        return copy(cards = kept + missing, preset = if (StylePreset.byId(preset) != null) preset else StylePreset.App.id)
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): LayoutConfig {
            if (text.isNullOrBlank()) return LayoutConfig()
            return try { json.decodeFromString(serializer(), text).normalized() } catch (_: Exception) { LayoutConfig() }
        }

        /** Como `fromJson`, mas nulo quando o texto não é um layout (para importar sem apagar o atual). */
        fun parseOrNull(text: String?): LayoutConfig? {
            if (text.isNullOrBlank()) return null
            return try { json.decodeFromString(serializer(), text.trim()).normalized() } catch (_: Exception) { null }
        }

        fun defaultCards(): List<CardPref> = CardIds.all.map { (id, _) -> CardPref(id, enabled = id !in CardIds.localOnly) }
    }
}

fun CardPref.sanitized(): CardPref = copy(opacity = opacity.coerceIn(MIN_OPACITY, 100))

/** Layout guardado com nome (até 5). */
@Serializable
data class LayoutProfile(val name: String, val config: LayoutConfig)

fun List<LayoutProfile>.toJson(): String = json.encodeToString(ListSerializer(LayoutProfile.serializer()), this)

fun parseProfiles(text: String?): List<LayoutProfile> {
    if (text.isNullOrBlank()) return emptyList()
    return try {
        json.decodeFromString(ListSerializer(LayoutProfile.serializer()), text)
            .map { LayoutProfile(cleanName(it.name), it.config.normalized()) }
            .filter { it.name.isNotEmpty() }
            .distinctBy { it.name }
            .take(MAX_PROFILES)
    } catch (_: Exception) {
        emptyList()
    }
}

fun cleanName(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").take(24)

/** Salva (ou substitui, se o nome já existe). Devolve a mesma lista se o nome é inválido ou o limite estourou. */
fun List<LayoutProfile>.saved(name: String, config: LayoutConfig): List<LayoutProfile> {
    val n = cleanName(name)
    if (n.isEmpty()) return this
    val exists = any { it.name == n }
    if (!exists && size >= MAX_PROFILES) return this
    return if (exists) map { if (it.name == n) LayoutProfile(n, config) else it } else this + LayoutProfile(n, config)
}

/** Contagem regressiva do card, guardada só no aparelho. */
@Serializable
data class Countdown(val label: String = "", val atMs: Long = 0L) {
    val isSet: Boolean get() = atMs > 0L

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): Countdown {
            if (text.isNullOrBlank()) return Countdown()
            return try { json.decodeFromString(serializer(), text).let { it.copy(label = it.label.take(40)) } } catch (_: Exception) { Countdown() }
        }
    }
}

/** "faltam 3 d 4 h", "faltam 2 h 10 min", "agora" ou "passou há 5 d". */
fun countdownText(atMs: Long, nowMs: Long): String {
    val diff = atMs - nowMs
    val abs = kotlin.math.abs(diff)
    val d = abs / 86_400_000L
    val h = (abs % 86_400_000L) / 3_600_000L
    val m = (abs % 3_600_000L) / 60_000L
    val span = when {
        d > 0 -> "$d d $h h"
        h > 0 -> "$h h $m min"
        else -> "$m min"
    }
    return when {
        abs < 60_000L -> "agora"
        diff > 0 -> "faltam $span"
        else -> "passou há $span"
    }
}
