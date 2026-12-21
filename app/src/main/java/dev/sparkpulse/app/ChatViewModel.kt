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
 * socket, so the server-side stream actually ends.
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

    fun deleteCurrent() {
        val id = currentId ?: return
        stop()
        sessions = sessions.filter { it.id != id }
        currentId = sessions.firstOrNull()?.id
        persist()
    }

    fun send(host: String, text: String) {
        val session = current ?: return
        if (session.modelAlias == null || text.isBlank() || sending) return
        val history = session.lines + ChatLine("user", text)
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

    private fun runInference(host: String, history: List<ChatLine>) {
        val session = current ?: return
        val sid = session.id
        val alias = session.modelAlias ?: return
        error = null
        sending = true
        stoppedByUser = false
        // Placeholder assistant line, filled incrementally by the stream.
        // Updates are pinned to sid: switching session mid-stream must not
        // write this reply into the newly selected session.
        updateById(sid) { it.copy(lines = history + ChatLine("assistant", "")) }
        job = viewModelScope.launch {
            var finalTokens: Int? = null
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.chatStream(host, alias, history) { content, reasoning, tokens ->
                        if (tokens != null) finalTokens = tokens
                        updateById(sid) { s ->
                            val ls = s.lines.toMutableList()
                            val idx = ls.indexOfLast { it.role == "assistant" }
                            if (idx >= 0) ls[idx] = ChatLine("assistant", content, reasoning)
                            s.copy(lines = ls)
                        }
                    }
                }
            }.onSuccess { result ->
                updateById(sid) { s ->
                    val ls = s.lines.toMutableList()
                    val idx = ls.indexOfLast { it.role == "assistant" }
                    if (idx >= 0 && ls[idx].text.isEmpty() && result.text.isNotEmpty()) {
                        ls[idx] = ChatLine("assistant", result.text, result.reasoning)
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

    /** Stop generation now: cancel the job and cut the connection. */
    fun stop() {
        stoppedByUser = true
        job?.cancel()
        repository.cancelActiveChat()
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
