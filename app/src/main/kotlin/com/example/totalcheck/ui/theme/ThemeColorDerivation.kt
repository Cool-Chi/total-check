package com.example.totalcheck.ui.theme

import android.graphics.Color as AndroidColor
import androidx.annotation.ColorInt
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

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
 * 純離線雙軌自訂色彩推導引擎：
 * 保留 TotalCheck 原生 OLED 深色與戶外暖白表面層次，依使用者選取之「主強調色」與「待備強調色」
 * 自動計算深淺色模式的高對比主色、容器底色與文字前景色，確保全介面 WCAG 可讀性。
 */
object ThemeColorDerivation {

    val DEFAULT_PRIMARY_DARK_ARGB: Int = DarkPrimary.toArgb()
    val DEFAULT_PRIMARY_LIGHT_ARGB: Int = LightPrimary.toArgb()
    val DEFAULT_TERTIARY_DARK_ARGB: Int = DarkTertiary.toArgb()
    val DEFAULT_TERTIARY_LIGHT_ARGB: Int = LightTertiary.toArgb()

    /** 主強調色精選預設色票（首位為 TotalCheck 原生電光青） */
    val PRIMARY_PRESETS: List<ColorPresetSwatch> = listOf(
        ColorPresetSwatch(0xFF38BDF8.toInt(), isDefault = true), // 電光青（預設）
        ColorPresetSwatch(0xFF10B981.toInt()),                   // 翡翠綠
        ColorPresetSwatch(0xFF6366F1.toInt()),                   // 靛藍紫
        ColorPresetSwatch(0xFFA855F7.toInt()),                   // 薰衣草紫
        ColorPresetSwatch(0xFFEC4899.toInt()),                   // 莓果粉
        ColorPresetSwatch(0xFFF43F5E.toInt()),                   // 珊瑚紅
        ColorPresetSwatch(0xFF14B8A6.toInt()),                   // 湖水青
        ColorPresetSwatch(0xFF3B82F6.toInt()),                   // 晴空藍
    )

    /** 待備強調色精選預設色票（首位為 TotalCheck 原生琥珀橘） */
    val TERTIARY_PRESETS: List<ColorPresetSwatch> = listOf(
        ColorPresetSwatch(0xFFF59E0B.toInt(), isDefault = true), // 琥珀橘（預設）
        ColorPresetSwatch(0xFFF97316.toInt()),                   // 暖陽橙
        ColorPresetSwatch(0xFFEF4444.toInt()),                   // 警示紅
        ColorPresetSwatch(0xFFEC4899.toInt()),                   // 桃紅
        ColorPresetSwatch(0xFFA855F7.toInt()),                   // 紫羅蘭
        ColorPresetSwatch(0xFF22C55E.toInt()),                   // 青檸綠
        ColorPresetSwatch(0xFF06B6D4.toInt()),                   // 冰川青
        ColorPresetSwatch(0xFFEAB308.toInt()),                   // 金盞黃
    )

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
        val opaqueSeed = normalizeOpaqueArgb(seedArgb)
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(opaqueSeed, hsl)
        val hue = hsl[0]
        val sat = hsl[1].coerceIn(0f, 1f)
        val seedLightness = hsl[2].coerceIn(0f, 1f)

        val surfaceRef = if (darkTheme) DarkSurfaceContainerHigh.toArgb() else LightSurfaceContainerHigh.toArgb()
        val accentArgb = resolveReadableAccentArgb(
            hue = hue,
            saturation = sat,
            seedLightness = seedLightness,
            darkTheme = darkTheme,
            surfaceRefArgb = surfaceRef,
        )

        val onAccentDarkCandidate = hslToArgb(
            hue = hue,
            saturation = (sat * 0.75f).coerceIn(0f, 0.78f),
            lightness = 0.11f,
        )
        val onAccentLightCandidate = AndroidColor.WHITE
        val contrastWithDark = ColorUtils.calculateContrast(onAccentDarkCandidate, accentArgb)
        val contrastWithWhite = ColorUtils.calculateContrast(onAccentLightCandidate, accentArgb)
        val onAccentArgb = if (contrastWithWhite >= contrastWithDark) {
            onAccentLightCandidate
        } else {
            onAccentDarkCandidate
        }

