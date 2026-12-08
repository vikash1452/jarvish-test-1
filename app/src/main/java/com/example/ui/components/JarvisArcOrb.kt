package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.AssistantStatus
import com.example.data.PendingSafetyAction
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltSecondary
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.ObsidianSurface

@Composable
fun JarvisArcOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 216.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb_transition")

    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.LISTENING, AssistantStatus.THINKING -> 4200
                    AssistantStatus.SPEAKING -> 6000
                    else -> 14000
                },
                easing = LinearEasing
            )
        ),
        label = "outer_ring_rotation"
    )

    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.LISTENING, AssistantStatus.THINKING -> 2800
                    else -> 9500
                },
                easing = LinearEasing
            )
        ),
        label = "inner_ring_rotation"
    )

    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_pulse"
    )

    val animatedRms by animateFloatAsState(
        targetValue = if (status == AssistantStatus.LISTENING) rmsLevel.coerceIn(0.1f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "rms_spring"
    )

    val primaryAccent = when (status) {
        AssistantStatus.LISTENING -> CyanBright
        AssistantStatus.THINKING -> CobaltSecondary
        AssistantStatus.SPEAKING -> EmeraldActive
        AssistantStatus.AWAITING_SAFETY -> AmberWarning
        AssistantStatus.WAKE_STANDBY -> CyanPrimary
        AssistantStatus.IDLE -> CyanPrimary
    }

    val centerIcon: ImageVector = when (status) {
        AssistantStatus.LISTENING -> Icons.Filled.GraphicEq
        AssistantStatus.THINKING -> Icons.Filled.Psychology
        AssistantStatus.SPEAKING -> Icons.Filled.VolumeUp
        AssistantStatus.AWAITING_SAFETY -> Icons.Filled.Shield
        else -> Icons.Filled.Mic
    }

    val actionDesc = when (status) {
        AssistantStatus.LISTENING -> "Stop listening"
        AssistantStatus.SPEAKING -> "Interrupt Jarvis and listen"
        else -> "Activate Jarvis voice listening"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .semantics { contentDescription = actionDesc }
            .clickable(onClick = onClick)
            .testTag("voice_orb_button")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = minDim * 0.44f
            val dynamicScale = if (status == AssistantStatus.LISTENING) {
                1f + animatedRms * 0.12f
            } else {
                idlePulse
            }

            // Atmospheric radial aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.34f),
                        primaryAccent.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f * dynamicScale
                ),
                radius = minDim * 0.50f * dynamicScale,
                center = center
            )

            // Outer segmented HUD arc ring
            val outerDiameter = baseRadius * 2f
            val outerTopLeft = Offset(center.x - baseRadius, center.y - baseRadius)
            for (segment in 0 until 4) {
                drawArc(
                    color = primaryAccent.copy(alpha = 0.85f),
                    startAngle = outerRotation + segment * 90f + 8f,
                    sweepAngle = 62f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = Size(outerDiameter, outerDiameter),
                    style = Stroke(width = 5.5f, cap = StrokeCap.Round)
                )
            }

            // Middle technical dashed arc ring
            val midRadius = baseRadius * 0.82f
            val midTopLeft = Offset(center.x - midRadius, center.y - midRadius)
            for (seg in 0 until 6) {
                drawArc(
                    color = CobaltSecondary.copy(alpha = 0.55f),
                    startAngle = innerRotation + seg * 60f + 5f,
                    sweepAngle = 38f,
                    useCenter = false,
                    topLeft = midTopLeft,
                    size = Size(midRadius * 2f, midRadius * 2f),
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )
            }

            // Reactive audio wave ring
            val waveRadius = baseRadius * (0.64f + animatedRms * 0.14f)
            drawCircle(
                color = primaryAccent.copy(alpha = if (status == AssistantStatus.LISTENING) 0.72f else 0.32f),
                radius = waveRadius,
                center = center,
                style = Stroke(width = if (status == AssistantStatus.LISTENING) 4.5f else 2.5f)
            )

            // Inner obsidian core circle
            val coreRadius = baseRadius * 0.50f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.25f),
                        ObsidianSurface,
                        ObsidianDeep
                    ),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )
            drawCircle(
                color = primaryAccent,
                radius = coreRadius,
                center = center,
                style = Stroke(width = 3f)
            )
        }

        Icon(
            imageVector = centerIcon,
            contentDescription = null,
            tint = primaryAccent,
            modifier = Modifier.size(40.dp)
        )
    }
}

@Composable
fun HudGlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = ObsidianBorder,
    containerColor: Color = ObsidianSurface.copy(alpha = 0.88f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    accentColor: Color,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    testTagValue: String? = null,
    modifier: Modifier = Modifier
) {
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }
    val tagMod = if (testTagValue != null) Modifier.testTag(testTagValue) else Modifier

    Surface(
        modifier = modifier
            .then(tagMod)
            .clip(RoundedCornerShape(50))
            .then(clickableModifier),
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun SafetyGuardrailDialog(
    pending: PendingSafetyAction,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = ObsidianSurface,
        iconContentColor = AmberWarning,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        icon = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(AmberContainer)
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Safety Warning",
                    tint = AmberWarning,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        title = {
            Text(
                text = pending.title,
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonDanger.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = pending.riskCategory,
                            style = MaterialTheme.typography.labelMedium,
                            color = CrimsonDanger,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = pending.targetLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Text(
                    text = pending.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Voice command: Say \"Confirm\" / \"Haan\" to execute, or \"Cancel\" / \"Nahi\" to abort.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CyanPrimary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberWarning,
                    contentColor = ObsidianDeep
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("safety_confirm_button")
            ) {
                Text("Confirm Action")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("safety_cancel_button")
            ) {
                Text("Cancel")
            }
        }
    )
}
