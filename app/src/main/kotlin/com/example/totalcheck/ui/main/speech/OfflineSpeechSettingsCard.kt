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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.ui.theme.LocalReducedMotion
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * 全域設定面板（UI-47c）常駐「離線語音輸入」管理與診斷卡片：
 * - 嚴守 ADR-008 潔淨卡片標頭規範（無右上角說明副標），風格與通知可靠度、觸覺回饋卡片一致。
 * - 提供即時支援狀態摘要、原地即時／系統彈窗模式切換、已掃描 RecognitionService 引擎手動指定、
 *   Android 13+ 已安裝離線語系診斷、一鍵觸發系統下載離線模型、最近一次辨識錯誤碼顯示與前往系統語音設定捷徑。
 */
@Composable
internal fun OfflineSpeechSettingsCard(
    availability: OfflineSpeechAvailability,
    settings: VoiceInputSettings,
    diagnostics: OfflineSpeechDiagnosticsController,
    onSelectMode: (VoiceInputMode) -> Unit,
    onSelectPreferredService: (String?) -> Unit,
    onReprobeSupport: () -> Unit,
    onTriggerModelDownload: (String) -> Unit,
    onClearLastError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()
    val isReducedMotion = LocalReducedMotion.current

    val supportByKey = diagnostics.supportByKey
    val downloadState = diagnostics.downloadState
    val lastError = diagnostics.lastError

    val isModeUsable = availability.isUsable(settings.mode)
    val isAutoSelected = !availability.hasExplicitMatch(settings.preferredServiceComponent)
    val prioritizedAutoService = remember(availability, supportByKey) {
        availability.resolveBestAutoService(supportByKey)
    }
    val activeService = if (isAutoSelected) {
        prioritizedAutoService
    } else {
        availability.resolveSelectedService(settings.preferredServiceComponent)
    }

    val modeOptions = remember {
        listOf(VoiceInputMode.INLINE, VoiceInputMode.SYSTEM_DIALOG)
    }
    val inlineLabel = stringResource(R.string.global_settings_offline_speech_mode_inline)
    val dialogLabel = stringResource(R.string.global_settings_offline_speech_mode_dialog)
    val modeLabels = remember(inlineLabel, dialogLabel) {
        listOf(inlineLabel, dialogLabel)
    }
    val selectedModeIndex = modeOptions.indexOf(settings.mode).coerceAtLeast(0)

    // 計算目前聚焦（或全部掃描引擎彙總）之離線語系狀態
    val relevantSnapshots = remember(activeService, isAutoSelected, supportByKey) {
        if (!isAutoSelected && activeService != null) {
            listOfNotNull(supportByKey[activeService.flattenedComponent])
        } else {
            supportByKey.values.toList()
        }
    }
    val isProbingAny = relevantSnapshots.any { it.isProbing }
    val installedLanguages = remember(relevantSnapshots) {
        relevantSnapshots.flatMap { it.installedLanguages }.distinct()
    }
    val pendingLanguages = remember(relevantSnapshots) {
        relevantSnapshots.flatMap { it.pendingLanguages }.distinct()
    }
    val hasFinishedApi33Probe = diagnostics.supportsModelManagementApi &&
        relevantSnapshots.isNotEmpty() &&
        !isProbingAny
    val missingSystemModels = settings.mode == VoiceInputMode.INLINE &&
        hasFinishedApi33Probe &&
        installedLanguages.isEmpty()

    val statusSummaryText = when {
        !isModeUsable -> stringResource(R.string.global_settings_offline_speech_summary_unavailable)
        settings.mode == VoiceInputMode.SYSTEM_DIALOG -> {
            stringResource(R.string.global_settings_offline_speech_summary_dialog_ready)
        }
        missingSystemModels -> {
            stringResource(R.string.global_settings_offline_speech_summary_missing_models)
        }
        activeService != null -> {
            stringResource(
                R.string.global_settings_offline_speech_summary_inline_ready,
                activeService.displayName,
                availability.discoveredServices.size
            )
        }
        else -> stringResource(R.string.global_settings_offline_speech_summary_inline_system_default)
    }

    val isReadyBadge = isModeUsable && !missingSystemModels
    val badgeBg = if (isReadyBadge) colorScheme.primaryContainer else colorScheme.tertiaryContainer
    val badgeFg = if (isReadyBadge) colorScheme.onPrimaryContainer else colorScheme.onTertiaryContainer

    val enterTransition = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically()
    val exitTransition = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_settings_offline_speech_card"),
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
            // 嚴守 ADR-008：標題列僅置放圖示與標題，不放右上角副標文字
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            // 狀態摘要與膠囊標籤
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = statusSummaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg
                ) {
                    Text(
                        text = stringResource(
                            if (isReadyBadge) {
                                R.string.global_settings_offline_speech_status_ready
                            } else {
                                R.string.global_settings_offline_speech_status_setup
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // 模式切換：原地即時 ⇄ 系統彈窗
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_mode_label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                LiquidTabBar(
                    labels = modeLabels,
                    selectedIndex = selectedModeIndex,
                    onSelect = { idx ->
                        val target = modeOptions.getOrNull(idx) ?: return@LiquidTabBar
                        if (target != settings.mode) {
                            onSelectMode(target)
                        }
                    },
                    equalWidth = true,
                    scrollable = false,
                    containerColor = colorScheme.surfaceContainerHighest,
                    indicatorColor = colorScheme.primaryContainer,
                    selectedContentColor = colorScheme.onPrimaryContainer,
                    unselectedContentColor = colorScheme.onSurfaceVariant,
                    containerPadding = 3.dp,
                    itemSpacing = 3.dp,
                    itemContentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                    textStyle = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("global_settings_offline_speech_mode_bar")
                )
                Text(
                    text = stringResource(
                        if (settings.mode == VoiceInputMode.INLINE) {
                            R.string.global_settings_offline_speech_mode_inline_hint
                        } else {
                            R.string.global_settings_offline_speech_mode_dialog_hint
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // 原地即時模式下的語音辨識引擎選擇清單
            AnimatedVisibility(
                visible = settings.mode == VoiceInputMode.INLINE,
                enter = enterTransition,
                exit = exitTransition
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_offline_speech_engine_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )

                    if (availability.discoveredServices.isEmpty()) {
                        Text(
                            text = stringResource(R.string.global_settings_offline_speech_engine_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                        )
                    } else {
                        val autoPrimaryName = (prioritizedAutoService ?: availability.discoveredServices.first()).displayName
                        SpeechEngineOptionRow(
                            title = stringResource(R.string.global_settings_offline_speech_engine_auto),
                            subtitle = stringResource(
                                R.string.global_settings_offline_speech_engine_auto_desc,
                                autoPrimaryName
                            ),
                            selected = isAutoSelected,
                            testTag = "global_settings_offline_speech_engine_auto",
                            onClick = {
                                if (!isAutoSelected) {
                                    tactileHaptics.performUiToggle()
                                    onSelectPreferredService(null)
                                }
                            }
                        )

                        availability.discoveredServices.forEachIndexed { idx, service ->
                            val isSelected = !isAutoSelected &&
                                settings.preferredServiceComponent == service.flattenedComponent
                            val snapshot = supportByKey[service.flattenedComponent]
                            val engineSubtitle = buildEngineSubtitle(
                                packageName = service.packageName,
                                supportsProbeApi = diagnostics.supportsModelManagementApi,
                                snapshot = snapshot
                            )
                            SpeechEngineOptionRow(
                                title = service.displayName,
                                subtitle = engineSubtitle,
                                selected = isSelected,
                                testTag = "global_settings_offline_speech_engine_$idx",
                                onClick = {
                                    if (!isSelected) {
                                        tactileHaptics.performUiToggle()
                                        onSelectPreferredService(service.flattenedComponent)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 離線模型診斷與系統下載子區塊（已安裝語系、API 33+ 模型下載快捷按鈕與最近錯誤碼）
            OfflineSpeechDiagnosticsPanel(
                supportsModelManagementApi = diagnostics.supportsModelManagementApi,
                isProbing = isProbingAny,
                installedLanguages = installedLanguages,
                pendingLanguages = pendingLanguages,
                downloadState = downloadState,
                lastError = lastError,
                isReducedMotion = isReducedMotion,
                onReprobe = {
                    tactileHaptics.performUiClick()
                    onReprobeSupport()
                },
                onTriggerModelDownload = { langTag ->
                    tactileHaptics.performUiClick()
                    onTriggerModelDownload(langTag)
                },
                onClearLastError = {
                    tactileHaptics.performUiClick()
                    onClearLastError()
                }
            )

            // 前往系統語音輸入設定捷徑按鈕
            TactileButton(
                onClick = { OfflineSpeechChecker.openVoiceInputSettings(context) },
                shape = RoundedCornerShape(14.dp),
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_settings_offline_speech_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_open_settings),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun buildEngineSubtitle(
    packageName: String,
    supportsProbeApi: Boolean,
    snapshot: EngineSupportSnapshot?
): String {
    if (!supportsProbeApi || snapshot == null) return packageName
    if (snapshot.isProbing) {
        return stringResource(
            R.string.global_settings_offline_speech_engine_sub_probing,
            packageName
        )
    }
    if (snapshot.installedLanguages.isNotEmpty()) {
        return stringResource(
            R.string.global_settings_offline_speech_engine_sub_installed_count,
            packageName,
            snapshot.installedLanguages.size
        )
    }
    return stringResource(
        R.string.global_settings_offline_speech_engine_sub_no_models,
        packageName
    )
}

@Composable
private fun SpeechEngineOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (selected) {
        colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        colorScheme.surfaceContainer
    }
    val borderColor = if (selected) {
        colorScheme.primary.copy(alpha = 0.55f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .slideOutCancelClickable(
                shape = RoundedCornerShape(14.dp),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { this.selected = selected }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (selected) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
