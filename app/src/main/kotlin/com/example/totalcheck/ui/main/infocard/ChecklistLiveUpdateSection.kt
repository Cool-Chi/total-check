package com.example.totalcheck.ui.main.infocard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import kotlinx.coroutines.delay

/**
 * UI-22d 設定面板即時通知區（第 5 張獨立卡片）：
 * 外框與標題列對齊既有 4 張設定卡並遵守 ADR-008（標題右上角無副標小字），
 * 完整承接即時動態狀態列（含 tnum 倒數）、60 分鐘手動啟停按鈕（含 Android 13+ 權限請求）與進度條樣式雙選列。
 */
@Composable
internal fun ChecklistLiveUpdateSettingsCard(
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    cardTestTag: String,
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(R.string.info_settings_card_live_update_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ChecklistLiveUpdateSection(
                    activeLiveSession = activeLiveSession,
                    actions = actions,
                )
            }
        }
    }
}

/**
 * UI-22d「即時動態（Live Update）」手動臨時上島操作與進度樣式區：
 * - 未啟動：一鍵啟動 60 分鐘即時動態，Android 13+ 未授權通知時先請求 POST_NOTIFICATIONS。
 * - 進行中：即時顯示結束時間與剩餘分鐘（tnum 等寬數字）及一鍵結束即時動態按鈕。
 */
@Composable
internal fun ChecklistLiveUpdateSection(
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    var nowMillis by remember(activeLiveSession?.endAtMillis) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(activeLiveSession?.checklistId, activeLiveSession?.endAtMillis, activeLiveSession?.dismissed) {
        val session = activeLiveSession ?: return@LaunchedEffect
        if (session.dismissed) return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            nowMillis = current
            val remaining = session.endAtMillis - current
            if (remaining <= 0L) break
            val delayMs = (remaining % 60_000L).let { mod ->
                if (mod in 1L..15_000L) mod + 50L else 15_000L
            }
            delay(delayMs)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            actions.onStartManualLiveSession()
        } else {
            actions.onNotificationPermissionDenied()
        }
    }

    val requestStartLiveSession: () -> Unit = {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            actions.onStartManualLiveSession()
        }
    }

    val isSessionActive = activeLiveSession != null &&
        !activeLiveSession.dismissed &&
        nowMillis < activeLiveSession.endAtMillis

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_live_update_section"),
        shape = RoundedCornerShape(14.dp),
        color = if (isSessionActive) {
            colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSessionActive) {
                colorScheme.primary.copy(alpha = 0.35f)
            } else {
                colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(
                            color = if (isSessionActive) colorScheme.primary else colorScheme.outline,
                            shape = CircleShape
                        )
                )
                Text(
                    text = stringResource(R.string.settings_live_update_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSessionActive && activeLiveSession != null) {
                    val endTimeLabel = formatLiveSessionEndTime(activeLiveSession.endAtMillis)
                    val remainingMinutes = computeRemainingLiveSessionMinutes(
                        endAtMillis = activeLiveSession.endAtMillis,
                        nowMillis = nowMillis,
                    )
                    Text(
                        text = stringResource(
                            R.string.settings_live_update_active_status,
                            endTimeLabel,
                            remainingMinutes
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("settings_live_update_active_status")
                    )
                }
            }

            if (isSessionActive) {
                TactileButton(
                    onClick = actions.onStopLiveSession,
                    clickHaptic = TactileClickFeedback.DestructiveConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .testTag("settings_stop_live_session_button"),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.errorContainer.copy(alpha = 0.78f),
                    contentColor = colorScheme.onErrorContainer,
                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.action_stop_live_session),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                TactileButton(
                    onClick = requestStartLiveSession,
                    clickHaptic = TactileClickFeedback.ToggleConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .testTag("settings_start_live_session_button"),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_start_live_session_60m),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LiveProgressBarStyleRow(
                selectedStyle = actions.progressBarStyle,
                onSelectStyle = actions.onSelectProgressBarStyle,
            )
        }
    }
}

@Composable
private fun LiveProgressBarStyleRow(
    selectedStyle: LiveProgressBarStyle,
    onSelectStyle: (LiveProgressBarStyle) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val continuousLabel = stringResource(R.string.settings_live_progress_style_continuous)
    val stepLocatorLabel = stringResource(R.string.settings_live_progress_style_step_locator)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_live_progress_style_label),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiveProgressStyleSegmentChip(
                label = continuousLabel,
                isSelected = selectedStyle == LiveProgressBarStyle.CONTINUOUS,
                testTag = "settings_live_progress_style_continuous",
                onClick = { onSelectStyle(LiveProgressBarStyle.CONTINUOUS) },
                modifier = Modifier.weight(1f)
            )
            LiveProgressStyleSegmentChip(
                label = stepLocatorLabel,
                isSelected = selectedStyle == LiveProgressBarStyle.STEP_LOCATOR,
                testTag = "settings_live_progress_style_step_locator",
                onClick = { onSelectStyle(LiveProgressBarStyle.STEP_LOCATOR) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun LiveProgressStyleSegmentChip(
    label: String,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) {
            colorScheme.primaryContainer
        } else {
            colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
        },
        label = "liveProgressStyleBg_$testTag"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) {
            colorScheme.onPrimaryContainer
        } else {
            colorScheme.onSurfaceVariant
        },
        label = "liveProgressStyleContent_$testTag"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            colorScheme.primary.copy(alpha = 0.72f)
        } else {
            colorScheme.outlineVariant.copy(alpha = 0.65f)
        },
        label = "liveProgressStyleBorder_$testTag"
    )

    Surface(
        modifier = modifier
            .height(26.dp)
            .semantics { selected = isSelected }
            .slideOutCancelClickable(
                shape = RoundedCornerShape(50),
                role = Role.RadioButton,
                clickHaptic = if (isSelected) {
                    TactileClickFeedback.None
                } else {
                    TactileClickFeedback.ToggleConfirm
                },
                onClick = onClick
            )
            .testTag(testTag),
        shape = RoundedCornerShape(50),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
