package app.whalerocket.connect

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/*
 * Canal de comandos (proto 2, seção 10 do PROTOCOLO.md). Só lógica, sem Android: o celular pede
 * e o PC decide — nada aqui libera algo que o PC não tenha permitido.
 */

/** O que o PC deixa este celular fazer. `supported = false` é um PC antigo, só de leitura. */
data class Access(val supported: Boolean = false, val perm: String = "read", val caps: Set<String> = emptySet()) {
    fun can(cap: String) = cap in caps

    companion object {
        fun parse(msg: JsonObject): Access {
            val perm = msg.str("perm") ?: return Access()
            val caps = (msg["caps"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            return Access(true, perm, caps.toSet())
        }
    }
}

data class CmdResult(val id: String, val status: String, val msg: String, val secs: Long? = null) {
    val final get() = status != "pending" && status != "needs_approval"

    companion object {
        fun parse(msg: JsonObject): CmdResult? {
            val id = msg.str("id") ?: return null
            val status = msg.str("status") ?: return null
            return CmdResult(id, status, msg.str("msg") ?: "", msg.lng("secs"))
        }
    }
}

data class PlanItem(val guid: String, val name: String, val active: Boolean)

data class ProcItem(val pid: Long, val name: String, val memBytes: Double, val cpu: Double, val protected: Boolean)

private fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

fun parsePlans(msg: JsonObject): List<PlanItem> = msg.list("data").mapNotNull {
    PlanItem(it.str("guid") ?: return@mapNotNull null, it.str("name") ?: return@mapNotNull null, it.flag("active"))
}

fun parseProcesses(msg: JsonObject): List<ProcItem> = msg.list("data").mapNotNull {
    ProcItem(
        pid = it.lng("pid") ?: return@mapNotNull null,
        name = it.str("name") ?: return@mapNotNull null,
        memBytes = it.dbl("memBytes") ?: 0.0,
        cpu = it.dbl("cpu") ?: 0.0,
        protected = it.flag("protected"),
    )
}

/** Assina os pedidos de uma conexão; a sequência só cresce. */
class CommandSigner(private val key: ByteArray, private val sn: String, private val cn: String) {
    private var seq = 0L

    /** Devolve (id do pedido, mensagem pronta). */
    @Synchronized
    fun command(action: String, args: String = ""): Pair<String, String> {
        seq += 1
        val id = "c$seq"
        val text = buildJsonObject {
            put("t", "cmd")
            put("id", id)
            put("seq", seq)
            put("action", action)
            put("args", args)
            put("mac", Crypto.hmacB64(key, "K|$sn|$cn|$seq|$action|$args"))
        }.toString()
        return id to text
    }
}

fun cancelMessage(id: String): String = buildJsonObject {
    put("t", "cmd_cancel")
    put("id", id)
}.toString()

/** Quanto o celular exige antes de mandar o pedido. */
enum class Guard { None, Confirm, Biometric }

fun guardFor(action: String): Guard = when (action) {
    "restart", "shutdown", "process.kill" -> Guard.Biometric
    "sleep", "clean.run" -> Guard.Confirm
    else -> Guard.None
}

fun actionTitle(action: String): String = when (action) {
    "volume.up" -> "Aumentar volume"
    "volume.down" -> "Diminuir volume"
    "volume.mute" -> "Mudo"
    "media.play" -> "Tocar ou pausar"
    "media.next" -> "Próxima faixa"
    "media.prev" -> "Faixa anterior"
    "lock" -> "Bloquear a tela"
    "gamer.on" -> "Ligar o Modo Gamer"
    "gamer.off" -> "Desligar o Modo Gamer"
    "power.plan" -> "Trocar o plano de energia"
    "sleep" -> "Suspender"
    "restart" -> "Reiniciar"
    "shutdown" -> "Desligar"
    "clean.run" -> "Limpeza Rocket"
    "process.kill" -> "Encerrar programa"
    else -> "Comando"
}

data class QuickAction(val action: String, val label: String)

/** Botões do widget de controle: só ações do nível Básico e sem risco. */
val QuickActions: List<QuickAction> = listOf(
    QuickAction("volume.down", "Vol −"),
    QuickAction("volume.mute", "Mudo"),
    QuickAction("volume.up", "Vol +"),
    QuickAction("media.play", "Play"),
    QuickAction("lock", "Bloquear"),
)

data class PendingCmd(val id: String, val title: String, val text: String, val secs: Long?, val cancelable: Boolean)

data class ControlState(
    val access: Access = Access(),
    val plans: List<PlanItem> = emptyList(),
    val processes: List<ProcItem> = emptyList(),
    val pending: PendingCmd? = null,
    val feedback: String? = null,
    /** id → ação, dos pedidos ainda sem resposta final. */
    val inFlight: Map<String, String> = emptyMap(),
) {
    fun sent(id: String, action: String): ControlState = copy(inFlight = inFlight + (id to action), feedback = null)

    fun on(result: CmdResult): ControlState {
        val action = inFlight[result.id] ?: return this
        if (!result.final) {
            // Só dá para desistir do que ainda não começou no PC.
            val cancelable = result.status == "needs_approval" || result.secs != null
            return copy(pending = PendingCmd(result.id, actionTitle(action), result.msg, result.secs, cancelable))
        }
        val text = result.msg.ifBlank {
            when (result.status) {
                "ok" -> null
                "denied" -> "O PC recusou."
                "cancelled" -> "Cancelado."
                else -> "Não deu certo no PC."
            }
        }
        return copy(pending = pending?.takeIf { it.id != result.id }, inFlight = inFlight - result.id, feedback = text)
    }

    fun withAccess(next: Access): ControlState = copy(
        access = next,
        plans = if (next.can("power_plan")) plans else emptyList(),
        processes = if (next.can("process")) processes else emptyList(),
    )
}
