package dev.sparkpulse.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * CHAT tab: inference on the local models behind the SparkPulse server.
 * All state lives in [ChatViewModel], so switching tab mid-generation does
 * not interrupt anything. Replies stream in token by token; STOP cuts the
 * connection for real. Reasoning is kept apart from the answer and shown
 * collapsed. Auto-scroll follows the stream ONLY while the reader is
 * already at the bottom. The input is a per-session draft persisted by the
 * ViewModel: half-typed text is never lost to a tab switch.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(host: String, model: ChatViewModel) {
    var input by remember { mutableStateOf("") }
    var expandedReasoning by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var copiedIndex by remember { mutableStateOf<Int?>(null) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var renaming by remember { mutableStateOf(false) }
    val current = model.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var followBottom by remember { mutableStateOf(true) }
    val context = LocalContext.current

    // Re-read the model list on a cadence so the ● loaded marker tracks the
    // router; a model unloaded on the machine stops showing as loaded.
    LaunchedEffect(host) {
        while (isActive) {
            model.loadModels(host)
            delay(ModelRefresh.INTERVAL_MILLIS)
        }
    }
    // Restore this session's draft whenever the session changes.
    LaunchedEffect(model.currentId) {
        input = model.draftFor(model.currentId)
        editingIndex = null
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || last >= info.totalItemsCount - 2
        }.distinctUntilChanged().collect { followBottom = it }
    }
    val lastLine = current?.lines?.lastOrNull()
    LaunchedEffect(lastLine?.text?.length, lastLine?.reasoning?.length, current?.lines?.size) {
        val count = current?.lines?.size ?: 0
        if (followBottom && count > 0) listState.scrollToItem(count - 1)
    }

    fun submit() {
        val text = input.trim()
        if (text.isBlank()) return
        followBottom = true
        val edit = editingIndex
        if (edit != null) model.editResend(host, edit, text) else model.send(host, text)
        editingIndex = null
        input = ""
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("CHAT · LOCAL MODELS", color = ForgeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        if (host.isBlank()) {
            Text("Set the SparkPulse server host in the PULSE tab first.", color = ForgeTextMuted, fontSize = 14.sp)
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SessionChip("＋ NEW", selected = false, onClick = { model.newSession() }, onLongClick = null)
            model.sessions.forEach { s ->
                SessionChip(
                    s.title,
                    selected = s.id == model.currentId,
                    onClick = { model.select(s.id) },
                    onLongClick = if (s.id == model.currentId) ({ renaming = true }) else null
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            model.models.forEach { m ->
                val isSel = m.alias == current?.modelAlias
                Box(
                    Modifier
                        .background(if (isSel) ForgeAccent else ForgePanelRaised, RoundedCornerShape(50))
                        .border(1.dp, ForgeLine, RoundedCornerShape(50))
                        .clickable { model.setModel(m.alias) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        (if (m.loaded) "● " else "") + m.alias,
                        color = if (isSel) ForgeInk else ForgeTextMain,
                        fontSize = 12.sp
                    )
                }
            }
        }
        current?.promptTokens?.let {
            Text("Last turn context: $it tokens", color = ForgeTextMuted, fontSize = 11.sp)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(current?.lines ?: emptyList()) { index, line ->
                    MessageBubble(
                        line = line,
                        reasoningExpanded = index in expandedReasoning,
                        onToggleReasoning = {
                            expandedReasoning = if (index in expandedReasoning) expandedReasoning - index else expandedReasoning + index
                        },
                        onEdit = if (line.role == "user" && !model.sending) {
                            { input = line.text; editingIndex = index }
                        } else null,
                        copied = copiedIndex == index,
                        onCopied = { copiedIndex = index }
                    )
                }
            }
            if (!followBottom && (current?.lines?.size ?: 0) > 0) {
                Button(
                    onClick = {
                        followBottom = true
                        val count = current?.lines?.size ?: 0
                        if (count > 0) scope.launch { listState.scrollToItem(count - 1) }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                ) { Text("⬇ BOTTOM", fontSize = 11.sp) }
            }
        }
        model.error?.let { err ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(err, color = ForgeCoral, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { model.retry(host) }, enabled = !model.sending) {
                    Text("RETRY", color = ForgeAccent, fontSize = 12.sp)
                }
            }
        }
        if (editingIndex != null) {
            Text("Editing your message · SEND rewrites from here.", color = ForgeAccent, fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; model.setDraft(model.currentId, it) },
                label = { Text("Message the local model") },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() })
            )
            if (model.sending) {
                Button(
                    onClick = { model.stop() },
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeCoral)
                ) { Text("STOP") }
            } else {
                Button(
                    onClick = { submit() },
                    enabled = current?.modelAlias != null
                ) { Text("SEND") }
            }
        }
        if (current != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    onClick = { followBottom = true; model.regenerate(host) },
                    enabled = !model.sending && current.lines.any { it.role == "assistant" }
                ) { Text("↻ REGENERATE", color = ForgeTextMuted, fontSize = 11.sp) }
                TextButton(onClick = {
                    val text = model.exportCurrent()
                    if (text.isNotBlank()) {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share chat"))
                    }
                }) { Text("SHARE", color = ForgeTextMuted, fontSize = 11.sp) }
                TextButton(onClick = { model.deleteCurrent() }) {
                    Text("DELETE SESSION", color = ForgeCoral, fontSize = 11.sp)
                }
            }
        }
    }

    if (renaming && current != null) {
        var name by remember { mutableStateOf(current.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename session") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { model.renameCurrent(name); renaming = false }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) { Text("CANCEL") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionChip(label: String, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Box(
        Modifier
            .background(if (selected) ForgeAccent else ForgePanel, RoundedCornerShape(50))
            .border(1.dp, ForgeLine, RoundedCornerShape(50))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) ForgeInk else ForgeTextMain, fontSize = 12.sp, maxLines = 1)
    }
}
