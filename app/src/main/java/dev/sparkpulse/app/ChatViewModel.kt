package dev.sparkpulse.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the chat state so a generation survives tab switches: the ViewModel
 * outlives the ChatScreen composable, and its scope is never cancelled by
 * navigation. Stop is explicit: it cancels the job AND disconnects the
 * socket, so the server-side stream actually ends — and whatever partial
 * reply exists is persisted, not lost.
 */
class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = StatusRepository()

    var sessions by mutableStateOf(ChatStore.load(app))
        private set
    var currentId by mutableStateOf(sessions.firstOrNull()?.id)
        private set
    var models by mutableStateOf<List<ModelOption>>(emptyList())
        private set
    var sending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var drafts by mutableStateOf(ChatStore.loadDrafts(app))
        private set

    private var job: Job? = null
    private var stoppedByUser = false

    val current: ChatSession? get() = sessions.firstOrNull { it.id == currentId }

    fun loadModels(host: String) {
        if (host.isBlank()) return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.fetchModels(host) } }
                .onSuccess { models = it }
                .onFailure { error = "Modelli non raggiungibili: ${it.message}" }
        }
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
        persist()
    }

    fun select(id: Long) {
        currentId = id
    }

    fun setModel(alias: String) = update { it.copy(modelAlias = alias) }

    fun renameCurrent(title: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        update { it.copy(title = t) }
        persist()
    }

    fun deleteCurrent() {
        val id = currentId ?: return
        stop()
        sessions = sessions.filter { it.id != id }
        drafts = drafts - id
        ChatStore.saveDrafts(getApplication(), drafts)
        currentId = sessions.firstOrNull()?.id
        persist()
    }

    /** Per-session input draft: survives tab switches and app restarts. */
    fun draftFor(id: Long?): String = id?.let { drafts[it] } ?: ""

    fun setDraft(id: Long?, text: String) {
        if (id == null) return
        drafts = if (text.isBlank()) drafts - id else drafts + (id to text)
        ChatStore.saveDrafts(getApplication(), drafts)
    }

    fun send(host: String, text: String) {
        val session = current ?: return
        if (session.modelAlias == null || text.isBlank() || sending) return
        setDraft(session.id, "")
        val history = session.lines + ChatLine("user", text, ts = System.currentTimeMillis())
        update {
            it.copy(
                lines = history,
                title = if (it.lines.isEmpty()) text.take(28) else it.title
            )
        }
        runInference(host, history)
    }

    /** Re-ask the last user message, dropping the previous assistant reply. */
    fun regenerate(host: String) {
        val session = current ?: return
        if (sending) return
        val trimmed = session.lines.dropLastWhile { it.role == "assistant" }
        if (trimmed.isEmpty() || trimmed.last().role != "user") return
        update { it.copy(lines = trimmed) }
        runInference(host, trimmed)
    }

    /** Retry after an error: same as regenerate, the last turn is re-asked. */
    fun retry(host: String) {
        error = null
        regenerate(host)
    }

    /**
     * Edit the user line at [index] and resend from there: everything from
     * that line on is dropped and the edited text becomes the new turn.
     */
    fun editResend(host: String, index: Int, newText: String) {
        val session = current ?: return
        if (sending || newText.isBlank()) return
        if (index !in session.lines.indices || session.lines[index].role != "user") return
        val history = session.lines.subList(0, index) +
            ChatLine("user", newText, ts = System.currentTimeMillis())
        update { it.copy(lines = history) }
        runInference(host, history)
    }

    /** Plain-text export of the current session, for the Android share sheet. */
    fun exportCurrent(): String {
        val s = current ?: return ""
        val sb = StringBuilder()
        sb.append(s.title).append("\n")
        s.lines.forEach { l ->
            sb.append("\n").append(if (l.role == "user") "TU: " else "MODELLO: ").append(l.text).append("\n")
        }
        return sb.toString()
    }

    private fun runInference(host: String, history: List<ChatLine>) {
        val session = current ?: return
        val sid = session.id
        val alias = session.modelAlias ?: return
        error = null
        sending = true
        stoppedByUser = false
        val startedAt = System.currentTimeMillis()
        // Placeholder assistant line, filled incrementally by the stream.
        // Updates are pinned to sid: switching session mid-stream must not
        // write this reply into the newly selected session.
        updateById(sid) {
            it.copy(lines = history + ChatLine("assistant", "", ts = startedAt))
        }
        job = viewModelScope.launch {
            var finalTokens: Int? = null
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.chatStream(host, alias, history) { content, reasoning, tokens ->
                        if (tokens != null) finalTokens = tokens
                        updateById(sid) { s ->
                            val ls = s.lines.toMutableList()
                            val idx = ls.indexOfLast { it.role == "assistant" }
                            if (idx >= 0) ls[idx] = ls[idx].copy(text = content, reasoning = reasoning)
                            s.copy(lines = ls)
                        }
                    }
                }
            }.onSuccess { result ->
                val elapsed = System.currentTimeMillis() - startedAt
                updateById(sid) { s ->
                    val ls = s.lines.toMutableList()
                    val idx = ls.indexOfLast { it.role == "assistant" }
                    if (idx >= 0) {
                        val old = ls[idx]
                        ls[idx] = old.copy(
                            text = if (old.text.isEmpty() && result.text.isNotEmpty()) result.text else old.text,
                            reasoning = if (old.text.isEmpty() && result.text.isNotEmpty()) result.reasoning else old.reasoning,
                            outTokens = result.completionTokens,
                            elapsedMs = elapsed
                        )
                    }
                    s.copy(lines = ls, promptTokens = result.promptTokens ?: finalTokens)
                }
            }.onFailure { e ->
                if (!stoppedByUser) error = "Errore: ${e.message}"
            }
            sending = false
            persist()
        }
    }

    /** Stop generation now: cancel the job, cut the connection, keep the partial. */
    fun stop() {
        stoppedByUser = true
        job?.cancel()
        repository.cancelActiveChat()
        persist()
    }

    private fun update(transform: (ChatSession) -> ChatSession) {
        val id = currentId ?: return
        updateById(id, transform)
    }

    private fun updateById(id: Long, transform: (ChatSession) -> ChatSession) {
        sessions = sessions.map { if (it.id == id) transform(it) else it }
    }

    private fun persist() = ChatStore.save(getApplication(), sessions)
}
