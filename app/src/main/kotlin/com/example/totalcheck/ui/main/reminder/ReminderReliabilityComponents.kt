package com.example.totalcheck.ui.main.reminder

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.R
import com.example.totalcheck.data.reminder.ReliabilityIssue
import com.example.totalcheck.data.reminder.ReminderReliabilityChecker
import com.example.totalcheck.data.reminder.ReminderReliabilityStatus
import com.example.totalcheck.ui.theme.LocalReducedMotion
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * 監聽 Lifecycle.Event.ON_RESUME 即時重新檢測通知、精準鬧鐘與背景電池最佳化狀態。
 */
@Composable
internal fun rememberReminderReliabilityStatus(): ReminderReliabilityStatus {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember(context) {
        mutableStateOf(ReminderReliabilityChecker.inspect(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = ReminderReliabilityChecker.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return status
}

/**
 * 全域設定面板（UI-47c）內之「通知與背景可靠度」健檢卡片。
 * 嚴守 ADR-008：標題列不顯示右上角副標小字，風格與語言／觸覺回饋／備份卡片一致。
 */
@Composable
internal fun NotificationReliabilitySettingsCard(
    status: ReminderReliabilityStatus,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_settings_reliability_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.global_settings_reliability_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ReliabilityCheckItemRow(
                    title = stringResource(R.string.global_settings_reliability_notif_title),
                    description = stringResource(R.string.global_settings_reliability_notif_desc),
                    isReady = status.notificationsEnabled,
                    isCriticalSeverity = true,
                    rowTestTag = "global_settings_reliability_notif_row",
                    onClick = { ReminderReliabilityChecker.openNotificationSettings(context) }
                )

                if (status.supportsExactAlarmSetting) {
                    ReliabilityCheckItemRow(
                        title = stringResource(R.string.global_settings_reliability_exact_alarm_title),
                        description = stringResource(R.string.global_settings_reliability_exact_alarm_desc),
                        isReady = status.exactAlarmAllowed,
                        isCriticalSeverity = true,
                        rowTestTag = "global_settings_reliability_exact_alarm_row",
                        onClick = { ReminderReliabilityChecker.openExactAlarmSettings(context) }
                    )
                }

                ReliabilityCheckItemRow(
                    title = stringResource(R.string.global_settings_reliability_battery_title),
                    description = stringResource(R.string.global_settings_reliability_battery_desc),
                    isReady = status.ignoringBatteryOptimizations,
                    isCriticalSeverity = false,
                    rowTestTag = "global_settings_reliability_battery_row",
                    onClick = { ReminderReliabilityChecker.openBatteryOptimizationSettings(context) }
                )

                if (status.supportsPromotedNotificationsApi) {
                    ReliabilityCheckItemRow(
                        title = stringResource(R.string.global_settings_reliability_promoted_title),
                        description = stringResource(R.string.global_settings_reliability_promoted_desc),
                        isReady = status.canPostPromotedNotifications,
                        isCriticalSeverity = false,
                        actionLabel = stringResource(R.string.global_settings_reliability_action_go_settings),
                        clickableWhenReady = true,
                        rowTestTag = "global_settings_reliability_promoted_row",
                        onClick = { ReminderReliabilityChecker.openPromotedNotificationSettings(context) }
                    )
                }
            }

            if (status.isXiaomiFamilyDevice) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .slideOutCancelClickable(
                            role = Role.Button,
                            onClick = { ReminderReliabilityChecker.openAppDetailsSettings(context) }
                        )
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .testTag("global_settings_reliability_xiaomi_hint"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_reliability_xiaomi_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReliabilityCheckItemRow(
    title: String,
    description: String,
    isReady: Boolean,
    isCriticalSeverity: Boolean,
    rowTestTag: String,
    actionLabel: String = stringResource(R.string.global_settings_reliability_action_enable),
    clickableWhenReady: Boolean = false,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val badgeBg = when {
        isReady -> colorScheme.primaryContainer
        isCriticalSeverity -> colorScheme.errorContainer
        else -> colorScheme.tertiaryContainer
    }
    val badgeFg = when {
        isReady -> colorScheme.onPrimaryContainer
        isCriticalSeverity -> colorScheme.onErrorContainer
        else -> colorScheme.onTertiaryContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .slideOutCancelClickable(
                enabled = !isReady || clickableWhenReady,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(rowTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Surface(
            shape = RoundedCornerShape(50),
            color = badgeBg
        ) {
            Row(
                modifier = Modifier.padding(
                    start = 10.dp,
                    end = if (isReady) 10.dp else 6.dp,
                    top = 5.dp,
                    bottom = 5.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (isReady) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_reliability_status_ok),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1
                    )
                } else {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * 提醒排程彈窗（UI-42）頂部極簡行內可靠度提示條：
 * 偵測到通知、精準鬧鐘或背景電池最佳化未就緒時顯示，提供一鍵「前往開啟」，絕不阻斷儲存流程。
 */
@Composable
internal fun ReminderReliabilityInlineBanner(
    status: ReminderReliabilityStatus,
    isAutoRestoreMode: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isReducedMotion = LocalReducedMotion.current
    val primaryIssue = status.primaryMissingIssue(isAutoRestoreMode)
    val missingCount = status.missingIssueCount(isAutoRestoreMode)
    val durationMs = if (isReducedMotion) 1 else 180

    AnimatedVisibility(
        visible = primaryIssue != null,
        enter = fadeIn(tween(durationMs)) + expandVertically(tween(durationMs)),
        exit = fadeOut(tween(durationMs)) + shrinkVertically(tween(durationMs)),
        modifier = modifier.fillMaxWidth()
    ) {
        val issue = primaryIssue ?: return@AnimatedVisibility
        val isCritical = issue != ReliabilityIssue.BATTERY_OPTIMIZATION
        val containerColor = if (isCritical) {
            colorScheme.errorContainer.copy(alpha = 0.78f)
        } else {
            colorScheme.tertiaryContainer.copy(alpha = 0.78f)
        }
        val contentColor = if (isCritical) {
            colorScheme.onErrorContainer
        } else {
            colorScheme.onTertiaryContainer
        }
        val actionBgColor = if (isCritical) {
            colorScheme.error
        } else {
            colorScheme.tertiary
        }
        val actionFgColor = if (isCritical) {
            colorScheme.onError
        } else {
            colorScheme.onTertiary
        }

        val primaryText = when (issue) {
            ReliabilityIssue.NOTIFICATIONS -> stringResource(R.string.reminder_reliability_banner_notif)
            ReliabilityIssue.EXACT_ALARM -> stringResource(R.string.reminder_reliability_banner_exact_alarm)
            ReliabilityIssue.BATTERY_OPTIMIZATION -> stringResource(R.string.reminder_reliability_banner_battery)
        }
        val bannerText = if (missingCount > 1) {
            stringResource(R.string.reminder_reliability_banner_more, primaryText, missingCount - 1)
        } else {
            primaryText
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_reliability_inline_banner"),
            shape = RoundedCornerShape(14.dp),
            color = containerColor
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = actionBgColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .slideOutCancelClickable(
                            role = Role.Button,
                            onClick = {
                                ReminderReliabilityChecker.openSettingsForIssue(context, issue)
                            }
                        )
                        .testTag("reminder_reliability_banner_action")
                ) {
                    Text(
                        text = stringResource(R.string.global_settings_reliability_action_enable),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = actionFgColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
