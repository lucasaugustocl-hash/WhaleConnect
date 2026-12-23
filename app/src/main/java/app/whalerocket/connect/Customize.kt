package app.whalerocket.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ptBr = Locale("pt", "BR")

/* ---------- cards que rodam só no celular ---------- */

@Composable
fun ClockCard() {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(SimpleDateFormat("HH:mm", ptBr).format(Date(now)), color = WcColors.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
            Text(
                SimpleDateFormat("EEEE, d 'de' MMMM", ptBr).format(Date(now)).replaceFirstChar { it.uppercase() },
                color = WcColors.Muted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
fun NotesCard(notes: String, onChange: (String) -> Unit) {
    var text by remember(notes) { mutableStateOf(notes) }
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("NOTAS", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(2000); onChange(text) },
                placeholder = { Text("Escreva aqui (fica só neste celular)", color = WcColors.Muted, fontSize = 13.sp) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2, maxLines = 8,
                colors = fieldColors(),
            )
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = WcColors.Text, unfocusedTextColor = WcColors.Text,
    focusedBorderColor = WcColors.Purple, unfocusedBorderColor = WcColors.Stroke, cursorColor = WcColors.Purple,
)

private const val DATE_FMT = "dd/MM/yyyy"

/** "25/12/2026" → meia-noite local desse dia; inválido → nulo. */
fun parseDateMs(text: String): Long? = try {
    SimpleDateFormat(DATE_FMT, ptBr).apply { isLenient = false }.parse(text.trim())?.time
} catch (_: Exception) { null }

@Composable
fun CountdownCard(c: Countdown, onChange: (Countdown) -> Unit) {
    var editing by remember { mutableStateOf(!c.isSet) }
    var label by remember(c) { mutableStateOf(c.label) }
    var date by remember(c) { mutableStateOf(if (c.isSet) SimpleDateFormat(DATE_FMT, ptBr).format(Date(c.atMs)) else "") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CONTAGEM REGRESSIVA", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            if (!editing && c.isSet) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(countdownText(c.atMs, now), color = WcColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        if (c.label.isNotBlank()) Text(c.label, color = WcColors.Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = { editing = true }) { Text("Editar", color = WcColors.Purple) }
                }
            } else {
                OutlinedTextField(label, { label = it.take(40) }, label = { Text("Nome (ex.: Viagem)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), colors = fieldColors())
                val parsed = parseDateMs(date)
                OutlinedTextField(
                    date, { date = it.take(10) }, label = { Text("Data (dd/mm/aaaa)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    isError = date.isNotBlank() && parsed == null, colors = fieldColors(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = parsed != null,
                        onClick = { onChange(Countdown(label.trim(), parsed!!)); editing = false },
                    ) { Text("Salvar", color = if (parsed != null) WcColors.Purple else WcColors.Muted) }
                    if (c.isSet) {
                        TextButton(onClick = { onChange(Countdown()); editing = true }) { Text("Limpar", color = WcColors.Rose) }
                    }
                }
            }
        }
    }
}

/* ---------- tela Personalizar ---------- */

@Composable
fun CustomizeScreen(
    state: UiState,
    onChange: (LayoutConfig) -> Unit,
    onSaveProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onExport: (String) -> Unit,
    onWidgets: (WidgetSettings) -> Unit,
    onBack: () -> Unit,
) {
    val layout = state.layout
    var open by remember { mutableStateOf<String?>(null) }
    var profileName by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var importFailed by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Personalizar painel", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onBack) { Text("Pronto", color = WcColors.Purple) }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ESTILO", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StylePreset.values().forEach { p ->
                        FilterChip(
                            selected = layout.preset == p.id, onClick = { onChange(layout.withPreset(p)) },
                            label = { Text(p.label, fontSize = 12.sp) },
                        )
                    }
                }
            }
        }
        item { Text("CARDS (toque para ajustar)", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp) }
        items(layout.cards, key = { it.id }) { pref ->
            val expanded = open == pref.id
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(WcColors.Card)
                    .border(1.dp, WcColors.Stroke, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable { open = if (expanded) null else pref.id },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(CardIds.label(pref.id), color = if (pref.enabled) WcColors.Text else WcColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (pref.id in CardIds.localOnly) Text("Só no celular", color = WcColors.Muted, fontSize = 10.sp)
                    }
                    IconButton(onClick = { onChange(layout.move(pref.id, -1)) }) { Icon(Lucide.ChevronUp.icon(), "Subir", tint = WcColors.Secondary) }
                    IconButton(onClick = { onChange(layout.move(pref.id, 1)) }) { Icon(Lucide.ChevronDown.icon(), "Descer", tint = WcColors.Secondary) }
                    WrSwitch(
                        checked = pref.enabled, onCheckedChange = { v -> onChange(layout.update(pref.id) { it.copy(enabled = v) }) },
                    )
                }
                if (expanded) {
                    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Opacidade do fundo: ${pref.opacity}%", color = WcColors.Secondary, fontSize = 12.sp)
                        Slider(
                            value = pref.opacity.toFloat(), valueRange = MIN_OPACITY.toFloat()..100f,
                            onValueChange = { v -> onChange(layout.update(pref.id) { it.copy(opacity = v.toInt()) }) },
                            colors = SliderDefaults.colors(thumbColor = WcColors.Purple, activeTrackColor = WcColors.Purple, inactiveTrackColor = WcColors.Stroke),
                        )
                        Row(Modifier.fillMaxWidth().clickable { onChange(layout.update(pref.id) { it.copy(noBackground = !it.noBackground) }) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(pref.noBackground, { v -> onChange(layout.update(pref.id) { it.copy(noBackground = v) }) }, colors = CheckboxDefaults.colors(checkedColor = WcColors.Purple))
                            Text("Sem fundo", color = WcColors.Text, fontSize = 13.sp)
                        }
                        Row(Modifier.fillMaxWidth().clickable { onChange(layout.update(pref.id) { it.copy(compact = !it.compact) }) }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(pref.compact, { v -> onChange(layout.update(pref.id) { it.copy(compact = v) }) }, colors = CheckboxDefaults.colors(checkedColor = WcColors.Purple))
                            Text("Versão enxuta (sem gráfico e legenda)", color = WcColors.Text, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        item {
            val w = state.widgets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("WIDGETS DA TELA INICIAL", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(
                    "Para adicionar: segure um espaço vazio da tela inicial, toque em Widgets e procure Whale Rocket Mobile (Monitor 4 em 1, CPU e GPU, RAM e disco, Rede, Tempo ligado e bateria e Controle rápido). Usam o tema do app.",
                    color = WcColors.Muted, fontSize = 12.sp,
                )
                Text("Opacidade do fundo: ${w.opacity}%", color = WcColors.Secondary, fontSize = 12.sp)
                Slider(
                    value = w.opacity.toFloat(), valueRange = MIN_OPACITY.toFloat()..100f,
                    onValueChange = { onWidgets(w.copy(opacity = it.toInt())) },
                    colors = SliderDefaults.colors(thumbColor = WcColors.Purple, activeTrackColor = WcColors.Purple, inactiveTrackColor = WcColors.Stroke),
                )
                Row(Modifier.fillMaxWidth().clickable { onWidgets(w.copy(noBackground = !w.noBackground)) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(w.noBackground, { onWidgets(w.copy(noBackground = it)) }, colors = CheckboxDefaults.colors(checkedColor = WcColors.Purple))
                    Text("Sem fundo", color = WcColors.Text, fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WcColors.Subtle).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Manter conectado em segundo plano", color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Atualiza os widgets e entrega os alertas com o app fechado. Mostra uma notificação fixa e usa mais bateria. Desligado, os widgets só atualizam com o app aberto.",
                            color = WcColors.Muted, fontSize = 11.sp,
                        )
                    }
                    WrSwitch(
                        checked = w.keepAlive, onCheckedChange = { onWidgets(w.copy(keepAlive = it)) },
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("PERFIS DE LAYOUT (até $MAX_PROFILES)", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                state.profiles.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WcColors.Subtle).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(p.name, color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onChange(p.config) }) { Text("Usar", color = WcColors.Purple) }
                        TextButton(onClick = { onDeleteProfile(p.name) }) { Text("Excluir", color = WcColors.Muted) }
                    }
                }
                OutlinedTextField(
                    profileName, { profileName = it.take(24) }, label = { Text("Nome do perfil") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), colors = fieldColors(),
                )
                val full = state.profiles.size >= MAX_PROFILES && state.profiles.none { it.name == cleanName(profileName) }
                OutlinedButton(
                    onClick = { onSaveProfile(profileName); profileName = "" },
                    enabled = cleanName(profileName).isNotEmpty() && !full, modifier = Modifier.fillMaxWidth(),
                ) { Text(if (full) "Limite de perfis atingido" else "Salvar layout atual") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Text("EXPORTAR / IMPORTAR", color = WcColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onExport(layout.toJson()) }, modifier = Modifier.weight(1f)) { Text("Exportar") }
                    OutlinedButton(onClick = { showImport = !showImport; importFailed = false }, modifier = Modifier.weight(1f)) { Text("Importar") }
                }
                if (showImport) {
                    OutlinedTextField(
                        importText, { importText = it; importFailed = false }, label = { Text("Cole o layout exportado") },
                        modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, isError = importFailed, colors = fieldColors(),
                        supportingText = { if (importFailed) Text("Esse texto não é um layout válido.", color = WcColors.Rose) },
                    )
                    OutlinedButton(
                        onClick = {
                            val parsed = LayoutConfig.parseOrNull(importText)
                            if (parsed == null) importFailed = true else { onChange(parsed); importText = ""; showImport = false }
                        },
                        enabled = importText.isNotBlank(), modifier = Modifier.fillMaxWidth(),
                    ) { Text("Aplicar layout") }
                }
                TextButton(onClick = { onChange(LayoutConfig()) }) { Text("Restaurar o padrão", color = WcColors.Rose) }
            }
        }
        item { Box(Modifier.padding(bottom = 24.dp)) }
    }
}
