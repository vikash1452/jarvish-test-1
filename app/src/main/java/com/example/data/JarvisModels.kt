package com.example.data

enum class VoiceLanguage(
    val displayName: String,
    val shortCode: String,
    val speechLocaleTag: String,
    val hintText: String
) {
    AUTO_HINGLISH(
        displayName = "Auto (Hinglish)",
        shortCode = "EN/HI",
        speechLocaleTag = "en-IN",
        hintText = "Try: \"YouTube kholo\" or \"Battery kitni hai?\""
    ),
    HINDI(
        displayName = "हिन्दी (Hindi)",
        shortCode = "HI",
        speechLocaleTag = "hi-IN",
        hintText = "बोलें: \"फ्लैशलाइट चालू करो\" या \"बैटरी बताओ\""
    ),
    ENGLISH(
        displayName = "English",
        shortCode = "EN",
        speechLocaleTag = "en-US",
        hintText = "Try: \"Show numbers\" or \"Turn on flashlight\""
    )
}

enum class AssistantStatus(val label: String) {
    IDLE("STANDBY"),
    WAKE_STANDBY("WAITING FOR \"HEY JARVIS\""),
    LISTENING("LISTENING"),
    THINKING("PROCESSING"),
    SPEAKING("SPEAKING"),
    AWAITING_SAFETY("SAFETY HOLD")
}

enum class MessageSender {
    USER,
    JARVIS,
    SYSTEM
}

data class ChatMessage(
    val id: Long = System.currentTimeMillis(),
    val sender: MessageSender,
    val text: String,
    val actionBadge: String? = null,
    val isSafetyAlert: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val networkType: String = "Checking...",
    val networkDetail: String = "",
    val isTorchOn: Boolean = false,
    val mediaVolumePercent: Int = 50,
    val brightnessPercent: Int = 60
)

data class ScreenTargetNode(
    val index: Int,
    val label: String,
    val boundsLeft: Int = 0,
    val boundsTop: Int = 0,
    val boundsRight: Int = 0,
    val boundsBottom: Int = 0,
    val isSensitive: Boolean = false,
    val sensitiveReason: String? = null,
    val isSandboxDemo: Boolean = false
)

data class PendingSafetyAction(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val targetLabel: String,
    val riskCategory: String,
    val reason: String,
    val spokenPrompt: String,
    val actionKey: String
)

data class JarvisSettings(
    val geminiApiKey: String = "",
    val geminiModelId: String = "gemini-3.8-flash",
    val hasCompletedOnboarding: Boolean = false,
    val language: VoiceLanguage = VoiceLanguage.AUTO_HINGLISH,
    val wakeWordEnabled: Boolean = false,
    val ttsEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val safetyGuardrailsEnabled: Boolean = true,
    val floatingOrbEnabled: Boolean = false,
    val desktopBridgeUrl: String = ""
)

data class PermissionStatusSnapshot(
    val hasMicrophone: Boolean = false,
    val hasNotifications: Boolean = true,
    val hasCamera: Boolean = false,
    val hasCallPhone: Boolean = false,
    val hasContacts: Boolean = false,
    val hasBluetooth: Boolean = true,
    val hasAccessibility: Boolean = false,
    val hasOverlay: Boolean = false,
    val hasWriteSettings: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false
) {
    val runtimeGrantedCount: Int
        get() = listOf(
            hasMicrophone,
            hasNotifications,
            hasCamera,
            hasCallPhone,
            hasContacts,
            hasBluetooth
        ).count { it }

    val allRuntimeGranted: Boolean
        get() = hasMicrophone && hasNotifications && hasCamera && hasCallPhone && hasContacts && hasBluetooth
}

enum class JarvisTab(val title: String) {
    CORE("Core"),
    CHAT("Chat"),
    CONTROLS("Control"),
    SETTINGS("Settings")
}
