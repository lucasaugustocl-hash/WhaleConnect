package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    private fun obj(text: String) = Json.parseToJsonElement(text) as JsonObject

    private val goodFp = "a".repeat(64)

    @Test
    fun hmac_bate_com_o_vetor_oficial_rfc4231() {
        val mac = Crypto.hmac("Jefe".toByteArray(), "what do ya want for nothing?")
        val hex = mac.joinToString("") { "%02x".format(it) }
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", hex)
    }

    @Test
    fun verify_recusa_mac_errado_e_lixo() {
        val key = ByteArray(32) { it.toByte() }
        val ok = Crypto.hmacB64(key, "texto")
        assertTrue(Crypto.verify(key, "texto", ok))
        assertFalse(Crypto.verify(key, "outro", ok))
        assertFalse(Crypto.verify(key, "texto", "não é base64!!"))
    }

    @Test
    fun link_valido_do_qr() {
        val link = PairingLink.parse("whaleconnect://pair?v=1&h=192.168.0.10,10.0.0.5&p=47653&fp=$goodFp&c=abcd2345&n=PC%20da%20Ana")
        assertNotNull(link)
        assertEquals(listOf("192.168.0.10", "10.0.0.5"), link!!.hosts)
        assertEquals(47653, link.port)
        assertEquals("ABCD2345", link.code)
        assertEquals("PC da Ana", link.pcName)
    }

    @Test
    fun link_com_endereco_publico_ou_dado_invalido_e_recusado() {
        fun p(q: String) = PairingLink.parse("whaleconnect://pair?$q")
        assertNull(p("v=1&h=8.8.8.8&p=47653&fp=$goodFp&c=ABCD2345&n=x"))
        assertNull(p("v=1&h=192.168.0.10,8.8.8.8&p=47653&fp=$goodFp&c=ABCD2345&n=x"))
        assertNull(p("v=2&h=192.168.0.10&p=47653&fp=$goodFp&c=ABCD2345&n=x"))
        assertNull(p("v=1&h=192.168.0.10&p=0&fp=$goodFp&c=ABCD2345&n=x"))
        assertNull(p("v=1&h=192.168.0.10&p=47653&fp=curto&c=ABCD2345&n=x"))
        assertNull(p("v=1&h=192.168.0.10&p=47653&fp=$goodFp&c=123&n=x"))
        assertNull(p("v=1&h=999.1.1.1&p=47653&fp=$goodFp&c=ABCD2345&n=x"))
        assertNull(PairingLink.parse("https://exemplo.com/pair?v=1"))
        assertNull(PairingLink.parse("lixo"))
    }

    @Test
    fun enderecos_privados() {
        assertTrue(PairingLink.isPrivateIpv4("192.168.1.2"))
        assertTrue(PairingLink.isPrivateIpv4("172.16.0.1"))
        assertTrue(PairingLink.isPrivateIpv4("172.31.255.1"))
        assertTrue(PairingLink.isPrivateIpv4("10.20.30.40"))
        assertTrue(PairingLink.isPrivateIpv4("169.254.1.1"))
        assertFalse(PairingLink.isPrivateIpv4("172.32.0.1"))
        assertFalse(PairingLink.isPrivateIpv4("1.1.1.1"))
        assertFalse(PairingLink.isPrivateIpv4("exemplo.com"))
    }

    /** Lado do PC, escrito como no servidor Rust: S|cn|sn e A|sn|cn. */
    private fun serverHelloOk(key: ByteArray, cn: String, sn: String, wrongKey: Boolean = false): JsonObject {
        val k = if (wrongKey) ByteArray(32) { 9 } else key
        return buildJsonObject {
            put("t", "hello_ok")
            put("sn", sn)
            put("mac", Crypto.hmacB64(k, "S|$cn|$sn"))
        }
    }

    @Test
    fun handshake_completo() {
        val key = ByteArray(32) { (it * 3).toByte() }
        val cn = Crypto.nonceB64()
        val hs = Handshake("abc123", key, cn)
        val hello = obj(hs.hello())
        assertEquals("hello", hello.str("t"))
        assertEquals("abc123", hello.str("id"))
        assertEquals(cn, hello.str("cn"))

        val sn = Crypto.nonceB64()
        val step = hs.onMessage(serverHelloOk(key, cn, sn))
        assertTrue(step is Handshake.Step.Send)
        val auth = obj((step as Handshake.Step.Send).text)
        assertEquals("auth", auth.str("t"))
        // O servidor confere assim:
        assertTrue(Crypto.verify(key, "A|$sn|$cn", auth.str("mac")!!))

        val ready = hs.onMessage(obj("""{"t":"ready","interval":2000}"""))
        assertEquals(Handshake.Step.Ready(2000), ready)
    }

    @Test
    fun handshake_recusa_pc_que_nao_conhece_a_chave() {
        val key = ByteArray(32) { 1 }
        val cn = Crypto.nonceB64()
        val hs = Handshake("abc123", key, cn)
        val step = hs.onMessage(serverHelloOk(key, cn, Crypto.nonceB64(), wrongKey = true))
        assertEquals(Handshake.Step.Fail("bad_server_mac"), step)
    }

    @Test
    fun handshake_nao_aceita_ready_antes_da_autenticacao() {
        val hs = Handshake("abc123", ByteArray(32), Crypto.nonceB64())
        assertEquals(Handshake.Step.Fail("bad_response"), hs.onMessage(obj("""{"t":"ready","interval":2000}""")))
    }

    @Test
    fun handshake_repassa_erro_do_pc() {
        val hs = Handshake("x", ByteArray(32), "cn")
        assertEquals(Handshake.Step.Fail("unknown_client"), hs.onMessage(obj("""{"t":"error","e":"unknown_client"}""")))
    }

    @Test
    fun snapshot_do_servidor_com_gpu_nula() {
        val s = Snapshot.parse(
            obj(
                """{"t":"snapshot","seq":3,"ts":1764700000000,
                "host":{"name":"PC","os":"Windows 11 26300","uptime":10},
                "cpu":{"name":"CPU","usage":12.5,"clockMhz":null,"tempC":55.0,"cores":8},
                "gpu":null,
                "ram":{"usage":40.0,"usedBytes":4,"totalBytes":10},
                "disks":[{"mount":"C:\\","usage":60.0,"freeBytes":5,"totalBytes":10,"tempC":38.0}],
                "net":{"rx":1,"tx":2},"gaming":null,"battery":null}""",
            ),
        )
        assertEquals(3L, s.seq)
        assertEquals(12.5, s.cpuUsage!!, 0.0)
        assertNull(s.cpuClockMhz)
        assertFalse(s.hasGpu)
        assertEquals(1, s.disks.size)
        assertEquals(38.0, s.disks[0].tempC!!, 0.0)
        assertNull(s.batteryPercent)
    }

    @Test
    fun snapshot_incompleto_nao_quebra() {
        val s = Snapshot.parse(obj("""{"t":"snapshot"}"""))
        assertEquals("PC", s.hostName)
        assertNull(s.cpuUsage)
        assertTrue(s.disks.isEmpty())
    }
}
