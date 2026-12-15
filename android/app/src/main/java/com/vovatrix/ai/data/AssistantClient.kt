package com.vovatrix.ai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object AssistantClient {
    private const val SYSTEM_PROMPT =
        "You are Vovatrix AI, a helpful, careful and honest assistant. " +
        "Give accurate answers, explain uncertainty, and keep the user's context in mind. " +
        "Do not claim to have performed actions you have not performed."

    fun stream(settings: AiSettings, history: List<ChatMessage>): Flow<String> = flow {
        require(settings.apiKey.isNotBlank()) { "Add an API key in Settings before chatting." }
        require(settings.model.isNotBlank()) { "Enter a model name in Settings." }

        if (settings.provider == "gemini") {
            streamGemini(settings, history) { emit(it) }
        } else {
            streamOpenAiCompatible(settings, history) { emit(it) }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun streamOpenAiCompatible(
        settings: AiSettings,
        history: List<ChatMessage>,
        onText: suspend (String) -> Unit
    ) {
        val connection = (URL(openAiChatUrl(settings.baseUrl)).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer " + settings.apiKey)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "text/event-stream")

            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            history.takeLast(24).forEach { item ->
                messages.put(
                    JSONObject()
                        .put("role", if (item.role == "assistant") "assistant" else "user")
                        .put("content", item.text.take(12000))
                )
            }
            val payload = JSONObject()
                .put("model", settings.model)
                .put("messages", messages)
                .put("stream", true)
                .put("temperature", 0.7)
                .put("max_tokens", 2048)

            connection.outputStream.use {
                it.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
            }
            checkHttpStatus(connection)

            BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isBlank() || data == "[DONE]") continue
                    val text = parseOpenAiDelta(data)
                    if (text.isNotEmpty()) onText(text)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun streamGemini(
        settings: AiSettings,
        history: List<ChatMessage>,
        onText: suspend (String) -> Unit
    ) {
        val model = settings.model.removePrefix("models/")
        val encodedModel = URLEncoder.encode(model, "UTF-8").replace("+", "%20")
        val encodedKey = URLEncoder.encode(settings.apiKey, "UTF-8")
        val base = settings.baseUrl.trim().trimEnd('/')
        val target = base + "/models/" + encodedModel +
            ":streamGenerateContent?alt=sse&key=" + encodedKey
        val connection = (URL(target).openConnection() as HttpURLConnection)

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "text/event-stream")

            val contents = JSONArray()
            history.takeLast(24).forEach { item ->
                contents.put(
                    JSONObject()
                        .put("role", if (item.role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", item.text.take(12000))))
                )
            }
            val payload = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT)))
                )
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 2048))

            connection.outputStream.use {
                it.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
            }
            checkHttpStatus(connection)

            BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isBlank()) continue
                    val text = parseGeminiDelta(data)
                    if (text.isNotEmpty()) onText(text)
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun checkHttpStatus(connection: HttpURLConnection) {
        val code = connection.responseCode
        if (code in 200..299) return
        val message = try {
            val stream = connection.errorStream ?: connection.inputStream
            stream.bufferedReader(StandardCharsets.UTF_8).use { it.readText().take(700) }
        } catch (_: Exception) {
            "The provider did not return an error description."
        }
        throw IOException("AI provider returned HTTP " + code + ": " + message)
    }

    internal fun openAiChatUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        require(base.startsWith("https://")) { "Use an HTTPS API endpoint." }
        return if (base.endsWith("/chat/completions")) base else base + "/chat/completions"
    }

    private fun parseOpenAiDelta(data: String): String {
        return try {
            val choice = JSONObject(data).optJSONArray("choices")?.optJSONObject(0)
            val content = choice?.optJSONObject("delta")?.opt("content")
            when (content) {
                is String -> content
                is JSONArray -> buildString {
                    for (index in 0 until content.length()) {
                        append(content.optJSONObject(index)?.optString("text").orEmpty())
                    }
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseGeminiDelta(data: String): String {
        return try {
            val candidate = JSONObject(data).optJSONArray("candidates")?.optJSONObject(0)
            val parts = candidate?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            buildString {
                for (index in 0 until parts.length()) {
                    append(parts.optJSONObject(index)?.optString("text").orEmpty())
                }
            }
        } catch (_: Exception) {
            ""
        }
    }
}
