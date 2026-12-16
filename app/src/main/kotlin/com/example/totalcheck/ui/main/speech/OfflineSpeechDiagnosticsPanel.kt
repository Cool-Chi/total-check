package com.example.totalcheck.ui.main.speech

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileIconButton

@Composable
internal fun OfflineSpeechDiagnosticsPanel(
    supportsModelManagementApi: Boolean,
    isProbing: Boolean,
    installedLanguages: List<String>,
    pendingLanguages: List<String>,
    downloadState: SpeechModelDownloadState,
    lastError: SpeechDiagnosticError?,
    isReducedMotion: Boolean,
    onReprobe: () -> Unit,
    onTriggerModelDownload: (String) -> Unit,
    onClearLastError: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val enterTransition = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically()
    val exitTransition = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically()

    val installedText = when {
        !supportsModelManagementApi -> {
            stringResource(R.string.global_settings_offline_speech_diag_api_legacy)
        }
        isProbing -> {
            stringResource(R.string.global_settings_offline_speech_diag_probing)
        }
        installedLanguages.isNotEmpty() -> {
            val preview = installedLanguages.take(6).joinToString(", ")
            if (installedLanguages.size > 6) {
                "$preview (+${installedLanguages.size - 6})"
            } else {
                preview
            }
        }
        else -> {
            stringResource(R.string.global_settings_offline_speech_diag_none_installed)
        }
    }

    val isDownloading = downloadState is SpeechModelDownloadState.Downloading
    val downloadTargets = remember {
        listOf(
            "zh-TW" to R.string.global_settings_offline_speech_dl_zh_tw,
            "zh-CN" to R.string.global_settings_offline_speech_dl_zh_cn,
            "en-US" to R.string.global_settings_offline_speech_dl_en_us
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_offline_speech_diagnostics_panel"),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 已安裝離線語系摘要列 + 手動重新檢測鈕
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.global_settings_offline_speech_diag_installed_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = installedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (installedLanguages.isNotEmpty()) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant
                        }
                    )
                    if (pendingLanguages.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.global_settings_offline_speech_diag_pending,
                                pendingLanguages.take(4).joinToString(", ")
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.tertiary
                        )
                    }
                }

                if (supportsModelManagementApi) {
                    TactileIconButton(
                        onClick = onReprobe,
                        enabled = !isProbing,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("global_settings_offline_speech_reprobe_button"),
                        shape = CircleShape,
                        containerColor = colorScheme.surfaceContainerHighest,
                        contentColor = colorScheme.onSurfaceVariant
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_offline_speech_reprobe),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // API 33+：系統委派離線模型下載快捷按鈕（繁中 / 簡中 / 英文）
            if (supportsModelManagementApi) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.global_settings_offline_speech_dl_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.global_settings_offline_speech_dl_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        downloadTargets.forEach { (tag, labelRes) ->
                            val alreadyInstalled = isLanguageFamilyInstalled(tag, installedLanguages)
                            TactileButton(
                                onClick = { onTriggerModelDownload(tag) },
                                enabled = !isDownloading,
                                shape = RoundedCornerShape(12.dp),
                                containerColor = if (alreadyInstalled) {
                                    colorScheme.primaryContainer.copy(alpha = 0.72f)
                                } else {
                                    colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (alreadyInstalled) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    colorScheme.onSurface
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 40.dp)
                                    .testTag("global_settings_offline_speech_dl_${tag.lowercase()}")
                            ) {
                                Icon(
                                    imageVector = if (alreadyInstalled) {
                                        Icons.Rounded.Check
                                    } else {
                                        Icons.Rounded.Download
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 下載進度／排程／完成／失敗狀態回饋
                    AnimatedVisibility(
                        visible = downloadState !is SpeechModelDownloadState.Idle,
                        enter = enterTransition,
                        exit = exitTransition
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            when (downloadState) {
                                SpeechModelDownloadState.Idle -> Unit
                                is SpeechModelDownloadState.Downloading -> {
                                    Text(
                                        text = stringResource(
                                            R.string.global_settings_offline_speech_dl_progress,
                                            downloadState.languageTag,
                                            downloadState.progressPercent
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.primary
                                    )
                                    if (downloadState.progressPercent > 0) {
                                        LinearProgressIndicator(
                                            progress = { downloadState.progressPercent / 100f },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(50))
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(50))
                                        )
                                    }
                                }
                                is SpeechModelDownloadState.Scheduled -> {
                                    Text(
                                        text = stringResource(
                                            R.string.global_settings_offline_speech_dl_scheduled,
                                            downloadState.languageTag
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.primary
                                    )
                                }
                                is SpeechModelDownloadState.Completed -> {
                                    Text(
                                        text = stringResource(
                                            R.string.global_settings_offline_speech_dl_completed,
                                            downloadState.languageTag
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.primary
                                    )
                                }
                                is SpeechModelDownloadState.Failed -> {
                                    Text(
                                        text = stringResource(
                                            R.string.global_settings_offline_speech_dl_failed,
                                            downloadState.languageTag,
                                            speechErrorCodeName(downloadState.errorCode),
                                            downloadState.errorCode
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 最近一次語音辨識錯誤碼提示條（有錯誤時條件顯示，附清除鈕）
            AnimatedVisibility(
                visible = lastError != null,
                enter = enterTransition,
                exit = exitTransition
            ) {
                val err = lastError
                if (err != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("global_settings_offline_speech_last_error_banner"),
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.global_settings_offline_speech_last_error_title),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onErrorContainer
                                )
                                val detailText = if (!err.attemptedLanguage.isNullOrBlank()) {
                                    "${err.engineLabel} · ${err.errorName} (${err.errorCode}) · ${err.attemptedLanguage}"
                                } else {
                                    "${err.engineLabel} · ${err.errorName} (${err.errorCode})"
                                }
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onErrorContainer.copy(alpha = 0.9f)
                                )
                            }
                            TactileIconButton(
                                onClick = onClearLastError,
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("global_settings_offline_speech_clear_error_button"),
                                shape = CircleShape,
                                contentColor = colorScheme.onErrorContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear_text),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
