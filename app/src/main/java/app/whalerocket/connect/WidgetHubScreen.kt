package app.whalerocket.connect

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun palColor(v: Long) = Color(
    ((v shr 16) and 0xFF).toInt(),
    ((v shr 8) and 0xFF).toInt(),
    (v and 0xFF).toInt(),
)

private fun requestPinWidget(context: Context, receiverClassName: String?) {
    if (receiverClassName == null) {
        Toast.makeText(context, "Em breve na tela inicial — já configurável no Hub!", Toast.LENGTH_SHORT).show()
        return
    }
    val awm = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, "app.whalerocket.connect.$receiverClassName")
    if (awm.isRequestPinAppWidgetSupported) {
        awm.requestPinAppWidget(provider, null, null)
    } else {
        Toast.makeText(
            context,
            "Segure um espaço vazio na tela inicial → Widgets → Whale Rocket Mobile.",
            Toast.LENGTH_LONG,
        ).show()
    }
}

@Composable
fun WidgetHubScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember { WidgetHubPrefs(context) }
    var category by remember { mutableStateOf(WidgetCategory.ALL) }
    var editing by remember { mutableStateOf<WidgetCatalogEntry?>(null) }
    var version by remember { mutableStateOf(0) }

    val items = remember(category) {
        if (category == WidgetCategory.ALL) WidgetCatalog.entries
        else WidgetCatalog.entries.filter { it.category == category }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Hub de Widgets", color = WcColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${WidgetCatalog.entries.size} widgets • tema e estilo individual", color = WcColors.Muted, fontSize = 11.5.sp)
            }
            OutlinedButton(onClick = onBack, shape = RoundedCornerShape(10.dp)) {
                Text("Voltar", fontSize = 12.sp)
            }
        }

        // Chips de filtro
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WidgetCategory.values().forEach { cat ->
                val active = cat == category
                Box(
                    Modifier.clip(CircleShape)
                        .background(if (active) WcColors.Green.copy(alpha = 0.16f) else WcColors.Card)
                        .border(1.dp, if (active) WcColors.Green.copy(alpha = 0.55f) else WcColors.Stroke, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            category = cat
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        cat.label,
                        color = if (active) WcColors.Green else WcColors.Muted,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        // Catálogo com prévia ao vivo
        items.forEach { entry ->
            val cfg = remember(entry.id, version) { prefs.get(entry.id) }
            val pal = remember(cfg.themeId, version) {
                cfg.themeId?.let { WcThemes.byId(it) } ?: WcColors.current
            }
            WcCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            val themeName = cfg.themeId?.let { WcThemes.byId(it)?.label } ?: "Tema do app"
                            Text(
                                "${entry.sizeLabel} • $themeName • ${if (cfg.noBg) "Transparente" else "${cfg.opacity}%"}",
                                color = WcColors.Muted,
                                fontSize = 11.sp,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(WcColors.Subtle)
                                    .border(1.dp, WcColors.Stroke, RoundedCornerShape(8.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        editing = entry
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("Configurar", color = WcColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(8.dp))
                                    .background(WcColors.Green.copy(alpha = 0.16f))
                                    .border(1.dp, WcColors.Green.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        requestPinWidget(context, entry.receiverClassName)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("+ Tela", color = WcColors.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    WidgetMiniPreview(entry, cfg, pal)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
    }

    editing?.let { entry ->
        WidgetConfigDialog(
            entry = entry,
            initial = prefs.get(entry.id),
            onDismiss = { editing = null },
            onSave = { updated ->
                prefs.save(updated)
                version++
                editing = null
                scope.launch { Widgets.refresh(context, force = true) }
                Toast.makeText(context, "${entry.title} atualizado!", Toast.LENGTH_SHORT).show()
            },
            onPin = { updated ->
                prefs.save(updated)
                version++
                scope.launch { Widgets.refresh(context, force = true) }
                editing = null
                requestPinWidget(context, entry.receiverClassName)
            },
        )
    }
}

@Composable
private fun WidgetMiniPreview(entry: WidgetCatalogEntry, cfg: WidgetItemConfig, pal: WcPalette) {
    val bg = if (cfg.noBg) Color.Transparent else palColor(pal.surface).copy(alpha = cfg.opacity / 100f)
    val text = palColor(pal.text)
    val muted = palColor(pal.muted)
    val accent = palColor(pal.accentUi)
    val accent2 = palColor(pal.accentSecondary)
    val border = if (cfg.noBg) muted.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f)

    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp)).padding(12.dp),
    ) {
        when (entry.id) {
            "phone_health" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("SAÚDE DO CELULAR", color = muted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Bateria 84%", color = accent, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    if (cfg.showTemp) Text("33 °C", color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                val details = buildList {
                    if (cfg.showRam) add("RAM 58%")
                    if (cfg.showStorage) add("48 GB livres")
                    if (cfg.showNet) add("Wi-Fi")
                }.joinToString(" • ")
                if (details.isNotEmpty()) Text(details, color = muted, fontSize = 10.5.sp)
            }
            "phone_battery" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("84%", color = accent, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    buildString {
                        if (cfg.showTemp) append("33 °C • ")
                        append("Saudável")
                    },
                    color = muted,
                    fontSize = 11.sp,
                )
            }
            "clock" -> Column {
                val fmt = SimpleDateFormat(if (cfg.use24h) "HH:mm" else "hh:mm a", Locale("pt", "BR"))
                val dateFmt = SimpleDateFormat("EEEE, dd 'de' MMM", Locale("pt", "BR"))
                Text(fmt.format(Date()), color = text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(dateFmt.format(Date()).replaceFirstChar { it.uppercase() }, color = muted, fontSize = 11.sp)
            }
            "weather" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(cfg.cityName.ifBlank { "Sua cidade" }, color = muted, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("26 °C", color = text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Parcialmente nublado", color = accent2, fontSize = 10.5.sp)
                }
                Text("☀", fontSize = 26.sp)
            }
            "quick_note" -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("NOTA RÁPIDA", color = accent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Text(cfg.noteText.ifBlank { "Toque em Configurar para editar" }, color = text, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            "app_shortcuts" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Câm.", "Mapas", "Notas", "Calc.").forEach { name ->
                    Box(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 7.dp),
                    ) { Text(name, color = text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(entry.title.uppercase(), color = muted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Text(entry.description, color = text, fontSize = 11.5.sp, maxLines = 2)
            }
        }
    }
}

@Composable
private fun WidgetConfigDialog(
    entry: WidgetCatalogEntry,
    initial: WidgetItemConfig,
    onDismiss: () -> Unit,
    onSave: (WidgetItemConfig) -> Unit,
    onPin: (WidgetItemConfig) -> Unit,
) {
    var cfg by remember { mutableStateOf(initial) }
    val previewPal = cfg.themeId?.let { WcThemes.byId(it) } ?: WcColors.current

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(22.dp))
                .background(WcColors.Card).border(1.dp, WcColors.Stroke, RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Configurar Widget", color = WcColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("${entry.title} • ${entry.sizeLabel}", color = WcColors.Muted, fontSize = 11.5.sp)
                }
                IconButton(onClick = onDismiss) {
                    Text("✕", color = WcColors.Muted, fontSize = 16.sp)
                }
            }

            // Prévia ao vivo
            WidgetMiniPreview(entry, cfg, previewPal)

            // Seletor de tema individual
            Text("TEMA INDIVIDUAL", color = WcColors.Muted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeOptionChip("Seguir app", null, cfg.themeId == null) { cfg = cfg.copy(themeId = null) }
                WcThemes.all.forEach { pal ->
                    ThemeOptionChip(pal.label, palColor(pal.accentUi), cfg.themeId == pal.id) {
                        cfg = cfg.copy(themeId = pal.id)
                    }
                }
            }

            // Opacidade
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Opacidade do fundo", color = WcColors.Text, fontSize = 12.sp)
                    Text("${cfg.opacity}%", color = WcColors.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = cfg.opacity.toFloat(),
                    onValueChange = { cfg = cfg.copy(opacity = it.toInt()) },
                    valueRange = 15f..100f,
                    colors = SliderDefaults.colors(thumbColor = WcColors.Green, activeTrackColor = WcColors.Green),
                )
            }

            ConfigToggle("Fundo transparente (sem caixa)", cfg.noBg) { cfg = cfg.copy(noBg = it) }

            // Opções específicas por widget
            when (entry.id) {
                "phone_health" -> {
                    ConfigToggle("Mostrar temperatura da bateria", cfg.showTemp) { cfg = cfg.copy(showTemp = it) }
                    ConfigToggle("Mostrar memória RAM", cfg.showRam) { cfg = cfg.copy(showRam = it) }
                    ConfigToggle("Mostrar espaço livre", cfg.showStorage) { cfg = cfg.copy(showStorage = it) }
                    ConfigToggle("Mostrar tipo de rede (Wi-Fi/5G)", cfg.showNet) { cfg = cfg.copy(showNet = it) }
                }
                "phone_battery" -> {
                    ConfigToggle("Mostrar temperatura da bateria", cfg.showTemp) { cfg = cfg.copy(showTemp = it) }
                }
                "clock" -> {
                    ConfigToggle("Formato 24 horas", cfg.use24h) { cfg = cfg.copy(use24h = it) }
                }
                "weather" -> {
                    OutlinedTextField(
                        value = cfg.cityName,
                        onValueChange = { cfg = cfg.copy(cityName = it) },
                        label = { Text("Cidade exibida") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                "quick_note" -> {
                    OutlinedTextField(
                        value = cfg.noteText,
                        onValueChange = { cfg = cfg.copy(noteText = it) },
                        label = { Text("Texto da nota fixa") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            HorizontalDivider(color = WcColors.Stroke)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSave(cfg) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Text("Salvar", fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onPin(cfg) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Salvar e + Tela", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ThemeOptionChip(label: String, swatch: Color?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) WcColors.Green.copy(alpha = 0.16f) else WcColors.Subtle)
            .border(1.dp, if (selected) WcColors.Green else WcColors.Stroke, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (swatch != null) Box(Modifier.size(10.dp).clip(CircleShape).background(swatch))
        Text(label, color = if (selected) WcColors.Green else WcColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun ConfigToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = WcColors.Text, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = WcColors.Green),
        )
    }
}
