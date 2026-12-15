package com.example.totalcheck.ui.theme

import androidx.annotation.ColorInt
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.totalcheck.data.theme.ThemeColorMath

@Immutable
data class DerivedAccentTokens(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
)

@Immutable
data class ColorPresetSwatch(
    @ColorInt val argb: Int,
    val isDefault: Boolean = false,
)

/**
 * 純離線雙軌自訂色彩推導引擎之 Compose 薄封裝：
 * 所有 ARGB 色盤數學、HSV/HSL 轉換與 WCAG >= 4.2 對比推導皆委派至 [ThemeColorMath]，
 * 本物件負責轉換為 Compose [Color] 與 Material 3 [ColorScheme]。
 */
object ThemeColorDerivation {

    val DEFAULT_PRIMARY_DARK_ARGB: Int = ThemeColorMath.DEFAULT_PRIMARY_DARK_ARGB
    val DEFAULT_PRIMARY_LIGHT_ARGB: Int = ThemeColorMath.DEFAULT_PRIMARY_LIGHT_ARGB
    val DEFAULT_TERTIARY_DARK_ARGB: Int = ThemeColorMath.DEFAULT_TERTIARY_DARK_ARGB
    val DEFAULT_TERTIARY_LIGHT_ARGB: Int = ThemeColorMath.DEFAULT_TERTIARY_LIGHT_ARGB

    /** 主強調色精選預設色票（首位為 TotalCheck 原生電光青） */
    val PRIMARY_PRESETS: List<ColorPresetSwatch> = ThemeColorMath.PRIMARY_PRESETS.mapIndexed { index, argb ->
        ColorPresetSwatch(argb = argb, isDefault = index == 0)
    }

    /** 待備強調色精選預設色票（首位為 TotalCheck 原生琥珀橘） */
    val TERTIARY_PRESETS: List<ColorPresetSwatch> = ThemeColorMath.TERTIARY_PRESETS.mapIndexed { index, argb ->
        ColorPresetSwatch(argb = argb, isDefault = index == 0)
    }

    fun buildColorScheme(
        darkTheme: Boolean,
        @ColorInt customPrimaryArgb: Int?,
        @ColorInt customTertiaryArgb: Int?,
    ): ColorScheme {
        val base = if (darkTheme) CuratedDarkColorScheme else CuratedLightColorScheme
        if (customPrimaryArgb == null && customTertiaryArgb == null) {
            return base
        }

        val primaryTokens = customPrimaryArgb?.let { deriveAccentTokens(it, darkTheme) }
        val tertiaryTokens = customTertiaryArgb?.let { deriveAccentTokens(it, darkTheme) }

        return base.copy(
            primary = primaryTokens?.accent ?: base.primary,
            onPrimary = primaryTokens?.onAccent ?: base.onPrimary,
            primaryContainer = primaryTokens?.container ?: base.primaryContainer,
            onPrimaryContainer = primaryTokens?.onContainer ?: base.onPrimaryContainer,
            secondary = tertiaryTokens?.accent ?: base.secondary,
            onSecondary = tertiaryTokens?.onAccent ?: base.onSecondary,
            secondaryContainer = tertiaryTokens?.container ?: base.secondaryContainer,
            onSecondaryContainer = tertiaryTokens?.onContainer ?: base.onSecondaryContainer,
            tertiary = tertiaryTokens?.accent ?: base.tertiary,
            onTertiary = tertiaryTokens?.onAccent ?: base.onTertiary,
            tertiaryContainer = tertiaryTokens?.container ?: base.tertiaryContainer,
            onTertiaryContainer = tertiaryTokens?.onContainer ?: base.onTertiaryContainer,
        )
    }

    fun deriveAccentTokens(
        @ColorInt seedArgb: Int,
        darkTheme: Boolean,
    ): DerivedAccentTokens {
        val derived = ThemeColorMath.deriveAccentPalette(seedArgb = seedArgb, darkTheme = darkTheme)
        return DerivedAccentTokens(
            accent = Color(derived.accent),
            onAccent = Color(derived.onAccent),
            container = Color(derived.container),
            onContainer = Color(derived.onContainer),
        )
    }

    @ColorInt
    fun normalizeOpaqueArgb(@ColorInt argb: Int): Int {
        return ThemeColorMath.normalizeOpaqueArgb(argb)
    }

    fun formatHex(@ColorInt argb: Int): String {
        return ThemeColorMath.formatHex(argb)
    }

    fun formatHexDigitsOnly(@ColorInt argb: Int): String {
        return ThemeColorMath.formatHexDigitsOnly(argb)
    }

    @ColorInt
    fun parseHexOrNull(raw: String?): Int? {
        return ThemeColorMath.parseHexOrNull(raw)
    }

    fun argbToHsv(@ColorInt argb: Int): FloatArray {
        return ThemeColorMath.argbToHsv(argb)
    }

    @ColorInt
    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        return ThemeColorMath.hsvToArgb(hue, saturation, value)
    }
}
