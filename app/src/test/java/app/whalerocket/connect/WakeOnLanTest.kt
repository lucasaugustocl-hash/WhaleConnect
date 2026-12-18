package app.whalerocket.connect

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOnLanTest {
    @Test
    fun pacote_magico_tem_102_bytes_e_formato_correto() {
        val p = WakeOnLan.magicPacket("AA:BB:CC:01:02:0F")!!
        assertEquals(102, p.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), p[i])
        val mac = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 1, 2, 0x0F)
        for (r in 0 until 16) assertArrayEquals(mac, p.copyOfRange(6 + r * 6, 12 + r * 6))
    }

    @Test
    fun aceita_hifen_e_recusa_mac_invalido() {
        assertTrue(WakeOnLan.isValidMac("aa-bb-cc-01-02-0f"))
        assertFalse(WakeOnLan.isValidMac("AA:BB:CC:01:02"))
        assertFalse(WakeOnLan.isValidMac("ZZ:BB:CC:01:02:0F"))
        assertFalse(WakeOnLan.isValidMac(""))
        assertNull(WakeOnLan.magicPacket("lixo"))
    }

    @Test
    fun difusao_da_sub_rede() {
        assertEquals(
            listOf("255.255.255.255", "192.168.0.255", "10.1.2.255"),
            WakeOnLan.broadcastTargets(listOf("192.168.0.10", "10.1.2.3", "8.8.8.8")),
        )
    }

    @Test
    fun snapshot_traz_mac_so_se_for_valido() {
        val ok = Snapshot.parse(kotlinx.serialization.json.Json.parseToJsonElement("""{"host":{"mac":"AA:BB:CC:01:02:0F"}}""") as kotlinx.serialization.json.JsonObject)
        assertEquals("AA:BB:CC:01:02:0F", ok.mac)
        val bad = Snapshot.parse(kotlinx.serialization.json.Json.parseToJsonElement("""{"host":{"mac":"lixo"}}""") as kotlinx.serialization.json.JsonObject)
        assertNull(bad.mac)
    }
}
