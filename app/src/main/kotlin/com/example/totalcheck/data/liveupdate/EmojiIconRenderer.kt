package com.example.totalcheck.data.liveupdate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.totalcheck.data.parser.ChecklistTransferCodec

/**
 * 純離線 Emoji 圖示繪製器 (0 網路依賴, 0 Compose 依賴):
 * 以透明背景直繪單一 Emoji 輪廓為高解析 96x96 ARGB_8888 Bitmap,
 * 供 HyperIsland HyperPicture 與標準通知 LargeIcon 使用; 空值或無效字串回傳 null 退回預設圖示.
 */
object EmojiIconRenderer {

    const val DEFAULT_SIZE_PX = 96
    private const val MIN_SIZE_PX = 24
    private const val MAX_SIZE_PX = 256
    private const val GLYPH_TEXT_SIZE_RATIO = 0.76f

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
}
