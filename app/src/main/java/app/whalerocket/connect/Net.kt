package app.whalerocket.connect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.TlsVersion
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume

/**
 * Confia somente no certificado do PC pareado: compara a impressão digital (SHA-256) recebida
 * pelo QR. Autoridades públicas não valem para este servidor.
 */
class PinnedTrustManager(private val fingerprint: String) : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Este app não aceita autenticação de cliente por certificado.")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("Sem certificado.")
        if (Crypto.sha256Hex(leaf.encoded) != fingerprint) {
            throw CertificateException("Impressão digital do PC diferente da pareada.")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

fun pinnedClient(fingerprint: String, readTimeoutMs: Long): OkHttpClient {
    val tm = PinnedTrustManager(fingerprint)
    val ctx = SSLContext.getInstance("TLSv1.3")
    ctx.init(null, arrayOf(tm), SecureRandom())
    val spec = ConnectionSpec.Builder(ConnectionSpec.RESTRICTED_TLS)
        .tlsVersions(TlsVersion.TLS_1_3)
        .build()
    return OkHttpClient.Builder()
        .sslSocketFactory(ctx.socketFactory, tm)
        .hostnameVerifier { _, _ -> true } // a identidade é a impressão digital, não o nome
        .connectionSpecs(listOf(spec))
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .build()
}

private val jsonParser = Json { ignoreUnknownKeys = true }

private fun parseObject(text: String): JsonObject? = try {
    jsonParser.parseToJsonElement(text) as? JsonObject
} catch (_: Exception) {
    null
}

sealed interface LinkEvent {
    /** `send` envia uma mensagem ao PC por esta conexão; comandos precisam ser assinados por `signer`. */
    data class Connected(
        val intervalMs: Long,
        val send: (String) -> Boolean = { false },
        val access: Access = Access(),
        val signer: CommandSigner? = null,
    ) : LinkEvent

    data class Permissions(val access: Access) : LinkEvent
    data class Result(val result: CmdResult) : LinkEvent
    data class Plans(val plans: List<PlanItem>) : LinkEvent
    data class Processes(val processes: List<ProcItem>) : LinkEvent
    data class Snap(val snapshot: Snapshot) : LinkEvent
    data class Alert(val kind: String, val message: String) : LinkEvent
    data class Hardware(val info: HardwareInfo?) : LinkEvent
    data class Network(val info: NetworkInfo?) : LinkEvent
}

sealed interface LinkEnd {
    /** Rede caiu, PC desligado ou fora do alcance: vale tentar de novo. */
    data class Network(val everConnected: Boolean) : LinkEnd

    /** O PC recusou (por exemplo, celular removido ou impressão digital inválida). */
    data class Refused(val code: String) : LinkEnd

    /** O PC avisou que encerrou (revoked, disabled, shutdown). */
    data class Bye(val reason: String) : LinkEnd
}

sealed interface PairOutcome {
    data class Paired(val record: PcRecord) : PairOutcome
    data class Failed(val code: String) : PairOutcome
}

object Net {
    /** Mantém a sessão com o PC até cair. Tenta cada endereço do PC em ordem. */
    suspend fun runSession(rec: PcRecord, onEvent: (LinkEvent) -> Unit): LinkEnd {
        val key = try {
            Crypto.b64Decode(rec.keyB64)
        } catch (_: IllegalArgumentException) {
            return LinkEnd.Refused("bad_key")
        }
        var last: LinkEnd = LinkEnd.Network(false)
        for (host in rec.hosts) {
            val end = runOne(rec, host, key, onEvent)
            if (end !is LinkEnd.Network || end.everConnected) return end
            last = end
        }
        return last
    }

    private suspend fun runOne(rec: PcRecord, host: String, key: ByteArray, onEvent: (LinkEvent) -> Unit): LinkEnd =
        suspendCancellableCoroutine { cont ->
            val client = pinnedClient(rec.fingerprint, 15_000)
            val hs = Handshake(rec.id, key)
            var ready = false
            var bye: String? = null
            var done = false

            fun finish(end: LinkEnd) {
                if (done) return
                done = true
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
                if (cont.isActive) cont.resume(end)
            }

            val request = Request.Builder().url("https://$host:${rec.port}/v1/stream").build()
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(hs.hello())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val msg = parseObject(text) ?: return
                    if (!ready) {
                        when (val step = hs.onMessage(msg)) {
                            is Handshake.Step.Send -> webSocket.send(step.text)
                            is Handshake.Step.Ready -> {
                                ready = true
                                onEvent(
                                    LinkEvent.Connected(step.intervalMs, { text -> webSocket.send(text) }, step.access, hs.signer()),
                                )
                            }
                            is Handshake.Step.Fail -> {
                                finish(LinkEnd.Refused(step.code))
                                webSocket.cancel()
                            }
                            Handshake.Step.Wait -> Unit
                        }
                        return
                    }
                    when (msg.str("t")) {
                        "snapshot" -> onEvent(LinkEvent.Snap(Snapshot.parse(msg)))
                        "alert" -> onEvent(LinkEvent.Alert(msg.str("kind") ?: "", msg.str("msg") ?: ""))
                        "hardware" -> onEvent(LinkEvent.Hardware(HardwareInfo.parse(msg.obj("data"))))
                        "network" -> onEvent(LinkEvent.Network(NetworkInfo.parse(msg.obj("data"))))
                        "perm" -> onEvent(LinkEvent.Permissions(Access.parse(msg)))
                        "cmd_res" -> CmdResult.parse(msg)?.let { onEvent(LinkEvent.Result(it)) }
                        "power_plans" -> onEvent(LinkEvent.Plans(parsePlans(msg)))
                        "process_list" -> onEvent(LinkEvent.Processes(parseProcesses(msg)))
                        "bye" -> bye = msg.str("reason") ?: "shutdown"
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    finish(bye?.let { LinkEnd.Bye(it) } ?: LinkEnd.Network(ready))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    finish(bye?.let { LinkEnd.Bye(it) } ?: LinkEnd.Network(ready))
                }
            })
            cont.invokeOnCancellation {
                ws.cancel()
                client.dispatcher.executorService.shutdown()
            }
        }

    /** Conecta, manda UM comando e desconecta (botões do widget). `null` = não alcancei o PC. */
    suspend fun sendOnce(rec: PcRecord, action: String): CmdResult? = coroutineScope {
        val answer = CompletableDeferred<CmdResult?>()
        val session = launch {
            var signer: CommandSigner? = null
            var send: (String) -> Boolean = { false }
            var sentId: String? = null
            runSession(rec) { ev ->
                when (ev) {
                    is LinkEvent.Connected -> {
                        signer = ev.signer
                        send = ev.send
                        val (id, text) = signer?.command(action) ?: return@runSession
                        sentId = id
                        send(text)
                    }
                    is LinkEvent.Result -> if (ev.result.id == sentId) answer.complete(ev.result)
                    else -> Unit
                }
            }
            answer.complete(null)
        }
        val result = withTimeoutOrNull(8_000) { answer.await() }
        session.cancel()
        result
    }

    /** Pareia com o PC do QR. O PC espera a sua aprovação por até 60 s. */
    suspend fun pair(link: PairingLink, deviceName: String): PairOutcome {
        var failure = "network"
        for (host in link.hosts) {
            when (val r = pairOne(link, host, deviceName)) {
                is PairOutcome.Paired -> return r
                is PairOutcome.Failed -> {
                    if (r.code != "network") return r
                    failure = r.code
                }
            }
        }
        return PairOutcome.Failed(failure)
    }

    private suspend fun pairOne(link: PairingLink, host: String, deviceName: String): PairOutcome =
        suspendCancellableCoroutine { cont ->
            val client = pinnedClient(link.fingerprint, 90_000)
            var done = false

            fun finish(r: PairOutcome) {
                if (done) return
                done = true
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
                if (cont.isActive) cont.resume(r)
            }

            val request = Request.Builder().url("https://$host:${link.port}/v1/stream").build()
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(pairMessage(link.code, deviceName))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val msg = parseObject(text) ?: return
                    when (msg.str("t")) {
                        "paired" -> {
                            val id = msg.str("id")
                            val key = msg.str("key")
                            if (id == null || key == null) {
                                finish(PairOutcome.Failed("bad_response"))
                            } else {
                                finish(
                                    PairOutcome.Paired(
                                        PcRecord(id, msg.str("pcName") ?: link.pcName, key, link.hosts, link.port, link.fingerprint),
                                    ),
                                )
                            }
                            webSocket.cancel()
                        }
                        "error" -> {
                            finish(PairOutcome.Failed(msg.str("e") ?: "error"))
                            webSocket.cancel()
                        }
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    finish(PairOutcome.Failed("network"))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    finish(PairOutcome.Failed("network"))
                }
            })
            cont.invokeOnCancellation {
                ws.cancel()
                client.dispatcher.executorService.shutdown()
            }
        }
}
