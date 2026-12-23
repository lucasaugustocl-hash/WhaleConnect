package app.whalerocket.connect

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/* ---------- formatação ---------- */

fun fmtBytes(b: Double?): String {
    if (b == null || b <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = b
    var i = 0
    while (v >= 1024 && i < units.size - 1) {
        v /= 1024
        i++
    }
    return String.format(Locale("pt", "BR"), if (i == 0) "%.0f %s" else "%.1f %s", v, units[i])
}

fun fmtRate(b: Double?): String = fmtBytes(b) + "/s"

fun fmtUptime(sec: Long?): String {
    if (sec == null) return ""
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    return if (d > 0) "${d}d ${h}h" else if (h > 0) "${h}h ${m}min" else "${m}min"
}

/* ---------- componentes ---------- */

/** Estilo do card em desenho (opacidade, sem fundo, versão enxuta), definido na tela Personalizar. */
data class CardStyle(val opacity: Int = 100, val noBackground: Boolean = false, val compact: Boolean = false)

val LocalCardStyle = androidx.compose.runtime.compositionLocalOf { CardStyle() }

@Composable
fun WcCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val style = LocalCardStyle.current
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.fillMaxWidth().clip(shape)
    if (!style.noBackground) {
        m = m.background(WcColors.Card.copy(alpha = style.opacity.coerceIn(MIN_OPACITY, 100) / 100f))
            .border(1.dp, WcColors.Stroke, shape)
    }
    Box(m.padding(16.dp)) { content() }
}

/** Controle deslizante padronizado no estilo verde do Whale Rocket. */
@Composable
fun WrSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Color(0xFF22C55E),
            checkedThumbColor = Color.White,
            checkedBorderColor = Color(0xFF22C55E),
            uncheckedTrackColor = WcColors.Subtle,
            uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
            uncheckedBorderColor = WcColors.Stroke,
        ),
    )
}

@Composable
internal fun TempBadge(tempC: Double) {
    val (bg, fg) = when {
        tempC >= 82 -> WcColors.Rose.copy(alpha = 0.15f) to WcColors.Rose
        tempC >= 65 -> WcColors.Amber.copy(alpha = 0.15f) to WcColors.Amber
        else -> WcColors.Sky.copy(alpha = 0.15f) to WcColors.Sky
    }
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(Lucide.Thermometer.icon(), null, tint = fg, modifier = Modifier.size(13.dp))
        Text("${tempC.toInt()}°C", color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Barra de 24 segmentos, no mesmo estilo dos medidores do Whale Rocket. */
@Composable
internal fun SegmentBar(percent: Float, accent: Color) {
    val segments = 24
    val fill = (percent / 100f) * segments
    Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until segments) {
            val filled = i < kotlin.math.ceil(fill - 0.001f).toInt()
            val tip = filled && i == kotlin.math.ceil(fill - 0.001f).toInt() - 1
            val ratio = (i + 1f) / segments
            val color = when {
                !filled -> WcColors.Stroke
                ratio > 0.88f -> WcColors.Rose
                ratio > 0.72f -> WcColors.Amber
                else -> accent
            }
            val alpha = if (tip) 0.45f + 0.55f * (fill - i).coerceIn(0f, 1f) else if (filled) 1f else 0.6f
            Box(
                Modifier
                    .weight(1f)
                    .height(if (tip) 14.dp else if (filled) 10.dp else 8.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = alpha)),
            )
        }
    }
}

@Composable
private fun Sparkline(points: List<Float>, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val pad = 4f
        val h = size.height - pad * 2
        val step = size.width / (points.size - 1)
        val xs = points.indices.map { it * step }
        val ys = points.map { pad + h - (it.coerceIn(0f, 100f) / 100f) * h }
        val line = Path().apply {
            moveTo(xs[0], ys[0])
            for (i in 0 until points.size - 1) {
                val p0 = Offset(xs[maxOf(i - 1, 0)], ys[maxOf(i - 1, 0)])
                val p1 = Offset(xs[i], ys[i])
                val p2 = Offset(xs[i + 1], ys[i + 1])
                val p3 = Offset(xs[minOf(i + 2, points.size - 1)], ys[minOf(i + 2, points.size - 1)])
                cubicTo(
                    p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
                    p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
                    p2.x, p2.y,
                )
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(xs.last(), size.height)
            lineTo(xs.first(), size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = 0.32f), Color.Transparent)))
        drawPath(line, accent, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(accent, radius = 6f, center = Offset(xs.last(), ys.last()))
    }
}

