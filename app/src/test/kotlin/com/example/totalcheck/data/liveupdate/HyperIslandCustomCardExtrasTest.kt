package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import com.example.totalcheck.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Robolectric 單元測試: 驗證 HyperIslandLiveRenderer 正式路徑透過原生 RemoteViews DIY 模式
 * 合併 buildCustomExtras() 與 buildResourceBundle(), 同時保留 miui.focus.param, miui.focus.pics,
 * miui.focus.rv, miui.focus.rvNight 與 miui.focus.rv.island.expand,
 * 並驗證單項目/清單/臨期/反悔/剩餘 1 項收合下半部之實際 View 可見性與文字,
 * 以及深淺面 LiveIconBitmapRenderer 著色與舊裸 Emoji 回退鈴鐺契約 (全採規格字面值斷言, 遵守 ADR-016).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HyperIslandCustomCardExtrasTest {

    private lateinit var context: Context
    private lateinit var renderer: HyperIslandLiveRenderer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        renderer = HyperIslandLiveRenderer()
    }

    @Test
    fun buildNotification_checklistMultiRemainingExpiring_writesAllCustomExtrasAndShowsNavAndExtend() {
        val snapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 2,
            totalCount = 10,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_001_200_000L,
            remainingMinutes = 20L,
            iconEmoji = "🎒",
            currentPreviewItemId = 201L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 3,
            uncheckedCount = 8,
            isExpiringSoon = true,
            isPendingCloseUndo = false,
        )

        val notification = renderer.buildNotification(context = context, snapshot = snapshot)
        val extras = requireNotNull(notification.extras)

        val focusParam = extras.getString("miui.focus.param")
        assertNotNull(focusParam)
        assertFalse(focusParam.isNullOrBlank())

        val lightRv = BundleCompat.getParcelable(extras, "miui.focus.rv", RemoteViews::class.java)
        val nightRv = BundleCompat.getParcelable(extras, "miui.focus.rvNight", RemoteViews::class.java)
        val expandRv = BundleCompat.getParcelable(
            extras,
            "miui.focus.rv.island.expand",
            RemoteViews::class.java,
        )
        assertNotNull(lightRv)
        assertNotNull(nightRv)
        assertNotNull(expandRv)

        val pics = extras.getBundle("miui.focus.pics")
        assertNotNull(pics)

        val inflatedDark = expandRv!!.apply(context, FrameLayout(context))
        val titleView = inflatedDark.findViewById<TextView>(R.id.live_island_title)
        val prefixView = inflatedDark.findViewById<TextView>(R.id.live_island_subtitle_prefix)
        val timeView = inflatedDark.findViewById<TextView>(R.id.live_island_subtitle_time)
        val extendBtn = inflatedDark.findViewById<TextView>(R.id.live_island_btn_extend)
        val primaryBtn = inflatedDark.findViewById<TextView>(R.id.live_island_btn_primary)
        val navRow = inflatedDark.findViewById<View>(R.id.live_island_nav_row)
        val locatorView = inflatedDark.findViewById<View>(R.id.live_island_locator_bar)

        assertEquals("行動電源", titleView.text.toString())
        assertEquals(View.VISIBLE, prefixView.visibility)
        assertEquals("隨身包", prefixView.text.toString())
        assertTrue(timeView.text.toString().startsWith(" · "))
        assertFalse(timeView.text.toString().contains('▓'))
        assertFalse(timeView.text.toString().contains('○'))
        assertEquals(View.VISIBLE, extendBtn.visibility)
        assertEquals(View.VISIBLE, primaryBtn.visibility)
        assertEquals(View.VISIBLE, navRow.visibility)
        assertEquals(View.VISIBLE, locatorView.visibility)

        val inflatedLight = lightRv!!.apply(context, FrameLayout(context))
        assertEquals(
            "行動電源",
            inflatedLight.findViewById<TextView>(R.id.live_island_title).text.toString(),
        )
        assertEquals(View.VISIBLE, inflatedLight.findViewById<View>(R.id.live_island_nav_row).visibility)
    }

    @Test
    fun buildNotification_checklistSingleRemainingNonExpiring_collapsesNavRowAndHidesExtend() {
        val snapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 4,
            totalCount = 5,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_003_600_000L,
            remainingMinutes = 55L,
            currentPreviewItemId = 205L,
            currentPreviewItemTitle = "鑰匙",
            previewIndex = 0,
            uncheckedCount = 1,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )

        val notification = renderer.buildNotification(context = context, snapshot = snapshot)
        val expandRv = BundleCompat.getParcelable(
            requireNotNull(notification.extras),
            "miui.focus.rv.island.expand",
            RemoteViews::class.java,
        )
        assertNotNull(expandRv)

        val inflated = expandRv!!.apply(context, FrameLayout(context))
        assertEquals("鑰匙", inflated.findViewById<TextView>(R.id.live_island_title).text.toString())
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.live_island_btn_extend).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.live_island_btn_primary).visibility)
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.live_island_nav_row).visibility)
    }

    @Test
    fun buildNotification_singleItemExpiringAndUndo_collapsesNavRowAndSwitchesPrimaryLabel() {
        val expiringItem = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 88L,
            title = "攜帶護照",
            subtitle = "出國清單",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_000_900_000L,
            remainingMinutes = 15L,
            iconEmoji = "🛂",
            isExpiringSoon = true,
            isPendingCloseUndo = false,
        )

        val expiringNotif = renderer.buildNotification(context = context, snapshot = expiringItem)
        val expiringRv = BundleCompat.getParcelable(
            requireNotNull(expiringNotif.extras),
            "miui.focus.rv.island.expand",
            RemoteViews::class.java,
        )!!
        val expiringView = expiringRv.apply(context, FrameLayout(context))
        assertEquals("攜帶護照", expiringView.findViewById<TextView>(R.id.live_island_title).text.toString())
        assertEquals("出國清單", expiringView.findViewById<TextView>(R.id.live_island_subtitle_prefix).text.toString())
        assertEquals(View.VISIBLE, expiringView.findViewById<View>(R.id.live_island_btn_extend).visibility)
        assertEquals(View.VISIBLE, expiringView.findViewById<View>(R.id.live_island_btn_primary).visibility)
        assertEquals(View.GONE, expiringView.findViewById<View>(R.id.live_island_nav_row).visibility)

        val undoNotif = renderer.buildNotification(
            context = context,
            snapshot = expiringItem.copy(isPendingCloseUndo = true),
        )
        val undoRv = BundleCompat.getParcelable(
            requireNotNull(undoNotif.extras),
            "miui.focus.rv.island.expand",
            RemoteViews::class.java,
        )!!
        val undoView = undoRv.apply(context, FrameLayout(context))
        assertEquals(View.GONE, undoView.findViewById<View>(R.id.live_island_btn_extend).visibility)
        assertEquals(View.VISIBLE, undoView.findViewById<View>(R.id.live_island_btn_primary).visibility)
        assertEquals(View.GONE, undoView.findViewById<View>(R.id.live_island_nav_row).visibility)
    }

    @Test
    fun mergeFocusExtras_preservesFocusParamRemoteViewsAndMergedPicsWithoutBlankClobber() {
        val lightRv = RemoteViews(context.packageName, R.layout.live_island_card_light)
        val darkRv = RemoteViews(context.packageName, R.layout.live_island_card_dark)
        val resourceBundle = Bundle().apply {
            putBundle(
                "miui.focus.pics",
                Bundle().apply {
                    putString("pic.totalcheck.live_session", "emoji_icon")
                },
            )
            putString("miui.focus.resource_marker", "kept")
        }
        val customExtras = Bundle().apply {
            putString("miui.focus.param", "")
            putBundle("miui.focus.pics", null)
            putParcelable("miui.focus.rv", lightRv)
            putParcelable("miui.focus.rvNight", darkRv)
            putParcelable("miui.focus.rv.island.expand", darkRv)
        }
        val expectedJson = "{\"param_v2\":{\"island\":true}}"

        val merged = HyperIslandLiveRenderer.mergeFocusExtras(
            resourceBundle = resourceBundle,
            customExtras = customExtras,
            jsonParam = expectedJson,
        )

        assertEquals(expectedJson, merged.getString("miui.focus.param"))
        assertEquals("kept", merged.getString("miui.focus.resource_marker"))
        assertEquals("emoji_icon", merged.getBundle("miui.focus.pics")?.getString("pic.totalcheck.live_session"))
        assertNotNull(BundleCompat.getParcelable(merged, "miui.focus.rv", RemoteViews::class.java))
        assertNotNull(BundleCompat.getParcelable(merged, "miui.focus.rvNight", RemoteViews::class.java))
        assertNotNull(
            BundleCompat.getParcelable(merged, "miui.focus.rv.island.expand", RemoteViews::class.java),
        )
    }

    @Test
    fun buildNotification_lightAndDarkCards_alignAllFourActionCapsulesTo64dpBy34dpSingleLine() {
        val density = context.resources.displayMetrics.density
        val expectedWidthPx = Math.round(64f * density)
        val expectedHeightPx = Math.round(34f * density)

        val snapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 2,
            totalCount = 10,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_001_200_000L,
            remainingMinutes = 20L,
            iconEmoji = "🎒",
            currentPreviewItemId = 201L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 3,
            uncheckedCount = 8,
            isExpiringSoon = true,
            isPendingCloseUndo = false,
        )

        val notification = renderer.buildNotification(context = context, snapshot = snapshot)
        val extras = requireNotNull(notification.extras)
        val lightRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rv", RemoteViews::class.java),
        )
        val darkRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rvNight", RemoteViews::class.java),
        )
        val expandRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rv.island.expand", RemoteViews::class.java),
        )

        listOf(lightRv, darkRv, expandRv).forEach { rv ->
            val inflated = rv.apply(context, FrameLayout(context))
            val extendBtn = inflated.findViewById<TextView>(R.id.live_island_btn_extend)
            val primaryBtn = inflated.findViewById<TextView>(R.id.live_island_btn_primary)
            val prevBtn = inflated.findViewById<ImageView>(R.id.live_island_btn_prev)
            val nextBtn = inflated.findViewById<ImageView>(R.id.live_island_btn_next)

            listOf<View>(extendBtn, primaryBtn, prevBtn, nextBtn).forEach { button ->
                assertEquals(expectedWidthPx, button.layoutParams.width)
                assertEquals(expectedHeightPx, button.layoutParams.height)
            }
            assertEquals(1, extendBtn.maxLines)
            assertEquals(1, primaryBtn.maxLines)
            assertEquals(Gravity.CENTER, extendBtn.gravity)
            assertEquals(Gravity.CENTER, primaryBtn.gravity)
        }
    }

    @Test
    fun buildNotification_libraryIconAndCustomText_bindDistinctDarkWhiteAndLightCharcoalBitmaps() {
        val dayContext = createModeContext(nightMode = false)
        val nightContext = createModeContext(nightMode = true)

        val baseSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 2,
            totalCount = 10,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_003_600_000L,
            remainingMinutes = 60L,
            iconEmoji = "icon:medical",
            currentPreviewItemId = 201L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 3,
            uncheckedCount = 8,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )

        // 1. LibraryIcon ("icon:medical"): dark surface #FFFFFF, light surface #1C1C1E
        val dayNotif = renderer.buildNotification(context = dayContext, snapshot = baseSnapshot)
        val nightNotif = renderer.buildNotification(context = nightContext, snapshot = baseSnapshot)
        val extras = requireNotNull(dayNotif.extras)
        assertFalse(extras.getString("miui.focus.param").isNullOrBlank())
        assertNotNull(extras.getBundle("miui.focus.pics"))
        assertEquals(R.drawable.ic_notification_bell, dayNotif.smallIcon.resId)
        assertEquals(R.drawable.ic_notification_bell, nightNotif.smallIcon.resId)

        val lightRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rv", RemoteViews::class.java),
        )
        val nightRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rvNight", RemoteViews::class.java),
        )
        val expandRv = requireNotNull(
            BundleCompat.getParcelable(extras, "miui.focus.rv.island.expand", RemoteViews::class.java),
        )

        val inflatedExpand = expandRv.apply(dayContext, FrameLayout(dayContext))
        val inflatedNight = nightRv.apply(dayContext, FrameLayout(dayContext))
        val inflatedLight = lightRv.apply(dayContext, FrameLayout(dayContext))
        assertEquals(View.VISIBLE, inflatedExpand.findViewById<View>(R.id.live_island_locator_bar).visibility)

        val expandBitmap = (inflatedExpand.findViewById<ImageView>(R.id.live_island_icon).drawable as? BitmapDrawable)?.bitmap
        val nightBitmap = (inflatedNight.findViewById<ImageView>(R.id.live_island_icon).drawable as? BitmapDrawable)?.bitmap
        val lightBitmap = (inflatedLight.findViewById<ImageView>(R.id.live_island_icon).drawable as? BitmapDrawable)?.bitmap
        assertNotNull(expandBitmap)
        assertNotNull(nightBitmap)
        assertNotNull(lightBitmap)
        assertEquals(96, expandBitmap!!.width)
        assertEquals(96, expandBitmap.height)
        assertEquals(96, lightBitmap!!.width)
        assertEquals(96, lightBitmap.height)

        val expandRgb = findFirstOpaquePixelRgb(expandBitmap)
        val nightRgb = findFirstOpaquePixelRgb(nightBitmap!!)
        val lightRgb = findFirstOpaquePixelRgb(lightBitmap)
        assertEquals(0xFFFFFF, expandRgb)
        assertEquals(0xFFFFFF, nightRgb)
        assertEquals(0x1C1C1E, lightRgb)
        assertNotEquals(expandRgb, lightRgb)

        val dayLargeBitmap = (dayNotif.getLargeIcon()?.loadDrawable(dayContext) as? BitmapDrawable)?.bitmap
        val nightLargeBitmap = (nightNotif.getLargeIcon()?.loadDrawable(nightContext) as? BitmapDrawable)?.bitmap
        assertNotNull(dayLargeBitmap)
        assertNotNull(nightLargeBitmap)
        assertEquals(0x1C1C1E, findFirstOpaquePixelRgb(dayLargeBitmap!!))
        assertEquals(0xFFFFFF, findFirstOpaquePixelRgb(nightLargeBitmap!!))

        // 2. CustomText ("text:A1" and CJK "text:藥"): both bind distinct dark/light Bitmaps
        for (spec in listOf("text:A1", "text:藥")) {
            val textNotif = renderer.buildNotification(
                context = dayContext,
                snapshot = baseSnapshot.copy(iconEmoji = spec),
            )
            val textExtras = requireNotNull(textNotif.extras)
            val textLightRv = requireNotNull(
                BundleCompat.getParcelable(textExtras, "miui.focus.rv", RemoteViews::class.java),
            )
            val textExpandRv = requireNotNull(
                BundleCompat.getParcelable(textExtras, "miui.focus.rv.island.expand", RemoteViews::class.java),
            )
            val textDarkBmp = (
                textExpandRv.apply(dayContext, FrameLayout(dayContext))
                    .findViewById<ImageView>(R.id.live_island_icon).drawable as? BitmapDrawable
                )?.bitmap
            val textLightBmp = (
                textLightRv.apply(dayContext, FrameLayout(dayContext))
                    .findViewById<ImageView>(R.id.live_island_icon).drawable as? BitmapDrawable
                )?.bitmap
            assertNotNull("Dark bitmap missing for $spec", textDarkBmp)
            assertNotNull("Light bitmap missing for $spec", textLightBmp)
            assertEquals(96, textDarkBmp!!.width)
            assertEquals(96, textLightBmp!!.width)
            assertEquals(Color.TRANSPARENT, textDarkBmp.getPixel(0, 0))
            assertEquals(Color.TRANSPARENT, textLightBmp.getPixel(0, 0))
            val textDarkRgb = findFirstOpaquePixelRgb(textDarkBmp)
            val textLightRgb = findFirstOpaquePixelRgb(textLightBmp)
            if (spec == "text:A1") {
                assertEquals(0xFFFFFF, textDarkRgb)
                assertEquals(0x1C1C1E, textLightRgb)
            } else {
                if (textDarkRgb != null) assertEquals(0xFFFFFF, textDarkRgb)
                if (textLightRgb != null) assertEquals(0x1C1C1E, textLightRgb)
            }
            assertNotNull(textNotif.getLargeIcon())
        }
    }

    @Test
    fun buildNotification_legacyRawEmojiAndNull_fallBackToBellDrawablesWithoutLargeIcon() {
        val baseSnapshot = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "隨身包",
            checkedCount = 1,
            totalCount = 5,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = 1_760_003_600_000L,
            remainingMinutes = 60L,
            currentPreviewItemId = 201L,
            currentPreviewItemTitle = "行動電源",
            previewIndex = 0,
            uncheckedCount = 4,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
        )

        for (legacyInput in listOf("🎒", "💊", "icon:unknown_legacy", null)) {
            val notification = renderer.buildNotification(
                context = context,
                snapshot = baseSnapshot.copy(iconEmoji = legacyInput),
            )
            val extras = requireNotNull(notification.extras)
            assertFalse(extras.getString("miui.focus.param").isNullOrBlank())
            assertNotNull(extras.getBundle("miui.focus.pics"))
            assertNull("Legacy input $legacyInput must not set largeIcon", notification.getLargeIcon())
            assertEquals(R.drawable.ic_notification_bell, notification.smallIcon.resId)

            val lightRv = requireNotNull(
                BundleCompat.getParcelable(extras, "miui.focus.rv", RemoteViews::class.java),
            )
            val nightRv = requireNotNull(
                BundleCompat.getParcelable(extras, "miui.focus.rvNight", RemoteViews::class.java),
            )
            val expandRv = requireNotNull(
                BundleCompat.getParcelable(extras, "miui.focus.rv.island.expand", RemoteViews::class.java),
            )

            listOf(lightRv, nightRv, expandRv).forEach { rv ->
                val inflated = rv.apply(context, FrameLayout(context))
                val iconDrawable = inflated.findViewById<ImageView>(R.id.live_island_icon).drawable
                assertNotNull("Bell fallback drawable must exist for $legacyInput", iconDrawable)
                assertFalse(
                    "Legacy input $legacyInput must fall back to VectorDrawable bell instead of Bitmap",
                    iconDrawable is BitmapDrawable,
                )
            }
        }
    }

    private fun createModeContext(nightMode: Boolean): Context {
        val config = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return context.createConfigurationContext(config)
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
