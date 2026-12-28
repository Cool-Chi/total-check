package com.example.totalcheck.ui.main.infocard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import kotlinx.coroutines.delay

/**
 * UI-22d 設定面板即時通知區 (第 5 張獨立卡片):
 * 外框與標題列對齊既有 4 張設定卡並遵守 ADR-008 (標題右上角無副標小字),
 * 緊湊配置 3 項核心互動: 2 小時啟用 / 結束按鈕, 24hr 常駐開關, 以及清單 Emoji 圖示選擇按鈕.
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
            verticalArrangement = Arrangement.spacedBy(7.dp)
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
 * UI-22d 即時動態操作區:
 * 1. 狀態列 + 啟用 (預設 2 小時 = 120 分鐘) / 結束按鈕 (若 24hr 常駐進行中清楚標示狀態, 結束同步關閉常駐);
 * 2. 24hr 常駐開關 (Android 13+ 開啟前請求 POST_NOTIFICATIONS 權限);
 * 3. 清單 Emoji 圖示選擇入口 (點擊開啟輕量 Emoji 選擇彈窗並即時同步通知).
 */
@Composable
internal fun ChecklistLiveUpdateSection(
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()

    var nowMillis by remember(activeLiveSession?.endAtMillis, activeLiveSession?.isAlwaysOn) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(
        activeLiveSession?.checklistId,
        activeLiveSession?.endAtMillis,
        activeLiveSession?.dismissed,
        activeLiveSession?.isAlwaysOn,
    ) {
        val session = activeLiveSession ?: return@LaunchedEffect
        if (session.dismissed || session.isAlwaysOn) return@LaunchedEffect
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

    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (granted) {
            action?.invoke()
        } else {
            actions.onNotificationPermissionDenied()
        }
    }

    val runWithNotificationPermission: (() -> Unit) -> Unit = { action ->
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPermissionAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    val isSessionActive = isLiveSessionCurrentlyActive(
        session = activeLiveSession,
        nowMillis = nowMillis,
    )
    val isHighlighted = isSessionActive || actions.isAlwaysOnEnabled
    val normalizedEmoji = remember(actions.liveIconEmoji) {
        EmojiIconRenderer.sanitizeSingleEmoji(actions.liveIconEmoji)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_live_update_section"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 控制項 1: 進行狀態 + 2 小時啟用 / 結束按鈕
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = if (isHighlighted) {
                colorScheme.primaryContainer.copy(alpha = 0.42f)
            } else {
                colorScheme.surfaceContainerHigh
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isHighlighted) {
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
                verticalArrangement = Arrangement.spacedBy(7.dp)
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
                                color = if (isHighlighted) colorScheme.primary else colorScheme.outline,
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
                    when {
                        isSessionActive && activeLiveSession != null && activeLiveSession.isAlwaysOn -> {
                            Text(
                                text = stringResource(R.string.settings_live_update_always_on_active_status),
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

                        isSessionActive && activeLiveSession != null -> {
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

                        actions.isAlwaysOnEnabled -> {
                            Text(
                                text = stringResource(R.string.settings_live_update_always_on_armed_status),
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
                }

                if (isSessionActive) {
                    TactileButton(
                        onClick = actions.onStopLiveSession,
                        clickHaptic = TactileClickFeedback.DestructiveConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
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
                        onClick = { runWithNotificationPermission(actions.onStartManualLiveSession) },
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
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
                            text = stringResource(R.string.action_start_live_session_2h),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 控制項 2 & 3: 24hr 常駐開關 + 清單自訂 Emoji 圖示選擇
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 1.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AllInclusive,
                        contentDescription = null,
                        tint = if (actions.isAlwaysOnEnabled) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_live_update_always_on_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier.height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Switch(
                            checked = actions.isAlwaysOnEnabled,
                            onCheckedChange = { enabled ->
                                tactileHaptics.performUiToggle()
                                if (enabled) {
                                    runWithNotificationPermission { actions.onToggleAlwaysOn(true) }
                                } else {
                                    actions.onToggleAlwaysOn(false)
                                }
                            },
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = 0.80f
                                    scaleY = 0.80f
                                }
                                .testTag("settings_live_always_on_switch")
                        )
                    }
                }

                HorizontalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .slideOutCancelClickable(
                            shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp),
                            role = Role.Button,
                            clickHaptic = TactileClickFeedback.LightClick,
                            onClick = actions.onOpenEmojiPicker,
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("settings_live_emoji_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_live_update_icon_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (normalizedEmoji != null) {
                            colorScheme.primaryContainer.copy(alpha = 0.85f)
                        } else {
                            colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.testTag("settings_live_emoji_preview")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (normalizedEmoji != null) {
                                Text(
                                    text = normalizedEmoji,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(R.string.reminder_live_icon_default),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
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
