package com.example.totalcheck.ui.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.reminder.ReminderFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * UI-34 項目拖曳佔位槽。
 */
@Composable
fun DashedCapsuleEmptySlot(
    heightDp: Dp,
    attractionWeightProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val baseFillColor = colorScheme.surfaceContainerLow.copy(alpha = 0.45f)
    val activeFillColor = colorScheme.primaryContainer.copy(alpha = 0.38f)
    val baseDashColor = colorScheme.primary.copy(alpha = 0.40f)
    val activeDashColor = colorScheme.primary.copy(alpha = 0.92f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .graphicsLayer {
                val w = attractionWeightProvider().coerceIn(0f, 1f)
                val s = lerp(0.985f, 1f, w)
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            .clip(RoundedCornerShape(24.dp))
            .drawBehind {
                val w = attractionWeightProvider().coerceIn(0f, 1f)
                val r = 24.dp.toPx()
                val corner = CornerRadius(r, r)
                drawRoundRect(
                    color = lerpColor(baseFillColor, activeFillColor, w),
                    cornerRadius = corner
                )
                val strokePx = lerp(1.5f, 2.25f, w).dp.toPx()
                drawRoundRect(
                    color = lerpColor(baseDashColor, activeDashColor, w),
                    cornerRadius = corner,
                    style = Stroke(
                        width = strokePx,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                )
            }
    )
}

/**
 * UI-32 項目編輯工具列（左起：封存 → 遷移 → 確認 ✓ → 取消 ✗）。
 */
@Composable
internal fun CapsuleItemEditActionToolbar(
    itemId: Long,
    isConfirmEnabled: Boolean,
    onPressChanged: (Boolean) -> Unit,
    onArchive: () -> Unit,
    onMigrate: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val keyboardController = LocalSoftwareKeyboardController.current

    // 左起：封存 (32.dp，左移一格) → 遷移 (32.dp，原封存位) → 確認(✓) (32.dp 對齊原鉛筆) → 取消(✗) (34.dp 對齊拖曳手把)
    TactileIconButton(
        onClick = {
            keyboardController?.hide()
            onArchive()
        },
        modifier = Modifier
            .size(32.dp)
            .testTag("archive_item_button_$itemId"),
        contentColor = colorScheme.onSurfaceVariant,
        onPressChanged = onPressChanged
    ) {
        Icon(
            imageVector = Icons.Rounded.Archive,
            contentDescription = stringResource(R.string.cd_archive_item),
            modifier = Modifier.size(17.dp)
        )
    }
    TactileIconButton(
        onClick = {
            keyboardController?.hide()
            onMigrate()
        },
        modifier = Modifier
            .size(32.dp)
            .testTag("migrate_item_button_$itemId"),
        contentColor = colorScheme.onSurfaceVariant,
        onPressChanged = onPressChanged
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
            contentDescription = stringResource(R.string.cd_migrate_item),
            modifier = Modifier.size(17.dp)
        )
    }
    TactileIconButton(
        onClick = {
            keyboardController?.hide()
            onConfirm()
        },
        enabled = isConfirmEnabled,
        modifier = Modifier
            .size(32.dp)
            .testTag("save_item_button_$itemId"),
        contentColor = colorScheme.primary,
        onPressChanged = onPressChanged
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = stringResource(R.string.cd_save_name),
            modifier = Modifier.size(17.dp)
        )
    }
    TactileIconButton(
        onClick = {
            keyboardController?.hide()
            onCancel()
        },
        modifier = Modifier
            .size(34.dp)
            .testTag("cancel_edit_item_button_$itemId"),
        contentColor = colorScheme.onSurfaceVariant,
        onPressChanged = onPressChanged
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_cancel_edit),
            modifier = Modifier.size(17.dp)
        )
    }
}

/**
 * UI-27 項目提醒時間（位於狀態窗左側，onSurfaceVariant 中性色；指定日期與週期提醒皆採置中上下兩行排列，略過一次時於上行附加略過前綴並整體淡化）。
 */
