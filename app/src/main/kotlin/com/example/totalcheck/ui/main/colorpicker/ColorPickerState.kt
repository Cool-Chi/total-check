package com.example.totalcheck.ui.main.colorpicker

import androidx.annotation.ColorInt
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.totalcheck.ui.theme.ColorPresetSwatch
import com.example.totalcheck.ui.theme.ThemeColorDerivation

internal enum class ThemeColorEditRole {
    PRIMARY,
    TERTIARY,
}

@Stable
internal class ColorPickerState(
    initialDarkTheme: Boolean,
    @ColorInt initialPrimaryArgb: Int?,
    @ColorInt initialTertiaryArgb: Int?,
) {
    var previewDarkTheme by mutableStateOf(initialDarkTheme)
        private set

    var activeRole by mutableStateOf(ThemeColorEditRole.PRIMARY)
        private set

    var draftPrimaryArgb by mutableStateOf(initialPrimaryArgb)
        private set

    var draftTertiaryArgb by mutableStateOf(initialTertiaryArgb)
        private set

    private val initialSeedArgb: Int = effectiveSeedArgb(
        role = ThemeColorEditRole.PRIMARY,
        primary = initialPrimaryArgb,
        tertiary = initialTertiaryArgb,
    )
    private val initialHsv: FloatArray = ThemeColorDerivation.argbToHsv(initialSeedArgb)

    var hue by mutableFloatStateOf(initialHsv[0])
        private set

    var saturation by mutableFloatStateOf(initialHsv[1])
        private set

    var brightness by mutableFloatStateOf(initialHsv[2])
        private set

    var hexText by mutableStateOf(ThemeColorDerivation.formatHexDigitsOnly(initialSeedArgb))
        private set

    var isHexInputFocused by mutableStateOf(false)
        private set

    var isHexInvalid by mutableStateOf(false)
        private set

    var isDragging by mutableStateOf(false)
        private set

    val previewColorScheme: ColorScheme by derivedStateOf {
        ThemeColorDerivation.buildColorScheme(
            darkTheme = previewDarkTheme,
            customPrimaryArgb = draftPrimaryArgb,
            customTertiaryArgb = draftTertiaryArgb,
        )
    }

    val hasAnyDraftCustom: Boolean by derivedStateOf {
        draftPrimaryArgb != null || draftTertiaryArgb != null
    }

    val activePresets: List<ColorPresetSwatch> by derivedStateOf {
        if (activeRole == ThemeColorEditRole.PRIMARY) {
            ThemeColorDerivation.PRIMARY_PRESETS
        } else {
            ThemeColorDerivation.TERTIARY_PRESETS
        }
    }

    val activeRoleRawDraft: Int? by derivedStateOf {
        if (activeRole == ThemeColorEditRole.PRIMARY) {
            draftPrimaryArgb
        } else {
            draftTertiaryArgb
        }
    }

    val activeEffectiveArgb: Int by derivedStateOf {
        effectiveSeedArgb(activeRole, draftPrimaryArgb, draftTertiaryArgb)
    }

    val activeRoleAccentColor: Color by derivedStateOf {
        if (activeRole == ThemeColorEditRole.PRIMARY) {
            previewColorScheme.primary
        } else {
            previewColorScheme.tertiary
        }
    }

    val activeRoleOnAccentColor: Color by derivedStateOf {
        if (activeRole == ThemeColorEditRole.PRIMARY) {
            previewColorScheme.onPrimary
        } else {
            previewColorScheme.onTertiary
        }
    }

    fun togglePreviewDarkTheme() {
        previewDarkTheme = !previewDarkTheme
    }

    fun resetToDefaults() {
        draftPrimaryArgb = null
        draftTertiaryArgb = null
        loadRoleIntoPicker(activeRole, null, null)
    }

    fun selectRole(nextRole: ThemeColorEditRole): Boolean {
        if (nextRole == activeRole) return false
        activeRole = nextRole
        isHexInputFocused = false
        loadRoleIntoPicker(nextRole, draftPrimaryArgb, draftTertiaryArgb)
        return true
    }

    fun selectPreset(preset: ColorPresetSwatch) {
        isHexInputFocused = false
        if (preset.isDefault) {
            applySeedToActiveRole(null, syncHsv = true)
        } else {
            applySeedToActiveRole(preset.argb, syncHsv = true)
        }
    }

    @JvmName("updateDragging")
    fun setDragging(dragging: Boolean) {
        if (isDragging != dragging) {
            isDragging = dragging
        }
    }

    fun updateSvFromPad(newSat: Float, newVal: Float): Boolean {
        val hadHexFocus = isHexInputFocused
        if (hadHexFocus) {
            isHexInputFocused = false
        }
        saturation = newSat
        brightness = newVal
        val argb = ThemeColorDerivation.hsvToArgb(hue, newSat, newVal)
        applySeedToActiveRole(argb, syncHsv = false)
        return hadHexFocus
    }

    fun updateHueFromSlider(newHue: Float): Boolean {
        val hadHexFocus = isHexInputFocused
        if (hadHexFocus) {
            isHexInputFocused = false
        }
        hue = newHue
        val argb = ThemeColorDerivation.hsvToArgb(newHue, saturation, brightness)
        applySeedToActiveRole(argb, syncHsv = false)
        return hadHexFocus
    }

    fun onHexFocusedChanged(focused: Boolean) {
        isHexInputFocused = focused
        if (!focused) {
            // 失焦時若不完整則回補為目前有效色碼
            val parsed = ThemeColorDerivation.parseHexOrNull(hexText)
            if (parsed == null) {
                hexText = ThemeColorDerivation.formatHexDigitsOnly(activeEffectiveArgb)
                isHexInvalid = false
            }
        }
    }

    fun onHexChanged(raw: String) {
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
    }

    fun commitHexOnDone() {
        val parsed = ThemeColorDerivation.parseHexOrNull(hexText)
        if (parsed != null) {
            isHexInvalid = false
            applySeedToActiveRole(parsed, syncHsv = true)
        } else {
            hexText = ThemeColorDerivation.formatHexDigitsOnly(activeEffectiveArgb)
            isHexInvalid = false
        }
    }

    fun applyPastedHex(clipText: String?): Boolean {
        val parsed = ThemeColorDerivation.parseHexOrNull(clipText)
        return if (parsed != null) {
            isHexInvalid = false
            hexText = ThemeColorDerivation.formatHexDigitsOnly(parsed)
            applySeedToActiveRole(parsed, syncHsv = true)
            true
        } else {
            isHexInvalid = true
            false
        }
    }

    private fun effectiveSeedArgb(
        role: ThemeColorEditRole,
        @ColorInt primary: Int?,
        @ColorInt tertiary: Int?,
    ): Int {
        return when (role) {
            ThemeColorEditRole.PRIMARY -> primary ?: ThemeColorDerivation.DEFAULT_PRIMARY_DARK_ARGB
            ThemeColorEditRole.TERTIARY -> tertiary ?: ThemeColorDerivation.DEFAULT_TERTIARY_DARK_ARGB
        }
    }

    private fun loadRoleIntoPicker(
        role: ThemeColorEditRole,
        @ColorInt primary: Int?,
        @ColorInt tertiary: Int?,
    ) {
        val seed = effectiveSeedArgb(role, primary, tertiary)
        val hsv = ThemeColorDerivation.argbToHsv(seed)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        hexText = ThemeColorDerivation.formatHexDigitsOnly(seed)
        isHexInvalid = false
    }

    private fun applySeedToActiveRole(@ColorInt seedArgb: Int?, syncHsv: Boolean) {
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
}

@Composable
internal fun rememberColorPickerState(
    sessionKey: Int,
    initialDarkTheme: Boolean,
    @ColorInt initialPrimaryArgb: Int?,
    @ColorInt initialTertiaryArgb: Int?,
): ColorPickerState {
    return remember(sessionKey) {
        ColorPickerState(
            initialDarkTheme = initialDarkTheme,
            initialPrimaryArgb = initialPrimaryArgb,
            initialTertiaryArgb = initialTertiaryArgb,
        )
    }
}
