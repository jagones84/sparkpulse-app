package dev.sparkpulse.app

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class TelemetryPoint(
    val timestampSeconds: Long,
    val gpuUtilization: Double? = null,
    val gpuTemperatureC: Double? = null,
    val unifiedUsedGb: Double? = null,
    // Plain system-memory series: the Windows agent has no unified memory,
    // so its memory chart reads this instead of unifiedUsedGb.
    val systemUsedGb: Double? = null,
    // Dedicated VRAM series (Windows): a separate chart from system RAM.
    val vramUsedGb: Double? = null,
    val vramUsedPct: Double? = null,
    val cpuUtilization: Double? = null,
    val cpuTemperatureC: Double? = null,
    val gpuPowerW: Double? = null,
    val netRxBps: Double? = null,
    val netTxBps: Double? = null,
    val diskReadBps: Double? = null,
    val diskWriteBps: Double? = null,
    // Peak-preserving bucket envelope (server aggregates long ranges into
    // buckets carrying min/max alongside the mean). Null for raw 1s samples.
    val gpuUtilizationMin: Double? = null,
    val gpuUtilizationMax: Double? = null,
    val gpuTemperatureCMin: Double? = null,
    val gpuTemperatureCMax: Double? = null,
    val unifiedUsedGbMin: Double? = null,
    val unifiedUsedGbMax: Double? = null,
    val systemUsedGbMin: Double? = null,
    val systemUsedGbMax: Double? = null,
    val vramUsedGbMin: Double? = null,
    val vramUsedGbMax: Double? = null,
    val vramUsedPctMin: Double? = null,
    val vramUsedPctMax: Double? = null,
    val cpuUtilizationMin: Double? = null,
    val cpuUtilizationMax: Double? = null,
    val cpuTemperatureCMin: Double? = null,
    val cpuTemperatureCMax: Double? = null,
    val gpuPowerWMin: Double? = null,
    val gpuPowerWMax: Double? = null,
    val netRxBpsMin: Double? = null,
    val netRxBpsMax: Double? = null,
    val netTxBpsMin: Double? = null,
    val netTxBpsMax: Double? = null,
    val diskReadBpsMin: Double? = null,
    val diskReadBpsMax: Double? = null,
    val diskWriteBpsMin: Double? = null,
    val diskWriteBpsMax: Double? = null
)

/** Points plus the server's fixed window [startSeconds, endSeconds]. */
data class TelemetryHistory(
    val points: List<TelemetryPoint> = emptyList(),
    val startSeconds: Long? = null,
    val endSeconds: Long? = null
)

data class ModelOption(val alias: String, val loaded: Boolean)

object TelemetryParser {
    fun parseHistory(json: String, windowSeconds: Long = 86_400L): List<TelemetryPoint> =
        parseHistoryFull(json, windowSeconds).points

