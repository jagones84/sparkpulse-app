package dev.sparkpulse.app

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConnectionState { OK, RETRY, OFFLINE }

data class DashboardState(
    val host: String = DEFAULT_HOST,
    val snapshot: StatusSnapshot = StatusSnapshot(),
    val connection: ConnectionState = ConnectionState.RETRY,
    val demoMode: Boolean = false,
    val updatedAtMillis: Long? = null,
    val consecutiveFailures: Int = 0,
    val pollIntervalMillis: Long = 2_000L,
    val history: List<TelemetryPoint> = emptyList(),
    val historyStartSeconds: Long? = null,
    val historyEndSeconds: Long? = null,
    val windowSeconds: Long = 300L,
    val models: List<ModelOption> = emptyList(),
    val modelCommandMessage: String? = null,
    val modelCommandInProgress: Boolean = false
)

/**
 * No built-in default host: the server address is user data. It is entered
 * once in the dashboard, persisted on the device (PulseConfig) and never
 * compiled into the app — nothing personal is hardcoded.
 */
const val DEFAULT_HOST = ""

// Number of consecutive failed polls before the UI marks the link OFFLINE.
// A single transient failure only shows RETRY and keeps the last good data.
private const val OFFLINE_AFTER_FAILURES = 2

class StatusViewModel(
    private val repository: StatusRepository = StatusRepository()
) : ViewModel() {
    var state = mutableStateOf(DashboardState())
        private set
    private var pollingJob: Job? = null
    private var modelPollingJob: Job? = null
    // When the model list was last re-read; drives the throttled re-read so
    // the shown loaded/unloaded state tracks the router within one interval.
    private var lastModelsRefreshAtMillis = 0L

    init {
        startPolling()
        refreshModels()
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val pollStartedAt = System.currentTimeMillis()
                refresh()
                val remainingInterval = state.value.pollIntervalMillis - (System.currentTimeMillis() - pollStartedAt)
                if (remainingInterval > 0) delay(remainingInterval)
            }
        }
    }

    fun setHost(host: String) {
        state.value = state.value.copy(host = host)
        refreshModels()
        refreshNow()
    }

    fun setPollIntervalMillis(intervalMillis: Int) {
        val interval = normalizePollIntervalMillis(intervalMillis)
        if (state.value.pollIntervalMillis == interval) return
        state.value = state.value.copy(pollIntervalMillis = interval)
        startPolling()
    }

    /** Explicit refresh (button / host change): also clears the last message. */
    fun refreshModels() = refreshModelsInternal(clearMessage = true)

    /** Throttled re-read driven by the poll loop: keeps the last message. */
    private fun refreshModelsIfDue() {
        if (!ModelRefresh.isDue(lastModelsRefreshAtMillis, System.currentTimeMillis())) return
        refreshModelsInternal(clearMessage = false)
    }

    private fun refreshModelsInternal(clearMessage: Boolean) {
        if (state.value.demoMode) return
        // A host without a model router has nothing to poll: do not hammer it.
        if (!state.value.snapshot.capabilities.modelRouter) return
        lastModelsRefreshAtMillis = System.currentTimeMillis()
        viewModelScope.launch {
            val host = state.value.host
            try {
                val models = withContext(Dispatchers.IO) { repository.fetchModels(host) }
                if (state.value.host == host) {
                    state.value = state.value.copy(
                        models = models,
                        modelCommandMessage = if (clearMessage) null else state.value.modelCommandMessage
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.value = state.value.copy(modelCommandMessage = "Model list error: ${e.message ?: "network unavailable"}")
            }
        }
    }

    fun switchModel(alias: String) {
        if (alias.isBlank() || state.value.modelCommandInProgress || state.value.demoMode) return
        modelPollingJob = viewModelScope.launch {
            val host = state.value.host
            state.value = state.value.copy(modelCommandInProgress = true, modelCommandMessage = "Starting switch to $alias…")
            try {
                withContext(Dispatchers.IO) { repository.switchModel(host, alias) }
                while (isActive) {
                    delay(2_000)
                    val models = withContext(Dispatchers.IO) { repository.fetchModels(host) }
                    state.value = state.value.copy(models = models)
                    if (models.any { it.alias == alias && it.loaded }) {
                        state.value = state.value.copy(modelCommandMessage = "Model $alias loaded")
                        refreshNow()
                        break
                    }
                    state.value = state.value.copy(modelCommandMessage = "Loading $alias…")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.value = state.value.copy(modelCommandMessage = "Switch failed: ${e.message ?: "network error"}")
            } finally {
                state.value = state.value.copy(modelCommandInProgress = false)
            }
        }
    }

    fun dismissModelMessage() {
        state.value = state.value.copy(modelCommandMessage = null)
    }

    fun toggleDemoMode() {
        state.value = state.value.copy(
            demoMode = !state.value.demoMode,
            snapshot = if (!state.value.demoMode) DemoStatus.snapshot else state.value.snapshot
        )
        if (state.value.demoMode) dismissModelMessage() else refreshModels()
    }

    fun setWindowSeconds(windowSeconds: Long) {
        if (state.value.windowSeconds == windowSeconds) return
        state.value = state.value.copy(windowSeconds = windowSeconds, history = emptyList())
        refreshNow()
    }

    fun refreshNow() {
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        val current = state.value
        if (current.demoMode) return
        try {
            val snapshot = withContext(Dispatchers.IO) { repository.fetch(current.host) }
            if (state.value.host != current.host || state.value.demoMode) return
            state.value = state.value.copy(
                snapshot = snapshot,
                connection = ConnectionState.OK,
                updatedAtMillis = System.currentTimeMillis(),
                consecutiveFailures = 0
            )
            // Keep the model list tracking reality on the poll cadence, so a
            // model unloaded on the machine stops showing as loaded within
            // one interval (throttled; no cache beyond it).
            refreshModelsIfDue()
            viewModelScope.launch {
                runCatching { withContext(Dispatchers.IO) { repository.fetchHistory(current.host, current.windowSeconds) } }
                    .onSuccess { history ->
                        if (state.value.host == current.host && !state.value.demoMode) {
                            state.value = state.value.copy(
                                history = history.points,
                                historyStartSeconds = history.startSeconds,
                                historyEndSeconds = history.endSeconds
                            )
                        }
                    }
            }
        } catch (e: CancellationException) {
            throw e // never swallow coroutine cancellation
        } catch (e: Exception) {
            if (state.value.host != current.host) return
            // Keep the last known good snapshot: never swap real data for
            // demo/empty values on a failed poll. Only the connection flag
            // changes, and only after enough consecutive failures.
            val failures = current.consecutiveFailures + 1
            state.value = state.value.copy(
                connection = if (failures >= OFFLINE_AFTER_FAILURES) ConnectionState.OFFLINE else ConnectionState.RETRY,
                consecutiveFailures = failures
            )
        }
    }
}

private object DemoStatus {
    val snapshot = StatusSnapshot(
        host = "demo",
        cpu = CpuStatus(
            utilization = 38.0,
            perCore = listOf(72.0, 65.0, 40.0, 22.0, 90.0, 55.0, 31.0, 18.0, 47.0, 60.0, 25.0, 12.0, 80.0, 44.0, 36.0, 20.0, 58.0, 29.0, 15.0, 8.0),
            count = 20, freqMhz = 2800.0, freqMaxMhz = 3354.0, temperatureC = 57.0, load = listOf(4.2, 3.8, 3.1)
        ),
        network = IoRates(rxBps = 1_200_000.0, txBps = 340_000.0),
        disk = DiskStatus(usedGb = 1840.0, totalGb = 4096.0, readBps = 52_000_000.0, writeBps = 8_000_000.0),
        system = SystemInfo(os = "Linux demo", arch = "aarch64", cpuName = "GB10 Grace (20-core ARM)"),
        gpu = GpuStatus(utilization = 47.0, temperatureC = 52.0, powerW = 68.0, totalPowerW = 120.0),
        memory = MemoryStatus(
            unifiedUsedGb = 74.2, unifiedTotalGb = 128.0, ramUsedGb = 74.2, ramTotalGb = 128.0,
            systemUsedGb = 74.2, systemTotalGb = 128.0, systemProcsSumGb = 39.4,
            systemProcsCount = 10, systemOtherGb = 34.8, reconcileToleranceGb = 1.0, vramUsedGb = 42.8
        ),
        model = ModelStatus(loaded = true, name = "qwen-local-32b", vramGb = 42.8, pid = 62124),
        topProcesses = listOf(
            GpuProcess(62124, "llama-server", 42.8, cpuPercent = 202.1, cpuPercentTotal = 10.1, cpuCores = 2.02, systemMemGb = 42.8, pssMb = 43827.2),
            GpuProcess(4821, "comfyui", 8.4, cpuPercent = 41.0, cpuPercentTotal = 2.05, cpuCores = 0.41, systemMemGb = 8.4, pssMb = 8601.6),
            GpuProcess(790, "python", 3.2, cpuPercent = 9.0, cpuPercentTotal = 0.45, cpuCores = 0.09, systemMemGb = 3.2, pssMb = 3276.8)
        ),
        uptimeSeconds = 345_600
    )
}
