package app.whalerocket.connect

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> vm.onForeground()
                    Lifecycle.Event.ON_STOP -> vm.onBackground()
                    else -> Unit
                }
            },
        )
        setContent {
            val ui by vm.state.collectAsStateWithLifecycle()
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * ui.textScale),
            ) { WcTheme(ui.palette) { AppRoot(vm) } }
        }
    }
}

/** Abas da tela principal (5 itens equilibrados; Celular primeiro, app funciona sem PC). */
enum class Tab(val label: String, val icon: Lucide) {
    Phone("Celular", Lucide.Smartphone),
    Panel("PC", Lucide.Radar),
    Control("Controle", Lucide.Sliders),
    History("Histórico", Lucide.ChartLine),
    Pc("Meu PC", Lucide.Cpu),
}

@Composable
private fun AppRoot(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    var showAlerts by rememberSaveable { mutableStateOf(false) }
    var showWidgetHub by rememberSaveable { mutableStateOf(false) }
    var addingPc by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.Phone) }
    var customizing by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = customizing || showAlerts || showWidgetHub) {
        when {
            showWidgetHub -> showWidgetHub = false
            showAlerts -> showAlerts = false
            else -> customizing = false
        }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val scan = {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { vm.pairFromText(it.rawValue) }
            .addOnFailureListener {
                vm.pairFromText(null) // cancelado ou sem Google Play Services: mostra a orientação
            }
        Unit
    }

    var launched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { launched = true }

    Box(Modifier.fillMaxSize().background(WcColors.Bg).statusBarsPadding().navigationBarsPadding()) {
        val needsPair = addingPc || (state.pcs.isEmpty() && tab != Tab.Phone)
        AnimatedVisibility(
            visible = launched,
            enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260, easing = FastOutSlowInEasing)),
        ) {
        Column(Modifier.fillMaxSize()) {
            state.message?.let { msg ->
                Box(Modifier.fillMaxWidth().background(WcColors.Subtle).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column {
                        Text(msg, color = WcColors.Amber, fontSize = 12.sp)
                        TextButton(onClick = { vm.dismissMessage() }) { Text("Ok", color = WcColors.Purple) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                if (needsPair) {
                    Box(Modifier.fillMaxSize()) {
                        PairScreen(state, onScan = scan, onPaste = { vm.pairFromText(it) })
                        if (addingPc && !state.pairingWait) {
                            TextButton(onClick = { addingPc = false }, modifier = Modifier.padding(8.dp)) { Text("Voltar") }
                        }
                        LaunchedEffect(state.pcs.size, state.pairingWait) {
                            if (addingPc && !state.pairingWait && state.pcs.isNotEmpty() && state.message?.startsWith("PC pareado") == true) {
                                addingPc = false
                                tab = Tab.Panel
                            }
                        }
                    }
                } else {
                    // Em tablet as telas de lista não esticam: ficam centralizadas com no máximo 720 dp.
                    val screenKey = when {
                        showWidgetHub -> "widget_hub"
                        showAlerts -> "alerts"
                        customizing && tab == Tab.Panel -> "customize"
                        else -> tab.name
                    }
                    AnimatedContent(
                        targetState = screenKey,
                        transitionSpec = {
                            (fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(210, easing = FastOutSlowInEasing)) { it / 28 })
                                .togetherWith(fadeOut(tween(140)))
                        },
                        label = "tabTransition",
                    ) { key ->
                        Box(if (key == Tab.Panel.name) Modifier.fillMaxSize() else Modifier.fillMaxHeight().widthIn(max = 720.dp)) {
                            when (key) {
                                "widget_hub" -> WidgetHubScreen(onBack = { showWidgetHub = false })
                                "alerts" -> Column(Modifier.fillMaxSize()) {
                                    TextButton(onClick = { showAlerts = false }, modifier = Modifier.padding(start = 8.dp, top = 6.dp)) {
                                        Text("← Voltar", color = WcColors.AccentText)
                                    }
                                    AlertsScreen(state, onChange = vm::updateAlerts)
                                }
                                "customize" -> CustomizeScreen(
                                    state, onChange = vm::setLayout, onSaveProfile = vm::saveProfile, onDeleteProfile = vm::deleteProfile,
                                    onWidgets = vm::setWidgetSettings,
                                    onExport = { text ->
                                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, text)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(send, "Exportar layout"))
                                    },
                                    onBack = { customizing = false },
                                )
                                Tab.Phone.name -> PhoneToolsScreen(
                                    onOpenSettings = { showSettings = true },
                                    onOpenWidgetHub = { showWidgetHub = true },
                                )
                                Tab.Panel.name -> Dashboard(
                                    state, onOpenSettings = { showSettings = true }, onSelectPc = vm::select,
                                    onCustomize = { customizing = true }, onNotes = vm::setNotes, onCountdown = vm::setCountdown,
                                    onWake = vm::wakePc, onOpenAlerts = { showAlerts = true },
                                )
                                Tab.Control.name -> ControlScreen(
                                    state, onCommand = vm::sendCommand, onCancel = vm::cancelPending,
                                    onLoadPlans = vm::requestPlans, onLoadProcesses = vm::requestProcesses,
                                    onAuthStart = vm::beginAuth, onAuthEnd = vm::endAuth,
                                )
                                Tab.History.name -> HistoryScreen(state)
                                Tab.Pc.name -> PcScreen(state, onLoadHardware = vm::requestHardware, onLoadNetwork = vm::requestNetwork)
                            }
                        }
                    }
                }
            }
            WcNavBar(tab) {
                addingPc = false
                showAlerts = false
                showWidgetHub = false
                tab = it
            }
        }
        }
        if (showSettings) {
            SettingsDialog(
                state,
                onDismiss = { showSettings = false },
                onSelect = vm::select,
                onRemove = vm::remove,
                onAddPc = { showSettings = false; addingPc = true },
                onTheme = vm::setThemeChoice,
                onTextScale = vm::setTextScale,
            )
        }
    }
}
