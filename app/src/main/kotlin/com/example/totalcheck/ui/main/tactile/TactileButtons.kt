package com.example.totalcheck.ui.main.tactile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun TactileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(50),
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    disabledContainerColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
    sinkScale: Float = PRESS_SINK_SCALE,
    longPressTimeoutMs: Long? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onPressChanged: ((Boolean) -> Unit)? = null,
    clickHaptic: TactileClickFeedback = TactileClickFeedback.LightClick,
    content: @Composable RowScope.() -> Unit
) {
    val resolvedContainer = if (enabled) containerColor else disabledContainerColor
    val resolvedContent = if (enabled) contentColor else disabledContentColor
    Surface(
        modifier = modifier
            .defaultMinSize(minWidth = 58.dp, minHeight = 40.dp)
            .slideOutCancelClickable(
                enabled = enabled,
                shape = shape,
                role = Role.Button,
                sinkScale = sinkScale,
                longPressTimeoutMs = longPressTimeoutMs,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onPressChanged = onPressChanged,
                clickHaptic = clickHaptic,
                onClick = onClick
            ),
        shape = shape,
        color = resolvedContainer,
        contentColor = resolvedContent,
        border = border
    ) {
        ProvideTextStyle(value = MaterialTheme.typography.labelLarge) {
            Row(
                modifier = Modifier.padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
fun TactileTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(50),
    contentColor: Color = MaterialTheme.colorScheme.primary,
    disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    clickHaptic: TactileClickFeedback = TactileClickFeedback.LightClick,
    content: @Composable RowScope.() -> Unit
) {
    val resolvedContent = if (enabled) contentColor else disabledContentColor
    CompositionLocalProvider(LocalContentColor provides resolvedContent) {
        ProvideTextStyle(value = MaterialTheme.typography.labelLarge) {
            Row(
                modifier = modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    .slideOutCancelClickable(
                        enabled = enabled,
                        shape = shape,
                        role = Role.Button,
                        clickHaptic = clickHaptic,
                        onClick = onClick
                    )
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

@Composable
fun TactileIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    containerColor: Color = Color.Transparent,
    contentColor: Color = LocalContentColor.current,
    disabledContainerColor: Color = Color.Transparent,
    disabledContentColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    border: BorderStroke? = null,
    sinkScale: Float = PRESS_SINK_SCALE,
    longPressTimeoutMs: Long? = null,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickWithLocalOffset: ((Offset) -> Unit)? = null,
    onPressChanged: ((Boolean) -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    onPressCancelled: (() -> Unit)? = null,
    onClickWithLocalOffset: ((Offset) -> Unit)? = null,
    clickHaptic: TactileClickFeedback = TactileClickFeedback.LightClick,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedContainer = if (enabled) containerColor else disabledContainerColor
    val resolvedContent = if (enabled) contentColor else disabledContentColor
    Surface(
        modifier = modifier
            .slideOutCancelClickable(
                enabled = enabled,
                shape = shape,
                role = Role.Button,
                sinkScale = sinkScale,
                longPressTimeoutMs = longPressTimeoutMs,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onLongClickWithLocalOffset = onLongClickWithLocalOffset,
                onPressChanged = onPressChanged,
                onPressDown = onPressDown,
                onPressCancelled = onPressCancelled,
                onClickWithLocalOffset = onClickWithLocalOffset,
                clickHaptic = clickHaptic,
                onClick = onClick
            ),
        shape = shape,
        color = resolvedContainer,
        contentColor = resolvedContent,
        border = border
    ) {
        Box(
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}
