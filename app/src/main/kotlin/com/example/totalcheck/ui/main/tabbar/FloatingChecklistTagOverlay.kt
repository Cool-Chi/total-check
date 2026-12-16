package com.example.totalcheck.ui.main.tabbar

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.data.local.ChecklistEntity
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun FloatingChecklistTagOverlay(
    checklist: ChecklistEntity,
    totalCount: Int,
    uncheckedCount: Int,
    isSelected: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val containerColor = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest
    val borderColor = colorScheme.primary
    val labelColor = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
    val titleStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
    val countStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum"
    )
    val countText = if (totalCount == 0) "(0)" else "($uncheckedCount/$totalCount)"
    val referenceCountText = buildStableCountTemplate(totalCount)
    val countBucketDigits = if (totalCount <= 0) 0 else totalCount.toString().length
    val stableCountWidthHolder = remember(checklist.id) { StableCountWidthHolder() }

    val padHPx = with(density) { if (isSelected) 18.dp.toPx() else 14.dp.toPx() }
    val padVPx = with(density) { 9.dp.toPx() }
    val minPillHeightPx = with(density) { 40.dp.roundToPx() }
    val countGapPx = with(density) { 6.dp.toPx() }
    val maxTitleWidthPx = with(density) { 168.dp.roundToPx() }
    val titleConstraints = remember(maxTitleWidthPx) { Constraints(maxWidth = maxTitleWidthPx) }
    val countConstraints = remember { Constraints() }

    Layout(
        modifier = Modifier
            .shadow(elevation = 10.dp, shape = RoundedCornerShape(50), clip = false)
            .drawBehind {
                val radius = size.height / 2f
                val corner = CornerRadius(radius, radius)
                drawRoundRect(
                    color = containerColor,
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = corner,
                    style = Stroke(width = 2.dp.toPx())
                )
            },
        content = {
            BasicText(
                text = checklist.name,
                style = titleStyle,
                color = { labelColor },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                text = countText,
                style = countStyle,
                color = { labelColor },
                maxLines = 1
            )
            BasicText(
                text = referenceCountText,
                style = countStyle,
                color = { Color.Transparent },
                maxLines = 1
            )
        }
    ) { tagMeasurables, _ ->
        val titlePlaceable = tagMeasurables[0].measure(titleConstraints)
        val countPlaceable = tagMeasurables[1].measure(countConstraints)
        val templatePlaceable = tagMeasurables[2].measure(countConstraints)
        val rawStableWidth = maxOf(countPlaceable.width, templatePlaceable.width).toFloat()
        val stableCountWidth = if (
            stableCountWidthHolder.bucketDigits == countBucketDigits &&
            abs(rawStableWidth - stableCountWidthHolder.lockedWidthPx) <= 2f
        ) {
            stableCountWidthHolder.lockedWidthPx
        } else {
            stableCountWidthHolder.bucketDigits = countBucketDigits
            stableCountWidthHolder.lockedWidthPx = rawStableWidth
            rawStableWidth
        }

        val countRevealWidth = if (isSelected) countGapPx + stableCountWidth else 0f
        val contentWidth = padHPx * 2f + titlePlaceable.width + countRevealWidth
        val contentHeight = padVPx * 2f + maxOf(titlePlaceable.height, countPlaceable.height)
        val pillWidth = contentWidth.roundToInt().coerceAtLeast(0)
        val pillHeight = contentHeight.roundToInt().coerceAtLeast(minPillHeightPx)

        layout(pillWidth, pillHeight) {
            val titleY = (pillHeight - titlePlaceable.height) / 2
            titlePlaceable.placeRelative(padHPx.roundToInt(), titleY)
            if (isSelected && countPlaceable.width > 0) {
                val centerOffset = ((stableCountWidth - countPlaceable.width) * 0.5f).coerceAtLeast(0f)
                val countX = (padHPx + titlePlaceable.width + countGapPx + centerOffset).roundToInt()
                val countY = (pillHeight - countPlaceable.height) / 2
                countPlaceable.placeRelative(countX, countY)
            }
        }
    }
}

