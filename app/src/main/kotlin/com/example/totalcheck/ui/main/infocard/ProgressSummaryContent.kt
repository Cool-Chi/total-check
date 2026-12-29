package com.example.totalcheck.ui.main.infocard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.ui.main.ChecklistFilterState
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.modal.TagIconCatalog
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.smoothstep

internal enum class ChecklistReminderBellVisualState {
    PAUSED,
    LIVE_ACTIVE,
    ACTIVE,
    NONE,
}

internal fun resolveChecklistReminderBellState(
    activeChecklistReminder: ReminderEntity?,
    isChecklistReminderSkipped: Boolean,
    hasAnyActiveItemReminder: Boolean,
    activeChecklistLiveUpdate: ReminderEntity? = null,
): ChecklistReminderBellVisualState {
    val isChecklistReminderActive = activeChecklistReminder != null &&
        activeChecklistReminder.isEnabled &&
        activeChecklistReminder.scheduleKind == ReminderEntity.KIND_REMINDER
    val isChecklistLiveUpdateActive = (activeChecklistLiveUpdate != null &&
        activeChecklistLiveUpdate.isEnabled &&
        activeChecklistLiveUpdate.itemId == null &&
        activeChecklistLiveUpdate.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE) ||
        (isChecklistReminderActive && activeChecklistReminder.liveUpdateEnabled)
    return when {
        isChecklistReminderActive && isChecklistReminderSkipped -> ChecklistReminderBellVisualState.PAUSED
        isChecklistLiveUpdateActive -> ChecklistReminderBellVisualState.LIVE_ACTIVE
        isChecklistReminderActive || hasAnyActiveItemReminder -> ChecklistReminderBellVisualState.ACTIVE
        else -> ChecklistReminderBellVisualState.NONE
    }
}

/**
 * UI-12 資訊卡進度摘要、UI-13 資訊卡進度條與底部 4 顆操作鈕（UI-15 資訊卡篩選鈕、UI-16 資訊卡提醒鈕、
 * UI-17 資訊卡編輯鈕、UI-18 資訊卡刪除鈕）。
 *
 * UI-12 採用 BasicText 搭配 ColorProducer，UI-13 於 Canvas Draw 階段讀取 accentColorState.value 與
 * progressProvider()，達成色票切換與進度條回彈期間 0 次重組。
 */
