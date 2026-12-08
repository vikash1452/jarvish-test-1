package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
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

private val availableGeminiModels = listOf(
    "gemini-2.5-flash" to "2.5 Flash (Auto)",
    "gemini-2.0-flash" to "2.0 Flash",
    "gemini-3.5-flash-lite" to "3.5 Lite"
)

@Composable
fun SetupOnboardingScreen(
    state: JarvisUiState,
    onVerifyAndSaveKey: (String, String) -> Unit,
    onSaveKeyWithoutVerify: (String, String) -> Unit,
    onRequestAllRuntimePermissions: () -> Unit,
    onOpenSystemPermission: (String) -> Unit,
    onFinishSetup: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var apiKeyInput by rememberSaveable(state.settings.geminiApiKey) {
        mutableStateOf(state.settings.geminiApiKey)
    }
    var selectedModel by rememberSaveable(state.settings.geminiModelId) {
        mutableStateOf(state.settings.geminiModelId.ifBlank { "gemini-2.5-flash" })
    }
    var showKey by rememberSaveable { mutableStateOf(false) }

    val perms = state.permissions
    val specialGrantedCount = listOf(
        perms.hasAccessibility,
        perms.hasOverlay,
        perms.hasWriteSettings,
        perms.isIgnoringBatteryOptimizations
    ).count { it }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianDeep, Color(0xFF081A2E), ObsidianDeep)
                )
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            // Hero Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "J.A.R.V.I.S SETUP",
                                style = MaterialTheme.typography.headlineMedium,
                                color = CyanPrimary
                            )
                            Text(
                                text = "API KEY & COMPLETE STARTUP PERMISSIONS",
                                style = MaterialTheme.typography.labelSmall,
                                color = HudTextMuted
                            )
                        }
                        StatusPill(
                            label = if (state.settings.geminiApiKey.isNotBlank()) "KEY SAVED" else "STEP 1 OF 2",
                            accentColor = if (state.settings.geminiApiKey.isNotBlank()) EmeraldActive else CyanPrimary,
                            icon = Icons.Filled.Key
                        )
                    }
                    Text(
                        text = "Add your personal Google Gemini API key and grant Android permissions once so Jarvis can control your phone hands-free.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HudTextSecondary
                    )
                }
            }

            // Card 1: Front Gemini API Key Entry Page
            item {
                HudGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = CyanPrimary.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = CyanPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "1. GEMINI API KEY",
                                style = MaterialTheme.typography.titleSmall,
                                color = CyanPrimary
                            )
                        }
                        TextButton(
                            onClick = {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://aistudio.google.com/apikey")
                                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.testTag("get_api_key_link")
                        ) {
                            Text("Get Free Key", color = CobaltSecondary)
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open Google AI Studio",
                                tint = CobaltSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Paste Gemini API Key (AIza...)") },
                        placeholder = { Text("AIzaSy...") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            Row {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip: ClipData? = cm?.primaryClip
                                        val pasted = clip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                        if (!pasted.isNullOrBlank()) {
                                            apiKeyInput = pasted
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Paste API key",
                                        tint = CobaltSecondary
                                    )
                                }
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showKey) "Hide key" else "Show key",
                                        tint = HudTextSecondary
                                    )
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedContainerColor = ObsidianDeep,
                            unfocusedContainerColor = ObsidianDeep
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_api_key_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "GEMINI MODEL",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudTextMuted
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableGeminiModels.forEach { (id, label) ->
                            val selected = selectedModel == id
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) CyanContainer else ObsidianSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) CyanPrimary else ObsidianBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedModel = id }
                                    .testTag("model_chip_$id")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) CyanPrimary else HudTextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onVerifyAndSaveKey(apiKeyInput, selectedModel) },
                            enabled = !state.isVerifyingApiKey && apiKeyInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPrimary,
                                contentColor = ObsidianDeep
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("verify_save_api_key_button")
                        ) {
                            if (state.isVerifyingApiKey) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = ObsidianDeep,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text("Verify & Save Key", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = { onSaveKeyWithoutVerify(apiKeyInput, selectedModel) },
                            enabled = apiKeyInput.isNotBlank(),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_key_offline_button")
                        ) {
                            Text("Save")
                        }
                    }

                    if (!state.apiKeyValidationMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = state.apiKeyValidationMessage,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.apiKeyValidationMessage.contains("verified", ignoreCase = true) ||
                                state.apiKeyValidationMessage.contains("saved", ignoreCase = true)
                            ) EmeraldActive else AmberWarning
                        )
                    }
                }
            }

            // Card 2: All Startup Runtime Permissions (1-Tap Batch Request)
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "2. STARTUP RUNTIME PERMISSIONS",
                                style = MaterialTheme.typography.titleSmall,
                                color = CyanPrimary
                            )
                            Text(
                                text = "${perms.runtimeGrantedCount} / 6 granted · Voice, Alerts, Camera, Call, Contacts, Bluetooth",
                                style = MaterialTheme.typography.bodySmall,
                                color = HudTextSecondary
                            )
                        }
                        StatusPill(
                            label = if (perms.allRuntimeGranted) "ALL SET" else "REQUIRED",
                            accentColor = if (perms.allRuntimeGranted) EmeraldActive else AmberWarning
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    PermissionBadgeItem(Icons.Filled.Mic, "Microphone (Voice & Hey Jarvis)", perms.hasMicrophone)
                    PermissionBadgeItem(Icons.Filled.Notifications, "Notifications (Floating Orb Status)", perms.hasNotifications)
                    PermissionBadgeItem(Icons.Filled.CameraAlt, "Camera & Flashlight Hardware", perms.hasCamera)
                    PermissionBadgeItem(Icons.Filled.Call, "Phone Calling (Safety Guardrail Gated)", perms.hasCallPhone)
                    PermissionBadgeItem(Icons.Filled.Contacts, "Contacts (Voice Call & Message Lookup)", perms.hasContacts)
                    PermissionBadgeItem(Icons.Filled.Bluetooth, "Bluetooth Nearby Devices", perms.hasBluetooth)

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = onRequestAllRuntimePermissions,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (perms.allRuntimeGranted) EmeraldActive.copy(alpha = 0.2f) else CyanContainer,
                            contentColor = if (perms.allRuntimeGranted) EmeraldActive else CyanPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("grant_all_runtime_permissions_button")
                    ) {
                        Text(
                            text = if (perms.allRuntimeGranted) "All Runtime Permissions Granted" else "Grant All Runtime Permissions (1-Tap)",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Card 3: Special Android System Permissions (Accessibility, Overlay, System Settings, Battery)
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "3. SYSTEM AUTOMATION PERMISSIONS",
                                style = MaterialTheme.typography.titleSmall,
                                color = CyanPrimary
                            )
                            Text(
                                text = "$specialGrantedCount / 4 enabled for hands-free control over all apps",
                                style = MaterialTheme.typography.bodySmall,
                                color = HudTextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    SpecialPermissionRow(
                        icon = Icons.Filled.AccessibilityNew,
                        title = "Accessibility Service",
                        subtitle = "Show numbers, Tap #, Scroll, Back & Read Screen",
                        granted = perms.hasAccessibility,
                        onClick = { onOpenSystemPermission("accessibility") },
                        tag = "setup_accessibility_button"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SpecialPermissionRow(
                        icon = Icons.Filled.Layers,
                        title = "Display Over Other Apps",
                        subtitle = "Floating Jarvis Voice Orb & Number Badges",
                        granted = perms.hasOverlay,
                        onClick = { onOpenSystemPermission("overlay") },
                        tag = "setup_overlay_button"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SpecialPermissionRow(
                        icon = Icons.Filled.BrightnessHigh,
                        title = "Modify System Settings",
                        subtitle = "System-wide voice screen brightness control",
                        granted = perms.hasWriteSettings,
                        onClick = { onOpenSystemPermission("write_settings") },
                        tag = "setup_write_settings_button"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SpecialPermissionRow(
                        icon = Icons.Filled.BatteryChargingFull,
                        title = "Unrestricted Background Battery",
                        subtitle = "Keeps Wake Word & Floating Orb active reliably",
                        granted = perms.isIgnoringBatteryOptimizations,
                        onClick = { onOpenSystemPermission("battery_optimization") },
                        tag = "setup_battery_opt_button"
                    )
                }
            }

            // Launch JARVIS Core CTA
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onFinishSetup(apiKeyInput, selectedModel) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = ObsidianDeep
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("launch_jarvis_core_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val hasAnyKey = apiKeyInput.isNotBlank() || state.settings.geminiApiKey.isNotBlank()
                        Text(
                            text = if (hasAnyKey) "Save & Launch J.A.R.V.I.S Core" else "Continue to J.A.R.V.I.S Core (Offline Controls)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun PermissionBadgeItem(
    icon: ImageVector,
    label: String,
    granted: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) EmeraldActive else CobaltSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Icon(
            imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (granted) "Granted" else "Not granted",
            tint = if (granted) EmeraldActive else HudTextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SpecialPermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, if (granted) EmeraldActive.copy(alpha = 0.5f) else ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (granted) EmeraldActive.copy(alpha = 0.16f) else CyanContainer)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) EmeraldActive else CyanPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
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
                    text = if (granted) "Enabled" else "Enable",
                    color = if (granted) EmeraldActive else CyanPrimary
                )
            }
        }
    }
}
