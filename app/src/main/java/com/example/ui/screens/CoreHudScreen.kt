package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AssistantStatus
import com.example.data.VoiceLanguage
import com.example.ui.components.HudGlassCard
import com.example.ui.components.JarvisArcOrb
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.viewmodel.JarvisUiState

private data class QuickChipCommand(
    val label: String,
    val command: String,
    val isSafetyDemo: Boolean = false
)

@Composable
fun CoreHudScreen(
    state: JarvisUiState,
    onVoiceOrbClick: () -> Unit,
    onToggleGeminiLive: () -> Unit,
    onSingleCommandMic: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onCycleLanguage: () -> Unit,
    onToggleTts: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleTorch: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onToggleFloatingOrb: () -> Unit,
    onOpenApiSetup: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var typedCommand by rememberSaveable { mutableStateOf("") }

    val quickCommands = when (state.settings.language) {
        VoiceLanguage.HINDI -> listOf(
            QuickChipCommand("YouTube खोलो", "YouTube kholo"),
            QuickChipCommand("नंबर दिखाओ", "Number dikhao"),
            QuickChipCommand("बैटरी और स्टोरेज", "Battery aur storage kitni hai"),
            QuickChipCommand("फ्लैशलाइट चालू करो", "Flashlight on karo"),
            QuickChipCommand("Tap 5 (Safety Lock)", "Tap 5", isSafetyDemo = true),
            QuickChipCommand("समय बताओ", "Time kya hua hai")
        )
        VoiceLanguage.ENGLISH -> listOf(
            QuickChipCommand("Open YouTube", "Open YouTube"),
            QuickChipCommand("Show numbers", "Show numbers"),
            QuickChipCommand("Tap 5 (Safety Lock)", "Tap 5", isSafetyDemo = true),
            QuickChipCommand("Battery & Storage", "Check battery and storage"),
            QuickChipCommand("Flashlight ON", "Turn on flashlight"),
            QuickChipCommand("Scroll down", "Scroll down")
        )
        VoiceLanguage.AUTO_HINGLISH -> listOf(
            QuickChipCommand("YouTube kholo", "YouTube kholo"),
            QuickChipCommand("Show numbers", "Show numbers"),
            QuickChipCommand("Tap 5 (Safety Demo)", "Tap 5", isSafetyDemo = true),
            QuickChipCommand("Battery kitni hai?", "Battery aur storage status batao"),
            QuickChipCommand("Flashlight ON", "Flashlight on karo"),
            QuickChipCommand("Volume badhao", "Volume badhao")
        )
    }

    val statusColor = when (state.status) {
        AssistantStatus.LISTENING -> CyanPrimary
        AssistantStatus.SPEAKING -> EmeraldActive
        AssistantStatus.THINKING -> CobaltSecondary
        AssistantStatus.AWAITING_SAFETY -> AmberWarning
        AssistantStatus.WAKE_STANDBY -> CyanPrimary
        AssistantStatus.IDLE -> HudTextSecondary
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ObsidianDeep,
                        Color(0xFF08192B),
                        ObsidianDeep
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // HUD Header Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "J.A.R.V.I.S",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CyanPrimary
                        )
                        Text(
                            text = "HANDS-FREE AI VOICE CORE",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudTextMuted
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasKey = state.settings.geminiApiKey.isNotBlank()
                        StatusPill(
                            label = if (hasKey) "KEY OK" else "ADD KEY",
                            accentColor = if (hasKey) EmeraldActive else AmberWarning,
                            icon = Icons.Filled.Key,
                            onClick = onOpenApiSetup,
                            testTagValue = "hud_api_key_pill"
                        )
                        StatusPill(
                            label = state.settings.language.shortCode,
                            accentColor = CobaltSecondary,
                            onClick = onCycleLanguage,
                            testTagValue = "language_cycle_pill"
                        )
                        Surface(
                            shape = CircleShape,
                            color = ObsidianSurfaceElevated,
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier.size(44.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (state.status == AssistantStatus.SPEAKING) onStopSpeaking()
                                    else onToggleTts()
                                },
                                modifier = Modifier.testTag("tts_mute_toggle")
                            ) {
                                Icon(
                                    imageVector = when {
                                        state.status == AssistantStatus.SPEAKING -> Icons.Filled.StopCircle
                                        state.settings.ttsEnabled -> Icons.AutoMirrored.Filled.VolumeUp
                                        else -> Icons.AutoMirrored.Filled.VolumeOff
                                    },
                                    contentDescription = if (state.settings.ttsEnabled) "Voice replies enabled" else "Voice replies muted",
                                    tint = if (state.settings.ttsEnabled) CyanPrimary else HudTextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Error Banner (surfaced transparently, never hidden)
                AnimatedVisibility(visible = !state.errorBanner.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CrimsonContainer,
                        border = BorderStroke(1.dp, CrimsonDanger.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = state.errorBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissError,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss error",
                                    tint = CrimsonDanger,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Telemetry & Service Pills Strip
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        StatusPill(
                            label = if (state.isGeminiLiveActive) state.geminiLiveState.badgeLabel else "GEMINI LIVE",
                            accentColor = if (state.isGeminiLiveActive) EmeraldActive else CyanPrimary,
                            icon = Icons.Filled.Mic,
                            onClick = onToggleGeminiLive,
                            testTagValue = "hud_gemini_live_pill"
                        )
                    }
                    item {
                        StatusPill(
                            label = "${state.telemetry.batteryPercent}%",
                            accentColor = if (state.telemetry.isCharging) EmeraldActive else CobaltSecondary,
                            icon = if (state.telemetry.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd
                        )
                    }
                    item {
                        StatusPill(
                            label = if (state.telemetry.isTorchOn) "TORCH ON" else "TORCH",
                            accentColor = if (state.telemetry.isTorchOn) AmberWarning else HudTextSecondary,
                            icon = if (state.telemetry.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                            onClick = onToggleTorch,
                            testTagValue = "hud_torch_pill"
                        )
                    }
                    item {
                        StatusPill(
                            label = if (state.settings.wakeWordEnabled) "HEY JARVIS: ON" else "WAKE WORD",
                            accentColor = if (state.settings.wakeWordEnabled) EmeraldActive else HudTextSecondary,
                            icon = Icons.Filled.Hearing,
                            onClick = onToggleWakeWord,
                            testTagValue = "hud_wake_pill"
                        )
                    }
                    item {
                        StatusPill(
                            label = if (state.isFloatingOrbRunning) "ORB: LIVE" else "FLOATING ORB",
                            accentColor = if (state.isFloatingOrbRunning) CyanPrimary else HudTextSecondary,
                            icon = Icons.Filled.Layers,
                            onClick = onToggleFloatingOrb,
                            testTagValue = "hud_orb_pill"
                        )
                    }
                    item {
                        StatusPill(
                            label = if (state.settings.safetyGuardrailsEnabled) "SAFETY ON" else "SAFETY OFF",
                            accentColor = if (state.settings.safetyGuardrailsEnabled) EmeraldActive else AmberWarning,
                            icon = Icons.Filled.Shield
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Central Arc-Reactor Voice Orb
                JarvisArcOrb(
                    status = state.status,
                    rmsLevel = state.rmsLevel,
                    onClick = onVoiceOrbClick,
                    orbSize = 212.dp
                )

                // Live Assistant Status & Transcript
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = if (state.isGeminiLiveActive) state.geminiLiveState.badgeLabel else state.status.label,
                        accentColor = if (state.isGeminiLiveActive) EmeraldActive else statusColor
                    )

                    // Prominent GEMINI LIVE (Sidha Baat) Two-Way Voice Call Button + Single Mic Button
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = if (state.isGeminiLiveActive) CrimsonDanger.copy(alpha = 0.22f) else CyanPrimary.copy(alpha = 0.18f),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = if (state.isGeminiLiveActive) CrimsonDanger else CyanPrimary
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onToggleGeminiLive() }
                                .testTag("gemini_live_direct_call_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.isGeminiLiveActive) Icons.Filled.StopCircle else Icons.Filled.Mic,
                                    contentDescription = if (state.isGeminiLiveActive) "Stop Gemini Live" else "Start Gemini Live",
                                    tint = if (state.isGeminiLiveActive) CrimsonDanger else CyanPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (state.isGeminiLiveActive) "END GEMINI LIVE CALL" else "GEMINI LIVE (SIDHA BAAT)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (state.isGeminiLiveActive) CrimsonDanger else CyanPrimary
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = ObsidianSurfaceElevated,
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onSingleCommandMic() }
                                .testTag("single_command_mic_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Mic,
                                    contentDescription = "Single command voice",
                                    tint = HudTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "1-TAP MIC",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HudTextSecondary
                                )
                            }
                        }
                    }

                    val liveSubtext = when {
                        state.isGeminiLiveActive -> "Gemini Live 2-Way Call Active — bina button dabaye sidha lagatar baat karein!"
                        state.partialTranscript.isNotBlank() -> "\"${state.partialTranscript}\""
                        state.status == AssistantStatus.LISTENING -> "Speak now in English, Hindi, or Hinglish..."
                        state.status == AssistantStatus.WAKE_STANDBY -> "Say \"Hey Jarvis\" followed by any command"
                        else -> state.settings.language.hintText
                    }
                    Text(
                        text = liveSubtext,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.isGeminiLiveActive) EmeraldActive else if (state.partialTranscript.isNotBlank()) CyanPrimary else HudTextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                // Latest JARVIS Output Card
                HudGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (state.streamingReply != null) CyanPrimary else ObsidianBorder
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.streamingReply != null) "STREAMING GEMINI RESPONSE" else "JARVIS OUTPUT",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPrimary
                        )
                        if (state.showNumbersActive || state.sandboxNumbersVisible) {
                            Text(
                                text = "NUMBERS ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldActive
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = state.streamingReply ?: state.lastSpokenReply,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Quick Multilingual Voice Command Chips
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "QUICK COMMANDS (TAP TO RUN)",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextMuted
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(quickCommands) { chip ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (chip.isSafetyDemo) AmberWarning.copy(alpha = 0.14f) else ObsidianSurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (chip.isSafetyDemo) AmberWarning.copy(alpha = 0.6f) else ObsidianBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSubmitCommand(chip.command) }
                                    .testTag("quick_cmd_${chip.label.lowercase().replace(Regex("[^a-z0-9]+"), "_")}")
                            ) {
                                Text(
                                    text = chip.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (chip.isSafetyDemo) AmberWarning else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Command Composer Bar
            Surface(
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = typedCommand,
                        onValueChange = { typedCommand = it },
                        placeholder = {
                            Text(
                                text = "Ask Jarvis or command phone...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HudTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedContainerColor = ObsidianDeep,
                            unfocusedContainerColor = ObsidianDeep,
                            cursorColor = CyanPrimary
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (typedCommand.isNotBlank()) {
                                    onSubmitCommand(typedCommand)
                                    typedCommand = ""
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hud_command_input")
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (typedCommand.isNotBlank()) CyanPrimary else CyanContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (typedCommand.isNotBlank()) {
                                    onSubmitCommand(typedCommand)
                                    typedCommand = ""
                                } else {
                                    onVoiceOrbClick()
                                }
                            },
                            modifier = Modifier.testTag("hud_send_or_mic_button")
                        ) {
                            Icon(
                                imageVector = if (typedCommand.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Filled.Mic,
                                contentDescription = if (typedCommand.isNotBlank()) "Send command" else "Start voice command",
                                tint = if (typedCommand.isNotBlank()) ObsidianDeep else CyanPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}
