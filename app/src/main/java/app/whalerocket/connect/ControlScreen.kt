package app.whalerocket.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay

/** O que a pessoa pediu e ainda precisa confirmar. */
private data class Ask(val action: String, val args: String, val question: String)

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** Pede biometria ou PIN do aparelho. Sem bloqueio de tela configurado, não libera. */
private fun authenticate(activity: Activity, title: String, onOk: () -> Unit, onFail: (String?) -> Unit) {
    val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    if (!keyguard.isDeviceSecure) {
        onFail("Ative um bloqueio de tela (PIN ou biometria) no celular para usar esta ação.")
        return
    }
    val builder = BiometricPrompt.Builder(activity).setTitle(title).setSubtitle("Confirme que é você")
    if (Build.VERSION.SDK_INT >= 30) {
        builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    } else {
        @Suppress("DEPRECATION")
        builder.setDeviceCredentialAllowed(true)
    }
    builder.build().authenticate(
        CancellationSignal(),
        activity.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onFail(null)
        },
    )
}

@Composable
fun ControlScreen(
    state: UiState,
    onCommand: (String, String) -> Unit,
    onCancel: () -> Unit,
    onLoadPlans: () -> Unit,
    onLoadProcesses: () -> Unit,
    onAuthStart: () -> Unit,
    onAuthEnd: (Boolean) -> Unit,
) {
    val control = state.control
    val access = control.access
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var ask by remember { mutableStateOf<Ask?>(null) }
    var warning by remember { mutableStateOf<String?>(null) }

    fun request(action: String, args: String = "", question: String = "${actionTitle(action)} o PC?") {
        warning = null
        val guard = guardFor(action)
        haptic.performHapticFeedback(
            if (guard == Guard.Biometric) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
        )
        if (guard == Guard.None) onCommand(action, args) else ask = Ask(action, args, question)
    }

    fun confirmed(a: Ask) {
        ask = null
        if (guardFor(a.action) != Guard.Biometric) {
            onCommand(a.action, a.args)
            return
        }
        val activity = context.activity() ?: return
        onAuthStart()
        authenticate(
            activity,
            actionTitle(a.action),
            onOk = {
                onCommand(a.action, a.args)
                onAuthEnd(true) // o app está voltando para a tela
            },
            onFail = { why ->
                warning = why
                val visible = (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false
                onAuthEnd(visible)
            },
        )
    }

    LaunchedEffect(access.can("power_plan"), state.conn) { onLoadPlans() }

    // Se a tela apagar, a conexão cai e o PC cancela o pedido: mantém acesa enquanto espera.
    val view = LocalView.current
    DisposableEffect(control.pending != null) {
        view.keepScreenOn = control.pending != null
        onDispose { view.keepScreenOn = false }
    }

    // O aviso flutua sobre a tela para os botões não saírem do lugar entre um toque e outro.
    val message = warning ?: control.feedback
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        toast = message
        if (message != null) {
            delay(if (warning != null) 6000L else 2500L)
            toast = null
        }
    }

    val on = state.conn == ConnState.Connected
    val pcName = state.pcs.firstOrNull { it.id == state.selectedId }?.name

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Header(pcName, on, access)

            val notice = when {
                !on -> "Sem conexão com o PC. Os botões voltam assim que ele responder."
                !access.supported -> "Atualize o Whale Rocket no PC para controlar pelo celular."
                access.perm == "read" -> "Este celular só pode acompanhar. Para controlar, abra WR Connect no PC e mude o nível."
                access.caps.isEmpty() -> "O controle remoto está desligado no PC."
                else -> null
            }
            notice?.let { Banner(it) }

            control.pending?.let { pending ->
                var left by remember(pending.id, pending.secs) { mutableIntStateOf((pending.secs ?: 0L).toInt()) }
                LaunchedEffect(pending.id, pending.secs) {
                    while (left > 0) {
                        delay(1000)
                        left -= 1
                    }
                }
                WcCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(pending.title, color = WcColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (pending.secs != null) {
                            Text("$left s", color = WcColors.Amber, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            if (pending.secs != null) "Mantenha esta tela aberta até o PC agir." else pending.text,
                            color = WcColors.Muted,
                            fontSize = 13.sp,
                        )
                        if (pending.cancelable) Chip("Cancelar", true, Modifier.fillMaxWidth(), WcColors.Rose, onCancel)
                    }
                }
            }

            Section("Som e mídia") {
                Tiles {
                    Tile(Lucide.VolumeDown, "Abaixar", on && access.can("volume")) { request("volume.down") }
                    Tile(Lucide.VolumeOff, "Silenciar", on && access.can("volume")) { request("volume.mute") }
                    Tile(Lucide.VolumeUp, "Aumentar", on && access.can("volume")) { request("volume.up") }
                }
                Tiles {
                    Tile(Lucide.SkipBack, "Anterior", on && access.can("media")) { request("media.prev") }
                    Tile(Lucide.Play, "Tocar / pausar", on && access.can("media"), tint = WcColors.AccentText) { request("media.play") }
                    Tile(Lucide.SkipForward, "Próxima", on && access.can("media")) { request("media.next") }
                }
            }

            Section("Atalhos") {
                ActionRow(Lucide.Lock, "Bloquear a tela", "Para voltar, o Windows pede a senha.", on && access.can("lock")) {
                    request("lock")
                }
                Divider()
                RowTitle(Lucide.Gamepad, "Modo Gamer", "Prepara o PC para jogar.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Ligar", on && access.can("gamer"), Modifier.weight(1f), WcColors.AccentText) { request("gamer.on") }
                    Chip("Desligar", on && access.can("gamer"), Modifier.weight(1f)) { request("gamer.off") }
                }
            }

            if (control.plans.isNotEmpty()) {
                Section("Desempenho", "Plano de energia do Windows") {
                    control.plans.forEach { plan -> PlanRow(plan, on) { request("power.plan", plan.guid) } }
                }
            }

            Section("Energia", "Reiniciar e desligar pedem sua digital ou PIN") {
                Tiles {
                    Tile(Lucide.Moon, "Suspender", on && access.can("sleep")) { request("sleep", question = "Suspender o PC?") }
                    Tile(Lucide.Restart, "Reiniciar", on && access.can("restart"), tint = WcColors.Amber) { request("restart") }
                    Tile(Lucide.Power, "Desligar", on && access.can("shutdown"), tint = WcColors.Rose) { request("shutdown") }
                }
            }

            Section("Manutenção") {
                ActionRow(Lucide.Sparkles, "Limpeza Rocket", "Apaga arquivos temporários. A Lixeira fica como está.", on && access.can("clean")) {
                    request("clean.run", question = "Limpar os arquivos temporários do PC? A Lixeira não é esvaziada.")
                }
                Divider()
                ActionRow(Lucide.List, "Programas abertos", "Veja o que está pesando e feche o que travou.", on && access.can("process")) {
                    onLoadProcesses()
                }
                control.processes.forEach { process ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(process.name, color = WcColors.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(fmtBytes(process.memBytes) + " de memória", color = WcColors.Muted, fontSize = 11.sp)
                        }
                        if (process.protected) {
                            Text("Protegido", color = WcColors.Muted, fontSize = 11.sp)
                        } else {
                            Chip("Fechar", on, tint = WcColors.Rose) {
                                request("process.kill", process.pid.toString(), "Fechar ${process.name}? O que não foi salvo se perde.")
                            }
                        }
                    }
                }
            }
        }

        toast?.let { Toast(it, Modifier.align(Alignment.BottomCenter)) }
    }

    ask?.let { a ->
        AlertDialog(
            onDismissRequest = { ask = null },
            containerColor = WcColors.Card,
            title = { Text(actionTitle(a.action), color = WcColors.Text) },
            text = { Text(a.question, color = WcColors.Muted) },
            confirmButton = { TextButton(onClick = { confirmed(a) }) { Text("Confirmar", color = WcColors.Rose) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Voltar", color = WcColors.Text) } },
        )
    }
}

@Composable
private fun Header(pcName: String?, connected: Boolean, access: Access) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Controle", color = WcColors.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(pcName ?: "Seu PC", color = WcColors.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val (label, color) = when {
            !connected -> "Desconectado" to WcColors.Amber
            access.perm == "full" -> "Acesso completo" to WcColors.AccentText
            access.perm == "basic" -> "Acesso básico" to WcColors.AccentText
            else -> "Só leitura" to WcColors.Muted
        }
        Row(
            Modifier.clip(CircleShape).background(WcColors.Card).border(1.dp, WcColors.Stroke, CircleShape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Text(label, color = WcColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Banner(text: String) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(WcColors.Amber.copy(alpha = 0.12f))
            .border(1.dp, WcColors.Amber.copy(alpha = 0.35f), shape).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Lucide.Info.icon(), null, tint = WcColors.Amber, modifier = Modifier.size(18.dp))
        Text(text, color = WcColors.Text, fontSize = 13.sp)
    }
}

