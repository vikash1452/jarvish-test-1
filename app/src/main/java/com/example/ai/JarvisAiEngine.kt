package com.example.ai

import android.util.Log
import com.example.data.ChatMessage
import com.example.data.MessageSender
import com.example.data.VoiceLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "JarvisAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class PlannedJarvisAction(
    val intent: String,
    val target: String,
    val value: String,
    val reply: String
)

/**
 * Gemini AI Engine powered by Firebase AI Logic (`Firebase.ai`) with App Check.
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic split-timeout failover
 * to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class JarvisAiEngine {

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val plannerSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = listOf(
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
                ),
                description = "Classified device automation intent or CONVERSATION for general questions."
            ),
            "target" to Schema.string(
                description = "App name, search query, screen element text/number, phone number, settings section, or desktop command."
            ),
            "value" to Schema.string(
                description = "Numeric percentage, timer seconds, HH:MM alarm time, or message draft body if applicable."
            ),
            "reply" to Schema.string(
                description = "Concise spoken confirmation in the user's language (English, Hindi, or Hinglish)."
            )
        )
    )

    private val plannerSystemInstruction = content {
        text(
            """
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
        )
    }

    private val chatSystemInstruction = content {
        text(
            """
            You are JARVIS, an intelligent, crisp, helpful Android AI voice assistant (inspired by h4harshill/jarvis-android).
            - Respond naturally in the same language the user uses: English, Hindi, or Hinglish.
            - Keep voice-friendly answers concise, clear, and well-structured (2 to 5 sentences unless detailed code or steps are requested).
            - Avoid markdown clutter when giving short spoken answers.
            """.trimIndent()
        )
    }

    private fun plannerConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = plannerSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = plannerConfig(ThinkingLevel.LOW),
            systemInstruction = plannerSystemInstruction
        )
    }

    private val fallbackPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = plannerConfig(ThinkingLevel.MINIMAL),
            systemInstruction = plannerSystemInstruction
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = chatSystemInstruction
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = chatSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planCommand(
        utterance: String,
        language: VoiceLanguage,
        numberedTargetsSummary: String
    ): PlannedJarvisAction {
        val prompt = buildString {
            append("User preferred language: ").append(language.displayName).append("\n")
            if (numberedTargetsSummary.isNotBlank()) {
                append("Visible numbered screen items: ").append(numberedTargetsSummary).append("\n")
            }
            append("User command: ").append(utterance)
        }

        val jsonText = runWithFallback(
            primary = primaryPlannerModel,
            fallback = fallbackPlannerModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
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
        userMessage: String,
        recentMessages: List<ChatMessage>,
        language: VoiceLanguage,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val history = recentMessages
            .filter { it.sender == MessageSender.USER || it.sender == MessageSender.JARVIS }
            .takeLast(10)
            .map { msg ->
                val role = if (msg.sender == MessageSender.USER) "user" else "model"
                content(role) { text(msg.text) }
            }

        val enrichedPrompt = when (language) {
            VoiceLanguage.HINDI -> "[Reply in natural Hindi] $userMessage"
            VoiceLanguage.ENGLISH -> "[Reply in concise English] $userMessage"
            VoiceLanguage.AUTO_HINGLISH -> userMessage
        }

        return runWithFallback(
            primary = primaryChatModel,
            fallback = fallbackChatModel
        ) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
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
                val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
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
