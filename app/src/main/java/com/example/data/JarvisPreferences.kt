package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "jarvis_settings")

class JarvisPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("voice_language")
        val WAKE_WORD = booleanPreferencesKey("wake_word_enabled")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SAFETY_GUARDRAILS = booleanPreferencesKey("safety_guardrails_enabled")
        val FLOATING_ORB = booleanPreferencesKey("floating_orb_enabled")
        val DESKTOP_BRIDGE_URL = stringPreferencesKey("desktop_bridge_url")
    }

    val settingsFlow: Flow<JarvisSettings> = context.jarvisDataStore.data.map { prefs ->
        val langName = prefs[Keys.LANGUAGE] ?: VoiceLanguage.AUTO_HINGLISH.name
        val language = runCatching { VoiceLanguage.valueOf(langName) }
            .getOrDefault(VoiceLanguage.AUTO_HINGLISH)

        JarvisSettings(
            language = language,
            wakeWordEnabled = prefs[Keys.WAKE_WORD] ?: false,
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.0f,
            safetyGuardrailsEnabled = prefs[Keys.SAFETY_GUARDRAILS] ?: true,
            floatingOrbEnabled = prefs[Keys.FLOATING_ORB] ?: false,
            desktopBridgeUrl = prefs[Keys.DESKTOP_BRIDGE_URL] ?: ""
        )
    }

    suspend fun setLanguage(language: VoiceLanguage) {
        context.jarvisDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.WAKE_WORD] = enabled }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.7f, 1.5f) }
    }

    suspend fun setSafetyGuardrailsEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.SAFETY_GUARDRAILS] = enabled }
    }

    suspend fun setFloatingOrbEnabled(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.FLOATING_ORB] = enabled }
    }

    suspend fun setDesktopBridgeUrl(url: String) {
        context.jarvisDataStore.edit { it[Keys.DESKTOP_BRIDGE_URL] = url.trim() }
    }
}
