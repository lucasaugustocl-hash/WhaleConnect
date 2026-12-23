package app.whalerocket.connect

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ConnState { Idle, Connecting, Connected, Reconnecting }

data class UiState(
    val pcs: List<PcRecord> = emptyList(),
    val selectedId: String? = null,
    val conn: ConnState = ConnState.Idle,
    val snapshot: Snapshot? = null,
    val cpuHist: List<Float> = emptyList(),
    val gpuHist: List<Float> = emptyList(),
    val ramHist: List<Float> = emptyList(),
    val message: String? = null,
    val pairingWait: Boolean = false,
    /** Histórico do PC em uso; `historyTick` muda a cada leitura para a tela redesenhar. */
    val history: History = History(),
    val historyTick: Int = 0,
    val hardware: HardwareInfo? = null,
    val hardwareLoading: Boolean = false,
    val hardwareFailed: Boolean = false,
    val network: NetworkInfo? = null,
    val networkLoading: Boolean = false,
    val networkFailed: Boolean = false,
    val alerts: AlertSettings = AlertSettings(),
    val sessions: List<GameSummary> = emptyList(),
    /** Id de um tema ou "pc" (seguir o tema do PC). */
    val themeChoice: String = WcThemes.DEFAULT_ID,
    /** Último tema informado pelo PC. */
    val pcTheme: String? = null,
    val layout: LayoutConfig = LayoutConfig(),
    val profiles: List<LayoutProfile> = emptyList(),
    val notes: String = "",
    val countdown: Countdown = Countdown(),
    val widgets: WidgetSettings = WidgetSettings(),
    val textScale: Float = 1.0f,
    val control: ControlState = ControlState(),
) {
    val palette: WcPalette get() = WcThemes.resolve(themeChoice, pcTheme)
    val selected: PcRecord? get() = pcs.firstOrNull { it.id == selectedId } ?: pcs.firstOrNull()
}

private const val HISTORY = 40
private const val SAVE_EVERY_MS = 300_000L
private const val QUERY_TIMEOUT_MS = 30_000L

private fun List<Float>.pushed(v: Double?): List<Float> {
    val next = this + (v ?: this.lastOrNull()?.toDouble() ?: 0.0).toFloat()
    return if (next.size > HISTORY) next.takeLast(HISTORY) else next
}

