package app.whalerocket.connect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ptBr = Locale("pt", "BR")

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
}

@Composable
private fun Row2(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = WcColors.Muted, fontSize = 12.sp)
        Text(value, color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp).weight(1f, fill = false))
    }
}

private fun hhmm(ts: Long): String = SimpleDateFormat("HH:mm", ptBr).format(Date(ts))

/* ============================ Gráfico ============================ */

/** Linha com área sob a curva. Eixo X por instante (quando [ts] é verdadeiro) ou por posição. */
@Composable
fun LineChart(
    points: List<Pair<Long, Float>>,
    accent: Color,
    lo: Float,
    hi: Float,
    windowStart: Long?,
    windowEnd: Long?,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val grid = WcColors.Stroke
        for (i in 0..3) {
            val y = size.height * i / 3f
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        if (points.size < 2) return@Canvas
        val span = (hi - lo).coerceAtLeast(0.001f)
        val pad = 6f
        val h = size.height - pad * 2
        fun x(i: Int, t: Long): Float =
            if (windowStart != null && windowEnd != null && windowEnd > windowStart) ((t - windowStart).toFloat() / (windowEnd - windowStart)).coerceIn(0f, 1f) * size.width
            else size.width * i / (points.size - 1)
        fun y(v: Float): Float = pad + h - ((v - lo) / span).coerceIn(0f, 1f) * h

        val gap = if (windowStart != null && windowEnd != null) (windowEnd - windowStart) / 12 else Long.MAX_VALUE
        val line = Path()
        val area = Path()
        var open = false
        var firstX = 0f
        var lastX = 0f
        points.forEachIndexed { i, (t, v) ->
            val px = x(i, t)
            val py = y(v)
            val broke = i > 0 && t - points[i - 1].first > gap
            if (!open || broke) {
                if (open) {
                    area.lineTo(lastX, size.height); area.lineTo(firstX, size.height); area.close()
                }
                line.moveTo(px, py)
                area.moveTo(px, py)
                firstX = px
                open = true
            } else {
                line.lineTo(px, py)
                area.lineTo(px, py)
            }
            lastX = px
        }
        if (open) {
            area.lineTo(lastX, size.height); area.lineTo(firstX, size.height); area.close()
        }
        drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(line, accent, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/* ============================ Histórico ============================ */

private fun fmtValue(m: Metric, v: Float): String = when (m.unit) {
    "%" -> String.format(ptBr, "%.0f%%", v)
    "°C" -> String.format(ptBr, "%.0f °C", v)
    else -> fmtRate(v.toDouble())
}

@Composable
fun HistoryScreen(state: UiState) {
    var range by remember { mutableStateOf(HistRange.Hour) }
    val now = System.currentTimeMillis()
    @Suppress("UNUSED_EXPRESSION") state.historyTick // redesenha a cada leitura
    val metrics = Metric.values().filter { (it != Metric.GpuUsage && it != Metric.GpuTemp) || state.snapshot?.hasGpu == true }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Histórico", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistRange.values().forEach { r ->
                        FilterChip(
                            selected = range == r, onClick = { range = r }, label = { Text(r.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = WcColors.Purple.copy(alpha = 0.25f), selectedLabelColor = WcColors.Text,
                                containerColor = WcColors.Subtle, labelColor = WcColors.Secondary,
                            ),
                        )
                    }
                }
                Text(
                    "Guardado só neste celular, enquanto o app está aberto e conectado.",
                    color = WcColors.Muted, fontSize = 11.sp,
                )
            }
        }
        metrics.forEach { m ->
            item(key = m.name + range.name) {
                val raw = state.history.series(range, m, now)
                val pts = downsample(raw, 240)
                val stats = statsOf(raw)
                val accent = when (m) {
                    Metric.CpuUsage, Metric.RamUsage -> WcColors.Purple
                    Metric.GpuUsage -> WcColors.Green
                    Metric.CpuTemp, Metric.GpuTemp -> WcColors.Amber
                    Metric.NetDown -> WcColors.Sky
                    Metric.NetUp -> WcColors.Rose
                }
                val (lo, hi) = when (m.unit) {
                    "%" -> 0f to 100f
                    "°C" -> {
                        val mn = stats?.min ?: 30f
                        val mx = stats?.max ?: 90f
                        (kotlin.math.floor((mn - 5f) / 5f) * 5f).coerceAtLeast(0f) to (kotlin.math.ceil((mx + 5f) / 5f) * 5f)
                    }
                    else -> 0f to ((stats?.max ?: 1f) * 1.1f).coerceAtLeast(1024f)
                }
                WcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Label(m.label)
                            Text(raw.lastOrNull()?.let { fmtValue(m, it.second) } ?: "—", color = WcColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        if (pts.size < 2) {
                            Text("Ainda sem dados suficientes.", color = WcColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 24.dp))
                        } else {
                            LineChart(pts, accent, lo, hi, now - range.ms, now, Modifier.fillMaxWidth().height(110.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(hhmm(now - range.ms), color = WcColors.Muted, fontSize = 10.sp)
                                Text("agora", color = WcColors.Muted, fontSize = 10.sp)
                            }
                            stats?.let {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Mín ${fmtValue(m, it.min)}", color = WcColors.Secondary, fontSize = 12.sp)
                                    Text("Média ${fmtValue(m, it.avg)}", color = WcColors.Secondary, fontSize = 12.sp)
                                    Text("Máx ${fmtValue(m, it.max)}", color = WcColors.Secondary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Box(Modifier.height(24.dp)) }
    }
}

/* ============================ Ficha do PC e Rede ============================ */

@Composable
fun PcScreen(state: UiState, onLoadHardware: () -> Unit, onLoadNetwork: () -> Unit) {
    val connected = state.conn == ConnState.Connected
    LaunchedEffect(connected) {
        if (connected) {
            if (state.hardware == null) onLoadHardware()
            onLoadNetwork()
        }
    }
    val hw = state.hardware
    val net = state.network
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Meu PC", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp)) }

        item {
            WcCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Label("Ficha do PC")
                        if (state.hardwareLoading) CircularProgressIndicator(Modifier.size(16.dp), color = WcColors.Purple, strokeWidth = 2.dp)
                        else TextButton(onClick = onLoadHardware, enabled = connected) { Text("Atualizar", color = WcColors.Purple, fontSize = 12.sp) }
                    }
                    when {
                        hw != null -> {
                            Row2("Processador", hw.cpuName)
                            Row2("Núcleos / threads", listOfNotNull(hw.cores, hw.threads).joinToString(" / ").ifBlank { null })
                            Row2("Clock máximo", hw.maxClockMhz?.takeIf { it > 0 }?.let { String.format(ptBr, "%.2f GHz", it / 1000) })
                            Row2("Soquete", hw.socket)
                            hw.gpus.forEach { g ->
                                Row2("Placa de vídeo", g.name)
                                Row2("  Memória de vídeo", g.vramBytes?.takeIf { it > 0 }?.let { fmtBytes(it) })
                                Row2("  Driver", g.driver)
                            }
                            Row2("Memória RAM", hw.ramTotalBytes?.takeIf { it > 0 }?.let { fmtBytes(it) })
                            Row2("  Módulos", listOfNotNull(hw.ramModules?.let { "$it" }, hw.ramType, hw.ramSpeedMhz?.takeIf { it > 0 }?.let { "${it.toInt()} MHz" }).joinToString(" • ").ifBlank { null })
                            Row2("Placa-mãe", listOfNotNull(hw.boardManufacturer, hw.boardProduct).joinToString(" ").ifBlank { null })
                            Row2("BIOS", hw.bios)
                            Row2("Windows", listOfNotNull(hw.osCaption, hw.osBuild?.let { "compilação $it" }).joinToString(" • ").ifBlank { null })
                            hw.disks.forEach { d ->
                                Row2("Disco", d.model)
                                Row2("  Tipo e tamanho", listOfNotNull(d.type, d.bus, d.sizeBytes?.takeIf { it > 0 }?.let { fmtBytes(it) }).joinToString(" • ").ifBlank { null })
                                Row2("  Saúde", d.health)
                            }
                            hw.monitors.forEach { m ->
                                Row2(if (m.primary) "Monitor principal" else "Monitor", listOfNotNull(m.name, m.resolution, m.refreshHz?.takeIf { it > 0 }?.let { "$it Hz" }).joinToString(" • "))
                            }
                        }
                        state.hardwareLoading -> Text("Lendo a ficha do PC… na primeira vez pode levar alguns segundos.", color = WcColors.Muted, fontSize = 12.sp)
                        state.hardwareFailed -> Text("Não consegui ler a ficha agora. Toque em Atualizar para tentar de novo.", color = WcColors.Amber, fontSize = 12.sp)
                        else -> Text(if (connected) "Toque em Atualizar para carregar." else "Conecte-se ao PC para ver a ficha.", color = WcColors.Muted, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            WcCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Label("Rede do PC")
                        if (state.networkLoading) CircularProgressIndicator(Modifier.size(16.dp), color = WcColors.Purple, strokeWidth = 2.dp)
                        else TextButton(onClick = onLoadNetwork, enabled = connected) { Text("Medir agora", color = WcColors.Purple, fontSize = 12.sp) }
                    }
                    val s = state.snapshot
                    Row2("Download agora", s?.netRx?.let { fmtRate(it) })
                    Row2("Upload agora", s?.netTx?.let { fmtRate(it) })
                    when {
                        net != null -> {
                            Row2("Conexão", listOfNotNull(net.type, net.networkName?.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { null })
                            Row2("Velocidade do link", net.linkMbps?.takeIf { it > 0 }?.let { "${it.toInt()} Mbps" })
                            Row2("Sinal Wi-Fi", net.wifiSignal?.let { "${it.toInt()}%" + (net.wifiBand?.let { b -> " • $b" } ?: "") })
                            if (net.pings.isNotEmpty()) {
                                Text("LATÊNCIA", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 6.dp))
                                net.pings.forEach { p ->
                                    val ms = p.avgMs
                                    val color = when {
                                        !p.online || ms == null -> WcColors.Rose
                                        ms >= 100 -> WcColors.Amber
                                        else -> WcColors.Green
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                                            Text(p.label, color = WcColors.Secondary, fontSize = 12.sp)
                                        }
                                        Text(
                                            if (!p.online || ms == null) "sem resposta" else String.format(ptBr, "%.0f ms", ms) + (p.lossPercent?.takeIf { it > 0 }?.let { " • ${it.toInt()}% perda" } ?: ""),
                                            color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        state.networkLoading -> Text("Medindo a latência… pode levar alguns segundos.", color = WcColors.Muted, fontSize = 12.sp)
                        state.networkFailed -> Text("Não consegui medir agora. Toque em Medir agora.", color = WcColors.Amber, fontSize = 12.sp)
                    }
                }
            }
        }
        item { Box(Modifier.height(24.dp)) }
    }
}

/* ============================ Alertas ============================ */

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, color = WcColors.Muted, fontSize = 11.sp)
        }
        WrSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RuleRow(title: String, unit: String, rule: AlertRule, range: IntRange, enabled: Boolean, onChange: (AlertRule) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow(title, null, rule.on && enabled) { onChange(rule.copy(on = it)) }
        if (rule.on && enabled) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Avisar a partir de", color = WcColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onChange(rule.copy(limit = (rule.limit - 5).coerceAtLeast(range.first))) }, shape = RoundedCornerShape(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) { Text("−5") }
                Text("${rule.limit} $unit", color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                OutlinedButton(onClick = { onChange(rule.copy(limit = (rule.limit + 5).coerceAtMost(range.last))) }, shape = RoundedCornerShape(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) { Text("+5") }
            }
        }
    }
}

@Composable
fun AlertsScreen(state: UiState, onChange: (AlertSettings) -> Unit) {
    val a = state.alerts
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Alertas", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp)) }
        item {
            WcCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SwitchRow("Alertas neste celular", "Notificação quando um limite for passado.", a.enabled) { onChange(a.copy(enabled = it)) }
                    RuleRow("Temperatura da CPU", "°C", a.cpuTemp, 60..110, a.enabled) { onChange(a.copy(cpuTemp = it)) }
                    RuleRow("Temperatura da GPU", "°C", a.gpuTemp, 60..110, a.enabled) { onChange(a.copy(gpuTemp = it)) }
                    RuleRow("Uso da CPU (alguns segundos seguidos)", "%", a.cpuUsage, 50..100, a.enabled) { onChange(a.copy(cpuUsage = it)) }
                    RuleRow("Uso da memória RAM", "%", a.ramUsage, 50..100, a.enabled) { onChange(a.copy(ramUsage = it)) }
                    RuleRow("Disco cheio", "%", a.diskUsage, 50..100, a.enabled) { onChange(a.copy(diskUsage = it)) }
                }
            }
        }
        item {
            WcCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SwitchRow("Fim de jogo", "Resumo da sessão quando o jogo fechar.", a.gameEnd && a.enabled) { onChange(a.copy(gameEnd = it)) }
                    SwitchRow("Alertas fixos do PC", "Também mostrar o aviso de temperatura alta enviado pelo próprio PC.", a.pcAlerts) { onChange(a.copy(pcAlerts = it)) }
                }
            }
        }
        item {
            Text(
                "Os alertas chegam enquanto o app está aberto e conectado ao PC. Depois de tocar nos limites, nada mais precisa ser salvo. Avisos iguais só se repetem a cada 5 minutos.",
                color = WcColors.Muted, fontSize = 11.sp,
            )
        }
        item { Box(Modifier.height(24.dp)) }
    }
}

