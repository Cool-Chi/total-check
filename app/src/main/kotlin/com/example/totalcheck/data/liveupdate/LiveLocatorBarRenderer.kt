package com.example.totalcheck.data.liveupdate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

internal enum class LocatorSlotKind {
    ACTIVE_CAPSULE,
    NORMAL_DOT,
    MICRO_DOT,
}

internal data class LiveLocatorBarModel(
    val visible: Boolean,
    val remainingCount: Int,
    val currentIndex: Int,
    val windowStart: Int,
    val windowEndExclusive: Int,
    val activeLocalIndex: Int,
    val hasLeadingMore: Boolean,
    val hasTrailingMore: Boolean,
    val slots: List<LocatorSlotKind>,
)

internal data class LiveLocatorBarPalette(
    val activeCapsuleArgb: Int,
    val inactiveDotArgb: Int,
)

internal data class LiveLocatorBarLayout(
    val canvasWidthPx: Int,
    val canvasHeightPx: Int,
    val usableWidthPx: Float,
    val scale: Float,
    val dotRadiusPx: Float,
    val microRadiusPx: Float,
    val capsuleWidthPx: Float,
    val capsuleHeightPx: Float,
    val gapPx: Float,
    val totalWidthPx: Float,
    val startXPx: Float,
    val endXPx: Float,
    val centerYPx: Float,
)

/**
 * 純離線超級島 7 格滑動視窗定位條渲染器 (0 Compose / 0 UI 依賴, 遵守 Guard 6 / ADR-016):
 * - 節點僅對應剩餘待辦佇列 (remainingCount, currentIndex), 無文字, 非進度條.
 * - remainingCount <= 1 不顯示; 2..7 完整呈現; > 7 採 7 格滑動視窗並以兩端微點 (0.6x) 暗示更多項目.
 * - 全狀態高亮膠囊統一採純白 (深色版面) / 高對比深灰 (淺色版面), 不隨臨期變色.
 */
object LiveLocatorBarRenderer {

    const val MAX_VISIBLE_SLOTS = 7
    const val DEFAULT_WIDTH_PX = 540
    const val DEFAULT_HEIGHT_PX = 40
    const val MICRO_DOT_RADIUS_RATIO = 0.6f

    internal const val DARK_ACTIVE_CAPSULE_ARGB: Int = 0xFFFFFFFF.toInt()
    internal const val DARK_INACTIVE_DOT_ARGB: Int = 0x4DFFFFFF
    internal const val LIGHT_ACTIVE_CAPSULE_ARGB: Int = 0xFF1C1C1E.toInt()
    internal const val LIGHT_INACTIVE_DOT_ARGB: Int = 0x4D1C1C1E

    private const val MIN_WIDTH_PX = 72
    private const val MAX_WIDTH_PX = 1080
    private const val MIN_HEIGHT_PX = 16
    private const val MAX_HEIGHT_PX = 128
    private const val DOT_RADIUS_HEIGHT_RATIO = 0.28f
    private const val CAPSULE_WIDTH_RADIUS_RATIO = 7.2f
    private const val SLOT_GAP_RADIUS_RATIO = 3.6f
    private const val HORIZONTAL_SAFE_INSET_RATIO = 0.03f

    internal fun resolvePalette(isDarkSurface: Boolean): LiveLocatorBarPalette {
        return if (isDarkSurface) {
            LiveLocatorBarPalette(
                activeCapsuleArgb = DARK_ACTIVE_CAPSULE_ARGB,
                inactiveDotArgb = DARK_INACTIVE_DOT_ARGB,
            )
        } else {
            LiveLocatorBarPalette(
                activeCapsuleArgb = LIGHT_ACTIVE_CAPSULE_ARGB,
                inactiveDotArgb = LIGHT_INACTIVE_DOT_ARGB,
            )
        }
    }

