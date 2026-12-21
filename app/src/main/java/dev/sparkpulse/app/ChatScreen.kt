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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One chat exchange line (role is "user" or "assistant"). */
data class ChatLine(val role: String, val text: String)

/** Extracts the assistant text from the router's OpenAI-shaped reply. */
object ChatParser {
    fun parseReply(json: String): String {
        val root = JSONObject(json)
        root.optString("error").takeIf { it.isNotBlank() }?.let { throw IllegalStateException(it) }
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("Risposta senza choices")
        val content = message.optString("content").takeIf { it.isNotBlank() }
        // Reasoning models may spend the whole budget in reasoning_content.
        return content ?: message.optString("reasoning_content").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Risposta vuota dal modello")
    }
}

/**
 * CHAT tab: inference on the local models behind the SparkPulse server
 * (`POST /api/chat`, proxied to the local router). Replaces the old COMMAND
 * screen, which depended on a personal longrun install; this one needs only
 * the SparkPulse server configured in the PULSE tab.
 */
@Composable
fun ChatScreen(host: String, repository: StatusRepository = remember { StatusRepository() }) {
    var models by remember { mutableStateOf<List<ModelOption>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf<List<ChatLine>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(host) {
        if (host.isBlank()) return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { repository.fetchModels(host) } }
            .onSuccess {
                models = it
                if (selected == null) selected = (it.firstOrNull { m -> m.loaded } ?: it.firstOrNull())?.alias
            }
            .onFailure { error = "Modelli non raggiungibili: ${it.message}" }
    }

    fun send() {
        val alias = selected ?: return
        val text = input.trim()
        if (text.isEmpty() || sending) return
        input = ""
        error = null
        sending = true
        val history = lines + ChatLine("user", text)
        lines = history
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.chat(host, alias, history) } }
                .onSuccess { reply -> lines = history + ChatLine("assistant", reply) }
                .onFailure { error = "Errore: ${it.message}" }
            sending = false
        }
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
            models.forEach { model ->
                val isSel = model.alias == selected
                Box(
                    Modifier
                        .background(if (isSel) ForgeAccent else ForgePanelRaised, RoundedCornerShape(50))
                        .border(1.dp, ForgeLine, RoundedCornerShape(50))
                        .clickable { selected = model.alias }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        (if (model.loaded) "● " else "") + model.alias,
                        color = if (isSel) ForgeInk else ForgeTextMain,
                        fontSize = 12.sp
                    )
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(lines) { line ->
                val isUser = line.role == "user"
                Box(
                    Modifier.fillMaxWidth()
                        .background(if (isUser) ForgePanelRaised else ForgePanel, ForgeCardShape)
                        .border(1.dp, ForgeLine, ForgeCardShape)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(if (isUser) "TU" else "MODELLO", color = if (isUser) ForgeYou else ForgeMint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(line.text, color = ForgeTextMain, fontSize = 14.sp)
                    }
                }
            }
            if (sending) {
                item { Text("Il modello sta rispondendo… (un modello freddo può metterci minuti)", color = ForgeTextMuted, fontSize = 12.sp) }
            }
        }
        error?.let { Text(it, color = ForgeCoral, fontSize = 12.sp) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Scrivi al modello locale") },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() })
            )
            Button(onClick = { send() }, enabled = !sending && selected != null) { Text("INVIA") }
        }
    }
}
