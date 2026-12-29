package com.example.totalcheck.ui.main.reminder

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.ui.main.modal.AppIconPickerMode
import com.example.totalcheck.ui.main.modal.AppIconPickerRow
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * 單項目自訂圖示文字/Emoji 正規化與編碼工具 (純 Kotlin):
 * 委派 [LiveIconSpec.sanitizeCustomText] 去除控制字元並保留最多 2 個完整字素簇,
 * 有效內容編碼為 `"text:<content>"`, 空白或無效內容回傳 `null` (回復預設鈴鐺).
 */
internal fun resolveItemLiveIconInputChange(rawInput: String): String? {
    val sanitized = LiveIconSpec.sanitizeCustomText(rawInput) ?: return null
    return LiveIconSpec.CustomText(sanitized).encode()
}

/**
 * UI-42 單項目即時動態專屬之圖示與自訂短字選擇區塊:
 * - 上段: 共用固定 6 格非滑動液態圖示軌 (Slot 0 預設鈴鐺 + 單項目常用 4 圖示 + 第 6 格 4x5 分組浮窗與自訂預覽)
 * - 下段: 單行自訂 1..2 字素簇文字/Emoji 輸入框 + 右側一鍵清除鈕, 與上方軌道及標題預覽徽章雙向同步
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
    val currentSpec = remember(selectedEmoji) { LiveIconSpec.decode(selectedEmoji) }
    val clearCd = stringResource(R.string.cd_reminder_live_icon_clear)

    var customFieldValue by remember {
        val initialText = (currentSpec as? LiveIconSpec.CustomText)?.text.orEmpty()
        mutableStateOf(TextFieldValue(text = initialText, selection = TextRange(initialText.length)))
    }

    LaunchedEffect(currentSpec) {
        when (currentSpec) {
            is LiveIconSpec.CustomText -> {
                if (customFieldValue.composition == null && customFieldValue.text != currentSpec.text) {
                    customFieldValue = TextFieldValue(
                        text = currentSpec.text,
                        selection = TextRange(currentSpec.text.length),
                    )
                }
            }
            LiveIconSpec.DefaultBell,
            is LiveIconSpec.LibraryIcon,
            -> {
                if (customFieldValue.text.isNotEmpty() && customFieldValue.composition == null) {
                    customFieldValue = TextFieldValue("")
                }
            }
        }
    }

    val isCustomActive = currentSpec is LiveIconSpec.CustomText
    val isNonDefaultActive = currentSpec != LiveIconSpec.DefaultBell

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
                color = if (isNonDefaultActive) {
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
                    when (currentSpec) {
                        LiveIconSpec.DefaultBell -> {
                            Icon(
                                painter = painterResource(R.drawable.ic_notification_bell),
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        is LiveIconSpec.LibraryIcon -> {
                            val drawableRes = AppIconDrawableRegistry.resolveDrawableResOrDefault(
                                key = currentSpec.key,
                                outlined = false,
                            )
                            Icon(
                                painter = painterResource(drawableRes),
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        is LiveIconSpec.CustomText -> {
                            val clusterCount = LiveIconSpec.splitGraphemeClusters(currentSpec.text).size
                            Text(
                                text = currentSpec.text,
                                fontSize = if (clusterCount >= 2) 11.sp else 14.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // 固定 6 格非滑動液態圖示選擇列 (預設鈴鐺 + 單項目常用 4 圖示 + 第 6 格 4x5 分組浮窗與自訂預覽)
        AppIconPickerRow(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = AppIconCatalog.ITEM_LIVE_FREQUENT_KEYS,
            outlined = false,
            selectedSpec = currentSpec,
            onSelectDefaultBell = {
                focusManager.clearFocus()
                keyboardController?.hide()
                customFieldValue = TextFieldValue("")
                onSelectEmoji(null)
            },
            onSelectIconKey = { key ->
                focusManager.clearFocus()
                keyboardController?.hide()
                customFieldValue = TextFieldValue("")
                onSelectEmoji(LiveIconSpec.LibraryIcon(key).encode())
            },
            testTagPrefix = "reminder_live_icon",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_live_emoji_preset_row"),
        )

        // 單行自訂 1..2 字文字/Emoji 輸入框 + 一鍵清除鈕
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(
                width = 1.dp,
                color = if (isCustomActive) {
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
                    if (customFieldValue.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.live_update_custom_text_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = customFieldValue,
                        onValueChange = { incoming ->
                            // 中文注音/拼音組字中不強制截斷, 確認送出或貼上時嚴格夾緊至 2 個完整字素簇
                            if (incoming.composition != null) {
                                customFieldValue = incoming
                                return@BasicTextField
                            }
                            if (incoming.text.isEmpty()) {
                                customFieldValue = TextFieldValue("")
                                onSelectEmoji(null)
                                return@BasicTextField
                            }
                            val sanitized = LiveIconSpec.sanitizeCustomText(incoming.text)
                            if (sanitized == null) {
                                customFieldValue = TextFieldValue("")
                                onSelectEmoji(null)
                            } else {
                                val nextCursor = incoming.selection.end.coerceIn(0, sanitized.length)
                                customFieldValue = TextFieldValue(
                                    text = sanitized,
                                    selection = TextRange(nextCursor),
                                )
                                onSelectEmoji(LiveIconSpec.CustomText(sanitized).encode())
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colorScheme.onSurface,
                            fontSize = 16.sp,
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

                if (customFieldValue.text.isNotEmpty() || isCustomActive) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .semantics { this.contentDescription = clearCd }
                            .slideOutCancelClickable(
                                shape = CircleShape,
                                role = Role.Button,
                                clickHaptic = TactileClickFeedback.LightClick,
                                onClick = {
                                    customFieldValue = TextFieldValue("")
                                    onSelectEmoji(null)
                                },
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
