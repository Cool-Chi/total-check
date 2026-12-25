package com.example.totalcheck.data.theme

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorMathTest {

    companion object {
        // Specification literal from ADR-009 / DESIGN_SYSTEM.md (never reference production constant)
        private const val SPEC_MIN_ACCENT_CONTRAST = 4.2
    }

    @Test
    fun hexFormattingAndParsing_handlesValidAndInvalidInputs() {
        assertEquals(0xFF38BDF8.toInt(), ThemeColorMath.normalizeOpaqueArgb(0x0038BDF8))
        assertEquals(0xFF0284C7.toInt(), ThemeColorMath.normalizeOpaqueArgb(0x800284C7.toInt()))

        assertEquals("#38BDF8", ThemeColorMath.formatHex(0x0038BDF8))
        assertEquals("#0284C7", ThemeColorMath.formatHex(0xFF0284C7.toInt()))
        assertEquals("0284C7", ThemeColorMath.formatHexDigitsOnly(0xFF0284C7.toInt()))

        assertEquals(0xFF38BDF8.toInt(), ThemeColorMath.parseHexOrNull("#38bdf8"))
        assertEquals(0xFFF59E0B.toInt(), ThemeColorMath.parseHexOrNull("  #F59E0B  "))
        assertEquals(0xFF0284C7.toInt(), ThemeColorMath.parseHexOrNull("0284c7"))

        assertNull(ThemeColorMath.parseHexOrNull(null))
        assertNull(ThemeColorMath.parseHexOrNull(""))
        assertNull(ThemeColorMath.parseHexOrNull("   "))
        assertNull(ThemeColorMath.parseHexOrNull("#FFF"))
        assertNull(ThemeColorMath.parseHexOrNull("#12345678"))
        assertNull(ThemeColorMath.parseHexOrNull("#GGGGGG"))
        assertNull(ThemeColorMath.parseHexOrNull("-12345"))
        assertNull(ThemeColorMath.parseHexOrNull("+12345"))
    }

    @Test
    fun hsvRoundTrip_preservesCanonicalAndPresetColors() {
        val sampleColors = listOf(
            0xFFFF0000.toInt(),
            0xFF00FF00.toInt(),
            0xFF0000FF.toInt(),
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF808080.toInt(),
        ) + ThemeColorMath.PRIMARY_PRESETS + ThemeColorMath.TERTIARY_PRESETS

        for (color in sampleColors) {
            val hsv = ThemeColorMath.argbToHsv(color)
            assertTrue("Hue out of range for ${ThemeColorMath.formatHex(color)}", hsv[0] in 0f..360f)
            assertTrue("Saturation out of range for ${ThemeColorMath.formatHex(color)}", hsv[1] in 0f..1f)
            assertTrue("Value out of range for ${ThemeColorMath.formatHex(color)}", hsv[2] in 0f..1f)

            val restored = ThemeColorMath.hsvToArgb(hsv[0], hsv[1], hsv[2])
            assertEquals(0xFF, (restored ushr 24) and 0xFF)
            assertTrue(abs(((color shr 16) and 0xFF) - ((restored shr 16) and 0xFF)) <= 1)
            assertTrue(abs(((color shr 8) and 0xFF) - ((restored shr 8) and 0xFF)) <= 1)
            assertTrue(abs((color and 0xFF) - (restored and 0xFF)) <= 1)
        }

        // Hue wraparound equivalence and 360f / non-finite boundaries
        assertEquals(
            ThemeColorMath.hsvToArgb(0f, 1f, 1f),
            ThemeColorMath.hsvToArgb(360f, 1f, 1f)
        )
        assertEquals(
            ThemeColorMath.hsvToArgb(0f, 1f, 1f),
            ThemeColorMath.hsvToArgb(Float.NaN, 1f, 1f)
        )
        assertEquals(
            ThemeColorMath.hsvToArgb(0f, 1f, 1f),
            ThemeColorMath.hsvToArgb(Float.POSITIVE_INFINITY, 1f, 1f)
        )
        assertEquals(
            ThemeColorMath.hsvToArgb(330f, 1f, 1f),
            ThemeColorMath.hsvToArgb(-30f, 1f, 1f)
        )
        assertEquals(
            ThemeColorMath.hsvToArgb(60f, 0.8f, 0.9f),
            ThemeColorMath.hsvToArgb(420f, 0.8f, 0.9f)
        )

        // Semi-transparent input alpha is normalized to opaque 0xFF
        val translucentHsv = ThemeColorMath.argbToHsv(0x3310B981)
        val opaqueHsv = ThemeColorMath.argbToHsv(0xFF10B981.toInt())
        assertEquals(opaqueHsv[0], translucentHsv[0], 1e-4f)
        assertEquals(opaqueHsv[1], translucentHsv[1], 1e-4f)
        assertEquals(opaqueHsv[2], translucentHsv[2], 1e-4f)
    }

    @Test
    fun deriveAccentPalette_enforcesStrictWcagContrastAndAchromaticNeutrality() {
        val achromaticSeeds = listOf(
            0xFF000000.toInt(), // Pure black
            0xFFFFFFFF.toInt(), // Pure white
            0xFF808080.toInt(), // Mid gray
            0xFF767676.toInt(), // Boundary luminance gray
        )
        val extremeAndPresetSeeds = achromaticSeeds + listOf(
            0xFFFFFF00.toInt(), // Pure yellow (brightest chromatic hue)
            0xFF00FF00.toInt(), // High-saturation pure green
            0xFFADFF2F.toInt(), // High-saturation yellow-green
            0xFF00FFFF.toInt(), // Pure cyan
            0xFFCCFFFF.toInt(), // Very pale cyan
            0xFF0A1040.toInt(), // Deep navy
            0xFF0000FF.toInt(), // Pure blue (lowest luminance chromatic hue)
            0x33FF5500,         // Translucent orange (tests alpha normalization)
        ) + ThemeColorMath.PRIMARY_PRESETS + ThemeColorMath.TERTIARY_PRESETS

        for (seed in extremeAndPresetSeeds) {
            for (darkTheme in listOf(true, false)) {
                val derived = ThemeColorMath.deriveAccentPalette(seedArgb = seed, darkTheme = darkTheme)
                val surfaceRef = if (darkTheme) {
                    CorePaletteArgb.DARK_SURFACE_CONTAINER_HIGH
                } else {
                    CorePaletteArgb.LIGHT_SURFACE_CONTAINER_HIGH
                }

                // All derived tokens must be opaque ARGB colors
                assertEquals(0xFF, (derived.accent ushr 24) and 0xFF)
                assertEquals(0xFF, (derived.onAccent ushr 24) and 0xFF)
                assertEquals(0xFF, (derived.container ushr 24) and 0xFF)
                assertEquals(0xFF, (derived.onContainer ushr 24) and 0xFF)

                // Accent must strictly satisfy WCAG >= 4.2 against surface reference
                val accentContrast = ThemeColorMath.contrastRatio(derived.accent, surfaceRef)
                assertTrue(
                    "Expected accent contrast >= $SPEC_MIN_ACCENT_CONTRAST " +
                        "(seed=${ThemeColorMath.formatHex(seed)}, dark=$darkTheme), got $accentContrast",
                    accentContrast >= SPEC_MIN_ACCENT_CONTRAST
                )

                // onAccent must strictly satisfy WCAG >= 4.2 against derived accent
                val onAccentContrast = ThemeColorMath.contrastRatio(derived.onAccent, derived.accent)
                assertTrue(
                    "Expected onAccent contrast >= $SPEC_MIN_ACCENT_CONTRAST " +
                        "(seed=${ThemeColorMath.formatHex(seed)}, dark=$darkTheme), got $onAccentContrast",
                    onAccentContrast >= SPEC_MIN_ACCENT_CONTRAST
                )

                // onContainer must strictly satisfy WCAG >= 4.2 against container
                val onContainerContrast = ThemeColorMath.contrastRatio(derived.onContainer, derived.container)
                assertTrue(
                    "Expected onContainer contrast >= $SPEC_MIN_ACCENT_CONTRAST " +
                        "(seed=${ThemeColorMath.formatHex(seed)}, dark=$darkTheme), got $onContainerContrast",
                    onContainerContrast >= SPEC_MIN_ACCENT_CONTRAST
                )

                // Achromatic seeds must remain strictly neutral (R == G == B) without artificial red tint
                if (seed in achromaticSeeds) {
                    for (token in listOf(derived.accent, derived.onAccent, derived.container, derived.onContainer)) {
                        val r = (token shr 16) and 0xFF
                        val g = (token shr 8) and 0xFF
                        val b = token and 0xFF
                        assertEquals("Achromatic token drifted from gray (R vs G): ${ThemeColorMath.formatHex(token)}", r, g)
                        assertEquals("Achromatic token drifted from gray (G vs B): ${ThemeColorMath.formatHex(token)}", g, b)
                    }
                }
            }
        }
    }

    @Test
    fun luminanceContrastAndPresets_matchExpectedInvariants() {
        assertEquals(0.0, ThemeColorMath.relativeLuminance(0xFF000000.toInt()), 1e-6)
        assertEquals(1.0, ThemeColorMath.relativeLuminance(0xFFFFFFFF.toInt()), 1e-6)
        assertEquals(
            21.0,
            ThemeColorMath.contrastRatio(0xFFFFFFFF.toInt(), 0xFF000000.toInt()),
            1e-6
        )
        assertEquals(
            1.0,
            ThemeColorMath.contrastRatio(CorePaletteArgb.DARK_PRIMARY, CorePaletteArgb.DARK_PRIMARY),
            1e-6
        )

        assertEquals(8, ThemeColorMath.PRIMARY_PRESETS.size)
        assertEquals(ThemeColorMath.DEFAULT_PRIMARY_DARK_ARGB, ThemeColorMath.PRIMARY_PRESETS.first())
        assertEquals(8, ThemeColorMath.TERTIARY_PRESETS.size)
        assertEquals(ThemeColorMath.DEFAULT_TERTIARY_DARK_ARGB, ThemeColorMath.TERTIARY_PRESETS.first())
    }

    @Test
    fun hexFormattingAndParsing_handlesExtremesMixedCaseAndRejectsMalformedVariants() {
        assertEquals("#000000", ThemeColorMath.formatHex(0x00000000))
        assertEquals("000000", ThemeColorMath.formatHexDigitsOnly(0xFF000000.toInt()))
        assertEquals("#FFFFFF", ThemeColorMath.formatHex(0xFFFFFFFF.toInt()))
        assertEquals("00000F", ThemeColorMath.formatHexDigitsOnly(0x0000000F))

        assertEquals(0xFF000000.toInt(), ThemeColorMath.parseHexOrNull("#000000"))
        assertEquals(0xFFFFFFFF.toInt(), ThemeColorMath.parseHexOrNull("ffffff"))
        assertEquals(0xFFA1B2C3.toInt(), ThemeColorMath.parseHexOrNull("# a1B2c3 "))

        assertNull(ThemeColorMath.parseHexOrNull("##38BDF8"))
        assertNull(ThemeColorMath.parseHexOrNull("38BDF"))
        assertNull(ThemeColorMath.parseHexOrNull("38BDF89"))
        assertNull(ThemeColorMath.parseHexOrNull("#38BD_8"))
        assertNull(ThemeColorMath.parseHexOrNull("0x38BDF8"))
    }

    @Test
    fun hsvConversion_coversAllSixHueSectorsAndClampsOutOfRangeChannels() {
        // Explicit 6 hue sectors: 0° Red, 60° Yellow, 120° Green, 180° Cyan, 240° Blue, 300° Magenta
        assertEquals(0xFFFF0000.toInt(), ThemeColorMath.hsvToArgb(0f, 1f, 1f))
        assertEquals(0xFFFFFF00.toInt(), ThemeColorMath.hsvToArgb(60f, 1f, 1f))
        assertEquals(0xFF00FF00.toInt(), ThemeColorMath.hsvToArgb(120f, 1f, 1f))
        assertEquals(0xFF00FFFF.toInt(), ThemeColorMath.hsvToArgb(180f, 1f, 1f))
        assertEquals(0xFF0000FF.toInt(), ThemeColorMath.hsvToArgb(240f, 1f, 1f))
        assertEquals(0xFFFF00FF.toInt(), ThemeColorMath.hsvToArgb(300f, 1f, 1f))

        // Saturation and value clamping
        assertEquals(0xFF000000.toInt(), ThemeColorMath.hsvToArgb(120f, 0.5f, -0.5f))
        assertEquals(0xFFFFFFFF.toInt(), ThemeColorMath.hsvToArgb(120f, -0.5f, 1.5f))
        assertEquals(0xFF00FF00.toInt(), ThemeColorMath.hsvToArgb(120f, 2.0f, 2.0f))
        assertEquals(0xFFFF0000.toInt(), ThemeColorMath.hsvToArgb(Float.NEGATIVE_INFINITY, 1f, 1f))

        // Mid-sector round-trip precision for every 30 degrees
        for (deg in 0 until 360 step 30) {
            val argb = ThemeColorMath.hsvToArgb(deg.toFloat(), 0.75f, 0.85f)
            val hsv = ThemeColorMath.argbToHsv(argb)
            val restored = ThemeColorMath.hsvToArgb(hsv[0], hsv[1], hsv[2])
            assertTrue(abs(((argb shr 16) and 0xFF) - ((restored shr 16) and 0xFF)) <= 1)
            assertTrue(abs(((argb shr 8) and 0xFF) - ((restored shr 8) and 0xFF)) <= 1)
            assertTrue(abs((argb and 0xFF) - (restored and 0xFF)) <= 1)
        }
    }

    @Test
    fun hslRoundTripAndEnsureContrast_adjustsLightnessTowardTargetContrast() {
        val samples = listOf(
            0xFF38BDF8.toInt(),
            0xFFF59E0B.toInt(),
            0xFFEC4899.toInt(),
            0xFF10B981.toInt(),
            0xFF6366F1.toInt(),
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
        )
        for (color in samples) {
            val hsl = ThemeColorMath.argbToHsl(color)
            val restored = ThemeColorMath.hslToArgb(hsl[0], hsl[1], hsl[2])
            assertTrue(abs(((color shr 16) and 0xFF) - ((restored shr 16) and 0xFF)) <= 1)
            assertTrue(abs(((color shr 8) and 0xFF) - ((restored shr 8) and 0xFF)) <= 1)
            assertTrue(abs((color and 0xFF) - (restored and 0xFF)) <= 1)
        }

        // High-luminance yellow on light surface must darken until WCAG >= 4.2
        val adjustedLight = ThemeColorMath.ensureContrast(
            hue = 60f,
            saturation = 1f,
            seedLightness = 0.5f,
            darkTheme = false,
            surfaceRefArgb = CorePaletteArgb.LIGHT_SURFACE_CONTAINER_HIGH,
        )
        assertTrue(
            ThemeColorMath.contrastRatio(adjustedLight, CorePaletteArgb.LIGHT_SURFACE_CONTAINER_HIGH) >=
                SPEC_MIN_ACCENT_CONTRAST
        )

        // Deep blue on dark surface must lighten until WCAG >= 4.2
        val adjustedDark = ThemeColorMath.ensureContrast(
            hue = 240f,
            saturation = 1f,
            seedLightness = 0.15f,
            darkTheme = true,
            surfaceRefArgb = CorePaletteArgb.DARK_SURFACE_CONTAINER_HIGH,
        )
        assertTrue(
            ThemeColorMath.contrastRatio(adjustedDark, CorePaletteArgb.DARK_SURFACE_CONTAINER_HIGH) >=
                SPEC_MIN_ACCENT_CONTRAST
        )
    }

    @Test
    fun deriveOnAccentAndAccentPalette_enforcesWcagFloorForNeonAndUltraDarkSeeds() {
        // Bright neon cyan prefers dark onAccent; deep indigo prefers white onAccent
        val onBrightCyan = ThemeColorMath.deriveOnAccent(hue = 180f, saturation = 1f, accentArgb = 0xFF00FFFF.toInt())
        assertTrue(ThemeColorMath.relativeLuminance(onBrightCyan) < 0.1)
        assertTrue(ThemeColorMath.contrastRatio(onBrightCyan, 0xFF00FFFF.toInt()) >= SPEC_MIN_ACCENT_CONTRAST)

        val onDeepIndigo = ThemeColorMath.deriveOnAccent(hue = 240f, saturation = 0.9f, accentArgb = 0xFF1E1B4B.toInt())
        assertEquals(0xFFFFFFFF.toInt(), onDeepIndigo)

        // Ultra-dark and neon chromatic seeds in both modes stay strictly WCAG-compliant
        val edgeSeeds = listOf(
            0xFF050505.toInt(),
            0xFFFAFAFA.toInt(),
            0xFF39FF14.toInt(), // Neon green
            0xFFFF007F.toInt(), // Neon magenta
            0xFF191970.toInt(), // Midnight blue
            0xFFFFFA00.toInt(), // Neon yellow
        )
        for (seed in edgeSeeds) {
            for (darkTheme in listOf(true, false)) {
                val surfaceRef = if (darkTheme) {
                    CorePaletteArgb.DARK_SURFACE_CONTAINER_HIGH
                } else {
                    CorePaletteArgb.LIGHT_SURFACE_CONTAINER_HIGH
                }
                val palette = ThemeColorMath.deriveAccentPalette(seed, darkTheme)
                assertTrue(ThemeColorMath.contrastRatio(palette.accent, surfaceRef) >= SPEC_MIN_ACCENT_CONTRAST)
                assertTrue(ThemeColorMath.contrastRatio(palette.onAccent, palette.accent) >= SPEC_MIN_ACCENT_CONTRAST)
                assertTrue(ThemeColorMath.contrastRatio(palette.onContainer, palette.container) >= SPEC_MIN_ACCENT_CONTRAST)
            }
        }
    }
}
