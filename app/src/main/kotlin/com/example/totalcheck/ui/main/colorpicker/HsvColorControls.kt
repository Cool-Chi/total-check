package com.example.totalcheck.ui.main.colorpicker

import androidx.annotation.ColorInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.ColorPresetSwatch
import com.example.totalcheck.ui.theme.ThemeColorDerivation
import kotlin.math.abs
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

private class HueTickBucketHolder(var value: Int)

@Composable
internal fun PresetSwatchRow(
    presets: List<ColorPresetSwatch>,
    @ColorInt selectedArgb: Int,
    isUsingDefault: Boolean,
    isReducedMotion: Boolean,
    lightSwatchCheckmarkColor: Color,
    onSelectPreset: (ColorPresetSwatch) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("color_picker_presets_row"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEachIndexed { index, preset ->
            val isSelected = if (preset.isDefault) {
                isUsingDefault || (selectedArgb and 0xFFFFFF) == (preset.argb and 0xFFFFFF)
            } else {
                !isUsingDefault && (selectedArgb and 0xFFFFFF) == (preset.argb and 0xFFFFFF)
            }
            val ringScale by animateFloatAsState(
                targetValue = if (isSelected) 1.08f else 1f,
                animationSpec = if (isReducedMotion) tween(1) else spring(dampingRatio = 0.65f, stiffness = 420f),
                label = "swatchScale_$index"
            )
            val swatchColor = remember(preset.argb) { Color(preset.argb) }
            val swatchHex = remember(preset.argb) { ThemeColorDerivation.formatHex(preset.argb) }
            val swatchDesc = if (preset.isDefault) {
                stringResource(R.string.cd_color_picker_preset_default, swatchHex)
            } else {
                stringResource(R.string.cd_color_picker_preset_color, swatchHex)
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        scaleX = ringScale
                        scaleY = ringScale
                    }
                    .slideOutCancelClickable(
                        shape = CircleShape,
                        role = Role.RadioButton,
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        onClick = { onSelectPreset(preset) }
                    )
                    .semantics { contentDescription = swatchDesc }
                    .testTag("color_picker_preset_$index"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isSelected) 32.dp else 28.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = if (isSelected) 2.2.dp else 1.dp,
                            color = if (isSelected) {
                                colorScheme.onSurface
                            } else {
                                colorScheme.outlineVariant.copy(alpha = 0.7f)
                            },
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        val lum = 0.299f * swatchColor.red + 0.587f * swatchColor.green + 0.114f * swatchColor.blue
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (lum > 0.62f) lightSwatchCheckmarkColor else Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (preset.isDefault) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.9f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HsvSaturationValuePad(
    hueProvider: () -> Float,
    saturationProvider: () -> Float,
    brightnessProvider: () -> Float,
    selectedColorProvider: () -> Color,
    onDragStateChange: (Boolean) -> Unit,
    onChange: (saturation: Float, brightness: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val onChangeState = rememberUpdatedState(onChange)
    val onDragStateChangeState = rememberUpdatedState(onDragStateChange)
    val padDescription = stringResource(R.string.cd_color_picker_sv_pad)
    val valueGradientBrush = remember {
        Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black))
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .semantics { contentDescription = padDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onDragStateChangeState.value(true)
                    try {
                        tactileHaptics.performUiClick()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        onChangeState.value(
                            (down.position.x / w).coerceIn(0f, 1f),
                            (1f - down.position.y / h).coerceIn(0f, 1f),
                        )
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            onChangeState.value(
                                (change.position.x / w).coerceIn(0f, 1f),
                                (1f - change.position.y / h).coerceIn(0f, 1f),
                            )
                            if (!change.pressed) break
                        }
                    } finally {
                        onDragStateChangeState.value(false)
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val pureHueColor = Color(ThemeColorDerivation.hsvToArgb(hueProvider(), 1f, 1f))
                    val saturationBrush = Brush.horizontalGradient(
                        colors = listOf(Color.White, pureHueColor)
                    )
                    val outerRadius = 11.dp.toPx()
                    val outerShadowRadius = outerRadius + 1.5.dp.toPx()
                    val innerFillRadius = outerRadius - 2.dp.toPx()
                    val shadowStroke = Stroke(width = 2.dp.toPx())
                    val ringStroke = Stroke(width = 2.5.dp.toPx())
                    val shadowColor = Color.Black.copy(alpha = 0.42f)

                    onDrawBehind {
                        // 水平：純白 -> 當前純色相（飽和度）
                        drawRect(brush = saturationBrush)
                        // 垂直：透明 -> 純黑（明度）
                        drawRect(brush = valueGradientBrush)

                        val cx = saturationProvider().coerceIn(0f, 1f) * size.width
                        val cy = (1f - brightnessProvider().coerceIn(0f, 1f)) * size.height
                        val center = Offset(cx, cy)

                        drawCircle(
                            color = shadowColor,
                            radius = outerShadowRadius,
                            center = center,
                            style = shadowStroke
                        )
                        drawCircle(
                            color = selectedColorProvider(),
                            radius = innerFillRadius,
                            center = center
                        )
                        drawCircle(
                            color = Color.White,
                            radius = outerRadius,
                            center = center,
                            style = ringStroke
                        )
                    }
                }
        )
    }
}

@Composable
internal fun HueSpectrumSlider(
    hueProvider: () -> Float,
    hueSpectrumColors: List<Color>,
    onDragStateChange: (Boolean) -> Unit,
    onHueChange: (Float) -> Unit,
    onHueStepTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val onHueChangeState = rememberUpdatedState(onHueChange)
    val onHueStepTickState = rememberUpdatedState(onHueStepTick)
    val onDragStateChangeState = rememberUpdatedState(onDragStateChange)
    val hueDescription = stringResource(R.string.cd_color_picker_hue_slider)
    val outlineColor = colorScheme.outlineVariant.copy(alpha = 0.65f)
    val tickBucketHolder = remember { HueTickBucketHolder((hueProvider() / 18f).toInt()) }

    Box(
        modifier = modifier
            .height(34.dp)
            .semantics { contentDescription = hueDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onDragStateChangeState.value(true)
                    try {
                        val padPx = 12.dp.toPx()
                        val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                        fun computeHue(x: Float): Float {
                            return (((x - padPx) / usableW).coerceIn(0f, 1f) * 359.5f)
                        }
                        val firstHue = computeHue(down.position.x)
                        tickBucketHolder.value = (firstHue / 18f).toInt()
                        onHueStepTickState.value()
                        onHueChangeState.value(firstHue)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            val nextHue = computeHue(change.position.x)
                            val bucket = (nextHue / 18f).toInt()
                            if (abs(bucket - tickBucketHolder.value) >= 1) {
                                tickBucketHolder.value = bucket
                                onHueStepTickState.value()
                            }
                            onHueChangeState.value(nextHue)
                            if (!change.pressed) break
                        }
                    } finally {
                        onDragStateChangeState.value(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val padPx = 12.dp.toPx()
                    val trackHeight = 16.dp.toPx()
                    val trackTop = (size.height - trackHeight) / 2f
                    val trackWidth = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                    val trackTopLeft = Offset(padPx, trackTop)
                    val trackSize = Size(trackWidth, trackHeight)
                    val spectrumBrush = Brush.horizontalGradient(
                        colors = hueSpectrumColors,
                        startX = padPx,
                        endX = padPx + trackWidth,
                    )
                    val outlineStroke = Stroke(width = 1.dp.toPx())
                    val thumbRadius = 11.5.dp.toPx()
                    val thumbShadowRadius = thumbRadius + 1.5.dp.toPx()
                    val thumbFillRadius = thumbRadius - 2.dp.toPx()
                    val thumbShadowStroke = Stroke(width = 1.8.dp.toPx())
                    val thumbRingStroke = Stroke(width = 2.6.dp.toPx())
                    val thumbShadowColor = Color.Black.copy(alpha = 0.35f)
                    val centerY = size.height / 2f

                    onDrawBehind {
                        drawRoundRect(
                            brush = spectrumBrush,
                            topLeft = trackTopLeft,
                            size = trackSize,
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = outlineColor,
                            topLeft = trackTopLeft,
                            size = trackSize,
                            cornerRadius = corner,
                            style = outlineStroke
                        )

                        val currentHue = hueProvider()
                        val thumbX = padPx + (currentHue.coerceIn(0f, 360f) / 360f) * trackWidth
                        val thumbCenter = Offset(thumbX, centerY)
                        val pureHueColor = Color(ThemeColorDerivation.hsvToArgb(currentHue, 1f, 1f))

                        drawCircle(
                            color = thumbShadowColor,
                            radius = thumbShadowRadius,
                            center = thumbCenter,
                            style = thumbShadowStroke
                        )
                        drawCircle(
                            color = pureHueColor,
                            radius = thumbFillRadius,
                            center = thumbCenter
                        )
                        drawCircle(
                            color = Color.White,
                            radius = thumbRadius,
                            center = thumbCenter,
                            style = thumbRingStroke
                        )
                    }
                }
        )
    }
}

@Composable
internal fun HexColorInputRow(
    hexDigits: String,
    currentColorProvider: () -> Color,
    activeAccentColor: Color,
    isInvalid: Boolean,
    focusRequester: FocusRequester,
    onFocusedChanged: (Boolean) -> Unit,
    onHexChanged: (String) -> Unit,
    onDone: () -> Unit,
    onPasteClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var isFocused by remember { mutableStateOf(false) }

    val borderColor = when {
        isInvalid -> colorScheme.error
        isFocused -> activeAccentColor
        else -> colorScheme.outlineVariant.copy(alpha = 0.78f)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .drawBehind { drawRect(currentColorProvider()) }
                    .border(1.2.dp, colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .testTag("color_picker_current_swatch")
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(if (isFocused || isInvalid) 1.4.dp else 1.dp, borderColor),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "#",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        ),
                        color = colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (hexDigits.isEmpty()) {
                            Text(
                                text = "RRGGBB",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                        BasicTextField(
                            value = hexDigits,
                            onValueChange = onHexChanged,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = colorScheme.onSurface,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp
                            ),
                            cursorBrush = SolidColor(activeAccentColor),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { onDone() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { state ->
                                    isFocused = state.isFocused
                                    onFocusedChanged(state.isFocused)
                                }
                                .testTag("color_picker_hex_input")
                        )
                    }
                }
            }

            TactileIconButton(
                onClick = onPasteClick,
                clickHaptic = TactileClickFeedback.None,
                shape = RoundedCornerShape(14.dp),
                containerColor = colorScheme.surfaceContainerHighest,
                contentColor = colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .size(38.dp)
                    .testTag("color_picker_paste_hex_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = stringResource(R.string.cd_color_picker_paste_hex),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isInvalid,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Text(
                text = stringResource(R.string.color_picker_hex_invalid_hint),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.error,
                modifier = Modifier.padding(start = 48.dp)
            )
        }
    }
}
