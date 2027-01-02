package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusParserTest {
    @Test
    fun parsesTheContractFieldsAndProcesses() {
        val status = StatusParser.parse(
            """
            {
              "ts": 1720000000,
              "host": "dgx-spark",
              "cpu": {"util": 41, "per_core": [10, 90], "count": 20, "freq_mhz": 2800, "temp_c": 55, "load": [1.5, 1.0, 0.5]},
              "network": {"rx_bps": 1000, "tx_bps": 2000},
              "disk": {"used_gb": 500, "total_gb": 4000, "read_bps": 3000, "write_bps": 4000},
              "system": {"os": "Linux test", "arch": "aarch64", "cpu_name": "GB10"},
              "gpu": {"util": 73, "temp": 61, "power_w": 92.5, "total_w": 120},
              "memory": {"unified_used_gb": 80.5, "unified_total_gb": 128, "ram_used_gb": 74, "ram_total_gb": 128, "vram_used_gb": 42},
              "model": {"loaded": true, "name": "qwen-local", "vram_gb": 42, "pid": 1234},
              "top_procs": [
                {"pid": 1, "name": "llama-server", "mem_gb": 40},
                {"pid": 2, "name": "python", "mem_gb": 5},
                {"pid": 3, "name": "comfyui", "mem_gb": 3},
                {"pid": 4, "name": "other", "mem_gb": 1}
              ],
              "uptime_s": 900
            }
            """.trimIndent()
        )

        assertEquals(73.0, status.gpu.utilization!!, 0.0)
        assertEquals(61.0, status.gpu.temperatureC!!, 0.0)
        assertEquals(92.5, status.gpu.powerW!!, 0.0)
        assertEquals(120.0, status.gpu.totalPowerW!!, 0.0)
        assertEquals(80.5, status.memory.unifiedUsedGb!!, 0.0)
        assertEquals(128.0, status.memory.unifiedTotalGb!!, 0.0)
        assertEquals("qwen-local", status.model.name)
        assertEquals(41.0, status.cpu.utilization!!, 0.0)
        assertEquals(listOf(10.0, 90.0), status.cpu.perCore)
        assertEquals(55.0, status.cpu.temperatureC!!, 0.0)
        assertEquals(1000.0, status.network.rxBps!!, 0.0)
        assertEquals(500.0, status.disk.usedGb!!, 0.0)
        assertEquals("GB10", status.system.cpuName)
        assertEquals(4, status.topProcesses.size)
        assertEquals("llama-server", status.topProcesses.first().name)
    }

    @Test
    fun parsesFullProcessDetail() {
        val status = StatusParser.parse(
            """{"top_procs": [{"pid": 42, "ppid": 1, "user": "sparkuser", "name": "python3",
              "cmdline": "python3 server.py --port 8787 --long-flag value",
              "cpu_pct": 87.5, "mem_pct": 3.2, "rss_mb": 512.4, "mem_gb": 0.5, "elapsed_s": 3661}]}"""
        )
        val p = status.topProcesses.single()
        assertEquals(42L, p.pid)
        assertEquals(1L, p.ppid)
        assertEquals("sparkuser", p.user)
        assertEquals("python3 server.py --port 8787 --long-flag value", p.cmdline)
        assertEquals(87.5, p.cpuPercent!!, 0.0)
        assertEquals(3.2, p.memPercent!!, 0.0)
        assertEquals(512.4, p.rssMb!!, 0.0)
        assertEquals(3661L, p.elapsedSeconds)
    }

    @Test
    fun missingOrInvalidFieldsStayNullWithoutCrashing() {
        val status = StatusParser.parse(
            """{"gpu":{"util":"unknown"},"memory":{},"model":{"loaded":false},"top_procs":[null,{}]}"""
        )

        assertNull(status.gpu.utilization)
        assertNull(status.gpu.totalPowerW)
        assertNull(status.gpu.temperatureC)
        assertNull(status.memory.unifiedUsedGb)
        assertNull(status.model.name)
        assertEquals(1, status.topProcesses.size)
        assertNull(status.topProcesses.single().name)
    }

    @Test
    fun emptyOrMalformedJsonReturnsAnEmptySnapshot() {
        assertEquals(StatusSnapshot(), StatusParser.parse("not-json"))
        assertEquals(StatusSnapshot(), StatusParser.parse(""))
    }

    @Test
    fun parsesSystemMemoryBreakdownAndProcessPss() {
        val status = StatusParser.parse(
            """
            {
              "memory": {
                "unified_used_gb": 89.44, "unified_total_gb": 121.69,
                "ram_used_gb": 89.44, "ram_total_gb": 121.69,
                "system_used_gb": 89.44, "system_total_gb": 121.69,
                "system_procs_sum_gb": 30.83, "system_procs_count": 10,
                "system_other_gb": 58.61, "system_reconcile_tolerance_gb": 1.0,
                "vram_used_gb": 21.15
              },
              "top_procs": [
                {"pid": 7, "name": "python", "mem_gb": 21.1, "rss_mb": 21680.1,
                 "pss_mb": 20663.5, "system_mem_gb": 20.18}
              ]
            }
            """.trimIndent()
        )
        val mem = status.memory
        assertEquals(89.44, mem.systemUsedGb!!, 0.0)
        assertEquals(30.83, mem.systemProcsSumGb!!, 0.0)
        assertEquals(58.61, mem.systemOtherGb!!, 0.0)
        assertEquals(10, mem.systemProcsCount)
        assertEquals(1.0, mem.reconcileToleranceGb!!, 0.0)
        assertEquals(21.15, mem.vramUsedGb!!, 0.0)
        // The breakdown must reconcile within the declared tolerance.
        val delta = kotlin.math.abs(mem.systemProcsSumGb!! + mem.systemOtherGb!! - mem.systemUsedGb!!)
        assertTrue(delta <= mem.reconcileToleranceGb!!)
        val p = status.topProcesses.single()
        assertEquals(20663.5, p.pssMb!!, 0.0)
        assertEquals(20.18, p.systemMemGb!!, 0.0)
        assertEquals(21680.1, p.rssMb!!, 0.0)
    }

    @Test
    fun parsesNormalizedProcessCpuShare() {
        val status = StatusParser.parse(
            """
            {"cpu": {"count": 20}, "top_procs": [
              {"pid": 9, "name": "python", "mem_gb": 21,
               "cpu_pct": 202.1, "cpu_percent_total": 10.1, "cpu_cores": 2.02}
            ]}
            """.trimIndent()
        )
        val p = status.topProcesses.single()
        assertEquals(202.1, p.cpuPercent!!, 0.0)
        assertEquals(10.1, p.cpuPercentTotal!!, 0.0)
        assertEquals(2.02, p.cpuCores!!, 0.0)
    }

    @Test
    fun normalizedCpuIsNullWhenServerOmitsIt() {
        val status = StatusParser.parse(
            """{"top_procs": [{"pid": 1, "name": "a", "cpu_pct": 50.0}]}"""
        )
        val p = status.topProcesses.single()
        assertNull(p.cpuPercentTotal)
        assertNull(p.cpuCores)
        assertEquals(50.0, p.cpuPercent!!, 0.0)
    }

    @Test
    fun capabilitiesDefaultToTrueWhenServerOmitsThem() {
        val status = StatusParser.parse("""{"host":"dgx"}""")
        val c = status.capabilities
        assertTrue(c.unifiedMemory)
        assertTrue(c.processVram)
        assertTrue(c.modelRouter)
        assertTrue(c.processPss)
        assertTrue(c.cpuTemp)
        assertTrue(c.processGpu)
    }

    @Test
    fun parsesWindowsCapabilities() {
        val status = StatusParser.parse(
            """
            {"host_kind": "windows",
             "capabilities": {"unified_memory": false, "process_vram": true,
                              "model_router": false, "process_pss": false, "cpu_temp": false,
                              "process_gpu": true}}
            """.trimIndent()
        )
        val c = status.capabilities
        assertFalse(c.unifiedMemory)
        assertTrue(c.processVram)
        assertFalse(c.modelRouter)
        assertFalse(c.processPss)
        assertFalse(c.cpuTemp)
        assertTrue(c.processGpu)
    }

    @Test
    fun parsesDedicatedVramCounterSeparateFromSystemRam() {
        val status = StatusParser.parse(
            """
            {"memory": {"unified_used_gb": null, "unified_total_gb": null,
                        "ram_used_gb": 24.3, "ram_total_gb": 63.93,
                        "system_used_gb": 24.3, "system_total_gb": 63.93,
                        "vram_used_gb": 21.55, "vram_total_gb": 22.49}}
            """.trimIndent()
        )
        val mem = status.memory
        // VRAM and system RAM are two distinct counters, never merged.
        assertEquals(21.55, mem.vramUsedGb!!, 0.0)
        assertEquals(22.49, mem.vramTotalGb!!, 0.0)
        assertEquals(24.3, mem.systemUsedGb!!, 0.0)
        assertEquals(63.93, mem.systemTotalGb!!, 0.0)
    }

    @Test
    fun parsesPerProcessGpuPercentAndLeavesItNullWhenAbsent() {
        val status = StatusParser.parse(
            """
            {"top_procs": [
              {"pid": 1, "name": "game.exe", "mem_gb": 4.9, "gpu_percent": 57.0},
              {"pid": 2, "name": "idle.exe", "mem_gb": 0.2}
            ]}
            """.trimIndent()
        )
        val byName = status.topProcesses.associateBy { it.name }
        assertEquals(57.0, byName["game.exe"]!!.gpuPercent!!, 0.0)
        assertNull(byName["idle.exe"]!!.gpuPercent)
    }

    @Test
    fun parsesPerProcessVramAndLeavesItNullWhenAbsent() {
        val status = StatusParser.parse(
            """
            {"top_procs": [
              {"pid": 1, "name": "game.exe", "mem_gb": 1.3, "vram_mib": 10209.8, "gpu_percent": 34.0},
              {"pid": 2, "name": "idle.exe", "mem_gb": 0.2}
            ]}
            """.trimIndent()
        )
        val byName = status.topProcesses.associateBy { it.name }
        assertEquals(10209.8, byName["game.exe"]!!.vramMib!!, 0.0)
        assertNull(byName["idle.exe"]!!.vramMib)
    }

    @Test
    fun partialCapabilityBlockKeepsTheRestTrue() {
        val status = StatusParser.parse("""{"capabilities": {"unified_memory": false}}""")
        val c = status.capabilities
        assertFalse(c.unifiedMemory)
        assertTrue(c.modelRouter)
    }

    @Test
    fun systemMemoryFallsBackToUnifiedWhenServerOmitsBreakdown() {
        val status = StatusParser.parse(
            """{"memory": {"unified_used_gb": 70.9, "unified_total_gb": 121.7}}"""
        )
        assertEquals(70.9, status.memory.systemUsedGb!!, 0.0)
        assertEquals(121.7, status.memory.systemTotalGb!!, 0.0)
    }
}
