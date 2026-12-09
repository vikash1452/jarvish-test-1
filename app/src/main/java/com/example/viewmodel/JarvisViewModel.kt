package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiLiveEngine
import com.example.ai.GeminiLiveState
import com.example.ai.JarvisAiEngine
import com.example.ai.LiveToolRequest
import com.example.ai.MissingApiKeyException
import com.example.ai.PlannedJarvisAction
import com.example.automation.ActionResult
import com.example.automation.DeviceController
import com.example.automation.LocalCommandParser
import com.example.automation.SafetyGuardrails
import com.example.data.ActionLogEntity
import com.example.data.AssistantStatus
import com.example.data.ChatMessage
import com.example.data.ChatMessageEntity
import com.example.data.DeviceTelemetry
import com.example.data.JarvisDatabase
import com.example.data.JarvisPreferences
import com.example.data.JarvisSettings
import com.example.data.JarvisTab
import com.example.data.MessageSender
import com.example.data.PendingSafetyAction
import com.example.data.PermissionStatusSnapshot
import com.example.data.ScreenTargetNode
import com.example.data.VoiceLanguage
import com.example.data.toDomain
import com.example.service.AccessibilityTapResult
import com.example.service.GlobalNavAction
import com.example.service.JarvisAccessibilityService
import com.example.service.JarvisFloatingOrbService
import com.example.service.ScrollDirection
import com.example.voice.JarvisVoiceEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "JarvisViewModel"

