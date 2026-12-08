package com.example.ai

import android.util.Log
import com.example.data.ChatMessage
import com.example.data.MessageSender
import com.example.data.VoiceLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

private const val TAG = "JarvisAiEngine"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

data class PlannedJarvisAction(
    val intent: String,
    val target: String,
    val value: String,
    val reply: String
)

class MissingApiKeyException : IllegalStateException(
    "Gemini API key not configured. Tap the KEY badge or open Setup to enter your Google AI Studio API key."
)

/**
 * Direct Gemini Developer API client using the end-user's personal API key.
 * No Firebase required — supports key validation, structured intent planning,
 * real-time SSE streaming chat, automatic fallback, and the optional Desktop LAN bridge.
 */
class JarvisAiEngine {

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val intentValues = listOf(
        "OPEN_APP",
        "FLASHLIGHT_ON",
        "FLASHLIGHT_OFF",
        "VOLUME_UP",
        "VOLUME_DOWN",
        "VOLUME_SET",
        "VOLUME_MUTE",
        "BRIGHTNESS_SET",
        "SHOW_NUMBERS",
        "HIDE_NUMBERS",
        "TAP_NUMBER",
        "TAP_TEXT",
        "SCROLL_DOWN",
        "SCROLL_UP",
        "SCROLL_LEFT",
        "SCROLL_RIGHT",
        "GO_BACK",
        "GO_HOME",
        "RECENTS",
        "NOTIFICATIONS",
        "SCREENSHOT",
        "READ_SCREEN",
        "SYSTEM_STATS",
        "TIME_DATE",
        "SEARCH_WEB",
        "SEARCH_YOUTUBE",
        "DRAFT_WHATSAPP",
        "DRAFT_SMS",
        "DIAL_NUMBER",
        "SET_TIMER",
        "SET_ALARM",
        "OPEN_SETTINGS",
        "DESKTOP_COMMAND",
        "CONVERSATION"
    )

    private val plannerSystemPrompt = """
        You are JARVIS, an Android hands-free voice assistant supporting English, Hindi, and Hinglish.
        Classify the user's utterance into one device automation intent or CONVERSATION.
        Rules:
        - Match the user's language (Hindi/Hinglish/English) in the short 'reply'.
        - Use OPEN_APP for launching apps (e.g., 'YouTube kholo' -> target='YouTube').
        - Use SHOW_NUMBERS / HIDE_NUMBERS / TAP_NUMBER / TAP_TEXT / SCROLL_DOWN / SCROLL_UP / GO_BACK / GO_HOME / READ_SCREEN for screen control.
        - Use FLASHLIGHT_ON / FLASHLIGHT_OFF / VOLUME_UP / VOLUME_DOWN / VOLUME_SET / BRIGHTNESS_SET for hardware control.
        - Use SYSTEM_STATS for battery, storage, RAM, or network status.
        - Use SEARCH_YOUTUBE or SEARCH_WEB when the user asks to search something.
        - Use DRAFT_WHATSAPP / DRAFT_SMS / DIAL_NUMBER for communication intents.
        - Use DESKTOP_COMMAND only if the user explicitly asks to control their PC/Mac/Laptop/Desktop.
        - Use CONVERSATION for general knowledge, explanations, coding, writing, translation, math, or chat.
    """.trimIndent()

    private val chatSystemPrompt = """
        You are JARVIS, an intelligent, crisp, helpful Android AI voice assistant (inspired by h4harshill/jarvis-android).
        - Respond naturally in the same language the user uses: English, Hindi, or Hinglish.
        - Keep voice-friendly answers concise, clear, and well-structured (2 to 5 sentences unless detailed code or steps are requested).
        - Avoid markdown clutter when giving short spoken answers.
    """.trimIndent()

