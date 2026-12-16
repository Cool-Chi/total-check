package com.example.totalcheck.ui.main.reminder

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlin.math.abs

@Composable
internal fun SmartFourSlotTimeInput(
    sessionKey: Int,
    state: SmartTimeInputState,
    placeholderTime: String,
    hasError: Boolean,
    shakeOffsetPxProvider: () -> Float,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onDigitTyped: (Char) -> Unit,
    onBackspace: () -> Unit,
    onDone: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val displayDigitStyle = MaterialTheme.typography.displaySmall.copy(
        fontSize = 42.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum"
    )
    val hintText = stringResource(R.string.reminder_direct_input_label)
    val errorText = stringResource(R.string.reminder_direct_input_error)
    val cdInput = stringResource(R.string.cd_reminder_direct_input_hint)

    var imeAnchorValue by remember(sessionKey) {
        mutableStateOf(TextFieldValue(text = "0000", selection = TextRange(4)))
    }

    val slotCentersX = remember(sessionKey) { mutableStateListOf(0f, 0f, 0f, 0f) }
    val clampedActiveSlot = state.activeSlotIndex.coerceIn(0, 3)
    val activeCenterX = slotCentersX[clampedActiveSlot]
    val hasMeasuredSlots = activeCenterX > 0f
    var snapFirstIndicator by remember(sessionKey) { mutableStateOf(true) }

    LaunchedEffect(hasMeasuredSlots) {
        if (hasMeasuredSlots && snapFirstIndicator) {
            withFrameNanos { }
            snapFirstIndicator = false
        }
    }

    val animatedIndicatorOffset by animateOffsetAsState(
        targetValue = Offset(x = activeCenterX, y = 0f),
        animationSpec = if (snapFirstIndicator || isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.75f, stiffness = 420f)
        },
        label = "smart_slot_focus_indicator"
    )
    val indicatorAlpha = remember(sessionKey) { Animatable(0f) }
    LaunchedEffect(hasMeasuredSlots, state.isComplete, isReducedMotion) {
        val targetAlpha = if (hasMeasuredSlots && !state.isComplete) 1f else 0f
        if (isReducedMotion || snapFirstIndicator) {
            indicatorAlpha.snapTo(targetAlpha)
        } else {
            indicatorAlpha.animateTo(
                targetValue = targetAlpha,
                animationSpec = tween(durationMillis = 120)
            )
        }
    }

    LaunchedEffect(focusRequester) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val placeholders = remember(placeholderTime) {
        listOf(
            placeholderTime.getOrNull(0)?.toString() ?: "0",
            placeholderTime.getOrNull(1)?.toString() ?: "0",
            placeholderTime.getOrNull(3)?.toString() ?: "0",
            placeholderTime.getOrNull(4)?.toString() ?: "0",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(WHEEL_HEIGHT)
            .graphicsLayer {
                translationX = shakeOffsetPxProvider()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = cdInput }
        ) {
            val primaryColor = colorScheme.primary
            val errorColor = colorScheme.error

            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .drawBehind {
                        val alphaVal = indicatorAlpha.value.coerceIn(0f, 1f)
                        if (hasMeasuredSlots && alphaVal > 0.005f) {
                            val cx = animatedIndicatorOffset.x
                            val pillW = 28.dp.toPx()
                            val pillH = 3.dp.toPx()
                            val pillR = pillH / 2f
                            val pillTop = size.height - pillH
                            val barColor = if (hasError) errorColor else primaryColor
                            drawRoundRect(
                                color = barColor.copy(alpha = alphaVal),
                                topLeft = Offset(cx - pillW * 0.5f, pillTop),
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(pillR, pillR)
                            )
                        }
                    }
            ) {
                SmartDigitSlot(
                    slotIndex = 0,
                    slotState = state.slots[0],
                    placeholderDigit = placeholders[0],
                    isActive = !state.isComplete && state.activeSlotIndex == 0,
                    hasError = hasError && state.activeSlotIndex == 0,
                    displayDigitStyle = displayDigitStyle,
                    isReducedMotion = isReducedMotion,
                    onPositionedCenterX = { cx ->
                        if (abs(slotCentersX[0] - cx) > 0.5f) slotCentersX[0] = cx
                    }
                )
                Spacer(modifier = Modifier.width(4.dp))
                SmartDigitSlot(
                    slotIndex = 1,
                    slotState = state.slots[1],
                    placeholderDigit = placeholders[1],
                    isActive = !state.isComplete && state.activeSlotIndex == 1,
                    hasError = hasError && state.activeSlotIndex == 1,
                    displayDigitStyle = displayDigitStyle,
                    isReducedMotion = isReducedMotion,
                    onPositionedCenterX = { cx ->
                        if (abs(slotCentersX[1] - cx) > 0.5f) slotCentersX[1] = cx
                    }
                )
                Text(
                    text = ":",
                    style = displayDigitStyle,
                    color = if (hasError) colorScheme.error else colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                SmartDigitSlot(
                    slotIndex = 2,
                    slotState = state.slots[2],
                    placeholderDigit = placeholders[2],
                    isActive = !state.isComplete && state.activeSlotIndex == 2,
                    hasError = hasError && state.activeSlotIndex == 2,
                    displayDigitStyle = displayDigitStyle,
                    isReducedMotion = isReducedMotion,
                    onPositionedCenterX = { cx ->
                        if (abs(slotCentersX[2] - cx) > 0.5f) slotCentersX[2] = cx
                    }
                )
                Spacer(modifier = Modifier.width(4.dp))
                SmartDigitSlot(
                    slotIndex = 3,
                    slotState = state.slots[3],
                    placeholderDigit = placeholders[3],
                    isActive = !state.isComplete && state.activeSlotIndex == 3,
                    hasError = hasError && state.activeSlotIndex == 3,
                    displayDigitStyle = displayDigitStyle,
                    isReducedMotion = isReducedMotion,
                    onPositionedCenterX = { cx ->
                        if (abs(slotCentersX[3] - cx) > 0.5f) slotCentersX[3] = cx
                    }
                )
            }

            // Invisible interactive BasicTextField handling IME digit & backspace events cleanly
            BasicTextField(
                value = imeAnchorValue,
                onValueChange = { nextValue ->
                    val oldText = imeAnchorValue.text
                    val newText = nextValue.text
                    when {
                        newText.length < oldText.length -> {
                            onBackspace()
                        }
                        newText.length > oldText.length -> {
                            val extraCount = newText.length - oldText.length
                            val inserted = if (newText.startsWith(oldText)) {
                                newText.substring(oldText.length)
                            } else {
                                var prefix = 0
                                while (prefix < oldText.length && newText[prefix] == oldText[prefix]) {
                                    prefix++
                                }
                                newText.substring(prefix, (prefix + extraCount).coerceAtMost(newText.length))
                            }
                            inserted.filter { it.isDigit() }.forEach { ch ->
                                onDigitTyped(ch)
                            }
                        }
                        newText != oldText -> {
                            newText.filter { it.isDigit() }.lastOrNull()?.let { ch ->
                                onDigitTyped(ch)
                            }
                        }
                    }
                    val nextAnchor = if (oldText == "0000") "00000" else "0000"
                    imeAnchorValue = TextFieldValue(
                        text = nextAnchor,
                        selection = TextRange(nextAnchor.length)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onDone() }
                ),
                cursorBrush = SolidColor(Color.Transparent),
                textStyle = displayDigitStyle.copy(color = Color.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { onFocusChanged(it.isFocused) }
                    .testTag("reminder_direct_time_input")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = if (hasError) errorText else hintText,
            style = MaterialTheme.typography.labelMedium,
            color = if (hasError) colorScheme.error else colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SmartDigitSlot(
    slotIndex: Int,
    slotState: TimeSlotState,
    placeholderDigit: String,
    isActive: Boolean,
    hasError: Boolean,
    displayDigitStyle: TextStyle,
    isReducedMotion: Boolean,
    onPositionedCenterX: (Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val entryScale = remember(slotIndex) { Animatable(1f) }

    LaunchedEffect(slotState.entrySeq, isReducedMotion) {
        if (slotState.digit != null && slotState.entrySeq > 0) {
            if (isReducedMotion) {
                entryScale.snapTo(1f)
            } else {
                entryScale.snapTo(0.75f)
                entryScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.65f,
                        stiffness = 620f,
                        visibilityThreshold = 0.002f
                    )
                )
            }
        } else {
            entryScale.snapTo(1f)
        }
    }

    val targetAlpha = when {
        slotState.digit == null -> 0.28f
        slotState.isAutoZero -> 0.55f
        else -> 1.0f
    }
    val textColor = when {
        hasError -> colorScheme.error
        slotState.digit != null -> colorScheme.primary
        isActive -> colorScheme.primary
        else -> colorScheme.onSurfaceVariant
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(34.dp)
            .onGloballyPositioned { coords ->
                onPositionedCenterX(coords.positionInParent().x + coords.size.width * 0.5f)
            }
            .testTag("reminder_slot_$slotIndex")
    ) {
        Text(
            text = slotState.digit?.toString() ?: placeholderDigit,
            style = displayDigitStyle,
            color = textColor,
            modifier = Modifier.graphicsLayer {
                val sc = entryScale.value
                scaleX = sc
                scaleY = sc
                alpha = targetAlpha
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
        )
    }
}
