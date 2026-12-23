package app.whalerocket.connect

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt

private enum class PhoneTab(val label: String, val icon: Lucide) {
    Health("Saúde", Lucide.Battery),
    Network("Rede", Lucide.Wifi),
    Security("Cofre", Lucide.Shield),
    Tools("Foco & QR", Lucide.Timer),
}

internal data class PhoneHealthInfo(
    val batteryPct: Int,
    val batteryTempC: Float,
    val batteryVoltageMv: Int,
    val charging: Boolean,
    val batteryHealth: String,
    val batteryTech: String,
    val ramUsedBytes: Double,
    val ramTotalBytes: Double,
    val ramPct: Float,
    val storageUsedBytes: Double,
    val storageTotalBytes: Double,
    val storageFreeBytes: Double,
    val storagePct: Float,
    val deviceModel: String,
    val androidVersion: String,
    val cpuCores: Int,
    val screenInfo: String,
    val connType: String,
    val localIp: String,
    val wifiSpeedMbps: Int?,
)

internal fun readPhoneHealth(context: Context): PhoneHealthInfo {
    val batIntent = try {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    } catch (_: Exception) { null }
    val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else 0
    val tempC = (batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
    val voltageMv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val healthCode = batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
    val healthStr = when (healthCode) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Crítica"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
        BatteryManager.BATTERY_HEALTH_COLD -> "Muito fria"
        else -> "Normal"
    }
    val tech = batIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-ion" }

    val (ramUsed, ramTotal, ramPct) = try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)
        val total = mem.totalMem.toDouble()
        val used = (mem.totalMem - mem.availMem).coerceAtLeast(0L).toDouble()
        Triple(used, total, if (total > 0) ((used / total) * 100).toFloat() else 0f)
    } catch (_: Exception) { Triple(0.0, 0.0, 0f) }

    val (sUsed, sTotal, sFree, sPct) = try {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes.toDouble()
        val free = stat.availableBytes.toDouble()
        val used = (total - free).coerceAtLeast(0.0)
        listOf(used, total, free, if (total > 0) ((used / total) * 100).toDouble() else 0.0)
    } catch (_: Exception) { listOf(0.0, 0.0, 0.0, 0.0) }

    val dm = context.resources.displayMetrics
    val screen = "${dm.widthPixels}×${dm.heightPixels}"

    val connType = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados Móveis"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Conectado"
        }
    } catch (_: Exception) { "—" }

    val wifiSpeed = if (connType == "Wi-Fi") {
        try {
            @Suppress("DEPRECATION")
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            wm?.connectionInfo?.linkSpeed?.takeIf { it > 0 }
        } catch (_: Exception) { null }
    } else null

    val localIp = try {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress ?: "—"
    } catch (_: Exception) { "—" }

    val manufacturer = (Build.MANUFACTURER ?: "").replaceFirstChar { it.uppercase() }
    return PhoneHealthInfo(
        batteryPct = pct,
        batteryTempC = tempC,
        batteryVoltageMv = voltageMv,
        charging = charging,
        batteryHealth = healthStr,
        batteryTech = tech,
        ramUsedBytes = ramUsed,
        ramTotalBytes = ramTotal,
        ramPct = ramPct,
        storageUsedBytes = sUsed,
        storageTotalBytes = sTotal,
        storageFreeBytes = sFree,
        storagePct = sPct.toFloat(),
        deviceModel = "$manufacturer ${Build.MODEL ?: "Android"}".trim(),
        androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        cpuCores = Runtime.getRuntime().availableProcessors(),
        screenInfo = screen,
        connType = connType,
        localIp = localIp,
        wifiSpeedMbps = wifiSpeed,
    )
}

private suspend fun measureTcpPing(host: String, port: Int = 443, timeoutMs: Int = 2500): Long? =
    withContext(Dispatchers.IO) {
        try {
            val start = System.nanoTime()
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            null
        }
    }

