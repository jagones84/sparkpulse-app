package dev.sparkpulse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// palette dal tema condiviso (ForgeTheme.kt) — nessuna ridefinizione
// locale, cosi' un cambio tema tocca un solo file.
private val Ink = ForgeInk
private val Panel = ForgePanel
private val PanelRaised = ForgePanelRaised
private val TextMain = ForgeTextMain
private val TextMuted = ForgeTextMuted
private val Mint = ForgeMint
private val Amber = ForgeAmber
private val Coral = ForgeCoral
private val Blue = ForgeBlue
private val Violet = ForgeViolet
private val Accent = ForgeAccent
private val Line = ForgeLine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(10, 14, 20)
        window.navigationBarColor = android.graphics.Color.rgb(10, 14, 20)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(background = Ink, surface = Panel, primary = Mint)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
                    SparkPulseRoot()
                }
            }
        }
    }
}

/** On-device persistence for the one piece of user data the app needs:
 *  the SparkPulse server hosts (the DGX box and the Windows PC). Nothing
 *  personal is compiled into the app. */
object PulseConfig {
    const val DGX = "dgx"
    const val WINDOWS = "windows"

    private const val PREFS = "sparkpulse"

    private fun key(slot: String) = if (slot == WINDOWS) "server_host_windows" else "server_host"

    fun host(context: android.content.Context, slot: String): String? =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(key(slot), null)?.takeIf { it.isNotBlank() }

    fun save(context: android.content.Context, slot: String, host: String) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(key(slot), host.trim()).apply()
    }
}

@Composable
private fun SparkPulseRoot() {
    // One poller per host: the same composables render whichever is selected,
    // so the Windows tab is the DGX dashboard, not a second implementation.
    val dgxModel: StatusViewModel = viewModel(key = "dgx")
    val winModel: StatusViewModel = viewModel(key = "windows")
    val chatModel: ChatViewModel = viewModel()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        PulseConfig.host(context, PulseConfig.DGX)?.let { if (dgxModel.state.value.host != it) dgxModel.setHost(it) }
        PulseConfig.host(context, PulseConfig.WINDOWS)?.let { if (winModel.state.value.host != it) winModel.setHost(it) }
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    var hostSlot by rememberSaveable { mutableStateOf(PulseConfig.DGX) }
    val activeModel = if (hostSlot == PulseConfig.WINDOWS) winModel else dgxModel
    Column(Modifier.fillMaxSize()) {
        SparkTabBar(tab) { tab = it }
        if (tab == 0) HostBar(hostSlot) { hostSlot = it }
        Box(Modifier.weight(1f)) {
            when (tab) {
                1 -> ChatScreen(host = dgxModel.state.value.host, model = chatModel)
                else -> SparkPulseDashboard(activeModel, hostSlot)
            }
        }
    }
}

