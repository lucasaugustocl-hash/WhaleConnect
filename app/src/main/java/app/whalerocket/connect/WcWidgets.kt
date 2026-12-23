package app.whalerocket.connect

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.fillMaxHeight
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cores do tema em uso para os widgets (mesma escolha do app; "seguir o PC" usa o último tema recebido). */
private class WPal(val p: WcPalette, opacity: Int, noBg: Boolean) {
    private fun c(v: Long) = Color(((v shr 16) and 0xFF).toInt(), ((v shr 8) and 0xFF).toInt(), (v and 0xFF).toInt())
    val bg = if (noBg) Color.Transparent else c(p.surface).copy(alpha = opacity.coerceIn(MIN_OPACITY, 100) / 100f)
    val text = c(p.text)
    val muted = c(p.muted)
    val accent = c(p.accentUi)
    val accent2 = c(p.accentSecondary)
    val warn = c(p.warn)
    val danger = c(p.danger)
}

private fun pct(v: Double?) = if (v == null) "—" else String.format(Locale("pt", "BR"), "%.0f%%", v)
private fun temp(v: Double?) = if (v == null) "" else "${v.toInt()}°C"

/** Barra de 10 blocos (o widget não tem como desenhar a barra segmentada do app). */
private fun blocks(v: Double?): String {
    val n = ((v ?: 0.0).coerceIn(0.0, 100.0) / 10).let { kotlin.math.round(it).toInt() }
    return "▰".repeat(n) + "▱".repeat(10 - n)
}

private fun levelColor(p: WPal, v: Double?, base: Color) = when {
    v == null -> p.muted
    v >= 88 -> p.danger
    v >= 72 -> p.warn
    else -> base
}

@Composable
private fun Frame(context: Context, p: WPal, data: WidgetData?, now: Long, content: @Composable (WidgetData) -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(20.dp).padding(12.dp)
            .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
    ) {
        if (data == null || data.isStale(now)) {
            Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PC offline", style = TextStyle(color = ColorProvider(p.text), fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text(
                    if (data == null || data.pcName.isBlank()) "Toque para abrir" else data.pcName,
                    style = TextStyle(color = ColorProvider(p.muted), fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        } else {
            content(data)
        }
    }
}

@Composable
private fun Metric(p: WPal, label: String, value: String, extra: String, color: Color, bar: Double? = null) {
    Column {
        Text(label.uppercase(), style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp, fontWeight = FontWeight.Medium))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = TextStyle(color = ColorProvider(p.text), fontSize = 22.sp, fontWeight = FontWeight.Bold))
            if (extra.isNotEmpty()) {
                Spacer(GlanceModifier.padding(start = 6.dp))
                Text(extra, style = TextStyle(color = ColorProvider(color), fontSize = 11.sp, fontWeight = FontWeight.Medium))
            }
        }
        if (bar != null) Text(blocks(bar), style = TextStyle(color = ColorProvider(color), fontSize = 9.sp), maxLines = 1)
    }
}

/** Base comum: lê o dado e os ajustes e monta o conteúdo do widget. */
abstract class WcWidget : GlanceAppWidget() {
    internal abstract val kind: String

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = LocalStore(context)
        val data = store.loadWidgetData()
        val settings = store.loadWidgetSettings()
        val palette = WcThemes.resolve(store.loadThemeChoice(), store.loadPcTheme())
        val p = WPal(palette, settings.opacity, settings.noBackground)
        provideContent {
            Frame(context, p, data, System.currentTimeMillis()) { d -> BodyOf(kind, p, d) }
        }
    }
}

