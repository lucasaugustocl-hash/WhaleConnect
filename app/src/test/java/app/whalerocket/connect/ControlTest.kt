package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject
    private val key = ByteArray(32) { it.toByte() }

    @Test
    fun pedidoLevaAssinaturaNoFormatoDoPcESequenciaCrescente() {
        val signer = CommandSigner(key, sn = "SN", cn = "CN")
        val (id1, first) = signer.command("volume.up")
        val (id2, second) = signer.command("process.kill", "100")
        val a = obj(first)
        assertEquals("cmd", a.str("t"))
        assertEquals(id1, a.str("id"))
        assertEquals(1L, a.lng("seq"))
        assertEquals("", a.str("args"))
        assertTrue(Crypto.verify(key, "K|SN|CN|1|volume.up|", a.str("mac")!!))
        val b = obj(second)
        assertEquals(2L, b.lng("seq"))
        assertTrue(Crypto.verify(key, "K|SN|CN|2|process.kill|100", b.str("mac")!!))
        assertTrue(id1 != id2)
    }

    @Test
    fun handshakeEntregaNivelBotoesEAssinador() {
        val hs = Handshake("id", key, "CN")
        assertNull(hs.signer())
        hs.onMessage(obj("""{"t":"hello_ok","sn":"SN","mac":"${Crypto.hmacB64(key, macHello("CN", "SN"))}"}"""))
        val ready = hs.onMessage(obj("""{"t":"ready","interval":2000,"proto":2,"perm":"basic","caps":["volume","lock"]}"""))
        ready as Handshake.Step.Ready
        assertEquals(Access(true, "basic", setOf("volume", "lock")), ready.access)
        val (_, text) = hs.signer()!!.command("lock")
        assertTrue(Crypto.verify(key, "K|SN|CN|1|lock|", obj(text).str("mac")!!))
    }

    @Test
    fun pcAntigoNaoTemControle() {
        val access = Access.parse(obj("""{"t":"ready","interval":2000}"""))
        assertFalse(access.supported)
        assertTrue(access.caps.isEmpty())
    }

    @Test
    fun andamentoAparecePodeCancelarESomeNoResultadoFinal() {
        var s = ControlState().sent("c1", "restart")
        s = s.on(CmdResult("c1", "needs_approval", "Confirme na tela do PC."))
        assertEquals("Reiniciar", s.pending!!.title)
        assertTrue(s.pending!!.cancelable)
        s = s.on(CmdResult("c1", "pending", "Reiniciar o PC em 30 s.", 30))
        assertEquals(30L, s.pending!!.secs)
        assertTrue(s.pending!!.cancelable)
        // Um volume no meio não apaga o aviso da contagem.
        s = s.sent("c2", "volume.up").on(CmdResult("c2", "ok", ""))
        assertEquals("c1", s.pending!!.id)
        s = s.on(CmdResult("c1", "cancelled", "Cancelado no PC."))
        assertNull(s.pending)
        assertEquals("Cancelado no PC.", s.feedback)
    }

    @Test
    fun limpezaEmAndamentoNaoTemCancelar() {
        val s = ControlState().sent("c1", "clean.run").on(CmdResult("c1", "pending", "Em andamento no PC."))
        assertFalse(s.pending!!.cancelable)
    }

    @Test
    fun recusaSemTextoGanhaUmaFraseEOkSilenciosoFicaQuieto() {
        assertNull(ControlState().sent("c1", "volume.up").on(CmdResult("c1", "ok", "")).feedback)
        assertEquals("O PC recusou.", ControlState().sent("c1", "lock").on(CmdResult("c1", "denied", "")).feedback)
    }

    @Test
    fun perderPermissaoLimpaAsListas() {
        val s = ControlState(
            access = Access(true, "full", setOf("process", "power_plan")),
            plans = listOf(PlanItem("g", "n", true)),
            processes = listOf(ProcItem(1, "a.exe", 10.0, 1.0, false)),
        ).withAccess(Access(true, "read", emptySet()))
        assertTrue(s.plans.isEmpty() && s.processes.isEmpty())
    }

    @Test
    fun leAsListasDoPc() {
        val plans = parsePlans(obj("""{"t":"power_plans","data":[{"guid":"g1","name":"Equilibrado","active":true}]}"""))
        assertEquals(listOf(PlanItem("g1", "Equilibrado", true)), plans)
        val procs = parseProcesses(obj("""{"t":"process_list","data":[{"pid":10,"name":"chrome.exe","memBytes":500,"cpu":2.5,"protected":false},{"name":"sem pid"}]}"""))
        assertEquals(listOf(ProcItem(10, "chrome.exe", 500.0, 2.5, false)), procs)
    }

    @Test
    fun confirmacaoEBiometriaNasPerigosas() {
        for (a in listOf("restart", "shutdown", "process.kill")) assertEquals(a, Guard.Biometric, guardFor(a))
        for (a in listOf("sleep", "clean.run")) assertEquals(a, Guard.Confirm, guardFor(a))
        for (a in listOf("volume.up", "volume.mute", "media.play", "lock", "gamer.on", "power.plan")) assertEquals(a, Guard.None, guardFor(a))
    }

    @Test
    fun widgetSoOfereceAcoesBasicasSemRisco() {
        assertTrue(QuickActions.isNotEmpty())
        for (a in QuickActions) assertEquals(a.action, Guard.None, guardFor(a.action))
    }
}