@Composable
internal fun ProgressSummaryContent(
    checklistId: Long,
    uncheckedCount: Int,
    totalCount: Int,
    progressProvider: () -> Float,
    accentColorState: State<Color>,
    targetAccentColor: Color,
    freezeColorTransition: Boolean,
    badgePulseProvider: () -> Float,
    transitionProgressProvider: () -> Float,
    normalExitShiftPx: Float,
    filterState: ChecklistFilterState,
    globalTagPool: ImmutableList<TagDefinition>,
    checklistTagPool: ImmutableList<TagDefinition>,
    displayConfig: ChecklistDisplayConfig,
    canDeleteChecklist: Boolean,
    activeChecklistReminder: ReminderEntity?,
    activeChecklistLiveUpdate: ReminderEntity? = null,
    hasAnyActiveItemReminder: Boolean,
    onToggleFilter: () -> Unit,
    onLongClickFilter: () -> Unit,
    onOpenChecklistReminder: () -> Unit,
    onQuickChecklistReminder15m: () -> Unit,
    onRenameChecklist: () -> Unit,
    onLongClickRenameChecklist: () -> Unit,
    onDeleteChecklist: () -> Unit,
    onChildActionButtonPressedChange: (Boolean) -> Unit,
    reminderButtonFocusRequester: FocusRequester,
    renameButtonFocusRequester: FocusRequester,
    deleteButtonFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val pillShape = remember { RoundedCornerShape(50) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = transitionProgressProvider().coerceIn(0f, 1f)
                val a = 1f - smoothstep(0.00f, 0.36f, p)
                alpha = a
                val s = lerp(0.96f, 1f, a)
                scaleX = s
                scaleY = s
                translationY = lerp(-normalExitShiftPx, 0f, a)
            }
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                val defaultAllSetLabel = stringResource(R.string.progress_all_set)
                val customRemainingPrefix = displayConfig.remainingPrefix.trim()
                val summaryText = if (uncheckedCount == 0 && totalCount > 0) {
                    displayConfig.resolveAllDoneLabel(defaultAllSetLabel)
                } else if (customRemainingPrefix.isNotEmpty()) {
                    "$customRemainingPrefix $uncheckedCount"
                } else {
                    stringResource(R.string.progress_left_count, uncheckedCount)
                }
                // UI-12 資訊卡進度摘要（以 ColorProducer 延遲至 Draw 階段讀色，消除色票過渡期間逐幀重組）
                BasicText(
                    text = summaryText,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = ColorProducer {
                        if (freezeColorTransition) targetAccentColor else accentColorState.value
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("progress_summary_text")
                        .graphicsLayer {
                            val pulse = badgePulseProvider()
                            scaleX = pulse
                            scaleY = pulse
                            transformOrigin = TransformOrigin(0f, 0.7f)
                        }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.progress_total_count, totalCount),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            // 右上角佔位（88dp x 40dp），確保與頂層雙向縮放重置／關閉鈕精準對齊不遮擋左側文字
            Spacer(modifier = Modifier.size(width = 88.dp, height = 40.dp))
        }

        Spacer(modifier = Modifier.height(10.dp))

        // UI-13 資訊卡進度條
        val trackColor = colorScheme.surfaceContainerHighest
        val dividerColor = colorScheme.surfaceContainerHigh
        val trackPath = remember { Path() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .graphicsLayer {
                    val currentProgress = progressProvider()
                    val over = (currentProgress - 1f).coerceAtLeast(0f)
                    scaleX = 1f + over * 0.08f
                    scaleY = 1f + over * 0.45f
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
        ) {
            val currentProgress = progressProvider()
            val resolvedAccent = if (freezeColorTransition) targetAccentColor else accentColorState.value
            val radius = size.height / 2f
            val corner = CornerRadius(radius, radius)
            trackPath.reset()
            trackPath.addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = corner
                )
            )
            drawRoundRect(
                color = trackColor,
                cornerRadius = corner
            )
            val clampedProgress = currentProgress.coerceIn(0f, 1f)
            if (clampedProgress > 0.002f) {
                val fillWidth = (size.width * clampedProgress).coerceIn(0f, size.width)
                clipPath(trackPath) {
                    drawRoundRect(
                        color = resolvedAccent,
                        topLeft = Offset(fillWidth - size.width, 0f),
                        size = Size(size.width, size.height),
                        cornerRadius = corner
                    )
                }
            }
            if (totalCount in 2..20) {
                val dividerWidth = 2.5.dp.toPx()
                for (i in 1 until totalCount) {
                    val x = size.width * (i.toFloat() / totalCount) - dividerWidth / 2f
                    drawRect(
                        color = dividerColor,
                        topLeft = Offset(x, 0f),
                        size = Size(dividerWidth, size.height)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val availableTagsForFilter = remember(globalTagPool, checklistTagPool) {
                globalTagPool.items + checklistTagPool.items
            }
            val activeFilterTagToken = filterState
                .effectiveSelectedTagsForChecklist(checklistId)
                .firstOrNull()
            val activeFilterTagDef = remember(activeFilterTagToken, availableTagsForFilter) {
                activeFilterTagToken?.let { token ->
                    TagCatalog.resolveSingleTagDefinition(token, availableTagsForFilter)
                }
            }
            val isFilterActive = filterState.isActiveForChecklist(checklistId)
            val filterTagIconRes = activeFilterTagDef?.let { tagDef ->
                TagIconCatalog.resolveTagIconRes(
                    iconKey = tagDef.iconKey,
                    scope = tagDef.scope
                )
            }
            val filterLongClickLabel = stringResource(R.string.a11y_filter_by_tag)
            val filterContentDesc = if (activeFilterTagDef != null) {
                stringResource(R.string.cd_filter_items_with_tag, activeFilterTagDef.name)
            } else {
                stringResource(R.string.cd_filter_items)
            }
            // UI-15 資訊卡篩選鈕（維持現行實碼 testTag）
            TactileIconButton(
                onClick = onToggleFilter,
                onLongClick = onLongClickFilter,
                onLongClickLabel = filterLongClickLabel,
                longPressTimeoutMs = 350L,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onPressChanged = onChildActionButtonPressedChange,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("filter_checklist_button"),
                shape = pillShape,
                containerColor = if (isFilterActive) {
                    colorScheme.tertiaryContainer
                } else {
                    colorScheme.surfaceContainerHighest
                },
                contentColor = if (isFilterActive) {
                    colorScheme.onTertiaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isFilterActive) {
                        colorScheme.tertiary.copy(alpha = 0.5f)
                    } else {
                        colorScheme.outlineVariant
                    }
                )
            ) {
                if (filterTagIconRes != null) {
                    Icon(
                        painter = painterResource(filterTagIconRes),
                        contentDescription = filterContentDesc,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = filterContentDesc,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                val isReminderActive = activeChecklistReminder != null &&
                    activeChecklistReminder.isEnabled &&
                    activeChecklistReminder.scheduleKind == ReminderEntity.KIND_REMINDER
                val isChecklistReminderSkipped = isReminderActive &&
                    ReminderScheduler.isPeriodicReminderSkipped(activeChecklistReminder)
                val bellState = resolveChecklistReminderBellState(
                    activeChecklistReminder = activeChecklistReminder,
                    isChecklistReminderSkipped = isChecklistReminderSkipped,
                    hasAnyActiveItemReminder = hasAnyActiveItemReminder,
                    activeChecklistLiveUpdate = activeChecklistLiveUpdate,
                )
                val isBellHighlighted = isReminderActive ||
                    bellState == ChecklistReminderBellVisualState.LIVE_ACTIVE
                // UI-16 資訊卡提醒鈕
                TactileIconButton(
                    onClick = onOpenChecklistReminder,
                    onLongClick = onQuickChecklistReminder15m,
                    onLongClickLabel = stringResource(
                        if (isReminderActive) {
                            R.string.a11y_cancel_or_skip_reminder
                        } else {
                            R.string.a11y_quick_reminder_15m
                        }
                    ),
                    longPressTimeoutMs = 350L,
                    sinkScale = 0.92f,
                    onPressChanged = onChildActionButtonPressedChange,
                    modifier = Modifier
                        .size(40.dp)
                        .focusRequester(reminderButtonFocusRequester)
                        .testTag("checklist_reminder_button"),
                    shape = pillShape,
                    containerColor = if (isBellHighlighted) {
                        colorScheme.primaryContainer
                    } else {
                        colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (isBellHighlighted) {
                        colorScheme.onPrimaryContainer
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isBellHighlighted) {
                            colorScheme.primary.copy(alpha = 0.5f)
                        } else {
                            colorScheme.outlineVariant
                        }
                    )
                ) {
                    Icon(
                        imageVector = when (bellState) {
                            ChecklistReminderBellVisualState.PAUSED -> Icons.Rounded.NotificationsPaused
                            ChecklistReminderBellVisualState.LIVE_ACTIVE -> Icons.Rounded.NotificationsActive
                            ChecklistReminderBellVisualState.ACTIVE -> Icons.Rounded.Notifications
                            ChecklistReminderBellVisualState.NONE -> Icons.Rounded.NotificationsNone
                        },
                        contentDescription = stringResource(R.string.cd_checklist_reminder),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // UI-17 資訊卡編輯鈕
                TactileIconButton(
                    onClick = onRenameChecklist,
                    onLongClick = onLongClickRenameChecklist,
                    onLongClickLabel = stringResource(R.string.a11y_customize_app_colors),
                    longPressTimeoutMs = 350L,
                    onPressChanged = onChildActionButtonPressedChange,
                    modifier = Modifier
                        .size(40.dp)
                        .focusRequester(renameButtonFocusRequester)
                        .testTag("rename_checklist_button"),
                    shape = pillShape,
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_rename_checklist),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // UI-18 資訊卡刪除鈕
                TactileIconButton(
                    onClick = onDeleteChecklist,
                    enabled = canDeleteChecklist,
                    onPressChanged = onChildActionButtonPressedChange,
                    modifier = Modifier
                        .size(40.dp)
                        .focusRequester(deleteButtonFocusRequester)
                        .testTag("delete_checklist_button"),
                    shape = pillShape,
                    containerColor = colorScheme.errorContainer.copy(alpha = 0.72f),
                    contentColor = colorScheme.onErrorContainer,
                    disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                    disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (canDeleteChecklist) {
                            colorScheme.error.copy(alpha = 0.35f)
                        } else {
                            colorScheme.outlineVariant.copy(alpha = 0.4f)
                        }
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(
                            if (canDeleteChecklist) {
                                R.string.cd_delete_checklist
                            } else {
                                R.string.cd_delete_checklist_disabled
                            }
                        ),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