/* ============================ Cartões do Painel ============================ */

@Composable
fun ScoreCard(score: Int?) {
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Label("WR Score")
                Text(score?.let { "$it / 100" } ?: "—", color = WcColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            if (score != null) {
                val color = when {
                    score >= 85 -> WcColors.Green
                    score >= 65 -> WcColors.Amber
                    else -> WcColors.Rose
                }
                SegmentBar(score.toFloat(), color)
                Text(
                    when {
                        score >= 85 -> "Saúde excelente"
                        score >= 65 -> "Atenção: há itens para melhorar"
                        else -> "O PC precisa de cuidados"
                    },
                    color = WcColors.Secondary, fontSize = 12.sp,
                )
            } else {
                Text("Abra o WR Sonar no PC uma vez para calcular a nota.", color = WcColors.Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun GamingCard(g: GamingInfo) {
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Label("Jogando agora")
                Text(g.game, color = WcColors.Secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(g.fps?.takeIf { it > 0 }?.let { String.format(ptBr, "%.0f", it) } ?: "—", color = WcColors.Text, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                    Text("FPS", color = WcColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                }
                Column(horizontalAlignment = Alignment.End) {
                    g.avgFps?.takeIf { it > 0 }?.let { Text("Média ${it.toInt()}", color = WcColors.Secondary, fontSize = 12.sp) }
                    g.low1?.takeIf { it > 0 }?.let { Text("1% baixo ${it.toInt()}", color = WcColors.Secondary, fontSize = 12.sp) }
                    g.frametimeMs?.takeIf { it > 0 }?.let { Text(String.format(ptBr, "%.1f ms", it), color = WcColors.Muted, fontSize = 12.sp) }
                }
            }
            if (g.frametimes.size >= 2) {
                val pts = g.frametimes.mapIndexed { i, v -> i.toLong() to v }
                val hi = (g.frametimes.maxOrNull() ?: 33f).coerceAtLeast(16.7f) * 1.15f
                LineChart(pts, WcColors.Green, 0f, hi, null, null, Modifier.fillMaxWidth().height(70.dp))
                Text("Tempo de quadro (últimos ${g.frametimes.size})", color = WcColors.Muted, fontSize = 10.sp)
            }
            val peaks = listOfNotNull(g.peakCpuTempC?.takeIf { it > 0 }?.let { "CPU ${it.toInt()} °C" }, g.peakGpuTempC?.takeIf { it > 0 }?.let { "GPU ${it.toInt()} °C" })
            if (peaks.isNotEmpty()) Text("Picos na sessão: ${peaks.joinToString(" • ")}", color = WcColors.Muted, fontSize = 11.sp)
        }
    }
}

@Composable
fun SessionsCard(sessions: List<GameSummary>) {
    if (sessions.isEmpty()) return
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("Últimas sessões de jogo")
            sessions.asReversed().take(3).forEach { s ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(s.game, color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(fmtDuration(s.durationMs), color = WcColors.Secondary, fontSize = 12.sp)
                    }
                    Text(
                        listOfNotNull(
                            SimpleDateFormat("dd/MM HH:mm", ptBr).format(Date(s.startedAt)),
                            s.avgFps?.let { "${it.toInt()} FPS médios" },
                            s.low1?.let { "1% baixo ${it.toInt()}" },
                            s.peakGpuTempC?.takeIf { it > 0 }?.let { "GPU ${it.toInt()} °C" },
                        ).joinToString(" • "),
                        color = WcColors.Muted, fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun ProcessesCard(list: List<ProcInfo>) {
    if (list.isEmpty()) return
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Maiores consumidores")
            list.forEach { p ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, color = WcColors.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        listOfNotNull(p.cpu?.let { String.format(ptBr, "%.1f%%", it) }, p.memBytes?.let { fmtBytes(it) }).joinToString(" • "),
                        color = WcColors.Secondary, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}

/** Escolha rápida entre PCs pareados (aparece só com mais de um). */
@Composable
fun PcChips(state: UiState, onSelect: (String) -> Unit) {
    if (state.pcs.size < 2) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.pcs, key = { it.id }) { pc ->
            FilterChip(
                selected = pc.id == state.selected?.id, onClick = { onSelect(pc.id) }, label = { Text(pc.name, maxLines = 1) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = WcColors.Purple.copy(alpha = 0.25f), selectedLabelColor = WcColors.Text,
                    containerColor = WcColors.Subtle, labelColor = WcColors.Secondary,
                ),
            )
        }
    }
}
