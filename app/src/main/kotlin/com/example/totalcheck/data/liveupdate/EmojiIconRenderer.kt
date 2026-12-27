package com.example.totalcheck.data.liveupdate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.example.totalcheck.data.parser.ChecklistTransferCodec

internal data class CircleBadgeGeometry(
    val centerPx: Float,
    val edgeInsetPx: Float,
    val outerRadiusPx: Float,
    val fillRadiusPx: Float,
    val borderStrokeWidthPx: Float,
    val borderStrokeRadiusPx: Float,
    val innerContentRadiusPx: Float,
    val glyphOriginPx: Float,
    val glyphSpanPx: Float,
    val checkStrokeWidthPx: Float,
    val undoStrokeWidthPx: Float,
)

/**
 * 純離線即時動態圖示繪製器 (0 網路依賴, 0 Compose 依賴):
 * 以透明背景直繪單一 Emoji 或向量風格操作圖示 (勾選／復原, 含可選深色毛玻璃圓底與柔和半透明白細邊框)
 * 為高解析 96x96 ARGB_8888 Bitmap, 供 HyperIsland HyperPicture／HyperAction 與標準通知 LargeIcon 使用.
 */
object EmojiIconRenderer {

    const val DEFAULT_SIZE_PX = 96
    const val FORWARD_DOT_SIZE_PX = 48
    const val DEFAULT_ICON_STROKE_ARGB: Int = 0xFFF2F4F7.toInt()
    internal const val DEFAULT_CIRCLE_BORDER_ARGB: Int = 0x59FFFFFF
    private const val MIN_SIZE_PX = 24
    private const val MAX_SIZE_PX = 256
    private const val GLYPH_TEXT_SIZE_RATIO = 0.76f
    private const val CHECK_STROKE_WIDTH_RATIO = 0.11f
    private const val UNDO_STROKE_WIDTH_RATIO = 0.105f
    private const val CIRCLE_EDGE_INSET_RATIO = 0.09f
    private const val CIRCLE_BORDER_WIDTH_RATIO = 0.035f
    private const val FORWARD_DOT_OUTER_GLOW_ALPHA = 0x4D
    private const val FORWARD_DOT_MID_GLOW_ALPHA = 0x8C
    private const val FORWARD_DOT_RING_ARGB: Int = 0xFFF2F4F7.toInt()

