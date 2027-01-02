package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryParserTest {
    @Test
    fun parsesTheWindowsSystemMemorySeriesInsteadOfUnified() {
        val history = TelemetryParser.parseHistory(
            """
            {"samples": [
              {"ts": 1720000000, "memory": {"unified_used_gb": null,
                                            "system_used_gb": 25.64,
                                            "system_used_gb_min": 25.1,
                                            "system_used_gb_max": 26.0}}
            ]}
            """.trimIndent()
        )
        assertEquals(1, history.size)
        assertNull(history[0].unifiedUsedGb)
        assertEquals(25.64, history[0].systemUsedGb!!, 0.0)
        assertEquals(25.1, history[0].systemUsedGbMin!!, 0.0)
        assertEquals(26.0, history[0].systemUsedGbMax!!, 0.0)
    }

    @Test
    fun parsesTheSeparateVramSeriesAlongsideSystemRam() {
        val history = TelemetryParser.parseHistory(
            """
            {"samples": [
              {"ts": 1720000000, "memory": {"unified_used_gb": null,
                                            "system_used_gb": 24.38, "system_used_gb_min": 24.0, "system_used_gb_max": 25.1,
                                            "vram_used_gb": 11.4, "vram_used_gb_min": 10.9, "vram_used_gb_max": 12.1,
                                            "vram_used_pct": 50.7, "vram_used_pct_min": 48.5, "vram_used_pct_max": 53.8}}
            ]}
            """.trimIndent()
        )
        assertEquals(1, history.size)
        val p = history[0]
        assertNull(p.unifiedUsedGb)
        assertEquals(24.38, p.systemUsedGb!!, 0.0)
        assertEquals(11.4, p.vramUsedGb!!, 0.0)
        assertEquals(10.9, p.vramUsedGbMin!!, 0.0)
        assertEquals(12.1, p.vramUsedGbMax!!, 0.0)
        assertEquals(50.7, p.vramUsedPct!!, 0.0)
        assertEquals(48.5, p.vramUsedPctMin!!, 0.0)
        assertEquals(53.8, p.vramUsedPctMax!!, 0.0)
    }

    @Test
    fun parsesHistoryMetricsAndIgnoresSamplesWithMissingMetrics() {
        val history = TelemetryParser.parseHistory(
            """
            {
              "samples": [
                {"ts": 1720000000, "gpu": {"util": 73, "temp": 61}, "memory": {"unified_used_gb": 80.5}},
                {"ts": 1720000001, "gpu": {"util": 74}, "memory": {}}
              ]
            }
            """.trimIndent()
        )

        assertEquals(2, history.size)
        assertEquals(1720000000L, history[0].timestampSeconds)
        assertEquals(73.0, history[0].gpuUtilization!!, 0.0)
        assertEquals(61.0, history[0].gpuTemperatureC!!, 0.0)
        assertEquals(80.5, history[0].unifiedUsedGb!!, 0.0)
        assertNull(history[1].gpuTemperatureC)
        assertNull(history[1].unifiedUsedGb)
    }

    @Test
    fun parsesModelAliasesAndLoadedStateWithoutAssumingAllFieldsExist() {
        val models = TelemetryParser.parseModels(
            """
            {"models": [
              {"alias": "qwen-q4", "status": "loaded"},
              {"alias": "qwen-q8", "loaded": false},
              {"name": "incomplete"}
            ]}
            """.trimIndent()
        )

        assertEquals(2, models.size)
        assertEquals("qwen-q4", models[0].alias)
        assertTrue(models[0].loaded)
        assertEquals("qwen-q8", models[1].alias)
        assertFalse(models[1].loaded)
    }

    @Test
    fun acceptsAlternateHistoryFieldNamesAndRootArrays() {
        val history = TelemetryParser.parseHistory(
            """
            [{"timestamp": 1720000000, "gpu_utilization": 73,
              "gpu_temperature_c": 61, "unified_used_gb": 80.5}]
            """.trimIndent()
        )

        assertEquals(1, history.size)
        assertEquals(73.0, history.single().gpuUtilization!!, 0.0)
        assertEquals(61.0, history.single().gpuTemperatureC!!, 0.0)
        assertEquals(80.5, history.single().unifiedUsedGb!!, 0.0)
    }

    @Test
    fun malformedHistoryReturnsNoPoints() {
        assertEquals(emptyList<TelemetryPoint>(), TelemetryParser.parseHistory("not-json"))
    }

    @Test
    fun historyIsSortedAndLimitedToFiveMinutes() {
        val history = TelemetryParser.parseHistory(
            """{"samples":[{"ts":900},{"ts":650},{"ts":700},{"ts":600}]}"""
        )
        assertEquals(listOf(600L, 650L, 700L, 900L), history.map { it.timestampSeconds })
    }

    @Test
    fun parsesExtendedTelemetryFields() {
        val history = TelemetryParser.parseHistory(
            """{"window_s": 900, "samples": [{"ts": 1720000000,
              "gpu": {"util": 50, "temp": 55, "power_w": 42.5},
              "cpu": {"util": 33, "temp_c": 57.5},
              "memory": {"unified_used_gb": 70},
              "network": {"rx_bps": 2000000, "tx_bps": 500000},
              "disk": {"read_bps": 9000000, "write_bps": 1000000}}]}"""
        )
        val p = history.single()
        assertEquals(33.0, p.cpuUtilization!!, 0.0)
        assertEquals(57.5, p.cpuTemperatureC!!, 0.0)
        assertEquals(42.5, p.gpuPowerW!!, 0.0)
        assertEquals(2_000_000.0, p.netRxBps!!, 0.0)
        assertEquals(9_000_000.0, p.diskReadBps!!, 0.0)
    }

    @Test
    fun historyWindowParameterFiltersOldSamples() {
        val json = """{"samples":[{"ts":1000},{"ts":5000},{"ts":9000}]}"""
        assertEquals(listOf(5000L, 9000L), TelemetryParser.parseHistory(json, 5000).map { it.timestampSeconds })
        assertEquals(3, TelemetryParser.parseHistory(json, 86400).size)
    }

    @Test
    fun serverWindowPinsDomainAndParsesEnvelope() {
        val json = """{"window_s": 86400, "start": 100000, "end": 186400, "bucket_s": 360,
          "samples": [{"ts": 150000, "cpu": {"util": 40, "util_min": 5, "util_max": 98}}]}"""
        val full = TelemetryParser.parseHistoryFull(json, 86400)
        assertEquals(100000L, full.startSeconds)
        assertEquals(186400L, full.endSeconds)
        assertEquals(1, full.points.size)
        assertEquals(40.0, full.points[0].cpuUtilization!!, 0.0)
        assertEquals(5.0, full.points[0].cpuUtilizationMin!!, 0.0)
        assertEquals(98.0, full.points[0].cpuUtilizationMax!!, 0.0)
    }

    @Test
    fun pollingIntervalOnlyAcceptsSupportedValuesAndDefaultsToTwoSeconds() {
        assertEquals(2_000L, normalizePollIntervalMillis(2_000))
        assertEquals(1_000L, normalizePollIntervalMillis(1_000))
        assertEquals(5_000L, normalizePollIntervalMillis(5_000))
        assertEquals(2_000L, normalizePollIntervalMillis(3_000))
    }

    @Test
    fun modelStateCanBeReadFromStatusAndNestedModelObjects() {
        val models = TelemetryParser.parseModels(
            """{"models":[{"alias":"q4","status":{"loaded":true}},{"alias":"q8","model":{"loaded":false}}]}"""
        )
        assertEquals(listOf(ModelOption("q4", true), ModelOption("q8", false)), models)
    }

    @Test
    fun historyCarriesUnifiedMemorySeriesAndEnvelopeForCharting() {
        val json = """{"window_s": 86400, "start": 100000, "end": 186400, "bucket_s": 360,
          "samples": [{"ts": 150000, "memory": {"unified_used_gb": 71.2, "unified_used_gb_min": 70.0, "unified_used_gb_max": 73.5}}]}"""
        val p = TelemetryParser.parseHistoryFull(json, 86400).points.single()
        assertEquals(71.2, p.unifiedUsedGb!!, 0.0)
        assertEquals(70.0, p.unifiedUsedGbMin!!, 0.0)
        assertEquals(73.5, p.unifiedUsedGbMax!!, 0.0)
    }
}
