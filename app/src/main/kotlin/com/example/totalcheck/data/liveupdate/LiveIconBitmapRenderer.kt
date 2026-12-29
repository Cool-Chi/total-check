package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.LiveIconSpec
import kotlin.math.roundToInt

/**
 * 純離線即時動態雙色面圖示繪製器 (0 網路依賴, 0 Compose 依賴, 0 ui.* 依賴):
 * 依 [LiveIconSpec] 繪製 `sizePx x sizePx ARGB_8888` 透明底 Bitmap:
 * - [LiveIconSpec.DefaultBell]: 回傳 null, 沿用既有預設鈴鐺靜態資源路徑.
 * - [LiveIconSpec.LibraryIcon]: 載入實心純白 VectorDrawable, 留 10% 內距防裁切, 依深淺面著純白或深灰 (#1C1C1E).
 * - [LiveIconSpec.CustomText]: 繪製 1..2 個字素簇, 1 字較大居中, 2 字自動縮放粗體置中防截斷;
 *   純文字依深淺面著色, 彩色 Emoji 字元不加 ColorFilter 保留原色.
 */
object LiveIconBitmapRenderer {

    const val DEFAULT_SIZE_PX: Int = 96
    const val DARK_SURFACE_TINT_ARGB: Int = 0xFFFFFFFF.toInt()
    const val LIGHT_SURFACE_TINT_ARGB: Int = 0xFF1C1C1E.toInt()

    private const val MIN_SIZE_PX: Int = 24
    private const val MAX_SIZE_PX: Int = 256
    private const val VECTOR_INSET_RATIO: Float = 0.10f
    private const val SINGLE_TEXT_SIZE_RATIO: Float = 0.66f
    private const val SINGLE_EMOJI_SIZE_RATIO: Float = 0.72f
    private const val DOUBLE_TEXT_SIZE_RATIO: Float = 0.44f
    private const val MAX_SINGLE_TEXT_WIDTH_RATIO: Float = 0.84f
    private const val MAX_DOUBLE_TEXT_WIDTH_RATIO: Float = 0.88f
    private const val MIN_TEXT_SIZE_PX: Float = 8f

    fun resolveSurfaceTintArgb(isDarkSurface: Boolean): Int {
        return if (isDarkSurface) DARK_SURFACE_TINT_ARGB else LIGHT_SURFACE_TINT_ARGB
    }

    fun renderToBitmap(
        context: Context,
        spec: LiveIconSpec,
        isDarkSurface: Boolean,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        return when (spec) {
            LiveIconSpec.DefaultBell -> null
            is LiveIconSpec.LibraryIcon -> renderLibraryIcon(
                context = context,
                key = spec.key,
                isDarkSurface = isDarkSurface,
                sizePx = sizePx,
            )
            is LiveIconSpec.CustomText -> renderCustomText(
                rawText = spec.text,
                isDarkSurface = isDarkSurface,
                sizePx = sizePx,
            )
        }
    }

    internal fun computeVectorInsetPx(sizePx: Int): Int {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return (safeSize * VECTOR_INSET_RATIO).roundToInt().coerceAtLeast(1)
    }

    internal fun computeBaseTextSizePx(
        safeSize: Int,
        graphemeCount: Int,
        containsEmoji: Boolean,
    ): Float {
        val ratio = when {
            graphemeCount >= 2 -> DOUBLE_TEXT_SIZE_RATIO
            containsEmoji -> SINGLE_EMOJI_SIZE_RATIO
            else -> SINGLE_TEXT_SIZE_RATIO
        }
        return (safeSize * ratio).coerceAtLeast(MIN_TEXT_SIZE_PX)
    }

    internal fun computeVerticalCenteredBaselineY(
        canvasHeightPx: Float,
        boundsTop: Int,
        boundsBottom: Int,
        hasNonEmptyBounds: Boolean,
        fontAscent: Float,
        fontDescent: Float,
    ): Float {
        val centerY = canvasHeightPx / 2f
        return if (hasNonEmptyBounds) {
            centerY - ((boundsTop + boundsBottom) / 2f)
        } else {
            centerY - ((fontAscent + fontDescent) / 2f)
        }
    }

