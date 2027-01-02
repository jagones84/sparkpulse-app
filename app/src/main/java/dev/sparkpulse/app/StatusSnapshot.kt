package dev.sparkpulse.app

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class StatusSnapshot(
    val timestamp: Long? = null,
    val host: String? = null,
    // What the host can actually report. The DGX server omits this block, so
    // every flag defaults to true and its UI is unchanged; the Windows agent
    // sets the flags it cannot satisfy, and the UI degrades honestly.
    val capabilities: Capabilities = Capabilities(),
    val gpu: GpuStatus = GpuStatus(),
    val memory: MemoryStatus = MemoryStatus(),
    val model: ModelStatus = ModelStatus(),
    val topProcesses: List<GpuProcess> = emptyList(),
    val gpuProcesses: List<GpuAppProcess> = emptyList(),
    val gpuGraphicsProcesses: List<GpuGraphicsProcess> = emptyList(),
    val uptimeSeconds: Long? = null,
    val cpu: CpuStatus = CpuStatus(),
    val network: IoRates = IoRates(),
    val disk: DiskStatus = DiskStatus(),
    val system: SystemInfo = SystemInfo()
)

/**
 * What a host can report. Absent block -> all true (the DGX contract).
 * The Windows agent sets a flag to false for anything it genuinely cannot
 * measure, and the shared UI then shows "not available" instead of a number
 * borrowed from the other host.
 */
data class Capabilities(
    val unifiedMemory: Boolean = true,
    // Per-process VRAM: the DGX reports it per compute process; the Windows
    // agent reports it from the GPU performance counters when the sum
    // reconciles with the device total. When false the UI hides the VRAM sort
    // instead of showing a dead column.
    val processVram: Boolean = true,
    val modelRouter: Boolean = true,
    val processPss: Boolean = true,
    val cpuTemp: Boolean = true,
    // Per-process GPU usage (nvidia-smi pmon SM column). DGX reports it as
    // unavailable (pmon prints "-"), Windows reports it. When false the UI
    // hides the GPU sort instead of showing a dead column.
    val processGpu: Boolean = true
)

data class CpuStatus(
    val utilization: Double? = null,
    val perCore: List<Double> = emptyList(),
    val count: Int? = null,
    val freqMhz: Double? = null,
    val freqMaxMhz: Double? = null,
    val temperatureC: Double? = null,
    val load: List<Double> = emptyList()
)

data class IoRates(
    val rxBps: Double? = null,
    val txBps: Double? = null,
    val readBps: Double? = null,
    val writeBps: Double? = null
)

data class DiskStatus(
    val usedGb: Double? = null,
    val totalGb: Double? = null,
    val readBps: Double? = null,
    val writeBps: Double? = null
)

data class SystemInfo(
    val os: String? = null,
    val arch: String? = null,
    val cpuName: String? = null
)

data class GpuStatus(
    val utilization: Double? = null,
    val temperatureC: Double? = null,
    val powerW: Double? = null,
    val totalPowerW: Double? = null,
    val clockMhz: Double? = null,
    val memClockMhz: Double? = null,
    val clockMaxMhz: Double? = null
)

data class GpuAppProcess(
    val pid: Long? = null,
    val name: String? = null,
    val cmdline: String? = null,
    val vramMib: Double? = null
)

data class GpuGraphicsProcess(
    val pid: Long? = null,
    val name: String? = null
)

data class MemoryStatus(
    val unifiedUsedGb: Double? = null,
    val unifiedTotalGb: Double? = null,
    val ramUsedGb: Double? = null,
    val ramTotalGb: Double? = null,
    // System-memory reconciliation (server-side): the reported processes
    // (top by PSS) plus an explicit rest bucket must add up to the used
    // total within reconcileToleranceGb.
    val systemUsedGb: Double? = null,
    val systemTotalGb: Double? = null,
    val systemProcsSumGb: Double? = null,
    val systemProcsCount: Int? = null,
    val systemOtherGb: Double? = null,
    val reconcileToleranceGb: Double? = null,
    // VRAM attributed to GPU compute processes only: a different number
    // from unified memory, never an extra bucket of it. On a host with a
    // dedicated card (Windows) these are the card's VRAM used/total and form
    // their own counter, separate from system RAM.
    val vramUsedGb: Double? = null,
    val vramTotalGb: Double? = null,
    val swapUsedGb: Double? = null,
    val swapTotalGb: Double? = null
)

data class ModelStatus(
    val loaded: Boolean? = null,
    val name: String? = null,
    val vramGb: Double? = null,
    val pid: Long? = null
)

