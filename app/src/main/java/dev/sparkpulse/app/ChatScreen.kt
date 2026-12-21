package dev.sparkpulse.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * CHAT tab: inference on the local models behind the SparkPulse server.
 * All state lives in [ChatViewModel], so switching tab mid-generation does
 * not interrupt anything. Replies stream in token by token; STOP cuts the
 * connection for real. Reasoning is kept apart from the answer and shown
 * collapsed. Auto-scroll follows the stream ONLY while the reader is
 * already at the bottom — scrolling up to re-read is never fought.
 */
@Composable
fun ChatScreen(host: String, model: ChatViewModel) {
    var input by remember { mutableStateOf("") }
    var expandedReasoning by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val current = model.current
    val listState = rememberLazyListState()
    var followBottom by remember { mutableStateOf(true) }

    LaunchedEffect(host) { model.loadModels(host) }

    // Track whether the reader is at (or near) the bottom.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || last >= info.totalItemsCount - 2
        }.distinctUntilChanged().collect { followBottom = it }
    }
    // Follow the stream only when the reader is following.
    val lastLine = current?.lines?.lastOrNull()
    LaunchedEffect(lastLine?.text?.length, lastLine?.reasoning?.length, current?.lines?.size) {
        val count = current?.lines?.size ?: 0
        if (followBottom && count > 0) listState.scrollToItem(count - 1)
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("CHAT · MODELLI LOCALI", color = ForgeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
        if (host.isBlank()) {
            Text("Imposta prima l'host del server SparkPulse nella tab PULSE.", color = ForgeTextMuted, fontSize = 14.sp)
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SessionChip("＋ NUOVA", selected = false) { model.newSession() }
            model.sessions.forEach { s ->
                SessionChip(s.title, selected = s.id == model.currentId) { model.select(s.id) }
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
            Text("Contesto ultimo turno: $it token", color = ForgeTextMuted, fontSize = 11.sp)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(current?.lines ?: emptyList()) { index, line ->
                MessageBubble(
                    line = line,
                    reasoningExpanded = index in expandedReasoning,
                    onToggleReasoning = {
                        expandedReasoning = if (index in expandedReasoning) expandedReasoning - index else expandedReasoning + index
                    }
                )
            }
        }
        model.error?.let { Text(it, color = ForgeCoral, fontSize = 12.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Scrivi al modello locale") },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    followBottom = true
                    model.send(host, input.trim()); input = ""
                })
            )
            if (model.sending) {
                Button(
                    onClick = { model.stop() },
                    colors = ButtonDefaults.buttonColors(containerColor = ForgeCoral)
                ) { Text("STOP") }
            } else {
                Button(
                    onClick = { followBottom = true; model.send(host, input.trim()); input = "" },
                    enabled = current?.modelAlias != null
                ) { Text("INVIA") }
            }
        }
        if (current != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(
                    onClick = { followBottom = true; model.regenerate(host) },
                    enabled = !model.sending && current.lines.any { it.role == "assistant" }
                ) { Text("↻ RIGENERA", color = ForgeTextMuted, fontSize = 11.sp) }
                TextButton(onClick = { model.deleteCurrent() }) {
                    Text("ELIMINA SESSIONE", color = ForgeCoral, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(line: ChatLine, reasoningExpanded: Boolean, onToggleReasoning: () -> Unit) {
    val isUser = line.role == "user"
    Box(
        Modifier.fillMaxWidth()
            .background(if (isUser) ForgePanelRaised else ForgePanel, ForgeCardShape)
            .border(1.dp, ForgeLine, ForgeCardShape)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (isUser) "TU" else "MODELLO", color = if (isUser) ForgeYou else ForgeMint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            if (!isUser && line.reasoning.isNotBlank()) {
                // While the answer is still empty the reasoning IS the live
                // output: show it flowing. Once the answer exists, the
                // reasoning collapses behind its header.
                if (line.text.isEmpty()) {
                    Text(line.reasoning, color = ForgeTextMuted, fontSize = 13.sp)
                } else {
                    Text(
                        if (reasoningExpanded) "🧠 Pensiero ▾" else "🧠 Pensiero ▸",
                        color = ForgeTextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onToggleReasoning() }
                    )
                    if (reasoningExpanded) {
                        Text(line.reasoning, color = ForgeTextMuted, fontSize = 13.sp)
                    }
                }
            }
            if (line.text.isNotEmpty() || isUser) {
                Text(line.text.ifEmpty { "…" }, color = ForgeTextMain, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun SessionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (selected) ForgeAccent else ForgePanel, RoundedCornerShape(50))
            .border(1.dp, ForgeLine, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) ForgeInk else ForgeTextMain, fontSize = 12.sp, maxLines = 1)
    }
}