@Composable
private fun BodyOf(kind: String, p: WPal, d: WidgetData) {
    when (kind) {
        "monitor" -> Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth()) {
                Box(GlanceModifier.defaultWeight()) { Metric(p, "CPU", pct(d.cpu), temp(d.cpuTempC), levelColor(p, d.cpu, p.accent2)) }
                Box(GlanceModifier.defaultWeight()) {
                    if (d.hasGpu) Metric(p, "GPU", pct(d.gpu), temp(d.gpuTempC), levelColor(p, d.gpu, p.accent))
                    else Metric(p, "Rede ↓", fmtRate(d.netRx), "", p.accent)
                }
            }
            Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth()) {
                Box(GlanceModifier.defaultWeight()) { Metric(p, "RAM", pct(d.ram), "", levelColor(p, d.ram, p.accent2)) }
                Box(GlanceModifier.defaultWeight()) { Metric(p, "Disco ${d.diskMount ?: ""}".trim(), pct(d.disk), "", levelColor(p, d.disk, p.accent)) }
            }
        }
        "cpugpu" -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.defaultWeight()) { Metric(p, "CPU", pct(d.cpu), temp(d.cpuTempC), levelColor(p, d.cpu, p.accent2), d.cpu) }
            if (d.hasGpu) Box(GlanceModifier.defaultWeight()) { Metric(p, "GPU", pct(d.gpu), temp(d.gpuTempC), levelColor(p, d.gpu, p.accent), d.gpu) }
        }
        "ramdisk" -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.defaultWeight()) {
                Metric(p, "RAM", pct(d.ram), fmtBytes(d.ramUsedBytes), levelColor(p, d.ram, p.accent2), d.ram)
            }
            Box(GlanceModifier.defaultWeight()) {
                Metric(p, "Disco ${d.diskMount ?: ""}".trim(), pct(d.disk), "", levelColor(p, d.disk, p.accent), d.disk)
            }
        }
        "net" -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Metric(p, "Download", fmtRate(d.netRx), "", p.accent)
            Spacer(GlanceModifier.height(6.dp))
            Metric(p, "Upload", fmtRate(d.netTx), "", p.accent2)
        }
        else -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Metric(p, "Ligado há", widgetUptime(d.uptime), "", p.accent2)
            Spacer(GlanceModifier.height(6.dp))
            if (d.battery != null) {
                Metric(p, "Bateria", pct(d.battery), if (d.charging == true) "carregando" else "", levelColor(p, 100 - d.battery, p.accent))
            } else {
                Text(d.pcName, style = TextStyle(color = ColorProvider(p.muted), fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}

class MonitorWidget : WcWidget() {
    override val kind = "monitor"
}
class CpuGpuWidget : WcWidget() {
    override val kind = "cpugpu"
}
class RamDiskWidget : WcWidget() {
    override val kind = "ramdisk"
}
class NetWidget : WcWidget() {
    override val kind = "net"
}
class UptimeWidget : WcWidget() {
    override val kind = "uptime"
}

private val ActionKey = ActionParameters.Key<String>("action")

/** Toque num botão do widget: conecta, manda o pedido e mostra o resultado. */
class QuickActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // Só o que está na lista do widget (ações Básicas); o PC ainda confere o nível.
        val action = QuickActions.firstOrNull { it.action == parameters[ActionKey] }?.action ?: return
        val pcs = SecureStore(context).load()
        val pc = pcs.firstOrNull { it.id == LocalStore(context).loadSelectedPc() } ?: pcs.firstOrNull()
        val message = if (pc == null) {
            "Pareie um PC no app primeiro."
        } else {
            val result = Net.sendOnce(pc, action)
            when {
                result == null -> "Não alcancei o PC."
                result.status == "ok" -> null
                else -> result.msg.ifBlank { "O PC recusou." }
            }
        }
        if (message != null) withContext(Dispatchers.Main) { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
}

@Composable
private fun QuickButton(p: WPal, quick: QuickAction, modifier: GlanceModifier) {
    Box(
        modifier.padding(3.dp),
    ) {
        Box(
            GlanceModifier.fillMaxSize().background(ColorProvider(p.accent.copy(alpha = 0.22f))).cornerRadius(12.dp)
                .clickable(actionRunCallback<QuickActionCallback>(actionParametersOf(ActionKey to quick.action))),
            contentAlignment = Alignment.Center,
        ) {
            Text(quick.label, style = TextStyle(color = ColorProvider(p.text), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

/** Controle rápido: volume, mudo, tocar/pausar e bloquear. */
class ControlWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = LocalStore(context)
        val settings = store.loadWidgetSettings()
        val p = WPal(WcThemes.resolve(store.loadThemeChoice(), store.loadPcTheme()), settings.opacity, settings.noBackground)
        provideContent {
            Column(GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(20.dp).padding(6.dp)) {
                for (row in QuickActions.chunked(3)) {
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (quick in row) QuickButton(p, quick, GlanceModifier.defaultWeight().fillMaxHeight())
                    }
                }
            }
        }
    }
}

class ControlReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ControlWidget() }

/** Widget standalone: Saúde do celular (configuração individual via Hub de Widgets). */
class PhoneHealthWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hub = WidgetHubPrefs(context)
        val cfg = hub.get("phone_health")
        val (pal, opacity, noBg) = hub.resolvePalette(context, "phone_health")
        val p = WPal(pal, opacity, noBg)
        val h = readPhoneHealth(context)
        val pt = Locale("pt", "BR")
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(20.dp).padding(12.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
            ) {
                Text("SAÚDE DO CELULAR", style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text("Bateria", style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp))
                        Text("${h.batteryPct}%", style = TextStyle(color = ColorProvider(p.accent), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    }
                    if (cfg.showTemp) {
                        Column(GlanceModifier.defaultWeight()) {
                            Text("Temp.", style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp))
                            Text(String.format(pt, "%.0f°C", h.batteryTempC), style = TextStyle(color = ColorProvider(if (h.batteryTempC >= 42f) p.danger else p.text), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        }
                    }
                }
                Spacer(GlanceModifier.height(6.dp))
                if (cfg.showRam) {
                    Text("RAM ${String.format(pt, "%.0f%%", h.ramPct)}  ${blocks(h.ramPct.toDouble())}", style = TextStyle(color = ColorProvider(levelColor(p, h.ramPct.toDouble(), p.accent2)), fontSize = 11.sp), maxLines = 1)
                }
                if (cfg.showStorage) {
                    Text("Espaço ${String.format(pt, "%.0f%%", h.storagePct)}  ${fmtBytes(h.storageFreeBytes)} liv.", style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.5.sp), maxLines = 1)
                }
                if (cfg.showNet) {
                    Spacer(GlanceModifier.height(4.dp))
                    Text("${h.connType}${h.wifiSpeedMbps?.let { " • $it Mbps" } ?: ""}", style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp), maxLines = 1)
                }
            }
        }
    }
}

