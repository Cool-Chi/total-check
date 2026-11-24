package com.example.totalcheck.ui.main

import androidx.annotation.ColorInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.ColorPresetSwatch
import com.example.totalcheck.ui.theme.ThemeColorDerivation
import kotlin.math.abs

private enum class ThemeColorEditRole {
    PRIMARY,
    TERTIARY,
}

private val HUE_SPECTRUM_COLORS = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000),
)

@Composable
internal fun CustomizeThemeColorsModalBody(
    modalContent: ChecklistModalContent.CustomizeThemeColors,
    sessionKey: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onExpectImeChange: (Boolean) -> Unit,
    onPrimaryInputFocusedChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onSaveCustomThemeColors: (primaryArgb: Int?, tertiaryArgb: Int?) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var previewDarkTheme by remember(sessionKey) { mutableStateOf(modalContent.isDarkMode) }
    var activeRole by remember(sessionKey) { mutableStateOf(ThemeColorEditRole.PRIMARY) }
    var draftPrimaryArgb by remember(sessionKey) { mutableStateOf(modalContent.initialPrimaryArgb) }
    var draftTertiaryArgb by remember(sessionKey) { mutableStateOf(modalContent.initialTertiaryArgb) }

    fun effectiveSeedArgb(role: ThemeColorEditRole, primary: Int?, tertiary: Int?): Int {
        return when (role) {
            ThemeColorEditRole.PRIMARY -> primary ?: ThemeColorDerivation.DEFAULT_PRIMARY_DARK_ARGB
            ThemeColorEditRole.TERTIARY -> tertiary ?: ThemeColorDerivation.DEFAULT_TERTIARY_DARK_ARGB
        }
    }

    val initialSeed = remember(sessionKey) {
        effectiveSeedArgb(ThemeColorEditRole.PRIMARY, modalContent.initialPrimaryArgb, modalContent.initialTertiaryArgb)
    }
    val initialHsv = remember(sessionKey) { ThemeColorDerivation.argbToHsv(initialSeed) }

    var hue by remember(sessionKey) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(sessionKey) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(sessionKey) { mutableFloatStateOf(initialHsv[2]) }
    var hexText by remember(sessionKey) { mutableStateOf(ThemeColorDerivation.formatHexDigitsOnly(initialSeed)) }
    var isHexInputFocused by remember(sessionKey) { mutableStateOf(false) }
    var isHexInvalid by remember(sessionKey) { mutableStateOf(false) }

    fun loadRoleIntoPicker(role: ThemeColorEditRole, primary: Int?, tertiary: Int?) {
        val seed = effectiveSeedArgb(role, primary, tertiary)
        val hsv = ThemeColorDerivation.argbToHsv(seed)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        hexText = ThemeColorDerivation.formatHexDigitsOnly(seed)
        isHexInvalid = false
    }

    fun applySeedToActiveRole(@ColorInt seedArgb: Int?, syncHsv: Boolean) {
        when (activeRole) {
            ThemeColorEditRole.PRIMARY -> draftPrimaryArgb = seedArgb
            ThemeColorEditRole.TERTIARY -> draftTertiaryArgb = seedArgb
        }
        val effective = seedArgb ?: effectiveSeedArgb(activeRole, null, null)
        if (syncHsv) {
            val hsv = ThemeColorDerivation.argbToHsv(effective)
            hue = hsv[0]
            saturation = hsv[1]
            brightness = hsv[2]
        }
        if (!isHexInputFocused) {
            hexText = ThemeColorDerivation.formatHexDigitsOnly(effective)
            isHexInvalid = false
        }
    }

    val previewColorScheme = remember(previewDarkTheme, draftPrimaryArgb, draftTertiaryArgb) {
        ThemeColorDerivation.buildColorScheme(
            darkTheme = previewDarkTheme,
            customPrimaryArgb = draftPrimaryArgb,
            customTertiaryArgb = draftTertiaryArgb,
        )
    }

    val hasAnyDraftCustom = draftPrimaryArgb != null || draftTertiaryArgb != null
    val activePresets = if (activeRole == ThemeColorEditRole.PRIMARY) {
        ThemeColorDerivation.PRIMARY_PRESETS
    } else {
        ThemeColorDerivation.TERTIARY_PRESETS
    }
    val activeRoleRawDraft = if (activeRole == ThemeColorEditRole.PRIMARY) draftPrimaryArgb else draftTertiaryArgb
    val activeEffectiveArgb = effectiveSeedArgb(activeRole, draftPrimaryArgb, draftTertiaryArgb)

    LaunchedEffect(isHexInputFocused) {
        onPrimaryInputFocusedChange(isHexInputFocused)
        onExpectImeChange(isHexInputFocused)
    }

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = true,
        confirmEnabled = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        animateSize = false,
        headerContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.color_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TactileIconButton(
                        onClick = { previewDarkTheme = !previewDarkTheme },
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        shape = RoundedCornerShape(12.dp),
                        containerColor = colorScheme.surfaceContainerHighest,
                        contentColor = previewColorScheme.primary,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("color_picker_preview_mode_toggle")
                    ) {
                        Icon(
                            imageVector = if (previewDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = stringResource(
                                if (previewDarkTheme) {
                                    R.string.cd_color_picker_preview_light
                                } else {
                                    R.string.cd_color_picker_preview_dark
                                }
                            ),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    TactileIconButton(
                        onClick = {
                            draftPrimaryArgb = null
                            draftTertiaryArgb = null
                            loadRoleIntoPicker(activeRole, null, null)
                        },
                        enabled = hasAnyDraftCustom,
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        shape = RoundedCornerShape(12.dp),
                        containerColor = colorScheme.surfaceContainerHighest,
                        contentColor = if (hasAnyDraftCustom) {
                            colorScheme.onSurfaceVariant
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(
                            1.dp,
                            colorScheme.outlineVariant.copy(alpha = if (hasAnyDraftCustom) 0.7f else 0.3f)
                        ),
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("color_picker_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.cd_color_picker_reset_defaults),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(14.dp))
            val confirmBtnColor by animateColorAsState(
                targetValue = previewColorScheme.primary,
                animationSpec = tween(if (isReducedMotion) 1 else 150),
                label = "colorPickerConfirmBg"
            )
            val confirmTextColor by animateColorAsState(
                targetValue = previewColorScheme.onPrimary,
                animationSpec = tween(if (isReducedMotion) 1 else 150),
                label = "colorPickerConfirmFg"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileTextButton(
                    onClick = { if (isOpen) onRequestClose(true) },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(1) }
                        .testTag("modal_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                TactileButton(
                    onClick = {
                        if (!isOpen) return@TactileButton
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onSaveCustomThemeColors(draftPrimaryArgb, draftTertiaryArgb)
                    },
                    clickHaptic = TactileClickFeedback.ToggleConfirm,
                    shape = RoundedCornerShape(50),
                    containerColor = confirmBtnColor,
                    contentColor = confirmTextColor,
                    modifier = Modifier
                        .focusRequester(confirmFocus)
                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(2) }
                        .testTag("color_picker_apply_button")
                ) {
                    Text(
                        text = stringResource(R.string.color_picker_action_apply),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { onFocusIndexChanged ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 迷你主畫面即時預覽視窗
            MiniAppColorPreviewWindow(
                previewScheme = previewColorScheme,
                isDarkPreview = previewDarkTheme,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("color_picker_live_preview")
            )

            // 若目前為動態取色模式，溫和提示儲存後將自動切換為自訂配色
            AnimatedVisibility(
                visible = modalContent.useDynamicColor,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("color_picker_dynamic_notice")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = previewColorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.color_picker_dynamic_override_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2. 主強調色 ⇄ 待備強調色 角色液態分頁列（UI-38）
            val activeIndicatorColor by animateColorAsState(
                targetValue = if (activeRole == ThemeColorEditRole.PRIMARY) {
                    previewColorScheme.primary
                } else {
                    previewColorScheme.tertiary
                },
                animationSpec = tween(if (isReducedMotion) 1 else 180),
                label = "colorRoleIndicator"
            )
            val activeSelectedContentColor by animateColorAsState(
                targetValue = if (activeRole == ThemeColorEditRole.PRIMARY) {
                    previewColorScheme.onPrimary
                } else {
                    previewColorScheme.onTertiary
                },
                animationSpec = tween(if (isReducedMotion) 1 else 180),
                label = "colorRoleIndicatorText"
            )
            LiquidTabBar(
                labels = listOf(
                    stringResource(R.string.color_picker_role_primary),
                    stringResource(R.string.color_picker_role_tertiary),
                ),
                selectedIndex = if (activeRole == ThemeColorEditRole.PRIMARY) 0 else 1,
                onSelect = { idx ->
                    val nextRole = if (idx == 0) ThemeColorEditRole.PRIMARY else ThemeColorEditRole.TERTIARY
                    if (nextRole != activeRole) {
                        activeRole = nextRole
                        isHexInputFocused = false
                        focusManager.clearFocus()
                        loadRoleIntoPicker(nextRole, draftPrimaryArgb, draftTertiaryArgb)
                    }
                },
                indicatorColor = activeIndicatorColor,
                selectedContentColor = activeSelectedContentColor,
                containerColor = colorScheme.surfaceContainer,
                itemContentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("color_picker_role_tabs")
            )

            // 3. 精選預設色票橫列
            PresetSwatchRow(
                presets = activePresets,
                selectedArgb = activeEffectiveArgb,
                isUsingDefault = activeRoleRawDraft == null,
                isReducedMotion = isReducedMotion,
                onSelectPreset = { preset ->
                    focusManager.clearFocus()
                    isHexInputFocused = false
                    if (preset.isDefault) {
                        applySeedToActiveRole(null, syncHsv = true)
                    } else {
                        applySeedToActiveRole(preset.argb, syncHsv = true)
                    }
                }
            )

            // 4. 二維 HSV 飽和／明度方塊
            HsvSaturationValuePad(
                hue = hue,
                saturation = saturation,
                brightness = brightness,
                selectedColor = Color(activeEffectiveArgb),
                onChange = { newSat, newVal ->
                    if (isHexInputFocused) {
                        isHexInputFocused = false
                        focusManager.clearFocus()
                    }
                    saturation = newSat
                    brightness = newVal
                    val argb = ThemeColorDerivation.hsvToArgb(hue, newSat, newVal)
                    applySeedToActiveRole(argb, syncHsv = false)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .testTag("color_picker_sv_pad")
            )

            // 5. 連續色相光譜滑桿（附節流刻度觸覺回饋）
            HueSpectrumSlider(
                hue = hue,
                onHueChange = { newHue ->
                    if (isHexInputFocused) {
                        isHexInputFocused = false
                        focusManager.clearFocus()
                    }
                    hue = newHue
                    val argb = ThemeColorDerivation.hsvToArgb(newHue, saturation, brightness)
                    applySeedToActiveRole(argb, syncHsv = false)
                },
                onHueStepTick = { tactileHaptics.performWheelTick() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("color_picker_hue_slider")
            )

            // 6. Hex 色碼直輸與一鍵貼上列
            HexColorInputRow(
                hexDigits = hexText,
                currentColor = Color(activeEffectiveArgb),
                activeAccentColor = activeIndicatorColor,
                isInvalid = isHexInvalid,
                focusRequester = primaryFocus,
                onFocusedChanged = { focused ->
                    isHexInputFocused = focused
                    if (focused) {
                        onFocusIndexChanged(0)
                    } else {
                        // 失焦時若不完整則回補為目前有效色碼
                        val parsed = ThemeColorDerivation.parseHexOrNull(hexText)
                        if (parsed == null) {
                            hexText = ThemeColorDerivation.formatHexDigitsOnly(activeEffectiveArgb)
                            isHexInvalid = false
                        }
                    }
                },
                onHexChanged = { raw ->
                    val filtered = raw
                        .removePrefix("#")
                        .uppercase()
                        .filter { ch -> ch in '0'..'9' || ch in 'A'..'F' }
                        .take(6)
                    hexText = filtered
                    val parsed = ThemeColorDerivation.parseHexOrNull(filtered)
                    if (parsed != null) {
                        isHexInvalid = false
                        applySeedToActiveRole(parsed, syncHsv = true)
                    } else {
                        isHexInvalid = filtered.isNotEmpty()
                    }
                },
                onDone = {
                    val parsed = ThemeColorDerivation.parseHexOrNull(hexText)
                    if (parsed != null) {
                        isHexInvalid = false
                        applySeedToActiveRole(parsed, syncHsv = true)
                    } else {
                        hexText = ThemeColorDerivation.formatHexDigitsOnly(activeEffectiveArgb)
                        isHexInvalid = false
                    }
                    keyboardController?.hide()
                    focusManager.clearFocus()
                },
                onPasteClick = {
                    val clip = ClipboardHelper.getText(context)
                    val parsed = ThemeColorDerivation.parseHexOrNull(clip)
                    if (parsed != null) {
                        isHexInvalid = false
                        hexText = ThemeColorDerivation.formatHexDigitsOnly(parsed)
                        applySeedToActiveRole(parsed, syncHsv = true)
                        tactileHaptics.performUiToggle()
                    } else {
                        isHexInvalid = true
                        tactileHaptics.performErrorShake()
                    }
                }
            )
        }
    }
}

@Composable
private fun MiniAppColorPreviewWindow(
    previewScheme: ColorScheme,
    isDarkPreview: Boolean,
    modifier: Modifier = Modifier,
) {
    MaterialTheme(colorScheme = previewScheme) {
        val cs = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.surface,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f)),
            modifier = modifier
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                // 迷你頂部頁籤列 + 模式徽章
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.primaryContainer,
                            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = stringResource(R.string.color_picker_preview_tab_primary),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = stringResource(R.string.color_picker_preview_tab_secondary),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(
                            if (isDarkPreview) {
                                R.string.color_picker_preview_badge_dark
                            } else {
                                R.string.color_picker_preview_badge_light
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = cs.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }

                // 迷你清單資訊卡
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.progress_left_count, 1),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = cs.tertiary
                                )
                                Text(
                                    text = stringResource(R.string.progress_total_count, 2),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = cs.onSurfaceVariant
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(cs.tertiaryContainer)
                                        .border(0.8.dp, cs.tertiary.copy(alpha = 0.5f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = null,
                                        tint = cs.onTertiaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(cs.primaryContainer)
                                        .border(0.8.dp, cs.primary.copy(alpha = 0.5f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Notifications,
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        // 迷你雙段進度條（左段待備強調色、右段完成強調示意）
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(50))
                                    .background(cs.tertiary)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(50))
                                    .background(cs.surfaceContainerHighest)
                            )
                        }
                    }
                }

                // 迷你項目卡片 1：待備項目（待備指示條＋待備膠囊）
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(50))
                                .background(cs.tertiary)
                        )
                        Text(
                            text = stringResource(R.string.color_picker_preview_item_unchecked),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.tertiaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.status_unchecked),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = cs.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // 迷你項目卡片 2：自動復原＋已備項目（主色外框＋主色指示條＋已備膠囊）
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.2.dp, cs.primary.copy(alpha = 0.78f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(50))
                                .background(cs.primary)
                        )
                        Text(
                            text = stringResource(R.string.color_picker_preview_item_auto_restore),
                            style = MaterialTheme.typography.bodySmall.copy(
                                textDecoration = TextDecoration.LineThrough
                            ),
                            color = cs.onSurface.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(10.dp)
                                )
                                Text(
                                    text = stringResource(R.string.status_checked),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetSwatchRow(
    presets: List<ColorPresetSwatch>,
    @ColorInt selectedArgb: Int,
    isUsingDefault: Boolean,
    isReducedMotion: Boolean,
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
            val swatchColor = Color(preset.argb)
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
                            tint = if (lum > 0.62f) Color(0xFF0F172A) else Color.White,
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
private fun HsvSaturationValuePad(
    hue: Float,
    saturation: Float,
    brightness: Float,
    selectedColor: Color,
    onChange: (saturation: Float, brightness: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val onChangeState = rememberUpdatedState(onChange)
    val pureHueColor = remember(hue) {
        Color(ThemeColorDerivation.hsvToArgb(hue, 1f, 1f))
    }
    val padDescription = stringResource(R.string.cd_color_picker_sv_pad)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .semantics { contentDescription = padDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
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
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 水平：純白 -> 當前純色相（飽和度）
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White, pureHueColor)
                )
            )
            // 垂直：透明 -> 純黑（明度）
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black)
                )
            )

            val cx = (saturation.coerceIn(0f, 1f) * size.width)
            val cy = ((1f - brightness.coerceIn(0f, 1f)) * size.height)
            val center = Offset(cx, cy)
            val outerRadius = 11.dp.toPx()

            drawCircle(
                color = Color.Black.copy(alpha = 0.42f),
                radius = outerRadius + 1.5.dp.toPx(),
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = selectedColor,
                radius = outerRadius - 2.dp.toPx(),
                center = center
            )
            drawCircle(
                color = Color.White,
                radius = outerRadius,
                center = center,
                style = Stroke(width = 2.5.dp.toPx())
            )
        }
    }
}

@Composable
private fun HueSpectrumSlider(
    hue: Float,
    onHueChange: (Float) -> Unit,
    onHueStepTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val onHueChangeState = rememberUpdatedState(onHueChange)
    val onHueStepTickState = rememberUpdatedState(onHueStepTick)
    val hueDescription = stringResource(R.string.cd_color_picker_hue_slider)
    var lastTickBucket by remember { mutableIntStateOf((hue / 18f).toInt()) }

    Box(
        modifier = modifier
            .height(34.dp)
            .semantics { contentDescription = hueDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val padPx = 12.dp.toPx()
                    val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                    fun computeHue(x: Float): Float {
                        return (((x - padPx) / usableW).coerceIn(0f, 1f) * 359.5f)
                    }
                    val firstHue = computeHue(down.position.x)
                    lastTickBucket = (firstHue / 18f).toInt()
                    onHueStepTickState.value()
                    onHueChangeState.value(firstHue)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val nextHue = computeHue(change.position.x)
                        val bucket = (nextHue / 18f).toInt()
                        if (abs(bucket - lastTickBucket) >= 1) {
                            lastTickBucket = bucket
                            onHueStepTickState.value()
                        }
                        onHueChangeState.value(nextHue)
                        if (!change.pressed) break
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 12.dp.toPx()
            val trackHeight = 16.dp.toPx()
            val trackTop = (size.height - trackHeight) / 2f
            val trackWidth = (size.width - padPx * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = HUE_SPECTRUM_COLORS,
                    startX = padPx,
                    endX = padPx + trackWidth,
                ),
                topLeft = Offset(padPx, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = corner
            )
            drawRoundRect(
                color = colorScheme.outlineVariant.copy(alpha = 0.65f),
                topLeft = Offset(padPx, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx())
            )

            val thumbX = padPx + (hue.coerceIn(0f, 360f) / 360f) * trackWidth
            val thumbCenter = Offset(thumbX, size.height / 2f)
            val pureHueColor = Color(ThemeColorDerivation.hsvToArgb(hue, 1f, 1f))
            val thumbRadius = 11.5.dp.toPx()

            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = thumbRadius + 1.5.dp.toPx(),
                center = thumbCenter,
                style = Stroke(width = 1.8.dp.toPx())
            )
            drawCircle(
                color = pureHueColor,
                radius = thumbRadius - 2.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = thumbCenter,
                style = Stroke(width = 2.6.dp.toPx())
            )
        }
    }
}

@Composable
private fun HexColorInputRow(
    hexDigits: String,
    currentColor: Color,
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
                    .background(currentColor)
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
