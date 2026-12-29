package com.example.totalcheck.data.liveupdate

import android.app.Notification
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import androidx.test.core.app.ApplicationProvider
import com.example.totalcheck.R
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
 * Robolectric 單元測試: 驗證 [Android16LiveUpdateRenderer] 與 [LegacyOngoingLiveRenderer]
 * 透過 [LiveIconBitmapRenderer] 依系統日夜間模式產出對應深淺面 `largeIcon` (#1C1C1E / #FFFFFF),
 * 且在舊裸 Emoji 或 DefaultBell 時維持 `smallIcon = R.drawable.ic_notification_bell` 並省略 `largeIcon`
 * (全採規格字面值斷言).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StandardLiveRenderersIconTest {

    private lateinit var baseContext: Context
    private lateinit var android16Renderer: Android16LiveUpdateRenderer
    private lateinit var legacyRenderer: LegacyOngoingLiveRenderer

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
        android16Renderer = Android16LiveUpdateRenderer()
        legacyRenderer = LegacyOngoingLiveRenderer()
    }

    @Test
    fun android16AndLegacyRenderers_libraryIcon_appliesDayCharcoalAndNightWhiteLargeIcon() {
        val dayContext = createModeContext(nightMode = false)
        val nightContext = createModeContext(nightMode = true)
        val snapshot = createSnapshot(iconEmoji = "icon:luggage")

        for (buildFn in buildNotificationFunctions()) {
            val dayNotification = buildFn(dayContext, snapshot)
            val nightNotification = buildFn(nightContext, snapshot)

            assertEquals(R.drawable.ic_notification_bell, dayNotification.smallIcon.resId)
            assertEquals(R.drawable.ic_notification_bell, nightNotification.smallIcon.resId)

            val dayBitmap = extractLargeIconBitmap(dayNotification, dayContext)
            val nightBitmap = extractLargeIconBitmap(nightNotification, nightContext)
            assertNotNull(dayBitmap)
            assertNotNull(nightBitmap)
            assertTrue(dayBitmap!!.width in 48..96)
            assertEquals(dayBitmap.width, dayBitmap.height)
            assertTrue(nightBitmap!!.width in 48..96)
            assertEquals(nightBitmap.width, nightBitmap.height)

            val dayRgb = findFirstOpaquePixelRgb(dayBitmap)
            val nightRgb = findFirstOpaquePixelRgb(nightBitmap)
            assertEquals(0x1C1C1E, dayRgb)
            assertEquals(0xFFFFFF, nightRgb)
            assertNotEquals(dayRgb, nightRgb)
        }
    }

    @Test
    fun android16AndLegacyRenderers_customText_rendersDayAndNightLargeIcon() {
        val dayContext = createModeContext(nightMode = false)
        val nightContext = createModeContext(nightMode = true)

        for (spec in listOf("text:A1", "text:開會")) {
            val snapshot = createSnapshot(iconEmoji = spec)
            for (buildFn in buildNotificationFunctions()) {
                val dayNotification = buildFn(dayContext, snapshot)
                val nightNotification = buildFn(nightContext, snapshot)

                assertEquals(R.drawable.ic_notification_bell, dayNotification.smallIcon.resId)
                assertEquals(R.drawable.ic_notification_bell, nightNotification.smallIcon.resId)

                val dayBitmap = extractLargeIconBitmap(dayNotification, dayContext)
                val nightBitmap = extractLargeIconBitmap(nightNotification, nightContext)
                assertNotNull("Day largeIcon missing for $spec", dayBitmap)
                assertNotNull("Night largeIcon missing for $spec", nightBitmap)
                assertTrue(dayBitmap!!.width in 48..96)
                assertEquals(dayBitmap.width, dayBitmap.height)
                assertEquals(Bitmap.Config.ARGB_8888, dayBitmap.config)
                assertTrue(nightBitmap!!.width in 48..96)
                assertEquals(nightBitmap.width, nightBitmap.height)
                assertEquals(Color.TRANSPARENT, dayBitmap.getPixel(0, 0))
                assertEquals(Color.TRANSPARENT, nightBitmap.getPixel(0, 0))

                val dayRgb = findFirstOpaquePixelRgb(dayBitmap)
                val nightRgb = findFirstOpaquePixelRgb(nightBitmap)
                if (spec == "text:A1") {
                    assertEquals(0x1C1C1E, dayRgb)
                    assertEquals(0xFFFFFF, nightRgb)
                } else {
                    if (dayRgb != null) assertEquals(0x1C1C1E, dayRgb)
                    if (nightRgb != null) assertEquals(0xFFFFFF, nightRgb)
                }
            }
        }
    }

    @Test
    fun android16AndLegacyRenderers_legacyRawEmojiAndNull_omitLargeIconAndKeepBellSmallIcon() {
        val dayContext = createModeContext(nightMode = false)
        val nightContext = createModeContext(nightMode = true)

        for (legacyInput in listOf("💊", "🎒", "icon:unknown_xyz", null)) {
            val snapshot = createSnapshot(iconEmoji = legacyInput)
            for (buildFn in buildNotificationFunctions()) {
                for (modeContext in listOf(dayContext, nightContext)) {
                    val notification = buildFn(modeContext, snapshot)
                    assertEquals(R.drawable.ic_notification_bell, notification.smallIcon.resId)
                    assertNull(
                        "Legacy input $legacyInput must omit largeIcon",
                        notification.getLargeIcon(),
                    )
                }
            }
        }
    }

    private fun buildNotificationFunctions(): List<(Context, LiveSessionRenderSnapshot) -> Notification> {
        return listOf(
            { ctx, snap -> android16Renderer.buildNotification(ctx, snap) },
            { ctx, snap -> legacyRenderer.buildNotification(ctx, snap) },
        )
    }

    private fun createSnapshot(iconEmoji: String?): LiveSessionRenderSnapshot {
        return LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "出差清單",
            checkedCount = 1,
            totalCount = 4,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_003_600_000L,
            remainingMinutes = 60L,
            iconEmoji = iconEmoji,
            currentPreviewItemId = 101L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 0,
            uncheckedCount = 3,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )
    }

    private fun createModeContext(nightMode: Boolean): Context {
        val config = Configuration(baseContext.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return baseContext.createConfigurationContext(config)
    }

    private fun extractLargeIconBitmap(notification: Notification, context: Context): Bitmap? {
        val icon = notification.getLargeIcon() ?: return null
        val drawable = icon.loadDrawable(context)
        return (drawable as? BitmapDrawable)?.bitmap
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
