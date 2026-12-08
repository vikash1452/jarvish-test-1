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
import java.util.concurrent.TimeUnit

private const val TAG = "JarvisAiEngine"
private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

data class PlannedJarvisAction(
    val intent: String,
    val target: String,
    val value: String,
    val reply: String
)

class MissingApiKeyException : IllegalStateException(
    "Gemini API key abhi save nahi hai. Upar ADD KEY button dabayein aur apni Gemini API key save karein."
)

/**
 * Direct Gemini REST client supporting personal Google AI Studio keys (`AIza...`).
 * Automatically discovers and falls back across available Gemini models on the user's key
 * (`gemini-2.5-flash`, `gemini-2.0-flash`, `gemini-3.5-flash-lite`, `gemini-1.5-flash`, etc.)
 * and processes command classification + conversational answer in a single fast request.
 */
class JarvisAiEngine {

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val universalModelCandidates = listOf(
        "gemini-2.5-flash",
        "gemini-2.0-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-2.5-flash-lite",
        "gemini-1.5-flash"
    )

    private val unifiedSystemPrompt = """
        You are JARVIS, an intelligent, fast Android voice assistant supporting English, Hindi, and Hinglish (inspired by h4harshill/jarvis-android).
        Analyze the user's message and respond ONLY with a valid JSON object containing these exact 4 keys:
        {
          "intent": "ONE_OF_ALLOWED_INTENTS",
          "target": "string",
          "value": "string",
          "reply": "string"
        }

        Allowed "intent" values:
        - "OPEN_APP": when user wants to open an app (e.g., "YouTube kholo" -> target="YouTube")
        - "FLASHLIGHT_ON" / "FLASHLIGHT_OFF": turn torch on/off
        - "VOLUME_UP" / "VOLUME_DOWN" / "VOLUME_SET" / "VOLUME_MUTE": adjust volume (put number in "value" for VOLUME_SET)
        - "BRIGHTNESS_SET": adjust brightness (put 0-100 in "value")
        - "SHOW_NUMBERS" / "HIDE_NUMBERS" / "TAP_NUMBER" / "TAP_TEXT" / "SCROLL_DOWN" / "SCROLL_UP" / "SCROLL_LEFT" / "SCROLL_RIGHT" / "GO_BACK" / "GO_HOME" / "RECENTS" / "NOTIFICATIONS" / "SCREENSHOT" / "READ_SCREEN": hands-free screen control
        - "SYSTEM_STATS": battery, storage, RAM, or network status
        - "TIME_DATE": current time or date
        - "SEARCH_WEB" / "SEARCH_YOUTUBE": search Google or YouTube (put search query in "target")
        - "DRAFT_WHATSAPP" / "DRAFT_SMS" / "DIAL_NUMBER": messaging or calling
        - "SET_TIMER" / "SET_ALARM" / "OPEN_SETTINGS" / "DESKTOP_COMMAND"
        - "CONVERSATION": for ANY question, chat, greeting, joke, explanation, translation, coding, or general assistant conversation.

        Critical rule for "reply":
        - Always write a natural, helpful, spoken-friendly response in the user's language (Hindi, Hinglish, or English).
        - If intent is "CONVERSATION", put your COMPLETE, helpful answer inside "reply" (2 to 5 clear sentences).
        - If intent is a device action, put a short confirmation in "reply" (e.g., "YouTube khol raha hoon.").
    """.trimIndent()

