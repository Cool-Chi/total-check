package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.LiveIconSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric 單元測試: 驗證 [AppIconDrawableRegistry] 40 支實心/空心資源完整解析,
 * 以及 [LiveIconBitmapRenderer] 對 20 組圖示, 深淺面像素著色差異與 1..2 字文字/Emoji 繪製 (全採規格字面值斷言).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveIconBitmapRendererTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun drawableRegistry_resolvesAllTwentySolidAndOutlinedUniqueResourcesAndLegacyFallback() {
        val solidIds = LinkedHashSet<Int>()
        val outlinedIds = LinkedHashSet<Int>()

        for (entry in AppIconCatalog.ALL_ENTRIES) {
            val solidRes = AppIconDrawableRegistry.resolveDrawableRes(entry.key, outlined = false)
            val outlinedRes = AppIconDrawableRegistry.resolveDrawableRes(entry.key, outlined = true)
            assertNotNull("Missing solid drawable for ${entry.key}", solidRes)
            assertNotNull("Missing outlined drawable for ${entry.key}", outlinedRes)
            assertNotEquals("Solid and outlined must differ for ${entry.key}", solidRes, outlinedRes)
            solidIds.add(solidRes!!)
            outlinedIds.add(outlinedRes!!)
        }

        assertEquals(20, solidIds.size)
        assertEquals(20, outlinedIds.size)
        assertEquals(40, (solidIds + outlinedIds).size)

        // Legacy key aliases map to canonical drawable resources
        assertEquals(
            AppIconDrawableRegistry.resolveDrawableRes("star", outlined = false),
            AppIconDrawableRegistry.resolveDrawableRes("bolt", outlined = false),
        )
        assertEquals(
            AppIconDrawableRegistry.resolveDrawableRes("luggage", outlined = true),
            AppIconDrawableRegistry.resolveDrawableRes("flight", outlined = true),
        )
        assertEquals(
            AppIconDrawableRegistry.resolveDrawableRes("folder", outlined = false),
            AppIconDrawableRegistry.resolveDrawableRes("build", outlined = false),
        )

        // Unknown key returns null on strict resolve and falls back on default helper
        assertNull(AppIconDrawableRegistry.resolveDrawableRes("unknown_key", outlined = false))
        assertEquals(
            AppIconDrawableRegistry.resolveDrawableRes("offer", outlined = false),
            AppIconDrawableRegistry.resolveDrawableResOrDefault("unknown_key", outlined = false),
        )
        assertEquals(
            AppIconDrawableRegistry.resolveDrawableRes("offer", outlined = true),
            AppIconDrawableRegistry.resolveDrawableResOrDefault(null, outlined = true),
        )
    }

    @Test
    fun renderToBitmap_defaultBellReturnsNullAndAllTwentyLibraryIconsRenderSuccessfully() {
        assertNull(
            LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.DefaultBell,
                isDarkSurface = true,
            )
        )
        assertNull(
            LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.DefaultBell,
                isDarkSurface = false,
            )
        )
        assertNull(
            LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.LibraryIcon("invalid_key"),
                isDarkSurface = true,
            )
        )

        for (entry in AppIconCatalog.ALL_ENTRIES) {
            val darkBitmap = LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.LibraryIcon(entry.key),
                isDarkSurface = true,
                sizePx = 96,
            )
            assertNotNull("Dark bitmap failed for ${entry.key}", darkBitmap)
            assertEquals(96, darkBitmap!!.width)
            assertEquals(96, darkBitmap.height)
            assertEquals(Bitmap.Config.ARGB_8888, darkBitmap.config)
            assertOuterBorderTransparent(darkBitmap, "dark icon:${entry.key}")
            assertTrue("Dark bitmap has no visible pixels for ${entry.key}", countVisiblePixels(darkBitmap) > 0)

            val lightBitmap = LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.LibraryIcon(entry.key),
                isDarkSurface = false,
                sizePx = 96,
            )
            assertNotNull("Light bitmap failed for ${entry.key}", lightBitmap)
            assertEquals(96, lightBitmap!!.width)
            assertEquals(96, lightBitmap.height)
            assertOuterBorderTransparent(lightBitmap, "light icon:${entry.key}")
            assertTrue("Light bitmap has no visible pixels for ${entry.key}", countVisiblePixels(lightBitmap) > 0)
        }
    }

    @Test
    fun computeVectorInsetPx_usesFourPercentInsetWithMinimumOnePixel() {
        assertEquals(4, LiveIconBitmapRenderer.computeVectorInsetPx(96))
        assertEquals(1, LiveIconBitmapRenderer.computeVectorInsetPx(24))
        assertEquals(1, LiveIconBitmapRenderer.computeVectorInsetPx(10))
        assertEquals(10, LiveIconBitmapRenderer.computeVectorInsetPx(256))
    }

    @Test
    fun renderToBitmap_darkAndLightSurfacesTintPixelsDifferentlyToSpecColors() {
        assertEquals(0xFFFFFFFF.toInt(), LiveIconBitmapRenderer.resolveSurfaceTintArgb(isDarkSurface = true))
        assertEquals(0xFF1C1C1E.toInt(), LiveIconBitmapRenderer.resolveSurfaceTintArgb(isDarkSurface = false))

        val darkBitmap = LiveIconBitmapRenderer.renderToBitmap(
            context = context,
            spec = LiveIconSpec.LibraryIcon("star"),
            isDarkSurface = true,
            sizePx = 96,
        )!!
        val lightBitmap = LiveIconBitmapRenderer.renderToBitmap(
            context = context,
            spec = LiveIconSpec.LibraryIcon("star"),
            isDarkSurface = false,
            sizePx = 96,
        )!!

        val darkOpaqueRgb = findFirstOpaquePixelRgb(darkBitmap)
        val lightOpaqueRgb = findFirstOpaquePixelRgb(lightBitmap)
        assertNotNull("Expected opaque pixel in dark bitmap", darkOpaqueRgb)
        assertNotNull("Expected opaque pixel in light bitmap", lightOpaqueRgb)
        assertEquals(0xFFFFFF, darkOpaqueRgb)
        assertEquals(0x1C1C1E, lightOpaqueRgb)
        assertNotEquals(darkOpaqueRgb, lightOpaqueRgb)
    }

    @Test
    fun renderToBitmap_customTextOneTwoCharsAndEmojiRenderWithoutCrashing() {
        val strictBorderTextSamples = setOf("A", "A1", "藥", "帶傘")
        val samples = listOf("藥", "帶傘", "A", "A1", "WW", "💊", "🇹🇼", "👨‍👩‍👧‍👦")
        for (sample in samples) {
            val darkBitmap = LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.CustomText(sample),
                isDarkSurface = true,
                sizePx = 96,
            )
            assertNotNull("Dark custom text bitmap failed for $sample", darkBitmap)
            assertEquals(96, darkBitmap!!.width)
            assertEquals(96, darkBitmap.height)
            assertEquals(Bitmap.Config.ARGB_8888, darkBitmap.config)

            val lightBitmap = LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.CustomText(sample),
                isDarkSurface = false,
                sizePx = 72,
            )
            assertNotNull("Light custom text bitmap failed for $sample", lightBitmap)
            assertEquals(72, lightBitmap!!.width)
            assertEquals(72, lightBitmap.height)

            if (sample in strictBorderTextSamples) {
                assertOuterBorderTransparent(darkBitmap, "dark text:$sample")
                assertOuterBorderTransparent(lightBitmap, "light text:$sample")
            } else {
                assertEquals(Color.TRANSPARENT, darkBitmap.getPixel(0, 0))
                assertEquals(Color.TRANSPARENT, lightBitmap.getPixel(0, 0))
            }
        }

        // Blank custom text returns null
        assertNull(
            LiveIconBitmapRenderer.renderToBitmap(
                context = context,
                spec = LiveIconSpec.CustomText("   "),
                isDarkSurface = true,
            )
        )
    }

    private fun assertOuterBorderTransparent(bitmap: Bitmap, label: String) {
        for (x in 0 until bitmap.width) {
            assertEquals("Top border clipped for $label at x=$x", Color.TRANSPARENT, bitmap.getPixel(x, 0))
            assertEquals(
                "Bottom border clipped for $label at x=$x",
                Color.TRANSPARENT,
                bitmap.getPixel(x, bitmap.height - 1),
            )
        }
        for (y in 0 until bitmap.height) {
            assertEquals("Left border clipped for $label at y=$y", Color.TRANSPARENT, bitmap.getPixel(0, y))
            assertEquals(
                "Right border clipped for $label at y=$y",
                Color.TRANSPARENT,
                bitmap.getPixel(bitmap.width - 1, y),
            )
        }
    }

    private fun countVisiblePixels(bitmap: Bitmap): Int {
        var count = 0
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 0) {
                    count++
                }
            }
        }
        return count
    }

    private fun findFirstOpaquePixelRgb(bitmap: Bitmap): Int? {
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) == 255) {
                    return pixel and 0x00FFFFFF
                }
            }
        }
        return null
    }
}
