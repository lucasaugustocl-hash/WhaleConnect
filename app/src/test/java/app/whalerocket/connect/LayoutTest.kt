package app.whalerocket.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private val ids get() = LayoutConfig().cards.map { it.id }

    @Test
    fun padraoMantemOPainelAtualELigaSoOsCardsDoPc() {
        val c = LayoutConfig()
        assertEquals(CardIds.all.map { it.first }, ids)
        assertTrue(c.pref(CardIds.CPU).enabled)
        assertFalse(c.pref(CardIds.CLOCK).enabled)
        assertFalse(c.pref(CardIds.NOTES).enabled)
        assertFalse(c.pref(CardIds.COUNTDOWN).enabled)
        assertTrue(c.cards.all { it.opacity == 100 && !it.noBackground })
    }

    @Test
    fun moverTrocaDeLugarEIgnoraAsPontas() {
        val c = LayoutConfig()
        val down = c.move(CardIds.GAMING, 1)
        assertEquals(CardIds.CPU, down.cards[0].id)
        assertEquals(CardIds.GAMING, down.cards[1].id)
        assertEquals(c, c.move(CardIds.GAMING, -1))
        assertEquals(c, c.move(CardIds.COUNTDOWN, 1))
        assertEquals(c, c.move("inexistente", 1))
    }

    @Test
    fun opacidadeFicaEntre15E100() {
        val c = LayoutConfig().update(CardIds.RAM) { it.copy(opacity = 3) }
        assertEquals(15, c.pref(CardIds.RAM).opacity)
        assertEquals(100, c.update(CardIds.RAM) { it.copy(opacity = 400) }.pref(CardIds.RAM).opacity)
    }

    @Test
    fun estiloAplicaOpacidadeSemMudarOrdemNemLigados() {
        val base = LayoutConfig().move(CardIds.GAMING, 1).update(CardIds.GPU) { it.copy(enabled = false, noBackground = true) }
        val m = base.withPreset(StylePreset.Minimal)
        assertEquals("minimal", m.preset)
        assertTrue(m.cards.all { it.opacity == 55 && !it.noBackground })
        assertEquals(base.cards.map { it.id }, m.cards.map { it.id })
        assertFalse(m.pref(CardIds.GPU).enabled)
    }

    @Test
    fun jsonVoltaIgualEQuebradoVoltaAoPadrao() {
        val c = LayoutConfig().move(CardIds.CPU, 1).update(CardIds.DISK) { it.copy(compact = true, opacity = 40) }
        assertEquals(c, LayoutConfig.fromJson(c.toJson()))
        assertEquals(LayoutConfig(), LayoutConfig.fromJson("{isso não é json"))
        assertEquals(LayoutConfig(), LayoutConfig.fromJson(null))
        assertEquals(LayoutConfig(), LayoutConfig.fromJson(""))
    }

    @Test
    fun leituraDescartaIdDesconhecidoERepetidoEAcrescentaFaltante() {
        val text = """{"cards":[{"id":"cpu-card","opacity":50},{"id":"cpu-card","opacity":20},{"id":"card-do-futuro"},{"id":"ram-card","opacity":2}],"preset":"xyz"}"""
        val c = LayoutConfig.fromJson(text)
        assertEquals(CardIds.all.size, c.cards.size)
        assertEquals(CardIds.CPU, c.cards[0].id)
        assertEquals(50, c.cards[0].opacity)
        assertEquals(CardIds.RAM, c.cards[1].id)
        assertEquals(15, c.cards[1].opacity)
        assertEquals(ids.toSet(), c.cards.map { it.id }.toSet())
        assertEquals("app", c.preset)
    }

    @Test
    fun perfisLimitadosACincoComNomeLimpo() {
        var list = emptyList<LayoutProfile>()
        for (i in 1..7) list = list.saved("Perfil $i", LayoutConfig())
        assertEquals(5, list.size)
        assertEquals(list, list.saved("   ", LayoutConfig()))
        val changed = LayoutConfig().move(CardIds.GAMING, 1)
        val replaced = list.saved("  Perfil   2 ", changed)
        assertEquals(5, replaced.size)
        assertEquals(changed, replaced.first { it.name == "Perfil 2" }.config)
        assertEquals(24, cleanName("x".repeat(60)).length)
    }

    @Test
    fun perfisSobrevivemAoJsonEIgnoramLixo() {
        val list = listOf(LayoutProfile("Jogo", LayoutConfig().move(CardIds.CPU, 1)))
        assertEquals(list, parseProfiles(list.toJson()))
        assertEquals(emptyList<LayoutProfile>(), parseProfiles("[[["))
        assertEquals(emptyList<LayoutProfile>(), parseProfiles(null))
    }

    @Test
    fun importarSoAceitaLayoutValido() {
        val c = LayoutConfig().move(CardIds.CPU, 1)
        assertEquals(c, LayoutConfig.parseOrNull("  " + c.toJson() + "\n"))
        assertEquals(null, LayoutConfig.parseOrNull("qualquer coisa"))
        assertEquals(null, LayoutConfig.parseOrNull(""))
        assertEquals(null, LayoutConfig.parseOrNull(null))
    }

    @Test
    fun dataDaContagemRejeitaDiaInexistente() {
        assertTrue(parseDateMs("25/12/2026") != null)
        assertEquals(null, parseDateMs("31/02/2026"))
        assertEquals(null, parseDateMs("amanhã"))
        assertEquals(null, parseDateMs(""))
    }

    @Test
    fun contagemRegressiva() {
        val now = 1_000_000_000L
        assertEquals("faltam 3 d 4 h", countdownText(now + 3 * 86_400_000L + 4 * 3_600_000L, now))
        assertEquals("faltam 2 h 10 min", countdownText(now + 2 * 3_600_000L + 10 * 60_000L, now))
        assertEquals("faltam 5 min", countdownText(now + 5 * 60_000L, now))
        assertEquals("agora", countdownText(now + 20_000L, now))
        assertEquals("passou há 1 d 0 h", countdownText(now - 86_400_000L, now))
        assertEquals(Countdown(), Countdown.fromJson("lixo"))
        val c = Countdown("Viagem", 123L)
        assertEquals(c, Countdown.fromJson(c.toJson()))
        assertFalse(Countdown().isSet)
    }
}
