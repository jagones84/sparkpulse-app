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
    const val GPU = "GPU"
    const val MEM = "MEM"
    const val VRAM = "VRAM"
    const val NAME = "NAME"
    const val PID = "PID"

    /**
     * Canonical header order. GPU comes right after CPU; VRAM stays where the
     * DGX list has always shown it. Use [keys] to show only the keys a host
     * can actually fill (a host without per-process GPU/VRAM data must not
     * present a dead column). On the DGX that is CPU/MEM/VRAM/NAME/PID, on
     * Windows CPU/GPU/MEM/NAME/PID.
     */
    val KEYS = listOf(CPU, GPU, MEM, VRAM, NAME, PID)

    /** Default primary key: system memory (PSS), descending (v1.9.4 mandate). */
    const val DEFAULT_KEY = MEM

    /** Only NAME reads best ascending; every numeric key defaults to descending. */
    fun defaultAscending(key: String): Boolean = key == NAME

    /**
     * The subset of [KEYS] a host can sort by. [gpu] enables the GPU key only
     * when the host reports a real per-process GPU figure; [vram] enables the
     * VRAM key only when the host reports per-process VRAM. Everything else is
     * always shown.
     */
    fun keys(gpu: Boolean, vram: Boolean): List<String> = KEYS.filter { key ->
        when (key) {
            GPU -> gpu
            VRAM -> vram
            else -> true
        }
    }

    /**
     * Header label for a key on a host. The system-memory key reads MEM on a
     * unified-memory host and **RAM** where the host also reports a separate
     * per-process VRAM, so the two memory columns can never be confused.
     */
    fun label(key: String, separateVram: Boolean): String =
        if (key == MEM && separateVram) "RAM" else key

    private fun cpu(p: GpuProcess): Double = p.cpuPercentTotal ?: p.cpuPercent ?: -1.0

    private fun gpu(p: GpuProcess): Double = p.gpuPercent ?: -1.0

    private fun memGb(p: GpuProcess): Double =
        p.systemMemGb ?: p.memoryGb ?: (p.rssMb?.div(1024.0)) ?: -1.0

    private fun name(p: GpuProcess): String = (p.name ?: "").lowercase()

    private fun pid(p: GpuProcess): Long = p.pid ?: -1L

    /**
     * Fixed tie-breakers. They run after the primary key and their direction
     * never flips with the primary one, so equal primary values always break
     * the same way. CPU desc -> memory (PSS) desc -> name asc -> PID asc.
     * PID is unique, so the order is total. (Unchanged by the GPU key: the GPU
     * value is a primary key only, exactly like the others.)
     */
    private val tieBreak: Comparator<GpuProcess> =
        compareByDescending<GpuProcess> { cpu(it) }
            .thenByDescending { memGb(it) }
            .thenBy { name(it) }
            .thenBy { pid(it) }

    private fun primary(key: String, vramMib: (GpuProcess) -> Double?): Comparator<GpuProcess> = when (key) {
        CPU -> compareByDescending { cpu(it) }
        GPU -> compareByDescending { gpu(it) }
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
