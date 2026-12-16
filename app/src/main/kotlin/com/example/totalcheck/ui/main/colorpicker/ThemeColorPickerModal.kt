package com.example.totalcheck.ui.main.colorpicker

import androidx.compose.animation.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.input.ClipboardHelper
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.modal.ModalPanelContainer
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.TactileTextButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

// Guard 3 白名單專檔：所有調色盤光譜與亮色對比勾號硬編碼色值集中留存於本檔並以參數注入子元件。
internal val HUE_SPECTRUM_COLORS = listOf(
    Color(0xFFFF0000),
    Color(0xFFFFFF00),
    Color(0xFF00FF00),
    Color(0xFF00FFFF),
    Color(0xFF0000FF),
    Color(0xFFFF00FF),
    Color(0xFFFF0000),
)

internal val LIGHT_SWATCH_CHECKMARK_COLOR = Color(0xFF0F172A)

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
    val tactileHaptics = rememberTactileHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val state = rememberColorPickerState(
        sessionKey = sessionKey,
        initialDarkTheme = modalContent.isDarkMode,
        initialPrimaryArgb = modalContent.initialPrimaryArgb,
        initialTertiaryArgb = modalContent.initialTertiaryArgb,
    )

    LaunchedEffect(state.isHexInputFocused) {
        onPrimaryInputFocusedChange(state.isHexInputFocused)
        onExpectImeChange(state.isHexInputFocused)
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
            ColorPickerHeaderRow(state = state)
        },
        footerContent = { onFocusIndexChanged ->
            ColorPickerFooterRow(
                state = state,
                isOpen = isOpen,
                isReducedMotion = isReducedMotion,
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                onFocusIndexChanged = onFocusIndexChanged,
                onCancel = { onRequestClose(true) },
                onApply = {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                    onSaveCustomThemeColors(state.draftPrimaryArgb, state.draftTertiaryArgb)
                },
            )
        }
    ) { onFocusIndexChanged ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 迷你主畫面即時預覽視窗
            ColorPickerLivePreviewSection(state = state)

            // 若目前為動態取色模式，溫和提示儲存後將自動切換為自訂配色
            ColorPickerDynamicNoticeSection(
                visible = modalContent.useDynamicColor,
                state = state,
            )

            // 2. 主強調色 ⇄ 待備強調色 角色液態分頁列（UI-38）
            ColorRoleTabsSection(
                state = state,
                isReducedMotion = isReducedMotion,
                onRoleSwitched = { focusManager.clearFocus() },
            )

            // 3. 精選預設色票橫列
            ColorPresetSwatchesSection(
                state = state,
                isReducedMotion = isReducedMotion,
                onPresetSelected = { focusManager.clearFocus() },
            )

            // 4. 二維 HSV 飽和／明度方塊（Draw 階段直讀，拖曳不觸發外層重組）
            HsvSaturationValuePad(
                hueProvider = { state.hue },
                saturationProvider = { state.saturation },
                brightnessProvider = { state.brightness },
                selectedColorProvider = { Color(state.activeEffectiveArgb) },
                onDragStateChange = { dragging -> state.setDragging(dragging) },
                onChange = { newSat, newVal ->
                    if (state.updateSvFromPad(newSat, newVal)) {
                        focusManager.clearFocus()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .testTag("color_picker_sv_pad")
            )

            // 5. 連續色相光譜滑桿（附節流刻度觸覺回饋，快取光譜漸層 Brush）
            HueSpectrumSlider(
                hueProvider = { state.hue },
                hueSpectrumColors = HUE_SPECTRUM_COLORS,
                onDragStateChange = { dragging -> state.setDragging(dragging) },
                onHueChange = { newHue ->
                    if (state.updateHueFromSlider(newHue)) {
                        focusManager.clearFocus()
                    }
                },
                onHueStepTick = { tactileHaptics.performWheelTick() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("color_picker_hue_slider")
            )

            // 6. Hex 色碼直輸與一鍵貼上列
            ColorHexInputSection(
                state = state,
                isReducedMotion = isReducedMotion,
                focusRequester = primaryFocus,
                onFocusIndexChanged = onFocusIndexChanged,
                onDone = {
                    state.commitHexOnDone()
                    keyboardController?.hide()
                    focusManager.clearFocus()
                },
                onPasteClick = {
                    val clip = ClipboardHelper.getText(context)
                    if (state.applyPastedHex(clip)) {
                        tactileHaptics.performUiToggle()
                    } else {
                        tactileHaptics.performErrorShake()
                    }
                },
            )
        }
    }
}

@Composable
private fun rememberDragAwareColor(
    target: Color,
    isDragging: Boolean,
    durationMillis: Int,
    isReducedMotion: Boolean,
): Color {
    val animatable = remember { Animatable(target) }
    LaunchedEffect(target, isDragging, isReducedMotion) {
        if (isDragging || isReducedMotion) {
            animatable.snapTo(target)
        } else {
            animatable.animateTo(target, animationSpec = tween(durationMillis))
        }
    }
    return animatable.value
}

@Composable
private fun ColorPickerHeaderRow(
    state: ColorPickerState,
) {
    val colorScheme = MaterialTheme.colorScheme
    val previewDarkTheme = state.previewDarkTheme
    val hasAnyDraftCustom = state.hasAnyDraftCustom
    val previewPrimary = state.previewColorScheme.primary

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
                onClick = { state.togglePreviewDarkTheme() },
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                shape = RoundedCornerShape(12.dp),
                containerColor = colorScheme.surfaceContainerHighest,
                contentColor = previewPrimary,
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
                onClick = { state.resetToDefaults() },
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
}

@Composable
private fun ColorPickerFooterRow(
    state: ColorPickerState,
    isOpen: Boolean,
    isReducedMotion: Boolean,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onFocusIndexChanged: (Int) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    Spacer(modifier = Modifier.height(14.dp))
    val previewScheme = state.previewColorScheme
    val isDragging = state.isDragging
    val confirmBtnColor = rememberDragAwareColor(
        target = previewScheme.primary,
        isDragging = isDragging,
        durationMillis = 150,
        isReducedMotion = isReducedMotion,
    )
    val confirmTextColor = rememberDragAwareColor(
        target = previewScheme.onPrimary,
        isDragging = isDragging,
        durationMillis = 150,
        isReducedMotion = isReducedMotion,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TactileTextButton(
            onClick = { if (isOpen) onCancel() },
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
                onApply()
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

@Composable
private fun ColorPickerLivePreviewSection(
    state: ColorPickerState,
) {
    MiniAppColorPreviewWindow(
        previewScheme = state.previewColorScheme,
        isDarkPreview = state.previewDarkTheme,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("color_picker_live_preview")
    )
}

@Composable
private fun ColorPickerDynamicNoticeSection(
    visible: Boolean,
    state: ColorPickerState,
) {
    val colorScheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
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
                    tint = state.previewColorScheme.primary,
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
}

@Composable
private fun ColorRoleTabsSection(
    state: ColorPickerState,
    isReducedMotion: Boolean,
    onRoleSwitched: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val rolePrimaryLabel = stringResource(R.string.color_picker_role_primary)
    val roleTertiaryLabel = stringResource(R.string.color_picker_role_tertiary)
    val roleLabels = remember(rolePrimaryLabel, roleTertiaryLabel) {
        listOf(rolePrimaryLabel, roleTertiaryLabel)
    }
    val activeIndicatorColor = rememberDragAwareColor(
        target = state.activeRoleAccentColor,
        isDragging = state.isDragging,
        durationMillis = 180,
        isReducedMotion = isReducedMotion,
    )
    val activeSelectedContentColor = rememberDragAwareColor(
        target = state.activeRoleOnAccentColor,
        isDragging = state.isDragging,
        durationMillis = 180,
        isReducedMotion = isReducedMotion,
    )
    LiquidTabBar(
        labels = roleLabels,
        selectedIndex = if (state.activeRole == ThemeColorEditRole.PRIMARY) 0 else 1,
        onSelect = { idx ->
            val nextRole = if (idx == 0) ThemeColorEditRole.PRIMARY else ThemeColorEditRole.TERTIARY
            if (state.selectRole(nextRole)) {
                onRoleSwitched()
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
}

@Composable
private fun ColorPresetSwatchesSection(
    state: ColorPickerState,
    isReducedMotion: Boolean,
    onPresetSelected: () -> Unit,
) {
    PresetSwatchRow(
        presets = state.activePresets,
        selectedArgb = state.activeEffectiveArgb,
        isUsingDefault = state.activeRoleRawDraft == null,
        isReducedMotion = isReducedMotion,
        lightSwatchCheckmarkColor = LIGHT_SWATCH_CHECKMARK_COLOR,
        onSelectPreset = { preset ->
            onPresetSelected()
            state.selectPreset(preset)
        }
    )
}

@Composable
private fun ColorHexInputSection(
    state: ColorPickerState,
    isReducedMotion: Boolean,
    focusRequester: FocusRequester,
    onFocusIndexChanged: (Int) -> Unit,
    onDone: () -> Unit,
    onPasteClick: () -> Unit,
) {
    val activeAccentColor = rememberDragAwareColor(
        target = state.activeRoleAccentColor,
        isDragging = state.isDragging,
        durationMillis = 180,
        isReducedMotion = isReducedMotion,
    )
    HexColorInputRow(
        hexDigits = state.hexText,
        currentColorProvider = { Color(state.activeEffectiveArgb) },
        activeAccentColor = activeAccentColor,
        isInvalid = state.isHexInvalid,
        focusRequester = focusRequester,
        onFocusedChanged = { focused ->
            state.onHexFocusedChanged(focused)
            if (focused) {
                onFocusIndexChanged(0)
            }
        },
        onHexChanged = { raw -> state.onHexChanged(raw) },
        onDone = onDone,
        onPasteClick = onPasteClick,
    )
}