private fun generateStrongPassword(len: Int, upper: Boolean, digits: Boolean, symbols: Boolean): String {
    var pool = "abcdefghijkmnopqrstuvwxyz"
    if (upper) pool += "ABCDEFGHJKLMNPQRSTUVWXYZ"
    if (digits) pool += "23456789"
    if (symbols) pool += "!@#$%&*_-+=?"
    val rng = SecureRandom()
    return buildString(len) {
        repeat(len) { append(pool[rng.nextInt(pool.length)]) }
    }
}

private fun passwordStrengthLabel(pw: String): Pair<String, Color> {
    var score = 0
    if (pw.length >= 12) score++
    if (pw.length >= 16) score++
    if (pw.any { it.isUpperCase() }) score++
    if (pw.any { it.isDigit() }) score++
    if (pw.any { !it.isLetterOrDigit() }) score++
    return when {
        score >= 5 -> "Muito forte" to WcColors.Green
        score >= 4 -> "Forte" to WcColors.AccentText
        score >= 3 -> "Boa" to WcColors.Amber
        else -> "Fraca" to WcColors.Rose
    }
}

private fun decodeBase32(input: String): ByteArray? {
    val clean = input.uppercase(Locale.US).replace(" ", "").replace("-", "").trimEnd('=')
    if (clean.isEmpty()) return null
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    var buffer = 0
    var bitsLeft = 0
    val out = ArrayList<Byte>()
    for (c in clean) {
        val v = alphabet.indexOf(c)
        if (v < 0) return null
        buffer = (buffer shl 5) or v
        bitsLeft += 5
        if (bitsLeft >= 8) {
            bitsLeft -= 8
            out.add(((buffer shr bitsLeft) and 0xFF).toByte())
        }
    }
    return out.toByteArray()
}