    internal fun computeModel(
        remainingCount: Int,
        currentIndex: Int,
    ): LiveLocatorBarModel {
        val safeCount = remainingCount.coerceAtLeast(0)
        if (safeCount <= 1) {
            return LiveLocatorBarModel(
                visible = false,
                remainingCount = safeCount,
                currentIndex = 0,
                windowStart = 0,
                windowEndExclusive = 0,
                activeLocalIndex = -1,
                hasLeadingMore = false,
                hasTrailingMore = false,
                slots = emptyList(),
            )
        }

        val clampedIndex = currentIndex.coerceIn(0, safeCount - 1)
        if (safeCount <= MAX_VISIBLE_SLOTS) {
            val slots = List(safeCount) { localIndex ->
                if (localIndex == clampedIndex) {
                    LocatorSlotKind.ACTIVE_CAPSULE
                } else {
                    LocatorSlotKind.NORMAL_DOT
                }
            }
            return LiveLocatorBarModel(
                visible = true,
                remainingCount = safeCount,
                currentIndex = clampedIndex,
                windowStart = 0,
                windowEndExclusive = safeCount,
                activeLocalIndex = clampedIndex,
                hasLeadingMore = false,
                hasTrailingMore = false,
                slots = slots,
            )
        }

        val halfWindow = MAX_VISIBLE_SLOTS / 2
        val windowStart = (clampedIndex - halfWindow).coerceIn(0, safeCount - MAX_VISIBLE_SLOTS)
        val windowEndExclusive = windowStart + MAX_VISIBLE_SLOTS
        val activeLocalIndex = clampedIndex - windowStart
        val hasLeadingMore = windowStart > 0
        val hasTrailingMore = windowEndExclusive < safeCount
        val lastSlotIndex = MAX_VISIBLE_SLOTS - 1

        val slots = List(MAX_VISIBLE_SLOTS) { localIndex ->
            when {
                localIndex == activeLocalIndex -> LocatorSlotKind.ACTIVE_CAPSULE
                localIndex == 0 && hasLeadingMore -> LocatorSlotKind.MICRO_DOT
                localIndex == lastSlotIndex && hasTrailingMore -> LocatorSlotKind.MICRO_DOT
                else -> LocatorSlotKind.NORMAL_DOT
            }
        }
        return LiveLocatorBarModel(
            visible = true,
            remainingCount = safeCount,
            currentIndex = clampedIndex,
            windowStart = windowStart,
            windowEndExclusive = windowEndExclusive,
            activeLocalIndex = activeLocalIndex,
            hasLeadingMore = hasLeadingMore,
            hasTrailingMore = hasTrailingMore,
            slots = slots,
        )
    }