    internal fun containsEmojiCodePoint(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            if (isEmojiPresentationCodePoint(cp)) {
                return true
            }
            index += Character.charCount(cp)
        }
        return false
    }

    private fun renderLibraryIcon(
        context: Context,
        key: String,
        isDarkSurface: Boolean,
        sizePx: Int,
    ): Bitmap? {
        val resId = AppIconDrawableRegistry.resolveDrawableRes(
            key = key,
            outlined = false,
        ) ?: return null
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        val tintArgb = resolveSurfaceTintArgb(isDarkSurface)
        return runCatching {
            val drawable = ContextCompat.getDrawable(context, resId)?.mutate() ?: return null
            drawable.colorFilter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                BlendModeColorFilter(tintArgb, BlendMode.SRC_IN)
            } else {
                @Suppress("DEPRECATION")
                PorterDuffColorFilter(tintArgb, PorterDuff.Mode.SRC_IN)
            }
            val inset = computeVectorInsetPx(safeSize)
            drawable.setBounds(inset, inset, safeSize - inset, safeSize - inset)

            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            drawable.draw(canvas)
            bitmap
        }.getOrNull()
    }

    private fun renderCustomText(
        rawText: String,
        isDarkSurface: Boolean,
        sizePx: Int,
    ): Bitmap? {
        val sanitized = LiveIconSpec.sanitizeCustomText(rawText) ?: return null
        val clusters = LiveIconSpec.splitGraphemeClusters(sanitized)
        if (clusters.isEmpty()) return null
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        val containsEmoji = containsEmojiCodePoint(sanitized)
        val baseTextSize = computeBaseTextSizePx(
            safeSize = safeSize,
            graphemeCount = clusters.size,
            containsEmoji = containsEmoji,
        )

        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            // 不套用 ColorFilter: 純文字依 paint.color 著純白或深灰, 系統彩色 Emoji 自動保留原色
            val paint = Paint(
                Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG
            ).apply {
                color = resolveSurfaceTintArgb(isDarkSurface)
                textAlign = Paint.Align.CENTER
                typeface = if (containsEmoji && clusters.size == 1) {
                    Typeface.DEFAULT
                } else {
                    Typeface.DEFAULT_BOLD
                }
                textSize = baseTextSize
            }

            val maxWidthPx = safeSize * if (clusters.size >= 2) {
                MAX_DOUBLE_TEXT_WIDTH_RATIO
            } else {
                MAX_SINGLE_TEXT_WIDTH_RATIO
            }
            val measuredWidth = paint.measureText(sanitized)
            if (measuredWidth > maxWidthPx && measuredWidth > 0f) {
                paint.textSize = (baseTextSize * (maxWidthPx / measuredWidth))
                    .coerceAtLeast(MIN_TEXT_SIZE_PX)
            }

            val bounds = Rect()
            paint.getTextBounds(sanitized, 0, sanitized.length, bounds)
            val metrics = paint.fontMetrics
            val baselineY = computeVerticalCenteredBaselineY(
                canvasHeightPx = safeSize.toFloat(),
                boundsTop = bounds.top,
                boundsBottom = bounds.bottom,
                hasNonEmptyBounds = !bounds.isEmpty && bounds.height() > 0,
                fontAscent = metrics.ascent,
                fontDescent = metrics.descent,
            )
            canvas.drawText(sanitized, safeSize / 2f, baselineY, paint)
            bitmap
        }.getOrNull()
    }

    private fun isEmojiPresentationCodePoint(cp: Int): Boolean {
        return cp in 0x1F000..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp == 0xFE0F ||
            cp == 0x20E3 ||
            cp in 0x1F1E6..0x1F1FF
    }
}
