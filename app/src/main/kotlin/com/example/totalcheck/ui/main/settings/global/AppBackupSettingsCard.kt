package com.example.totalcheck.ui.main.settings.global

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.ui.main.TactileButton
import com.example.totalcheck.ui.main.TactileClickFeedback
import com.example.totalcheck.ui.main.slideOutCancelClickable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val BackupDisplayDateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

@Composable
internal fun AppBackupSettingsCard(
    totalChecklistCount: Int,
    totalActiveItemCount: Int,
    totalArchivedItemCount: Int,
    totalGlobalTagCount: Int,
    totalReminderCount: Int,
    pendingBackup: PendingBackupReview?,
    errorMessage: String?,
    applyPrefsOnMerge: Boolean,
    isOverwriteArmed: Boolean,
    isApplyingBackup: Boolean,
    onDismissError: () -> Unit,
    onExportToFile: () -> Unit,
    onCopyJsonToClipboard: () -> Unit,
    onImportFromFile: () -> Unit,
    onImportFromClipboard: () -> Unit,
    onToggleApplyPrefsOnMerge: () -> Unit,
    onCancelPendingBackup: () -> Unit,
    onConfirmMerge: () -> Unit,
    onTapOverwrite: () -> Unit,
    onCancelOverwriteArm: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_backup_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.Backup,
                title = stringResource(R.string.global_settings_backup_title)
            )

            // 當前裝置資料概覽條
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackupStatPill(
                        value = totalChecklistCount,
                        label = stringResource(R.string.global_settings_stat_checklists)
                    )
                    BackupStatPill(
                        value = totalActiveItemCount + totalArchivedItemCount,
                        label = stringResource(R.string.global_settings_stat_items)
                    )
                    BackupStatPill(
                        value = totalGlobalTagCount,
                        label = stringResource(R.string.global_settings_stat_global_tags)
                    )
                    BackupStatPill(
                        value = totalReminderCount,
                        label = stringResource(R.string.global_settings_stat_schedules)
                    )
                }
            }

            // 匯出操作列（系統存檔為主，另附複製 JSON）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileButton(
                    onClick = onExportToFile,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.28f)
                        .testTag("global_settings_export_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_export_file),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TactileButton(
                    onClick = onCopyJsonToClipboard,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("global_settings_copy_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_copy_json),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 匯入操作列（系統讀檔為主，另附貼上備份）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileButton(
                    onClick = onImportFromFile,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.28f)
                        .testTag("global_settings_import_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_import_file),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TactileButton(
                    onClick = onImportFromClipboard,
                    enabled = !isApplyingBackup,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("global_settings_paste_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPasteGo,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.global_settings_backup_paste_json),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 解析錯誤提示
            AnimatedVisibility(
                visible = errorMessage != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_settings_backup_error_banner")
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
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .slideOutCancelClickable(
                                        shape = CircleShape,
                                        role = Role.Button,
                                        onClick = onDismissError
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 匯入前備份摘要確認區（支援合併匯入 / 完整覆蓋還原）
            AnimatedVisibility(
                visible = pendingBackup != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val review = pendingBackup
                if (review != null) {
                    val payload = review.payload
                    val exportedTimeText = remember(payload.exportedAtMillis) {
                        if (payload.exportedAtMillis > 0L) {
                            runCatching {
                                Instant.ofEpochMilli(payload.exportedAtMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .format(BackupDisplayDateFormatter)
                            }.getOrNull()
                        } else {
                            null
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_settings_backup_preview_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.global_settings_backup_preview_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.primary
                                    )
                                    Text(
                                        text = if (exportedTimeText != null) {
                                            stringResource(
                                                R.string.global_settings_backup_preview_meta,
                                                review.sourceLabel,
                                                exportedTimeText
                                            )
                                        } else {
                                            review.sourceLabel
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .slideOutCancelClickable(
                                            shape = CircleShape,
                                            role = Role.Button,
                                            onClick = onCancelPendingBackup
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_cancel),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            // 備份內容數據摘要
                            Text(
                                text = stringResource(
                                    R.string.global_settings_backup_preview_counts,
                                    payload.checklistCount,
                                    payload.activeItemCount,
                                    payload.archivedItemCount,
                                    payload.globalTagCount,
                                    payload.reminderCount
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface
                            )

                            // 偏好設定摘要與合併套用開關
                            val backupPrefs = payload.preferences
                            if (backupPrefs != null) {
                                val themeSummary = stringResource(
                                    if (backupPrefs.isDarkMode) {
                                        R.string.global_settings_backup_pref_dark
                                    } else {
                                        R.string.global_settings_backup_pref_light
                                    }
                                )
                                val dynamicSummary = stringResource(
                                    when {
                                        backupPrefs.useDynamicColor -> R.string.global_settings_backup_pref_dynamic_on
                                        backupPrefs.customPrimaryArgb != null || backupPrefs.customTertiaryArgb != null ->
                                            R.string.global_settings_backup_pref_custom_colors
                                        else -> R.string.global_settings_backup_pref_dynamic_off
                                    }
                                )
                                val langSummary = when (backupPrefs.appLanguage) {
                                    AppLanguage.SYSTEM -> stringResource(R.string.global_settings_lang_system)
                                    AppLanguage.ZH_HANT -> stringResource(R.string.global_settings_lang_zh_hant)
                                    AppLanguage.EN -> stringResource(R.string.global_settings_lang_en)
                                }
                                Text(
                                    text = stringResource(
                                        R.string.global_settings_backup_preview_prefs,
                                        themeSummary,
                                        dynamicSummary,
                                        langSummary
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant
                                )

                                val toggleBg by animateColorAsState(
                                    targetValue = if (applyPrefsOnMerge) {
                                        colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        colorScheme.surfaceContainerHigh
                                    },
                                    label = "mergePrefsToggleBg"
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = toggleBg,
                                    border = BorderStroke(
                                        1.dp,
                                        if (applyPrefsOnMerge) {
                                            colorScheme.primary.copy(alpha = 0.6f)
                                        } else {
                                            colorScheme.outlineVariant.copy(alpha = 0.6f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .slideOutCancelClickable(
                                            shape = RoundedCornerShape(12.dp),
                                            role = Role.Checkbox,
                                            clickHaptic = TactileClickFeedback.ToggleConfirm,
                                            onClick = onToggleApplyPrefsOnMerge
                                        )
                                        .testTag("global_settings_merge_apply_prefs_toggle")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (applyPrefsOnMerge) {
                                                colorScheme.primary
                                            } else {
                                                colorScheme.surfaceContainerHighest
                                            },
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            if (applyPrefsOnMerge) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = colorScheme.onPrimary,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = stringResource(R.string.global_settings_backup_merge_apply_prefs),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (applyPrefsOnMerge) {
                                                colorScheme.onPrimaryContainer
                                            } else {
                                                colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }

                            if (isOverwriteArmed) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colorScheme.errorContainer.copy(alpha = 0.8f),
                                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.global_settings_backup_overwrite_warning),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }

                            // 匯入執行按鈕列：合併匯入 vs 兩段式確認覆蓋還原
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isOverwriteArmed) {
                                    TactileButton(
                                        onClick = onCancelOverwriteArm,
                                        enabled = !isApplyingBackup,
                                        shape = RoundedCornerShape(12.dp),
                                        containerColor = colorScheme.surfaceContainerHighest,
                                        contentColor = colorScheme.onSurface,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                                        modifier = Modifier.weight(0.85f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_cancel),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                } else {
                                    TactileButton(
                                        onClick = onConfirmMerge,
                                        enabled = !isApplyingBackup,
                                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                                        shape = RoundedCornerShape(12.dp),
                                        containerColor = colorScheme.primaryContainer,
                                        contentColor = colorScheme.onPrimaryContainer,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("global_settings_backup_merge_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.global_settings_backup_action_merge),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                TactileButton(
                                    onClick = onTapOverwrite,
                                    enabled = !isApplyingBackup,
                                    clickHaptic = TactileClickFeedback.DestructiveConfirm,
                                    shape = RoundedCornerShape(12.dp),
                                    containerColor = if (isOverwriteArmed) {
                                        colorScheme.error
                                    } else {
                                        colorScheme.errorContainer.copy(alpha = 0.78f)
                                    },
                                    contentColor = if (isOverwriteArmed) {
                                        colorScheme.onError
                                    } else {
                                        colorScheme.onErrorContainer
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                                    modifier = Modifier
                                        .weight(if (isOverwriteArmed) 1.35f else 1f)
                                        .testTag("global_settings_backup_overwrite_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RestartAlt,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(
                                            if (isOverwriteArmed) {
                                                R.string.global_settings_backup_action_overwrite_confirm
                                            } else {
                                                R.string.global_settings_backup_action_overwrite
                                            }
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupStatPill(
    value: Int,
    label: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleSmall.copy(
                fontFeatureSettings = "tnum"
            ),
            fontWeight = FontWeight.ExtraBold,
            color = colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