    fun parseHistoryFull(json: String, windowSeconds: Long = 86_400L): TelemetryHistory = try {
        val rootValue: Any = org.json.JSONTokener(json).nextValue()
        val root = rootValue as? JSONObject ?: JSONObject()
        val samples = (rootValue as? JSONArray)
            ?: root.optJSONArray("samples")
            ?: root.optJSONArray("history")
            ?: root.optJSONArray("data")
            ?: JSONArray()
        val points = (0 until samples.length()).mapNotNull { index ->
            val sample = samples.optJSONObject(index) ?: return@mapNotNull null
            val gpu = sample.optJSONObject("gpu") ?: JSONObject()
            val memory = sample.optJSONObject("memory") ?: JSONObject()
            val cpu = sample.optJSONObject("cpu") ?: JSONObject()
            val network = sample.optJSONObject("network") ?: JSONObject()
            val disk = sample.optJSONObject("disk") ?: JSONObject()
            val timestamp = sample.optLongValue("ts")
                ?: sample.optLongValue("timestamp")
                ?: sample.optLongValue("time")
                ?: return@mapNotNull null
            TelemetryPoint(
                timestampSeconds = timestamp,
                gpuUtilization = gpu.optDoubleValue("util") ?: gpu.optDoubleValue("utilization")
                    ?: sample.optDoubleValue("gpu_util") ?: sample.optDoubleValue("gpu_utilization"),
                gpuTemperatureC = gpu.optDoubleValue("temp") ?: gpu.optDoubleValue("temperature_c")
                    ?: sample.optDoubleValue("gpu_temp_c") ?: sample.optDoubleValue("gpu_temperature_c"),
                unifiedUsedGb = memory.optDoubleValue("unified_used_gb")
                    ?: memory.optDoubleValue("uma_used_gb")
                    ?: sample.optDoubleValue("unified_used_gb")
                    ?: sample.optDoubleValue("uma_used_gb"),
                systemUsedGb = memory.optDoubleValue("system_used_gb")
                    ?: memory.optDoubleValue("ram_used_gb"),
                vramUsedGb = memory.optDoubleValue("vram_used_gb"),
                vramUsedPct = memory.optDoubleValue("vram_used_pct"),
                cpuUtilization = cpu.optDoubleValue("util"),
                cpuTemperatureC = cpu.optDoubleValue("temp_c"),
                gpuPowerW = gpu.optDoubleValue("power_w"),
                netRxBps = network.optDoubleValue("rx_bps"),
                netTxBps = network.optDoubleValue("tx_bps"),
                diskReadBps = disk.optDoubleValue("read_bps"),
                diskWriteBps = disk.optDoubleValue("write_bps"),
                gpuUtilizationMin = gpu.optDoubleValue("util_min"),
                gpuUtilizationMax = gpu.optDoubleValue("util_max"),
                gpuTemperatureCMin = gpu.optDoubleValue("temp_min"),
                gpuTemperatureCMax = gpu.optDoubleValue("temp_max"),
                unifiedUsedGbMin = memory.optDoubleValue("unified_used_gb_min"),
                unifiedUsedGbMax = memory.optDoubleValue("unified_used_gb_max"),
                systemUsedGbMin = memory.optDoubleValue("system_used_gb_min"),
                systemUsedGbMax = memory.optDoubleValue("system_used_gb_max"),
                vramUsedGbMin = memory.optDoubleValue("vram_used_gb_min"),
                vramUsedGbMax = memory.optDoubleValue("vram_used_gb_max"),
                vramUsedPctMin = memory.optDoubleValue("vram_used_pct_min"),
                vramUsedPctMax = memory.optDoubleValue("vram_used_pct_max"),
                cpuUtilizationMin = cpu.optDoubleValue("util_min"),
                cpuUtilizationMax = cpu.optDoubleValue("util_max"),
                cpuTemperatureCMin = cpu.optDoubleValue("temp_c_min"),
                cpuTemperatureCMax = cpu.optDoubleValue("temp_c_max"),
                gpuPowerWMin = gpu.optDoubleValue("power_w_min"),
                gpuPowerWMax = gpu.optDoubleValue("power_w_max"),
                netRxBpsMin = network.optDoubleValue("rx_bps_min"),
                netRxBpsMax = network.optDoubleValue("rx_bps_max"),
                netTxBpsMin = network.optDoubleValue("tx_bps_min"),
                netTxBpsMax = network.optDoubleValue("tx_bps_max"),
                diskReadBpsMin = disk.optDoubleValue("read_bps_min"),
                diskReadBpsMax = disk.optDoubleValue("read_bps_max"),
                diskWriteBpsMin = disk.optDoubleValue("write_bps_min"),
                diskWriteBpsMax = disk.optDoubleValue("write_bps_max")
            )
        }.sortedBy { it.timestampSeconds }
        // The server's fixed window wins: never re-anchor on the data
        // extent (that was the "24h shows 3 minutes" bug).
        val serverStart = root.optLongValue("start")
        val serverEnd = root.optLongValue("end")
        if (serverStart != null && serverEnd != null) {
            TelemetryHistory(
                points = points.filter { it.timestampSeconds in serverStart..serverEnd },
                startSeconds = serverStart,
                endSeconds = serverEnd
            )
        } else {
            val latestTimestamp = points.lastOrNull()?.timestampSeconds
            if (latestTimestamp == null) TelemetryHistory()
            else {
                val cutoff = latestTimestamp - windowSeconds
                TelemetryHistory(points = points.filter { it.timestampSeconds >= cutoff })
            }
        }
    } catch (_: Exception) {
        TelemetryHistory()
    }

    fun parseModels(json: String): List<ModelOption> = try {
        val root = JSONObject(json)
        val models = (root.optJSONArray("models")
            ?: root.optJSONArray("available")
            ?: root.optJSONObject("models")?.optJSONArray("items"))
            ?: JSONArray()
        (0 until models.length()).mapNotNull { index ->
            val model = models.optJSONObject(index) ?: return@mapNotNull null
            val alias = model.optStringValue("alias") ?: model.optStringValue("name")
                ?: return@mapNotNull null
            val state = model.optJSONObject("status") ?: model.optJSONObject("model") ?: JSONObject()
            val status = model.optStringValue("status") ?: model.optStringValue("state")
                ?: state.optStringValue("state")
            val loaded = model.optBooleanValue("loaded") ?: state.optBooleanValue("loaded") ?: when (status?.lowercase()) {
                "loaded", "active", "current" -> true
                "unloaded", "available", "inactive" -> false
                else -> return@mapNotNull null
            }
            ModelOption(alias, loaded)
        }
    } catch (_: Exception) {
        emptyList()
    }
}

fun normalizePollIntervalMillis(value: Int): Long = when (value) {
    1_000, 5_000 -> value.toLong()
    else -> 2_000L
}

private fun JSONObject.optDoubleValue(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key)
    return when (value) {
        is Number -> value.toDouble().takeIf(Double::isFinite)
        is String -> value.toDoubleOrNull()?.takeIf(Double::isFinite)
        else -> null
    }
}

private fun JSONObject.optLongValue(key: String): Long? = optDoubleValue(key)?.toLong()

private fun JSONObject.optStringValue(key: String): String? =
    opt(key)?.takeIf { it is String } as? String

private fun JSONObject.optBooleanValue(key: String): Boolean? = opt(key) as? Boolean