/** DGX | WINDOWS switch; the selected host drives the whole PULSE tab. */
@Composable
private fun HostBar(current: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(PulseConfig.DGX to "DGX SPARK", PulseConfig.WINDOWS to "WINDOWS PC").forEach { (slot, label) ->
            AccentPill(text = label, selected = current == slot, onClick = { onSelect(slot) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SparkTabBar(current: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .background(Panel, RoundedCornerShape(50))
            .border(BorderStroke(1.dp, Line), RoundedCornerShape(50))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        listOf("📊 PULSE", "💬 CHAT").forEachIndexed { index, label ->
            AccentPill(
                text = label,
                selected = current == index,
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SparkPulseDashboard(model: StatusViewModel = viewModel(), hostSlot: String = PulseConfig.DGX) {
    val context = LocalContext.current
    val state = model.state.value
    val caps = state.snapshot.capabilities
    var hostInput by remember(state.host) { mutableStateOf(state.host) }
    var modelToConfirm by remember { mutableStateOf<ModelOption?>(null) }
    var rangeMenuOpen by remember { mutableStateOf(false) }
    // Expansion is anchored to the PID and saved, so polling never closes
    // the row the user opened (-1 means "nothing expanded"; PIDs are > 0).
    var expandedPid by rememberSaveable { mutableStateOf(-1L) }
    // Default order is by system memory (PSS), descending. The key and the
    // direction are saved, so a poll never resets the user's choice.
    var procSortKey by rememberSaveable { mutableStateOf(ProcessSort.DEFAULT_KEY) }
    var procSortAsc by rememberSaveable { mutableStateOf(ProcessSort.defaultAscending(ProcessSort.DEFAULT_KEY)) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("SPARKPULSE", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    // The heading names the host being viewed, not the DGX:
                    // the Windows tab must not carry a DGX label.
                    GradientTitle(if (hostSlot == PulseConfig.WINDOWS) "Windows PC" else "DGX Spark", fontSize = 30)
                }
                ConnectionBadge(state.connection, state.demoMode)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("GPU UTIL", state.snapshot.gpu.utilization?.let { "${it.toInt()}%" } ?: "—", Mint, Modifier.weight(1f))
                MetricTile("TEMP", state.snapshot.gpu.temperatureC?.let { "${it.toInt()}°C" } ?: "—", Amber, Modifier.weight(1f))
                MetricTile(
                    "GPU POWER",
                    state.snapshot.gpu.powerW?.let { "${it.toInt()}W" } ?: "—",
                    Color(0xFF8DB8FF),
                    Modifier.weight(1f),
                    state.snapshot.gpu.totalPowerW?.let { "${it.toInt()}W total" }
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                MetricTile("CPU UTIL", state.snapshot.cpu.utilization?.let { "${it.toInt()}%" } ?: "—", Violet, Modifier.weight(1f))
                MetricTile("CPU TEMP", state.snapshot.cpu.temperatureC?.let { "${it.toInt()}°C" } ?: "—", Coral, Modifier.weight(1f))
                MetricTile(
                    "CPU FREQ",
                    state.snapshot.cpu.freqMhz?.let { "${(it / 1000.0).oneDecimal()} GHz" } ?: "—",
                    Blue,
                    Modifier.weight(1f),
                    state.snapshot.cpu.freqMaxMhz?.let { "max ${(it / 1000.0).oneDecimal()} GHz" }
                )
            }
        }
        item {
            if (caps.unifiedMemory) {
                val memUsed = state.snapshot.memory.systemUsedGb
                val memTotal = state.snapshot.memory.systemTotalGb
                MetricTile(
                    "UNIFIED MEMORY",
                    pctLabel(memUsed, memTotal),
                    Accent,
                    Modifier.fillMaxWidth(),
                    gbPairLabel(memUsed, memTotal)
                )
            } else {
                // Dedicated card: VRAM and system RAM are two different
                // counters and are never merged into one number.
                val mem = state.snapshot.memory
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile(
                        "GPU VRAM",
                        pctLabel(mem.vramUsedGb, mem.vramTotalGb),
                        Amber,
                        Modifier.weight(1f),
                        gbPairLabel(mem.vramUsedGb, mem.vramTotalGb)
                    )
                    MetricTile(
                        "SYSTEM RAM",
                        pctLabel(mem.systemUsedGb, mem.systemTotalGb),
                        Accent,
                        Modifier.weight(1f),
                        gbPairLabel(mem.systemUsedGb, mem.systemTotalGb)
                    )
                }
            }
        }
        item {
            SectionCard(title = "CPU · HEATMAP CORE", trailing = state.snapshot.cpu.count?.let { "$it CORE" } ?: "") {
                CpuHeatmap(state.snapshot.cpu.perCore)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SmallStat("LOAD 1M", state.snapshot.cpu.load.getOrNull(0), null, "")
                    SmallStat("LOAD 5M", state.snapshot.cpu.load.getOrNull(1), null, "")
                    SmallStat("LOAD 15M", state.snapshot.cpu.load.getOrNull(2), null, "")
                    SmallStat("GPU CLOCK", state.snapshot.gpu.clockMhz?.toInt()?.toDouble(), null, "MHz")
                }
                if (caps.unifiedMemory) {
                    Text(
                        "GPU clock near-fixed on GB10 (driver) · max ${state.snapshot.gpu.clockMaxMhz?.toInt() ?: "—"} MHz",
                        color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        item {
            val mem = state.snapshot.memory
            // The per-process memory figure is PSS only where the kernel
            // exposes it; on a host without PSS the reported value is RSS.
            val memMetric = if (caps.processPss) "PSS" else "RSS"
            if (caps.unifiedMemory) {
                MemoryCounterCard("UNIFIED MEMORY", mem.systemUsedGb, mem.systemTotalGb, "USED · SYSTEM") {
                    Spacer(Modifier.height(10.dp))
                    BreakdownRow("Top ${mem.systemProcsCount ?: "—"} processes · $memMetric", gbLabel(mem.systemProcsSumGb))
                    BreakdownRow("Rest · kernel · cache", gbLabel(mem.systemOtherGb))
                    BreakdownRow("= System used", gbLabel(mem.systemUsedGb), emphasize = true)
                    ReconcileDelta(mem.systemUsedGb, mem.systemProcsSumGb, mem.systemOtherGb, mem.reconcileToleranceGb)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("GPU-ATTRIBUTED VRAM", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(gbLabel(mem.vramUsedGb), color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "On GB10 VRAM is part of unified memory — not additive.",
                        color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                }
            } else {
                // Two separate, labelled counters — a dedicated card's VRAM and
                // the system RAM are different memories and are never merged.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MemoryCounterCard("GPU VRAM", mem.vramUsedGb, mem.vramTotalGb, "USED · VRAM") {
                        Spacer(Modifier.height(10.dp))
                        BreakdownRow("Used (device-wide)", gbLabel(mem.vramUsedGb))
                        BreakdownRow("= VRAM used", gbLabel(mem.vramUsedGb), emphasize = true)
                        Text(
                            "Dedicated GPU memory — counted separately from system RAM.",
                            color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    MemoryCounterCard("SYSTEM RAM", mem.systemUsedGb, mem.systemTotalGb, "USED · SYSTEM") {
                        Spacer(Modifier.height(10.dp))
                        BreakdownRow("Top ${mem.systemProcsCount ?: "—"} processes · $memMetric", gbLabel(mem.systemProcsSumGb))
                        BreakdownRow("Rest · kernel · cache", gbLabel(mem.systemOtherGb))
                        BreakdownRow("= System used", gbLabel(mem.systemUsedGb), emphasize = true)
                        ReconcileDelta(mem.systemUsedGb, mem.systemProcsSumGb, mem.systemOtherGb, mem.reconcileToleranceGb)
                    }
                }
            }
        }
        item {
            SectionCard(title = "LOADED MODEL", trailing = if (caps.modelRouter) state.snapshot.model.vramGb?.let { "${it.oneDecimal()} GB" } ?: "" else "") {
                Text(
                    text = when {
                        !caps.modelRouter -> "Not available on this host"
                        state.snapshot.model.loaded == false -> "No active model"
                        state.snapshot.model.name != null -> state.snapshot.model.name
                        state.snapshot.model.loaded == true -> "Model active"
                        else -> "Waiting for data"
                    },
                    color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (state.snapshot.model.pid != null && caps.modelRouter) Text("PID ${state.snapshot.model.pid}", color = TextMuted, fontSize = 12.sp)
            }
        }
        item {
            SectionCard(title = "MODELS", trailing = if (state.modelCommandInProgress) "SWITCHING" else "") {
                if (!caps.modelRouter) {
                    Text("Not available on this host — no model router", color = TextMuted, fontSize = 13.sp)
                } else if (state.models.isEmpty()) {
                    Text("Model list unavailable", color = TextMuted, fontSize = 13.sp)
                } else state.models.forEach { option ->
                    Row(
                    Modifier.fillMaxWidth().clickable(enabled = !state.demoMode && !state.modelCommandInProgress && !option.loaded) { modelToConfirm = option }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (option.loaded) "LOADED" else "AVAILABLE", color = if (option.loaded) Mint else TextMuted,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(78.dp))
                        Text(option.alias, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!option.loaded) Text("›", color = Mint, fontSize = 22.sp)
                    }
                }
                if (caps.modelRouter) {
                    Button(onClick = model::refreshModels, enabled = !state.demoMode, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised, contentColor = TextMain)) {
                        Text("REFRESH MODELS")
                    }
                    state.modelCommandMessage?.let {
                        Text(it, color = if (it.contains("failed", true) || it.contains("Error", true)) Coral else Mint,
                            fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        item {
            SectionCard(title = "TELEMETRY", trailing = when (state.windowSeconds) {
                300L -> "LAST 5 MIN"; 900L -> "LAST 15 MIN"; 3600L -> "LAST 1 H"
                21600L -> "LAST 6 H"; else -> "LAST 24 H"
            }) {
                val ranges = listOf(300L to "5 min", 900L to "15 min", 3600L to "1 h", 21600L to "6 h", 86400L to "24 h")
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    ExposedDropdownMenuBox(expanded = rangeMenuOpen, onExpandedChange = { rangeMenuOpen = it }) {
                        OutlinedTextField(
                            value = ranges.firstOrNull { it.first == state.windowSeconds }?.second ?: "5 min",
                            onValueChange = {}, readOnly = true, singleLine = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = rangeMenuOpen) },
                            modifier = Modifier.menuAnchor().width(118.dp),
                            textStyle = TextStyle(fontSize = 12.sp, color = TextMain)
                        )
                        ExposedDropdownMenu(expanded = rangeMenuOpen, onDismissRequest = { rangeMenuOpen = false }) {
                            ranges.forEach { (secs, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 13.sp) },
                                    onClick = { rangeMenuOpen = false; model.setWindowSeconds(secs) }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                TelemetryChart("CPU UTIL", state.history, { it.cpuUtilization }, { it.cpuUtilizationMin }, { it.cpuUtilizationMax }, "%", Violet, 100.0, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("GPU UTIL", state.history, { it.gpuUtilization }, { it.gpuUtilizationMin }, { it.gpuUtilizationMax }, "%", Mint, 100.0, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("GPU TEMP", state.history, { it.gpuTemperatureC }, { it.gpuTemperatureCMin }, { it.gpuTemperatureCMax }, "°C", Amber, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("CPU TEMP", state.history, { it.cpuTemperatureC }, { it.cpuTemperatureCMin }, { it.cpuTemperatureCMax }, "°C", Coral, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("GPU POWER", state.history, { it.gpuPowerW }, { it.gpuPowerWMin }, { it.gpuPowerWMax }, "W", Blue, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                if (caps.unifiedMemory) {
                    TelemetryChart(
                        "UNIFIED MEMORY",
                        state.history,
                        { it.unifiedUsedGb }, { it.unifiedUsedGbMin }, { it.unifiedUsedGbMax },
                        "GB", Blue, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds
                    )
                } else {
                    // Dedicated memory: system RAM and the card's VRAM are two
                    // independent series, so they get two separate charts from
                    // the same component.
                    TelemetryChart(
                        "SYSTEM RAM",
                        state.history,
                        { it.systemUsedGb }, { it.systemUsedGbMin }, { it.systemUsedGbMax },
                        "GB", Blue, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds
                    )
                    Spacer(Modifier.height(12.dp))
                    TelemetryChart(
                        "GPU VRAM",
                        state.history,
                        { it.vramUsedGb }, { it.vramUsedGbMin }, { it.vramUsedGbMax },
                        "GB", Amber, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds
                    )
                }
                Spacer(Modifier.height(12.dp))
                TelemetryChart("NET RX", state.history, { it.netRxBps?.div(1_000_000.0) }, { it.netRxBpsMin?.div(1_000_000.0) }, { it.netRxBpsMax?.div(1_000_000.0) }, "MB/s", Mint, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("NET TX", state.history, { it.netTxBps?.div(1_000_000.0) }, { it.netTxBpsMin?.div(1_000_000.0) }, { it.netTxBpsMax?.div(1_000_000.0) }, "MB/s", Amber, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("DISK READ", state.history, { it.diskReadBps?.div(1_000_000.0) }, { it.diskReadBpsMin?.div(1_000_000.0) }, { it.diskReadBpsMax?.div(1_000_000.0) }, "MB/s", Violet, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
                Spacer(Modifier.height(12.dp))
                TelemetryChart("DISK WRITE", state.history, { it.diskWriteBps?.div(1_000_000.0) }, { it.diskWriteBpsMin?.div(1_000_000.0) }, { it.diskWriteBpsMax?.div(1_000_000.0) }, "MB/s", Coral, null, state.historyStartSeconds, state.historyEndSeconds, state.windowSeconds)
            }
        }
        item {
            SectionCard(title = "SYSTEM · NET · DISK", trailing = state.snapshot.system.arch ?: "") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ratePair(state.snapshot.network.rxBps).let { SmallStat("NET RX", it.first, null, it.second) }
                    ratePair(state.snapshot.network.txBps).let { SmallStat("NET TX", it.first, null, it.second) }
                    ratePair(state.snapshot.disk.readBps).let { SmallStat("DISK R", it.first, null, it.second) }
                    ratePair(state.snapshot.disk.writeBps).let { SmallStat("DISK W", it.first, null, it.second) }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SmallStat("DISK", state.snapshot.disk.usedGb, state.snapshot.disk.totalGb)
                    SmallStat("SWAP", state.snapshot.memory.swapUsedGb, state.snapshot.memory.swapTotalGb)
                    SmallStat("UPTIME", state.snapshot.uptimeSeconds?.let { it / 3600.0 }, null, "h")
                }
                state.snapshot.system.os?.let {
                    Text("$it · ${state.snapshot.system.cpuName ?: ""}", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
        item {
            SectionCard(title = "VRAM · GPU PROCESSES", trailing = state.snapshot.memory.vramUsedGb?.let { "${it.oneDecimal()} GB" } ?: "") {
                if (!caps.processVram) {
                    // No per-process VRAM source on this host: the rows would
                    // all read "—", so show the honest device-wide number
                    // instead of a list of dead values.
                    Text(
                        "Per-process VRAM is not exposed on this host. " +
                            "Device-wide used: ${gbLabel(state.snapshot.memory.vramUsedGb)}.",
                        color = TextMuted, fontSize = 13.sp
                    )
                } else if (state.snapshot.gpuProcesses.isEmpty()) {
                    Text("No process using VRAM", color = TextMuted, fontSize = 13.sp)
                } else {
                    state.snapshot.gpuProcesses.forEach { gp ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(gp.name ?: "process", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("PID ${gp.pid ?: "—"}", color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(end = 10.dp))
                        Text(gp.vramMib?.let { if (it >= 1024) "${(it / 1024.0).oneDecimal()} GB" else "${it.toInt()} MB" } ?: "—",
                            color = Amber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    }
                    val sumMib = state.snapshot.gpuProcesses.sumOf { it.vramMib ?: 0.0 }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Sum of compute processes", color = TextMuted, fontSize = 12.sp)
                        Text(if (sumMib >= 1024) "${(sumMib / 1024.0).oneDecimal()} GB" else "${sumMib.toInt()} MB", color = TextMain, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TOTAL ATTRIBUTED VRAM", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(state.snapshot.memory.vramUsedGb?.let { "${it.oneDecimal()} GB" } ?: "—", color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (state.snapshot.gpuGraphicsProcesses.isNotEmpty()) {
                        Text(
                            "Unattributed: ${state.snapshot.gpuGraphicsProcesses.joinToString(", ") { it.name ?: "?" }} — graphics/desktop share the same unified memory (GB10 exposes no separate FB total).",
                            color = TextMuted, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
        item {
            SectionCard(title = "TOP PROCESSES", trailing = "${state.snapshot.topProcesses.size} / 10") {
                // Only the keys this host can actually fill are offered: a host
                // without per-process GPU or VRAM data shows no dead column.
                val sortKeys = ProcessSort.keys(caps.processGpu, caps.processVram)
                val activeSortKey = if (procSortKey in sortKeys) procSortKey else ProcessSort.DEFAULT_KEY
                // Where a separate VRAM column exists the memory key reads RAM.
                val separateVram = caps.processVram && !caps.unifiedMemory
                Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    sortKeys.forEach { key ->
                        val active = activeSortKey == key
                        Text(
                            text = ProcessSort.label(key, separateVram) + if (active) (if (procSortAsc) " ↑" else " ↓") else "",
                            color = if (active) Mint else TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, softWrap = false,
                            modifier = Modifier.clickable {
                                if (procSortKey == key) procSortAsc = !procSortAsc
                                else { procSortKey = key; procSortAsc = ProcessSort.defaultAscending(key) }
                            }
                        )
                    }
                }
                // The hint gets its own line: inline it squeezes the keys.
                Text("tap header = sort · tap row = details", color = TextMuted, fontSize = 10.sp, maxLines = 1, softWrap = false)
                // Single source of truth for the order (total + deterministic,
                // fixed tie-breakers); see ProcessSort. Per-process VRAM comes
                // from the process row itself, falling back to the GPU-process
                // list (old servers carried it only there).
                val sortedProcs = ProcessSort.order(
                    state.snapshot.topProcesses,
                    activeSortKey,
                    procSortAsc
                ) { p -> p.vramMib ?: state.snapshot.gpuProcesses.firstOrNull { it.pid == p.pid }?.vramMib }
                if (sortedProcs.isEmpty()) {
                    Text("No processes", color = TextMuted, fontSize = 14.sp)
                } else sortedProcs.forEachIndexed { index, process ->
                    val expanded = process.pid != null && expandedPid == process.pid
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { expandedPid = if (expanded) -1L else (process.pid ?: -1L) }
                            .padding(vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (index < 9) "0${index + 1}" else "${index + 1}", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
                            Text(process.name ?: "Unnamed process", color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            cpuRowLabel(process)?.let { Text("$it · ", color = TextMuted, fontSize = 13.sp, maxLines = 1, softWrap = false) }
                            gpuRowLabel(process, caps.processGpu)?.let { Text("$it · ", color = TextMuted, fontSize = 13.sp, maxLines = 1, softWrap = false) }
                            // A phone row cannot hold CPU, GPU% and both memories:
                            // it shows the memory the list is sorted by. Under the
                            // VRAM key every row shows its dedicated VRAM (0 when
                            // the process holds none) so the column stays coherent
                            // with the ordering; the expanded row always shows both.
                            if (activeSortKey == ProcessSort.VRAM && caps.processVram) {
                                Text(vramLabel(process.vramMib ?: 0.0)!!, color = Amber, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            } else {
                                Text(systemMemLabel(process.systemMemGb, process.rssMb), color = TextMuted, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            }
                            Text(if (expanded) " ▴" else " ▾", color = TextMuted, fontSize = 13.sp)
                        }
                        if (expanded) {
                            val vramMib = process.vramMib
                                ?: state.snapshot.gpuProcesses.firstOrNull { it.pid == process.pid }?.vramMib
                            Text(
                                "PID ${process.pid ?: "—"} · PPID ${process.ppid ?: "—"} · USER ${process.user ?: "—"}\n" +
                                    "CPU ${cpuDetailLabel(process)}" +
                                    (gpuDetailLabel(process, caps.processGpu)?.let { " · $it" } ?: "") + " · " +
                                    "MEM ${process.memPercent?.oneDecimal() ?: "—"}% · " +
                                    "RSS ${process.rssMb?.let { "${it.toInt()} MB" } ?: "—"} · PSS ${process.pssMb?.let { "${it.toInt()} MB" } ?: "—"} · " +
                                    "RUNNING ${process.elapsedSeconds?.let { formatElapsed(it) } ?: "—"}" +
                                    (vramLabel(vramMib)?.let { "\n$it" } ?: ""),
                                color = TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
                            )
                            Text(process.cmdline ?: process.name ?: "", color = TextMain, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        item {
            // The card names the host being configured, like the header: the
            // Windows view must not carry a DGX label.
            SectionCard(title = if (hostSlot == PulseConfig.WINDOWS) "PC CONNECTION" else "DGX CONNECTION") {
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = { Text("Host or Tailscale IP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { model.setHost(hostInput) })
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { model.setHost(hostInput); PulseConfig.save(context, hostSlot, hostInput) }, modifier = Modifier.weight(1f)) { Text("SAVE HOST") }
                    Button(
                        onClick = model::toggleDemoMode,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = PanelRaised, contentColor = TextMain)
                    ) { Text(if (state.demoMode) "EXIT DEMO" else "DEMO OFFLINE") }
                }
                Text("POLL INTERVAL", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1_000, 2_000, 5_000).forEach { interval ->
                        Button(
                            onClick = { model.setPollIntervalMillis(interval) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.pollIntervalMillis == interval.toLong()) Mint else PanelRaised,
                                contentColor = if (state.pollIntervalMillis == interval.toLong()) Ink else TextMain
                            )
                        ) { Text("${interval / 1_000} s") }
                    }
                }
            }
        }
        item {
            Text(
                text = when {
                    state.demoMode -> "SAMPLE DATA · live updates paused · interval ${state.pollIntervalMillis / 1_000} s"
                    state.connection == ConnectionState.OK -> "LIVE · ${state.snapshot.host ?: state.host}${state.updatedAtMillis?.let { " · ${Date(it).clockTime()}" } ?: ""} · poll every ${state.pollIntervalMillis / 1_000} s"
                    state.connection == ConnectionState.RETRY -> "RECONNECTING · last real data · retry every ${state.pollIntervalMillis / 1_000} s"
                    else -> "OFFLINE · last real data${state.updatedAtMillis?.let { " · ${Date(it).clockTime()}" } ?: ""} · retry every ${state.pollIntervalMillis / 1_000} s"
                },
                color = TextMuted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
            )
        }
    }
    modelToConfirm?.let { option ->
        AlertDialog(
            onDismissRequest = { modelToConfirm = null },
            title = { Text("Switch model?") },
            text = { Text("Switching unloads the current model and can take ~60 s. Continue with ${option.alias}?") },
            confirmButton = {
                Button(onClick = {
                    modelToConfirm = null
                    model.switchModel(option.alias)
                }) { Text("SWITCH MODEL") }
            },
            dismissButton = { Button(onClick = { modelToConfirm = null }) { Text("CANCEL") } },
            containerColor = Panel,
            titleContentColor = TextMain,
            textContentColor = TextMuted
        )
    }
}

@Composable
private fun CpuHeatmap(perCore: List<Double>) {
    if (perCore.isEmpty()) {
        Text("Core data unavailable", color = TextMuted, fontSize = 12.sp)
        return
    }
    val columns = 5
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        perCore.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEachIndexed { colIndex, value ->
                    val frac = (value / 100.0).toFloat().coerceIn(0f, 1f)
                    val cellColor = when {
                        frac > 0.85f -> Coral
                        frac > 0.6f -> Amber
                        frac > 0.3f -> Color(0xFF7BC47F)
                        else -> Mint
                    }
                    Box(
                        Modifier.weight(1f).height(52.dp)
                            .background(cellColor.copy(alpha = 0.25f + frac * 0.65f), RoundedCornerShape(8.dp))
                            .border(BorderStroke(1.dp, Line), RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("C${rowIndex * columns + colIndex}", color = TextMain, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text("${value.toInt()}%", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun TelemetryChart(
    title: String,
    history: List<TelemetryPoint>,
    value: (TelemetryPoint) -> Double?,
    minValue: (TelemetryPoint) -> Double?,
    maxValue: (TelemetryPoint) -> Double?,
    unit: String,
    color: Color,
    fixedMaximum: Double?,
    windowStartSeconds: Long?,
    windowEndSeconds: Long?,
    windowSeconds: Long
) {
    data class ChartPoint(val ts: Long, val v: Double, val lo: Double, val hi: Double)
    val points = history.mapNotNull { sample ->
        value(sample)?.let { v -> ChartPoint(sample.timestampSeconds, v, minValue(sample) ?: v, maxValue(sample) ?: v) }
    }
    val current = points.lastOrNull()?.v
    // FIXED window domain [end - window, end] from the server window:
    // never auto-zoom to the data extent; empty time stays empty.
    val endSec = windowEndSeconds ?: windowStartSeconds?.plus(windowSeconds)
        ?: points.lastOrNull()?.ts ?: (System.currentTimeMillis() / 1000)
    val startSec = endSec - windowSeconds
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Text(current?.let { "${it.oneDecimal()} $unit" } ?: "—", color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.fillMaxWidth().height(72.dp).padding(top = 5.dp)) {
            val left = 2f
            val right = size.width - 2f
            val top = 4f
            val bottom = size.height - 4f
            drawLine(PanelRaised, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())
            if (points.isNotEmpty()) {
                // Honest Y: fixed scale when known, else sized to the
                // min-max envelope peak (never clipped, never smoothed).
                val maximum = fixedMaximum ?: (points.maxOf { it.hi } * 1.15).coerceAtLeast(1.0)
                fun x(ts: Long): Float =
                    left + ((ts - startSec).toDouble() / windowSeconds.toDouble()).toFloat().coerceIn(0f, 1f) * (right - left)
                fun y(v: Double): Float =
                    bottom - (v / maximum).toFloat().coerceIn(0f, 1f) * (bottom - top)
                val envelope = points.filter { it.hi > it.lo }
                if (envelope.size >= 2) {
                    val band = Path()
                    envelope.forEachIndexed { index, p ->
                        if (index == 0) band.moveTo(x(p.ts), y(p.hi)) else band.lineTo(x(p.ts), y(p.hi))
                    }
                    for (index in envelope.indices.reversed()) {
                        val p = envelope[index]
                        band.lineTo(x(p.ts), y(p.lo))
                    }
                    band.close()
                    drawPath(band, color.copy(alpha = 0.22f))
                }
                if (points.size >= 2) {
                    // Straight segments only: no spline, no moving average.
                    val path = Path()
                    points.forEachIndexed { index, p ->
                        if (index == 0) path.moveTo(x(p.ts), y(p.v)) else path.lineTo(x(p.ts), y(p.v))
                    }
                    drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                } else {
                    drawCircle(color, radius = 3.dp.toPx(), center = Offset(x(points[0].ts), y(points[0].v)))
                }
            }
        }
        if (points.isEmpty()) Text("No data", color = TextMuted, fontSize = 10.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(axisLabel(startSec, windowSeconds), color = TextMuted, fontSize = 9.sp)
            Text(axisLabel(endSec, windowSeconds), color = TextMuted, fontSize = 9.sp)
        }
    }
}

private fun axisLabel(epochSeconds: Long, windowSeconds: Long): String =
    if (windowSeconds >= 86_400L) SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(Date(epochSeconds * 1_000))
    else Date(epochSeconds * 1_000).clockTime()

private fun formatElapsed(totalSeconds: Long): String = when {
    totalSeconds >= 86_400 -> "${totalSeconds / 86_400}d ${(totalSeconds % 86_400) / 3600}h"
    totalSeconds >= 3600 -> "${totalSeconds / 3600}h ${(totalSeconds % 3600) / 60}m"
    totalSeconds >= 60 -> "${totalSeconds / 60}m ${totalSeconds % 60}s"
    else -> "${totalSeconds}s"
}

@Composable
private fun MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier, detail: String? = null) {
    Column(
        modifier
            .height(92.dp)
            .background(Panel, RoundedCornerShape(16.dp))
            .border(BorderStroke(1.dp, Line), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).background(accent, CircleShape))
            Text(label, color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(value, color = accent, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text(detail ?: " ", color = TextMuted, fontSize = 10.sp, maxLines = 1, softWrap = false)
    }
}

/**
 * One labelled memory counter: used/total in GB and percent, a fill bar and
 * optional breakdown rows. The unified-memory host renders one, a
 * dedicated-card host renders two (VRAM and system RAM) — the same component,
 * never a merged number.
 */
@Composable
private fun MemoryCounterCard(
    title: String,
    usedGb: Double?,
    totalGb: Double?,
    usedLabel: String,
    content: @Composable () -> Unit = {}
) {
    val fraction = if (usedGb != null && totalGb != null && totalGb > 0) (usedGb / totalGb).toFloat().coerceIn(0f, 1f) else 0f
    SectionCard(
        title = title,
        trailing = if (usedGb != null && totalGb != null) gbPairLabel(usedGb, totalGb) else "NO DATA"
    ) {
        Box(Modifier.fillMaxWidth().height(10.dp).background(PanelRaised, RoundedCornerShape(6.dp))) {
            Box(
                Modifier.fillMaxWidth(fraction).height(10.dp).background(
                    Brush.horizontalGradient(
                        if (fraction > 0.85f) listOf(Amber, Coral) else listOf(Mint, Blue)
                    ),
                    RoundedCornerShape(6.dp)
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            SmallStat(usedLabel, usedGb, totalGb)
            Text(pctLabel(usedGb, totalGb), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

/** Reconciliation check: |procs + rest − used| against the tolerance. */
@Composable
private fun ReconcileDelta(used: Double?, procsSum: Double?, other: Double?, tol: Double?) {
    val delta = if (used != null && procsSum != null && other != null)
        kotlin.math.abs(procsSum + other - used) else null
    Text(
        "Δ ${delta?.let { gbLabel(it) } ?: "—"} · tol ${tol?.oneDecimal() ?: "—"} GB",
        color = if (delta != null && tol != null && delta <= tol) Mint else Amber,
        fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun SectionCard(title: String, trailing: String = "", content: @Composable () -> Unit) {
    ForgeCard {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, modifier = Modifier.weight(1f))
            if (trailing.isNotEmpty()) Text(trailing, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        content()
    }
}

private fun ratePair(bps: Double?): Pair<Double?, String> = when {
    bps == null -> null to "MB/s"
    bps < 100_000.0 -> (bps / 1_000.0) to "KB/s"
    else -> (bps / 1_000_000.0) to "MB/s"
}

@Composable
private fun SmallStat(label: String, used: Double?, total: Double?, unit: String = "GB") {
    Column {
        Text(label, color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Text(
            text = when {
                used == null -> "—"
                total != null -> "${used.oneDecimal()} / ${total.oneDecimal()}"
                unit == "MHz" -> "${used.toInt()} $unit"
                else -> "${used.oneDecimal()} $unit"
            },
            color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

/** Label / value row used by the memory breakdown. */
@Composable
private fun BreakdownRow(label: String, value: String, emphasize: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (emphasize) TextMain else TextMuted,
            fontSize = 11.sp,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(value, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ConnectionBadge(connection: ConnectionState, demo: Boolean) {
    val tint = when {
        demo -> Amber
        connection == ConnectionState.OK -> Mint
        connection == ConnectionState.RETRY -> Amber
        else -> Coral
    }
    val label = when {
        demo -> "DEMO"
        connection == ConnectionState.OK -> "ONLINE"
        connection == ConnectionState.RETRY -> "RETRY"
        else -> "OFFLINE"
    }
    StatusPill(label, tint)
}

private fun gbLabel(gb: Double?): String = gb?.let { "${it.oneDecimal()} GB" } ?: "—"

/** Used/total in GB, or an em dash when either side is unknown. */
private fun gbPairLabel(used: Double?, total: Double?): String =
    if (used != null && total != null) "${used.oneDecimal()} / ${total.oneDecimal()} GB" else "—"

/** Used/total as a whole percent, or an em dash when either side is unknown. */
private fun pctLabel(used: Double?, total: Double?): String =
    if (used != null && total != null && total > 0) "${(used / total * 100).toInt()}%" else "—"

/** Per-process system memory label: PSS-based when available, else RSS. */
private fun systemMemLabel(systemMemGb: Double?, rssMb: Double?): String = when {
    systemMemGb != null && systemMemGb >= 1.0 -> "${systemMemGb.oneDecimal()} GB"
    systemMemGb != null -> "${(systemMemGb * 1024).toInt()} MB"
    rssMb != null -> "${rssMb.toInt()} MB"
    else -> "—"
}

/**
 * CPU as the UI shows it, in the WHOLE-machine convention and never
 * re-derived here: the server sends the normalized share
 * (`cpu_percent_total`) plus the core-equivalent (`cpu_cores`). The compact
 * row keeps only the share; the expanded detail adds the core-equivalents.
 */
private fun cpuRowLabel(p: GpuProcess): String? = when {
    p.cpuPercentTotal != null -> "${p.cpuPercentTotal.oneDecimal()}% CPU"
    p.cpuPercent != null -> "${p.cpuPercent.toInt()}% CPU" // older server
    else -> null
}

private fun cpuDetailLabel(p: GpuProcess): String = when {
    p.cpuPercentTotal != null && p.cpuCores != null ->
        "${p.cpuPercentTotal.oneDecimal()}% · ≈${p.cpuCores.oneDecimal()} core"
    p.cpuPercentTotal != null -> "${p.cpuPercentTotal.oneDecimal()}%"
    p.cpuPercent != null -> "${p.cpuPercent.oneDecimal()}% · ≈${(p.cpuPercent / 100.0).oneDecimal()} core"
    else -> "—"
}

/**
 * Per-process GPU usage in the compact row. Null (nothing rendered) when the
 * host cannot report it or this process has no GPU figure — the column is
 * never shown as a dead value.
 */
private fun gpuRowLabel(p: GpuProcess, available: Boolean): String? =
    if (available) p.gpuPercent?.let { "GPU ${it.oneDecimal()}%" } else null

private fun gpuDetailLabel(p: GpuProcess, available: Boolean): String? =
    if (available) p.gpuPercent?.let { "GPU ${it.oneDecimal()}%" } else null

/** Per-process dedicated VRAM label, or null when there is no figure. */
private fun vramLabel(mib: Double?): String? =
    mib?.let { if (it >= 1024) "VRAM ${(it / 1024.0).oneDecimal()} GB" else "VRAM ${it.toInt()} MB" }

private fun Double.oneDecimal(): String = String.format(Locale.ROOT, "%.1f", this)
private fun Date.clockTime(): String = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(this)
private fun Long.clockTime(): String = Date(this * 1_000).clockTime()