    /**
     * 純 Kotlin 圓形動作鈕畫布幾何計算:
     * 保留 9% 外圈透明留白以兼顧抗鋸齒裁切與相鄰膠囊按鈕間距,
     * 讓細邊框描邊外緣精準貼齊圓底外半徑, 並依內縮圓形直徑等比計算內部符號畫框與筆畫線寬.
     */
    internal fun computeCircleBadgeGeometry(sizePx: Int = DEFAULT_SIZE_PX): CircleBadgeGeometry {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX).toFloat()
        val center = safeSize / 2f
        val edgeInset = safeSize * CIRCLE_EDGE_INSET_RATIO
        val outerRadius = (center - edgeInset).coerceAtLeast(1f)
        val borderStrokeWidth = (safeSize * CIRCLE_BORDER_WIDTH_RATIO).coerceAtLeast(1f)
        val borderStrokeRadius = (outerRadius - borderStrokeWidth / 2f).coerceAtLeast(0.5f)
        val innerContentRadius = (outerRadius - borderStrokeWidth).coerceAtLeast(0.5f)
        val glyphSpan = (outerRadius * 2f).coerceAtLeast(1f)
        val glyphOrigin = center - glyphSpan / 2f
        val checkStrokeWidth = glyphSpan * CHECK_STROKE_WIDTH_RATIO
        val undoStrokeWidth = glyphSpan * UNDO_STROKE_WIDTH_RATIO
        return CircleBadgeGeometry(
            centerPx = center,
            edgeInsetPx = edgeInset,
            outerRadiusPx = outerRadius,
            fillRadiusPx = outerRadius,
            borderStrokeWidthPx = borderStrokeWidth,
            borderStrokeRadiusPx = borderStrokeRadius,
            innerContentRadiusPx = innerContentRadius,
            glyphOriginPx = glyphOrigin,
            glyphSpanPx = glyphSpan,
            checkStrokeWidthPx = checkStrokeWidth,
            undoStrokeWidthPx = undoStrokeWidth,
        )
    }

    private fun drawCircleBadgeIfNeeded(
        canvas: Canvas,
        safeSize: Int,
        backgroundColorArgb: Int?,
        borderColorArgb: Int?,
    ) {
        if (backgroundColorArgb == null && borderColorArgb == null) return
        val geometry = computeCircleBadgeGeometry(safeSize)
        if (backgroundColorArgb != null && Color.alpha(backgroundColorArgb) > 0) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = backgroundColorArgb
                style = Paint.Style.FILL
            }
            canvas.drawCircle(
                geometry.centerPx,
                geometry.centerPx,
                geometry.fillRadiusPx,
                fillPaint,
            )
        }
        if (borderColorArgb != null && Color.alpha(borderColorArgb) > 0) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = borderColorArgb
                style = Paint.Style.STROKE
                strokeWidth = geometry.borderStrokeWidthPx
            }
            canvas.drawCircle(
                geometry.centerPx,
                geometry.centerPx,
                geometry.borderStrokeRadiusPx,
                borderPaint,
            )
        }
    }

    /**
     * 單一字素簇清洗輔助工具 (委派至純 Kotlin 實作以與備份編解碼器規則 100% 一致).
     */
    fun sanitizeSingleEmoji(raw: String?): String? {
        return ChecklistTransferCodec.sanitizeLiveIconEmoji(raw)
    }

    /**
     * 純 Kotlin Emoji 視覺垂直居中基線計算：
     * 優先以實際字形邊界框中心 ((boundsTop + boundsBottom) / 2f) 校正畫布中心，
     * 當字型邊界為空時安全回退至 fontMetrics ascent/descent 中點。
     */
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

    /**
     * 將單一 Emoji 繪製於透明背景 Bitmap; 若輸入無效或繪製失敗回傳 null 以退回預設鈴鐺圖示.
     */
    fun renderToBitmap(
        rawEmoji: String?,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        val emoji = sanitizeSingleEmoji(rawEmoji) ?: return null
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            val paint = Paint(
                Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.SUBPIXEL_TEXT_FLAG
            ).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = safeSize * GLYPH_TEXT_SIZE_RATIO
            }
            val bounds = Rect()
            paint.getTextBounds(emoji, 0, emoji.length, bounds)
            val metrics = paint.fontMetrics
            val centerX = safeSize / 2f
            val baselineY = computeVerticalCenteredBaselineY(
                canvasHeightPx = safeSize.toFloat(),
                boundsTop = bounds.top,
                boundsBottom = bounds.bottom,
                hasNonEmptyBounds = !bounds.isEmpty && bounds.height() > 0,
                fontAscent = metrics.ascent,
                fontDescent = metrics.descent,
            )
            canvas.drawText(emoji, centerX, baselineY, paint)
            bitmap
        }.getOrNull()
    }

    /**
     * 以原生 Canvas + Paint 離線繪製高解析向量風格勾選圖示 (✓),
     * 支援選配自繪圓形毛玻璃背景填色與柔和半透明白細圓形邊框.
     */
    fun renderCheckIconBitmap(
        strokeColorArgb: Int,
        sizePx: Int = DEFAULT_SIZE_PX,
        backgroundColorArgb: Int? = null,
        borderColorArgb: Int? = null,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            drawCircleBadgeIfNeeded(
                canvas = canvas,
                safeSize = safeSize,
                backgroundColorArgb = backgroundColorArgb,
                borderColorArgb = borderColorArgb,
            )
            val hasCircleBadge = backgroundColorArgb != null || borderColorArgb != null
            val geometry = if (hasCircleBadge) computeCircleBadgeGeometry(safeSize) else null
            val origin = geometry?.glyphOriginPx ?: 0f
            val span = geometry?.glyphSpanPx ?: safeSize.toFloat()
            val strokeWidthPx = geometry?.checkStrokeWidthPx ?: (span * CHECK_STROKE_WIDTH_RATIO)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColorArgb
                style = Paint.Style.STROKE
                strokeWidth = strokeWidthPx
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val path = Path().apply {
                moveTo(origin + span * 0.25f, origin + span * 0.53f)
                lineTo(origin + span * 0.43f, origin + span * 0.71f)
                lineTo(origin + span * 0.76f, origin + span * 0.33f)
            }
            canvas.drawPath(path, paint)
            bitmap
        }.getOrNull()
    }

    /**
     * 以原生 Canvas + Paint 離線繪製高解析向量風格復原圖示 (↶),
     * 支援選配自繪圓形毛玻璃背景填色與柔和半透明白細圓形邊框.
     */
    fun renderUndoIconBitmap(
        strokeColorArgb: Int,
        sizePx: Int = DEFAULT_SIZE_PX,
        backgroundColorArgb: Int? = null,
        borderColorArgb: Int? = null,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            drawCircleBadgeIfNeeded(
                canvas = canvas,
                safeSize = safeSize,
                backgroundColorArgb = backgroundColorArgb,
                borderColorArgb = borderColorArgb,
            )
            val hasCircleBadge = backgroundColorArgb != null || borderColorArgb != null
            val geometry = if (hasCircleBadge) computeCircleBadgeGeometry(safeSize) else null
            val origin = geometry?.glyphOriginPx ?: 0f
            val span = geometry?.glyphSpanPx ?: safeSize.toFloat()
            val strokeWidthPx = geometry?.undoStrokeWidthPx ?: (span * UNDO_STROKE_WIDTH_RATIO)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColorArgb
                style = Paint.Style.STROKE
                strokeWidth = strokeWidthPx
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val arcBounds = RectF(
                origin + span * 0.22f,
                origin + span * 0.38f,
                origin + span * 0.72f,
                origin + span * 0.88f,
            )
            val arcPath = Path().apply {
                arcTo(arcBounds, 15f, -150f, true)
            }
            val tipX = origin + span * 0.293f
            val tipY = origin + span * 0.453f
            val arrowHeadPath = Path().apply {
                moveTo(tipX, origin + span * 0.285f)
                lineTo(tipX, tipY)
                lineTo(origin + span * 0.461f, tipY)
            }
            canvas.drawPath(arcPath, paint)
            canvas.drawPath(arrowHeadPath, paint)
            bitmap
        }.getOrNull()
    }

    /**
     * 以原生 Canvas + Paint 離線繪製 48x48 透明底帶柔和外圈光暈的圓點滑塊 Bitmap，
     * 供 HyperIsland setProgressBar(..., picForwardKey = ...) 前端動態滑塊使用。
     */
    fun createProgressForwardDotBitmap(
        accentArgb: Int,
        sizePx: Int = FORWARD_DOT_SIZE_PX,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        val rgb = accentArgb and 0x00FFFFFF
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            val s = safeSize.toFloat()
            val center = s / 2f

            val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (FORWARD_DOT_OUTER_GLOW_ALPHA shl 24) or rgb
                style = Paint.Style.FILL
            }
            val midGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (FORWARD_DOT_MID_GLOW_ALPHA shl 24) or rgb
                style = Paint.Style.FILL
            }
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (0xFF shl 24) or rgb
                style = Paint.Style.FILL
            }
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = FORWARD_DOT_RING_ARGB
                style = Paint.Style.STROKE
                strokeWidth = s * 0.055f
            }

            canvas.drawCircle(center, center, s * 0.46f, outerGlowPaint)
            canvas.drawCircle(center, center, s * 0.34f, midGlowPaint)
            canvas.drawCircle(center, center, s * 0.24f, corePaint)
            canvas.drawCircle(center, center, s * 0.24f, ringPaint)
            bitmap
        }.getOrNull()
    }
}