data class GpuProcess(
    val pid: Long? = null,
    val name: String? = null,
    val memoryGb: Double? = null,
    val cpuPercent: Double? = null,
    // Share of the WHOLE machine's CPU capacity (server-normalized, e.g.
    // 202.1% on 20 cores -> 10.1%) and its core-equivalent. The UI shows
    // these; it never re-derives them from cpuPercent.
    val cpuPercentTotal: Double? = null,
    val cpuCores: Double? = null,
    // Share of the machine's GPU (nvidia-smi pmon SM %). Null when the host
    // cannot report per-process GPU usage for this process.
    val gpuPercent: Double? = null,
    // Dedicated VRAM of this process in MiB (Windows: GPU performance
    // counters, Local Usage). Null when the host reports none for it.
    val vramMib: Double? = null,
    val ppid: Long? = null,
    val user: String? = null,
    val cmdline: String? = null,
    val memPercent: Double? = null,
    val rssMb: Double? = null,
    val pssMb: Double? = null,
    // System memory the process really holds: PSS when the kernel exposes
    // it, else RSS. This is the column the list sorts by.
    val systemMemGb: Double? = null,
    val elapsedSeconds: Long? = null
)

object StatusParser {
    fun parse(json: String): StatusSnapshot = try {
        val root = JSONObject(json)
        val gpu = root.objectOrEmpty("gpu")
        val memory = root.objectOrEmpty("memory")
        val model = root.objectOrEmpty("model")
        val cpu = root.objectOrEmpty("cpu")
        val network = root.objectOrEmpty("network")
        val disk = root.objectOrEmpty("disk")
        val system = root.objectOrEmpty("system")
        val processes = root.optJSONArray("top_procs").toProcesses()
        val perCore = cpu.optJSONArray("per_core")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optDoubleOrNullAt(it) }
        } ?: emptyList()
        val load = cpu.optJSONArray("load")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optDoubleOrNullAt(it) }
        } ?: emptyList()

        StatusSnapshot(
            timestamp = root.optLongOrNull("ts"),
            host = root.optStringOrNull("host"),
            capabilities = root.optJSONObject("capabilities").toCapabilities(),
            cpu = CpuStatus(
                utilization = cpu.optDoubleOrNull("util"),
                perCore = perCore,
                count = cpu.optLongOrNull("count")?.toInt(),
                freqMhz = cpu.optDoubleOrNull("freq_mhz"),
                freqMaxMhz = cpu.optDoubleOrNull("freq_max_mhz"),
                temperatureC = cpu.optDoubleOrNull("temp_c"),
                load = load
            ),
            network = IoRates(rxBps = network.optDoubleOrNull("rx_bps"), txBps = network.optDoubleOrNull("tx_bps")),
            disk = DiskStatus(
                usedGb = disk.optDoubleOrNull("used_gb"),
                totalGb = disk.optDoubleOrNull("total_gb"),
                readBps = disk.optDoubleOrNull("read_bps"),
                writeBps = disk.optDoubleOrNull("write_bps")
            ),
            system = SystemInfo(
                os = system.optStringOrNull("os"),
                arch = system.optStringOrNull("arch"),
                cpuName = system.optStringOrNull("cpu_name")
            ),
            gpu = GpuStatus(
                utilization = gpu.optDoubleOrNull("util"),
                temperatureC = gpu.optDoubleOrNull("temp"),
                powerW = gpu.optDoubleOrNull("power_w"),
                totalPowerW = gpu.optDoubleOrNull("total_w"),
                clockMhz = gpu.optDoubleOrNull("clock_mhz"),
                memClockMhz = gpu.optDoubleOrNull("mem_clock_mhz"),
                clockMaxMhz = gpu.optDoubleOrNull("clock_max_mhz")
            ),
            memory = MemoryStatus(
                unifiedUsedGb = memory.optDoubleOrNull("unified_used_gb"),
                unifiedTotalGb = memory.optDoubleOrNull("unified_total_gb"),
                ramUsedGb = memory.optDoubleOrNull("ram_used_gb"),
                ramTotalGb = memory.optDoubleOrNull("ram_total_gb"),
                systemUsedGb = memory.optDoubleOrNull("system_used_gb")
                    ?: memory.optDoubleOrNull("unified_used_gb")
                    ?: memory.optDoubleOrNull("ram_used_gb"),
                systemTotalGb = memory.optDoubleOrNull("system_total_gb")
                    ?: memory.optDoubleOrNull("unified_total_gb")
                    ?: memory.optDoubleOrNull("ram_total_gb"),
                systemProcsSumGb = memory.optDoubleOrNull("system_procs_sum_gb"),
                systemProcsCount = memory.optLongOrNull("system_procs_count")?.toInt(),
                systemOtherGb = memory.optDoubleOrNull("system_other_gb"),
                reconcileToleranceGb = memory.optDoubleOrNull("system_reconcile_tolerance_gb"),
                vramUsedGb = memory.optDoubleOrNull("vram_used_gb"),
                vramTotalGb = memory.optDoubleOrNull("vram_total_gb"),
                swapUsedGb = memory.optDoubleOrNull("swap_used_gb"),
                swapTotalGb = memory.optDoubleOrNull("swap_total_gb")
            ),
            model = ModelStatus(
                loaded = model.optBooleanOrNull("loaded"),
                name = model.optStringOrNull("name"),
                vramGb = model.optDoubleOrNull("vram_gb"),
                pid = model.optLongOrNull("pid")
            ),
            gpuProcesses = root.optJSONArray("gpu_processes").toGpuApps(),
            gpuGraphicsProcesses = root.optJSONArray("gpu_graphics_processes").toGpuGraphics(),
            topProcesses = processes,
            uptimeSeconds = root.optLongOrNull("uptime_s")
        )
    } catch (_: JSONException) {
        StatusSnapshot()
    }

    private fun JSONObject.objectOrEmpty(key: String): JSONObject =
        optJSONObject(key) ?: JSONObject()

    /** Absent block -> all capabilities true (DGX contract, unchanged UI). */
    private fun JSONObject?.toCapabilities(): Capabilities {
        if (this == null) return Capabilities()
        return Capabilities(
            unifiedMemory = optBooleanOrNull("unified_memory") ?: true,
            processVram = optBooleanOrNull("process_vram") ?: true,
            modelRouter = optBooleanOrNull("model_router") ?: true,
            processPss = optBooleanOrNull("process_pss") ?: true,
            cpuTemp = optBooleanOrNull("cpu_temp") ?: true,
            processGpu = optBooleanOrNull("process_gpu") ?: true
        )
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        return when (value) {
            is Number -> value.toDouble().takeIf(Double::isFinite)
            is String -> value.toDoubleOrNull()?.takeIf(Double::isFinite)
            else -> null
        }
    }

    private fun JSONObject.optLongOrNull(key: String): Long? =
        optDoubleOrNull(key)?.toLong()

    private fun JSONObject.optStringOrNull(key: String): String? =
        opt(key)?.takeIf { it is String } as? String

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? =
        opt(key) as? Boolean

    private fun JSONArray?.toGpuGraphics(): List<GpuGraphicsProcess> {
        if (this == null) return emptyList()
        val out = mutableListOf<GpuGraphicsProcess>()
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out += GpuGraphicsProcess(pid = o.optLongOrNull("pid"), name = o.optStringOrNull("name"))
        }
        return out
    }

    private fun JSONArray?.toGpuApps(): List<GpuAppProcess> {
        if (this == null) return emptyList()
        val out = mutableListOf<GpuAppProcess>()
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            val rawName = o.optStringOrNull("name")
            out += GpuAppProcess(
                pid = o.optLongOrNull("pid"),
                name = rawName?.substringAfterLast('/'),
                cmdline = o.optStringOrNull("cmdline"),
                vramMib = o.optDoubleOrNull("vram_mib")
            )
        }
        return out
    }

    private fun JSONArray?.toProcesses(): List<GpuProcess> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            optJSONObject(index)?.let { process ->
                GpuProcess(
                    pid = process.optLongOrNull("pid"),
                    name = process.optStringOrNull("name"),
                    memoryGb = process.optDoubleOrNull("mem_gb"),
                    cpuPercent = process.optDoubleOrNull("cpu_pct"),
                    cpuPercentTotal = process.optDoubleOrNull("cpu_percent_total"),
                    cpuCores = process.optDoubleOrNull("cpu_cores"),
                    gpuPercent = process.optDoubleOrNull("gpu_percent"),
                    vramMib = process.optDoubleOrNull("vram_mib"),
                    ppid = process.optLongOrNull("ppid"),
                    user = process.optStringOrNull("user"),
                    cmdline = process.optStringOrNull("cmdline"),
                    memPercent = process.optDoubleOrNull("mem_pct"),
                    rssMb = process.optDoubleOrNull("rss_mb"),
                    pssMb = process.optDoubleOrNull("pss_mb"),
                    systemMemGb = process.optDoubleOrNull("system_mem_gb")
                        ?: process.optDoubleOrNull("mem_gb"),
                    elapsedSeconds = process.optLongOrNull("elapsed_s")
                )
            }
        }.take(10)
    }
}

private fun JSONArray.optDoubleOrNullAt(index: Int): Double? {
    if (isNull(index)) return null
    val value = opt(index)
    return when (value) {
        is Number -> value.toDouble().takeIf(Double::isFinite)
        is String -> value.toDoubleOrNull()?.takeIf(Double::isFinite)
        else -> null
    }
}
