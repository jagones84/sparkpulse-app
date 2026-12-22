package dev.sparkpulse.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One chat exchange line. Assistant lines keep the model's reasoning apart
 * from the final answer ([reasoning] vs [text]) so the UI can show the
 * thinking collapsed, like any serious chat client. [ts] is the wall-clock
 * time the line was created; [outTokens] and [elapsedMs] record what the
 * turn cost (completion tokens, generation time) on assistant lines.
 */
data class ChatLine(
    val role: String,
    val text: String,
    val reasoning: String = "",
    val ts: Long = 0,
    val outTokens: Int? = null,
    val elapsedMs: Long? = null
)

/** A named, persisted conversation with one local model. */
data class ChatSession(
    val id: Long,
    val title: String,
    val modelAlias: String?,
    val lines: List<ChatLine>,
    val promptTokens: Int? = null
)

/** Result of one inference round-trip: answer + reasoning + context size. */
data class ChatResult(
    val text: String,
    val reasoning: String = "",
    val promptTokens: Int? = null,
    val completionTokens: Int? = null
)

/** One streamed chunk, split into answer delta and reasoning delta. */
data class StreamDelta(val content: String, val reasoning: String)

/** Parsers for the router's OpenAI-shaped replies (full and streamed). */
object ChatParser {
    fun parseResult(json: String): ChatResult {
        val root = JSONObject(json)
        root.optString("error").takeIf { it.isNotBlank() }?.let { throw IllegalStateException(it) }
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("Risposta senza choices")
        val content = message.optString("content")
        val reasoning = message.optString("reasoning_content")
        if (content.isBlank() && reasoning.isBlank()) throw IllegalStateException("Risposta vuota dal modello")
        return ChatResult(content, reasoning, parseUsage(root), parseCompletion(root))
    }

    /** Split one streamed chunk into its content and reasoning deltas. */
    fun parseDelta(json: String): StreamDelta {
        val delta = JSONObject(json).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
            ?: return StreamDelta("", "")
        return StreamDelta(delta.optString("content"), delta.optString("reasoning_content"))
    }

    /** prompt_tokens from any chunk that carries usage, else null. */
    fun parseUsage(root: JSONObject): Int? =
        root.optJSONObject("usage")?.optInt("prompt_tokens", -1)?.takeIf { it >= 0 }

    /** completion_tokens from any chunk that carries usage, else null. */
    fun parseCompletion(root: JSONObject): Int? =
        root.optJSONObject("usage")?.optInt("completion_tokens", -1)?.takeIf { it >= 0 }
}

/**
 * On-device store for chat sessions (user data lives only on the phone).
 * Each session keeps its own model and its full history, which is sent back
 * on every turn — that history IS the context for these stateless models.
 * Per-session input drafts live here too, so half-typed text survives tab
 * switches and app restarts.
 */
object ChatStore {
    private const val PREFS = "sparkpulse_chats"
    private const val KEY = "sessions"
    private const val DRAFTS_KEY = "drafts"

    fun load(context: Context): List<ChatSession> = try {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: "[]"
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val linesArr = o.optJSONArray("lines") ?: JSONArray()
            val lines = (0 until linesArr.length()).mapNotNull { j ->
                val l = linesArr.optJSONObject(j) ?: return@mapNotNull null
                ChatLine(
                    role = l.optString("role"),
                    text = l.optString("text"),
                    reasoning = l.optString("reasoning"),
                    ts = l.optLong("ts", 0),
                    outTokens = l.optInt("outTokens", -1).takeIf { it >= 0 },
                    elapsedMs = l.optLong("elapsedMs", -1).takeIf { it >= 0 }
                )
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
            s.lines.forEach { l ->
                linesArr.put(
                    JSONObject()
                        .put("role", l.role)
                        .put("text", l.text)
                        .put("reasoning", l.reasoning)
                        .put("ts", l.ts)
                        .put("outTokens", l.outTokens ?: -1)
                        .put("elapsedMs", l.elapsedMs ?: -1)
                )
            }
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

    fun loadDrafts(context: Context): Map<Long, String> {
        return try {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DRAFTS_KEY, null)
                ?: return emptyMap()
            val o = JSONObject(raw)
            val out = mutableMapOf<Long, String>()
            o.keys().forEach { k -> k.toLongOrNull()?.let { out[it] = o.optString(k) } }
            out.filterValues { it.isNotBlank() }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun saveDrafts(context: Context, drafts: Map<Long, String>) {
        val o = JSONObject()
        drafts.forEach { (id, text) -> if (text.isNotBlank()) o.put(id.toString(), text) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(DRAFTS_KEY, o.toString()).apply()
    }
}
