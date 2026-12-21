package dev.sparkpulse.app

import android.content.Context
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One chat exchange line (role is "user" or "assistant"). */
data class ChatLine(val role: String, val text: String)

/** A named, persisted conversation with one local model. */
data class ChatSession(
    val id: Long,
    val title: String,
    val modelAlias: String?,
    val lines: List<ChatLine>,
    val promptTokens: Int? = null
)

/** Result of one inference round-trip: reply text + context size used. */
data class ChatResult(val text: String, val promptTokens: Int?)

/** Extracts the assistant text + usage from the router's OpenAI-shaped reply. */
object ChatParser {
    fun parseResult(json: String): ChatResult {
        val root = JSONObject(json)
        root.optString("error").takeIf { it.isNotBlank() }?.let { throw IllegalStateException(it) }
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("Risposta senza choices")
        val content = message.optString("content").takeIf { it.isNotBlank() }
        // Reasoning models may spend the whole budget in reasoning_content.
        val text = content ?: message.optString("reasoning_content").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Risposta vuota dal modello")
        val promptTokens = root.optJSONObject("usage")?.optInt("prompt_tokens", -1)?.takeIf { it >= 0 }
        return ChatResult(text, promptTokens)
    }
}

/**
 * On-device store for chat sessions (user data lives only on the phone).
 * Sessions are independent conversations: each keeps its own model and its
 * full history, which is sent back on every turn — that history IS the
 * context for these stateless local models.
 */
object ChatStore {
    private const val PREFS = "sparkpulse_chats"
    private const val KEY = "sessions"

    fun load(context: Context): List<ChatSession> = try {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val linesArr = o.optJSONArray("lines") ?: JSONArray()
            val lines = (0 until linesArr.length()).mapNotNull { j ->
                val l = linesArr.optJSONObject(j) ?: return@mapNotNull null
                ChatLine(l.optString("role"), l.optString("text"))
            }
            ChatSession(
                id = o.optLong("id"),
                title = o.optString("title", "Chat"),
                modelAlias = o.optString("model").takeIf { it.isNotBlank() },
                lines = lines,
                promptTokens = o.optInt("promptTokens", -1).takeIf { it >= 0 }
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun save(context: Context, sessions: List<ChatSession>) {
        val arr = JSONArray()
        sessions.forEach { s ->
            val linesArr = JSONArray()
            s.lines.forEach { l -> linesArr.put(JSONObject().put("role", l.role).put("text", l.text)) }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title)
                    .put("model", s.modelAlias ?: "")
                    .put("promptTokens", s.promptTokens ?: -1)
                    .put("lines", linesArr)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}

/**
 * CHAT tab: inference on the local models behind the SparkPulse server
 * (`POST /api/chat`, proxied to the local router). Sessions are persisted
 * on the device; each session's full history is resent every turn as
 * context. Needs only the SparkPulse server configured in the PULSE tab.
 */
@Composable
fun ChatScreen(host: String, repository: StatusRepository = remember { StatusRepository() }) {
    val context = LocalContext.current
    var models by remember { mutableStateOf<List<ModelOption>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<ChatSession>>(emptyList()) }
    var currentId by remember { mutableStateOf<Long?>(null) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val current = sessions.firstOrNull { it.id == currentId }

    LaunchedEffect(Unit) {
        sessions = ChatStore.load(context)
        currentId = sessions.firstOrNull()?.id
        loaded = true
    }
    LaunchedEffect(sessions) { if (loaded) ChatStore.save(context, sessions) }

    LaunchedEffect(host) {
        if (host.isBlank()) return@LaunchedEffect
        runCatching { withContext(Dispatchers.IO) { repository.fetchModels(host) } }
            .onSuccess { models = it }
            .onFailure { error = "Modelli non raggiungibili: ${it.message}" }
    }

    fun newSession() {
        val s = ChatSession(
            id = System.currentTimeMillis(),
            title = "Nuova chat",
            modelAlias = (models.firstOrNull { it.loaded } ?: models.firstOrNull())?.alias,
            lines = emptyList()
        )
        sessions = listOf(s) + sessions
        currentId = s.id
        error = null
    }

    fun updateCurrent(transform: (ChatSession) -> ChatSession) {
        val id = currentId ?: return
        sessions = sessions.map { if (it.id == id) transform(it) else it }
    }

    fun send() {
        val session = current ?: return
        val alias = session.modelAlias ?: return
        val text = input.trim()
        if (text.isEmpty() || sending) return
        input = ""
        error = null
        sending = true
        val history = session.lines + ChatLine("user", text)
        updateCurrent {
            it.copy(
                lines = history,
                title = if (it.lines.isEmpty()) text.take(28) else it.title
            )
        }
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.chat(host, alias, history) } }
                .onSuccess { result ->
                    updateCurrent { it.copy(lines = history + ChatLine("assistant", result.text), promptTokens = result.promptTokens) }
                }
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
        // Sessions bar: new chat + one chip per saved session.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SessionChip("＋ NUOVA", selected = false) { newSession() }
            sessions.forEach { s ->
                SessionChip(s.title, selected = s.id == currentId) { currentId = s.id }
            }
        }
        // Model picker for the current session.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            models.forEach { model ->
                val isSel = model.alias == current?.modelAlias
                Box(
                    Modifier
                        .background(if (isSel) ForgeAccent else ForgePanelRaised, RoundedCornerShape(50))
                        .border(1.dp, ForgeLine, RoundedCornerShape(50))
                        .clickable { updateCurrent { it.copy(modelAlias = model.alias) } }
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
        current?.promptTokens?.let {
            Text("Contesto ultimo turno: $it token", color = ForgeTextMuted, fontSize = 11.sp)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(current?.lines ?: emptyList()) { line ->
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
            Button(onClick = { send() }, enabled = !sending && current?.modelAlias != null) { Text("INVIA") }
        }
        if (current != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    sessions = sessions.filter { it.id != currentId }
                    currentId = sessions.firstOrNull { it.id != currentId }?.id
                }) { Text("ELIMINA SESSIONE", color = ForgeCoral, fontSize = 11.sp) }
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
