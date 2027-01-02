package dev.sparkpulse.app

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

class StatusRepository {
    /**
     * The configured host may carry its own port (`host:port`). When it does
     * not, default to the DGX port 8787; the Windows agent is reached by
     * typing its port explicitly, so one host field serves both.
     */
    internal fun baseUrl(host: String): String {
        val normalized = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        require(normalized.isNotBlank()) { "Host is empty" }
        val authority = if (normalized.contains(':')) normalized else "$normalized:8787"
        return "http://$authority"
    }

    fun fetch(host: String): StatusSnapshot {
        val connection = URL("${baseUrl(host)}/status.json").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.requestMethod = "GET"
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            StatusParser.parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    fun fetchHistory(host: String, windowSeconds: Long = 300L): TelemetryHistory =
        request(host, "/api/history?window_s=$windowSeconds") {
            TelemetryParser.parseHistoryFull(it, windowSeconds)
        }

    fun fetchModels(host: String): List<ModelOption> = request(host, "/api/models") {
        TelemetryParser.parseModels(it)
    }

    fun switchModel(host: String, alias: String) {
        require(alias.isNotBlank()) { "Model alias is empty" }
        val payload = JSONObject().put("action", "switch_model").put("model", alias).toString()
        request(host, "/api/commands", "POST", payload) { Unit }
    }

    private fun <T> request(
        host: String,
        path: String,
        method: String = "GET",
        body: String? = null,
        parse: (String) -> T
    ): T {
        val connection = URL("${baseUrl(host)}$path").openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.requestMethod = method
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.bufferedWriter().use { it.write(body) }
            }
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    @Volatile
    private var activeChatConnection: HttpURLConnection? = null

    /** Cut the in-flight chat stream (STOP): disconnecting ends the read. */
    fun cancelActiveChat() {
        activeChatConnection?.disconnect()
    }

    /**
     * Streaming inference on a local model: POST /api/chat/stream on the
     * SparkPulse server, which pipes the router's SSE through. [onDelta]
     * receives the accumulated answer, the accumulated reasoning and the
     * latest prompt-token count whenever any of them changes. Returns the
     * final answer + reasoning + context size.
     */
    fun chatStream(
        host: String,
        alias: String,
        history: List<ChatLine>,
        onDelta: (String, String, Int?) -> Unit
    ): ChatResult {
        val messages = org.json.JSONArray()
        history.forEach { line ->
            messages.put(JSONObject().put("role", line.role).put("content", line.text))
        }
        val payload = JSONObject().put("model", alias).put("messages", messages).toString()
        val normalizedHost = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        require(normalizedHost.isNotBlank()) { "Host is empty" }
        val connection = URL("http://$normalizedHost:8787/api/chat/stream").openConnection() as HttpURLConnection
        activeChatConnection = connection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 600_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.bufferedWriter().use { it.write(payload) }
            if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
            val contentAcc = StringBuilder()
            val reasoningAcc = StringBuilder()
            var promptTokens: Int? = null
            var completionTokens: Int? = null
            connection.inputStream.bufferedReader().forEachLine { line ->
                if (!line.startsWith("data:")) return@forEachLine
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") return@forEachLine
                runCatching { JSONObject(data) }.getOrNull()?.let { chunk ->
                    ChatParser.parseUsage(chunk)?.let { promptTokens = it }
                    ChatParser.parseCompletion(chunk)?.let { completionTokens = it }
                    val delta = ChatParser.parseDelta(data)
                    if (delta.content.isNotEmpty() || delta.reasoning.isNotEmpty()) {
                        contentAcc.append(delta.content)
                        reasoningAcc.append(delta.reasoning)
                        onDelta(contentAcc.toString(), reasoningAcc.toString(), promptTokens)
                    }
                }
            }
            if (contentAcc.isEmpty() && reasoningAcc.isEmpty()) throw IllegalStateException("Empty reply from model")
            ChatResult(contentAcc.toString(), reasoningAcc.toString(), promptTokens, completionTokens)
        } finally {
            if (activeChatConnection === connection) activeChatConnection = null
            connection.disconnect()
        }
    }
}
