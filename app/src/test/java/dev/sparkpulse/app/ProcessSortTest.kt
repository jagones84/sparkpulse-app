package dev.sparkpulse.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guards the process-list ordering invariant: a total, deterministic order
 * with fixed tie-breakers (CPU desc -> memory/PSS desc -> name -> PID),
 * independent of the payload arrival order.
 */
class ProcessSortTest {

    private fun proc(
        pid: Long,
        name: String,
        cpu: Double?,
        memGb: Double?,
        rssMb: Double? = null
    ) = GpuProcess(pid = pid, name = name, cpuPercent = cpu, systemMemGb = memGb, rssMb = rssMb)

    private fun memory(p: GpuProcess): Double = p.systemMemGb ?: p.rssMb?.div(1024.0) ?: -1.0

    /** The reported defect: every row at 0.0% CPU must still read memory-desc. */
    private val idleCpu = listOf(
        proc(6, "hermes", 0.0, 0.35),
        proc(7, "trae", 0.0, 0.37),
        proc(8, "firefox", 0.0, 0.38),
        proc(9, "MainThread", 0.0, 0.69),
        proc(10, "trae", 0.0, 0.75)
    )

    @Test
    fun defaultOrderIsMemoryDescendingEvenWhenCpuTies() {
        val ordered = ProcessSort.order(idleCpu, ProcessSort.DEFAULT_KEY, ProcessSort.defaultAscending(ProcessSort.DEFAULT_KEY))
        val mem = ordered.map { memory(it) }
        assertEquals(mem.sortedDescending(), mem)
        assertEquals(listOf(10L, 9L, 8L, 7L, 6L), ordered.map { it.pid })
    }

    @Test
    fun orderIsIndependentOfPayloadOrder() {
        val a = ProcessSort.order(idleCpu, ProcessSort.DEFAULT_KEY, false).map { it.pid }
        val b = ProcessSort.order(idleCpu.reversed(), ProcessSort.DEFAULT_KEY, false).map { it.pid }
        assertEquals(a, b)
    }

    @Test
    fun cpuKeyBreaksTiesByMemoryThenNameThenPid() {
        val list = listOf(
            proc(1, "zzz", 0.0, 1.0),
            proc(2, "aaa", 0.0, 1.0),
            proc(3, "bbb", 0.0, 2.0)
        )
        // equal CPU -> memory desc (3), then name (aaa before zzz), then pid.
        assertEquals(listOf(3L, 2L, 1L), ProcessSort.order(list, ProcessSort.CPU, false).map { it.pid })
    }

    @Test
    fun tieBreakersStayFixedWhenPrimaryDirectionFlips() {
        val list = listOf(
            proc(1, "a", 5.0, 1.0),
            proc(2, "b", 9.0, 1.0),
            proc(3, "c", 1.0, 1.0)
        )
        // All memories equal, so the fixed CPU-desc tie-break decides both ways.
        val asc = ProcessSort.order(list, ProcessSort.MEM, true).map { it.pid }
        val desc = ProcessSort.order(list, ProcessSort.MEM, false).map { it.pid }
        assertEquals(listOf(2L, 1L, 3L), asc)
        assertEquals(asc, desc)
    }

    @Test
    fun memoryPrimaryAscendingReversesOnlyThePrimary() {
        val asc = ProcessSort.order(idleCpu, ProcessSort.MEM, true).map { it.pid }
        val desc = ProcessSort.order(idleCpu, ProcessSort.MEM, false).map { it.pid }
        assertEquals(desc, asc.reversed())
    }

    @Test
    fun memoryFallsBackToMemoryGbThenRss() {
        val list = listOf(
            proc(1, "a", 0.0, null, 1024.0), // 1.0 GB from RSS
            proc(2, "b", 0.0, 2.0, null)
        )
        assertEquals(listOf(2L, 1L), ProcessSort.order(list, ProcessSort.MEM, false).map { it.pid })
    }

