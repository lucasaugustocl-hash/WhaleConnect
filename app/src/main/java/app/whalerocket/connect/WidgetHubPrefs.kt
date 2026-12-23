package app.whalerocket.connect

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WidgetItemConfig(
    val widgetId: String,
    /** null = seguir o tema do app */
    val themeId: String? = null,
    val opacity: Int = 88,
    val noBg: Boolean = false,
    val showTemp: Boolean = true,
    val showRam: Boolean = true,
    val showStorage: Boolean = true,
    val showNet: Boolean = true,
    val use24h: Boolean = true,
    val cityName: String = "São Paulo",
    val noteText: String = "Lembrete rápido do dia",
    val shortcutLabels: List<String> = emptyList(),
)

enum class WidgetCategory(val label: String) {
    ALL("Todos"),
    PHONE("Celular"),
    DAILY("Dia a dia"),
    PC("PC"),
}

data class WidgetCatalogEntry(
    val id: String,
    val title: String,
    val sizeLabel: String,
    val description: String,
    val category: WidgetCategory,
    val receiverClassName: String? = null,
    val requiresPc: Boolean = false,
)

object WidgetCatalog {
    val entries: List<WidgetCatalogEntry> = listOf(
        WidgetCatalogEntry("phone_health", "Saúde do Celular", "2×2", "Bateria, temperatura, RAM, espaço livre e rede.", WidgetCategory.PHONE, "PhoneHealthReceiver"),
        WidgetCatalogEntry("phone_battery", "Bateria do Celular", "2×1", "Nível %, barra segmentada, temperatura e saúde.", WidgetCategory.PHONE, "PhoneBatteryReceiver"),
        WidgetCatalogEntry("clock", "Relógio & Data", "2×1", "Hora grande, dia da semana e data completa.", WidgetCategory.DAILY, "ClockReceiver"),
        WidgetCatalogEntry("weather", "Clima Local", "2×2", "Temperatura, condição e cidade configurável.", WidgetCategory.DAILY, "WeatherReceiver"),
        WidgetCatalogEntry("quick_note", "Nota Rápida", "2×2", "Lembrete ou checklist fixado na tela inicial.", WidgetCategory.DAILY, "QuickNoteReceiver"),
        WidgetCatalogEntry("app_shortcuts", "Atalhos de Apps", "4×1", "Abra seus aplicativos favoritos em um toque.", WidgetCategory.DAILY, null),
        WidgetCatalogEntry("monitor", "Monitor PC (4 em 1)", "2×2", "CPU, GPU, RAM e temperaturas do PC.", WidgetCategory.PC, "MonitorReceiver", requiresPc = true),
        WidgetCatalogEntry("cpugpu", "CPU e GPU", "2×1", "Uso e temperatura de processador e vídeo.", WidgetCategory.PC, "CpuGpuReceiver", requiresPc = true),
        WidgetCatalogEntry("ramdisk", "RAM e Disco", "2×1", "Uso de memória e espaço livre dos discos.", WidgetCategory.PC, "RamDiskReceiver", requiresPc = true),
        WidgetCatalogEntry("net", "Rede do PC", "2×1", "Taxas de download e upload em tempo real.", WidgetCategory.PC, "NetReceiver", requiresPc = true),
        WidgetCatalogEntry("uptime", "Tempo Ligado & Bateria", "2×1", "Uptime do Windows e energia do notebook.", WidgetCategory.PC, "UptimeReceiver", requiresPc = true),
        WidgetCatalogEntry("control", "Controle Rápido", "3×2", "Volume, mudo, mídia e bloquear PC.", WidgetCategory.PC, "ControlReceiver", requiresPc = true),
    )

    fun byId(id: String): WidgetCatalogEntry? = entries.firstOrNull { it.id == id }
}

class WidgetHubPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("wr_widget_hub", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun get(widgetId: String): WidgetItemConfig {
        val raw = prefs.getString("cfg_$widgetId", null) ?: return WidgetItemConfig(widgetId = widgetId)
        return try {
            json.decodeFromString<WidgetItemConfig>(raw)
        } catch (_: Exception) {
            WidgetItemConfig(widgetId = widgetId)
        }
    }

    fun save(config: WidgetItemConfig) {
        prefs.edit().putString("cfg_${config.widgetId}", json.encodeToString(config)).apply()
    }

    fun resolvePalette(context: Context, widgetId: String): Triple<WcPalette, Int, Boolean> {
        val cfg = get(widgetId)
        val store = LocalStore(context)
        val pal = cfg.themeId?.let { WcThemes.byId(it) }
            ?: WcThemes.resolve(store.loadThemeChoice(), store.loadPcTheme())
        return Triple(pal, cfg.opacity.coerceIn(MIN_OPACITY, 100), cfg.noBg)
    }
}