    internal fun computeLayout(
        model: LiveLocatorBarModel,
        widthPx: Int = DEFAULT_WIDTH_PX,
        heightPx: Int = DEFAULT_HEIGHT_PX,
    ): LiveLocatorBarLayout {
        val safeWidth = widthPx.coerceIn(MIN_WIDTH_PX, MAX_WIDTH_PX)
        val safeHeight = heightPx.coerceIn(MIN_HEIGHT_PX, MAX_HEIGHT_PX)

        val baseDotRadius = safeHeight * DOT_RADIUS_HEIGHT_RATIO
        val baseMicroRadius = baseDotRadius * MICRO_DOT_RADIUS_RATIO
        val baseCapsuleWidth = baseDotRadius * CAPSULE_WIDTH_RADIUS_RATIO
        val baseGap = baseDotRadius * SLOT_GAP_RADIUS_RATIO

        fun rawSlotWidth(kind: LocatorSlotKind): Float = when (kind) {
            LocatorSlotKind.ACTIVE_CAPSULE -> baseCapsuleWidth
            LocatorSlotKind.NORMAL_DOT -> baseDotRadius * 2f
            LocatorSlotKind.MICRO_DOT -> baseMicroRadius * 2f
        }

        val rawTotalWidth = model.slots.fold(0f) { acc, kind -> acc + rawSlotWidth(kind) } +
            baseGap * (model.slots.size - 1).coerceAtLeast(0)
        val usableWidth = safeWidth * (1f - HORIZONTAL_SAFE_INSET_RATIO * 2f)
        val scale = if (rawTotalWidth > usableWidth && rawTotalWidth > 0f) {
            usableWidth / rawTotalWidth
        } else {
            1f
        }

        val dotRadius = baseDotRadius * scale
        val microRadius = baseMicroRadius * scale
        val capsuleWidth = baseCapsuleWidth * scale
        val capsuleHeight = dotRadius * 2f
        val gap = baseGap * scale
        val totalWidth = rawTotalWidth * scale
        val startX = (safeWidth - totalWidth) / 2f

        return LiveLocatorBarLayout(
            canvasWidthPx = safeWidth,
            canvasHeightPx = safeHeight,
            usableWidthPx = usableWidth,
            scale = scale,
            dotRadiusPx = dotRadius,
            microRadiusPx = microRadius,
            capsuleWidthPx = capsuleWidth,
            capsuleHeightPx = capsuleHeight,
            gapPx = gap,
            totalWidthPx = totalWidth,
            startXPx = startX,
            endXPx = startX + totalWidth,
            centerYPx = safeHeight / 2f,
        )
    }

    /**
     * 以高解析透明底 ARGB_8888 Bitmap 自繪純定位條, 透過 RemoteViews.setImageViewBitmap 寫入.
     * 當 remainingCount <= 1 時回傳 null.
     */
    fun renderToBitmap(
        remainingCount: Int,
        currentIndex: Int,
        isDarkSurface: Boolean,
        widthPx: Int = DEFAULT_WIDTH_PX,
        heightPx: Int = DEFAULT_HEIGHT_PX,
    ): Bitmap? {
        val model = computeModel(remainingCount = remainingCount, currentIndex = currentIndex)
        if (!model.visible || model.slots.isEmpty()) return null

        val layout = computeLayout(model = model, widthPx = widthPx, heightPx = heightPx)
        val palette = resolvePalette(isDarkSurface = isDarkSurface)

        return runCatching {
            val bitmap = Bitmap.createBitmap(
                layout.canvasWidthPx,
                layout.canvasHeightPx,
                Bitmap.Config.ARGB_8888,
            )
            bitmap.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(bitmap)

            val dotRadius = layout.dotRadiusPx
            val microRadius = layout.microRadiusPx
            val capsuleWidth = layout.capsuleWidthPx
            val capsuleHeight = layout.capsuleHeightPx
            val gap = layout.gapPx
            val centerY = layout.centerYPx
            var cursorX = layout.startXPx

            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.activeCapsuleArgb
                style = Paint.Style.FILL
            }
            val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.inactiveDotArgb
                style = Paint.Style.FILL
            }

            for (slot in model.slots) {
                when (slot) {
                    LocatorSlotKind.ACTIVE_CAPSULE -> {
                        val rect = RectF(
                            cursorX,
                            centerY - capsuleHeight / 2f,
                            cursorX + capsuleWidth,
                            centerY + capsuleHeight / 2f,
                        )
                        canvas.drawRoundRect(rect, dotRadius, dotRadius, activePaint)
                        cursorX += capsuleWidth + gap
                    }
                    LocatorSlotKind.NORMAL_DOT -> {
                        canvas.drawCircle(cursorX + dotRadius, centerY, dotRadius, inactivePaint)
                        cursorX += dotRadius * 2f + gap
                    }
                    LocatorSlotKind.MICRO_DOT -> {
                        canvas.drawCircle(cursorX + microRadius, centerY, microRadius, inactivePaint)
                        cursorX += microRadius * 2f + gap
                    }
                }
            }
            bitmap
        }.getOrNull()
    }
}
