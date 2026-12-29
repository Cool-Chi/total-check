package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppLanguageManager
import org.json.JSONObject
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
        assertNotNull("Checklist notification must keep contentIntent for bottom handle", notification.contentIntent)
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
        val locatorView = inflatedDark.findViewById<ImageView>(R.id.live_island_locator_bar)

        assertFalse("Checklist card root should rely on notification contentIntent", inflatedDark.hasOnClickListeners())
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
        assertTrue(inflatedDark.findViewById<View>(R.id.live_island_btn_prev).hasOnClickListeners())
        assertTrue(inflatedDark.findViewById<View>(R.id.live_island_btn_next).hasOnClickListeners())
        val locatorBitmap = (locatorView.drawable as? BitmapDrawable)?.bitmap
        assertNotNull(locatorBitmap)
        assertEquals(540, locatorBitmap!!.width)
        assertEquals(40, locatorBitmap.height)

        val inflatedLight = lightRv!!.apply(context, FrameLayout(context))
        assertFalse("Checklist light card root should rely on notification contentIntent", inflatedLight.hasOnClickListeners())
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
        assertNull("Single-item notification must omit contentIntent to hide bottom handle", expiringNotif.contentIntent)
        val expiringExtras = requireNotNull(expiringNotif.extras)
        val expiringLightRv = requireNotNull(
            BundleCompat.getParcelable(expiringExtras, "miui.focus.rv", RemoteViews::class.java),
        )
        val expiringNightRv = requireNotNull(
            BundleCompat.getParcelable(expiringExtras, "miui.focus.rvNight", RemoteViews::class.java),
        )
        val expiringRv = requireNotNull(
            BundleCompat.getParcelable(expiringExtras, "miui.focus.rv.island.expand", RemoteViews::class.java),
        )
        listOf(expiringLightRv, expiringNightRv, expiringRv).forEach { rv ->
            val inflated = rv.apply(context, FrameLayout(context))
            val rootView = inflated.findViewById<View>(R.id.live_island_card_root)
            val extendBtn = inflated.findViewById<View>(R.id.live_island_btn_extend)
            val primaryBtn = inflated.findViewById<View>(R.id.live_island_btn_primary)
            assertTrue("Single-item card root must bind openIntent click", rootView.hasOnClickListeners())
            assertTrue("Extend button must keep independent click", extendBtn.hasOnClickListeners())
            assertTrue("Primary button must keep independent click", primaryBtn.hasOnClickListeners())
        }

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
        assertNull("Single-item undo notification must omit contentIntent", undoNotif.contentIntent)
        val undoRv = BundleCompat.getParcelable(
            requireNotNull(undoNotif.extras),
            "miui.focus.rv.island.expand",
            RemoteViews::class.java,
        )!!
        val undoView = undoRv.apply(context, FrameLayout(context))
        assertTrue(undoView.findViewById<View>(R.id.live_island_card_root).hasOnClickListeners())
        assertEquals(View.GONE, undoView.findViewById<View>(R.id.live_island_btn_extend).visibility)
        assertEquals(View.VISIBLE, undoView.findViewById<View>(R.id.live_island_btn_primary).visibility)
        assertTrue(undoView.findViewById<View>(R.id.live_island_btn_primary).hasOnClickListeners())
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
    fun buildNotification_lightAndDarkCards_enforceRootCenteringTopCapsulesUnifiedNavSpecsAndZeroRawViewNodes() {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val expectedTopWidthPx = Math.round(68f * density)
        val expectedTopHeightPx = Math.round(42f * density)
        val expectedIconSizePx = Math.round(42f * density)
        val expectedLocatorHeightPx = Math.round(20f * density)
        val expectedRootMinHeightPx = Math.round(84f * density)
        val expectedRootHorizontalPadPx = Math.round(16f * density)
        val expectedRootVerticalPadPx = Math.round(12f * density)
        val expectedNavRowHeightPx = Math.round(34f * density)
        val expectedNavRowTopMarginPx = Math.round(12f * density)
        val expectedNavRowBottomMarginPx = Math.round(8f * density)
        val expectedNavBtnWidthPx = Math.round(48f * density)
        val expectedNavBtnHeightPx = Math.round(34f * density)
        val expectedNavHorizontalPadPx = Math.round(13f * density)
        val expectedNavVerticalPadPx = Math.round(6f * density)
        val expectedChevronIntrinsicPx = Math.round(22f * density)
        val expectedTitleTextSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, metrics)
        val expectedSubtitleTextSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, metrics)
        val expectedButtonTextSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, metrics)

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
        assertNotNull("Checklist notification must keep contentIntent", notification.contentIntent)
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

        listOf(
            lightRv to false,
            darkRv to true,
            expandRv to true,
        ).forEach { (rv, isDark) ->
            val inflated = rv.apply(context, FrameLayout(context)) as LinearLayout
            assertNoRawViewTags(inflated)

            val iconView = inflated.findViewById<ImageView>(R.id.live_island_icon)
            val titleView = inflated.findViewById<TextView>(R.id.live_island_title)
            val prefixView = inflated.findViewById<TextView>(R.id.live_island_subtitle_prefix)
            val timeView = inflated.findViewById<TextView>(R.id.live_island_subtitle_time)
            val extendBtn = inflated.findViewById<TextView>(R.id.live_island_btn_extend)
            val primaryBtn = inflated.findViewById<TextView>(R.id.live_island_btn_primary)
            val navRow = inflated.findViewById<LinearLayout>(R.id.live_island_nav_row)
            val prevBtn = inflated.findViewById<ImageView>(R.id.live_island_btn_prev)
            val nextBtn = inflated.findViewById<ImageView>(R.id.live_island_btn_next)
            val locatorView = inflated.findViewById<ImageView>(R.id.live_island_locator_bar)

            assertEquals(expectedRootMinHeightPx, inflated.minimumHeight)
            assertEquals(Gravity.CENTER_VERTICAL, inflated.gravity and Gravity.VERTICAL_GRAVITY_MASK)
            assertEquals(expectedRootHorizontalPadPx, inflated.paddingStart)
            assertEquals(expectedRootHorizontalPadPx, inflated.paddingEnd)
            assertEquals(expectedRootVerticalPadPx, inflated.paddingTop)
            assertEquals(expectedRootVerticalPadPx, inflated.paddingBottom)
            assertEquals(expectedIconSizePx, iconView.layoutParams.width)
            assertEquals(expectedIconSizePx, iconView.layoutParams.height)
            assertEquals(expectedLocatorHeightPx, locatorView.layoutParams.height)

            assertEquals(expectedTitleTextSizePx, titleView.textSize, 0.05f)
            assertEquals(expectedSubtitleTextSizePx, prefixView.textSize, 0.05f)
            assertEquals(expectedSubtitleTextSizePx, timeView.textSize, 0.05f)
            val expectedSubtitleColor = if (isDark) 0x99FFFFFF.toInt() else 0xFF636366.toInt()
            assertEquals(expectedSubtitleColor, prefixView.currentTextColor)
            assertEquals(expectedSubtitleColor, timeView.currentTextColor)

            listOf<View>(extendBtn, primaryBtn).forEach { button ->
                assertEquals(expectedTopWidthPx, button.layoutParams.width)
                assertEquals(expectedTopHeightPx, button.layoutParams.height)
            }
            assertEquals(expectedButtonTextSizePx, extendBtn.textSize, 0.05f)
            assertEquals(expectedButtonTextSizePx, primaryBtn.textSize, 0.05f)
            assertEquals(1, extendBtn.maxLines)
            assertEquals(1, primaryBtn.maxLines)
            assertEquals(Gravity.CENTER, extendBtn.gravity)
            assertEquals(Gravity.CENTER, primaryBtn.gravity)

            // Finalized Style A unified nav bar assertions
            assertEquals(View.VISIBLE, navRow.visibility)
            assertEquals(expectedNavRowHeightPx, navRow.layoutParams.height)
            val navRowMargins = navRow.layoutParams as ViewGroup.MarginLayoutParams
            assertEquals(expectedNavRowTopMarginPx, navRowMargins.topMargin)
            assertEquals(expectedNavRowBottomMarginPx, navRowMargins.bottomMargin)
            listOf(prevBtn, nextBtn).forEach { btn ->
                assertEquals(expectedNavBtnWidthPx, btn.layoutParams.width)
                assertEquals(expectedNavBtnHeightPx, btn.layoutParams.height)
                assertEquals(expectedNavHorizontalPadPx, btn.paddingStart)
                assertEquals(expectedNavHorizontalPadPx, btn.paddingEnd)
                assertEquals(expectedNavVerticalPadPx, btn.paddingTop)
                assertEquals(expectedNavVerticalPadPx, btn.paddingBottom)
                assertEquals(ImageView.ScaleType.CENTER_INSIDE, btn.scaleType)
                assertEquals(Color.TRANSPARENT, (btn.background as? ColorDrawable)?.color)
                assertNotNull(btn.drawable)
                assertEquals(expectedChevronIntrinsicPx, btn.drawable.intrinsicWidth)
                assertEquals(expectedChevronIntrinsicPx, btn.drawable.intrinsicHeight)
                assertTrue(btn.hasOnClickListeners())
            }
            val locatorBitmap = (locatorView.drawable as? BitmapDrawable)?.bitmap
            assertNotNull(locatorBitmap)
            assertEquals(540, locatorBitmap!!.width)
            assertEquals(40, locatorBitmap.height)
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

    @Test
    fun buildNotification_collapsedIsland_removesCircularRingAndUsesCountdownOrRightStatus() {
        val targetEndMillis = 1_760_003_600_000L
        val timedChecklist = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = null,
            title = "Carry-On",
            checkedCount = 2,
            totalCount = 7,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = targetEndMillis,
            remainingMinutes = 60L,
            iconEmoji = "icon:luggage",
            currentPreviewItemId = 201L,
            currentPreviewItemTitle = "Passport",
            previewIndex = 0,
            uncheckedCount = 5,
            isExpiringSoon = false,
            isPendingCloseUndo = false,
            isAlwaysOn = false,
        )
        val timedExpiringItem = LiveSessionRenderSnapshot(
            checklistId = 10L,
            itemId = 42L,
            title = "Take Meds",
            subtitle = "Daily",
            checkedCount = 0,
            totalCount = 1,
            startAtMillis = 1_760_000_000_000L,
            endAtMillis = targetEndMillis,
            remainingMinutes = 15L,
            iconEmoji = "icon:pill",
            isExpiringSoon = true,
            isPendingCloseUndo = false,
            isAlwaysOn = false,
        )
        val undoItem = timedExpiringItem.copy(isPendingCloseUndo = true)
        val alwaysOnChecklist = timedChecklist.copy(
            checkedCount = 0,
            totalCount = 7,
            endAtMillis = 0L,
            remainingMinutes = 0L,
            isAlwaysOn = true,
        )
        val alwaysOnItem = timedExpiringItem.copy(
            endAtMillis = 0L,
            remainingMinutes = 0L,
            isExpiringSoon = false,
            isAlwaysOn = true,
        )

        try {
            AppLanguageManager.writeCachedLanguage(context, AppLanguage.EN)

            // 1. Timed active checklist & single-item: icon-only small island + big island native countdown, zero ring
            for (snapshot in listOf(timedChecklist, timedExpiringItem)) {
                val (smallIsland, bigIsland) = extractIslandAreas(
                    renderer.buildNotification(context = context, snapshot = snapshot),
                )
                assertTrue(smallIsland.toString().contains("pic.totalcheck.live_session"))
                assertFalse(smallIsland.toString().contains("progressInfo"))
                assertFalse(bigIsland.toString().contains("progressInfo"))
                assertTrue(bigIsland.toString().contains("pic.totalcheck.live_session"))
                assertTrue(bigIsland.toString().contains("1760003600000"))
                bigIsland.optJSONObject("imageTextInfoLeft")?.let { left ->
                    assertNull(left.optJSONObject("textInfo"))
                    assertNull(left.optJSONObject("progressInfo"))
                }
            }

            // 2. Undo grace (EN): left icon only + right "Undo"
            assertBigIslandLeftIconAndRightText(
                snapshot = undoItem,
                expectedRightTitle = "Undo",
            )

            // 3. 24hr always-on checklist: left icon only + right "0/7"
            assertBigIslandLeftIconAndRightText(
                snapshot = alwaysOnChecklist,
                expectedRightTitle = "0/7",
            )

            // 4. 24hr always-on single-item (EN): left icon only + right "ON"
            assertBigIslandLeftIconAndRightText(
                snapshot = alwaysOnItem,
                expectedRightTitle = "ON",
            )

            // 5. Traditional Chinese localization checks for Undo ("復原") and single-item Always-On ("常駐")
            AppLanguageManager.writeCachedLanguage(context, AppLanguage.ZH_HANT)
            assertBigIslandLeftIconAndRightText(
                snapshot = undoItem,
                expectedRightTitle = "復原",
            )
            assertBigIslandLeftIconAndRightText(
                snapshot = alwaysOnItem,
                expectedRightTitle = "常駐",
            )
        } finally {
            AppLanguageManager.writeCachedLanguage(context, AppLanguage.SYSTEM)
        }
    }

    private fun extractIslandAreas(notification: android.app.Notification): Pair<JSONObject, JSONObject> {
        val extras = requireNotNull(notification.extras)
        val focusParam = requireNotNull(extras.getString("miui.focus.param"))
        val root = JSONObject(focusParam)
        val paramIsland = root.getJSONObject("param_v2").getJSONObject("param_island")
        return paramIsland.getJSONObject("smallIslandArea") to paramIsland.getJSONObject("bigIslandArea")
    }

    private fun assertBigIslandLeftIconAndRightText(
        snapshot: LiveSessionRenderSnapshot,
        expectedRightTitle: String,
    ) {
        val (smallIsland, bigIsland) = extractIslandAreas(
            renderer.buildNotification(context = context, snapshot = snapshot),
        )
        assertTrue(smallIsland.toString().contains("pic.totalcheck.live_session"))
        assertFalse(smallIsland.toString().contains("progressInfo"))
        assertFalse(bigIsland.toString().contains("progressInfo"))

        val left = requireNotNull(bigIsland.optJSONObject("imageTextInfoLeft"))
        assertEquals("miui.focus.pic_pic.totalcheck.live_session", left.getJSONObject("picInfo").getString("pic"))
        assertNull(left.optJSONObject("textInfo"))
        assertNull(left.optJSONObject("progressInfo"))

        val rightText = requireNotNull(bigIsland.optJSONObject("imageTextInfoRight")?.optJSONObject("textInfo"))
        assertEquals(expectedRightTitle, rightText.getString("title"))
        assertTrue(rightText.getBoolean("narrowFont"))
    }

    private fun createModeContext(nightMode: Boolean): Context {
        val config = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (nightMode) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return context.createConfigurationContext(config)
    }

    private fun assertNoRawViewTags(root: View) {
        assertFalse(
            "RemoteViews layout must not contain raw <View> tag (causes InflateException)",
            root.javaClass == View::class.java,
        )
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                assertNoRawViewTags(root.getChildAt(i))
            }
        }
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
