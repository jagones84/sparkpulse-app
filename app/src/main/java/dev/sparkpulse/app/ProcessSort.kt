package dev.sparkpulse.app

/**
 * Total, deterministic ordering of the top-process list.
 *
 * The list is ordered by the user-selected primary key, then by fixed,
 * direction-independent tie-breakers: **CPU desc -> system memory (PSS)
 * desc -> name -> PID**. PID is unique, so the order is total: the same
 * snapshot always renders in the same order and a poll never reshuffles
 * rows with equal values.
 *
 * This is the single source of truth for the ordering. The UI never sorts a
 * process list anywhere else and never relies on the arrival order of the
 * payload.
 */
object ProcessSort {
    const val CPU = "CPU"
    const val MEM = "MEM"
    const val VRAM = "VRAM"
    const val NAME = "NAME"
    const val PID = "PID"

    /** Header order shown in the UI. */
    val KEYS = listOf(CPU, MEM, VRAM, NAME, PID)

    /** Default primary key: system memory (PSS), descending (v1.9.4 mandate). */
    const val DEFAULT_KEY = MEM

    /** Only NAME reads best ascending; every numeric key defaults to descending. */
    fun defaultAscending(key: String): Boolean = key == NAME

    private fun cpu(p: GpuProcess): Double = p.cpuPercent ?: -1.0

    private fun memGb(p: GpuProcess): Double =
        p.systemMemGb ?: p.memoryGb ?: (p.rssMb?.div(1024.0)) ?: -1.0

    private fun name(p: GpuProcess): String = (p.name ?: "").lowercase()

    private fun pid(p: GpuProcess): Long = p.pid ?: -1L

    /**
     * Fixed tie-breakers. They run after the primary key and their direction
     * never flips with the primary one, so equal primary values always break
     * the same way. CPU desc -> memory (PSS) desc -> name asc -> PID asc.
     * PID is unique, so the order is total.
     */
    private val tieBreak: Comparator<GpuProcess> =
        compareByDescending<GpuProcess> { cpu(it) }
            .thenByDescending { memGb(it) }
            .thenBy { name(it) }
            .thenBy { pid(it) }

    private fun primary(key: String, vramMib: (GpuProcess) -> Double?): Comparator<GpuProcess> = when (key) {
        CPU -> compareByDescending { cpu(it) }
        VRAM -> compareByDescending { vramMib(it) ?: -1.0 }
        NAME -> compareBy { name(it) }
        PID -> compareByDescending { pid(it) }
        else -> compareByDescending { memGb(it) } // MEM (default)
    }

    /**
     * Returns [processes] in a total, deterministic order. [vramMib] supplies
     * the VRAM of a process for the VRAM key; it is ignored by the other keys.
     */
    fun order(
        processes: List<GpuProcess>,
        key: String,
        ascending: Boolean,
        vramMib: (GpuProcess) -> Double? = { null }
    ): List<GpuProcess> {
        val base = primary(key, vramMib)
        val directed = if (ascending) base.reversed() else base
        return processes.sortedWith(directed.then(tieBreak))
    }
}