    suspend fun validateApiKey(apiKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isBlank()) {
            return@withContext false to "Please paste a valid Gemini API key."
        }
        try {
            val request = Request.Builder()
                .url("$GEMINI_BASE_URL?key=$trimmed&pageSize=20")
                .addHeader("x-goog-api-key", trimmed)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    true to "API Key verified & saved! Gemini AI is ready."
                } else {
                    val msg = parseGeminiErrorMessage(raw, resp.code)
                    false to msg
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false to "Network error while verifying key: ${e.localizedMessage ?: "Check internet"}"
        }
    }

    /**
     * Single-shot fast assistant call: classifies device commands AND answers general conversation
     * in one round-trip, automatically trying multiple Gemini models if the chosen model is unavailable
     * on the user's personal API key.
     */
    suspend fun processUserTurn(
        apiKey: String,
        preferredModelId: String,
        utterance: String,
        recentMessages: List<ChatMessage>,
        language: VoiceLanguage,
        numberedTargetsSummary: String
    ): PlannedJarvisAction {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) throw MissingApiKeyException()

        val candidates = buildList {
            if (preferredModelId.isNotBlank() && preferredModelId != "auto") {
                add(preferredModelId.trim())
            }
            addAll(universalModelCandidates)
        }.distinct()

        val payload = buildUnifiedRequestJson(
            utterance = utterance,
            recentMessages = recentMessages,
            language = language,
            numberedTargetsSummary = numberedTargetsSummary
        )

        var lastError: Exception? = null
        for (model in candidates) {
            currentCoroutineContext().ensureActive()
            try {
                val rawText = callGenerateContent(trimmedKey, model, payload)
                if (rawText.isNotBlank()) {
                    return parsePlannedAction(rawText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiHttpException) {
                lastError = e
                Log.w(TAG, "Model $model returned HTTP ${e.code}: ${e.message}")
                // If API key itself is invalid (401/403 or API_KEY_INVALID), stop immediately and surface it
                if (e.code == 401 || e.code == 403 || e.message.orEmpty().contains("API key not valid", ignoreCase = true)) {
                    throw e
                }
                // Otherwise (404 model not found, 400 schema unsupported, 429 quota, 503 overload), try next model
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Model $model failed, trying next fallback", e)
            }
        }

        // Final plain-text fallback without JSON mode in case all structured calls failed
        for (model in candidates.take(3)) {
            currentCoroutineContext().ensureActive()
            try {
                val plainPayload = buildPlainChatPayload(utterance, recentMessages, language)
                val plainReply = callGenerateContent(trimmedKey, model, plainPayload)
                if (plainReply.isNotBlank()) {
                    return PlannedJarvisAction(
                        intent = "CONVERSATION",
                        target = "",
                        value = "",
                        reply = plainReply.trim()
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("Could not get a response from Gemini API.")
    }

    private suspend fun callGenerateContent(
        apiKey: String,
        modelId: String,
        payload: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$GEMINI_BASE_URL/$modelId:generateContent?key=$apiKey")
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

    private fun buildUnifiedRequestJson(
        utterance: String,
        recentMessages: List<ChatMessage>,
        language: VoiceLanguage,
        numberedTargetsSummary: String
    ): JSONObject {
        val contentsArray = JSONArray()
        recentMessages
            .filter { it.sender == MessageSender.USER || it.sender == MessageSender.JARVIS }
            .takeLast(6)
            .forEach { msg ->
                val role = if (msg.sender == MessageSender.USER) "user" else "model"
                val textVal = if (role == "model") {
                    JSONObject().apply {
                        put("intent", "CONVERSATION")
                        put("target", "")
                        put("value", "")
                        put("reply", msg.text)
                    }.toString()
                } else {
                    msg.text
                }
                contentsArray.put(
                    JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().put(JSONObject().put("text", textVal)))
                    }
                )
            }

        val userPrompt = buildString {
            append("[Preferred language: ").append(language.displayName).append("]\n")
            if (numberedTargetsSummary.isNotBlank()) {
                append("[Visible numbered screen items: ").append(numberedTargetsSummary).append("]\n")
            }
            append(utterance)
        }

        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
            }
        )

        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", unifiedSystemPrompt)))
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("maxOutputTokens", 1024)
            })
        }
    }

    private fun buildPlainChatPayload(
        utterance: String,
        recentMessages: List<ChatMessage>,
        language: VoiceLanguage
    ): JSONObject {
        val contentsArray = JSONArray()
        recentMessages
            .filter { it.sender == MessageSender.USER || it.sender == MessageSender.JARVIS }
            .takeLast(6)
            .forEach { msg ->
                val role = if (msg.sender == MessageSender.USER) "user" else "model"
                contentsArray.put(
                    JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                    }
                )
            }

        val prompt = "You are JARVIS, a helpful voice assistant. Reply concisely in ${language.displayName} (English/Hindi/Hinglish) to: $utterance"
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }
        )

        return JSONObject().apply {
            put("contents", contentsArray)
        }
    }

    private fun parsePlannedAction(rawText: String): PlannedJarvisAction {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        return runCatching {
            val startIdx = cleaned.indexOf('{')
            val endIdx = cleaned.lastIndexOf('}')
            val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
                cleaned.substring(startIdx, endIdx + 1)
            } else {
                cleaned
            }
            val obj = JSONObject(jsonSlice)
            PlannedJarvisAction(
                intent = obj.optString("intent", "CONVERSATION").uppercase(),
                target = obj.optString("target", ""),
                value = obj.optString("value", ""),
                reply = obj.optString("reply", "").ifBlank { cleaned }
            )
        }.getOrElse {
            // If model returned plain text instead of JSON, treat it directly as a conversational reply
            PlannedJarvisAction(
                intent = "CONVERSATION",
                target = "",
                value = "",
                reply = cleaned
            )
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
