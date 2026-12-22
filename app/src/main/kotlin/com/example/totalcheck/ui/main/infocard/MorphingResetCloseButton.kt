package com.example.totalcheck.ui.main.infocard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import kotlin.math.roundToInt
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.main.tactile.smoothstep

/**
 * UI-14 資訊卡重置鈕（88×40dp ⇄ 30×30dp 關閉鈕同步形變元件）。
 *
 * 嚴守 ADR-009（INV-05）：`.slideOutCancelClickable(...)` 必須置於 `.clip(morphShape)` 與
 * `.drawBehind { ... }` 之前，避免按壓縮小時外層 1x 背景露出一圈淺色邊框。
 */
@Composable
internal fun MorphingResetCloseButton(
    hasCheckedItems: Boolean,
    isCloseRole: Boolean,
    transitionProgressProvider: () -> Float,
    onPressChanged: (Boolean) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    val morphButtonEnabled = isCloseRole || hasCheckedItems
    val morphButtonLabel = stringResource(
        if (isCloseRole) R.string.action_close else R.string.action_reset_all
    )
    val resetBtnWidthPx = with(density) { 88.dp.toPx() }
    val resetBtnHeightPx = with(density) { 40.dp.toPx() }
    val closeBtnSizePx = with(density) { 30.dp.toPx() }
    val resetBgColor = if (hasCheckedItems) {
        colorScheme.surfaceContainerHighest
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
    }
    val resetBorderColor = if (hasCheckedItems) {
        colorScheme.outlineVariant
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.4f)
    }
    val closeBgColor = colorScheme.surfaceContainerHighest
    val closeBorderColor = colorScheme.outlineVariant
    val morphStrokeWidthPx = with(density) { 1.dp.toPx() }
    val morphShape = remember { RoundedCornerShape(50) }

    Box(
        modifier = modifier
            .layout { measurable, _ ->
                val m = smoothstep(0.05f, 0.85f, transitionProgressProvider().coerceIn(0f, 1f))
                val wPx = lerp(resetBtnWidthPx, closeBtnSizePx, m).roundToInt().coerceAtLeast(1)
                val hPx = lerp(resetBtnHeightPx, closeBtnSizePx, m).roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                layout(wPx, hPx) {
                    placeable.placeRelative(0, 0)
                }
            }
            // [ADR-009 / INV-05] 須先套用 slideOutCancelClickable（內含縮放 graphicsLayer 與按壓暗化），再繪製背景與邊框
            .slideOutCancelClickable(
                enabled = morphButtonEnabled,
                shape = morphShape,
                role = Role.Button,
                clickHaptic = if (isCloseRole) {
                    TactileClickFeedback.LightClick
                } else {
                    TactileClickFeedback.ToggleConfirm
                },
                onPressChanged = onPressChanged,
                onClick = {
                    if (isCloseRole) {
                        onClose()
                    } else {
                        onReset()
                    }
                }
            )
            .clip(morphShape)
            .drawBehind {
                val m = smoothstep(0.05f, 0.85f, transitionProgressProvider().coerceIn(0f, 1f))
                val bgColor = lerpColor(resetBgColor, closeBgColor, m)
                val borderColor = lerpColor(resetBorderColor, closeBorderColor, m)
                val corner = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                drawRoundRect(color = bgColor, cornerRadius = corner)
                val half = morphStrokeWidthPx * 0.5f
                val insetRadius = (size.height * 0.5f - half).coerceAtLeast(0f)
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(half, half),
                    size = Size(
                        width = (size.width - morphStrokeWidthPx).coerceAtLeast(0f),
                        height = (size.height - morphStrokeWidthPx).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(insetRadius, insetRadius),
                    style = Stroke(width = morphStrokeWidthPx)
                )
            }
            .semantics {
                contentDescription = morphButtonLabel
            }
            .testTag(if (isCloseRole) "close_info_card_settings_button" else "reset_checklist_button"),
        contentAlignment = Alignment.Center
    ) {
        val resetContentColor = if (hasCheckedItems) {
            colorScheme.onSurface
        } else {
            colorScheme.onSurface.copy(alpha = 0.38f)
        }
        Row(
            modifier = Modifier
                .requiredSize(width = 88.dp, height = 40.dp)
                .clearAndSetSemantics { }
                .graphicsLayer {
                    val m = smoothstep(0.05f, 0.85f, transitionProgressProvider().coerceIn(0f, 1f))
                    val fade = (1f - m / 0.48f).coerceIn(0f, 1f)
                    alpha = fade
                    val s = lerp(0.82f, 1f, fade)
                    scaleX = s
                    scaleY = s
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.RestartAlt,
                contentDescription = null,
                tint = resetContentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.action_reset_all),
                style = MaterialTheme.typography.labelLarge,
                color = resetContentColor,
                maxLines = 1
            )
        }

        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null,
            tint = colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(16.dp)
                .clearAndSetSemantics { }
                .graphicsLayer {
                    val m = smoothstep(0.05f, 0.85f, transitionProgressProvider().coerceIn(0f, 1f))
                    val fade = ((m - 0.42f) / 0.53f).coerceIn(0f, 1f)
                    alpha = fade
                    val s = lerp(0.60f, 1f, fade)
                    scaleX = s
                    scaleY = s
                    rotationZ = lerp(-90f, 0f, fade)
                }
        )
    }
}
