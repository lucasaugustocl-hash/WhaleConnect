package app.whalerocket.connect

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    private fun snap(
        cpu: Double? = 10.0, cpuTemp: Double? = 50.0, gpuTemp: Double? = 50.0, ram: Double? = 40.0,
        disks: List<DiskInfo> = emptyList(), gaming: GamingInfo? = null,
    ) = Snapshot(
        1, 1, "PC", "Windows", 100, "CPU", cpu, 4000.0, cpuTemp, 8, true, "GPU", 10.0, 1.0, 8.0, gpuTemp,
        ram, 1.0, 16.0, disks, 100.0, 50.0, null, null, gaming,
    )

    private fun gaming(avg: Double? = 100.0, low: Double? = 80.0, cpu: Double? = 70.0, gpu: Double? = 65.0, name: String = "Valorant") =
        GamingInfo(name, 1000, 120.0, avg, low, 8.0, emptyList(), cpu, gpu, 0.0)

    /* ---------- Snapshot: campos novos ---------- */

    @Test
    fun snapshotLeJogoProcessosEScore() {
        val s = Snapshot.parse(
            obj(
                """{"t":"snapshot","processes":[{"name":"a.exe","cpu":5.5,"memBytes":100},{"name":"b.exe"}],"score":87,
                   "gaming":{"game":"CS2","startedAt":5,"fps":144,"avgFps":140,"low1":100,"frametimeMs":6.9,"frametimes":[6.1,7.2],"peakCpuTempC":80,"peakGpuTempC":70,"ramFreedMb":512}}""",
            ),
        )
        assertEquals(2, s.processes.size)
        assertEquals("a.exe", s.processes[0].name)
        assertEquals(5.5, s.processes[0].cpu!!, 0.001)
        assertNull(s.processes[1].cpu)
        assertEquals(87, s.score)
        assertEquals("CS2", s.gaming?.game)
        assertEquals(2, s.gaming?.frametimes?.size)
        assertEquals(80.0, s.gaming?.peakCpuTempC!!, 0.001)
    }

    @Test
    fun snapshotSemCamposNovosNaoQuebra() {
        val s = Snapshot.parse(obj("""{"t":"snapshot"}"""))
        assertNull(s.gaming)
        assertTrue(s.processes.isEmpty())
        assertNull(s.score)
        // Score fora da faixa é limitado; lixo vira nulo.
        assertEquals(100, Snapshot.parse(obj("""{"score":250}""")).score)
        assertNull(Snapshot.parse(obj("""{"score":"alto"}""")).score)
        assertNull(Snapshot.parse(obj("""{"gaming":null}""")).gaming)
    }

    @Test
    fun fichaERedeSaoLidas() {
        val hw = HardwareInfo.parse(
            obj(
                """{"cpu":{"name":"CPU X","cores":8,"threads":16,"maxClockMhz":4800,"socket":"AM5"},
                   "gpus":[{"name":"GPU Y","vramBytes":8589934592,"driver":"1.0"}],
                   "ram":{"totalBytes":17179869184,"modules":2,"type":"DDR5","speedMhz":6000},
                   "board":{"manufacturer":"ASUS","product":"B650","bios":"1.2"},"os":{"caption":"Windows 11","build":"26300"},
                   "disks":[{"model":"SSD","type":"SSD","bus":"NVMe","sizeBytes":1000000000000,"health":"Healthy"}],
                   "monitors":[{"name":"M","resolution":"1920x1080","refreshHz":144,"primary":true}]}""",
            ),
        )
        assertNotNull(hw)
        assertEquals(16, hw!!.threads)
        assertEquals("DDR5", hw.ramType)
        assertEquals(144, hw.monitors[0].refreshHz)
        assertTrue(hw.monitors[0].primary)
        assertNull(HardwareInfo.parse(null))

        val net = NetworkInfo.parse(
            obj("""{"connected":true,"type":"Wi-Fi","networkName":"Casa","linkMbps":866,"wifiSignal":80,"wifiBand":"5 GHz","pings":[{"label":"Google","avgMs":12.5,"lossPercent":0,"online":true},{"label":"X","online":false}]}"""),
        )!!
        assertEquals(true, net.connected)
        assertEquals(2, net.pings.size)
        assertEquals(12.5, net.pings[0].avgMs!!, 0.001)
        assertTrue(!net.pings[1].online)
        assertTrue(NetworkInfo.parse(obj("{}"))!!.pings.isEmpty())
    }

    /* ---------- Histórico ---------- */

    @Test
    fun historicoDeUmaHoraGuardaLeiturasEDescartaAsAntigas() {
        val h = History()
        val t0 = 1_000_000_000_000L
        for (i in 0 until 10) h.add(Sample(t0 + i * 2000L, cpu = i.toFloat()))
        val s = h.series(HistRange.Hour, Metric.CpuUsage, t0 + 20_000)
        assertEquals(10, s.size)
        assertEquals(9f, s.last().second, 0.001f)
        // Meia hora depois, uma leitura nova: as de 1h+ atrás saem da série detalhada.
        h.add(Sample(t0 + 3_700_000L, cpu = 50f))
        val later = h.series(HistRange.Hour, Metric.CpuUsage, t0 + 3_700_000L)
        assertTrue(later.none { it.first == t0 })
        assertEquals(50f, later.last().second, 0.001f)
    }

    @Test
    fun historicoDeUmDiaGuardaMediasPorMinuto() {
        val h = History()
        val t0 = 1_700_000_040_000L // início de um minuto
        // Minuto 1: valores 10 e 30 (média 20). Minuto 2 começa e fecha o primeiro.
        h.add(Sample(t0 + 1_000, cpu = 10f))
        h.add(Sample(t0 + 31_000, cpu = 30f))
        h.add(Sample(t0 + 61_000, cpu = 90f))
        val day = h.series(HistRange.Day, Metric.CpuUsage, t0 + 90_000)
        assertEquals(20f, day.first().second, 0.001f)
        assertEquals(90f, day.last().second, 0.001f)
    }

    @Test
    fun historicoSalvoEReaberto() {
        val h = History()
        val t0 = 1_700_000_040_000L
        for (i in 0 until 5) {
            h.add(Sample(t0 + i * 60_000L + 1000, cpu = 20f + i, cpuTemp = 50f, gpu = null))
        }
        h.add(Sample(t0 + 5 * 60_000L + 1000, cpu = 99f)) // fecha o minuto 5
        val text = h.toJson()
        val back = History.fromJson(text, t0 + 6 * 60_000L)
        val s = back.series(HistRange.Day, Metric.CpuUsage, t0 + 6 * 60_000L)
        assertEquals(5, s.size)
        assertEquals(20f, s[0].second, 0.1f)
        assertTrue(back.series(HistRange.Day, Metric.GpuUsage, t0 + 6 * 60_000L).isEmpty())
    }

    @Test
    fun arquivoDeHistoricoRuimNaoQuebra() {
        for (ruim in listOf(null, "", "isso não é json", "[]", """{"coarse":"x"}""", """{"coarse":[[1,2],["a"],null]}""")) {
            val h = History.fromJson(ruim, 1_700_000_000_000L)
            assertTrue(h.series(HistRange.Day, Metric.CpuUsage, 1_700_000_000_000L).isEmpty())
        }
        // Dados de mais de 24 h atrás são ignorados.
        val velho = History.fromJson("""{"coarse":[[1000,10,null,null,null,null,null,null]]}""", 1_700_000_000_000L)
        assertTrue(velho.series(HistRange.Day, Metric.CpuUsage, 1_700_000_000_000L).isEmpty())
    }

    @Test
    fun estatisticasEReducaoDePontos() {
        val pts = (0 until 1000).map { it.toLong() to it.toFloat() }
        val st = statsOf(pts)!!
        assertEquals(0f, st.min, 0.001f)
        assertEquals(999f, st.max, 0.001f)
        assertEquals(499.5f, st.avg, 0.01f)
        assertNull(statsOf(emptyList()))
        val small = downsample(pts, 100)
        assertEquals(100, small.size)
        assertTrue(small.zipWithNext().all { it.first.first < it.second.first })
        assertEquals(pts, downsample(pts, 5000))
    }

    /* ---------- Alertas ---------- */

    @Test
    fun alertaDeTemperaturaRespeitaLimiteEIntervalo() {
        val e = AlertEngine(cooldownMs = 300_000)
        val st = AlertSettings()
        assertTrue(e.evaluate(snap(cpuTemp = 80.0), st, 0).isEmpty())
        val first = e.evaluate(snap(cpuTemp = 92.0), st, 1_000)
        assertEquals(1, first.size)
        assertTrue(first[0].contains("92"))
        assertTrue(e.evaluate(snap(cpuTemp = 95.0), st, 60_000).isEmpty()) // dentro dos 5 min
        assertEquals(1, e.evaluate(snap(cpuTemp = 95.0), st, 400_000).size)
    }

    @Test
    fun limiteConfiguravelMudaQuandoAvisa() {
        val e = AlertEngine()
        val st = AlertSettings(cpuTemp = AlertRule(true, 70))
        assertEquals(1, e.evaluate(snap(cpuTemp = 75.0), st, 0).size)
        val e2 = AlertEngine()
        assertTrue(e2.evaluate(snap(cpuTemp = 75.0), AlertSettings(cpuTemp = AlertRule(true, 80)), 0).isEmpty())
        assertTrue(AlertEngine().evaluate(snap(cpuTemp = 99.0), AlertSettings(cpuTemp = AlertRule(false, 70)), 0).isEmpty())
        assertTrue(AlertEngine().evaluate(snap(cpuTemp = 99.0), AlertSettings(enabled = false), 0).isEmpty())
    }

    @Test
    fun usoAltoSoAvisaDepoisDeAlgunsSegundosSeguidos() {
        val e = AlertEngine(sustained = 3)
        val st = AlertSettings(cpuUsage = AlertRule(true, 90))
        assertTrue(e.evaluate(snap(cpu = 99.0), st, 0).isEmpty())
        assertTrue(e.evaluate(snap(cpu = 99.0), st, 2000).isEmpty())
        assertTrue(e.evaluate(snap(cpu = 20.0), st, 4000).isEmpty()) // quebrou a sequência
        assertTrue(e.evaluate(snap(cpu = 99.0), st, 6000).isEmpty())
        assertTrue(e.evaluate(snap(cpu = 99.0), st, 8000).isEmpty())
        assertEquals(1, e.evaluate(snap(cpu = 99.0), st, 10000).size)
    }

    @Test
    fun discoCheioEMemoriaAvisamComNomeDoDisco() {
        val e = AlertEngine(sustained = 1)
        val s = snap(ram = 95.0, disks = listOf(DiskInfo("C:", 50.0, 1, 2, null), DiskInfo("D:", 93.0, 1, 2, null)))
        val msgs = e.evaluate(s, AlertSettings(), 0)
        assertTrue(msgs.any { it.contains("D:") && it.contains("93") })
        assertTrue(msgs.any { it.contains("RAM") })
        assertTrue(msgs.none { it.contains("C:") })
    }

    @Test
    fun leituraSemDadoNaoDisparaNada() {
        val e = AlertEngine(sustained = 1)
        assertTrue(e.evaluate(snap(cpu = null, cpuTemp = null, gpuTemp = null, ram = null), AlertSettings(cpuUsage = AlertRule(true, 50)), 0).isEmpty())
    }

    @Test
    fun configuracaoDeAlertasSalvaELidaComSeguranca() {
        val st = AlertSettings(enabled = false, cpuTemp = AlertRule(false, 75), ramUsage = AlertRule(true, 80), gameEnd = false, pcAlerts = true)
        assertEquals(st, AlertSettings.fromJson(st.toJson()))
        assertEquals(AlertSettings(), AlertSettings.fromJson(null))
        assertEquals(AlertSettings(), AlertSettings.fromJson("lixo"))
        // Limite fora da faixa volta ao padrão em vez de aceitar.
        val ruim = AlertSettings.fromJson("""{"cpuTemp":{"on":true,"limit":5},"ramUsage":{"on":true,"limit":9999}}""")
        assertEquals(AlertSettings().cpuTemp.limit, ruim.cpuTemp.limit)
        assertEquals(AlertSettings().ramUsage.limit, ruim.ramUsage.limit)
    }

    /* ---------- Sessões de jogo ---------- */

    @Test
    fun sessaoDeJogoGeraResumoQuandoOJogoFecha() {
        val t = SessionTracker()
        assertNull(t.observe(null, 0))
        assertNull(t.observe(gaming(avg = 100.0, low = 80.0, cpu = 70.0, gpu = 60.0), 1_000))
        assertTrue(t.active)
        assertNull(t.observe(gaming(avg = 120.0, low = 90.0, cpu = 85.0, gpu = 60.0), 2_000))
        val done = t.observe(null, 3_600_000)!!
        assertEquals("Valorant", done.game)
        assertEquals(120.0, done.avgFps!!, 0.001)
        assertEquals(85.0, done.peakCpuTempC!!, 0.001)
        assertEquals(3_599_000L, done.durationMs)
        assertTrue(!t.active)
        assertNull(t.observe(null, 3_700_000)) // não repete
    }

    @Test
    fun resumoDeSessaoFaltandoDadosNaoQuebra() {
        val t = SessionTracker()
        t.observe(gaming(avg = null, low = null, cpu = null, gpu = null), 10)
        val done = t.observe(null, 100_000)!!
        assertNull(done.avgFps)
        assertNull(done.peakGpuTempC)
    }

    @Test
    fun sessoesSalvasELidasEMantemSoAsUltimasDez() {
        val list = (0 until 12).map { GameSummary("J$it", it * 1000L, it * 1000L + 90_000, 100.0 + it, null, 70.0, null) }
        val back = parseSessions(list.toJson())
        assertEquals(10, back.size)
        assertEquals("J11", back.last().game)
        assertNull(back.last().low1)
        assertTrue(parseSessions("lixo").isEmpty())
        assertTrue(parseSessions(null).isEmpty())
    }

    @Test
    fun duracaoFormatada() {
        assertEquals("0 min", fmtDuration(-5))
        assertEquals("45 min", fmtDuration(45 * 60_000L))
        assertEquals("2 h 5 min", fmtDuration(125 * 60_000L))
    }
}