    @Test
    fun vramKeyUsesSuppliedVram() {
        val list = listOf(proc(1, "a", 0.0, 1.0), proc(2, "b", 0.0, 1.0))
        val ordered = ProcessSort.order(list, ProcessSort.VRAM, false) { p -> if (p.pid == 1L) 900.0 else 100.0 }
        assertEquals(listOf(1L, 2L), ordered.map { it.pid })
    }

    @Test
    fun pidIsTheFinalTieBreakerInBothDirections() {
        val list = listOf(proc(30, "same", 0.0, 1.0), proc(10, "same", 0.0, 1.0))
        // Identical name/memory/CPU -> PID asc is fixed, whatever the primary direction.
        assertEquals(listOf(10L, 30L), ProcessSort.order(list, ProcessSort.MEM, false).map { it.pid })
        assertEquals(listOf(10L, 30L), ProcessSort.order(list, ProcessSort.MEM, true).map { it.pid })
    }

    @Test
    fun gpuKeyUsesPerProcessGpuPercent() {
        val list = listOf(
            proc(1, "a", 0.0, 1.0).copy(gpuPercent = 12.0),
            proc(2, "b", 0.0, 1.0).copy(gpuPercent = 57.0),
            proc(3, "c", 0.0, 1.0).copy(gpuPercent = null)
        )
        // 57 -> 12 -> null: a missing GPU figure sorts last, never as a value.
        assertEquals(listOf(2L, 1L, 3L), ProcessSort.order(list, ProcessSort.GPU, false).map { it.pid })
    }

    @Test
    fun gpuKeyTiesUseTheFixedCpuBreak() {
        val list = listOf(
            proc(1, "a", 5.0, 1.0).copy(gpuPercent = null),
            proc(2, "b", 9.0, 1.0).copy(gpuPercent = null)
        )
        // No GPU figure anywhere -> the same fixed tie-break as every key.
        assertEquals(listOf(2L, 1L), ProcessSort.order(list, ProcessSort.GPU, false).map { it.pid })
    }

    @Test
    fun keysOfferOnlyWhatTheHostCanFill() {
        // DGX: no per-process GPU, has per-process VRAM.
        assertEquals(listOf("CPU", "MEM", "VRAM", "NAME", "PID"), ProcessSort.keys(gpu = false, vram = true))
        // Windows without a VRAM source: has per-process GPU, no VRAM.
        assertEquals(listOf("CPU", "GPU", "MEM", "NAME", "PID"), ProcessSort.keys(gpu = true, vram = false))
        // Windows with the counters reconciling: both keys are offered.
        assertEquals(listOf("CPU", "GPU", "MEM", "VRAM", "NAME", "PID"), ProcessSort.keys(gpu = true, vram = true))
    }

    @Test
    fun memoryKeyReadsRamWhereASeparateVramColumnExists() {
        // DGX (unified): MEM. A host with a separate VRAM column: RAM.
        assertEquals("MEM", ProcessSort.label(ProcessSort.MEM, separateVram = false))
        assertEquals("RAM", ProcessSort.label(ProcessSort.MEM, separateVram = true))
        // Every other label is untouched.
        assertEquals("VRAM", ProcessSort.label(ProcessSort.VRAM, separateVram = true))
        assertEquals("CPU", ProcessSort.label(ProcessSort.CPU, separateVram = true))
        assertEquals("PID", ProcessSort.label(ProcessSort.PID, separateVram = true))
    }

    @Test
    fun vramKeyRanksByPerProcessVramDescending() {
        val list = listOf(
            proc(1, "game", 3.0, 1.2).copy(vramMib = 10209.8),
            proc(2, "dwm", 1.0, 0.2).copy(vramMib = 194.6),
            proc(3, "idle", 0.0, 0.1).copy(vramMib = null)
        )
        val ordered = ProcessSort.order(list, ProcessSort.VRAM, false) { p -> p.vramMib }
        assertEquals(listOf(1L, 2L, 3L), ordered.map { it.pid })
    }
}
