package com.example.totalcheck.ui.main.reminder

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

internal val LIVE_ICON_EMOJI_PRESETS: List<String> = listOf(
    "💊",
    "🔑",
    "💳",
    "☂️",
    "🎒",
    "🔋",
    "💧",
    "🍱",
    "🎧",
    "📱",
    "🕶️",
    "🧴",
    "📄",
    "👟",
    "🚇",
    "⏰",
)

/**
 * 單一 Emoji 自訂輸入正規化工具：
 * 委派至 [EmojiIconRenderer.sanitizeSingleEmoji] 保留完整單一字素簇；
 * 若輸入框已有既有圖示且使用者直接以鍵盤附加或前插新 Emoji，優先擷取新輸入字素簇即時取代舊值。
 */
internal fun normalizeLiveEmojiInput(
    previousEmoji: String?,
    rawInput: String,
): String? {
    if (rawInput.isBlank()) return null
    val prev = EmojiIconRenderer.sanitizeSingleEmoji(previousEmoji)
    if (prev != null && rawInput.length > prev.length) {
        if (rawInput.startsWith(prev)) {
            val added = rawInput.substring(prev.length)
            EmojiIconRenderer.sanitizeSingleEmoji(added)?.let { return it }
        }
        if (rawInput.endsWith(prev)) {
            val added = rawInput.substring(0, rawInput.length - prev.length)
            EmojiIconRenderer.sanitizeSingleEmoji(added)?.let { return it }
        }
    }
    return EmojiIconRenderer.sanitizeSingleEmoji(rawInput)
}

/**
 * UI-42 單項目即時動態專屬之 Emoji 圖示選擇區塊：
 * - 單排水平捲動捷徑膠囊列（最左側「預設」膠囊＋16 個日常高頻 Emoji，重複點擊已選項目回復預設）
 * - 下方精簡單行自訂輸入框，透過 [normalizeLiveEmojiInput] 清洗並與上方膠囊雙向同步
 */
@Composable
internal fun ReminderLiveEmojiPickerSection(
    selectedEmoji: String?,
    onSelectEmoji: (String?) -> Unit,
    onInputFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val normalizedSelected = EmojiIconRenderer.sanitizeSingleEmoji(selectedEmoji)
    val defaultPillCd = stringResource(R.string.cd_reminder_live_icon_default)
    val clearCd = stringResource(R.string.cd_reminder_live_icon_clear)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reminder_live_emoji_picker_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.reminder_live_icon_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = if (normalizedSelected != null) {
                    colorScheme.primaryContainer.copy(alpha = 0.85f)
                } else {
                    colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                },
                modifier = Modifier.testTag("reminder_live_emoji_preview"),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (normalizedSelected != null) {
                        Text(
                            text = normalizedSelected,
                            fontSize = 15.sp,
                            maxLines = 1,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("reminder_live_emoji_preset_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiveEmojiDefaultChip(
                isSelected = normalizedSelected == null,
                contentDescription = defaultPillCd,
                onClick = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    onSelectEmoji(null)
                },
            )

            LIVE_ICON_EMOJI_PRESETS.forEachIndexed { index, emoji ->
                val isSelected = normalizedSelected == emoji
                val presetCd = stringResource(R.string.cd_reminder_live_icon_preset, emoji)
                LiveEmojiPresetChip(
                    emoji = emoji,
                    isSelected = isSelected,
                    contentDescription = presetCd,
                    testTag = "reminder_live_emoji_preset_$index",
                    onClick = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                        onSelectEmoji(if (isSelected) null else emoji)
                    },
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(
                width = 1.dp,
                color = if (normalizedSelected != null) {
                    colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (normalizedSelected.isNullOrEmpty()) {
                        Text(
                            text = stringResource(R.string.reminder_live_icon_custom_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = normalizedSelected.orEmpty(),
                        onValueChange = { raw ->
                            onSelectEmoji(normalizeLiveEmojiInput(normalizedSelected, raw))
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colorScheme.onSurface,
                            fontSize = 18.sp,
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                onInputFocusChanged(focusState.isFocused)
                            }
                            .testTag("reminder_live_emoji_custom_input"),
                    )
                }

                if (normalizedSelected != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .semantics { this.contentDescription = clearCd }
                            .slideOutCancelClickable(
                                shape = CircleShape,
                                role = Role.Button,
                                clickHaptic = TactileClickFeedback.LightClick,
                                onClick = { onSelectEmoji(null) },
                            )
                            .drawBehind {
                                drawCircle(color = colorScheme.surfaceContainerHighest)
                            }
                            .testTag("reminder_live_emoji_clear_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveEmojiDefaultChip(
    isSelected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val pillShape = RoundedCornerShape(50)
    val bgColor = if (isSelected) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
    val borderColor = if (isSelected) {
        colorScheme.primary.copy(alpha = 0.72f)
    } else {
        Color.Transparent
    }
    val fgColor = if (isSelected) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .height(40.dp)
            .semantics { this.contentDescription = contentDescription }
            .slideOutCancelClickable(
                shape = pillShape,
                role = Role.Button,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick,
            )
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    color = bgColor,
                    cornerRadius = CornerRadius(r, r),
                )
                if (borderColor.alpha > 0f) {
                    val strokePx = 1.dp.toPx()
                    val half = strokePx * 0.5f
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - strokePx).coerceAtLeast(0f),
                            height = (size.height - strokePx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(
                            (r - half).coerceAtLeast(0f),
                            (r - half).coerceAtLeast(0f),
                        ),
                        style = Stroke(width = strokePx),
                    )
                }
            }
            .padding(horizontal = 12.dp)
            .testTag("reminder_live_emoji_default_chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.NotificationsActive,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = stringResource(R.string.reminder_live_icon_default),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun LiveEmojiPresetChip(
    emoji: String,
    isSelected: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val pillShape = RoundedCornerShape(50)
    val bgColor = if (isSelected) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
    val borderColor = if (isSelected) {
        colorScheme.primary.copy(alpha = 0.72f)
    } else {
        Color.Transparent
    }

    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 42.dp, minHeight = 40.dp)
            .height(40.dp)
            .semantics { this.contentDescription = contentDescription }
            .slideOutCancelClickable(
                shape = pillShape,
                role = Role.Button,
                clickHaptic = TactileClickFeedback.ToggleConfirm,
                onClick = onClick,
            )
            .drawBehind {
                val r = size.height * 0.5f
                drawRoundRect(
                    color = bgColor,
                    cornerRadius = CornerRadius(r, r),
                )
                if (borderColor.alpha > 0f) {
                    val strokePx = 1.dp.toPx()
                    val half = strokePx * 0.5f
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(half, half),
                        size = Size(
                            width = (size.width - strokePx).coerceAtLeast(0f),
                            height = (size.height - strokePx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(
                            (r - half).coerceAtLeast(0f),
                            (r - half).coerceAtLeast(0f),
                        ),
                        style = Stroke(width = strokePx),
                    )
                }
            }
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = emoji,
            fontSize = 18.sp,
            maxLines = 1,
        )
    }
}
