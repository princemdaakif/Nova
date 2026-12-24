package com.nova.aakif.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.aakif.ui.theme.NovaWarning
import com.nova.aakif.voice.VoiceEngineState
import com.nova.aakif.voice.VoiceUiRuntimeState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight GPU-accelerated Siri-style bottom glow & ribbon-wave overlay shown ONLY while Nova
 * is actively capturing, processing, inside a continuous session, or awaiting confirmation.
 * Zero idle animation overhead when hidden.
 */
@Composable
fun SiriWakeOverlay(
    voiceState: VoiceUiRuntimeState,
    micLevelProvider: () -> Float,
    onStop: () -> Unit,
    onToggleMute: () -> Unit = {},
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCapturing = voiceState.engineState == VoiceEngineState.CAPTURING_COMMAND
    val isProcessing = voiceState.engineState == VoiceEngineState.PROCESSING
    val isMuted = voiceState.isMicMuted
    val pending = voiceState.pendingConfirmation
    val hasPending = pending != null
    val visible = isCapturing || isProcessing || voiceState.isSessionActive || isMuted || hasPending

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            initialOffsetY = { it / 2 }
        ) + fadeIn(animationSpec = tween(180)),
        exit = slideOutVertically(
            animationSpec = tween(180),
            targetOffsetY = { it / 2 }
        ) + fadeOut(animationSpec = tween(150)),
        modifier = modifier
    ) {
        val statusLabel = when {
            hasPending -> "Confirm action"
            voiceState.isPausedForCall -> "Paused for call"
            isMuted -> "Microphone muted"
            isProcessing -> "Thinking..."
            voiceState.isSessionActive && voiceState.sessionSecondsRemaining > 0 ->
                "Listening • ${voiceState.sessionSecondsRemaining}s"
            else -> "Listening..."
        }

        val primaryColor = if (isMuted) NovaWarning else MaterialTheme.colorScheme.primary
        val secondaryColor = if (isMuted) NovaWarning.copy(alpha = 0.72f) else MaterialTheme.colorScheme.secondary
        val tertiaryColor = MaterialTheme.colorScheme.tertiary
        val surfaceColor = MaterialTheme.colorScheme.surface

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = surfaceColor.copy(alpha = 0.94f),
                tonalElevation = 8.dp,
                shadowElevation = 12.dp,
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            primaryColor.copy(alpha = 0.45f),
                            secondaryColor.copy(alpha = 0.55f),
                            tertiaryColor.copy(alpha = 0.35f)
                        )
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .testTag("siri_wake_overlay_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Luminous Siri-style orb button (48.dp touch target)
                        SiriOrbButton(
                            micLevelProvider = micLevelProvider,
                            isProcessing = isProcessing,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                            tertiaryColor = tertiaryColor,
                            onClick = onStop
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    pending != null -> pending.summary
                                    isMuted -> "Tap mic to resume listening"
                                    voiceState.partialTranscript.isNotBlank() -> "\"${voiceState.partialTranscript}\""
                                    isProcessing -> "Running offline command..."
                                    else -> "Speak naturally or say \"bas\" to stop"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!hasPending) {
                            IconButton(
                                onClick = onToggleMute,
                                modifier = Modifier.testTag("siri_overlay_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = if (isMuted) "Unmute microphone" else "Mute microphone",
                                    tint = if (isMuted) NovaWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = if (hasPending) onCancel else onStop,
                            modifier = Modifier.testTag("siri_overlay_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Stop listening",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Live audio-reactive ribbon wave (hidden while muted to save GPU work)
                    if (!hasPending && !isMuted) {
                        SiriRibbonWave(
                            micLevelProvider = micLevelProvider,
                            isProcessing = isProcessing,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                            tertiaryColor = tertiaryColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                        )
                    } else if (hasPending) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("siri_overlay_cancel_button")
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = onConfirm,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("siri_overlay_confirm_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("Confirm")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiriOrbButton(
    micLevelProvider: () -> Float,
    isProcessing: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    onClick: () -> Unit
) {
    val smoothedLevel by animateFloatAsState(
        targetValue = micLevelProvider(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "orbLevel"
    )
    val transition = rememberInfiniteTransition(label = "orbSpin")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isProcessing) 1400 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbPhase"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                val boost = if (isProcessing) 0.05f * sin(phase * 2f) else smoothedLevel * 0.14f
                scaleX = 1f + boost
                scaleY = 1f + boost
            }
            .clip(CircleShape)
            .clickable { onClick() }
            .testTag("siri_overlay_orb_button")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(primaryColor, secondaryColor, tertiaryColor, primaryColor),
                    center = center
                ),
                radius = radius
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.35f + smoothedLevel * 0.25f),
                        Color.Transparent
                    ),
                    center = Offset(
                        center.x + radius * 0.2f * kotlin.math.cos(phase.toDouble()).toFloat(),
                        center.y + radius * 0.2f * sin(phase.toDouble()).toFloat()
                    ),
                    radius = radius * 0.9f
                ),
                radius = radius
            )
        }
        Icon(
            imageVector = Icons.Filled.GraphicEq,
            contentDescription = "Tap to stop Nova",
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SiriRibbonWave(
    micLevelProvider: () -> Float,
    isProcessing: Boolean,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    modifier: Modifier = Modifier
) {
    val smoothedLevel by animateFloatAsState(
        targetValue = micLevelProvider(),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "waveLevel"
    )
    val transition = rememberInfiniteTransition(label = "wavePhase")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isProcessing) 1050 else 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhaseVal"
    )

    val path = remember { Path() }
    val waveColors = remember(primaryColor, secondaryColor, tertiaryColor) {
        listOf(
            primaryColor.copy(alpha = 0.85f),
            secondaryColor.copy(alpha = 0.72f),
            tertiaryColor.copy(alpha = 0.58f)
        )
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val baseAmp = if (isProcessing) h * 0.22f else h * (0.14f + smoothedLevel * 0.34f)
            val steps = 36

            for (layer in 0..2) {
                val freq = 2.0 + layer * 0.85
                val speed = (layer + 1) * 1.0f
                val amp = baseAmp * (1f - layer * 0.22f)
                path.reset()
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = t * w
                    // Bell envelope tapers smoothly at left and right edges
                    val envelope = sin(t * PI).toFloat()
                    val y = midY + sin((t * freq * PI * 2.0) + phase * speed + layer * 1.1).toFloat() * amp * envelope
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = waveColors[layer],
                    style = Stroke(width = (3.5f - layer * 0.7f).dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}