        val containerArgb: Int
        val onContainerArgb: Int
        if (darkTheme) {
            containerArgb = hslToArgb(
                hue = hue,
                saturation = (sat * 0.72f).coerceIn(0.14f, 0.72f).coerceAtMost(sat + 0.08f),
                lightness = 0.21f,
            )
            onContainerArgb = hslToArgb(
                hue = hue,
                saturation = (sat * 0.78f).coerceIn(0.12f, 0.86f).coerceAtMost(sat + 0.10f),
                lightness = 0.91f,
            )
        } else {
            containerArgb = hslToArgb(
                hue = hue,
                saturation = (sat * 0.85f).coerceIn(0.14f, 0.88f).coerceAtMost(sat + 0.10f),
                lightness = 0.91f,
            )
            onContainerArgb = hslToArgb(
                hue = hue,
                saturation = (sat * 0.82f).coerceIn(0.14f, 0.84f).coerceAtMost(sat + 0.10f),
                lightness = 0.22f,
            )
        }

        return DerivedAccentTokens(
            accent = Color(accentArgb),
            onAccent = Color(onAccentArgb),
            container = Color(containerArgb),
            onContainer = Color(onContainerArgb),
        )
    }

    private fun resolveReadableAccentArgb(
        hue: Float,
        saturation: Float,
        seedLightness: Float,
        darkTheme: Boolean,
        @ColorInt surfaceRefArgb: Int,
    ): Int {
        val minTargetContrast = 4.2
        val targetLightness = if (darkTheme) {
            seedLightness.coerceIn(0.56f, 0.78f)
        } else {
            seedLightness.coerceIn(0.30f, 0.48f)
        }
        var candidate = hslToArgb(hue, saturation, targetLightness)
        if (ColorUtils.calculateContrast(candidate, surfaceRefArgb) >= minTargetContrast) {
            return candidate
        }

        // 若黃色／青色等高感知亮度色相在淺色底仍偏亮，或在深色底偏暗，逐步微調明度至達成安全對比
        var adjustedL = targetLightness
        val step = if (darkTheme) 0.04f else -0.04f
        repeat(10) {
            adjustedL = (adjustedL + step).coerceIn(0.18f, 0.88f)
            candidate = hslToArgb(hue, saturation, adjustedL)
            if (ColorUtils.calculateContrast(candidate, surfaceRefArgb) >= minTargetContrast) {
                return candidate
            }
        }
        return candidate
    }

    @ColorInt
    fun normalizeOpaqueArgb(@ColorInt argb: Int): Int {
        return argb or (0xFF shl 24)
    }

    fun formatHex(@ColorInt argb: Int): String {
        return String.format("#%06X", argb and 0xFFFFFF)
    }

    fun formatHexDigitsOnly(@ColorInt argb: Int): String {
        return String.format("%06X", argb and 0xFFFFFF)
    }

    @ColorInt
    fun parseHexOrNull(raw: String?): Int? {
        if (raw == null) return null
        val cleaned = raw.trim().removePrefix("#").trim()
        if (cleaned.length != 6) return null
        val rgb = cleaned.toIntOrNull(16) ?: return null
        return normalizeOpaqueArgb(rgb)
    }

    fun argbToHsv(@ColorInt argb: Int): FloatArray {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(normalizeOpaqueArgb(argb), hsv)
        return hsv
    }

    @ColorInt
    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val safeHue = ((hue % 360f) + 360f) % 360f
        return AndroidColor.HSVToColor(
            floatArrayOf(
                safeHue,
                saturation.coerceIn(0f, 1f),
                value.coerceIn(0f, 1f),
            )
        )
    }

    @ColorInt
    private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
        return ColorUtils.HSLToColor(
            floatArrayOf(
                ((hue % 360f) + 360f) % 360f,
                saturation.coerceIn(0f, 1f),
                lightness.coerceIn(0f, 1f),
            )
        )
    }
}
