package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
