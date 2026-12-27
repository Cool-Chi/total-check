package com.example.totalcheck.ui.main.list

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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.tactile.TactileIconButton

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
    val dashPathEffect = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f) }
    val slotShape = remember { RoundedCornerShape(24.dp) }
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
            .clip(slotShape)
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
                        pathEffect = dashPathEffect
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

internal enum class ItemTimeBadgeKind {
    REMINDER,
    AUTO_RESTORE,
}

internal data class ResolvedItemTimeBadge(
    val schedule: ReminderEntity,
    val kind: ItemTimeBadgeKind,
    val isSkippedOnce: Boolean,
)

/**
 * UI-27 單一槽位顯示優先序純判定：
 * 1. 啟用中之 KIND_REMINDER 優先（支援略過一次標示）；
 * 2. 無啟用中提醒、項目已備且具啟用中 KIND_AUTO_RESTORE 時補位顯示自動復原時間（不套用略過一次）；
 * 3. 其餘回傳 null（遵守 ADR-011 零疊加徽章、靜默復原不點亮鈴鐺）。
 */
internal fun resolveItemTimeBadge(
    activeItemReminder: ReminderEntity?,
    activeItemAutoRestore: ReminderEntity?,
    isChecked: Boolean,
    isReminderSkippedOnce: Boolean,
): ResolvedItemTimeBadge? {
    val enabledReminder = activeItemReminder?.takeIf { it.isEnabled }
    if (enabledReminder != null) {
        return ResolvedItemTimeBadge(
            schedule = enabledReminder,
            kind = ItemTimeBadgeKind.REMINDER,
            isSkippedOnce = isReminderSkippedOnce,
        )
    }
    val enabledAutoRestore = activeItemAutoRestore?.takeIf { it.isEnabled }
    if (isChecked && enabledAutoRestore != null) {
        return ResolvedItemTimeBadge(
            schedule = enabledAutoRestore,
            kind = ItemTimeBadgeKind.AUTO_RESTORE,
            isSkippedOnce = false,
        )
    }
    return null
}

/**
 * UI-27 項目提醒時間（位於狀態窗左側；純視覺資訊顯示，不攔截點擊事件以避免誤觸；
 * 一般提醒採 onSurfaceVariant 中性色並支援略過前綴，已備態自動復原補位採 primary 語意色搭配 Restore 微小圖示）。
 */
@Composable
internal fun CapsuleItemReminderTimeBadge(
    itemId: Long,
    activeItemReminder: ReminderEntity,
    isSkippedOnce: Boolean,
    isAutoRestore: Boolean = false,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val effectiveSkippedOnce = !isAutoRestore && isSkippedOnce
    val maskedRepeat = activeItemReminder.repeatDaysBitmask and ReminderFormatter.DAILY_MASK
    val specificDateEpochDay = activeItemReminder.targetDateEpochDay
    val isSpecificDateBadge = maskedRepeat == 0 && specificDateEpochDay != null
    val isRecurringBadge = maskedRepeat != 0
    val reminderTimeColor = when {
        isAutoRestore -> colorScheme.primary
        effectiveSkippedOnce -> colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
        else -> colorScheme.onSurfaceVariant
    }
    val topLineColor = if (isAutoRestore) {
        reminderTimeColor.copy(alpha = 0.90f)
    } else {
        reminderTimeColor.copy(alpha = reminderTimeColor.alpha * 0.78f)
    }
    val timeFontWeight = if (isAutoRestore) FontWeight.SemiBold else FontWeight.Medium

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp, vertical = 1.dp)
                .testTag("item_reminder_badge_$itemId"),
            contentAlignment = Alignment.Center
        ) {
            if ((isSpecificDateBadge && specificDateEpochDay != null) || isRecurringBadge) {
                val topLineText = if (isSpecificDateBadge && specificDateEpochDay != null) {
                    ReminderFormatter.formatDateTabLabel(specificDateEpochDay)
                } else {
                    val rawRepeatLabel = ReminderFormatter.formatRepeatSummary(context, maskedRepeat)
                    if (effectiveSkippedOnce) {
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
                        color = topLineColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 88.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isAutoRestore) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                tint = reminderTimeColor,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                        }
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                lineHeight = 13.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = timeFontWeight,
                            color = reminderTimeColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                val rawBadgeText = ReminderFormatter.formatCompactBadge(
                    context = context,
                    hour = activeItemReminder.hour,
                    minute = activeItemReminder.minute,
                    repeatDaysBitmask = activeItemReminder.repeatDaysBitmask,
                    targetDateEpochDay = activeItemReminder.targetDateEpochDay
                )
                val badgeText = if (effectiveSkippedOnce) {
                    stringResource(R.string.reminder_badge_skipped_prefix, rawBadgeText)
                } else {
                    rawBadgeText
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isAutoRestore) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            tint = reminderTimeColor,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = timeFontWeight,
                        color = reminderTimeColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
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
