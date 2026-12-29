package com.example.totalcheck.ui.main.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.example.totalcheck.ui.main.modal.TagIconCatalog
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

internal enum class ItemReminderBellVisualState {
    PAUSED,
    LIVE_ACTIVE,
    ACTIVE,
    NONE,
}

internal fun hasActiveItemLiveUpdate(
    activeItemReminder: ReminderEntity?,
    activeItemLiveUpdate: ReminderEntity? = null,
): Boolean {
    val hasStandaloneLive = activeItemLiveUpdate != null &&
        activeItemLiveUpdate.isEnabled &&
        activeItemLiveUpdate.itemId != null &&
        activeItemLiveUpdate.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
    val hasLegacyAttachedLive = activeItemReminder != null &&
        activeItemReminder.isEnabled &&
        activeItemReminder.scheduleKind == ReminderEntity.KIND_REMINDER &&
        activeItemReminder.liveUpdateEnabled
    return hasStandaloneLive || hasLegacyAttachedLive
}

internal fun resolveItemReminderBellState(
    hasActiveReminder: Boolean,
    isSkippedOnce: Boolean,
    hasLiveUpdate: Boolean,
): ItemReminderBellVisualState = when {
    hasActiveReminder && isSkippedOnce -> ItemReminderBellVisualState.PAUSED
    hasLiveUpdate -> ItemReminderBellVisualState.LIVE_ACTIVE
    hasActiveReminder -> ItemReminderBellVisualState.ACTIVE
    else -> ItemReminderBellVisualState.NONE
}

/**
 * UI-28 項目狀態窗・提醒面 ⇄ UI-29 項目狀態窗・標籤面（64.dp × 28.dp 3D rotationY 翻轉膠囊）。
 * 翻轉角度與按壓下沉縮放以 State<Float> 保留並延遲至 graphicsLayer 讀取，搭配 derivedStateOf 切換正反面，
 * 達成 3D 翻轉與鈴鐺按壓期間零逐幀重組。
 */
