package com.nova.aakif.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.aakif.ui.theme.LocalHighContrast
import com.nova.aakif.ui.theme.NovaSuccess
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.VoiceEngineState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Offline voice assistant visualizer displayed directly on the main dashboard.
 * Animates only during active listening/processing so idle scrolling remains smooth at 60–120fps.
 * Shows live Vosk + Sherpa-ONNX offline engine badges and announces state changes for TalkBack.
 */
@Composable
fun OfflineVoiceVisualizer(
    engineState: VoiceEngineState,
    isServiceRunning: Boolean,
    isMicMuted: Boolean,
    voskReady: Boolean,
    sherpaReadyLabel: String,
    micLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val isHighContrast = LocalHighContrast.current
    val isCapturing = engineState == VoiceEngineState.CAPTURING_COMMAND
    val isProcessing = engineState == VoiceEngineState.PROCESSING
    val isActive = (isCapturing || isProcessing) && !isMicMuted

    val stateLabel = when {
        isMicMuted -> "Muted"
        isProcessing -> "Processing offline"
        isCapturing -> "Listening live"
        isServiceRunning && voskReady -> "Wake armed"
        isServiceRunning -> "Needs wake pack"
        else -> "Standby • Offline"
    }

    val barColorStart = when {
        isMicMuted -> NovaWarning
        isActive -> MaterialTheme.colorScheme.primary
        isServiceRunning && voskReady -> NovaSuccess
        else -> MaterialTheme.colorScheme.outline
    }
    val barColorEnd = when {
        isMicMuted -> NovaWarning.copy(alpha = 0.7f)
        isActive -> MaterialTheme.colorScheme.secondary
        isServiceRunning && voskReady -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    }

    val level by animateFloatAsState(
        targetValue = if (isActive) micLevelProvider().coerceIn(0f, 1f) else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "visualizerLevel"
    )

    val phase = if (isActive) {
        val transition = rememberInfiniteTransition(label = "visualizerPhase")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isProcessing) 1100 else 1550, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "visualizerPhaseFloat"
        )
        value
    } else {
        0f
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isHighContrast) 1f else 0.48f),
        border = if (isHighContrast || isActive) {
            BorderStroke(
                width = if (isHighContrast) 1.5.dp else 1.dp,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("offline_voice_visualizer")
            .semantics {
                liveRegion = LiveRegionMode.Polite
                stateDescription = stateLabel
                contentDescription = "Offline voice assistant visualizer. Status: $stateLabel. Vosk ${if (voskReady) "ready" else "not installed"}. Sherpa-ONNX: $sherpaReadyLabel."
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudOff,
                        contentDescription = null,
                        tint = if (isMicMuted) NovaWarning else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "100% Offline",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = when {
                        isMicMuted -> NovaWarning
                        isActive -> MaterialTheme.colorScheme.primary
                        isServiceRunning && voskReady -> NovaSuccess
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Reactive multi-bar audio visualizer
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = if (isHighContrast) 1f else 0.55f))
            ) {
                val barCount = 24
                val gap = 4.dp.toPx()
                val horizontalPad = 10.dp.toPx()
                val usableWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
                val barWidth = ((usableWidth - gap * (barCount - 1)) / barCount).coerceAtLeast(2.dp.toPx())
                val centerY = size.height / 2f
                val maxHalfHeight = (size.height * 0.42f).coerceAtLeast(4f)
                val brush = Brush.verticalGradient(listOf(barColorStart, barColorEnd))

                for (i in 0 until barCount) {
                    val t = if (barCount > 1) i.toFloat() / (barCount - 1) else 0.5f
                    val bell = sin(t * PI).toFloat()
                    val fraction = when {
                        isMicMuted -> 0.08f
                        isProcessing -> {
                            val wave = abs(sin(phase * 1.4f + t * 5.2f)).toFloat()
                            0.18f + wave * 0.52f * (0.4f + 0.6f * bell)
                        }
                        isCapturing -> {
                            val wave = abs(sin(phase * 1.8f + i * 0.55f)).toFloat()
                            val reactive = (0.18f + level * 0.82f) * (0.35f + 0.65f * bell) * (0.5f + 0.5f * wave)
                            reactive.coerceIn(0.14f, 0.98f)
                        }
                        isServiceRunning && voskReady -> {
                            0.14f + 0.08f * bell
                        }
                        else -> 0.10f
                    }
                    val halfH = (maxHalfHeight * fraction).coerceAtLeast(2.dp.toPx())
                    val x = horizontalPad + i * (barWidth + gap)
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(x, centerY - halfH),
                        size = Size(barWidth, halfH * 2f),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            // Offline speech engine pills (Vosk + Sherpa-ONNX)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EngineStatusPill(
                    icon = Icons.Filled.Hearing,
                    label = if (voskReady) "Vosk Wake: Ready" else "Vosk: Download",
                    ok = voskReady,
                    modifier = Modifier.weight(1f)
                )
                EngineStatusPill(
                    icon = Icons.Filled.RecordVoiceOver,
                    label = "Sherpa: $sherpaReadyLabel",
                    ok = !sherpaReadyLabel.contains("None", ignoreCase = true) &&
                        !sherpaReadyLabel.contains("Download", ignoreCase = true),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EngineStatusPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    val isHighContrast = LocalHighContrast.current
    val tint = if (ok) NovaSuccess else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (ok) NovaSuccess.copy(alpha = if (isHighContrast) 0.22f else 0.12f)
                else MaterialTheme.colorScheme.surface.copy(alpha = if (isHighContrast) 1f else 0.7f)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isHighContrast) MaterialTheme.colorScheme.onSurface else tint,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
