package com.example.totalcheck.ui.main.settings.global

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.reminder.ReminderReliabilityChecker
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion

internal fun resolveQuickAddTargetChecklistId(
    savedChecklistId: Long,
    activeChecklistId: Long?,
    checklists: List<ChecklistEntity>,
): Long {
    if (checklists.isEmpty()) return -1L
    if (savedChecklistId > 0L && checklists.any { it.id == savedChecklistId }) {
        return savedChecklistId
    }
    if (activeChecklistId != null && checklists.any { it.id == activeChecklistId }) {
        return activeChecklistId
    }
    return checklists.first().id
}

/**
 * 全域設定面板（UI-47c）內之「通知列常駐快速新增」設定卡（UI-51）：
 * - 提供總開關與目標清單膠囊選擇列（預設選中已儲存清單，否則回退至目前開啟或首張清單）。
 * - 未授予系統通知權限時顯示行內提醒並支援點擊開啟權限請求或系統通知設定。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddNotificationSettingsCard(
    settings: QuickAddNotificationSettings,
    checklists: List<ChecklistEntity>,
    activeChecklistId: Long?,
    notificationsEnabled: Boolean,
    onUpdateQuickAdd: (enabled: Boolean, checklistId: Long) -> Unit,
    onPermissionDenied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val isReducedMotion = LocalReducedMotion.current

    val resolvedTargetId = remember(settings.checklistId, activeChecklistId, checklists) {
        resolveQuickAddTargetChecklistId(
            savedChecklistId = settings.checklistId,
            activeChecklistId = activeChecklistId,
            checklists = checklists,
        )
    }
    val resolvedChecklist = remember(checklists, resolvedTargetId) {
        checklists.firstOrNull { it.id == resolvedTargetId }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onUpdateQuickAdd(true, resolvedTargetId)
        } else {
            onPermissionDenied()
        }
    }

    val handleMasterToggle: (Boolean) -> Unit = { targetEnabled ->
        if (!targetEnabled) {
            tactileHaptics.performUiToggle()
            onUpdateQuickAdd(false, resolvedTargetId)
        } else if (checklists.isEmpty() || resolvedTargetId <= 0L) {
            onPermissionDenied()
        } else {
            val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            when {
                needsRuntimePermission -> {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                !notificationsEnabled -> {
                    onPermissionDenied()
                    ReminderReliabilityChecker.openNotificationSettings(context)
                }
                else -> {
                    tactileHaptics.performUiToggle()
                    onUpdateQuickAdd(true, resolvedTargetId)
                }
            }
        }
    }

    val selectorAlpha by animateFloatAsState(
        targetValue = if (settings.enabled) 1f else 0.72f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "quickAddSelectorAlpha"
    )
    val enterTransition = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically()
    val exitTransition = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_settings_quick_add_card"),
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
            // 標題列內建總開關，維持 ADR-008 潔淨卡片標頭規範
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        enabled = checklists.isNotEmpty(),
                        role = Role.Switch,
                        onClick = { handleMasterToggle(!settings.enabled) }
                    )
                    .testTag("global_settings_quick_add_master_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddToQueue,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_quick_add_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = settings.enabled,
                    onCheckedChange = handleMasterToggle,
                    enabled = checklists.isNotEmpty(),
                    modifier = Modifier.testTag("global_settings_quick_add_master_switch")
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Text(
                text = stringResource(R.string.global_settings_quick_add_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(
                visible = !notificationsEnabled,
                enter = enterTransition,
                exit = exitTransition
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .slideOutCancelClickable(
                            shape = RoundedCornerShape(14.dp),
                            role = Role.Button,
                            onClick = {
                                ReminderReliabilityChecker.openNotificationSettings(context)
                            }
                        )
                        .testTag("global_settings_quick_add_permission_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.tertiaryContainer.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, colorScheme.tertiary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.global_settings_quick_add_permission_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.global_settings_reliability_action_enable),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onTertiaryContainer,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            if (checklists.isEmpty()) {
                Text(
                    text = stringResource(R.string.global_settings_quick_add_empty_checklists),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(selectorAlpha),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.global_settings_quick_add_target_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        checklists.forEach { checklist ->
                            val isSelected = checklist.id == resolvedTargetId
                            val chipShape = RoundedCornerShape(50)
                            Surface(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .semantics { selected = isSelected }
                                    .slideOutCancelClickable(
                                        shape = chipShape,
                                        role = Role.RadioButton,
                                        onClick = {
                                            if (checklist.id != settings.checklistId || !isSelected) {
                                                onUpdateQuickAdd(settings.enabled, checklist.id)
                                            }
                                        }
                                    )
                                    .testTag("global_settings_quick_add_checklist_chip_${checklist.id}"),
                                shape = chipShape,
                                color = if (isSelected) {
                                    colorScheme.primaryContainer
                                } else {
                                    colorScheme.surfaceContainerHighest
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        colorScheme.primary
                                    } else {
                                        colorScheme.outlineVariant.copy(alpha = 0.72f)
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = checklist.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) {
                                            colorScheme.onPrimaryContainer
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    val statusHint = if (settings.enabled && resolvedChecklist != null) {
                        stringResource(
                            R.string.global_settings_quick_add_active_hint,
                            resolvedChecklist.name
                        )
                    } else {
                        stringResource(R.string.global_settings_quick_add_inactive_hint)
                    }
                    Text(
                        text = statusHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
