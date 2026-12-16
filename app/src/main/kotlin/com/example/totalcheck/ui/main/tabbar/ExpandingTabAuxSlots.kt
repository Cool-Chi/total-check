package com.example.totalcheck.ui.main.tabbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ChecklistEntity

@Composable
internal fun DashedTabEmptySlot(
    widthDp: Dp,
    heightDp: Dp,
    visualScaleY: Float = 1f,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val fillColor = colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
    val dashColor = colorScheme.primary.copy(alpha = 0.50f)
    val dashPathEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    Box(
        modifier = modifier
            .width(widthDp)
            .height(heightDp)
            .graphicsLayer {
                scaleY = visualScaleY
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .clip(RoundedCornerShape(50))
            .drawBehind {
                val r = size.height / 2f
                val corner = CornerRadius(r, r)
                drawRoundRect(
                    color = fillColor,
                    cornerRadius = corner
                )
                val strokePx = 1.5.dp.toPx()
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = corner,
                    style = Stroke(
                        width = strokePx,
                        pathEffect = dashPathEffect
                    )
                )
            }
    )
}

@Composable
internal fun InlineEditingChecklistTag(
    checklist: ChecklistEntity,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    metricsHolder: ExpandingTagMetricsHolder,
    onConfirm: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val inputFocusRequester = remember(checklist.id) { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val titleStyle = MaterialTheme.typography.labelLarge.copy(
        fontWeight = FontWeight.Bold,
        color = colorScheme.onPrimaryContainer
    )

    LaunchedEffect(checklist.id) {
        withFrameNanos { }
        inputFocusRequester.requestFocus()
        keyboardController?.show()
    }

    Layout(
        modifier = Modifier.testTag("checklist_tab_editing_${checklist.id}"),
        content = {
            Row(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colorScheme.primaryContainer)
                    .border(2.dp, colorScheme.primary, RoundedCornerShape(50))
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = titleStyle,
                    cursorBrush = SolidColor(colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm() }),
                    modifier = Modifier
                        .widthIn(min = 56.dp, max = 160.dp)
                        .focusRequester(inputFocusRequester)
                        .testTag("checklist_tab_inline_input_${checklist.id}")
                )

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(50))
                        .background(colorScheme.primary)
                        .clickable(onClick = onConfirm)
                        .testTag("checklist_tab_inline_confirm_${checklist.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.cd_save_name),
                        tint = colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    ) { measurables, constraints ->
        val p = measurables[0].measure(constraints)
        metricsHolder.baseWidthPx = p.width.toFloat()
        metricsHolder.expandedWidthPx = p.width.toFloat()
        metricsHolder.pillHeightPx = p.height
        layout(p.width, p.height) {
            p.placeRelative(0, 0)
        }
    }
}