@Composable
fun GaugeCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    percent: Double?,
    decimals: Int,
    detail: String,
    subtitle: String,
    tempC: Double?,
    history: List<Float>,
) {
    // O número e a barra deslizam até o novo valor em vez de saltar a cada leitura.
    val animated by animateFloatAsState((percent ?: 0.0).toFloat(), tween(900, easing = FastOutSlowInEasing), label = "gauge")
    val compact = LocalCardStyle.current.compact
    val status = when {
        percent == null -> "—" to WcColors.Muted
        percent >= 88 -> "Alto" to WcColors.Rose
        percent >= 65 -> "Moderado" to WcColors.Amber
        else -> "Estável" to WcColors.Muted
    }
    val spoken = buildString {
        append(title).append(": ").append(if (percent == null) "sem leitura" else "${percent.toInt()} por cento, ${status.first}")
        if (tempC != null && tempC > 0) append(", ${tempC.toInt()} graus")
    }
    WcCard(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(title.uppercase(), color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                }
                Row(
                    Modifier.clip(CircleShape).background(WcColors.Subtle).padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (status.second == WcColors.Muted) accent else status.second))
                    Text(status.first, color = status.second, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            if (percent == null) "—" else String.format(Locale("pt", "BR"), "%.${decimals}f", animated),
                            color = WcColors.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                        )
                        if (percent != null) Text("%", color = WcColors.Muted, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 2.dp, bottom = 5.dp))
                    }
                    Text(detail, color = WcColors.Secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (tempC != null && tempC > 0) TempBadge(tempC)
                    if (!compact && history.size >= 2) Sparkline(history, accent, Modifier.width(96.dp).height(if (tempC != null) 30.dp else 38.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SegmentBar(animated, accent)
                if (!compact) Text(subtitle, color = WcColors.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = WcColors.Muted, fontSize = 12.sp)
        Text(value, color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ---------- telas ---------- */

@Composable
fun Dashboard(
    state: UiState,
    onOpenSettings: () -> Unit,
    onSelectPc: (String) -> Unit = {},
    onCustomize: () -> Unit = {},
    onNotes: (String) -> Unit = {},
    onCountdown: (Countdown) -> Unit = {},
    onWake: () -> Unit = {},
    onOpenAlerts: () -> Unit = {},
) {
    val s = state.snapshot
    val pc = state.selected
    // Em tablet ou celular deitado os cards viram colunas (mínimo de 340 dp cada); em celular em pé é uma só.
    LazyVerticalGrid(
        GridCells.Adaptive(340.dp),
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.pcs.size > 1) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(top = 10.dp)) { PcChips(state, onSelectPc) } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(R.drawable.wr_logo_mark),
                        contentDescription = "Whale Rocket",
                        modifier = Modifier.size(30.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(pc?.name ?: "Whale Rocket Mobile", color = WcColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(s?.os?.takeIf { it.isNotBlank() }, s?.uptime?.let { "Ligado há ${fmtUptime(it)}" }).joinToString(" • ")
                        if (sub.isNotEmpty()) Text(sub, color = WcColors.Muted, fontSize = 11.5.sp)
                    }
                }
                ConnChip(state.conn)
                IconButton(onClick = onOpenAlerts) { Icon(Lucide.Bell.icon(), "Alertas", tint = WcColors.Secondary, modifier = Modifier.size(19.dp)) }
                IconButton(onClick = onCustomize) { Icon(Lucide.Sliders.icon(), "Personalizar", tint = WcColors.Secondary, modifier = Modifier.size(19.dp)) }
                IconButton(onClick = onOpenSettings) { Icon(Lucide.Settings.icon(), "Configurações", tint = WcColors.Secondary, modifier = Modifier.size(19.dp)) }
            }
        }
        if (s == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                WcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = WcColors.Purple, strokeWidth = 2.dp)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (state.conn == ConnState.Reconnecting) "Procurando o PC na rede…" else "Conectando ao PC…",
                                    color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Confira se o celular e o PC estão no mesmo Wi-Fi e se o WR Connect está ligado no Whale Rocket.",
                                    color = WcColors.Muted, fontSize = 12.sp,
                                )
                            }
                        }
                        if (state.conn == ConnState.Reconnecting && pc?.mac != null) {
                            Button(
                                onClick = onWake,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Icon(Lucide.Power.icon(strong = true), null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Ligar o PC (Wake-on-LAN)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MobileSummaryStrip(s)
            }
        }
        state.layout.cards.filter { it.enabled && cardAvailable(it.id, s, state) }.forEach { pref ->
            item(key = pref.id) {
                CompositionLocalProvider(LocalCardStyle provides CardStyle(pref.opacity, pref.noBackground, pref.compact)) {
                    DashCard(pref.id, state, s, onNotes, onCountdown)
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(24.dp)) }
    }
}

