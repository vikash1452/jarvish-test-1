package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ScreenTargetNode
import com.example.ui.components.HudGlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberContainer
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(
    state: JarvisUiState,
    sandboxItems: List<ScreenTargetNode>,
    onRefreshTelemetry: () -> Unit,
    onToggleTorch: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onToggleNumbers: () -> Unit,
    onSandboxItemTap: (ScreenTargetNode) -> Unit,
    onRunCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTargets = if (state.screenTargets.isNotEmpty()) state.screenTargets else sandboxItems
    val showBadges = state.showNumbersActive || state.sandboxNumbersVisible

    val commandGroups = listOf(
        "App & Phone Launch" to listOf(
            "YouTube kholo",
            "Open Chrome",
            "Open Settings",
            "Camera chalao",
            "Calculator kholo"
        ),
        "Hands-Free Screen Control" to listOf(
            "Show numbers",
            "Tap 1",
            "Tap 5",
            "Scroll down",
            "Go back",
            "Read screen"
        ),
        "Hardware & Telemetry" to listOf(
            "Flashlight on karo",
            "Torch band karo",
            "Volume badhao",
            "Brightness 80%",
            "Battery kitni hai?"
        ),
        "Search, Drafts & Gemini AI" to listOf(
            "YouTube par lo-fi music search karo",
            "Google par weather search karo",
            "Explain quantum computing in Hinglish",
            "Write a short Hindi motivational quote"
        )
    )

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "DEVICE CONTROL & HUD",
                            style = MaterialTheme.typography.headlineSmall,
                            color = CyanPrimary
                        )
                        Text(
                            text = "Telemetry, hardware, numbered screen control & safety sandbox",
                            style = MaterialTheme.typography.bodySmall,
                            color = HudTextSecondary
                        )
                    }
                    IconButton(
                        onClick = onRefreshTelemetry,
                        modifier = Modifier.testTag("refresh_telemetry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh device telemetry",
                            tint = CyanPrimary
                        )
                    }
                }
            }

            // Live Device Telemetry Grid
            item {
                val t = state.telemetry
                val storageUsedRatio = if (t.storageTotalGb > 0f) {
                    ((t.storageTotalGb - t.storageFreeGb) / t.storageTotalGb).coerceIn(0f, 1f)
                } else 0f
                val ramRatio = if (t.ramTotalMb > 0L) {
                    (t.ramUsedMb.toFloat() / t.ramTotalMb.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryStatCard(
                            title = "BATTERY",
                            value = "${t.batteryPercent}%",
                            subtitle = "${if (t.isCharging) "Charging" else "Battery"} · ${"%.1f".format(t.batteryTempC)}°C",
                            progress = t.batteryPercent / 100f,
                            icon = if (t.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                            accent = if (t.batteryPercent < 20) AmberWarning else EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatCard(
                            title = "STORAGE",
                            value = "${"%.1f".format(t.storageFreeGb)} GB",
                            subtitle = "Free of ${"%.0f".format(t.storageTotalGb)} GB",
                            progress = storageUsedRatio,
                            icon = Icons.Filled.Storage,
                            accent = CyanPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryStatCard(
                            title = "MEMORY (RAM)",
                            value = "${t.ramUsedMb} MB",
                            subtitle = "Used of ${t.ramTotalMb} MB",
                            progress = ramRatio,
                            icon = Icons.Filled.Memory,
                            accent = CobaltSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatCard(
                            title = "NETWORK",
                            value = t.networkType,
                            subtitle = t.networkDetail.ifBlank { "Status live" },
                            progress = if (t.networkType == "Offline") 0f else 1f,
                            icon = Icons.Filled.Wifi,
                            accent = if (t.networkType == "Offline") AmberWarning else EmeraldActive,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Hardware Controls Card (Flashlight, Volume, Brightness)
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "HARDWARE CONTROLS",
                        style = MaterialTheme.typography.titleSmall,
                        color = CyanPrimary
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Flashlight Toggle Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (state.telemetry.isTorchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                                contentDescription = null,
                                tint = if (state.telemetry.isTorchOn) AmberWarning else HudTextSecondary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Flashlight / Torch",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (state.telemetry.isTorchOn) "Hardware LED active" else "Tap or say \"Flashlight on karo\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HudTextSecondary
                                )
                            }
                        }
                        Button(
                            onClick = onToggleTorch,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.telemetry.isTorchOn) AmberWarning else CyanContainer,
                                contentColor = if (state.telemetry.isTorchOn) ObsidianDeep else CyanPrimary
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("control_torch_button")
                        ) {
                            Text(if (state.telemetry.isTorchOn) "Turn OFF" else "Turn ON")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Media Volume Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Media Volume", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = "${state.telemetry.mediaVolumePercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPrimary
                        )
                    }
                    Slider(
                        value = state.telemetry.mediaVolumePercent.toFloat(),
                        onValueChange = { onVolumeChange(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = CyanPrimary,
                            activeTrackColor = CyanPrimary
                        ),
                        modifier = Modifier.testTag("volume_slider")
                    )

                    // Screen Brightness Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.BrightnessHigh,
                                contentDescription = null,
                                tint = CobaltSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Screen Brightness", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = "${state.telemetry.brightnessPercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = CobaltSecondary
                        )
                    }
                    Slider(
                        value = state.telemetry.brightnessPercent.toFloat(),
                        onValueChange = { onBrightnessChange(it.toInt()) },
                        valueRange = 5f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = CobaltSecondary,
                            activeTrackColor = CobaltSecondary
                        ),
                        modifier = Modifier.testTag("brightness_slider")
                    )
                }
            }

            // Hands-Free Numbered Overlay & Safety Guardrail Sandbox
            item {
                HudGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (showBadges) CyanPrimary.copy(alpha = 0.7f) else ObsidianBorder
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NUMBERED OVERLAY & SAFETY SANDBOX",
                                style = MaterialTheme.typography.titleSmall,
                                color = CyanPrimary
                            )
                            Text(
                                text = state.sandboxStatusNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = HudTextSecondary
                            )
                        }
                        StatusPill(
                            label = if (state.isAccessibilityConnected) "LIVE" else "SANDBOX",
                            accentColor = if (state.isAccessibilityConnected) EmeraldActive else CobaltSecondary,
                            icon = Icons.Filled.GridView
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onToggleNumbers,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (showBadges) CyanPrimary else CyanContainer,
                                contentColor = if (showBadges) ObsidianDeep else CyanPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("toggle_numbers_button")
                        ) {
                            Text(if (showBadges) "Hide Numbers" else "Show Numbers")
                        }
                        OutlinedButton(
                            onClick = { onRunCommand("Read screen") },
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("read_screen_button")
                        ) {
                            Text("Read Screen")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeTargets.take(8).forEach { target ->
                            val isRisk = target.isSensitive
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isRisk) AmberContainer.copy(alpha = 0.45f) else ObsidianSurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (isRisk) AmberWarning.copy(alpha = 0.55f) else ObsidianBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSandboxItemTap(target) }
                                    .testTag("sandbox_target_${target.index}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (showBadges) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isRisk) AmberWarning else CyanPrimary)
                                            ) {
                                                Text(
                                                    text = target.index.toString(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ObsidianDeep,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                        }
                                        Column {
                                            Text(
                                                text = target.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (isRisk && !target.sensitiveReason.isNullOrBlank()) {
                                                Text(
                                                    text = "Guardrail: ${target.sensitiveReason}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AmberWarning
                                                )
                                            }
                                        }
                                    }

                                    if (isRisk) {
                                        Icon(
                                            imageVector = Icons.Filled.Shield,
                                            contentDescription = "Protected by Safety Guardrail",
                                            tint = AmberWarning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Categorized Voice Command Cheat Sheet (English / Hindi / Hinglish)
            item {
                HudGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "VOICE COMMAND DIRECTORY (TAP TO EXECUTE)",
                        style = MaterialTheme.typography.titleSmall,
                        color = CyanPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    commandGroups.forEach { (category, commands) ->
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelMedium,
                            color = HudTextMuted,
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            commands.forEach { cmd ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ObsidianSurfaceElevated,
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onRunCommand(cmd) }
                                ) {
                                    Text(
                                        text = "\"$cmd\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryStatCard(
    title: String,
    value: String,
    subtitle: String,
    progress: Float,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    HudGlassCard(
        modifier = modifier,
        borderColor = accent.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = HudTextMuted
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = HudTextSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = accent,
            trackColor = ObsidianDeep,
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}
