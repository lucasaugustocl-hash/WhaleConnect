package app.whalerocket.connect

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Formato do QR e do pareamento (ver PROTOCOLO.md no projeto Whale Rocket). */
const val PROTO_VERSION = 1

object Crypto {
    private val rng = SecureRandom()

    fun hmac(key: ByteArray, text: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(text.toByteArray(Charsets.UTF_8))
    }

    fun hmacB64(key: ByteArray, text: String): String =
        Base64.getEncoder().encodeToString(hmac(key, text))

    /** Confere o HMAC em tempo constante. */
    fun verify(key: ByteArray, text: String, macB64: String): Boolean {
        val expected = try {
            Base64.getDecoder().decode(macB64)
        } catch (_: IllegalArgumentException) {
            return false
        }
        return MessageDigest.isEqual(hmac(key, text), expected)
    }

    fun nonceB64(): String {
        val b = ByteArray(16)
        rng.nextBytes(b)
        return Base64.getEncoder().encodeToString(b)
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun b64Decode(s: String): ByteArray = Base64.getDecoder().decode(s)
    fun b64Encode(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
}

fun macHello(cn: String, sn: String) = "S|$cn|$sn"
fun macAuth(sn: String, cn: String) = "A|$sn|$cn"

/** Conteúdo do QR: whaleconnect://pair?v=1&h=ip1,ip2&p=porta&fp=sha256&c=CODIGO&n=Nome */
data class PairingLink(
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val code: String,
    val pcName: String,
) {
    companion object {
        private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        /** Só endereços da rede local: um QR malicioso não pode apontar para a internet. */
        fun isPrivateIpv4(host: String): Boolean {
            val m = IPV4.matchEntire(host) ?: return false
            val p = m.groupValues.drop(1).map { it.toInt() }
            if (p.any { it > 255 }) return false
            return p[0] == 10 ||
                (p[0] == 172 && p[1] in 16..31) ||
                (p[0] == 192 && p[1] == 168) ||
                (p[0] == 169 && p[1] == 254)
        }

        fun parse(raw: String): PairingLink? {
            val text = raw.trim()
            val prefix = "whaleconnect://pair?"
            if (!text.startsWith(prefix, ignoreCase = true)) return null
            val query = text.substring(prefix.length)
            val params = HashMap<String, String>()
            for (part in query.split('&')) {
                val i = part.indexOf('=')
                if (i <= 0) continue
                val k = part.substring(0, i)
                val v = try {
                    URLDecoder.decode(part.substring(i + 1), "UTF-8")
                } catch (_: IllegalArgumentException) {
                    return null
                }
                params[k] = v
            }
            if (params["v"] != PROTO_VERSION.toString()) return null
            val hosts = params["h"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return null
            if (hosts.isEmpty() || hosts.size > 8 || hosts.any { !isPrivateIpv4(it) }) return null
            val port = params["p"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val fp = params["fp"]?.lowercase()?.takeIf { it.matches(Regex("^[0-9a-f]{64}$")) } ?: return null
            val code = params["c"]?.uppercase()?.takeIf { it.matches(Regex("^[0-9A-Z]{8}$")) } ?: return null
            val name = (params["n"] ?: "PC").filter { !it.isISOControl() }.take(60).ifBlank { "PC" }
            return PairingLink(hosts, port, fp, code, name)
        }
    }
}

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toDoubleOrNull()
fun JsonObject.lng(key: String): Long? = dbl(key)?.toLong()
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

/** Mensagem de pareamento (primeira mensagem de uma conexão nova). */
fun pairMessage(code: String, deviceName: String): String = buildJsonObject {
    put("t", "pair")
    put("code", code)
    put("name", deviceName)
}.toString()

/**
 * Máquina de estados do início de uma sessão: hello → hello_ok (confere o MAC do PC)
 * → auth → ready. Não faz rede; só decide o que enviar. Fácil de testar.
 */
class Handshake(private val id: String, private val key: ByteArray, private val cn: String = Crypto.nonceB64()) {
    sealed interface Step {
        data class Send(val text: String) : Step
        data class Ready(val intervalMs: Long, val access: Access = Access()) : Step
        data class Fail(val code: String) : Step
        data object Wait : Step
    }

    private var sn: String? = null
    private var signer: CommandSigner? = null

    /** Disponível depois do `ready`. */
    fun signer(): CommandSigner? = signer

    fun hello(): String = buildJsonObject {
        put("t", "hello")
        put("id", id)
        put("cn", cn)
    }.toString()

    fun onMessage(msg: JsonObject): Step {
        return when (msg.str("t")) {
            "hello_ok" -> {
                val serverNonce = msg.str("sn") ?: return Step.Fail("bad_response")
                val mac = msg.str("mac") ?: return Step.Fail("bad_response")
                // O PC precisa provar que conhece a chave antes de mandarmos qualquer coisa.
                if (!Crypto.verify(key, macHello(cn, serverNonce), mac)) return Step.Fail("bad_server_mac")
                sn = serverNonce
                Step.Send(
                    buildJsonObject {
                        put("t", "auth")
                        put("mac", Crypto.hmacB64(key, macAuth(serverNonce, cn)))
                    }.toString(),
                )
            }
            "ready" -> {
                val serverNonce = sn ?: return Step.Fail("bad_response")
                signer = CommandSigner(key, serverNonce, cn)
                Step.Ready(msg.lng("interval") ?: 2000L, Access.parse(msg))
            }
            "error" -> Step.Fail(msg.str("e") ?: "error")
            else -> Step.Wait
        }
    }
}
