package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "JarvisVoiceEngine"

/**
 * Manages Android SpeechRecognizer (with continuous wake-word listening for "Hey Jarvis")
 * and multilingual TextToSpeech (English, Hindi, Hinglish).
 */
class JarvisVoiceEngine(
    private val context: Context,
    private val onTranscriptReady: (text: String, fromWakeStandby: Boolean) -> Unit,
    private val onListeningStateChanged: (isListening: Boolean, isWakeStandby: Boolean) -> Unit,
    private val onVoiceError: (String) -> Unit,
    private val onSpeakingStateChanged: (isSpeaking: Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    private var currentLanguage: VoiceLanguage = VoiceLanguage.AUTO_HINGLISH
    private var isListeningActive = false
    private var isWakeStandbyMode = false
    private var continuousWakeEnabled = false
    private var speechRate = 1.0f
    private var speechPitch = 1.0f

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { onSpeakingStateChanged(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            onSpeakingStateChanged(false)
                            if (continuousWakeEnabled && !isListeningActive) {
                                scheduleWakeStandbyRestart(450L)
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            onSpeakingStateChanged(false)
                            if (continuousWakeEnabled && !isListeningActive) {
                                scheduleWakeStandbyRestart(600L)
                            }
                        }
                    }
                })
                applyTtsLocale(VoiceLanguage.AUTO_HINGLISH, "")
            } else {
                Log.w(TAG, "TextToSpeech initialization failed with status $status")
            }
        }
    }

    fun updateSettings(
        language: VoiceLanguage,
        rate: Float,
        pitch: Float,
        wakeEnabled: Boolean
    ) {
        currentLanguage = language
        speechRate = rate
        speechPitch = pitch
        continuousWakeEnabled = wakeEnabled
        textToSpeech?.setSpeechRate(rate)
        textToSpeech?.setPitch(pitch)
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(wakeStandby: Boolean = false) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onVoiceError("Speech recognition service is unavailable on this device. You can still type commands below.")
                return@post
            }
            stopSpeaking()
            isWakeStandbyMode = wakeStandby
            _partialTranscript.value = ""

            ensureRecognizer()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguage.speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, currentLanguage.speechLocaleTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L)
            }

            try {
                isListeningActive = true
                onListeningStateChanged(true, wakeStandby)
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                isListeningActive = false
                onListeningStateChanged(false, false)
                onVoiceError("Could not start microphone listening: ${e.localizedMessage}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            mainHandler.removeCallbacksAndMessages(null)
            isListeningActive = false
            isWakeStandbyMode = false
            _rmsLevel.value = 0f
            _partialTranscript.value = ""
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
            onListeningStateChanged(false, false)
        }
    }

    fun speak(text: String, enabled: Boolean) {
        if (!enabled || !ttsReady || text.isBlank()) {
            if (continuousWakeEnabled && !isListeningActive) {
                scheduleWakeStandbyRestart(500L)
            }
            return
        }
        mainHandler.post {
            val cleanText = text
                .replace(Regex("[*#`_]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(700)
            applyTtsLocale(currentLanguage, cleanText)
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.setPitch(speechPitch)
            val utteranceId = UUID.randomUUID().toString()
            textToSpeech?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { textToSpeech?.stop() }
            onSpeakingStateChanged(false)
        }
    }

    fun release() {
        mainHandler.post {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            runCatching {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            }
            textToSpeech = null
        }
    }

    private fun ensureRecognizer() {
        if (speechRecognizer != null) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _rmsLevel.value = 0.15f
                }

                override fun onBeginningOfSpeech() {
                    _rmsLevel.value = 0.35f
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                    _rmsLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _rmsLevel.value = 0.1f
                }

                override fun onError(error: Int) {
                    val wasWake = isWakeStandbyMode
                    isListeningActive = false
                    _rmsLevel.value = 0f
                    onListeningStateChanged(false, false)

                    val isBenignSilence = error == SpeechRecognizer.ERROR_NO_MATCH ||
                        error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT

                    if (wasWake && continuousWakeEnabled &&
                        (isBenignSilence || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
                    ) {
                        scheduleWakeStandbyRestart(650L)
                        return
                    }

                    if (!isBenignSilence) {
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                "Microphone permission required for voice commands."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Voice recognition network error. Check connectivity or type your command."
                            SpeechRecognizer.ERROR_CLIENT -> return
                            else -> "Could not recognize speech (code $error). Try again."
                        }
                        onVoiceError(msg)
                    } else if (!wasWake) {
                        onVoiceError("Didn't catch that. Tap the orb and speak again.")
                    }
                }

                override fun onResults(results: Bundle?) {
                    val wasWake = isWakeStandbyMode
                    isListeningActive = false
                    _rmsLevel.value = 0f
                    onListeningStateChanged(false, false)

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    _partialTranscript.value = ""

                    if (best.isNotBlank()) {
                        onTranscriptReady(best, wasWake)
                    } else if (wasWake && continuousWakeEnabled) {
                        scheduleWakeStandbyRestart(550L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun scheduleWakeStandbyRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (continuousWakeEnabled && !isListeningActive) {
                startListening(wakeStandby = true)
            }
        }, delayMs)
    }

    private fun applyTtsLocale(language: VoiceLanguage, text: String) {
        val tts = textToSpeech ?: return
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            hasDevanagari || language == VoiceLanguage.HINDI -> Locale("hi", "IN")
            language == VoiceLanguage.AUTO_HINGLISH -> Locale("en", "IN")
            else -> Locale.US
        }
        val result = tts.setLanguage(targetLocale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault())
        }
    }

    companion object {
        private val wakeRegex = Regex(
            "(?i)^(?:hey|ok|okay|hi|hello|yo|हे|ओके)?\\s*(?:jarvis|jarvish|जार्विस)[,:.!?\\s]*(.*)$"
        )

        fun extractWakeCommand(utterance: String): Pair<Boolean, String> {
            val match = wakeRegex.find(utterance.trim()) ?: return false to ""
            val remainder = match.groupValues.getOrNull(1)?.trim().orEmpty()
            return true to remainder
        }
    }
}