@Composable
internal fun StaticExpandingTagTexts(
    title: String,
    countText: String,
    referenceCountText: String,
    titleStyle: TextStyle,
    countStyle: TextStyle,
    unselectedLabelColor: Color,
    selectedLabelColor: Color,
    selectionFractionProvider: () -> Float,
    stableCountWidthHolder: StableCountWidthHolder,
    countBucketDigits: Int,
    basePadHPx: Float,
    expandedPadHPx: Float,
    padVPx: Float,
    minPillHeightPx: Int,
    countGapFullPx: Float,
    titleConstraints: Constraints,
    countConstraints: Constraints,
    metricsHolder: ExpandingTagMetricsHolder
) {
    Layout(
        content = {
            BasicText(
                text = title,
                style = titleStyle,
                color = {
                    val t = selectionFractionProvider().coerceIn(0f, 1f)
                    lerpColor(unselectedLabelColor, selectedLabelColor, t)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            BasicText(
                text = countText,
                style = countStyle,
                color = { selectedLabelColor },
                maxLines = 1
            )

            BasicText(
                text = referenceCountText,
                style = countStyle,
                color = { Color.Transparent },
                maxLines = 1
            )
        }
    ) { tagMeasurables, _ ->
        // 三個 BasicText 僅於文字/計數變更時測量一次並快取，滑動/切換頁籤期間 0 文字重測
        val titlePlaceable = tagMeasurables[0].measure(titleConstraints)
        val countPlaceable = tagMeasurables[1].measure(countConstraints)
        val templatePlaceable = tagMeasurables[2].measure(countConstraints)
        val rawStableWidth = maxOf(countPlaceable.width, templatePlaceable.width).toFloat()
        val stableCountWidth = if (
            stableCountWidthHolder.bucketDigits == countBucketDigits &&
            abs(rawStableWidth - stableCountWidthHolder.lockedWidthPx) <= 2f
        ) {
            stableCountWidthHolder.lockedWidthPx
        } else {
            stableCountWidthHolder.bucketDigits = countBucketDigits
            stableCountWidthHolder.lockedWidthPx = rawStableWidth
            rawStableWidth
        }

        val baseContentWidth = basePadHPx * 2f + titlePlaceable.width
        val expandedContentWidth = expandedPadHPx * 2f + titlePlaceable.width + countGapFullPx + stableCountWidth
        val contentHeight = padVPx * 2f + maxOf(titlePlaceable.height, countPlaceable.height)
        val pillHeight = contentHeight.roundToInt().coerceAtLeast(minPillHeightPx)

        metricsHolder.baseWidthPx = baseContentWidth
        metricsHolder.expandedWidthPx = expandedContentWidth
        metricsHolder.pillHeightPx = pillHeight

        layout(expandedContentWidth.roundToInt().coerceAtLeast(0), pillHeight) {
            val t = selectionFractionProvider().coerceIn(0f, 1f)
            val padHPx = lerp(basePadHPx, expandedPadHPx, t)
            val titleY = (pillHeight - titlePlaceable.height) / 2
            val titleX = padHPx.roundToInt()
            titlePlaceable.placeRelative(titleX, titleY)

            if (t > 0.05f && countPlaceable.width > 0) {
                val slotLeft = padHPx + titlePlaceable.width + countGapFullPx * t
                val centerOffset = ((stableCountWidth - countPlaceable.width) * 0.5f).coerceAtLeast(0f)
                val countX = (slotLeft + centerOffset).roundToInt()
                val countY = (pillHeight - countPlaceable.height) / 2
                val revealAlpha = ((t - 0.16f) / 0.72f).coerceIn(0f, 1f)
                val revealScale = lerp(0.84f, 1f, t)
                countPlaceable.placeRelativeWithLayer(countX, countY) {
                    alpha = revealAlpha
                    scaleX = revealScale
                    scaleY = revealScale
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
            }
        }
    }
}
