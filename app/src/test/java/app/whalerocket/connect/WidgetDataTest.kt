package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDataTest {
    private fun snap(text: String) = Snapshot.parse(Json.parseToJsonElement(text) as JsonObject)

    @Test
    fun resumoPegaODiscoMaisCheioENaoLevaDadosSensiveis() {
        val s = snap(
            """{"t":"snapshot","host":{"name":"PC","uptime":7200},"cpu":{"usage":40,"tempC":61},"gpu":{"usage":10,"tempC":0},
            "ram":{"usage":50,"usedBytes":8,"totalBytes":16},"disks":[{"mount":"C:","usage":60},{"mount":"D:","usage":91}],
            "net":{"rx":5,"tx":6},"processes":[{"name":"segredo.exe","cpu":1,"memBytes":1}],"battery":{"percent":80,"charging":true}}""",
        )
        val d = WidgetData.from(s, "Meu PC", 1000L)
        assertEquals("D:", d.diskMount)
        assertEquals(91.0, d.disk!!, 0.0)
        assertEquals(61.0, d.cpuTempC!!, 0.0)
        assertNull(d.gpuTempC) // 0 °C = sem sensor
        assertEquals(7200L, d.uptime)
        assertFalse(d.toJson().contains("segredo"))
    }

    @Test
    fun dadoAntigoOuDoFuturoContaComoOffline() {
        val d = WidgetData(ts = 100_000L)
        assertFalse(d.isStale(100_000L + 5_000L))
        assertTrue(d.isStale(100_000L + WIDGET_STALE_MS + 1))
        assertTrue(d.isStale(50_000L)) // relógio voltou no tempo
        assertTrue(WidgetData().isStale(100_000L)) // nunca recebeu nada
    }

    @Test
    fun jsonVoltaIgualELixoViraNulo() {
        val d = WidgetData(ts = 5, pcName = "X", cpu = 1.5, hasGpu = true)
        assertEquals(d, WidgetData.fromJson(d.toJson()))
        assertNull(WidgetData.fromJson("{lixo"))
        assertNull(WidgetData.fromJson(null))
    }

    @Test
    fun ajustesFicamNosLimites() {
        assertEquals(15, WidgetSettings(opacity = 0).sanitized().opacity)
        assertEquals(100, WidgetSettings(opacity = 999).sanitized().opacity)
        val s = WidgetSettings(opacity = 60, noBackground = true, keepAlive = true)
        assertEquals(s, WidgetSettings.fromJson(s.toJson()))
        assertEquals(WidgetSettings(), WidgetSettings.fromJson("???"))
        assertEquals(15, WidgetSettings.fromJson("""{"opacity":1}""").opacity)
    }
}
