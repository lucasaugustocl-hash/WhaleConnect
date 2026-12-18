package app.whalerocket.connect

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull

/** PC pareado (guardado cifrado no aparelho). */
@Serializable
data class PcRecord(
    val id: String,
    val name: String,
    val keyB64: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    /** MAC da placa de rede do PC (enviado pelo PC), usado para ligá-lo por Wake-on-LAN. */
    val mac: String? = null,
)

data class DiskInfo(val mount: String, val usage: Double?, val freeBytes: Long?, val totalBytes: Long?, val tempC: Double?)

data class Snapshot(
    val seq: Long,
    val ts: Long,
    val hostName: String,
    val os: String,
    val uptime: Long?,
    val cpuName: String?,
    val cpuUsage: Double?,
    val cpuClockMhz: Double?,
    val cpuTempC: Double?,
    val cpuCores: Int?,
    val hasGpu: Boolean,
    val gpuName: String?,
    val gpuUsage: Double?,
    val gpuVramUsedMb: Double?,
    val gpuVramTotalMb: Double?,
    val gpuTempC: Double?,
    val ramUsage: Double?,
    val ramUsedBytes: Double?,
    val ramTotalBytes: Double?,
    val disks: List<DiskInfo>,
    val netRx: Double?,
    val netTx: Double?,
    val batteryPercent: Double?,
    val batteryCharging: Boolean?,
    val gaming: GamingInfo? = null,
    val processes: List<ProcInfo> = emptyList(),
    val score: Int? = null,
    /** Id do tema que o app do PC está usando (só para "Seguir o tema do PC"). */
    val theme: String? = null,
    val mac: String? = null,
) {
    companion object {
        /** Lê um `snapshot` do PC. Campos ausentes viram nulos; nunca lança. */
        fun parse(m: JsonObject): Snapshot {
            val host = m.obj("host")
            val cpu = m.obj("cpu")
            val gpu = m.obj("gpu")
            val ram = m.obj("ram")
            val net = m.obj("net")
            val bat = m.obj("battery")
            val disks = (m["disks"] as? JsonArray)?.mapNotNull { (it as? JsonObject) }?.map {
                DiskInfo(it.str("mount") ?: "?", it.dbl("usage"), it.lng("freeBytes"), it.lng("totalBytes"), it.dbl("tempC"))
            } ?: emptyList()
            return Snapshot(
                seq = m.lng("seq") ?: 0,
                ts = m.lng("ts") ?: 0,
                hostName = host?.str("name") ?: "PC",
                os = host?.str("os") ?: "",
                uptime = host?.lng("uptime"),
                cpuName = cpu?.str("name"),
                cpuUsage = cpu?.dbl("usage"),
                cpuClockMhz = cpu?.dbl("clockMhz"),
                cpuTempC = cpu?.dbl("tempC"),
                cpuCores = cpu?.dbl("cores")?.toInt(),
                hasGpu = gpu != null,
                gpuName = gpu?.str("name"),
                gpuUsage = gpu?.dbl("usage"),
                gpuVramUsedMb = gpu?.dbl("vramUsedMb"),
                gpuVramTotalMb = gpu?.dbl("vramTotalMb"),
                gpuTempC = gpu?.dbl("tempC"),
                ramUsage = ram?.dbl("usage"),
                ramUsedBytes = ram?.dbl("usedBytes"),
                ramTotalBytes = ram?.dbl("totalBytes"),
                disks = disks,
                netRx = net?.dbl("rx"),
                netTx = net?.dbl("tx"),
                batteryPercent = bat?.dbl("percent"),
                batteryCharging = (bat?.get("charging") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullBool(),
                gaming = GamingInfo.parse(m.obj("gaming")),
                processes = (m["processes"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { p ->
                    p.str("name")?.let { ProcInfo(it, p.dbl("cpu"), p.dbl("memBytes")) }
                }?.take(5) ?: emptyList(),
                score = m.dbl("score")?.toInt()?.coerceIn(0, 100),
                theme = m.str("theme")?.takeIf { WcThemes.byId(it) != null },
                mac = host?.str("mac")?.takeIf { WakeOnLan.isValidMac(it) },
            )
        }
    }
}

private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullBool(): Boolean? =
    if (isString) null else content.toBooleanStrictOrNull()

/** Processo que mais pesa no PC (só nome, CPU e memória). */
data class ProcInfo(val name: String, val cpu: Double?, val memBytes: Double?)

/** Sessão de jogo em andamento (WR Gaming). */
data class GamingInfo(
    val game: String,
    val startedAt: Long?,
    val fps: Double?,
    val avgFps: Double?,
    val low1: Double?,
    val frametimeMs: Double?,
    val frametimes: List<Float>,
    val peakCpuTempC: Double?,
    val peakGpuTempC: Double?,
    val ramFreedMb: Double?,
) {
    companion object {
        fun parse(o: JsonObject?): GamingInfo? {
            if (o == null) return null
            return GamingInfo(
                game = o.str("game")?.takeIf { it.isNotBlank() } ?: "Jogo",
                startedAt = o.lng("startedAt"),
                fps = o.dbl("fps"),
                avgFps = o.dbl("avgFps"),
                low1 = o.dbl("low1"),
                frametimeMs = o.dbl("frametimeMs"),
                frametimes = (o["frametimes"] as? JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toFloatOrNull() }
                    ?.takeLast(60) ?: emptyList(),
                peakCpuTempC = o.dbl("peakCpuTempC"),
                peakGpuTempC = o.dbl("peakGpuTempC"),
                ramFreedMb = o.dbl("ramFreedMb"),
            )
        }
    }
}

data class HwGpu(val name: String, val vramBytes: Double?, val driver: String?)
data class HwDisk(val model: String, val type: String?, val bus: String?, val sizeBytes: Double?, val health: String?)
data class HwMonitor(val name: String, val resolution: String?, val refreshHz: Int?, val primary: Boolean)

/** Ficha do PC (mensagem `hardware`). */
data class HardwareInfo(
    val cpuName: String?,
    val cores: Int?,
    val threads: Int?,
    val maxClockMhz: Double?,
    val socket: String?,
    val gpus: List<HwGpu>,
    val ramTotalBytes: Double?,
    val ramModules: Int?,
    val ramType: String?,
    val ramSpeedMhz: Double?,
    val boardManufacturer: String?,
    val boardProduct: String?,
    val bios: String?,
    val osCaption: String?,
    val osBuild: String?,
    val disks: List<HwDisk>,
    val monitors: List<HwMonitor>,
) {
    companion object {
        fun parse(data: JsonObject?): HardwareInfo? {
            if (data == null) return null
            val cpu = data.obj("cpu")
            val ram = data.obj("ram")
            val board = data.obj("board")
            val os = data.obj("os")
            fun list(key: String) = (data[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
            return HardwareInfo(
                cpuName = cpu?.str("name"), cores = cpu?.dbl("cores")?.toInt(), threads = cpu?.dbl("threads")?.toInt(),
                maxClockMhz = cpu?.dbl("maxClockMhz"), socket = cpu?.str("socket"),
                gpus = list("gpus").map { HwGpu(it.str("name") ?: "GPU", it.dbl("vramBytes"), it.str("driver")) },
                ramTotalBytes = ram?.dbl("totalBytes"), ramModules = ram?.dbl("modules")?.toInt(), ramType = ram?.str("type"),
                ramSpeedMhz = ram?.dbl("speedMhz"),
                boardManufacturer = board?.str("manufacturer"), boardProduct = board?.str("product"), bios = board?.str("bios"),
                osCaption = os?.str("caption"), osBuild = os?.str("build"),
                disks = list("disks").map { HwDisk(it.str("model") ?: "Disco", it.str("type"), it.str("bus"), it.dbl("sizeBytes"), it.str("health")) },
                monitors = list("monitors").map {
                    HwMonitor(it.str("name") ?: "Monitor", it.str("resolution"), it.dbl("refreshHz")?.toInt(), (it["primary"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullBool() == true)
                },
            )
        }
    }
}

data class PingInfo(val label: String, val avgMs: Double?, val jitterMs: Double?, val lossPercent: Double?, val online: Boolean)

/** Rede do PC (mensagem `network`). */
data class NetworkInfo(
    val connected: Boolean?,
    val type: String?,
    val networkName: String?,
    val linkMbps: Double?,
    val wifiSignal: Double?,
    val wifiBand: String?,
    val pings: List<PingInfo>,
) {
    companion object {
        fun parse(data: JsonObject?): NetworkInfo? {
            if (data == null) return null
            return NetworkInfo(
                connected = (data["connected"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullBool(),
                type = data.str("type"), networkName = data.str("networkName"), linkMbps = data.dbl("linkMbps"),
                wifiSignal = data.dbl("wifiSignal"), wifiBand = data.str("wifiBand"),
                pings = (data["pings"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.map {
                    PingInfo(
                        it.str("label") ?: "?", it.dbl("avgMs"), it.dbl("jitterMs"), it.dbl("lossPercent"),
                        (it["online"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNullBool() == true,
                    )
                } ?: emptyList(),
            )
        }
    }
}
