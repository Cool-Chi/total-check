package com.example.totalcheck.data.theme

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class DerivedAccentArgb(
    val accent: Int,
    val onAccent: Int,
    val container: Int,
    val onContainer: Int,
)

/**
 * 純 Kotlin ARGB 色彩數學與自訂色盤推導引擎（零 Android / Compose 依賴，支援純 JVM 單元測試）：
 * - 提供 Hex 編解碼、HSV / HSL 轉換、sRGB 相對亮度與 WCAG 對比度計算
 * - 依據深淺色背景自動微調強調色明度至安全對比（>= 4.2），並計算前景色與容器色組
 */
object ThemeColorMath {

    const val DEFAULT_PRIMARY_DARK_ARGB: Int = CorePaletteArgb.DARK_PRIMARY
    const val DEFAULT_PRIMARY_LIGHT_ARGB: Int = CorePaletteArgb.LIGHT_PRIMARY
    const val DEFAULT_TERTIARY_DARK_ARGB: Int = CorePaletteArgb.DARK_TERTIARY
    const val DEFAULT_TERTIARY_LIGHT_ARGB: Int = CorePaletteArgb.LIGHT_TERTIARY

    const val MIN_ACCENT_CONTRAST: Double = 4.2
    private const val OPAQUE_WHITE_ARGB: Int = 0xFFFFFFFF.toInt()
    private const val OPAQUE_BLACK_ARGB: Int = 0xFF000000.toInt()
    private const val ACHROMATIC_SATURATION_EPSILON: Float = 0.01f

    /** 主強調色精選預設色票（首位為 TotalCheck 原生電光青） */
    val PRIMARY_PRESETS: List<Int> = listOf(
        0xFF38BDF8.toInt(), // 電光青（預設）
        0xFF10B981.toInt(), // 翡翠綠
        0xFF6366F1.toInt(), // 靛藍紫
        0xFFA855F7.toInt(), // 薰衣草紫
        0xFFEC4899.toInt(), // 莓果粉
        0xFFF43F5E.toInt(), // 珊瑚紅
        0xFF14B8A6.toInt(), // 湖水青
        0xFF3B82F6.toInt(), // 晴空藍
    )

    /** 待備強調色精選預設色票（首位為 TotalCheck 原生琥珀橘） */
    val TERTIARY_PRESETS: List<Int> = listOf(
        0xFFF59E0B.toInt(), // 琥珀橘（預設）
        0xFFF97316.toInt(), // 暖陽橙
        0xFFEF4444.toInt(), // 警示紅
        0xFFEC4899.toInt(), // 桃紅
        0xFFA855F7.toInt(), // 紫羅蘭
        0xFF22C55E.toInt(), // 青檸綠
        0xFF06B6D4.toInt(), // 冰川青
        0xFFEAB308.toInt(), // 金盞黃
    )

    fun normalizeOpaqueArgb(argb: Int): Int {
        return argb or (0xFF shl 24)
    }

    fun formatHex(argb: Int): String {
        return String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
    }

    fun formatHexDigitsOnly(argb: Int): String {
        return String.format(Locale.US, "%06X", argb and 0xFFFFFF)
    }

    fun parseHexOrNull(raw: String?): Int? {
        if (raw == null) return null
        val cleaned = raw.trim().removePrefix("#").trim()
        if (cleaned.length != 6) return null
        for (ch in cleaned) {
            val isHex = (ch in '0'..'9') || (ch in 'a'..'f') || (ch in 'A'..'F')
            if (!isHex) return null
        }
        val rgb = cleaned.toIntOrNull(16) ?: return null
        return normalizeOpaqueArgb(rgb)
    }

    fun argbToHsv(argb: Int): FloatArray {
        val opaque = normalizeOpaqueArgb(argb)
        val r = ((opaque shr 16) and 0xFF) / 255f
        val g = ((opaque shr 8) and 0xFF) / 255f
        val b = (opaque and 0xFF) / 255f

        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val delta = maxVal - minVal

        val hue = when {
            delta == 0f -> 0f
            maxVal == r -> 60f * (((g - b) / delta) % 6f)
            maxVal == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val normalizedHue = normalizeHue(hue)
        val saturation = if (maxVal == 0f) 0f else (delta / maxVal).coerceIn(0f, 1f)
        val value = maxVal.coerceIn(0f, 1f)
        return floatArrayOf(normalizedHue, saturation, value)
    }

    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val safeHue = normalizeHue(hue)
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)

        val c = v * s
        val x = c * (1f - abs((safeHue / 60f) % 2f - 1f))
        val m = v - c