fun friendlyError(code: String): String = when (code) {
    "no_pairing_open" -> "O código de pareamento expirou. Gere um novo QR no PC."
    "bad_code" -> "Código incorreto. Escaneie o QR de novo."
    "too_many" -> "Muitas tentativas. Aguarde um pouco e tente de novo."
    "denied" -> "O pareamento foi negado no PC."
    "network" -> "Não encontrei o PC. Confira se o celular está no mesmo Wi-Fi e se o Connect está ligado."
    "unknown_client" -> "Este celular foi removido do PC. Pareie de novo."
    else -> "Não foi possível concluir. Tente de novo."
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val local = LocalStore(app)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loop: Job? = null
    private var wanted = false

    private val engine = AlertEngine()
    private var tracker = SessionTracker()
    private var sender: ((String) -> Boolean)? = null
    private var signer: CommandSigner? = null

    /** A confirmação de biometria/PIN pode cobrir o app: nesse intervalo a conexão fica de pé. */
    private var authenticating = false
    private var lastSave = 0L
    private var hwJob: Job? = null
    private var netJob: Job? = null

    init {
        val pcs = store.load()
        val first = pcs.firstOrNull { it.id == local.loadSelectedPc() }?.id ?: pcs.firstOrNull()?.id
        _state.value = UiState(pcs = pcs, selectedId = first, alerts = local.loadAlerts(), themeChoice = local.loadThemeChoice(), pcTheme = local.loadPcTheme(),
            layout = local.loadLayout(), profiles = local.loadProfiles(), notes = local.loadNotes(), countdown = local.loadCountdown(), widgets = local.loadWidgetSettings(), textScale = local.loadTextScale())
        if (first != null) loadPcData(first)
    }

    /** Carrega o histórico e as sessões já guardadas do PC escolhido. */
    private fun loadPcData(id: String) {
        val now = System.currentTimeMillis()
        _state.update { it.copy(history = local.loadHistory(id, now), historyTick = 0, sessions = local.loadSessions(id), hardware = null, network = null) }
        tracker = SessionTracker()
        engine.reset()
    }

    private fun saveHistoryNow() {
        val id = _state.value.selected?.id ?: return
        local.saveHistory(id, _state.value.history)
        lastSave = System.currentTimeMillis()
    }

    /** O app foi para a frente: conecta. */
    fun onForeground() {
        wanted = true
        Foreground.visible = true
        val w = local.loadWidgetSettings()
        _state.update { it.copy(widgets = w) }
        if (w.keepAlive) MonitorService.sync(getApplication(), true)
        if (loop?.isActive != true) startLoop()
    }

    /** O app foi para segundo plano: desconecta (o PC deixa de enviar dados). */
    fun onBackground() {
        if (authenticating) return
        wanted = false
        Foreground.visible = false
        loop?.cancel()
        loop = null
        sender = null
        signer = null
        saveHistoryNow()
        _state.update { it.copy(conn = ConnState.Idle, control = ControlState()) }
    }

    fun beginAuth() {
        authenticating = true
    }

    /** `stillVisible = false`: a pessoa saiu do app durante a confirmação, então desconecta. */
    fun endAuth(stillVisible: Boolean) {
        authenticating = false
        if (!stillVisible) onBackground()
    }

    /** Manda um pedido ao PC, que confere o nível deste celular antes de fazer qualquer coisa. */
    fun sendCommand(action: String, args: String = "") {
        val send = sender
        val signed = signer?.command(action, args)
        if (send == null || signed == null) {
            _state.update { it.copy(control = it.control.copy(feedback = "Sem conexão com o PC.")) }
            return
        }
        val (id, text) = signed
        _state.update { it.copy(control = it.control.sent(id, action)) }
        if (!send(text)) _state.update { it.copy(control = it.control.on(CmdResult(id, "error", "Sem conexão com o PC."))) }
    }

    fun cancelPending() {
        val pending = _state.value.control.pending ?: return
        sender?.invoke(cancelMessage(pending.id))
    }

    fun requestPlans() {
        if (_state.value.control.access.can("power_plan")) sender?.invoke("""{"t":"get_power_plans"}""")
    }

    fun requestProcesses() {
        if (_state.value.control.access.can("process")) sender?.invoke("""{"t":"get_processes"}""")
    }

    /** Guarda o MAC que o PC informou, para conseguir ligá-lo mais tarde. */
    private fun rememberMac(mac: String?) {
        val pc = _state.value.selected ?: return
        if (mac == null || pc.mac == mac) return
        val list = _state.value.pcs.map { if (it.id == pc.id) it.copy(mac = mac) else it }
        store.save(list)
        _state.update { it.copy(pcs = list) }
    }

    /** Liga o PC pelo Wi-Fi (Wake-on-LAN). Só funciona se o PC aceita ser ligado pela rede. */
    fun wakePc() {
        val pc = _state.value.selected ?: return
        if (pc.mac == null) {
            _state.update { it.copy(message = "Ainda não sei o endereço da placa de rede deste PC. Conecte uma vez com o PC ligado.") }
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val ok = WakeOnLan.send(pc.mac, pc.hosts)
            _state.update {
                it.copy(message = if (ok) "Pedido enviado. Se o PC aceita ser ligado pela rede, ele liga em até 1 minuto." else "Não consegui enviar o pedido. Confira se o celular está no Wi-Fi de casa.")
            }
        }
    }

    fun select(id: String) {
        local.saveSelectedPc(id)
        saveHistoryNow()
        sender = null
        signer = null
        _state.update { it.copy(selectedId = id, snapshot = null, cpuHist = emptyList(), gpuHist = emptyList(), ramHist = emptyList(), control = ControlState()) }
        loadPcData(id)
        loop?.cancel()
        if (wanted) startLoop()
    }

    fun remove(id: String) {
        val left = _state.value.pcs.filterNot { it.id == id }
        store.save(left)
        local.forget(id)
        val removedSelected = _state.value.selected?.id == id
        _state.update {
            it.copy(pcs = left, selectedId = if (removedSelected) left.firstOrNull()?.id else it.selectedId, snapshot = if (removedSelected) null else it.snapshot)
        }
        if (removedSelected) {
            left.firstOrNull()?.id?.let { loadPcData(it) } ?: _state.update { it.copy(history = History(), sessions = emptyList(), hardware = null, network = null) }
            loop?.cancel()
            if (wanted && left.isNotEmpty()) startLoop()
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun setThemeChoice(choice: String) {
        if (!WcThemes.isValidChoice(choice)) return
        local.saveThemeChoice(choice)
        _state.update { it.copy(themeChoice = choice) }
    }

    fun setWidgetSettings(s: WidgetSettings) {
        val n = s.sanitized()
        local.saveWidgetSettings(n)
        _state.update { it.copy(widgets = n) }
        MonitorService.sync(getApplication(), n.keepAlive)
        viewModelScope.launch { Widgets.refresh(getApplication(), force = true) }
    }

    fun setTextScale(v: Float) {
        val s = TextScales.clamp(v)
        local.saveTextScale(s)
        _state.update { it.copy(textScale = s) }
    }

    fun setLayout(c: LayoutConfig) {
        val n = c.normalized()
        local.saveLayout(n)
        _state.update { it.copy(layout = n) }
    }

    fun saveProfile(name: String) {
        val list = _state.value.profiles.saved(name, _state.value.layout)
        local.saveProfiles(list)
        _state.update { it.copy(profiles = list) }
    }

    fun deleteProfile(name: String) {
        val list = _state.value.profiles.filterNot { it.name == name }
        local.saveProfiles(list)
        _state.update { it.copy(profiles = list) }
    }

    fun setNotes(text: String) {
        val t = text.take(2000)
        local.saveNotes(t)
        _state.update { it.copy(notes = t) }
    }

    fun setCountdown(c: Countdown) {
        local.saveCountdown(c)
        _state.update { it.copy(countdown = c) }
    }

    fun updateAlerts(settings: AlertSettings) {
        local.saveAlerts(settings)
        _state.update { it.copy(alerts = settings) }
        if (!settings.enabled) engine.reset()
    }

    /** Pede a ficha do PC (a primeira vez pode levar alguns segundos). */
    fun requestHardware() {
        val send = sender ?: return
        if (_state.value.hardwareLoading) return
        _state.update { it.copy(hardwareLoading = true, hardwareFailed = false) }
        send("""{"t":"get_hardware"}""")
        hwJob?.cancel()
        hwJob = viewModelScope.launch {
            delay(QUERY_TIMEOUT_MS)
            _state.update { if (it.hardwareLoading) it.copy(hardwareLoading = false, hardwareFailed = true) else it }
        }
    }

    /** Pede a rede e a latência do PC. */
    fun requestNetwork() {
        val send = sender ?: return
        if (_state.value.networkLoading) return
        _state.update { it.copy(networkLoading = true, networkFailed = false) }
        send("""{"t":"get_network"}""")
        netJob?.cancel()
        netJob = viewModelScope.launch {
            delay(QUERY_TIMEOUT_MS)
            _state.update { if (it.networkLoading) it.copy(networkLoading = false, networkFailed = true) else it }
        }
    }

    fun pairFromText(raw: String?) {
        val link = raw?.let { PairingLink.parse(it) }
        if (link == null) {
            _state.update { it.copy(message = "Esse QR não é do Whale Rocket Mobile. Escaneie o QR mostrado no PC, em WR Connect.") }
            return
        }
        _state.update { it.copy(pairingWait = true, message = null) }
        viewModelScope.launch {
            val name = (Build.MODEL ?: "Celular Android").take(40)
            when (val r = Net.pair(link, name)) {
                is PairOutcome.Paired -> {
                    val list = _state.value.pcs.filterNot { it.id == r.record.id } + r.record
                    store.save(list)
                    _state.update {
                        it.copy(pcs = list, selectedId = r.record.id, pairingWait = false, message = "PC pareado! Conectando…", snapshot = null)
                    }
                    loadPcData(r.record.id)
                    loop?.cancel()
                    if (wanted) startLoop()
                }
                is PairOutcome.Failed -> _state.update { it.copy(pairingWait = false, message = friendlyError(r.code)) }
            }
        }
    }

    private fun startLoop() {
        val pc = _state.value.selected ?: return
        loop?.cancel()
        loop = viewModelScope.launch {
            var backoff = 1000L
            var first = true
            while (isActive) {
                _state.update { it.copy(conn = if (first) ConnState.Connecting else ConnState.Reconnecting) }
                first = false
                val end = Net.runSession(pc) { ev -> onEvent(ev) }
                sender = null
                signer = null
                _state.update {
                    // Se havia contagem ou aprovação em aberto, o PC cancela quando a conexão cai.
                    val lost = if (it.control.pending?.cancelable == true) "A conexão caiu: o pedido foi cancelado." else null
                    it.copy(hardwareLoading = false, networkLoading = false, control = ControlState(feedback = lost))
                }
                when (end) {
                    is LinkEnd.Refused -> {
                        if (end.code == "unknown_client") {
                            remove(pc.id)
                            _state.update { it.copy(message = friendlyError(end.code)) }
                        } else {
                            _state.update { it.copy(conn = ConnState.Idle, message = friendlyError(end.code)) }
                        }
                        return@launch
                    }
                    is LinkEnd.Bye -> {
                        val msg = when (end.reason) {
                            "revoked" -> "Este celular foi removido no PC."
                            "disabled" -> "O serviço WR Connect foi desligado no PC."
                            else -> "O PC encerrou a conexão."
                        }
                        if (end.reason == "revoked") {
                            remove(pc.id)
                            _state.update { it.copy(message = msg) }
                            return@launch
                        }
                        _state.update { it.copy(conn = ConnState.Reconnecting, message = msg) }
                        delay(8000)
                    }
                    is LinkEnd.Network -> {
                        _state.update { it.copy(conn = ConnState.Reconnecting) }
                        delay(backoff)
                        backoff = (backoff * 2).coerceAtMost(10_000)
                    }
                }
            }
        }
    }

    private fun onEvent(ev: LinkEvent) {
        when (ev) {
            is LinkEvent.Connected -> {
                sender = ev.send
                signer = ev.signer
                _state.update { it.copy(conn = ConnState.Connected, message = null, control = ControlState(access = ev.access, feedback = it.control.feedback)) }
            }
            is LinkEvent.Permissions -> _state.update { it.copy(control = it.control.withAccess(ev.access)) }
            is LinkEvent.Result -> {
                val action = _state.value.control.inFlight[ev.result.id]
                _state.update { it.copy(control = it.control.on(ev.result)) }
                // Atualiza só a lista que o pedido mudou.
                if (ev.result.status == "ok") {
                    if (action == "power.plan") requestPlans()
                    if (action == "process.kill") requestProcesses()
                }
            }
            is LinkEvent.Plans -> _state.update { it.copy(control = it.control.copy(plans = ev.plans)) }
            is LinkEvent.Processes -> _state.update { it.copy(control = it.control.copy(processes = ev.processes)) }
            is LinkEvent.Snap -> onSnapshot(ev.snapshot)
            is LinkEvent.Alert -> {
                // Os alertas fixos do PC só aparecem se você ligou essa opção (o celular tem os próprios limites).
                val st = _state.value.alerts
                if (!st.enabled || st.pcAlerts) Notifier.show(getApplication(), ev.message.ifBlank { "Alerta no PC." })
            }
            is LinkEvent.Hardware -> {
                hwJob?.cancel()
                _state.update { it.copy(hardware = ev.info ?: it.hardware, hardwareLoading = false, hardwareFailed = ev.info == null) }
            }
            is LinkEvent.Network -> {
                netJob?.cancel()
                _state.update { it.copy(network = ev.info ?: it.network, networkLoading = false, networkFailed = ev.info == null) }
            }
        }
    }

    private fun onSnapshot(s: Snapshot) {
        val now = System.currentTimeMillis()
        val cur = _state.value
        cur.history.add(Sample.from(s, now))

        val settings = cur.alerts
        for (msg in engine.evaluate(s, settings, now)) Notifier.show(getApplication(), msg)

        val done = tracker.observe(s.gaming, now)
        var sessions = cur.sessions
        if (done != null && done.durationMs >= 60_000L) {
            sessions = (sessions + done).takeLast(10)
            cur.selected?.id?.let { local.saveSessions(it, sessions) }
            if (settings.enabled && settings.gameEnd) {
                val fps = done.avgFps?.let { " — ${it.toInt()} FPS em média" } ?: ""
                Notifier.show(getApplication(), "Sessão de ${done.game} terminou (${fmtDuration(done.durationMs)})$fps.")
            }
        }
        if (now - lastSave > SAVE_EVERY_MS) saveHistoryNow()

        cur.selected?.let { local.saveWidgetData(WidgetData.from(s, it.name, now)) }
        viewModelScope.launch { Widgets.refresh(getApplication()) }

        val pcTheme = s.theme
        if (pcTheme != null && pcTheme != cur.pcTheme) local.savePcTheme(pcTheme)

        _state.update {
            it.copy(
                pcTheme = pcTheme ?: it.pcTheme,
                snapshot = s,
                cpuHist = it.cpuHist.pushed(s.cpuUsage),
                gpuHist = if (s.hasGpu) it.gpuHist.pushed(s.gpuUsage) else emptyList(),
                ramHist = it.ramHist.pushed(s.ramUsage),
                historyTick = it.historyTick + 1,
                sessions = sessions,
            )
        }
    }
}