/** Título fora do cartão, como os grupos do app do PC. */
@Composable
private fun Section(title: String, hint: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(title, color = WcColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            hint?.let { Text(it, color = WcColors.Muted, fontSize = 12.sp) }
        }
        WcCard { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } }
    }
}

@Composable
private fun Tiles(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun RowScope.Tile(icon: Lucide, label: String, enabled: Boolean, tint: Color = WcColors.Text, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.weight(1f).clip(shape).background(WcColors.Subtle).border(1.dp, WcColors.Stroke, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .heightIn(min = 76.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Icon(icon.icon(), null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, color = WcColors.Text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RowTitle(icon: Lucide, title: String, hint: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(WcColors.Subtle), contentAlignment = Alignment.Center) {
            Icon(icon.icon(), null, tint = WcColors.AccentText, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = WcColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(hint, color = WcColors.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ActionRow(icon: Lucide, title: String, hint: String, enabled: Boolean, onClick: () -> Unit) {
    RowTitle(
        icon, title, hint,
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f),
    )
}

@Composable
private fun Chip(label: String, enabled: Boolean, modifier: Modifier = Modifier, tint: Color = WcColors.Text, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.clip(shape).background(WcColors.Subtle).border(1.dp, WcColors.Stroke, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PlanRow(plan: PlanItem, connected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (plan.active) WcColors.Subtle else Color.Transparent)
            .border(1.dp, if (plan.active) WcColors.AccentText.copy(alpha = 0.5f) else WcColors.Stroke, shape)
            .selectable(selected = plan.active, enabled = connected && !plan.active, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(plan.name, color = WcColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (plan.active) Icon(Lucide.Check.icon(strong = true), "Em uso", tint = WcColors.AccentText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(WcColors.Stroke))
}

@Composable
private fun Toast(text: String, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Text(
        text,
        color = WcColors.Text,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp).shadow(10.dp, shape).clip(shape)
            .background(WcColors.Subtle).border(1.dp, WcColors.Stroke, shape).padding(horizontal = 16.dp, vertical = 11.dp),
    )
}