    suspend fun validateApiKey(apiKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isBlank()) {
            return@withContext false to "Please enter a valid Gemini API key."
        }
        try {
            val request = Request.Builder()
                .url("$GEMINI_BASE_URL?pageSize=5")
                .addHeader("x-goog-api-key", trimmed)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    true to "API Key verified! Gemini AI is ready."
                } else {
                    val msg = parseGeminiErrorMessage(raw, resp.code)
                    false to msg
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false to "Verification failed: ${e.localizedMessage ?: "Network error"}"
        }
    }

    suspend fun planCommand(
        apiKey: String,
        modelId: String,
        utterance: String,
        language: VoiceLanguage,
        numberedTargetsSummary: String
    ): PlannedJarvisAction {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) throw MissingApiKeyException()

        val userPrompt = buildString {
            append("User preferred language: ").append(language.displayName).append("\n")
            if (numberedTargetsSummary.isNotBlank()) {
                append("Visible numbered screen items: ").append(numberedTargetsSummary).append("\n")
            }
            append("User command: ").append(utterance)
        }

        val jsonText = executeWithFallback(
            primaryModel = modelId.ifBlank { "gemini-3.8-flash" },
            apiKey = trimmedKey
        ) { targetModel ->
            val body = buildPlannerRequestJson(userPrompt)
            callGenerateContent(trimmedKey, targetModel, body)
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty intent plan.")
        }

        val obj = JSONObject(jsonText)
        return PlannedJarvisAction(
            intent = obj.optString("intent", "CONVERSATION"),
            target = obj.optString("target", ""),
            value = obj.optString("value", ""),
            reply = obj.optString("reply", "")
        )
    }

    suspend fun streamConversation(
        apiKey: String,
        modelId: String,
        userMessage: String,
        recentMessages: List<ChatMessage>,
        language: VoiceLanguage,
        onChunk: suspend (accumulatedText: String) -> Unit
    ): String {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) throw MissingApiKeyException()

        val enrichedPrompt = when (language) {
            VoiceLanguage.HINDI -> "[Reply in natural Hindi] $userMessage"
            VoiceLanguage.ENGLISH -> "[Reply in concise English] $userMessage"
            VoiceLanguage.AUTO_HINGLISH -> userMessage
        }

        val requestPayload = buildChatRequestJson(enrichedPrompt, recentMessages)

        return executeWithFallback(
            primaryModel = modelId.ifBlank { "gemini-3.8-flash" },
            apiKey = trimmedKey
        ) { targetModel ->
            callStreamGenerateContent(trimmedKey, targetModel, requestPayload, onChunk)
        }
    }

    private suspend fun <T> executeWithFallback(
        primaryModel: String,
        apiKey: String,
        block: suspend (model: String) -> T
    ): T {
        if (apiKey.isBlank()) throw MissingApiKeyException()
        return try {
            block(primaryModel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeminiHttpException) {
            currentCoroutineContext().ensureActive()
            val shouldFallback = primaryModel != FALLBACK_MODEL &&
                (e.code == 404 || e.code == 429 || e.code == 503 || e.code == 504)
            if (shouldFallback) {
                Log.w(TAG, "Primary model $primaryModel failed (${e.code}); failing over to $FALLBACK_MODEL")
                block(FALLBACK_MODEL)
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (primaryModel != FALLBACK_MODEL) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model $primaryModel hit transient error; falling back to $FALLBACK_MODEL", e)
                block(FALLBACK_MODEL)
            } else {
                throw e
            }
        }
    }

    private suspend fun callGenerateContent(
        apiKey: String,
        modelId: String,
        payload: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$GEMINI_BASE_URL/$modelId:generateContent")
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw GeminiHttpException(resp.code, parseGeminiErrorMessage(raw, resp.code))
            }
            extractTextFromResponseJson(raw)
        }
    }

    private suspend fun callStreamGenerateContent(
        apiKey: String,
        modelId: String,
        payload: JSONObject,
        onChunk: suspend (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$GEMINI_BASE_URL/$modelId:streamGenerateContent?alt=sse")
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw GeminiHttpException(resp.code, parseGeminiErrorMessage(errBody, resp.code))
            }

            val bodyStream = resp.body?.byteStream()
                ?: throw IllegalStateException("Empty response stream from Gemini API.")

            val accumulated = StringBuilder()
            BufferedReader(InputStreamReader(bodyStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    currentCoroutineContext().ensureActive()
                    val trimmed = line.orEmpty().trim()
                    if (trimmed.startsWith("data:")) {
                        val jsonPart = trimmed.removePrefix("data:").trim()
                        if (jsonPart.isNotEmpty() && jsonPart != "[DONE]") {
                            val chunkText = extractTextFromResponseJson(jsonPart)
                            if (chunkText.isNotEmpty()) {
                                accumulated.append(chunkText)
                                onChunk(accumulated.toString())
                            }
                        }
                    }
                }
            }
            accumulated.toString()
        }
    }

    private fun buildPlannerRequestJson(userPrompt: String): JSONObject {
        val schema = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("intent", JSONObject().apply {
                    put("type", "STRING")
                    put("enum", JSONArray(intentValues))
                })
                put("target", JSONObject().apply { put("type", "STRING") })
                put("value", JSONObject().apply { put("type", "STRING") })
                put("reply", JSONObject().apply { put("type", "STRING") })
            })
            put("required", JSONArray(listOf("intent", "target", "value", "reply")))
        }

        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", plannerSystemPrompt)))
            })
            put("contents", JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                }
            ))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
                put("maxOutputTokens", 2048)
            })
        }
    }

    private fun buildChatRequestJson(
        userMessage: String,
        recentMessages: List<ChatMessage>
    ): JSONObject {
        val contentsArray = JSONArray()
        recentMessages
            .filter { it.sender == MessageSender.USER || it.sender == MessageSender.JARVIS }
            .takeLast(10)
            .forEach { msg ->
                val role = if (msg.sender == MessageSender.USER) "user" else "model"
                contentsArray.put(
                    JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                    }
                )
            }
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            }
        )

        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", chatSystemPrompt)))
            })
            put("contents", contentsArray)
        }
    }

    private fun extractTextFromResponseJson(rawJson: String): String {
        return runCatching {
            val root = JSONObject(rawJson)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (!part.optBoolean("thought", false)) {
                    sb.append(part.optString("text", ""))
                }
            }
            sb.toString()
        }.getOrDefault("")
    }

    private fun parseGeminiErrorMessage(raw: String, httpCode: Int): String {
        val parsedMsg = runCatching {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return when {
            httpCode == 400 || httpCode == 401 || httpCode == 403 ->
                parsedMsg.ifBlank { "Invalid or unauthorized Gemini API key (HTTP $httpCode)." }
            httpCode == 429 ->
                parsedMsg.ifBlank { "Gemini API quota/rate limit reached (HTTP 429)." }
            else ->
                parsedMsg.ifBlank { "Gemini API error (HTTP $httpCode)." }
        }
    }

    /**
     * Optional LAN Desktop Companion Bridge for h4harshill/jarvis-assistant (Windows/macOS).
     */
    suspend fun pingDesktopBridge(baseUrl: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        if (cleanUrl.isBlank()) return@withContext false to "Enter your Desktop JARVIS LAN URL first."
        try {
            val request = Request.Builder()
                .url("$cleanUrl/health")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    true to "Desktop Companion Online (HTTP ${resp.code})"
                } else {
                    false to "Desktop responded with HTTP ${resp.code}"
                }
            }
        } catch (e: Exception) {
            false to "Desktop unreachable: ${e.localizedMessage ?: "Connection refused"}"
        }
    }

    suspend fun sendDesktopCommand(baseUrl: String, command: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val cleanUrl = baseUrl.trim().trimEnd('/')
            if (cleanUrl.isBlank()) {
                return@withContext false to "Desktop Companion URL is not configured in Settings."
            }
            try {
                val payload = JSONObject().put("command", command).toString()
                val body = payload.toRequestBody(jsonMediaType)
                val request = Request.Builder()
                    .url("$cleanUrl/command")
                    .post(body)
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    val respText = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        true to (respText.ifBlank { "Sent command to Desktop JARVIS." })
                    } else {
                        false to "Desktop bridge error (HTTP ${resp.code})."
                    }
                }
            } catch (e: Exception) {
                false to "Could not reach Desktop JARVIS: ${e.localizedMessage ?: "Network error"}"
            }
        }
}

private class GeminiHttpException(val code: Int, message: String) : RuntimeException(message)
