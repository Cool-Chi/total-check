package com.example.totalcheck.data.liveupdate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.totalcheck.data.parser.ChecklistTransferCodec

/**
 * 純離線即時動態圖示繪製器 (0 網路依賴, 0 Compose 依賴):
 * 以透明背景直繪單一 Emoji 或向量風格操作圖示 (勾選／復原) 為高解析 96x96 ARGB_8888 Bitmap,
 * 供 HyperIsland HyperPicture／HyperAction 與標準通知 LargeIcon 使用.
 */
object EmojiIconRenderer {

    const val DEFAULT_SIZE_PX = 96
    const val FORWARD_DOT_SIZE_PX = 48
    const val DEFAULT_ICON_STROKE_ARGB: Int = 0xFFF2F4F7.toInt()
    private const val MIN_SIZE_PX = 24
    private const val MAX_SIZE_PX = 256
    private const val GLYPH_TEXT_SIZE_RATIO = 0.76f
    private const val CHECK_STROKE_WIDTH_RATIO = 0.11f
    private const val UNDO_STROKE_WIDTH_RATIO = 0.105f
    private const val CLOCK_STROKE_WIDTH_RATIO = 0.085f
    private const val CLOCK_CENTER_RATIO = 0.48f
    private const val CLOCK_RADIUS_RATIO = 0.28f
    private const val CLOCK_ARC_START_DEGREES = 95f
    private const val CLOCK_ARC_SWEEP_DEGREES = 260f
    private const val CLOCK_MINUTE_HAND_LENGTH_RATIO = 0.14f
    private const val CLOCK_HOUR_HAND_LENGTH_RATIO = 0.10f
    private const val CLOCK_PLUS_CENTER_RATIO = 0.71f
    private const val CLOCK_PLUS_ARM_RATIO = 0.095f
    private const val FORWARD_DOT_OUTER_GLOW_ALPHA = 0x4D
    private const val FORWARD_DOT_MID_GLOW_ALPHA = 0x8C
    private const val FORWARD_DOT_RING_ARGB: Int = 0xFFF2F4F7.toInt()

    /**
     * 單一字素簇清洗輔助工具 (委派至純 Kotlin 實作以與備份編解碼器規則 100% 一致).
     */
    fun sanitizeSingleEmoji(raw: String?): String? {
        return ChecklistTransferCodec.sanitizeLiveIconEmoji(raw)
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
            val metrics = paint.fontMetrics
            val centerX = safeSize / 2f
            val baselineY = (safeSize / 2f) - ((metrics.ascent + metrics.descent) / 2f)
            canvas.drawText(emoji, centerX, baselineY, paint)
            bitmap
        }.getOrNull()
    }

    /**
     * 以原生 Canvas + Paint 離線繪製高解析透明底向量風格勾選圖示 (✓).
     */
    fun renderCheckIconBitmap(
        strokeColorArgb: Int,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            val s = safeSize.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColorArgb
                style = Paint.Style.STROKE
                strokeWidth = s * CHECK_STROKE_WIDTH_RATIO
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val path = Path().apply {
                moveTo(s * 0.25f, s * 0.53f)
                lineTo(s * 0.43f, s * 0.71f)
                lineTo(s * 0.76f, s * 0.33f)
            }
            canvas.drawPath(path, paint)
            bitmap
        }.getOrNull()
    }

    /**
     * 以原生 Canvas + Paint 離線繪製高解析透明底向量風格復原圖示 (↶).
     */
    fun renderUndoIconBitmap(
        strokeColorArgb: Int,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            val s = safeSize.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColorArgb
                style = Paint.Style.STROKE
                strokeWidth = s * UNDO_STROKE_WIDTH_RATIO
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val arcBounds = RectF(s * 0.22f, s * 0.38f, s * 0.72f, s * 0.88f)
            val arcPath = Path().apply {
                arcTo(arcBounds, 15f, -150f, true)
            }
            val tipX = s * 0.293f
            val tipY = s * 0.453f
            val arrowHeadPath = Path().apply {
                moveTo(tipX, s * 0.285f)
                lineTo(tipX, tipY)
                lineTo(s * 0.461f, tipY)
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

    /**
     * 以原生 Canvas + Paint 離線繪製 96x96 透明底偏白 (#F2F4F7) 簡潔時鐘加時圖示 Bitmap，
     * 圓形錶框於右下角留出缺口並繪製小 "+" 號表達延長 30 分鐘語意，供單項目臨期左側圓鈕使用。
     */
    fun createExtend30mIconBitmap(
        strokeColorArgb: Int = DEFAULT_ICON_STROKE_ARGB,
        sizePx: Int = DEFAULT_SIZE_PX,
    ): Bitmap? {
        val safeSize = sizePx.coerceIn(MIN_SIZE_PX, MAX_SIZE_PX)
        return runCatching {
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)
            val s = safeSize.toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColorArgb
                style = Paint.Style.STROKE
                strokeWidth = s * CLOCK_STROKE_WIDTH_RATIO
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            val cx = s * CLOCK_CENTER_RATIO
            val cy = s * CLOCK_CENTER_RATIO
            val radius = s * CLOCK_RADIUS_RATIO
            val dialBounds = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(dialBounds, CLOCK_ARC_START_DEGREES, CLOCK_ARC_SWEEP_DEGREES, false, paint)

            val handsPath = Path().apply {
                moveTo(cx, cy - s * CLOCK_MINUTE_HAND_LENGTH_RATIO)
                lineTo(cx, cy)
                lineTo(cx + s * CLOCK_HOUR_HAND_LENGTH_RATIO, cy)
            }
            canvas.drawPath(handsPath, paint)

            val plusCenter = s * CLOCK_PLUS_CENTER_RATIO
            val plusArm = s * CLOCK_PLUS_ARM_RATIO
            canvas.drawLine(plusCenter - plusArm, plusCenter, plusCenter + plusArm, plusCenter, paint)
            canvas.drawLine(plusCenter, plusCenter - plusArm, plusCenter, plusCenter + plusArm, paint)
            bitmap
        }.getOrNull()
    }
}
