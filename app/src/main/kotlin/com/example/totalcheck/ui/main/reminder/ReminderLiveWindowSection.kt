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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion

/**
 * UI-42 單項目「即時動態」分頁主設定區（Index 1，對應 KIND_LIVE_UPDATE）：
 * - 頂部單一 UI-43 滾輪專責設定結束時間（windowEndMinuteOfDay），與其餘兩頁滾輪維持垂直對齊。
 * - 時段模式（關閉 24hr 常駐）下，開始時間、重複週期與指定日期全面跟隨「清點提醒」分頁，
 *   於滾輪下方精簡呈現「開始時間: HH:mm (跟隨清點提醒)」、跨日標記與同起訖防呆提示。
 * - 提供「24hr 不間斷常駐」開關（開啟時 windowEndMinuteOfDay = null，柔化停用頂部滾輪且免檢核起訖）。
 * - 恆常顯示自訂 Emoji 選擇器，以及既有啟用態時之底部「關閉即時動態」對稱按鈕。
 */
@Composable
internal fun ReminderLiveUpdateTabSection(
    startHour: Int,
    startMinute: Int,
    isAlwaysOn: Boolean,
    windowEndHour: Int,
    windowEndMinute: Int,
    onToggleAlwaysOn: (Boolean) -> Unit,
    liveIconEmoji: String?,
    onLiveIconEmojiChange: (String?) -> Unit,
    onEmojiInputFocusChanged: (Boolean) -> Unit,
    hasExistingLiveUpdate: Boolean,
    onDeleteExistingLiveUpdate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val isReducedMotion = LocalReducedMotion.current

    val startMinuteOfDay = LiveSessionWindowMath.minuteOfDay(startHour, startMinute)
    val endMinuteOfDay = LiveSessionWindowMath.minuteOfDay(windowEndHour, windowEndMinute)
    val isWindowValid = isAlwaysOn || LiveSessionWindowMath.isValidWindow(startMinuteOfDay, endMinuteOfDay)
    val isCrossMidnight = !isAlwaysOn && LiveSessionWindowMath.isCrossMidnight(startMinuteOfDay, endMinuteOfDay)
    val startTimeFormatted = ReminderFormatter.formatTime(startHour, startMinute)
    val endTimeFormatted = ReminderFormatter.formatTime(windowEndHour, windowEndMinute)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 時段模式：精簡顯示承接自清點提醒的開始時間、跨日標記與同起訖防呆
        AnimatedVisibility(
            visible = !isAlwaysOn,
            enter = if (isReducedMotion) fadeIn(tween(1)) else fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = if (isReducedMotion) fadeOut(tween(1)) else fadeOut(tween(140)) + shrinkVertically(tween(180)),
            label = "reminder_live_inherited_start_section"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (!isWindowValid) {
                            colorScheme.error.copy(alpha = 0.55f)
                        } else {
                            colorScheme.outlineVariant.copy(alpha = 0.55f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_live_inherited_start_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = if (!isWindowValid) colorScheme.error else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.reminder_live_start_follows_reminder,
                                startTimeFormatted,
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (!isWindowValid) colorScheme.error else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCrossMidnight) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.primaryContainer.copy(alpha = 0.82f),
                                modifier = Modifier.testTag("reminder_live_window_next_day_badge")
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.reminder_live_window_next_day_badge,
                                        endTimeFormatted,
                                    ),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !isWindowValid,
                    enter = fadeIn(tween(if (isReducedMotion) 1 else 150)),
                    exit = fadeOut(tween(if (isReducedMotion) 1 else 120)),
                    label = "reminder_live_window_invalid_banner"
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.errorContainer.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reminder_live_window_invalid_hint")
                    ) {
                        Text(
                            text = stringResource(R.string.reminder_live_window_same_time_error),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // 24hr 不間斷常駐開關
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isAlwaysOn) {
                colorScheme.primaryContainer.copy(alpha = 0.56f)
            } else {
                colorScheme.surfaceVariant.copy(alpha = 0.42f)
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isAlwaysOn) {
                    colorScheme.primary.copy(alpha = 0.38f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.50f)
                }
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.reminder_live_always_on_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isAlwaysOn) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.reminder_live_always_on_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isAlwaysOn) {
                            colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = isAlwaysOn,
                    onCheckedChange = { checked ->
                        tactileHaptics.performUiToggle()
                        onToggleAlwaysOn(checked)
                    },
                    modifier = Modifier.testTag("reminder_live_always_on_switch")
                )
            }
        }

        // 自訂 Emoji 選擇器（24hr 常駐與時段排程皆可用）
        ReminderLiveEmojiPickerSection(
            selectedEmoji = liveIconEmoji,
            onSelectEmoji = onLiveIconEmojiChange,
            onInputFocusChanged = onEmojiInputFocusChanged,
        )

        // 已有啟用中之即時動態時，底部浮現「關閉即時動態」對稱按鈕
        if (hasExistingLiveUpdate) {
            TactileButton(
                onClick = onDeleteExistingLiveUpdate,
                clickHaptic = TactileClickFeedback.DestructiveConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_delete_button"),
                shape = RoundedCornerShape(50),
                containerColor = colorScheme.errorContainer.copy(alpha = 0.72f),
                contentColor = colorScheme.onErrorContainer,
                border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_delete_live_update),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
