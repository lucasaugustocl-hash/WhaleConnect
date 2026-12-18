package app.whalerocket.connect

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Wake-on-LAN: o celular manda o "pacote mágico" pela rede local e o PC (se aceitar) liga.
 * Não passa pelo servidor do Whale Connect: ele não está rodando com o PC desligado.
 */
object WakeOnLan {
    private val MAC = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")

    fun isValidMac(s: String): Boolean = MAC.matches(s.trim())

    /** 6 bytes 0xFF seguidos de 16 repetições do MAC (102 bytes). Nulo se o MAC for inválido. */
    fun magicPacket(mac: String): ByteArray? {
        if (!isValidMac(mac)) return null
        val bytes = mac.trim().split(':', '-').map { it.toInt(16).toByte() }.toByteArray()
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (r in 0 until 16) System.arraycopy(bytes, 0, packet, 6 + r * 6, 6)
        return packet
    }

    /**
     * Endereços de difusão a tentar: o geral e o da sub-rede de cada endereço do PC
     * (assumindo máscara 255.255.255.0, a mais comum em casa).
     */
    fun broadcastTargets(hosts: List<String>): List<String> {
        val out = linkedSetOf("255.255.255.255")
        for (h in hosts) {
            val p = h.split('.')
            if (p.size == 4 && PairingLink.isPrivateIpv4(h)) out.add("${p[0]}.${p[1]}.${p[2]}.255")
        }
        return out.toList()
    }

    /** Envia o pacote (portas 9 e 7). Chame fora da thread principal. Retorna se algum envio funcionou. */
    fun send(mac: String, hosts: List<String>): Boolean {
        val packet = magicPacket(mac) ?: return false
        var any = false
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                for (target in broadcastTargets(hosts)) {
                    for (port in intArrayOf(9, 7)) {
                        try {
                            socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(target), port))
                            any = true
                        } catch (_: Exception) {
                            // tenta o próximo endereço
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return false
        }
        return any
    }
}
