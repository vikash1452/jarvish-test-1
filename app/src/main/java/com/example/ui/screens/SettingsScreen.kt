package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.VoiceLanguage
import com.example.ui.components.HudGlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.viewmodel.JarvisUiState

@Composable
fun SettingsScreen(
    state: JarvisUiState,
    onRequestMicPermission: () -> Unit,
    onRequestAllRuntimePermissions: () -> Unit,
    onOpenSystemPermission: (String) -> Unit,
    onOpenSetupWizard: () -> Unit,
    onSelectLanguage: (VoiceLanguage) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onToggleSafetyGuardrails: (Boolean) -> Unit,
    onToggleFloatingOrb: (Boolean) -> Unit,
    onSaveDesktopBridgeUrl: (String) -> Unit,
    onTestDesktopBridge: () -> Unit,
    modifier: Modifier = Modifier
) {
    var bridgeUrlInput by rememberSaveable(state.settings.desktopBridgeUrl) {
        mutableStateOf(state.settings.desktopBridgeUrl)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianDeep),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            // Header
            item {
                Column {
                    Text(
                        text = "JARVIS SETTINGS",
                        style = MaterialTheme.typography.headlineSmall,
                        color = CyanPrimary
                    )
                    Text(
                        text = "Permissions, voice languages, floating orb, guardrails & desktop sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudTextSecondary
                    )
                }
            }

            // Gemini API Key & Setup Wizard Card
            item {
                val hasKey = state.settings.geminiApiKey.isNotBlank()
                HudGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = (if (hasKey) EmeraldActive else AmberWarning).copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = if (hasKey) EmeraldActive else AmberWarning
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (hasKey) "Gemini API Key Active" else "Gemini API Key Required",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (hasKey) {
                                        "Model: ${state.settings.geminiModelId} · Direct API Key"
                                    } else {
                                        "Add your Google AI Studio key for Gemini AI replies"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HudTextSecondary
                                )
                            }
                        }
                        StatusPill(
                            label = if (hasKey) "KEY SET" else "NO KEY",
                            accentColor = if (hasKey) EmeraldActive else AmberWarning,
                            icon = if (hasKey) Icons.Filled.CheckCircle else Icons.Filled.AutoAwesome
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onOpenSetupWizard,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanContainer,
                            contentColor = CyanPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_api_setup_wizard_button")
                    ) {
                        Text(if (hasKey) "Change Gemini API Key & Startup Setup" else "Enter Gemini API Key & Setup Permissions")
                    }
                }
            }

            // Permissions & System Services Setup Hub
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PERMISSIONS & AUTOMATION SERVICES",
                            style = MaterialTheme.typography.titleSmall,
                            color = CyanPrimary
                        )
                        StatusPill(
                            label = "${state.permissions.runtimeGrantedCount}/6",
                            accentColor = if (state.permissions.allRuntimeGranted) EmeraldActive else CobaltSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.Mic,
                        title = "All Runtime Permissions",
                        subtitle = "Mic, Notifications, Camera, Phone, Contacts & Bluetooth",
                        granted = state.permissions.allRuntimeGranted,
                        actionLabel = if (state.permissions.allRuntimeGranted) "Granted" else "Grant All",
                        onClick = onRequestAllRuntimePermissions,
                        tag = "perm_all_runtime_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.Mic,
                        title = "Microphone Access",
                        subtitle = "Required for voice commands & Hey Jarvis standby",
                        granted = state.permissions.hasMicrophone,
                        actionLabel = if (state.permissions.hasMicrophone) "Granted" else "Allow",
                        onClick = onRequestMicPermission,
                        tag = "perm_mic_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Jarvis Accessibility Service",
                        subtitle = "Enables system-wide Show Numbers, Tap #, Scroll & Read Screen",
                        granted = state.permissions.hasAccessibility,
                        actionLabel = if (state.permissions.hasAccessibility) "Active" else "Enable",
                        onClick = { onOpenSystemPermission("accessibility") },
                        tag = "perm_accessibility_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.Layers,
                        title = "Floating Overlay Permission",
                        subtitle = "Displays the draggable cyan orb & numbered badges over apps",
                        granted = state.permissions.hasOverlay,
                        actionLabel = if (state.permissions.hasOverlay) "Granted" else "Enable",
                        onClick = { onOpenSystemPermission("overlay") },
                        tag = "perm_overlay_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.BrightnessHigh,
                        title = "Modify System Settings",
                        subtitle = "Allows system-wide screen brightness adjustment by voice",
                        granted = state.permissions.hasWriteSettings,
                        actionLabel = if (state.permissions.hasWriteSettings) "Granted" else "Allow",
                        onClick = { onOpenSystemPermission("write_settings") },
                        tag = "perm_write_settings_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionActionRow(
                        icon = Icons.Filled.BatteryChargingFull,
                        title = "Unrestricted Background Battery",
                        subtitle = "Keeps Wake Word & Floating Orb active reliably",
                        granted = state.permissions.isIgnoringBatteryOptimizations,
                        actionLabel = if (state.permissions.isIgnoringBatteryOptimizations) "Allowed" else "Allow",
                        onClick = { onOpenSystemPermission("battery_optimization") },
                        tag = "perm_battery_opt_button"
                    )
                }
            }

            // Voice, Language & Wake Word Settings
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "VOICE & MULTILINGUAL RECOGNITION",
                        style = MaterialTheme.typography.titleSmall,
                        color = CyanPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceLanguage.entries.forEach { lang ->
                            val selected = state.settings.language == lang
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CyanContainer else ObsidianSurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) CyanPrimary else ObsidianBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectLanguage(lang) }
                                    .testTag("lang_option_${lang.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = lang.shortCode,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) CyanPrimary else HudTextSecondary
                                    )
                                    Text(
                                        text = lang.displayName.substringBefore(" "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SettingsSwitchRow(
                        title = "Hands-Free \"Hey Jarvis\" Wake Standby",
                        subtitle = "Continuously listens for \"Hey Jarvis\" and resumes after replies",
                        checked = state.settings.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord,
                        tag = "switch_wake_word"
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = "Floating Conversational Orb",
                        subtitle = "Keep glowing cyan Jarvis orb accessible over any app",
                        checked = state.isFloatingOrbRunning,
                        onCheckedChange = onToggleFloatingOrb,
                        tag = "switch_floating_orb"
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SettingsSwitchRow(
                        title = "Spoken Voice Responses (TTS)",
                        subtitle = "Speak replies aloud in English or Hindi automatically",
                        checked = state.settings.ttsEnabled,
                        onCheckedChange = onToggleTts,
                        tag = "switch_tts"
                    )

                    if (state.settings.ttsEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Speech Rate", style = MaterialTheme.typography.bodySmall, color = HudTextSecondary)
                            Text("${"%.2f".format(state.settings.speechRate)}x", style = MaterialTheme.typography.labelMedium, color = CyanPrimary)
                        }
                        Slider(
                            value = state.settings.speechRate,
                            onValueChange = onSpeechRateChange,
                            valueRange = 0.6f..1.7f,
                            colors = SliderDefaults.colors(thumbColor = CyanPrimary, activeTrackColor = CyanPrimary)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Voice Pitch", style = MaterialTheme.typography.bodySmall, color = HudTextSecondary)
                            Text("${"%.2f".format(state.settings.speechPitch)}x", style = MaterialTheme.typography.labelMedium, color = CobaltSecondary)
                        }
                        Slider(
                            value = state.settings.speechPitch,
                            onValueChange = onSpeechPitchChange,
                            valueRange = 0.7f..1.4f,
                            colors = SliderDefaults.colors(thumbColor = CobaltSecondary, activeTrackColor = CobaltSecondary)
                        )
                    }
                }
            }

            // Safety-First Guardrails Card
            item {
                HudGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = AmberWarning.copy(alpha = 0.5f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = AmberWarning
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SAFETY-FIRST GUARDRAILS",
                            style = MaterialTheme.typography.titleSmall,
                            color = AmberWarning
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingsSwitchRow(
                        title = "Require Confirmation on Sensitive Actions",
                        subtitle = "Blocks auto-tapping Pay, UPI, Send, Call, Delete, Book, or Ads until you say Confirm or tap manually.",
                        checked = state.settings.safetyGuardrailsEnabled,
                        onCheckedChange = onToggleSafetyGuardrails,
                        tag = "switch_safety_guardrails"
                    )
                }
            }

            // Desktop Companion Bridge (h4harshill/jarvis-assistant Windows/macOS)
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Computer,
                            contentDescription = null,
                            tint = CobaltSecondary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "DESKTOP COMPANION BRIDGE (OPTIONAL)",
                            style = MaterialTheme.typography.titleSmall,
                            color = CobaltSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect to your Windows or macOS h4harshill/jarvis-assistant LAN server to forward PC commands by voice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudTextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = bridgeUrlInput,
                        onValueChange = { bridgeUrlInput = it },
                        label = { Text("Desktop LAN URL") },
                        placeholder = { Text("http://192.168.1.15:8080") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedContainerColor = ObsidianDeep,
                            unfocusedContainerColor = ObsidianDeep
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("desktop_bridge_url_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveDesktopBridgeUrl(bridgeUrlInput) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanContainer,
                                contentColor = CyanPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_bridge_url_button")
                        ) {
                            Text("Save URL")
                        }
                        OutlinedButton(
                            onClick = {
                                onSaveDesktopBridgeUrl(bridgeUrlInput)
                                onTestDesktopBridge()
                            },
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ping_bridge_button")
                        ) {
                            Text("Test Link")
                        }
                    }

                    if (!state.desktopBridgeStatus.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.desktopBridgeStatus,
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPrimary
                        )
                    }
                }
            }

            // Recent Action & Safety Audit Log
            if (state.actionLogs.isNotEmpty()) {
                item {
                    HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "RECENT ACTION & SAFETY AUDIT LOG",
                            style = MaterialTheme.typography.titleSmall,
                            color = HudTextMuted
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        state.actionLogs.take(6).forEach { log ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.command,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = log.actionType,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HudTextMuted
                                    )
                                }
                                Text(
                                    text = log.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        log.status.contains("BLOCKED") -> AmberWarning
                                        log.status.contains("FAIL") -> AmberWarning
                                        else -> EmeraldActive
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) EmeraldActive else CobaltSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = HudTextSecondary)
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = onClick,
            border = BorderStroke(1.dp, if (granted) EmeraldActive else CyanPrimary),
            modifier = Modifier
                .height(48.dp)
                .testTag(tag)
        ) {
            Text(
                text = actionLabel,
                color = if (granted) EmeraldActive else CyanPrimary
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = HudTextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianDeep,
                checkedTrackColor = CyanPrimary
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}
