package com.example.totalcheck.ui.main.infocard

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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

@Immutable
private data class DisplayPresetOption(
    val key: String,
    val title: String,
    val config: ChecklistDisplayConfig,
    val normalizedConfig: ChecklistDisplayConfig = config.normalized()
)

@Composable
internal fun ChecklistGeneralSettingsCard(
    checklistId: Long,
    displayConfig: ChecklistDisplayConfig,
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit,
    onResetDisplayConfig: () -> Unit,
    onTextInputFocusChanged: (Boolean) -> Unit,
    cardTestTag: String,
    activeLiveSession: ActiveLiveSessionRecord? = null,
    liveSessionActions: ChecklistLiveSessionActions = ChecklistLiveSessionActions(),
) {
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val defaultUnchecked = stringResource(R.string.status_unchecked)
    val defaultChecked = stringResource(R.string.status_checked)
    val defaultRemainingPrefix = stringResource(R.string.progress_left_prefix)
    val defaultAllDone = stringResource(R.string.progress_all_set)
    val defaultQuickPlaceholder = stringResource(R.string.quick_add_placeholder)

    val presetChecklistTitle = stringResource(R.string.settings_preset_checklist)
    val presetTodoTitle = stringResource(R.string.settings_preset_todo)
    val presetShoppingTitle = stringResource(R.string.settings_preset_shopping)

    val todoUnchecked = stringResource(R.string.settings_preset_todo_unchecked)
    val todoChecked = stringResource(R.string.settings_preset_todo_checked)
    val todoRemaining = stringResource(R.string.settings_preset_todo_remaining)
    val todoAllDone = stringResource(R.string.settings_preset_todo_all_done)
    val todoPlaceholder = stringResource(R.string.settings_preset_todo_placeholder)

    val shoppingUnchecked = stringResource(R.string.settings_preset_shopping_unchecked)
    val shoppingChecked = stringResource(R.string.settings_preset_shopping_checked)
    val shoppingRemaining = stringResource(R.string.settings_preset_shopping_remaining)
    val shoppingAllDone = stringResource(R.string.settings_preset_shopping_all_done)
    val shoppingPlaceholder = stringResource(R.string.settings_preset_shopping_placeholder)

    val presets = remember(
        presetChecklistTitle,
        presetTodoTitle,
        presetShoppingTitle,
        todoUnchecked,
        todoChecked,
        todoRemaining,
        todoAllDone,
        todoPlaceholder,
        shoppingUnchecked,
        shoppingChecked,
        shoppingRemaining,
        shoppingAllDone,
        shoppingPlaceholder
    ) {
        val checklistConfig = ChecklistDisplayConfig()
        val todoConfig = ChecklistDisplayConfig(
            uncheckedLabel = todoUnchecked,
            checkedLabel = todoChecked,
            remainingPrefix = todoRemaining,
            allDoneLabel = todoAllDone,
            quickInputPlaceholder = todoPlaceholder
        )
        val shoppingConfig = ChecklistDisplayConfig(
            uncheckedLabel = shoppingUnchecked,
            checkedLabel = shoppingChecked,
            remainingPrefix = shoppingRemaining,
            allDoneLabel = shoppingAllDone,
            quickInputPlaceholder = shoppingPlaceholder
        )
        listOf(
            DisplayPresetOption(
                key = "checklist",
                title = presetChecklistTitle,
                config = checklistConfig,
                normalizedConfig = checklistConfig.normalized()
            ),
            DisplayPresetOption(
                key = "todo",
                title = presetTodoTitle,
                config = todoConfig,
                normalizedConfig = todoConfig.normalized()
            ),
            DisplayPresetOption(
                key = "shopping",
                title = presetShoppingTitle,
                config = shoppingConfig,
                normalizedConfig = shoppingConfig.normalized()
            )
        )
    }

    val normalizedConfig = remember(displayConfig) { displayConfig.normalized() }
    val previewUnchecked = displayConfig.resolveUncheckedLabel(defaultUnchecked)
    val previewChecked = displayConfig.resolveCheckedLabel(defaultChecked)
    val previewRemainingPrefix = displayConfig.remainingPrefix.trim().ifEmpty { defaultRemainingPrefix }
    val previewAllDone = displayConfig.resolveAllDoneLabel(defaultAllDone)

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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TextFields,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.info_settings_card_general_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                val canReset = !normalizedConfig.isDefault
                TactileButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onResetDisplayConfig()
                    },
                    enabled = canReset,
                    clickHaptic = TactileClickFeedback.ToggleConfirm,
                    modifier = Modifier
                        .height(26.dp)
                        .testTag("settings_reset_display_config_button"),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.42f),
                    disabledContentColor = colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.cd_reset_display_config),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = stringResource(R.string.action_reset_defaults),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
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
                    actions = liveSessionActions,
                )

                // 3 組語意範本（清點 / 待辦 / 採買），確保英文語系下字寬充裕不截斷
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEach { preset ->
                        val isSelectedPreset = normalizedConfig == preset.normalizedConfig
                        val chipBg by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.primaryContainer
                            } else {
                                colorScheme.surfaceContainerHigh
                            },
                            label = "settingsPresetBg_${preset.key}"
                        )
                        val chipContent by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            label = "settingsPresetContent_${preset.key}"
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.primary.copy(alpha = 0.72f)
                            } else {
                                colorScheme.outlineVariant.copy(alpha = 0.65f)
                            },
                            label = "settingsPresetBorder_${preset.key}"
                        )
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .semantics { selected = isSelectedPreset }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.RadioButton,
                                    clickHaptic = if (isSelectedPreset) {
                                        TactileClickFeedback.None
                                    } else {
                                        TactileClickFeedback.ToggleConfirm
                                    },
                                    onClick = {
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                        onUpdateDisplayConfig(preset.config)
                                    }
                                )
                                .testTag("settings_preset_${preset.key}"),
                            shape = RoundedCornerShape(50),
                            color = chipBg,
                            border = BorderStroke(1.dp, chipBorder)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelectedPreset) FontWeight.Bold else FontWeight.Medium,
                                    color = chipContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // 區塊 1：項目狀態窗對照區（迷你琥珀橘待備膠囊＋迷你灰隱已備膠囊即時預覽）
                DisplayTextVisualSection(
                    sectionTitle = stringResource(R.string.settings_section_item_status),
                    previewContent = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = previewUnchecked,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colorScheme.surfaceContainerHighest
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(10.dp)
                                    )
                                    Text(
                                        text = previewChecked,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 12.sp
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactSettingsTextField(
                            syncKey = checklistId,
                            label = stringResource(R.string.settings_field_unchecked),
                            value = displayConfig.uncheckedLabel,
                            placeholder = defaultUnchecked,
                            maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                            onValueChange = { next ->
                                onUpdateDisplayConfig(displayConfig.copy(uncheckedLabel = next))
                            },
                            onTextInputFocusChanged = onTextInputFocusChanged,
                            fieldTestTag = "settings_input_unchecked_label",
                            modifier = Modifier.weight(1f)
                        )
                        CompactSettingsTextField(
                            syncKey = checklistId,
                            label = stringResource(R.string.settings_field_checked),
                            value = displayConfig.checkedLabel,
                            placeholder = defaultChecked,
                            maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                            onValueChange = { next ->
                                onUpdateDisplayConfig(displayConfig.copy(checkedLabel = next))
                            },
                            onTextInputFocusChanged = onTextInputFocusChanged,
                            fieldTestTag = "settings_input_checked_label",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 區塊 2：資訊卡進度摘要對照區（迷你雙色狀態摘要即時預覽）
                DisplayTextVisualSection(
                    sectionTitle = stringResource(R.string.settings_section_progress_summary),
                    previewContent = {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = colorScheme.surfaceContainerHighest.copy(alpha = 0.78f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "$previewRemainingPrefix 2",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.tertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp
                                    ),
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                )
                                Text(
                                    text = previewAllDone,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        lineHeight = 12.sp
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactSettingsTextField(
                            syncKey = checklistId,
                            label = stringResource(R.string.settings_field_remaining_prefix),
                            value = displayConfig.remainingPrefix,
                            placeholder = defaultRemainingPrefix,
                            maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                            onValueChange = { next ->
                                onUpdateDisplayConfig(displayConfig.copy(remainingPrefix = next))
                            },
                            onTextInputFocusChanged = onTextInputFocusChanged,
                            fieldTestTag = "settings_input_remaining_prefix",
                            modifier = Modifier.weight(1f)
                        )
                        CompactSettingsTextField(
                            syncKey = checklistId,
                            label = stringResource(R.string.settings_field_all_done),
                            value = displayConfig.allDoneLabel,
                            placeholder = defaultAllDone,
                            maxLength = ChecklistDisplayConfig.MAX_ALL_DONE_LEN,
                            onValueChange = { next ->
                                onUpdateDisplayConfig(displayConfig.copy(allDoneLabel = next))
                            },
                            onTextInputFocusChanged = onTextInputFocusChanged,
                            fieldTestTag = "settings_input_all_done_label",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 區塊 3：底部快速輸入列對照區（迷你輸入框＋發送圓鈕視覺示意）
                DisplayTextVisualSection(
                    sectionTitle = stringResource(R.string.settings_section_quick_input),
                    previewContent = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.8.dp, colorScheme.outlineVariant),
                                modifier = Modifier.size(width = 36.dp, height = 14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(18.dp)
                                            .height(2.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = null,
                                        tint = colorScheme.onPrimary,
                                        modifier = Modifier.size(8.dp)
                                    )
                                }
                            }
                        }
                    }
                ) {
                    CompactSettingsTextField(
                        syncKey = checklistId,
                        label = stringResource(R.string.settings_field_quick_input_placeholder),
                        value = displayConfig.quickInputPlaceholder,
                        placeholder = defaultQuickPlaceholder,
                        maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN,
                        onValueChange = { next ->
                            onUpdateDisplayConfig(displayConfig.copy(quickInputPlaceholder = next))
                        },
                        onTextInputFocusChanged = onTextInputFocusChanged,
                        fieldTestTag = "settings_input_quick_placeholder",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
