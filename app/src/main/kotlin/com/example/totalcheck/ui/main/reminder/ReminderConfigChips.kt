package com.example.totalcheck.ui.main.reminder

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

@Composable
internal fun QuickTimeCapsuleChip(
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    useTabularNumbers: Boolean = false,
    contentDescription: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val pillShape = RoundedCornerShape(50)
    val bgColor = if (isSelected) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
    val borderColor = if (isSelected) {
        colorScheme.primary.copy(alpha = 0.72f)
    } else {
        Color.Transparent
    }
    val textColor = if (isSelected) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurface
    }
    val textStyle = if (useTabularNumbers) {
        MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    } else {
        MaterialTheme.typography.labelMedium
    }

    Box(
        modifier = modifier
            .height(36.dp)
            .testTag(testTag)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            )
            .slideOutCancelClickable(
                shape = pillShape,
                role = Role.Button,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick
            )
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    color = bgColor,
                    cornerRadius = CornerRadius(r, r)
                )
                if (borderColor.alpha > 0f) {
                    val strokePx = 1.dp.toPx()
                    val half = strokePx * 0.5f
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - strokePx).coerceAtLeast(0f),
                            height = (size.height - strokePx).coerceAtLeast(0f)
                        ),
                        cornerRadius = CornerRadius((r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f)),
                        style = Stroke(width = strokePx)
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = textStyle,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun StaggeredWeekdayCircle(
    label: String,
    bitIndex: Int,
    selected: Boolean,
    waveKey: Int,
    waveTriggeredAtMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current

    var visualSelected by remember { mutableStateOf(selected) }
    var lastConsumedWaveKey by remember { mutableIntStateOf(0) }
    val pulseScale = remember { Animatable(1f) }
    val fillProgress = remember { Animatable(if (selected) 1f else 0f) }

    // Single deterministic coroutine handling both preset staggered wave and individual taps
    LaunchedEffect(selected, waveKey) {
        if (waveKey > 0 && waveKey != lastConsumedWaveKey) {
            lastConsumedWaveKey = waveKey
            if (!isReducedMotion) {
                val delayMs = bitIndex * 25L
                val elapsed = (SystemClock.uptimeMillis() - waveTriggeredAtMs).coerceAtLeast(0L)
                val remaining = (delayMs - elapsed).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
            }
            visualSelected = selected
            if (selected && !isReducedMotion) {
                pulseScale.animateTo(
                    targetValue = 1.05f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 780f)
                )
                pulseScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 380f)
                )
            }
        } else {
            visualSelected = selected
            if (isReducedMotion) pulseScale.snapTo(1f)
        }
    }

    LaunchedEffect(visualSelected, isReducedMotion) {
        val target = if (visualSelected) 1f else 0f
        if (isReducedMotion) {
            fillProgress.snapTo(target)
        } else {
            fillProgress.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 460f)
            )
        }
    }

    val selectedBg = colorScheme.primary
    val unselectedBg = colorScheme.surfaceContainerHighest.copy(alpha = 0.68f)
    val selectedText = colorScheme.onPrimary
    val unselectedText = colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .height(36.dp)
            .graphicsLayer {
                val sc = pulseScale.value
                scaleX = sc
                scaleY = sc
            }
            .slideOutCancelClickable(
                shape = CircleShape,
                role = Role.Checkbox,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick
            )
            .drawBehind {
                val p = fillProgress.value.coerceIn(0f, 1f)
                drawCircle(color = lerpColor(unselectedBg, selectedBg, p))
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (visualSelected) selectedText else unselectedText,
            maxLines = 1
        )
    }
}