private fun computeTotp(secretBase32: String, nowMs: Long = System.currentTimeMillis()): String? {
    val key = decodeBase32(secretBase32) ?: return null
    return try {
        val counter = (nowMs / 1000L) / 30L
        val data = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val bin = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        String.format(Locale.US, "%06d", bin % 1_000_000)
    } catch (_: Exception) {
        null
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun PhoneToolsScreen(
    onOpenSettings: () -> Unit,
    onOpenWidgetHub: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var activeTab by remember { mutableStateOf(PhoneTab.Health) }
    var info by remember { mutableStateOf(readPhoneHealth(context)) }
    val pt = remember { Locale("pt", "BR") }
    val isLight = WcColors.current.id == "light"

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            info = readPhoneHealth(context)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cabeçalho com Logo Oficial Whale Rocket (padrão V3)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                Image(
                    painter = painterResource(if (isLight) R.drawable.wr_logo_full_light else R.drawable.wr_logo_full_dark),
                    contentDescription = "Whale Rocket Mobile",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(30.dp),
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Lucide.Settings.icon(), "Configurações", tint = WcColors.Secondary, modifier = Modifier.size(20.dp))
            }
        }

        // Faixa única de resumo V3 com ícones coloridos
        WcCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PhoneKpiCell(Lucide.Battery.icon(), WcColors.Green, "Bateria", "${info.batteryPct}%", String.format(pt, "%.0f °C", info.batteryTempC), Modifier.weight(1f))
                PhoneKpiCell(Lucide.MemoryStick.icon(), WcColors.Purple, "RAM", String.format(pt, "%.0f%%", info.ramPct), fmtBytes(info.ramUsedBytes), Modifier.weight(1f))
                PhoneKpiCell(Lucide.HardDrive.icon(), WcColors.Amber, "Espaço", String.format(pt, "%.0f%%", info.storagePct), "${fmtBytes(info.storageFreeBytes)} liv.", Modifier.weight(1f))
                PhoneKpiCell(Lucide.Wifi.icon(), WcColors.AccentText, "Rede", info.connType, info.wifiSpeedMbps?.let { "$it Mbps" } ?: info.localIp, Modifier.weight(1f))
            }
        }

        // Atalho direto para o Hub de Widgets
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(WcColors.Card)
                .border(1.dp, WcColors.Stroke, RoundedCornerShape(14.dp))
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenWidgetHub()
                }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(WcColors.Green.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Lucide.Sparkles.icon(), null, tint = WcColors.Green, modifier = Modifier.size(16.dp)) }
                Column {
                    Text("Hub de Widgets", color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("${WidgetCatalog.entries.size} widgets • tema e estilo individual", color = WcColors.Muted, fontSize = 11.sp)
                }
            }
            Text("Abrir →", color = WcColors.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        // Abas sublinhadas minimalistas com ícones (padrão V3 do PC)
        Row(
            Modifier.fillMaxWidth().border(0.dp, Color.Transparent),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PhoneTab.values().forEach { tab ->
                val active = activeTab == tab
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTab = tab
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        tab.icon.icon(strong = active),
                        contentDescription = tab.label,
                        tint = if (active) WcColors.AccentText else WcColors.Muted,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        tab.label,
                        color = if (active) WcColors.Text else WcColors.Muted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Box(
                        Modifier.fillMaxWidth(0.75f).height(2.dp).clip(CircleShape)
                            .background(if (active) WcColors.Green else Color.Transparent),
                    )
                }
            }
        }

        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                (fadeIn(tween(190, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(tween(190, easing = FastOutSlowInEasing)) { if (forward) it / 16 else -it / 16 })
                    .togetherWith(fadeOut(tween(130)))
            },
            label = "phoneSubTab",
        ) { tab ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (tab) {
                    PhoneTab.Health -> PhoneHealthSection(info, context, pt)
                    PhoneTab.Network -> PhoneNetworkSection(info)
                    PhoneTab.Security -> PhoneSecuritySection(context)
                    PhoneTab.Tools -> PhoneUtilitiesSection(context)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PhoneKpiCell(icon: ImageVector, tint: Color, label: String, value: String, sub: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(16.dp))
        }
        Text(label, color = WcColors.Muted, fontSize = 10.sp)
        Text(value, color = WcColors.Text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(sub, color = WcColors.Muted, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PhoneHealthSection(info: PhoneHealthInfo, context: Context, pt: Locale) {
    val prefs = remember { context.getSharedPreferences("wr_mobile_prefs", Context.MODE_PRIVATE) }
    var alertEnabled by remember { mutableStateOf(prefs.getBoolean("bat_alert_on", false)) }
    var alertLimit by remember { mutableIntStateOf(prefs.getInt("bat_alert_limit", 85)) }

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.Battery.icon(), "Bateria & Temperatura", WcColors.Green)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Nível atual", color = WcColors.Muted, fontSize = 12.sp)
                Text("${info.batteryPct}%${if (info.charging) " • Carregando" else ""}", color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            SegmentBar(info.batteryPct.toFloat(), WcColors.Green)
            KV("Saúde", "${info.batteryHealth} (${info.batteryTech})")
            KV("Temperatura", String.format(pt, "%.1f °C", info.batteryTempC))
            KV("Voltagem", "${info.batteryVoltageMv} mV")
            HorizontalDivider(color = WcColors.Stroke)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Alerta de bateria saudável", color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Avisa em $alertLimit% ou se passar de 42 °C", color = WcColors.Muted, fontSize = 11.sp)
                }
                Switch(
                    checked = alertEnabled,
                    onCheckedChange = {
                        alertEnabled = it
                        prefs.edit().putBoolean("bat_alert_on", it).apply()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = WcColors.Green),
                )
            }
            if (alertEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(80, 85, 90).forEach { limit ->
                        val sel = alertLimit == limit
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (sel) WcColors.Green.copy(alpha = 0.2f) else WcColors.Subtle)
                                .border(1.dp, if (sel) WcColors.Green else WcColors.Stroke, RoundedCornerShape(8.dp))
                                .clickable {
                                    alertLimit = limit
                                    prefs.edit().putInt("bat_alert_limit", limit).apply()
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("$limit%", color = if (sel) WcColors.Green else WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.HardDrive.icon(), "Memória & Armazenamento", WcColors.Amber)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("RAM em uso", color = WcColors.Muted, fontSize = 12.sp)
                Text("${fmtBytes(info.ramUsedBytes)} / ${fmtBytes(info.ramTotalBytes)}", color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            SegmentBar(info.ramPct, WcColors.Purple)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Armazenamento", color = WcColors.Muted, fontSize = 12.sp)
                Text("${fmtBytes(info.storageFreeBytes)} livres de ${fmtBytes(info.storageTotalBytes)}", color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            SegmentBar(info.storagePct, WcColors.Amber)
        }
    }

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(Lucide.Smartphone.icon(), "Ficha do Aparelho", WcColors.Purple)
            KV("Modelo", info.deviceModel)
            KV("Sistema", info.androidVersion)
            KV("Núcleos de CPU", "${info.cpuCores} threads")
            KV("Tela", info.screenInfo)
        }
    }
}