@Composable
internal fun CapsuleItemReminderTimeBadge(
    itemId: Long,
    activeItemReminder: ReminderEntity,
    isSkippedOnce: Boolean,
    isDeleting: Boolean,
    cancelOrSkipReminderLabel: String,
    isCompressedProvider: () -> Boolean,
    onCompressedClick: (() -> Unit)?,
    onOpenItemReminder: () -> Unit,
    onQuickItemReminder15m: () -> Unit,
    onPressChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val maskedRepeat = activeItemReminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
    val specificDateEpochDay = activeItemReminder.targetDateEpochDay
    val isSpecificDateBadge = maskedRepeat == 0 && specificDateEpochDay != null
    val isRecurringBadge = maskedRepeat != 0
    val reminderTimeColor = if (isSkippedOnce) {
        colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
    } else {
        colorScheme.onSurfaceVariant
    }

    Spacer(modifier = Modifier.width(4.dp))
    Box(
        modifier = Modifier
            .slideOutCancelClickable(
                enabled = !isDeleting,
                shape = RoundedCornerShape(6.dp),
                sinkScale = 0.96f,
                longPressTimeoutMs = 350L,
                onLongClickLabel = cancelOrSkipReminderLabel,
                onPressChanged = onPressChanged,
                onLongClick = {
                    if (isCompressedProvider()) {
                        onCompressedClick?.invoke()
                    } else {
                        onQuickItemReminder15m()
                    }
                },
                onClick = {
                    if (isCompressedProvider()) {
                        onCompressedClick?.invoke()
                    } else {
                        onOpenItemReminder()
                    }
                }
            )
            .clip(RoundedCornerShape(6.dp))
            .padding(horizontal = 2.dp, vertical = 1.dp)
            .testTag("item_reminder_badge_$itemId"),
        contentAlignment = Alignment.Center
    ) {
        if ((isSpecificDateBadge && specificDateEpochDay != null) || isRecurringBadge) {
            val topLineText = if (isSpecificDateBadge && specificDateEpochDay != null) {
                ReminderFormatter.formatDateTabLabel(specificDateEpochDay)
            } else {
                val rawRepeatLabel = ReminderFormatter.formatRepeatSummary(context, maskedRepeat)
                if (isSkippedOnce) {
                    stringResource(R.string.reminder_badge_skipped_prefix, rawRepeatLabel)
                } else {
                    rawRepeatLabel
                }
            }
            val timeLabel = ReminderFormatter.formatTime(
                activeItemReminder.hour,
                activeItemReminder.minute
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = topLineText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.Normal,
                    color = reminderTimeColor.copy(alpha = reminderTimeColor.alpha * 0.78f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 88.dp)
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        lineHeight = 13.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.Medium,
                    color = reminderTimeColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            val rawBadgeText = ReminderFormatter.formatCompactBadge(
                context = context,
                hour = activeItemReminder.hour,
                minute = activeItemReminder.minute,
                repeatDaysBitmask = activeItemReminder.repeatDaysBitmask,
                targetDateEpochDay = activeItemReminder.targetDateEpochDay
            )
            val badgeText = if (isSkippedOnce) {
                stringResource(R.string.reminder_badge_skipped_prefix, rawBadgeText)
            } else {
                rawBadgeText
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Medium,
                color = reminderTimeColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * UI-28 項目狀態窗・提醒面 ⇄ UI-29 項目狀態窗・標籤面（64.dp × 28.dp 3D rotationY 翻轉膠囊）。
 * 動畫進度以 Lambda Provider 於 Layout / Draw / GraphicsLayer 延遲讀取，避免逐幀重組。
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
    var isBellPressed by remember(itemId) { mutableStateOf(false) }
    val bellPressSinkScale by animateFloatAsState(
        targetValue = if (isBellPressed && !isReducedMotion) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 680f),
        label = "capsuleBellSinkScale"
    )
    val flipDegrees by animateFloatAsState(
        targetValue = if (isShowingTagsFace) 180f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = 420f)
        },
        label = "capsuleTagFlipDegrees"
    )
    val isBackFaceVisible = flipDegrees > 90f

    Box(
        modifier = Modifier.height(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(28.dp)
                .graphicsLayer {
                    val badgeScale = (1f + (wavePulseScaleProvider() - 1f) * 1.8f) * bellPressSinkScale
                    scaleX = badgeScale
                    scaleY = badgeScale
                    rotationY = flipDegrees
                    cameraDistance = 12f * density.density
                    clip = true
                    shape = RoundedCornerShape(50)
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
                        Icon(
                            imageVector = when {
                                isSkippedOnce -> Icons.Rounded.NotificationsPaused
                                hasActiveReminder -> Icons.Rounded.Notifications
                                else -> Icons.Rounded.NotificationsNone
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
                                imageVector = TagCatalog.resolveTagIcon(
                                    iconKey = tag.iconKey,
                                    scope = tag.scope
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
                                    imageVector = TagCatalog.resolveTagIcon(
                                        iconKey = firstTag.iconKey,
                                        scope = firstTag.scope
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
                                    imageVector = TagCatalog.resolveTagIcon(
                                        iconKey = secondTag.iconKey,
                                        scope = secondTag.scope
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

/**
 * UI-33 項目長按刪除環：建構貼合圓角膠囊外框之順時針進度路徑。
 */
internal fun buildClockwisePerimeterPath(
    width: Float,
    height: Float,
    cornerRadius: Float,
    strokeWidth: Float,
    outPath: Path
) {
    outPath.reset()
    val halfStroke = strokeWidth / 2f
    val left = halfStroke
    val top = halfStroke
    val right = (width - halfStroke).coerceAtLeast(left + 1f)
    val bottom = (height - halfStroke).coerceAtLeast(top + 1f)
    val r = cornerRadius.coerceIn(0f, minOf((right - left) / 2f, (bottom - top) / 2f))
    val midX = (left + right) / 2f

    outPath.moveTo(midX, top)
    outPath.lineTo(right - r, top)
    if (r > 0f) {
        outPath.arcTo(
            rect = Rect(right - 2 * r, top, right, top + 2 * r),
            startAngleDegrees = -90f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )
    }
    outPath.lineTo(right, bottom - r)
    if (r > 0f) {
        outPath.arcTo(
            rect = Rect(right - 2 * r, bottom - 2 * r, right, bottom),
            startAngleDegrees = 0f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )
    }
    outPath.lineTo(left + r, bottom)
    if (r > 0f) {
        outPath.arcTo(
            rect = Rect(left, bottom - 2 * r, left + 2 * r, bottom),
            startAngleDegrees = 90f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )
    }
    outPath.lineTo(left, top + r)
    if (r > 0f) {
        outPath.arcTo(
            rect = Rect(left, top, left + 2 * r, top + 2 * r),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 90f,
            forceMoveTo = false
        )
    }
    outPath.close()
}