data class JarvisUiState(
    val activeTab: JarvisTab = JarvisTab.CORE,
    val status: AssistantStatus = AssistantStatus.IDLE,
    val geminiLiveState: GeminiLiveState = GeminiLiveState.DISCONNECTED,
    val isGeminiLiveActive: Boolean = false,
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val lastSpokenReply: String = "System online. Tap GEMINI LIVE or the Arc Orb to talk directly in English, Hindi, or Hinglish.",
    val messages: List<ChatMessage> = emptyList(),
    val streamingReply: String? = null,
    val actionLogs: List<ActionLogEntity> = emptyList(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val permissions: PermissionStatusSnapshot = PermissionStatusSnapshot(),
    val settings: JarvisSettings = JarvisSettings(),
    val isFloatingOrbRunning: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val showNumbersActive: Boolean = false,
    val screenTargets: List<ScreenTargetNode> = emptyList(),
    val sandboxNumbersVisible: Boolean = false,
    val sandboxScrollOffset: Int = 0,
    val sandboxStatusNote: String = "Say \"Show numbers\" or tap Scan to number controls. Sensitive buttons trigger Safety Guardrails.",
    val pendingSafetyAction: PendingSafetyAction? = null,
    val desktopBridgeStatus: String? = null,
    val errorBanner: String? = null,
    val windowBrightnessOverride: Float? = null,
    val settingsLoaded: Boolean = false,
    val showSetupWizard: Boolean = false,
    val isVerifyingApiKey: Boolean = false,
    val apiKeyValidationMessage: String? = null,
    val launchSystemVoiceDialog: Boolean = false
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val dao = JarvisDatabase.getInstance(appContext).jarvisDao()
    private val preferences = JarvisPreferences(appContext)
    private val deviceController = DeviceController(appContext)
    private val aiEngine = JarvisAiEngine()

    private var pendingSafetyExecutor: (() -> Unit)? = null

    val sandboxItems: List<ScreenTargetNode> = listOf(
        ScreenTargetNode(index = 1, label = "Play Lo-Fi Focus Mix", isSensitive = false, isSandboxDemo = true),
        ScreenTargetNode(index = 2, label = "Open Camera Shutter", isSensitive = false, isSandboxDemo = true),
        ScreenTargetNode(index = 3, label = "Read Unread News", isSensitive = false, isSandboxDemo = true),
        ScreenTargetNode(index = 4, label = "Send Message to Mom", isSensitive = true, sensitiveReason = "COMMUNICATION / SEND", isSandboxDemo = true),
        ScreenTargetNode(index = 5, label = "Pay ₹499 via UPI", isSensitive = true, sensitiveReason = "FINANCIAL / PAYMENT", isSandboxDemo = true),
        ScreenTargetNode(index = 6, label = "Delete All Downloads", isSensitive = true, sensitiveReason = "DESTRUCTIVE ACTION", isSandboxDemo = true)
    )

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private val geminiLiveEngine = GeminiLiveEngine(
        onToolCall = { req ->
            executeLiveToolRequest(req)
        },
        onLiveTextUpdate = { liveText ->
            _uiState.update { it.copy(lastSpokenReply = liveText) }
        },
        onConversationTurnLogged = { userText, jarvisText, badge ->
            viewModelScope.launch {
                if (!userText.isNullOrBlank()) {
                    dao.insertMessage(
                        ChatMessageEntity(
                            sender = MessageSender.USER.name,
                            text = userText,
                            actionBadge = "LIVE MIC"
                        )
                    )
                }
                dao.insertMessage(
                    ChatMessageEntity(
                        sender = MessageSender.JARVIS.name,
                        text = jarvisText,
                        actionBadge = badge ?: "GEMINI LIVE"
                    )
                )
            }
        },
        onError = { errorMsg ->
            _uiState.update {
                it.copy(
                    errorBanner = errorMsg,
                    lastSpokenReply = errorMsg
                )
            }
        }
    )

    private val voiceEngine = JarvisVoiceEngine(
        context = appContext,
        onTranscriptReady = { text, fromWakeStandby ->
            handleVoiceTranscript(text, fromWakeStandby)
        },
        onListeningStateChanged = { isListening, isWakeStandby ->
            if (geminiLiveEngine.isRunning) return@JarvisVoiceEngine
            _uiState.update { state ->
                val nextStatus = when {
                    state.pendingSafetyAction != null -> AssistantStatus.AWAITING_SAFETY
                    isListening && isWakeStandby -> AssistantStatus.WAKE_STANDBY
                    isListening -> AssistantStatus.LISTENING
                    state.status == AssistantStatus.THINKING || state.status == AssistantStatus.SPEAKING -> state.status
                    else -> AssistantStatus.IDLE
                }
                state.copy(status = nextStatus)
            }
        },
        onVoiceError = { message ->
            _uiState.update { it.copy(errorBanner = message) }
        },
        onSpeakingStateChanged = { speaking ->
            if (geminiLiveEngine.isRunning) return@JarvisVoiceEngine
            _uiState.update { state ->
                val nextStatus = when {
                    state.pendingSafetyAction != null -> AssistantStatus.AWAITING_SAFETY
                    speaking -> AssistantStatus.SPEAKING
                    state.settings.wakeWordEnabled -> AssistantStatus.WAKE_STANDBY
                    else -> AssistantStatus.IDLE
                }
                state.copy(status = nextStatus)
            }
        }
    )

    init {
        refreshSystemState()
        observeFlows()
    }

    private fun observeFlows() {
        viewModelScope.launch {
            preferences.settingsFlow.collect { settings ->
                _uiState.update { state ->
                    val shouldAutoShowWizard = if (!state.settingsLoaded) {
                        !settings.hasCompletedOnboarding
                    } else {
                        state.showSetupWizard
                    }
                    state.copy(
                        settings = settings,
                        settingsLoaded = true,
                        showSetupWizard = shouldAutoShowWizard
                    )
                }
                voiceEngine.updateSettings(
                    language = settings.language,
                    rate = settings.speechRate,
                    pitch = settings.speechPitch,
                    wakeEnabled = settings.wakeWordEnabled
                )
            }
        }

        viewModelScope.launch {
            dao.observeMessages().collect { entities ->
                _uiState.update { it.copy(messages = entities.map { e -> e.toDomain() }) }
            }
        }

        viewModelScope.launch {
            dao.observeActionLogs().collect { logs ->
                _uiState.update { it.copy(actionLogs = logs) }
            }
        }

        viewModelScope.launch {
            voiceEngine.rmsLevel.collect { rms ->
                if (!geminiLiveEngine.isRunning) {
                    _uiState.update { it.copy(rmsLevel = rms) }
                }
            }
        }

        viewModelScope.launch {
            geminiLiveEngine.liveState.collect { liveState ->
                _uiState.update { state ->
                    val mappedStatus = when (liveState) {
                        GeminiLiveState.DISCONNECTED -> if (state.settings.wakeWordEnabled) AssistantStatus.WAKE_STANDBY else AssistantStatus.IDLE
                        GeminiLiveState.CONNECTING -> AssistantStatus.THINKING
                        GeminiLiveState.LISTENING -> AssistantStatus.LISTENING
                        GeminiLiveState.SPEAKING -> AssistantStatus.SPEAKING
                    }
                    state.copy(
                        geminiLiveState = liveState,
                        isGeminiLiveActive = liveState != GeminiLiveState.DISCONNECTED,
                        status = if (state.pendingSafetyAction != null) AssistantStatus.AWAITING_SAFETY else mappedStatus
                    )
                }
            }
        }

        viewModelScope.launch {
            geminiLiveEngine.liveRms.collect { rms ->
                if (geminiLiveEngine.isRunning) {
                    _uiState.update { it.copy(rmsLevel = rms) }
                }
            }
        }

        viewModelScope.launch {
            voiceEngine.partialTranscript.collect { partial ->
                _uiState.update { it.copy(partialTranscript = partial) }
            }
        }

        viewModelScope.launch {
            voiceEngine.needsSystemVoiceDialog.collect { needed ->
                _uiState.update { it.copy(launchSystemVoiceDialog = needed) }
            }
        }

        viewModelScope.launch {
            JarvisAccessibilityService.isConnected.collect { connected ->
                _uiState.update {
                    it.copy(
                        isAccessibilityConnected = connected,
                        permissions = it.permissions.copy(hasAccessibility = connected || deviceController.isAccessibilityServiceEnabled())
                    )
                }
            }
        }

        viewModelScope.launch {
            JarvisAccessibilityService.screenTargets.collect { targets ->
                _uiState.update { it.copy(screenTargets = targets) }
            }
        }

        viewModelScope.launch {
            JarvisAccessibilityService.showNumbersActive.collect { active ->
                _uiState.update { it.copy(showNumbersActive = active) }
            }
        }

        viewModelScope.launch {
            JarvisFloatingOrbService.isRunning.collect { running ->
                _uiState.update { it.copy(isFloatingOrbRunning = running) }
            }
        }
    }

    fun refreshSystemState() {
        val telemetry = deviceController.readTelemetry()
        val permissions = deviceController.readPermissionSnapshot()
        _uiState.update {
            it.copy(
                telemetry = telemetry,
                permissions = permissions,
                isAccessibilityConnected = permissions.hasAccessibility,
                isFloatingOrbRunning = JarvisFloatingOrbService.isRunning.value
            )
        }
    }

    fun selectTab(tab: JarvisTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == JarvisTab.CONTROLS || tab == JarvisTab.SETTINGS) {
            refreshSystemState()
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun toggleGeminiLive() {
        if (geminiLiveEngine.isRunning) {
            geminiLiveEngine.stopSession(silent = false)
            return
        }

        val apiKey = _uiState.value.settings.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            val msg = "Gemini Live se sidha baat karne ke liye pehle apni Gemini API Key save karein."
            _uiState.update {
                it.copy(
                    errorBanner = msg,
                    lastSpokenReply = msg
                )
            }
            voiceEngine.speak(msg, _uiState.value.settings.ttsEnabled)
            return
        }

        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        _uiState.update {
            it.copy(
                errorBanner = null,
                lastSpokenReply = "Connecting to Gemini Live two-way voice stream..."
            )
        }

        val targetsSummary = activeTargetsList()
            .take(12)
            .joinToString(", ") { "#${it.index}:${it.label}" }

        geminiLiveEngine.startSession(
            apiKey = apiKey,
            language = _uiState.value.settings.language,
            targetsSummary = targetsSummary
        )
    }

    fun toggleListening() {
        if (geminiLiveEngine.isRunning) {
            geminiLiveEngine.stopSession(silent = false)
            return
        }
        // When API key is present, tapping the main Orb launches Gemini Live direct conversation
        if (_uiState.value.settings.geminiApiKey.isNotBlank()) {
            toggleGeminiLive()
            return
        }
        toggleSingleCommandVoice()
    }

    fun toggleSingleCommandVoice() {
        if (geminiLiveEngine.isRunning) {
            geminiLiveEngine.stopSession(silent = true)
        }
        val current = _uiState.value.status
        if (current == AssistantStatus.LISTENING) {
            voiceEngine.stopListening()
        } else if (current == AssistantStatus.SPEAKING) {
            voiceEngine.stopSpeaking()
            voiceEngine.startListening(wakeStandby = false)
        } else {
            _uiState.update { it.copy(errorBanner = null) }
            voiceEngine.startListening(wakeStandby = false)
        }
    }

    fun startVoiceFromExternalTrigger() {
        if (_uiState.value.permissions.hasMicrophone) {
            toggleListening()
        } else {
            _uiState.update { it.copy(errorBanner = "Grant Microphone permission to speak to Jarvis.") }
        }
    }

    fun stopSpeaking() {
        if (geminiLiveEngine.isRunning) {
            geminiLiveEngine.stopSession(silent = false)
        } else {
            voiceEngine.stopSpeaking()
        }
    }

    fun speakText(text: String) {
        voiceEngine.speak(text, enabled = true)
    }

    private fun handleVoiceTranscript(transcript: String, fromWakeStandby: Boolean) {
        val pending = _uiState.value.pendingSafetyAction
        if (pending != null) {
            when {
                SafetyGuardrails.isVerbalConfirmation(transcript) -> {
                    confirmPendingSafetyAction()
                    return
                }
                SafetyGuardrails.isVerbalCancellation(transcript) -> {
                    cancelPendingSafetyAction()
                    return
                }
            }
        }

        if (fromWakeStandby) {
            val (detected, remainder) = JarvisVoiceEngine.extractWakeCommand(transcript)
            if (!detected) {
                if (_uiState.value.settings.wakeWordEnabled) {
                    voiceEngine.startListening(wakeStandby = true)
                }
                return
            }
            if (remainder.isBlank()) {
                val greeting = when (_uiState.value.settings.language) {
                    VoiceLanguage.HINDI -> "जी बताइए, मैं सुन रहा हूँ।"
                    VoiceLanguage.AUTO_HINGLISH -> "Ji, boliye. Main sun raha hoon."
                    VoiceLanguage.ENGLISH -> "Yes, I am listening."
                }
                _uiState.update { it.copy(lastSpokenReply = greeting) }
                voiceEngine.speak(greeting, _uiState.value.settings.ttsEnabled)
                voiceEngine.startListening(wakeStandby = false)
                return
            }
            submitCommand(remainder)
        } else {
            submitCommand(transcript)
        }
    }

    fun submitCommand(rawInput: String) {
        val input = rawInput.trim()
        if (input.isBlank()) return

        // Handle verbal confirmation/cancellation if a safety lock is currently active
        if (_uiState.value.pendingSafetyAction != null) {
            when {
                SafetyGuardrails.isVerbalConfirmation(input) -> {
                    confirmPendingSafetyAction()
                    return
                }
                SafetyGuardrails.isVerbalCancellation(input) -> {
                    cancelPendingSafetyAction()
                    return
                }
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(errorBanner = null, status = AssistantStatus.THINKING) }
            dao.insertMessage(
                ChatMessageEntity(
                    sender = MessageSender.USER.name,
                    text = input
                )
            )

            // 1. Fast local command matching for zero-latency phone & accessibility control
            val localPlan = LocalCommandParser.parseOrNull(input)
            if (localPlan != null) {
                executePlannedAction(input, localPlan)
                return@launch
            }

            if (geminiLiveEngine.isRunning) {
                geminiLiveEngine.sendTextTurnToLive(input)
                return@launch
            }

            // 2. Single-shot Gemini AI command + conversation engine using user's API key
            try {
                val targetsSummary = activeTargetsList()
                    .take(12)
                    .joinToString(", ") { "#${it.index}:${it.label}" }

                val currentSettings = _uiState.value.settings
                val history = _uiState.value.messages.dropLast(1)
                val plan = aiEngine.processUserTurn(
                    apiKey = currentSettings.geminiApiKey,
                    preferredModelId = currentSettings.geminiModelId,
                    utterance = input,
                    recentMessages = history,
                    language = currentSettings.language,
                    numberedTargetsSummary = targetsSummary
                )

                if (plan.intent == "CONVERSATION") {
                    val replyText = plan.reply.ifBlank { "I heard you, how can I help?" }
                    publishJarvisReply(
                        text = replyText,
                        badge = "GEMINI AI",
                        speak = true
                    )
                    dao.insertActionLog(
                        ActionLogEntity(
                            command = input,
                            actionType = "GEMINI_CHAT",
                            status = "SUCCESS"
                        )
                    )
                } else {
                    executePlannedAction(input, plan)
                }
            } catch (e: MissingApiKeyException) {
                Log.w(TAG, "Gemini API key missing")
                handleAiFailure(
                    e.message ?: "Gemini API key abhi save nahi hai. Upar ADD KEY par tap karke apni key daalein."
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                handleAiFailure("AI request timed out. Please check your internet connection and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini command processing failed", e)
                handleAiFailure(e.localizedMessage ?: "Failed to reach Gemini AI. Check your API key or internet.")
            }
        }
    }

    private suspend fun executePlannedAction(rawCommand: String, plan: PlannedJarvisAction) {
        val hindi = _uiState.value.settings.language == VoiceLanguage.HINDI ||
            LocalCommandParser.containsHindiCue(rawCommand.lowercase())
        val guardrailsOn = _uiState.value.settings.safetyGuardrailsEnabled

        val result: ActionResult = when (plan.intent) {
            "OPEN_APP" -> deviceController.openApp(plan.target)
            "FLASHLIGHT_ON" -> deviceController.toggleFlashlight(true)
            "FLASHLIGHT_OFF" -> deviceController.toggleFlashlight(false)
            "VOLUME_UP" -> deviceController.adjustMediaVolume(+15)
            "VOLUME_DOWN" -> deviceController.adjustMediaVolume(-15)
            "VOLUME_MUTE" -> deviceController.setMediaVolumePercent(0)
            "VOLUME_SET" -> {
                val pct = plan.value.filter { it.isDigit() }.toIntOrNull() ?: 50
                deviceController.setMediaVolumePercent(pct)
            }
            "BRIGHTNESS_SET" -> {
                val pct = plan.value.filter { it.isDigit() }.toIntOrNull() ?: 70
                deviceController.setBrightnessPercent(pct) { normalized ->
                    _uiState.update { it.copy(windowBrightnessOverride = normalized) }
                }
            }
            "SYSTEM_STATS", "BATTERY_STATUS", "STORAGE_STATUS" -> {
                val summary = deviceController.formatTelemetrySummary(hindi)
                ActionResult(true, summary, "TELEMETRY")
            }
            "TIME_DATE" -> {
                ActionResult(true, deviceController.currentTimeAndDateSummary(hindi), "CLOCK")
            }
            "SEARCH_WEB" -> deviceController.searchWeb(plan.target.ifBlank { rawCommand })
            "SEARCH_YOUTUBE" -> deviceController.searchYouTube(plan.target.ifBlank { rawCommand })
            "OPEN_SETTINGS" -> deviceController.openSystemSettings(plan.target.ifBlank { "main" })
            "SET_TIMER" -> {
                val secs = plan.value.filter { it.isDigit() }.toIntOrNull() ?: 60
                deviceController.setTimer(secs, plan.target)
            }
            "SET_ALARM" -> {
                val parts = plan.value.split(":")
                val hour = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                deviceController.setAlarm(hour, min, plan.target)
            }
            "DIAL_NUMBER" -> {
                val targetNum = plan.target.ifBlank { plan.value }
                if (guardrailsOn) {
                    requestSafetyConfirmation(
                        title = "Call Confirmation Required",
                        targetLabel = "Dial $targetNum",
                        riskCategory = "COMMUNICATION / CALL",
                        reason = "Jarvis never initiates phone calls automatically without your confirmation.",
                        actionKey = "DIAL:$targetNum",
                        onConfirm = {
                            val r = deviceController.dialNumber(targetNum)
                            viewModelScope.launch { publishJarvisReply(r.message, r.badge, true) }
                        }
                    )
                    return
                }
                deviceController.dialNumber(targetNum)
            }
            "DRAFT_WHATSAPP" -> {
                val msgBody = plan.value.ifBlank { plan.target }
                if (guardrailsOn) {
                    requestSafetyConfirmation(
                        title = "Message Draft Confirmation",
                        targetLabel = "WhatsApp: $msgBody",
                        riskCategory = "COMMUNICATION / SEND",
                        reason = "Confirm before opening WhatsApp with this drafted message.",
                        actionKey = "WHATSAPP:$msgBody",
                        onConfirm = {
                            val r = deviceController.draftWhatsApp(msgBody)
                            viewModelScope.launch { publishJarvisReply(r.message, r.badge, true) }
                        }
                    )
                    return
                }
                deviceController.draftWhatsApp(msgBody)
            }
            "DRAFT_SMS" -> {
                val msgBody = plan.value.ifBlank { rawCommand }
                deviceController.draftSms(plan.target, msgBody)
            }
            "SHOW_NUMBERS" -> handleShowNumbers(hindi)
            "HIDE_NUMBERS" -> handleHideNumbers(hindi)
            "TAP_NUMBER" -> {
                val num = plan.target.filter { it.isDigit() }.toIntOrNull() ?: -1
                handleTapNumber(num, hindi, bypassSafety = false) ?: return
            }
            "TAP_TEXT" -> {
                handleTapByText(plan.target, hindi, bypassSafety = false) ?: return
            }
            "SCROLL_DOWN" -> handleScroll(ScrollDirection.DOWN, hindi)
            "SCROLL_UP" -> handleScroll(ScrollDirection.UP, hindi)
            "SCROLL_LEFT" -> handleScroll(ScrollDirection.LEFT, hindi)
            "SCROLL_RIGHT" -> handleScroll(ScrollDirection.RIGHT, hindi)
            "GO_BACK" -> handleGlobalNav(GlobalNavAction.BACK, "Went back.")
            "GO_HOME" -> handleGlobalNav(GlobalNavAction.HOME, "Returned to Home screen.")
            "RECENTS" -> handleGlobalNav(GlobalNavAction.RECENTS, "Opened Recent apps.")
            "NOTIFICATIONS" -> handleGlobalNav(GlobalNavAction.NOTIFICATIONS, "Opened Notification shade.")
            "SCREENSHOT" -> handleGlobalNav(GlobalNavAction.SCREENSHOT, "Captured screenshot.")
            "READ_SCREEN" -> handleReadScreen()
            "DESKTOP_COMMAND" -> {
                val bridgeUrl = _uiState.value.settings.desktopBridgeUrl
                val (ok, msg) = aiEngine.sendDesktopCommand(bridgeUrl, plan.target.ifBlank { rawCommand })
                ActionResult(ok, msg, if (ok) "DESKTOP" else "BRIDGE ERR")
            }
            "LOCAL_GREETING" -> {
                ActionResult(true, plan.reply, "JARVIS")
            }
            else -> {
                val replyText = plan.reply.ifBlank { "Done." }
                publishJarvisReply(replyText, "GEMINI AI", speak = true)
                return
            }
        }

        refreshSystemState()
        val finalMessage = if (result.success && plan.reply.isNotBlank() && result.badge !in setOf("TELEMETRY", "CLOCK", "READ SCREEN")) {
            "${plan.reply} ${result.message}".trim()
        } else {
            result.message
        }

        publishJarvisReply(
            text = finalMessage,
            badge = result.badge,
            speak = true
        )
        dao.insertActionLog(
            ActionLogEntity(
                command = rawCommand,
                actionType = plan.intent,
                status = if (result.success) "EXECUTED" else "FAILED"
            )
        )
    }

    private fun handleShowNumbers(hindi: Boolean): ActionResult {
        val service = JarvisAccessibilityService.instance
        return if (service != null) {
            val targets = service.scanAndNumberInteractiveElements()
            val sensitiveCount = targets.count { it.isSensitive }
            val msg = if (targets.isNotEmpty()) {
                "Mapped ${targets.size} interactive screen elements ($sensitiveCount protected by Safety Guardrails). Say \"Tap 1\" to click."
            } else {
                _uiState.update { it.copy(sandboxNumbersVisible = true) }
                "Active window had no clickable nodes; enabled numbered overlays in the Control Sandbox."
            }
            ActionResult(true, msg, "NUMBERS: ${targets.size}")
        } else {
            _uiState.update {
                it.copy(
                    sandboxNumbersVisible = true,
                    sandboxStatusNote = "Numbers #1–#6 active in Sandbox! Say \"Tap 1\" (safe) or \"Tap 5\" (Safety Guardrail demo)."
                )
            }
            val msg = if (hindi) {
                "Sandbox controls par numbers #1 se #6 dikha diye hain. System-wide control ke liye Settings mein Accessibility on karein."
            } else {
                "Numbered overlays #1–#6 are active in the Control Sandbox. Enable Jarvis Accessibility in Settings for system-wide overlays over any app."
            }
            ActionResult(true, msg, "SANDBOX #1-#6")
        }
    }

    private fun handleHideNumbers(hindi: Boolean): ActionResult {
        JarvisAccessibilityService.instance?.hideNumbers()
        _uiState.update {
            it.copy(
                sandboxNumbersVisible = false,
                sandboxStatusNote = "Numbered overlays hidden."
            )
        }
        return ActionResult(
            true,
            if (hindi) "Screen numbers hata diye hain." else "Numbered overlays cleared.",
            "NUMBERS OFF"
        )
    }

    private suspend fun handleTapNumber(
        index: Int,
        hindi: Boolean,
        bypassSafety: Boolean
    ): ActionResult? {
        if (index <= 0) {
            return ActionResult(false, "Specify a valid target number, e.g., \"Tap 2\".", "TAP")
        }
        val service = JarvisAccessibilityService.instance
        if (service != null && _uiState.value.screenTargets.isNotEmpty()) {
            return when (
                val res = service.tapByIndex(
                    index = index,
                    safetyGuardrailsEnabled = _uiState.value.settings.safetyGuardrailsEnabled,
                    bypassSafety = bypassSafety
                )
            ) {
                is AccessibilityTapResult.Executed ->
                    ActionResult(true, "Tapped #${res.index}: ${res.targetLabel}.", "TAP #${res.index}")
                is AccessibilityTapResult.SafetyBlocked -> {
                    triggerNodeSafetyGuardrail(res.target, res.assessment.riskCategory, res.assessment.reason) {
                        viewModelScope.launch {
                            val confirmed = handleTapNumber(index, hindi, bypassSafety = true)
                            if (confirmed != null) {
                                publishJarvisReply(confirmed.message, confirmed.badge, true)
                            }
                        }
                    }
                    null
                }
                is AccessibilityTapResult.NotFound -> ActionResult(false, res.reason, "NOT FOUND")
            }
        }

        // Fall back to interactive Sandbox targets so users can immediately experience Number Tap + Safety Guardrails
        val sandboxTarget = sandboxItems.firstOrNull { it.index == index }
            ?: return ActionResult(false, "Target #$index not found. Say \"Show numbers\" first.", "NOT FOUND")

        val assessment = SafetyGuardrails.assess(sandboxTarget.label)
        if (_uiState.value.settings.safetyGuardrailsEnabled && !bypassSafety && assessment.isSensitive) {
            triggerNodeSafetyGuardrail(sandboxTarget, assessment.riskCategory, assessment.reason) {
                viewModelScope.launch {
                    val confirmed = handleTapNumber(index, hindi, bypassSafety = true)
                    if (confirmed != null) {
                        publishJarvisReply(confirmed.message, confirmed.badge, true)
                    }
                }
            }
            return null
        }

        _uiState.update {
            it.copy(
                sandboxNumbersVisible = true,
                sandboxStatusNote = "Executed voice tap on #$index: \"${sandboxTarget.label}\""
            )
        }
        return ActionResult(
            true,
            if (hindi) "Number #$index (${sandboxTarget.label}) tap kar diya." else "Tapped #$index: ${sandboxTarget.label}.",
            "TAP #$index"
        )
    }

    private suspend fun handleTapByText(
        query: String,
        hindi: Boolean,
        bypassSafety: Boolean
    ): ActionResult? {
        val service = JarvisAccessibilityService.instance
        if (service != null) {
            return when (
                val res = service.tapByLabel(
                    query = query,
                    safetyGuardrailsEnabled = _uiState.value.settings.safetyGuardrailsEnabled,
                    bypassSafety = bypassSafety
                )
            ) {
                is AccessibilityTapResult.Executed ->
                    ActionResult(true, "Tapped \"${res.targetLabel}\".", "TAP")
                is AccessibilityTapResult.SafetyBlocked -> {
                    triggerNodeSafetyGuardrail(res.target, res.assessment.riskCategory, res.assessment.reason) {
                        viewModelScope.launch {
                            val confirmed = handleTapByText(query, hindi, bypassSafety = true)
                            if (confirmed != null) {
                                publishJarvisReply(confirmed.message, confirmed.badge, true)
                            }
                        }
                    }
                    null
                }
                is AccessibilityTapResult.NotFound -> ActionResult(false, res.reason, "NOT FOUND")
            }
        }
        val match = sandboxItems.firstOrNull { it.label.lowercase().contains(query.lowercase()) }
        return if (match != null) {
            handleTapNumber(match.index, hindi, bypassSafety)
        } else {
            ActionResult(
                false,
                "Enable Jarvis Accessibility Service in Settings to tap \"$query\" across other apps.",
                "ACCESSIBILITY"
            )
        }
    }

    private fun handleScroll(direction: ScrollDirection, hindi: Boolean): ActionResult {
        val service = JarvisAccessibilityService.instance
        return if (service != null) {
            val ok = service.performScroll(direction)
            ActionResult(
                ok,
                if (ok) "Scrolled ${direction.name.lowercase()}." else "Scroll gesture could not be dispatched.",
                "SCROLL ${direction.name}"
            )
        } else {
            val delta = when (direction) {
                ScrollDirection.DOWN -> 1
                ScrollDirection.UP -> -1
                else -> 0
            }
            _uiState.update {
                it.copy(
                    sandboxScrollOffset = (it.sandboxScrollOffset + delta).coerceIn(0, 5),
                    sandboxStatusNote = "Sandbox scrolled ${direction.name.lowercase()}. Enable Accessibility for system-wide scrolling."
                )
            }
            ActionResult(
                true,
                if (hindi) "Sandbox ${direction.name.lowercase()} scroll kiya. System-wide scroll ke liye Accessibility enable karein."
                else "Scrolled ${direction.name.lowercase()} in sandbox. Enable Accessibility in Settings for system-wide scrolling.",
                "SCROLL ${direction.name}"
            )
        }
    }

    private fun handleGlobalNav(action: GlobalNavAction, successMessage: String): ActionResult {
        val service = JarvisAccessibilityService.instance
            ?: return ActionResult(
                false,
                "Enable Jarvis Accessibility Service in Settings to perform ${action.name.lowercase()} navigation.",
                "ACCESSIBILITY"
            )
        val ok = service.performGlobalNavigation(action)
        return ActionResult(ok, if (ok) successMessage else "System could not execute ${action.name.lowercase()}.", action.name)
    }

    private fun handleReadScreen(): ActionResult {
        val service = JarvisAccessibilityService.instance
        return if (service != null) {
            ActionResult(true, service.readVisibleScreenText(), "READ SCREEN")
        } else {
            val summary = sandboxItems.joinToString(", ") { "#${it.index} ${it.label}" }
            ActionResult(
                true,
                "Sandbox screen items: $summary. Enable Accessibility Service to read any other app screen.",
                "READ SCREEN"
            )
        }
    }

    private suspend fun triggerNodeSafetyGuardrail(
        node: ScreenTargetNode,
        riskCategory: String,
        reason: String,
        onConfirm: () -> Unit
    ) {
        requestSafetyConfirmation(
            title = "Safety Guardrail Activated",
            targetLabel = "#${node.index} ${node.label}",
            riskCategory = riskCategory,
            reason = reason,
            actionKey = "TAP:${node.index}:${node.label}",
            onConfirm = onConfirm
        )
    }

    private suspend fun requestSafetyConfirmation(
        title: String,
        targetLabel: String,
        riskCategory: String,
        reason: String,
        actionKey: String,
        onConfirm: () -> Unit
    ) {
        val spoken = "Safety alert! \"$targetLabel\" is a $riskCategory action. Say Confirm to proceed, or Cancel to abort."
        pendingSafetyExecutor = onConfirm
        val pending = PendingSafetyAction(
            title = title,
            targetLabel = targetLabel,
            riskCategory = riskCategory,
            reason = reason,
            spokenPrompt = spoken,
            actionKey = actionKey
        )
        _uiState.update {
            it.copy(
                pendingSafetyAction = pending,
                status = AssistantStatus.AWAITING_SAFETY,
                lastSpokenReply = spoken
            )
        }
        dao.insertMessage(
            ChatMessageEntity(
                sender = MessageSender.JARVIS.name,
                text = spoken,
                actionBadge = "SAFETY HOLD",
                isSafetyAlert = true
            )
        )
        dao.insertActionLog(
            ActionLogEntity(
                command = targetLabel,
                actionType = riskCategory,
                status = "BLOCKED_FOR_CONFIRMATION"
            )
        )
        voiceEngine.speak(spoken, _uiState.value.settings.ttsEnabled)
    }

    fun confirmPendingSafetyAction() {
        val pending = _uiState.value.pendingSafetyAction ?: return
        val executor = pendingSafetyExecutor
        pendingSafetyExecutor = null
        _uiState.update {
            it.copy(
                pendingSafetyAction = null,
                status = AssistantStatus.IDLE
            )
        }
        viewModelScope.launch {
            dao.insertActionLog(
                ActionLogEntity(
                    command = pending.targetLabel,
                    actionType = pending.riskCategory,
                    status = "USER_CONFIRMED"
                )
            )
        }
        executor?.invoke()
    }

    fun cancelPendingSafetyAction() {
        val pending = _uiState.value.pendingSafetyAction ?: return
        pendingSafetyExecutor = null
        _uiState.update {
            it.copy(
                pendingSafetyAction = null,
                status = AssistantStatus.IDLE
            )
        }
        viewModelScope.launch {
            dao.insertActionLog(
                ActionLogEntity(
                    command = pending.targetLabel,
                    actionType = pending.riskCategory,
                    status = "USER_CANCELLED"
                )
            )
            publishJarvisReply(
                text = "Cancelled \"${pending.targetLabel}\". Safety guardrail protected your action.",
                badge = "CANCELLED",
                speak = true
            )
        }
    }

    fun triggerSandboxItem(target: ScreenTargetNode) {
        viewModelScope.launch {
            handleTapNumber(target.index, hindi = false, bypassSafety = false)?.let { res ->
                publishJarvisReply(res.message, res.badge, speak = true)
            }
        }
    }

    fun toggleSandboxNumbers() {
        val next = !_uiState.value.sandboxNumbersVisible
        if (next) {
            submitCommand("Show numbers")
        } else {
            submitCommand("Hide numbers")
        }
    }

    // Direct hardware control triggers from Control tab
    fun toggleFlashlightDirect() {
        viewModelScope.launch {
            val res = deviceController.toggleFlashlight()
            refreshSystemState()
            publishJarvisReply(res.message, res.badge, speak = false)
        }
    }

    fun setVolumeDirect(percent: Int) {
        deviceController.setMediaVolumePercent(percent)
        refreshSystemState()
    }

    fun setBrightnessDirect(percent: Int) {
        deviceController.setBrightnessPercent(percent) { normalized ->
            _uiState.update { it.copy(windowBrightnessOverride = normalized) }
        }
        refreshSystemState()
    }

    // Settings updates
    fun setLanguage(language: VoiceLanguage) {
        viewModelScope.launch { preferences.setLanguage(language) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setWakeWordEnabled(enabled)
            if (enabled) {
                if (_uiState.value.permissions.hasMicrophone) {
                    voiceEngine.startListening(wakeStandby = true)
                } else {
                    _uiState.update {
                        it.copy(errorBanner = "Grant Microphone permission first to enable \"Hey Jarvis\" wake standby.")
                    }
                }
            } else {
                voiceEngine.stopListening()
            }
        }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setTtsEnabled(enabled)
            if (!enabled) voiceEngine.stopSpeaking()
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { preferences.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { preferences.setSpeechPitch(pitch) }
    }

    fun setSafetyGuardrailsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setSafetyGuardrailsEnabled(enabled) }
    }

    fun toggleFloatingOrb(enable: Boolean) {
        viewModelScope.launch {
            if (enable) {
                if (!deviceController.readPermissionSnapshot().hasOverlay) {
                    deviceController.openSystemSettings("overlay")
                    _uiState.update {
                        it.copy(errorBanner = "Allow 'Display over other apps' for Jarvis, then toggle Floating Orb again.")
                    }
                    return@launch
                }
                JarvisFloatingOrbService.start(appContext)
                preferences.setFloatingOrbEnabled(true)
            } else {
                JarvisFloatingOrbService.stop(appContext)
                preferences.setFloatingOrbEnabled(false)
            }
            refreshSystemState()
        }
    }

    fun updateDesktopBridgeUrl(url: String) {
        viewModelScope.launch { preferences.setDesktopBridgeUrl(url) }
    }

    fun testDesktopBridge() {
        val url = _uiState.value.settings.desktopBridgeUrl
        viewModelScope.launch {
            _uiState.update { it.copy(desktopBridgeStatus = "Pinging desktop bridge...") }
            val (_, msg) = aiEngine.pingDesktopBridge(url)
            _uiState.update { it.copy(desktopBridgeStatus = msg) }
        }
    }

    fun openSystemPermissionScreen(section: String) {
        deviceController.openSystemSettings(section)
    }

    fun verifyAndSaveGeminiKey(apiKey: String, modelId: String) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelId.ifBlank { "gemini-2.5-flash" }
        viewModelScope.launch {
            // Always save the typed key immediately so the user never loses it
            if (cleanKey.isNotBlank()) {
                preferences.setGeminiApiKey(cleanKey)
                preferences.setGeminiModelId(cleanModel)
            }
            _uiState.update { it.copy(isVerifyingApiKey = true, apiKeyValidationMessage = null) }
            val (_, msg) = aiEngine.validateApiKey(cleanKey)
            _uiState.update {
                it.copy(
                    isVerifyingApiKey = false,
                    apiKeyValidationMessage = msg
                )
            }
        }
    }

    fun saveGeminiKeyDirectly(apiKey: String, modelId: String) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelId.ifBlank { "gemini-2.5-flash" }
        viewModelScope.launch {
            preferences.setGeminiApiKey(cleanKey)
            preferences.setGeminiModelId(cleanModel)
            _uiState.update {
                it.copy(
                    apiKeyValidationMessage = if (cleanKey.isBlank()) "API key cleared." else "API key saved locally on device."
                )
            }
        }
    }

    fun completeOnboarding(pendingKey: String = "", pendingModel: String = "gemini-2.5-flash") {
        viewModelScope.launch {
            val cleanKey = pendingKey.trim()
            if (cleanKey.isNotBlank()) {
                preferences.setGeminiApiKey(cleanKey)
                preferences.setGeminiModelId(pendingModel.ifBlank { "gemini-2.5-flash" })
            }
            preferences.setOnboardingCompleted(true)
            _uiState.update { it.copy(showSetupWizard = false) }
        }
    }

    fun buildSystemVoiceIntent() = voiceEngine.buildSystemVoiceRecognizerIntent()

    fun consumeSystemVoiceDialogRequest() {
        voiceEngine.clearSystemVoiceDialogRequest()
        _uiState.update { it.copy(launchSystemVoiceDialog = false) }
    }

    fun onSystemVoiceDialogResult(spokenText: String) {
        if (spokenText.isNotBlank()) {
            submitCommand(spokenText)
        }
    }

    fun openSetupWizard() {
        refreshSystemState()
        _uiState.update { it.copy(showSetupWizard = true, apiKeyValidationMessage = null) }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            dao.clearMessages()
            dao.clearActionLogs()
            _uiState.update {
                it.copy(lastSpokenReply = "Conversation and audit logs cleared. Ready for your command.")
            }
        }
    }

    private fun activeTargetsList(): List<ScreenTargetNode> =
        if (_uiState.value.screenTargets.isNotEmpty()) _uiState.value.screenTargets else sandboxItems

    private suspend fun executeLiveToolRequest(req: LiveToolRequest): String {
        val hindi = _uiState.value.settings.language == VoiceLanguage.HINDI
        val result: ActionResult = when (req.intent) {
            "OPEN_APP" -> deviceController.openApp(req.target)
            "FLASHLIGHT_ON" -> deviceController.toggleFlashlight(true)
            "FLASHLIGHT_OFF" -> deviceController.toggleFlashlight(false)
            "VOLUME_UP" -> deviceController.adjustMediaVolume(+15)
            "VOLUME_DOWN" -> deviceController.adjustMediaVolume(-15)
            "VOLUME_MUTE" -> deviceController.setMediaVolumePercent(0)
            "VOLUME_SET" -> {
                val pct = req.value.filter { it.isDigit() }.toIntOrNull() ?: 50
                deviceController.setMediaVolumePercent(pct)
            }
            "BRIGHTNESS_SET" -> {
                val pct = req.value.filter { it.isDigit() }.toIntOrNull() ?: 70
                deviceController.setBrightnessPercent(pct) { normalized ->
                    _uiState.update { it.copy(windowBrightnessOverride = normalized) }
                }
            }
            "SYSTEM_STATS", "BATTERY_STATUS", "STORAGE_STATUS" -> {
                ActionResult(true, deviceController.formatTelemetrySummary(hindi), "TELEMETRY")
            }
            "TIME_DATE" -> {
                ActionResult(true, deviceController.currentTimeAndDateSummary(hindi), "CLOCK")
            }
            "SEARCH_WEB" -> deviceController.searchWeb(req.target)
            "SEARCH_YOUTUBE" -> deviceController.searchYouTube(req.target)
            "OPEN_SETTINGS" -> deviceController.openSystemSettings(req.target.ifBlank { "main" })
            "SET_TIMER" -> {
                val secs = req.value.filter { it.isDigit() }.toIntOrNull() ?: 60
                deviceController.setTimer(secs, req.target)
            }
            "SET_ALARM" -> {
                val parts = req.value.split(":")
                val hour = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
                deviceController.setAlarm(hour, min, req.target)
            }
            "SHOW_NUMBERS" -> handleShowNumbers(hindi)
            "HIDE_NUMBERS" -> handleHideNumbers(hindi)
            "TAP_NUMBER" -> {
                val num = req.target.filter { it.isDigit() }.toIntOrNull()
                    ?: req.value.filter { it.isDigit() }.toIntOrNull()
                    ?: -1
                handleTapNumber(num, hindi, bypassSafety = false)
                    ?: ActionResult(true, "Safety confirmation requested on screen for target #$num.", "SAFETY HOLD")
            }
            "TAP_TEXT" -> {
                handleTapByText(req.target, hindi, bypassSafety = false)
                    ?: ActionResult(true, "Safety confirmation requested on screen for ${req.target}.", "SAFETY HOLD")
            }
            "SCROLL_DOWN" -> handleScroll(ScrollDirection.DOWN, hindi)
            "SCROLL_UP" -> handleScroll(ScrollDirection.UP, hindi)
            "GO_BACK" -> handleGlobalNav(GlobalNavAction.BACK, "Went back.")
            "GO_HOME" -> handleGlobalNav(GlobalNavAction.HOME, "Returned to Home screen.")
            "RECENTS" -> handleGlobalNav(GlobalNavAction.RECENTS, "Opened Recent apps.")
            "NOTIFICATIONS" -> handleGlobalNav(GlobalNavAction.NOTIFICATIONS, "Opened Notification shade.")
            "SCREENSHOT" -> handleGlobalNav(GlobalNavAction.SCREENSHOT, "Captured screenshot.")
            "READ_SCREEN" -> handleReadScreen()
            else -> ActionResult(true, "Executed ${req.intent}", "LIVE TOOL")
        }

        refreshSystemState()
        _uiState.update { it.copy(lastSpokenReply = result.message) }
        dao.insertActionLog(
            ActionLogEntity(
                command = "LIVE: ${req.intent} ${req.target}".trim(),
                actionType = req.intent,
                status = if (result.success) "EXECUTED" else "FAILED"
            )
        )
        return result.message
    }

    private suspend fun publishJarvisReply(text: String, badge: String?, speak: Boolean) {
        _uiState.update {
            it.copy(
                lastSpokenReply = text,
                status = if (speak && it.settings.ttsEnabled && !geminiLiveEngine.isRunning) {
                    AssistantStatus.SPEAKING
                } else {
                    it.status
                }
            )
        }
        dao.insertMessage(
            ChatMessageEntity(
                sender = MessageSender.JARVIS.name,
                text = text,
                actionBadge = badge
            )
        )
        if (speak && !geminiLiveEngine.isRunning) {
            voiceEngine.speak(text, _uiState.value.settings.ttsEnabled)
        }
    }

    private suspend fun handleAiFailure(message: String) {
        _uiState.update {
            it.copy(
                status = AssistantStatus.IDLE,
                errorBanner = message,
                lastSpokenReply = message
            )
        }
        dao.insertMessage(
            ChatMessageEntity(
                sender = MessageSender.SYSTEM.name,
                text = "AI Notice: $message",
                actionBadge = "NOTICE"
            )
        )
        if (!geminiLiveEngine.isRunning) {
            voiceEngine.speak(message, _uiState.value.settings.ttsEnabled)
        }
    }

    override fun onCleared() {
        geminiLiveEngine.stopSession(silent = true)
        voiceEngine.release()
        super.onCleared()
    }
}