        val r1: Float
        val g1: Float
        val b1: Float
        when ((safeHue / 60f).toInt()) {
            0 -> {
                r1 = c
                g1 = x
                b1 = 0f
            }
            1 -> {
                r1 = x
                g1 = c
                b1 = 0f
            }
            2 -> {
                r1 = 0f
                g1 = c
                b1 = x
            }
            3 -> {
                r1 = 0f
                g1 = x
                b1 = c
            }
            4 -> {
                r1 = x
                g1 = 0f
                b1 = c
            }
            else -> {
                r1 = c
                g1 = 0f
                b1 = x
            }
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsl(argb: Int): FloatArray {
        val opaque = normalizeOpaqueArgb(argb)
        val r = ((opaque shr 16) and 0xFF) / 255f
        val g = ((opaque shr 8) and 0xFF) / 255f
        val b = (opaque and 0xFF) / 255f

        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val delta = maxVal - minVal
        val lightness = (maxVal + minVal) / 2f

        val hue: Float
        val saturation: Float
        if (delta == 0f) {
            hue = 0f
            saturation = 0f
        } else {
            val rawHue = when (maxVal) {
                r -> ((g - b) / delta) % 6f
                g -> ((b - r) / delta) + 2f
                else -> ((r - g) / delta) + 4f
            }
            hue = normalizeHue(rawHue * 60f)
            val denom = 1f - abs(2f * lightness - 1f)
            saturation = if (denom == 0f) 0f else (delta / denom).coerceIn(0f, 1f)
        }
        return floatArrayOf(hue, saturation, lightness.coerceIn(0f, 1f))
    }

    fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
        val safeHue = normalizeHue(hue)
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val m = l - 0.5f * c
        val x = c * (1f - abs((safeHue / 60f) % 2f - 1f))

        val r1: Float
        val g1: Float
        val b1: Float
        when ((safeHue / 60f).toInt()) {
            0 -> {
                r1 = c
                g1 = x
                b1 = 0f
            }
            1 -> {
                r1 = x
                g1 = c
                b1 = 0f
            }
            2 -> {
                r1 = 0f
                g1 = c
                b1 = x
            }
            3 -> {
                r1 = 0f
                g1 = x
                b1 = c
            }
            4 -> {
                r1 = x
                g1 = 0f
                b1 = c
            }
            else -> {
                r1 = c
                g1 = 0f
                b1 = x
            }
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * 依 WCAG / sRGB 標準線性化（0.04045 分段點）計算相對亮度（0.0..1.0）。
     */
    fun relativeLuminance(argb: Int): Double {
        val opaque = normalizeOpaqueArgb(argb)
        val r = linearizeSrgbChannel((opaque shr 16) and 0xFF)
        val g = linearizeSrgbChannel((opaque shr 8) and 0xFF)
        val b = linearizeSrgbChannel(opaque and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * 計算兩個不透明 ARGB 色彩的 WCAG 2.1 對比度（1.0..21.0）。
     */
    fun contrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
        val l1 = relativeLuminance(foregroundArgb)
        val l2 = relativeLuminance(backgroundArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun ensureContrast(
        hue: Float,
        saturation: Float,
        seedLightness: Float,
        darkTheme: Boolean,
        surfaceRefArgb: Int,
        minTargetContrast: Double = MIN_ACCENT_CONTRAST,
    ): Int {
        val safeSat = if (saturation < ACHROMATIC_SATURATION_EPSILON) 0f else saturation.coerceIn(0f, 1f)
        val targetLightness = if (darkTheme) {
            seedLightness.coerceIn(0.56f, 0.78f)
        } else {
            seedLightness.coerceIn(0.30f, 0.48f)
        }
        var candidate = hslToArgb(hue, safeSat, targetLightness)
        if (contrastRatio(candidate, surfaceRefArgb) >= minTargetContrast) {
            return candidate
        }

        // 若黃色／青色等高感知亮度色相在淺色底仍偏亮，或在深色底偏暗，逐步微調明度至達成安全對比
        var adjustedL = targetLightness
        val step = if (darkTheme) 0.04f else -0.04f
        repeat(18) {
            adjustedL = (adjustedL + step).coerceIn(0.06f, 0.94f)
            candidate = hslToArgb(hue, safeSat, adjustedL)
            if (contrastRatio(candidate, surfaceRefArgb) >= minTargetContrast) {
                return candidate
            }
        }
        val fallback = if (darkTheme) OPAQUE_WHITE_ARGB else OPAQUE_BLACK_ARGB
        return if (contrastRatio(fallback, surfaceRefArgb) > contrastRatio(candidate, surfaceRefArgb)) {
            fallback
        } else {
            candidate
        }
    }

    fun deriveOnAccent(
        hue: Float,
        saturation: Float,
        accentArgb: Int,
        minTargetContrast: Double = MIN_ACCENT_CONTRAST,
    ): Int {
        val isAchromatic = saturation < ACHROMATIC_SATURATION_EPSILON
        val darkSat = if (isAchromatic) 0f else (saturation * 0.75f).coerceIn(0f, 0.78f)
        val contrastWithWhite = contrastRatio(OPAQUE_WHITE_ARGB, accentArgb)
        var darkCandidate = hslToArgb(
            hue = hue,
            saturation = darkSat,
            lightness = 0.11f,
        )
        var contrastWithDark = contrastRatio(darkCandidate, accentArgb)

        if (contrastWithWhite < minTargetContrast && contrastWithDark < minTargetContrast) {
            val deeperDark = hslToArgb(
                hue = hue,
                saturation = darkSat * 0.5f,
                lightness = 0.04f,
            )
            val contrastWithDeeper = contrastRatio(deeperDark, accentArgb)
            if (contrastWithDeeper >= minTargetContrast) {
                darkCandidate = deeperDark
                contrastWithDark = contrastWithDeeper
            } else {
                darkCandidate = OPAQUE_BLACK_ARGB
                contrastWithDark = contrastRatio(OPAQUE_BLACK_ARGB, accentArgb)
            }
        }

        return if (contrastWithWhite >= contrastWithDark) {
            OPAQUE_WHITE_ARGB
        } else {
            darkCandidate
        }
    }

    fun deriveAccentPalette(
        seedArgb: Int,
        darkTheme: Boolean,
    ): DerivedAccentArgb {
        val opaqueSeed = normalizeOpaqueArgb(seedArgb)
        val hsl = argbToHsl(opaqueSeed)
        val hue = hsl[0]
        val rawSat = hsl[1].coerceIn(0f, 1f)
        val isAchromatic = rawSat < ACHROMATIC_SATURATION_EPSILON
        val sat = if (isAchromatic) 0f else rawSat
        val seedLightness = hsl[2].coerceIn(0f, 1f)

        val surfaceRef = if (darkTheme) {
            CorePaletteArgb.DARK_SURFACE_CONTAINER_HIGH
        } else {
            CorePaletteArgb.LIGHT_SURFACE_CONTAINER_HIGH
        }
        val accentArgb = ensureContrast(
            hue = hue,
            saturation = sat,
            seedLightness = seedLightness,
            darkTheme = darkTheme,
            surfaceRefArgb = surfaceRef,
        )
        val onAccentArgb = deriveOnAccent(
            hue = hue,
            saturation = sat,
            accentArgb = accentArgb,
        )

        val containerArgb: Int
        val onContainerArgb: Int
        if (darkTheme) {
            val containerSat = if (isAchromatic) {
                0f
            } else {
                (sat * 0.72f).coerceIn(0.14f, 0.72f).coerceAtMost(sat + 0.08f)
            }
            val onContainerSat = if (isAchromatic) {
                0f
            } else {
                (sat * 0.78f).coerceIn(0.12f, 0.86f).coerceAtMost(sat + 0.10f)
            }
            containerArgb = hslToArgb(
                hue = hue,
                saturation = containerSat,
                lightness = 0.21f,
            )
            onContainerArgb = hslToArgb(
                hue = hue,
                saturation = onContainerSat,
                lightness = 0.91f,
            )
        } else {
            val containerSat = if (isAchromatic) {
                0f
            } else {
                (sat * 0.85f).coerceIn(0.14f, 0.88f).coerceAtMost(sat + 0.10f)
            }
            val onContainerSat = if (isAchromatic) {
                0f
            } else {
                (sat * 0.82f).coerceIn(0.14f, 0.84f).coerceAtMost(sat + 0.10f)
            }
            containerArgb = hslToArgb(
                hue = hue,
                saturation = containerSat,
                lightness = 0.91f,
            )
            onContainerArgb = hslToArgb(
                hue = hue,
                saturation = onContainerSat,
                lightness = 0.22f,
            )
        }

        return DerivedAccentArgb(
            accent = accentArgb,
            onAccent = onAccentArgb,
            container = containerArgb,
            onContainer = onContainerArgb,
        )
    }

    private fun normalizeHue(hue: Float): Float {
        if (!hue.isFinite()) return 0f
        val mod = ((hue % 360f) + 360f) % 360f
        return if (mod >= 360f) 0f else mod
    }

    private fun linearizeSrgbChannel(channel8Bit: Int): Double {
        val c = channel8Bit / 255.0
        return if (c <= 0.04045) {
            c / 12.92
        } else {
            ((c + 0.055) / 1.055).pow(2.4)
        }
    }
}