@Composable
internal fun CapsuleItemStatusFlipWindow(
    itemId: Long,
    displayedLabel: String,
    isEditing: Boolean,
    isDeleting: Boolean,
    visualChecked: Boolean,
    isReducedMotion: Boolean,
    isShowingTagsFace: Boolean,
    onShowingTagsFaceChange: (Boolean) -> Unit,
    statusUncheckedLabel: String,
    statusCheckedLabel: String,
    hasActiveReminder: Boolean,
    isSkippedOnce: Boolean,
    hasLiveUpdate: Boolean = false,
    resolvedTags: List<TagDefinition>,
    toggleTagsFaceActionLabel: String,
    uncheckedBadgeBgColor: Color,
    checkedBadgeBgColor: Color,
    checkedProgressProvider: () -> Float,
    wavePulseScaleProvider: () -> Float,
    isCompressedProvider: () -> Boolean,
    onCompressedClick: (() -> Unit)?,
    onChildButtonPressedChange: (Boolean) -> Unit,
    onOpenItemReminder: () -> Unit,
    onQuickItemReminder15m: () -> Unit,
    onEditTags: () -> Unit,
    onLongClickItemTags: () -> Unit,
    onTriggerToggleOptimistic: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val tactileHaptics = rememberTactileHaptics()
    val hasTags = resolvedTags.isNotEmpty()

    val currentIsEditing by rememberUpdatedState(isEditing)
    val currentVisualChecked by rememberUpdatedState(visualChecked)
    val currentIsShowingTagsFace by rememberUpdatedState(isShowingTagsFace)
    val currentIsCompressedProvider by rememberUpdatedState(isCompressedProvider)
    val currentOnCompressedClick by rememberUpdatedState(onCompressedClick)
    val currentOnOpenReminder by rememberUpdatedState(onOpenItemReminder)
    val currentOnQuickItemReminder15m by rememberUpdatedState(onQuickItemReminder15m)
    val currentOnEditTags by rememberUpdatedState(onEditTags)
    val currentOnLongClickItemTags by rememberUpdatedState(onLongClickItemTags)
    val currentOnShowingTagsFaceChange by rememberUpdatedState(onShowingTagsFaceChange)
    val currentOnChildButtonPressedChange by rememberUpdatedState(onChildButtonPressedChange)
    val currentOnTriggerToggleOptimistic by rememberUpdatedState(onTriggerToggleOptimistic)

    val badgeWidthPx = with(density) { 64.dp.roundToPx() }
    val badgeHeightPx = with(density) { 28.dp.roundToPx() }
    val badgeIconGapPx = with(density) { 3.dp.toPx() }
    val badgeUnboundedConstraints = remember { Constraints() }
    val pillClipShape = remember { RoundedCornerShape(50) }
    var isBellPressed by remember(itemId) { mutableStateOf(false) }
    val bellPressSinkScaleState = animateFloatAsState(
        targetValue = if (isBellPressed && !isReducedMotion) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 680f),
        label = "capsuleBellSinkScale"
    )
    val flipDegreesState = animateFloatAsState(
        targetValue = if (isShowingTagsFace) 180f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 420f)
        },
        label = "capsuleTagFlipDegrees"
    )
    val isBackFaceVisible by remember(itemId) {
        derivedStateOf { flipDegreesState.value > 90f }
    }

    Box(
        modifier = Modifier.height(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(28.dp)
                .graphicsLayer {
                    val badgeScale = (1f + (wavePulseScaleProvider() - 1f) * 1.8f) * bellPressSinkScaleState.value
                    scaleX = badgeScale
                    scaleY = badgeScale
                    rotationY = flipDegreesState.value
                    cameraDistance = 12f * density.density
                    clip = true
                    shape = pillClipShape
                }
        ) {
            if (!isBackFaceVisible) {
                Layout(
                    modifier = Modifier
                        .width(64.dp)
                        .height(28.dp)
                        .drawBehind {
                            val r = size.height / 2f
                            drawRoundRect(
                                color = lerpColor(
                                    uncheckedBadgeBgColor,
                                    checkedBadgeBgColor,
                                    checkedProgressProvider().coerceIn(0f, 1f)
                                ),
                                cornerRadius = CornerRadius(r, r)
                            )
                        },
                    content = {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.5.dp)
                        )
                        val uncheckedStyle = if (statusUncheckedLabel.length >= 4) {
                            MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        } else if (statusUncheckedLabel.length == 3) {
                            MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                        } else {
                            MaterialTheme.typography.labelMedium
                        }
                        val checkedStyle = if (statusCheckedLabel.length >= 4) {
                            MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        } else if (statusCheckedLabel.length == 3) {
                            MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                        } else {
                            MaterialTheme.typography.labelMedium
                        }
                        Text(
                            text = statusUncheckedLabel,
                            style = uncheckedStyle,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusCheckedLabel,
                            style = checkedStyle,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val bellState = resolveItemReminderBellState(
                            hasActiveReminder = hasActiveReminder,
                            isSkippedOnce = isSkippedOnce,
                            hasLiveUpdate = hasLiveUpdate,
                        )
                        Icon(
                            imageVector = when (bellState) {
                                ItemReminderBellVisualState.PAUSED -> Icons.Rounded.NotificationsPaused
                                ItemReminderBellVisualState.LIVE_ACTIVE -> Icons.Rounded.NotificationsActive
                                ItemReminderBellVisualState.ACTIVE -> Icons.Rounded.Notifications
                                ItemReminderBellVisualState.NONE -> Icons.Rounded.NotificationsNone
                            },
                            contentDescription = null,
                            tint = when {
                                isSkippedOnce -> colorScheme.onTertiaryContainer.copy(alpha = 0.62f)
                                else -> colorScheme.onTertiaryContainer
                            },
                            modifier = Modifier.size(13.5.dp)
                        )
                    }
                ) { badgeMeasurables, _ ->
                    val checkPlaceable = badgeMeasurables[0].measure(badgeUnboundedConstraints)
                    val bellPlaceable = badgeMeasurables[3].measure(badgeUnboundedConstraints)
                    val sidePaddingPx = with(density) { 8.dp.roundToPx() }
                    val maxLabelWidthPx = (
                        badgeWidthPx - maxOf(checkPlaceable.width, bellPlaceable.width) -
                            badgeIconGapPx.roundToInt() - sidePaddingPx
                        ).coerceAtLeast(1)
                    val labelConstraints = Constraints(maxWidth = maxLabelWidthPx)
                    val uncheckedTextPlaceable = badgeMeasurables[1].measure(labelConstraints)
                    val checkedTextPlaceable = badgeMeasurables[2].measure(labelConstraints)

                    // 外層膠囊容器尺寸嚴格鎖定為 64.dp x 28.dp，整合待備鈴鐺與已備對勾雙向滑動轉場
                    layout(badgeWidthPx, badgeHeightPx) {
                        val rawT = checkedProgressProvider()
                        val clampedT = rawT.coerceIn(0f, 1f)
                        val spatialT = rawT.coerceIn(-0.04f, 1.08f)

                        val leftFullSlotPx = checkPlaceable.width.toFloat() + badgeIconGapPx
                        val rightFullSlotPx = bellPlaceable.width.toFloat() + badgeIconGapPx
                        val leftExpandedSlotPx = leftFullSlotPx * spatialT.coerceAtLeast(0f)
                        val rightExpandedSlotPx = rightFullSlotPx * (1f - spatialT).coerceAtLeast(0f)

                        val currentTextWidth = lerp(
                            uncheckedTextPlaceable.width.toFloat(),
                            checkedTextPlaceable.width.toFloat(),
                            clampedT
                        )
                        val totalGroupWidth = leftExpandedSlotPx + currentTextWidth + rightExpandedSlotPx
                        val groupStartX = (badgeWidthPx.toFloat() - totalGroupWidth) * 0.5f
                        val textSlotLeftX = groupStartX + leftExpandedSlotPx

                        if (clampedT > 0.01f) {
                            // 已備：對勾從文字左側推入展開，切回待備時向文字左側收合淡出
                            val checkX = (textSlotLeftX - leftFullSlotPx).roundToInt()
                            val checkY = (badgeHeightPx - checkPlaceable.height) / 2
                            val checkScale = lerp(0.38f, 1f, spatialT).coerceAtLeast(0.2f)
                            val checkAlpha = ((clampedT - 0.04f) / 0.78f).coerceIn(0f, 1f)
                            checkPlaceable.placeRelativeWithLayer(checkX, checkY) {
                                alpha = checkAlpha
                                scaleX = checkScale
                                scaleY = checkScale
                                transformOrigin = TransformOrigin(0.25f, 0.5f)
                            }
                        }

                        val uncheckedAlpha = (1f - clampedT * 1.15f).coerceIn(0f, 1f)
                        if (uncheckedAlpha > 0.005f) {
                            val uncheckedX = (textSlotLeftX + (currentTextWidth - uncheckedTextPlaceable.width) * 0.5f)
                                .roundToInt()
                            val uncheckedY = (badgeHeightPx - uncheckedTextPlaceable.height) / 2
                            uncheckedTextPlaceable.placeRelativeWithLayer(uncheckedX, uncheckedY) {
                                alpha = uncheckedAlpha
                            }
                        }

                        val checkedAlpha = ((clampedT - 0.12f) / 0.88f).coerceIn(0f, 1f)
                        if (checkedAlpha > 0.005f) {
                            val checkedX = (textSlotLeftX + (currentTextWidth - checkedTextPlaceable.width) * 0.5f)
                                .roundToInt()
                            val checkedY = (badgeHeightPx - checkedTextPlaceable.height) / 2
                            checkedTextPlaceable.placeRelativeWithLayer(checkedX, checkedY) {
                                alpha = checkedAlpha
                            }
                        }

                        val reverseT = 1f - clampedT
                        if (reverseT > 0.01f) {
                            // 待備：鈴鐺從文字右側滑入展開，轉為已備時向右側收合滑出
                            val reverseSpatialT = 1f - spatialT
                            val bellX = (textSlotLeftX + currentTextWidth + badgeIconGapPx).roundToInt()
                            val bellY = (badgeHeightPx - bellPlaceable.height) / 2
                            val bellScale = lerp(0.38f, 1f, reverseSpatialT).coerceAtLeast(0.2f)
                            val bellAlpha = ((reverseT - 0.04f) / 0.78f).coerceIn(0f, 1f)
                            bellPlaceable.placeRelativeWithLayer(bellX, bellY) {
                                alpha = bellAlpha
                                scaleX = bellScale
                                scaleY = bellScale
                                transformOrigin = TransformOrigin(0.75f, 0.5f)
                            }
                        }
                    }
                }
            } else {
                // 翻轉背面（標籤狀態按鈕）：純圖示呈現（0 標籤＝空心標籤輪廓、1 標籤＝置中圖示、2 標籤＝垂直細線分隔雙圖示），色調對齊右側鉛筆圖示
                val backBgColor = colorScheme.surfaceContainerHighest
                val backBorderColor = colorScheme.outlineVariant.copy(alpha = 0.72f)
                val backContentColor = colorScheme.onSurfaceVariant
                val backDividerColor = colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { rotationY = 180f }
                        .drawBehind {
                            val r = size.height / 2f
                            drawRoundRect(
                                color = backBgColor,
                                cornerRadius = CornerRadius(r, r)
                            )
                            drawRoundRect(
                                color = backBorderColor,
                                cornerRadius = CornerRadius(r, r),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when (resolvedTags.size) {
                        0 -> {
                            Icon(
                                imageVector = Icons.Outlined.LocalOffer,
                                contentDescription = null,
                                tint = backContentColor.copy(alpha = 0.78f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        1 -> {
                            val tag = resolvedTags[0]
                            Icon(
                                painter = painterResource(
                                    TagIconCatalog.resolveTagIconRes(
                                        iconKey = tag.iconKey,
                                        scope = tag.scope
                                    )
                                ),
                                contentDescription = null,
                                tint = backContentColor,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        else -> {
                            val firstTag = resolvedTags[0]
                            val secondTag = resolvedTags[1]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Icon(
                                    painter = painterResource(
                                        TagIconCatalog.resolveTagIconRes(
                                            iconKey = firstTag.iconKey,
                                            scope = firstTag.scope
                                        )
                                    ),
                                    contentDescription = null,
                                    tint = backContentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(12.dp)
                                        .background(backDividerColor)
                                )
                                Icon(
                                    painter = painterResource(
                                        TagIconCatalog.resolveTagIconRes(
                                            iconKey = secondTag.iconKey,
                                            scope = secondTag.scope
                                        )
                                    ),
                                    contentDescription = null,
                                    tint = backContentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val itemReminderCd = stringResource(R.string.cd_item_reminder, displayedLabel)
        val emptyTagsCd = stringResource(R.string.a11y_item_tags_empty)
        val editTagsActionLabel = stringResource(R.string.cd_edit_item_tags)
        val longPressTagsReservedLabel = stringResource(R.string.a11y_item_tags_quick_toggle)
        val tagsSummaryCd = if (hasTags) {
            resolvedTags.joinToString(", ") { it.name }
        } else {
            emptyTagsCd
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(64.dp)
                .height(32.dp)
                .testTag("reminder_item_button_$itemId")
                .semantics {
                    contentDescription = if (isShowingTagsFace) {
                        tagsSummaryCd
                    } else {
                        itemReminderCd
                    }
                    customActions = buildList {
                        add(
                            CustomAccessibilityAction(toggleTagsFaceActionLabel) {
                                currentOnShowingTagsFaceChange(!currentIsShowingTagsFace)
                                true
                            }
                        )
                        if (isShowingTagsFace) {
                            add(
                                CustomAccessibilityAction(editTagsActionLabel) {
                                    currentOnEditTags()
                                    true
                                }
                            )
                            add(
                                CustomAccessibilityAction(longPressTagsReservedLabel) {
                                    currentOnLongClickItemTags()
                                    true
                                }
                            )
                        }
                    }
                }
                .pointerInput(itemId, isEditing, isDeleting, visualChecked) {
                    if (isEditing || isDeleting) return@pointerInput
                    val swipeTriggerPx = 14.dp.toPx()
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentIsCompressedProvider()) {
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || ch.isConsumed) break
                                if (!ch.pressed) {
                                    val d = hypot(
                                        ch.position.x - down.position.x,
                                        ch.position.y - down.position.y
                                    )
                                    if (d <= touchSlop) {
                                        ch.consume()
                                        currentOnCompressedClick?.invoke()
                                    }
                                    break
                                }
                            }
                            return@awaitEachGesture
                        }
                        currentOnChildButtonPressedChange(true)
                        val startedOnTagsFace = currentIsShowingTagsFace
                        val showSink = startedOnTagsFace || !currentVisualChecked
                        if (showSink) {
                            isBellPressed = true
                        }
                        var didSwipeFlip = false
                        var didLongPress = false
                        val longPressJob = if (startedOnTagsFace || !currentVisualChecked) {
                            scope.launch {
                                delay(350L)
                                if (!didSwipeFlip && !currentIsEditing && !isDeleting) {
                                    didLongPress = true
                                    isBellPressed = false
                                    if (startedOnTagsFace) {
                                        tactileHaptics.performHoldChargeComplete()
                                        currentOnLongClickItemTags()
                                    } else {
                                        currentOnQuickItemReminder15m()
                                    }
                                }
                            }
                        } else {
                            null
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    longPressJob?.cancel()
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                val dist = hypot(dx, dy)

                                // 全狀態（含 0 標籤、已備／待備）皆允許於狀態膠囊水平滑動翻轉，並於 Main pass 優先消費避免被 HorizontalPager 攔截
                                if (
                                    !didLongPress &&
                                    abs(dx) > touchSlop * 0.45f &&
                                    abs(dx) > abs(dy)
                                ) {
                                    change.consume()
                                    if (!didSwipeFlip && abs(dx) >= swipeTriggerPx) {
                                        didSwipeFlip = true
                                        longPressJob?.cancel()
                                        isBellPressed = false
                                        currentOnShowingTagsFaceChange(!currentIsShowingTagsFace)
                                        tactileHaptics.performUiToggle()
                                    }
                                } else if (!didSwipeFlip && abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                                    // 讓垂直捲動順暢接手
                                    longPressJob?.cancel()
                                    isBellPressed = false
                                    break
                                } else if (dist > touchSlop) {
                                    longPressJob?.cancel()
                                    isBellPressed = false
                                }

                                if (!change.pressed) {
                                    longPressJob?.cancel()
                                    isBellPressed = false
                                    if (!didSwipeFlip && !didLongPress && dist <= touchSlop) {
                                        val inBounds = change.position.x in 0f..size.width.toFloat() &&
                                            change.position.y in 0f..size.height.toFloat()
                                        if (inBounds) {
                                            change.consume()
                                            when {
                                                currentIsShowingTagsFace -> {
                                                    tactileHaptics.performUiClick()
                                                    currentOnEditTags()
                                                }
                                                !currentVisualChecked -> {
                                                    tactileHaptics.performUiClick()
                                                    currentOnOpenReminder()
                                                }
                                                else -> {
                                                    currentOnTriggerToggleOptimistic()
                                                }
                                            }
                                        }
                                    }
                                    break
                                }
                            }
                        } finally {
                            longPressJob?.cancel()
                            isBellPressed = false
                            currentOnChildButtonPressedChange(false)
                        }
                    }
                }
        )
    }
}