/** O card tem o que mostrar agora? (Os do celular sempre têm; os do PC dependem do snapshot.) */
internal fun cardAvailable(id: String, s: Snapshot?, state: UiState): Boolean = when (id) {
    CardIds.CLOCK, CardIds.NOTES, CardIds.COUNTDOWN -> true
    else -> s != null && when (id) {
        CardIds.GAMING -> s.gaming != null
        CardIds.GPU -> s.hasGpu
        CardIds.DISK -> s.disks.isNotEmpty()
        CardIds.PROCESSES -> s.processes.isNotEmpty()
        CardIds.SESSIONS -> state.sessions.isNotEmpty()
        else -> true
    }
}

@Composable
private fun DashCard(id: String, state: UiState, s: Snapshot?, onNotes: (String) -> Unit, onCountdown: (Countdown) -> Unit) {
    when (id) {
        CardIds.CLOCK -> ClockCard()
        CardIds.NOTES -> NotesCard(state.notes, onNotes)
        CardIds.COUNTDOWN -> CountdownCard(state.countdown, onCountdown)
    }
    if (s == null) return
    when (id) {
        CardIds.GAMING -> s.gaming?.let { GamingCard(it) }
        CardIds.CPU -> GaugeCard(
            "Processador (CPU)", Lucide.Cpu.icon(), WcColors.Purple, s.cpuUsage, 1,
            listOfNotNull(s.cpuClockMhz?.let { String.format(Locale("pt", "BR"), "%.2f GHz", it / 1000) }, s.cpuCores?.let { "$it threads" }).joinToString(" • "),
            s.cpuName ?: "", s.cpuTempC, state.cpuHist,
        )
        CardIds.GPU -> GaugeCard(
            "Placa de vídeo (GPU)", Lucide.Monitor.icon(), WcColors.Green, s.gpuUsage, 0,
            if (s.gpuVramUsedMb != null && s.gpuVramTotalMb != null)
                String.format(Locale("pt", "BR"), "%.1f / %.0f GB VRAM", s.gpuVramUsedMb / 1024, s.gpuVramTotalMb / 1024)
            else "Sem telemetria",
            s.gpuName ?: "GPU", s.gpuTempC, state.gpuHist,
        )
        CardIds.RAM -> GaugeCard(
            "Memória RAM", Lucide.MemoryStick.icon(), WcColors.Purple, s.ramUsage, 0,
            fmtBytes(s.ramUsedBytes), "Total: ${fmtBytes(s.ramTotalBytes)}", null, state.ramHist,
        )
        CardIds.DISK -> WcCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("DISCOS", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                s.disks.forEach { d ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(d.mount, color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                d.tempC?.let { TempBadge(it) }
                                Text(d.usage?.let { String.format(Locale("pt", "BR"), "%.0f%%", it) } ?: "—", color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        SegmentBar((d.usage ?: 0.0).toFloat(), WcColors.Green)
                        if (!LocalCardStyle.current.compact) Text("${fmtBytes(d.freeBytes?.toDouble())} livres", color = WcColors.Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        CardIds.NETWORK -> WcCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("REDE E ENERGIA", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                InfoRow("Download", fmtRate(s.netRx))
                InfoRow("Upload", fmtRate(s.netTx))
                if (s.batteryPercent != null) {
                    InfoRow("Bateria", String.format(Locale("pt", "BR"), "%.0f%%%s", s.batteryPercent, if (s.batteryCharging == true) " (carregando)" else ""))
                }
            }
        }
        CardIds.PROCESSES -> ProcessesCard(s.processes)
        CardIds.SCORE -> ScoreCard(s.score)
        CardIds.SESSIONS -> SessionsCard(state.sessions)
    }
}

@Composable
private fun MobileSummaryStrip(s: Snapshot) {
    val pt = Locale("pt", "BR")
    WcCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SummaryMetric(
                icon = Lucide.Cpu.icon(),
                tint = WcColors.Purple,
                label = "CPU",
                value = s.cpuUsage?.let { String.format(pt, "%.0f%%", it) } ?: "—",
                sub = s.cpuTempC?.let { String.format(pt, "%.0f °C", it) },
                modifier = Modifier.weight(1f),
            )
            SummaryMetric(
                icon = Lucide.Monitor.icon(),
                tint = WcColors.Green,
                label = "GPU",
                value = if (s.hasGpu) s.gpuUsage?.let { String.format(pt, "%.0f%%", it) } ?: "—" else "—",
                sub = s.gpuTempC?.let { String.format(pt, "%.0f °C", it) },
                modifier = Modifier.weight(1f),
            )
            SummaryMetric(
                icon = Lucide.MemoryStick.icon(),
                tint = WcColors.AccentText,
                label = "RAM",
                value = s.ramUsage?.let { String.format(pt, "%.0f%%", it) } ?: "—",
                sub = s.ramUsedBytes?.let { fmtBytes(it) },
                modifier = Modifier.weight(1f),
            )
            SummaryMetric(
                icon = Lucide.ChartLine.icon(),
                tint = WcColors.Amber,
                label = if (s.gaming != null) "FPS" else "Rede ↓",
                value = s.gaming?.fps?.let { String.format(pt, "%.0f", it) } ?: fmtRate(s.netRx),
                sub = if (s.gaming != null) s.gaming.game.take(10) else s.score?.let { "Saúde $it" },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SummaryMetric(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    value: String,
    sub: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(16.dp))
        }
        Text(label, color = WcColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        Text(value, color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (!sub.isNullOrBlank()) Text(sub, color = WcColors.Muted, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ConnChip(conn: ConnState) {
    val (label, color) = when (conn) {
        ConnState.Connected -> "Ao vivo" to WcColors.Green
        ConnState.Connecting -> "Conectando" to WcColors.Amber
        ConnState.Reconnecting -> "Reconectando" to WcColors.Amber
        ConnState.Idle -> "Parado" to WcColors.Muted
    }
    Row(
        Modifier.clip(CircleShape).background(WcColors.Subtle).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PairScreen(state: UiState, onScan: () -> Unit, onPaste: (String) -> Unit) {
    var pasted by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF111118))
                .border(1.dp, WcColors.Stroke, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "Whale Rocket Mobile",
                modifier = Modifier.size(68.dp),
            )
        }
        Text("Whale Rocket Mobile", color = WcColors.Text, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
        Text(
            "Acompanhe e controle seu PC pelo celular. No PC, abra o Whale Rocket Suite, vá em WR Connect e gere o QR Code.",
            color = WcColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (state.pairingWait) {
            CircularProgressIndicator(color = Color(0xFF22C55E))
            Text("Aprove este celular na janela que abriu no PC…", color = WcColors.Secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
        } else {
            Button(
                onClick = onScan,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Lucide.QrCode.icon(strong = true), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Escanear QR do PC", fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = pasted, onValueChange = { pasted = it },
                label = { Text("Ou cole o link de pareamento") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            )
            OutlinedButton(
                onClick = { onPaste(pasted) }, enabled = pasted.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("Parear com o link") }
        }
        state.message?.let {
            Text(it, color = WcColors.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** Seletor dos 10 temas em dois grupos, com prévia, e a opção de seguir o tema do PC. */
@Composable
fun ThemePicker(state: UiState, onTheme: (String) -> Unit) {
    val following = state.themeChoice == WcThemes.FOLLOW_PC
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
        Text("Tema", color = WcColors.Secondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (following) WcColors.Purple.copy(alpha = 0.22f) else WcColors.Subtle)
                .clickable { onTheme(if (following) state.palette.id else WcThemes.FOLLOW_PC) }
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Seguir o tema do PC", color = WcColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    if (following) "Agora: ${state.palette.label}" else "O celular usa o tema que o PC estiver usando",
                    color = WcColors.Muted, fontSize = 11.sp,
                )
            }
            WrSwitch(
                checked = following, onCheckedChange = { onTheme(if (it) WcThemes.FOLLOW_PC else state.palette.id) },
            )
        }
        listOf("pro" to "Clássicos & Profissionais", "creative" to "Criativos & Atmosféricos").forEach { (group, title) ->
            Text(title, color = WcColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            WcThemes.all.filter { it.group == group }.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { p ->
                        ThemeTile(p, selected = !following && state.themeChoice == p.id, modifier = Modifier.weight(1f)) { onTheme(p.id) }
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemeTile(p: WcPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    fun c(v: Long) = Color(((v shr 16) and 0xFF).toInt(), ((v shr 8) and 0xFF).toInt(), (v and 0xFF).toInt())
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c(p.bg))
            .border(if (selected) 2.dp else 1.dp, if (selected) WcColors.Purple else WcColors.Stroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c(p.accent)))
            Box(Modifier.size(10.dp).clip(CircleShape).background(c(p.accentSecondary)))
            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(c(p.surfaceStrong)))
        }
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(5.dp)).background(c(p.surface)))
        Text(p.label, color = c(p.text), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    state: UiState,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onAddPc: () -> Unit,
    onTheme: (String) -> Unit,
    onTextScale: (Float) -> Unit,
) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WcColors.Card,
        contentColor = WcColors.Text,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Configurações", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onDismiss) { Text("Fechar", color = WcColors.AccentText, fontWeight = FontWeight.SemiBold) }
            }
            Text("PCs pareados", color = WcColors.Secondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.pcs.forEach { pc ->
                    key(pc.id) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(WcColors.Subtle).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(pc.name, color = WcColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(if (pc.id == state.selected?.id) "Em uso" else "Toque para usar", color = WcColors.Muted, fontSize = 11.sp)
                            }
                            if (confirm == pc.id) {
                                TextButton(onClick = { onRemove(pc.id); confirm = null }) { Text("Remover", color = WcColors.Rose) }
                            } else {
                                TextButton(onClick = { onSelect(pc.id); onDismiss() }) { Text("Usar", color = WcColors.AccentText) }
                                TextButton(onClick = { confirm = pc.id }) { Text("Excluir", color = WcColors.Muted) }
                            }
                        }
                    }
                }
            }
            OutlinedButton(onClick = onAddPc, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Parear outro PC") }
            ThemePicker(state, onTheme)
            Text("Tamanho do texto", color = WcColors.Secondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                TextScales.options.forEach { (label, v) ->
                    androidx.compose.material3.FilterChip(
                        selected = kotlin.math.abs(state.textScale - v) < 0.01f, onClick = { onTextScale(v) },
                        label = { Text(label, fontSize = 11.sp, maxLines = 1) }, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
