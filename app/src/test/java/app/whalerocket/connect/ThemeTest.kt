package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun obj(text: String) = Json.parseToJsonElement(text) as JsonObject

    private val pcThemes = listOf("dark", "professional", "carbon", "emerald", "light", "purple", "ocean", "futuristic", "sunset", "aurora")

    @Test
    fun temasSaoOsMesmosDezDoPc() {
        assertEquals(pcThemes.sorted(), WcThemes.all.map { it.id }.sorted())
        assertEquals(5, WcThemes.all.count { it.group == "pro" })
        assertEquals(5, WcThemes.all.count { it.group == "creative" })
    }

    @Test
    fun soOClaroGelEClaro() {
        assertEquals(listOf("light"), WcThemes.all.filter { it.isLight }.map { it.id })
    }

    @Test
    fun textoLegivelEmTodosOsTemas() {
        // Contraste mínimo de 4,5:1 do texto principal sobre o fundo e sobre o cartão.
        for (p in WcThemes.all) {
            assertTrue("${p.id} fundo", contrast(p.text, p.bg) >= 4.5)
            assertTrue("${p.id} cartão", contrast(p.text, p.surface) >= 4.5)
            assertTrue("${p.id} texto de destaque", contrast(p.accentText, p.surface) >= 3.0)
            assertTrue("${p.id} secundário", contrast(p.muted, p.surface) >= 3.0)
        }
    }

    @Test
    fun coresDeEstadoLegiveisSobreOCartaoEmTodosOsTemas() {
        for (p in WcThemes.all) {
            assertTrue("${p.id} aviso", contrast(p.warn, p.surface) >= 3.0)
            assertTrue("${p.id} perigo", contrast(p.danger, p.surface) >= 3.0)
            assertTrue("${p.id} info", contrast(p.info, p.surface) >= 3.0)
            assertTrue("${p.id} destaque", contrast(p.accentUi, p.surface) >= 3.0)
        }
    }

    @Test
    fun tamanhoDoTextoFicaNosLimites() {
        assertEquals(0.85f, TextScales.clamp(0.1f), 0f)
        assertEquals(1.3f, TextScales.clamp(9f), 0f)
        assertEquals(1.0f, TextScales.clamp(Float.NaN), 0f)
        assertTrue(TextScales.options.all { it.second == TextScales.clamp(it.second) })
    }

    @Test
    fun resolverRespeitaEscolhaEPc() {
        assertEquals("ocean", WcThemes.resolve("ocean", "sunset").id)
        assertEquals("sunset", WcThemes.resolve(WcThemes.FOLLOW_PC, "sunset").id)
        // PC não informou ou informou algo que este app não conhece: cai no padrão.
        assertEquals("dark", WcThemes.resolve(WcThemes.FOLLOW_PC, null).id)
        assertEquals("dark", WcThemes.resolve(WcThemes.FOLLOW_PC, "holografico-novo").id)
        assertEquals("dark", WcThemes.resolve("lixo", "ocean").id)
        assertEquals("dark", WcThemes.resolve(null, null).id)
    }

    @Test
    fun escolhaValida() {
        assertTrue(WcThemes.isValidChoice("pc"))
        assertTrue(WcThemes.isValidChoice("aurora"))
        assertFalse(WcThemes.isValidChoice("minimal"))
        assertFalse(WcThemes.isValidChoice(""))
        assertFalse(WcThemes.isValidChoice(null))
    }

    @Test
    fun snapshotLeTemaDoPcSoSeConhecido() {
        assertEquals("aurora", Snapshot.parse(obj("""{"t":"snapshot","theme":"aurora"}""")).theme)
        assertNull(Snapshot.parse(obj("""{"t":"snapshot","theme":"desconhecido"}""")).theme)
        assertNull(Snapshot.parse(obj("""{"t":"snapshot"}""")).theme)
        assertNull(Snapshot.parse(obj("""{"t":"snapshot","theme":42}""")).theme)
    }

    private fun lum(c: Long): Double {
        fun ch(shift: Int): Double {
            val v = ((c shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    private fun contrast(a: Long, b: Long): Double {
        val l1 = lum(a)
        val l2 = lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }
}