@Composable
private fun PhoneNetworkSection(info: PhoneHealthInfo) {
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var cfPing by remember { mutableStateOf<Long?>(null) }
    var googlePing by remember { mutableStateOf<Long?>(null) }

    fun runPing() {
        testing = true
        scope.launch {
            cfPing = measureTcpPing("1.1.1.1")
            googlePing = measureTcpPing("8.8.8.8")
            testing = false
        }
    }

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.Wifi.icon(), "Diagnóstico de Rede", WcColors.AccentText)
            KV("Conexão", info.connType)
            KV("IP Local", info.localIp)
            info.wifiSpeedMbps?.let { KV("Link Wi-Fi", "$it Mbps") }
            HorizontalDivider(color = WcColors.Stroke)
            KV("Ping Cloudflare (1.1.1.1)", cfPing?.let { "$it ms" } ?: "—")
            KV("Ping Google (8.8.8.8)", googlePing?.let { "$it ms" } ?: "—")
            Button(
                onClick = ::runPing,
                enabled = !testing,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(if (testing) "Medindo latência…" else "Medir Ping Agora", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PhoneSecuritySection(context: Context) {
    val store = remember { SecureStore(context) }
    var accounts by remember { mutableStateOf(store.loadTotp()) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var copiedMsg by remember { mutableStateOf<String?>(null) }

    // Gerador de senhas
    var length by remember { mutableFloatStateOf(16f) }
    var upper by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf(generateStrongPassword(16, true, true, true)) }

    // Nova conta 2FA
    var newLabel by remember { mutableStateOf("") }
    var newSecret by remember { mutableStateOf("") }
    var totpError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick = System.currentTimeMillis()
        }
    }

    val (strength, strengthColor) = passwordStrengthLabel(password)

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.Key.icon(), "Gerador de Senhas Fortes", WcColors.Green)
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WcColors.Subtle)
                    .border(1.dp, WcColors.Stroke, RoundedCornerShape(12.dp)).padding(12.dp),
            ) {
                Text(password, color = WcColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Tamanho: ${length.roundToInt()} caracteres", color = WcColors.Muted, fontSize = 12.sp)
                Text(strength, color = strengthColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = length,
                onValueChange = {
                    length = it
                    password = generateStrongPassword(it.roundToInt(), upper, digits, symbols)
                },
                valueRange = 10f..32f,
                colors = SliderDefaults.colors(thumbColor = WcColors.Green, activeTrackColor = WcColors.Green),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChip("A-Z", upper) { upper = !upper; password = generateStrongPassword(length.roundToInt(), upper, digits, symbols) }
                ToggleChip("0-9", digits) { digits = !digits; password = generateStrongPassword(length.roundToInt(), upper, digits, symbols) }
                ToggleChip("@#$", symbols) { symbols = !symbols; password = generateStrongPassword(length.roundToInt(), upper, digits, symbols) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { password = generateStrongPassword(length.roundToInt(), upper, digits, symbols) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Gerar outra") }
                Button(
                    onClick = {
                        copyToClipboard(context, "Senha Whale Rocket", password)
                        copiedMsg = "Senha copiada!"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Lucide.Copy.icon(), null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar", fontWeight = FontWeight.Bold)
                }
            }
            copiedMsg?.let { Text(it, color = WcColors.Green, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    val secondsLeft = 30 - ((tick / 1000L) % 30L).toInt()
    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.Shield.icon(), "Autenticador 2FA (Offline)", WcColors.Purple)
            Text("Códigos guardados cifrados no Android Keystore deste aparelho.", color = WcColors.Muted, fontSize = 11.5.sp)

            if (accounts.isNotEmpty()) {
                accounts.forEach { acc ->
                    val code = computeTotp(acc.secretBase32, tick) ?: "------"
                    val formatted = if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(WcColors.Subtle)
                            .clickable {
                                copyToClipboard(context, acc.label, code)
                                copiedMsg = "Código de ${acc.label} copiado!"
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.label, color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(formatted, color = WcColors.AccentText, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${secondsLeft}s", color = if (secondsLeft <= 5) WcColors.Rose else WcColors.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            IconButton(onClick = {
                                val next = accounts.filterNot { it.id == acc.id }
                                accounts = next
                                store.saveTotp(next)
                            }) {
                                Icon(Lucide.Trash.icon(), "Remover", tint = WcColors.Muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                HorizontalDivider(color = WcColors.Stroke)
            }

            OutlinedTextField(
                value = newLabel,
                onValueChange = { newLabel = it },
                label = { Text("Conta (ex: GitHub, Google)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = newSecret,
                onValueChange = { newSecret = it; totpError = null },
                label = { Text("Chave secreta Base32") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            totpError?.let { Text(it, color = WcColors.Rose, fontSize = 11.5.sp) }
            Button(
                onClick = {
                    val label = newLabel.trim()
                    val secret = newSecret.trim()
                    if (label.isEmpty() || decodeBase32(secret) == null) {
                        totpError = "Informe um nome e uma chave Base32 válida."
                        return@Button
                    }
                    val next = accounts + TotpAccount(UUID.randomUUID().toString(), label, secret)
                    accounts = next
                    store.saveTotp(next)
                    newLabel = ""
                    newSecret = ""
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp),
            ) {
                Text("Adicionar Conta 2FA", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PhoneUtilitiesSection(context: Context) {
    val haptic = LocalHapticFeedback.current
    var modeMinutes by remember { mutableIntStateOf(25) }
    var secondsLeft by remember { mutableIntStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }
    var qrResult by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(running) {
        while (running && secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
            if (secondsLeft == 0) {
                running = false
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    }

    val mins = secondsLeft / 60
    val secs = secondsLeft % 60
    val formatted = String.format(Locale.US, "%02d:%02d", mins, secs)

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SectionTitle(Lucide.Timer.icon(), "Modo Foco / Pomodoro", WcColors.Purple)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(25 to "Foco 25m", 5 to "Pausa 5m", 15 to "Longa 15m").forEach { (m, label) ->
                    ToggleChip(label, modeMinutes == m) {
                        modeMinutes = m
                        running = false
                        secondsLeft = m * 60
                    }
                }
            }
            Text(formatted, color = WcColors.Text, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { running = false; secondsLeft = modeMinutes * 60 },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Zerar") }
                Button(
                    onClick = {
                        if (secondsLeft == 0) secondsLeft = modeMinutes * 60
                        running = !running
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) { Text(if (running) "Pausar" else "Iniciar", fontWeight = FontWeight.Bold) }
            }
        }
    }

    WcCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(Lucide.QrCode.icon(), "Leitor de QR Code Rápido", WcColors.AccentText)
            Text("Leia links, redes Wi-Fi ou textos sem anúncios.", color = WcColors.Muted, fontSize = 12.sp)
            Button(
                onClick = {
                    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                    GmsBarcodeScanning.getClient(context, options).startScan()
                        .addOnSuccessListener { qrResult = it.rawValue }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E), contentColor = Color(0xFF052E16)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Icon(Lucide.QrCode.icon(strong = true), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Escanear QR Code", fontWeight = FontWeight.Bold)
            }
            qrResult?.let { result ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(WcColors.Subtle)
                        .border(1.dp, WcColors.Stroke, RoundedCornerShape(10.dp)).padding(10.dp),
                ) {
                    Text(result, color = WcColors.Text, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { copyToClipboard(context, "QR Code", result) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Lucide.Copy.icon(), null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar conteúdo")
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, title: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        }
        Text(title, color = WcColors.Text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun KV(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = WcColors.Muted, fontSize = 12.sp)
        Text(value, color = WcColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (selected) WcColors.Green.copy(alpha = 0.18f) else WcColors.Subtle)
            .border(1.dp, if (selected) WcColors.Green else WcColors.Stroke, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (selected) WcColors.Green else WcColors.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
