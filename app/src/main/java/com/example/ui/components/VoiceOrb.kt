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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun VoiceOrb(
    isListening: Boolean,
    isSpeaking: Boolean,
    isAnalyzing: Boolean,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 116.dp,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val infiniteTransition = rememberInfiniteTransition(label = "voice_orb_pulse")

    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "idle_pulse",
    )

    val waveExpand1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_1",
    )

    val waveExpand2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350, delayMillis = 450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_2",
    )

    val barPhase1 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(460, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar_1",
    )
    val barPhase2 by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(540, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar_2",
    )
    val barPhase3 by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(390, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar_3",
    )

    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spin_angle",
    )

    val animatedRms by animateFloatAsState(
        targetValue = if (isListening) rmsLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "animated_rms",
    )

    val containerSize = orbSize + 92.dp
    val innerScale = when {
        isListening -> 1.02f + animatedRms * 0.12f
        isSpeaking -> 1.01f + barPhase1 * 0.04f
        isAnalyzing -> 0.98f
        else -> idlePulse * 0.99f
    }

    val coreBrush = when {
        isListening -> Brush.linearGradient(listOf(secondaryColor, primaryColor))
        isSpeaking -> Brush.linearGradient(listOf(tertiaryColor, primaryColor))
        isAnalyzing -> Brush.linearGradient(listOf(primaryColor.copy(alpha = 0.85f), secondaryColor.copy(alpha = 0.85f)))
        else -> Brush.linearGradient(listOf(primaryColor, Color(0xFF137A62)))
    }

    Box(
        modifier = modifier.size(containerSize),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(containerSize)) {
            val center = this.center
            val baseRadius = orbSize.toPx() / 2f
            val maxExtra = (containerSize.toPx() - orbSize.toPx()) / 2f

            if (isListening || isSpeaking) {
                val activeWaveColor = if (isListening) secondaryColor else tertiaryColor
                val boost = if (isListening) animatedRms else 0.35f
                val r1 = baseRadius + maxExtra * waveExpand1 + boost * 12f
                drawCircle(
                    color = activeWaveColor.copy(alpha = (1f - waveExpand1) * 0.40f),
                    radius = r1.coerceAtMost(size.minDimension / 2f),
                    center = center,
                )
                val r2 = baseRadius + maxExtra * waveExpand2 + boost * 16f
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - waveExpand2) * 0.28f),
                    radius = r2.coerceAtMost(size.minDimension / 2f),
                    center = center,
                )
                drawCircle(
                    color = activeWaveColor.copy(alpha = 0.58f),
                    radius = baseRadius + 10.dp.toPx() + boost * 16.dp.toPx(),
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            } else if (isAnalyzing) {
                drawArc(
                    color = secondaryColor.copy(alpha = 0.85f),
                    startAngle = spinAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = primaryColor.copy(alpha = 0.45f),
                    startAngle = spinAngle + 180f,
                    sweepAngle = 90f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            } else {
                drawCircle(
                    color = primaryColor.copy(alpha = 0.08f),
                    radius = baseRadius + 28.dp.toPx() * idlePulse,
                    center = center,
                )
                drawCircle(
                    color = secondaryColor.copy(alpha = 0.14f),
                    radius = baseRadius + 14.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        val contentDesc = when {
            isListening -> stringResource(R.string.voice_tap_to_stop)
            isSpeaking -> "إيقاف القراءة الصوتية"
            isAnalyzing -> stringResource(R.string.voice_analyzing)
            else -> stringResource(R.string.voice_tap_to_speak)
        }

        Box(
            modifier = Modifier
                .size(orbSize)
                .scale(innerScale)
                .shadow(
                    elevation = if (isListening || isSpeaking) 18.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = primaryColor,
                    spotColor = if (isListening) secondaryColor else if (isSpeaking) tertiaryColor else primaryColor,
                )
                .clip(CircleShape)
                .background(coreBrush)
                .clickable(
                    enabled = !isAnalyzing,
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = Color.White),
                    onClickLabel = contentDesc,
                    onClick = onClick,
                )
                .testTag("voice_mic_orb"),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isAnalyzing -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(56.dp),
                            color = onPrimary.copy(alpha = 0.9f),
                            strokeWidth = 3.dp,
                        )
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = contentDesc,
                            tint = onPrimary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                isListening || isSpeaking -> {
                    // Animated 5-bar studio equalizer
                    val levelBoost = if (isListening) 0.42f + animatedRms * 0.58f else 0.72f
                    val factors = listOf(
                        barPhase2 * levelBoost,
                        barPhase3 * levelBoost,
                        barPhase1 * levelBoost,
                        barPhase3 * 0.9f * levelBoost,
                        barPhase2 * 0.85f * levelBoost,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        factors.forEach { factor ->
                            Box(
                                modifier = Modifier
                                    .width(6.dp)
                                    .height((14f + factor * 38f).dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(onPrimary)
                            )
                        }
                    }
                }
                else -> {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = contentDesc,
                        tint = onPrimary,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
        }

        if (isListening) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(errorColor)
            )
        }
    }
}