/** Widget standalone compacto: Bateria do celular (configuração individual via Hub). */
class PhoneBatteryWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hub = WidgetHubPrefs(context)
        val cfg = hub.get("phone_battery")
        val (pal, opacity, noBg) = hub.resolvePalette(context, "phone_battery")
        val p = WPal(pal, opacity, noBg)
        val h = readPhoneHealth(context)
        val pt = Locale("pt", "BR")
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(18.dp).padding(horizontal = 12.dp, vertical = 10.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${h.batteryPct}%", style = TextStyle(color = ColorProvider(p.accent), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        buildString {
                            if (cfg.showTemp) append("${String.format(pt, "%.0f°C", h.batteryTempC)} • ")
                            append(if (h.charging) "Carregando" else h.batteryHealth)
                        },
                        style = TextStyle(color = ColorProvider(if (h.batteryTempC >= 42f) p.danger else p.muted), fontSize = 10.5.sp),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(blocks(h.batteryPct.toDouble()), style = TextStyle(color = ColorProvider(if (h.batteryPct <= 20) p.danger else p.accent), fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}

/** Widget standalone: Relógio & Data configurável (12h/24h, tema individual). */
class ClockWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hub = WidgetHubPrefs(context)
        val cfg = hub.get("clock")
        val (pal, opacity, noBg) = hub.resolvePalette(context, "clock")
        val p = WPal(pal, opacity, noBg)
        val pt = Locale("pt", "BR")
        val now = java.util.Date()
        val timeText = java.text.SimpleDateFormat(if (cfg.use24h) "HH:mm" else "hh:mm a", pt).format(now)
        val dateText = java.text.SimpleDateFormat("EEEE, dd 'de' MMM", pt).format(now).replaceFirstChar { it.uppercase() }
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(18.dp).padding(horizontal = 14.dp, vertical = 10.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(timeText, style = TextStyle(color = ColorProvider(p.text), fontSize = 24.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(dateText, style = TextStyle(color = ColorProvider(p.muted), fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}

/** Widget standalone: Clima Local (cidade configurável no Hub). */
class WeatherWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hub = WidgetHubPrefs(context)
        val cfg = hub.get("weather")
        val (pal, opacity, noBg) = hub.resolvePalette(context, "weather")
        val p = WPal(pal, opacity, noBg)
        val city = cfg.cityName.ifBlank { "Sua cidade" }
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(20.dp).padding(12.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(city.uppercase(), style = TextStyle(color = ColorProvider(p.muted), fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.height(4.dp))
                Text("26 °C", style = TextStyle(color = ColorProvider(p.text), fontSize = 24.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text("Parcialmente nublado", style = TextStyle(color = ColorProvider(p.accent2), fontSize = 11.sp), maxLines = 1)
                Spacer(GlanceModifier.height(4.dp))
                Text("Toque para atualizar", style = TextStyle(color = ColorProvider(p.muted), fontSize = 9.5.sp), maxLines = 1)
            }
        }
    }
}

/** Widget standalone: Nota Rápida fixa na tela inicial. */
class QuickNoteWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val hub = WidgetHubPrefs(context)
        val cfg = hub.get("quick_note")
        val (pal, opacity, noBg) = hub.resolvePalette(context, "quick_note")
        val p = WPal(pal, opacity, noBg)
        val note = cfg.noteText.ifBlank { "Abra o Hub de Widgets para editar esta nota." }
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().background(ColorProvider(p.bg)).cornerRadius(20.dp).padding(12.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
            ) {
                Text("NOTA RÁPIDA", style = TextStyle(color = ColorProvider(p.accent), fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                Text(note, style = TextStyle(color = ColorProvider(p.text), fontSize = 12.sp), maxLines = 5)
            }
        }
    }
}

class PhoneHealthReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = PhoneHealthWidget() }
class PhoneBatteryReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = PhoneBatteryWidget() }
class ClockReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ClockWidget() }
class WeatherReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = WeatherWidget() }
class QuickNoteReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuickNoteWidget() }

class MonitorReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MonitorWidget() }
class CpuGpuReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = CpuGpuWidget() }
class RamDiskReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = RamDiskWidget() }
class NetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NetWidget() }
class UptimeReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = UptimeWidget() }

/** Atualiza todos os widgets (no máximo a cada 5 s, para não gastar bateria). */
object Widgets {
    private var last = 0L

    suspend fun refresh(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - last < 5_000L) return
        last = now
        try {
            MonitorWidget().updateAll(context)
            CpuGpuWidget().updateAll(context)
            RamDiskWidget().updateAll(context)
            NetWidget().updateAll(context)
            UptimeWidget().updateAll(context)
            ControlWidget().updateAll(context)
            PhoneHealthWidget().updateAll(context)
            PhoneBatteryWidget().updateAll(context)
            ClockWidget().updateAll(context)
            WeatherWidget().updateAll(context)
            QuickNoteWidget().updateAll(context)
        } catch (_: Exception) {
            // Sem widget na tela ou sistema ocupado: tenta de novo na próxima leitura.
        }
    }
}
