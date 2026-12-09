package com.example.ai

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import android.util.Log
import com.example.data.VoiceLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

private const val TAG = "GeminiLiveEngine"

enum class GeminiLiveState(val badgeLabel: String) {
    DISCONNECTED("LIVE OFF"),
    CONNECTING("CONNECTING LIVE..."),
    LISTENING("GEMINI LIVE: LISTENING"),
    SPEAKING("GEMINI LIVE: SPEAKING")
}

data class LiveToolRequest(
    val callId: String,
    val functionName: String,
    val intent: String,
    val target: String,
    val value: String
)

/**
 * Real-time two-way voice conversation engine powered by the Gemini Multimodal Live API
 * (`BidiGenerateContent` over WebSocket).
 *
 * - Captures 16kHz 16-bit mono PCM audio from the microphone with hardware echo cancellation.
 * - Streams real-time audio chunks (`audio/pcm;rate=16000`) to Gemini Live.
 * - Plays back 24kHz 16-bit mono PCM audio (`audio/pcm;rate=24000`) with instant barge-in support.
 * - Supports live function calling (`execute_phone_action`) so Jarvis can control the phone mid-call.
 */
class GeminiLiveEngine(
    private val onToolCall: suspend (LiveToolRequest) -> String,
    private val onLiveTextUpdate: (String) -> Unit,
    private val onConversationTurnLogged: (userText: String?, jarvisText: String, badge: String?) -> Unit,
    private val onError: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket keep-alive
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val _liveState = MutableStateFlow(GeminiLiveState.DISCONNECTED)
    val liveState: StateFlow<GeminiLiveState> = _liveState.asStateFlow()

    private val _liveRms = MutableStateFlow(0f)
    val liveRms: StateFlow<Float> = _liveRms.asStateFlow()

    private val _activeLiveModel = MutableStateFlow("")
    val activeLiveModel: StateFlow<String> = _activeLiveModel.asStateFlow()

    private var webSocket: WebSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var recordingJob: Job? = null
    private var playbackJob: Job? = null
    private var pcmPlaybackChannel = Channel<ByteArray>(Channel.UNLIMITED)

    private val isSessionReady = AtomicBoolean(false)
    private val isModelSpeaking = AtomicBoolean(false)
    private val currentTextBuffer = StringBuilder()
    private val currentInputTranscriptBuffer = StringBuilder()

    // Candidate Live models in priority order across v1beta and v1alpha
    private data class LiveEndpointCandidate(
        val apiVersion: String,
        val modelName: String
    )

    private val candidates = listOf(
        LiveEndpointCandidate("v1beta", "models/gemini-2.0-flash-live-001"),
        LiveEndpointCandidate("v1beta", "models/gemini-2.0-flash-exp"),
        LiveEndpointCandidate("v1alpha", "models/gemini-2.0-flash-exp"),
        LiveEndpointCandidate("v1beta", "models/gemini-2.5-flash-preview-native-audio-dialog")
    )

    private var currentCandidateIndex = 0
    private var currentApiKey = ""
    private var currentLanguage = VoiceLanguage.AUTO_HINGLISH
    private var currentTargetsSummary = ""
    private var greetedInSession = false

    val isRunning: Boolean
        get() = _liveState.value != GeminiLiveState.DISCONNECTED

    fun startSession(
        apiKey: String,
        language: VoiceLanguage,
        targetsSummary: String
    ) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            onError("Gemini Live ke liye pehle apni Gemini API Key add karein (ADD KEY button dabayein).")
            return
        }

        stopSession(silent = true)

        currentApiKey = cleanKey
        currentLanguage = language
        currentTargetsSummary = targetsSummary
        currentCandidateIndex = 0
        greetedInSession = false

        connectWithCandidate(currentCandidateIndex)
    }

    private fun connectWithCandidate(index: Int) {
        if (index >= candidates.size) {
            stopSession(silent = true)
            onError("Gemini Live WebSocket connect nahi ho paya. Apni API key ya internet check karein.")
            return
        }

        val candidate = candidates[index]
        _liveState.value = GeminiLiveState.CONNECTING
        _activeLiveModel.value = candidate.modelName.removePrefix("models/")
        isSessionReady.set(false)

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.${candidate.apiVersion}.GenerativeService.BidiGenerateContent?key=$currentApiKey"

        val request = Request.Builder()
            .url(wsUrl)
            .build()

        Log.i(TAG, "Connecting Gemini Live WebSocket (${candidate.apiVersion} -> ${candidate.modelName})")

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.i(TAG, "Gemini Live WebSocket opened; sending setup frame for ${candidate.modelName}")
                sendSetupMessage(webSocket, candidate.modelName)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerFrame(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // Gemini Live sends JSON responses inside binary WebSocket frames
                handleServerFrame(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.w(TAG, "Gemini Live WebSocket closing ($code): $reason")
                webSocket.close(1000, null)
                handleDisconnectOrFallback(code, reason, index)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Gemini Live WebSocket failure: ${t.message}", t)
                handleDisconnectOrFallback(-1, t.localizedMessage ?: "Connection error", index)
            }
        })
    }

    private fun handleDisconnectOrFallback(code: Int, reason: String, attemptedIndex: Int) {
        if (!isSessionReady.get() && _liveState.value == GeminiLiveState.CONNECTING) {
            val lowerReason = reason.lowercase()
            if (lowerReason.contains("api_key_invalid") || lowerReason.contains("api key not valid")) {
                stopSession(silent = true)
                onError("Gemini API Key galat hai. Upar KEY button par tap karke sahi key daalein.")
                return
            }
            val nextIdx = attemptedIndex + 1
            if (nextIdx < candidates.size) {
                Log.w(TAG, "Candidate $attemptedIndex failed before setupComplete ($reason); trying candidate $nextIdx")
                currentCandidateIndex = nextIdx
                connectWithCandidate(nextIdx)
                return
            }
        }

        if (_liveState.value != GeminiLiveState.DISCONNECTED) {
            stopSession(silent = true)
            if (code != 1000 && reason.isNotBlank()) {
                onError("Gemini Live disconnected: $reason")
            }
        }
    }

    private fun sendSetupMessage(ws: WebSocket, modelName: String) {
        val languageDirective = when (currentLanguage) {
            VoiceLanguage.HINDI -> "Speak naturally in Hindi (हिन्दी). Keep answers concise, warm, and helpful."
            VoiceLanguage.ENGLISH -> "Speak naturally in clear, concise English like Tony Stark's J.A.R.V.I.S."
            VoiceLanguage.AUTO_HINGLISH -> "Speak naturally in Hinglish / Hindi or English matching the user's language, like Tony Stark's J.A.R.V.I.S."
        }

        val systemPrompt = """
            You are J.A.R.V.I.S, an intelligent real-time voice assistant running on the user's Android smartphone.
            $languageDirective
            You are in a live two-way voice conversation (Gemini Live). Keep spoken answers crisp, fast, and conversational.
            When the user asks you to perform ANY phone action (open an app like YouTube/WhatsApp/Camera/Settings, turn flashlight/torch on or off, change volume or brightness, check battery/storage/RAM/time/date, search Google or YouTube, set a timer or alarm, show/hide numbered screen overlays, tap a number or button on screen, scroll up/down, go back/home/recents/notifications/screenshot, or read the screen), ALWAYS call the `execute_phone_action` tool immediately and then briefly confirm the action in your voice.
            Current numbered screen targets: ${currentTargetsSummary.ifBlank { "None active" }}.
        """.trimIndent()

        val toolDeclaration = JSONObject().apply {
            put("name", "execute_phone_action")
            put(
                "description",
                "Executes a real Android phone command, hardware toggle, app launch, or Accessibility screen action."
            )
            put(
                "parameters",
                JSONObject().apply {
                    put("type", "OBJECT")
                    put(
                        "properties",
                        JSONObject().apply {
                            put(
                                "intent",
                                JSONObject().apply {
                                    put("type", "STRING")
                                    put(
                                        "description",
                                        "Action intent. One of: OPEN_APP, FLASHLIGHT_ON, FLASHLIGHT_OFF, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, VOLUME_SET, BRIGHTNESS_SET, SYSTEM_STATS, BATTERY_STATUS, STORAGE_STATUS, TIME_DATE, SEARCH_WEB, SEARCH_YOUTUBE, OPEN_SETTINGS, SET_TIMER, SET_ALARM, SHOW_NUMBERS, HIDE_NUMBERS, TAP_NUMBER, TAP_TEXT, SCROLL_DOWN, SCROLL_UP, GO_BACK, GO_HOME, RECENTS, NOTIFICATIONS, SCREENSHOT, READ_SCREEN"
                                    )
                                }
                            )
                            put(
                                "target",
                                JSONObject().apply {
                                    put("type", "STRING")
                                    put("description", "App name, search query, setting section, or screen target number/label")
                                }
                            )
                            put(
                                "value",
                                JSONObject().apply {
                                    put("type", "STRING")
                                    put("description", "Numeric value (0-100 percentage, timer seconds, or alarm HH:MM)")
                                }
                            )
                        }
                    )
                    put("required", JSONArray().put("intent"))
                }
            )
        }

        val setupPayload = JSONObject().apply {
            put(
                "setup",
                JSONObject().apply {
                    put("model", modelName)
                    put(
                        "generationConfig",
                        JSONObject().apply {
                            put("responseModalities", JSONArray().put("AUDIO"))
                            put(
                                "speechConfig",
                                JSONObject().apply {
                                    put(
                                        "voiceConfig",
                                        JSONObject().apply {
                                            put(
                                                "prebuiltVoiceConfig",
                                                JSONObject().apply {
                                                    put("voiceName", "Puck")
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                    put(
                        "systemInstruction",
                        JSONObject().apply {
                            put(
                                "parts",
                                JSONArray().put(
                                    JSONObject().put("text", systemPrompt)
                                )
                            )
                        }
                    )
                    put(
                        "tools",
                        JSONArray().put(
                            JSONObject().put(
                                "functionDeclarations",
                                JSONArray().put(toolDeclaration)
                            )
                        )
                    )
                }
            )
        }

        ws.send(setupPayload.toString())
    }

    private fun handleServerFrame(rawJson: String) {
        try {
            val root = JSONObject(rawJson)

            // 1. Setup complete handshake
            if (root.has("setupComplete")) {
                Log.i(TAG, "Gemini Live setupComplete received! Starting real-time mic & speaker streams.")
                isSessionReady.set(true)
                _liveState.value = GeminiLiveState.LISTENING
                startAudioPipeline()
                if (!greetedInSession) {
                    greetedInSession = true
                    sendInitialLiveGreetingTrigger()
                }
                return
            }

            // 2. Server content (audio chunks, text transcripts, interruptions, turnComplete)
            root.optJSONObject("serverContent")?.let { serverContent ->
                if (serverContent.optBoolean("interrupted", false)) {
                    Log.i(TAG, "User interrupted Gemini Live; flushing audio output buffer.")
                    flushAudioPlayback()
                    currentTextBuffer.clear()
                    _liveState.value = GeminiLiveState.LISTENING
                }

                serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { userChunk ->
                    if (userChunk.isNotBlank()) {
                        currentInputTranscriptBuffer.append(userChunk)
                    }
                }

                serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { modelChunk ->
                    if (modelChunk.isNotBlank()) {
                        currentTextBuffer.append(modelChunk)
                        onLiveTextUpdate(currentTextBuffer.toString().trim())
                    }
                }

                serverContent.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue

                        // Text part
                        val text = part.optString("text")
                        if (text.isNotBlank()) {
                            currentTextBuffer.append(text)
                            onLiveTextUpdate(currentTextBuffer.toString().trim())
                        }

                        // Inline PCM audio part (24kHz 16-bit mono PCM)
                        val inlineData = part.optJSONObject("inlineData")
                        if (inlineData != null) {
                            val mimeType = inlineData.optString("mimeType")
                            val b64Data = inlineData.optString("data")
                            if (mimeType.startsWith("audio/pcm") && b64Data.isNotBlank()) {
                                val pcmBytes = Base64.decode(b64Data, Base64.DEFAULT)
                                if (pcmBytes.isNotEmpty()) {
                                    isModelSpeaking.set(true)
                                    _liveState.value = GeminiLiveState.SPEAKING
                                    pcmPlaybackChannel.trySend(pcmBytes)
                                }
                            }
                        }
                    }
                }

                if (serverContent.optBoolean("turnComplete", false)) {
                    val finalModelText = currentTextBuffer.toString().trim()
                    val finalUserText = currentInputTranscriptBuffer.toString().trim().takeIf { it.isNotBlank() }
                    if (finalModelText.isNotBlank()) {
                        onConversationTurnLogged(finalUserText, finalModelText, "GEMINI LIVE")
                    }
                    currentTextBuffer.clear()
                    currentInputTranscriptBuffer.clear()
                }
            }

            // 3. Tool calls (Function calling inside Gemini Live)
            root.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { functionCalls ->
                for (i in 0 until functionCalls.length()) {
                    val callObj = functionCalls.optJSONObject(i) ?: continue
                    val callId = callObj.optString("id")
                    val fnName = callObj.optString("name")
                    val args = callObj.optJSONObject("args") ?: JSONObject()

                    val req = LiveToolRequest(
                        callId = callId,
                        functionName = fnName,
                        intent = args.optString("intent", "").uppercase(),
                        target = args.optString("target", ""),
                        value = args.optString("value", "")
                    )

                    scope.launch {
                        val resultSummary = runCatching { onToolCall(req) }
                            .getOrElse { "Action failed: ${it.localizedMessage}" }
                        sendToolResponse(callId, fnName, resultSummary)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing Gemini Live frame: ${e.message}", e)
        }
    }

    private fun sendInitialLiveGreetingTrigger() {
        val greetingPrompt = when (currentLanguage) {
            VoiceLanguage.HINDI -> "नमस्ते! जार्विस लाइव चालू हो गया है। मुझे 1 छोटे वाक्य में हिंदी में बताओ कि तुम लाइव सुन रहे हो।"
            VoiceLanguage.ENGLISH -> "Jarvis Live connected. Greet me in 1 short sentence confirming live two-way voice is active."
            VoiceLanguage.AUTO_HINGLISH -> "Jarvis Live connected. Greet me in 1 short Hinglish sentence confirming ki ab hum sidha live baat kar sakte hain."
        }
        sendTextTurnToLive(greetingPrompt)
    }

    fun sendTextTurnToLive(text: String) {
        val ws = webSocket ?: return
        if (!isSessionReady.get()) return

        val clientContentPayload = JSONObject().apply {
            put(
                "clientContent",
                JSONObject().apply {
                    put(
                        "turns",
                        JSONArray().put(
                            JSONObject().apply {
                                put("role", "user")
                                put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().put("text", text)
                                    )
                                )
                            }
                        )
                    )
                    put("turnComplete", true)
                }
            )
        }
        ws.send(clientContentPayload.toString())
    }

    private fun sendToolResponse(callId: String, functionName: String, outputMessage: String) {
        val ws = webSocket ?: return
        val payload = JSONObject().apply {
            put(
                "toolResponse",
                JSONObject().apply {
                    put(
                        "functionResponses",
                        JSONArray().put(
                            JSONObject().apply {
                                put("id", callId)
                                put("name", functionName)
                                put(
                                    "response",
                                    JSONObject().apply {
                                        put(
                                            "result",
                                            JSONObject().apply {
                                                put("status", "success")
                                                put("output", outputMessage)
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    )
                }
            )
        }
        ws.send(payload.toString())
    }

    @SuppressLint("MissingPermission")
    private fun startAudioPipeline() {
        startPlaybackLoop()
        startMicrophoneStreamLoop()
    }

    private fun startPlaybackLoop() {
        playbackJob?.cancel()
        pcmPlaybackChannel = Channel(Channel.UNLIMITED)

        val minOutBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE_OUT,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE_OUT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minOutBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        track.play()
        audioTrack = track

        playbackJob = scope.launch {
            for (pcmChunk in pcmPlaybackChannel) {
                if (!isActive) break
                try {
                    _liveState.value = GeminiLiveState.SPEAKING
                    _liveRms.value = calculatePcmRms(pcmChunk)
                    track.write(pcmChunk, 0, pcmChunk.size)
                } catch (e: Exception) {
                    Log.w(TAG, "AudioTrack write error: ${e.message}")
                }
                if (pcmPlaybackChannel.isEmpty) {
                    isModelSpeaking.set(false)
                    if (_liveState.value == GeminiLiveState.SPEAKING) {
                        _liveState.value = GeminiLiveState.LISTENING
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophoneStreamLoop() {
        recordingJob?.cancel()

        val minInBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_IN,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE_IN,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minInBuf * 2
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioRecord: ${e.message}", e)
            onError("Microphone initialize nahi ho paya. Mic permission check karein.")
            stopSession(silent = true)
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            onError("Microphone ready nahi hai. Kisi dusre app ne mic lock kiya ho sakta hai.")
            recorder.release()
            stopSession(silent = true)
            return
        }

        // Attach hardware Acoustic Echo Canceler & Noise Suppressor so Jarvis doesn't hear its own speaker
        runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
        }

        audioRecord = recorder
        recorder.startRecording()

        recordingJob = scope.launch {
            // 100ms chunk at 16,000 Hz 16-bit mono = 3200 bytes
            val buffer = ByteArray(3200)
            while (isActive && isSessionReady.get()) {
                val readBytes = recorder.read(buffer, 0, buffer.size)
                if (readBytes > 0) {
                    val chunk = if (readBytes == buffer.size) buffer else buffer.copyOf(readBytes)
                    val micRms = calculatePcmRms(chunk)
                    if (!isModelSpeaking.get()) {
                        _liveRms.value = micRms
                    }

                    val base64Audio = Base64.encodeToString(chunk, Base64.NO_WRAP)
                    val frame = JSONObject().apply {
                        put(
                            "realtimeInput",
                            JSONObject().apply {
                                put(
                                    "mediaChunks",
                                    JSONArray().put(
                                        JSONObject().apply {
                                            put("mimeType", "audio/pcm;rate=16000")
                                            put("data", base64Audio)
                                        }
                                    )
                                )
                            }
                        )
                    }
                    webSocket?.send(frame.toString())
                } else {
                    delay(20)
                }
            }
        }
    }

    private fun flushAudioPlayback() {
        isModelSpeaking.set(false)
        while (pcmPlaybackChannel.tryReceive().isSuccess) {
            // drain queued audio chunks
        }
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        }
    }

    fun stopSession(silent: Boolean = false) {
        isSessionReady.set(false)
        isModelSpeaking.set(false)

        recordingJob?.cancel()
        recordingJob = null

        playbackJob?.cancel()
        playbackJob = null
        pcmPlaybackChannel.close()

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null

        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null

        runCatching {
            webSocket?.close(1000, "User ended Gemini Live session")
        }
        webSocket = null

        _liveRms.value = 0f
        _liveState.value = GeminiLiveState.DISCONNECTED
        if (!silent) {
            onLiveTextUpdate("Gemini Live session ended. Tap GEMINI LIVE or the Arc Orb anytime to talk live again.")
        }
    }

    private fun calculatePcmRms(bytes: ByteArray): Float {
        if (bytes.size < 2) return 0f
        var sumSquares = 0.0
        val sampleCount = bytes.size / 2
        var i = 0
        while (i + 1 < bytes.size) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort()
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        return (rms * 3.8f).coerceIn(0f, 1f)
    }

    companion object {
        private const val SAMPLE_RATE_IN = 16000
        private const val SAMPLE_RATE_OUT = 24000
    }
}
