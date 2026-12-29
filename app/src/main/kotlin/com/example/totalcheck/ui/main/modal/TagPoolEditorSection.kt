package com.example.totalcheck.ui.main.modal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * 共用標籤池編輯區塊（新增標籤輸入列 + 固定 6 格非滑動液態圖示選擇列 + 標籤晶片池）：
 * - `compact = true`：適用於資訊卡設定面板內固定高度之精簡卡片（晶片池具獨立垂直捲動容器）。
 * - `compact = false`：適用於全域設定面板之標準寬幅卡片。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TagPoolEditorSection(
    scope: TagScope,
    compact: Boolean,
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit,
    editingTag: TagDefinition? = null,
    onSelectTagToEdit: (TagDefinition) -> Unit = {},
    onCancelEditTag: () -> Unit = {},
    onUpdateTag: (originalTag: TagDefinition, cleanName: String, iconKey: String) -> Unit = { _, _, _ -> },
    onTextInputFocusChanged: (Boolean) -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val sanitizedName = TagCatalog.sanitizeTagName(newTagName)
    val isEditing = editingTag != null
    val isDuplicateInEdit = editingTag != null &&
        sanitizedName.isNotEmpty() &&
        sanitizedName != editingTag.name &&
        tags.any { it.name == sanitizedName }
    val canSubmit = sanitizedName.isNotEmpty() && !isDuplicateInEdit
    val scopeKey = scope.name.lowercase()
    var isTagInputFocused by remember { mutableStateOf(false) }
    val currentOnTextInputFocusChanged by rememberUpdatedState(onTextInputFocusChanged)
    DisposableEffect(Unit) {
        onDispose {
            if (isTagInputFocused) {
                isTagInputFocused = false
                currentOnTextInputFocusChanged(false)
            }
        }
    }

    val submit: () -> Unit = {
        if (canSubmit) {
            val activeEdit = editingTag
            if (activeEdit != null) {
                onUpdateTag(activeEdit, sanitizedName, selectedIconKey)
            } else {
                onCreateTag(sanitizedName, selectedIconKey)
            }
        }
    }

    val inputHeight = if (compact) 32.dp else 38.dp
    val inputCorner = if (compact) 12.dp else 14.dp
    val inputHorizontalPad = if (compact) 10.dp else 12.dp
    val rowSpacing = if (compact) 6.dp else 8.dp
    val inputTestTag = if (compact) {
        "settings_new_tag_name_input_$scopeKey"
    } else {
        "global_settings_new_tag_input"
    }
    val submitButtonTestTag = if (compact) {
        if (isEditing) "settings_save_tag_button_$scopeKey" else "settings_create_tag_button_$scopeKey"
    } else {
        if (isEditing) "global_settings_save_tag_button" else "global_settings_create_tag_button"
    }
    val cancelButtonTestTag = if (compact) {
        "settings_cancel_edit_tag_button_$scopeKey"
    } else {
        "global_settings_cancel_edit_tag_button"
    }
    val placeholderRes = if (scope == TagScope.GLOBAL) {
        R.string.item_tags_new_global_placeholder
    } else {
        R.string.item_tags_new_checklist_placeholder
    }
    val emptyHintRes = if (scope == TagScope.GLOBAL) {
        R.string.settings_global_tags_empty_hint
    } else {
        R.string.settings_checklist_tags_empty_hint
    }

    val inputBorderColor = when {
        isDuplicateInEdit -> colorScheme.error
        isEditing -> colorScheme.primary.copy(alpha = 0.78f)
        else -> colorScheme.outlineVariant
    }

    // 標籤輸入列（新增模式：輸入框 + 建立鈕；編輯模式：輸入框 + 儲存鈕 + 取消鈕）
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(rowSpacing)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(inputHeight),
            shape = RoundedCornerShape(inputCorner),
            color = colorScheme.surfaceContainerHighest,
            border = BorderStroke(if (isEditing || isDuplicateInEdit) 1.25.dp else 1.dp, inputBorderColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = inputHorizontalPad),
                contentAlignment = Alignment.CenterStart
            ) {
                if (newTagName.isEmpty()) {
                    Text(
                        text = stringResource(placeholderRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = newTagName,
                    onValueChange = onNewTagNameChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            val nextFocused = focusState.isFocused
                            if (isTagInputFocused != nextFocused) {
                                isTagInputFocused = nextFocused
                                currentOnTextInputFocusChanged(nextFocused)
                            }
                        }
                        .testTag(inputTestTag)
                )
            }
        }

        TactileButton(
            onClick = submit,
            enabled = canSubmit,
            shape = RoundedCornerShape(inputCorner),
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
            contentPadding = PaddingValues(horizontal = if (compact) 8.dp else 11.dp, vertical = 0.dp),
            modifier = Modifier
                .height(inputHeight)
                .testTag(submitButtonTestTag)
        ) {
            Icon(
                imageVector = if (isEditing) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 14.dp else 16.dp)
            )
            Spacer(modifier = Modifier.width(if (compact) 2.dp else 3.dp))
            Text(
                text = stringResource(if (isEditing) R.string.action_save else R.string.action_create),
                style = if (compact) {
                    MaterialTheme.typography.labelSmall
                } else {
                    MaterialTheme.typography.labelMedium
                },
                fontWeight = FontWeight.Bold
            )
        }

        if (isEditing) {
            TactileIconButton(
                onClick = onCancelEditTag,
                shape = RoundedCornerShape(inputCorner),
                containerColor = colorScheme.surfaceContainerHighest,
                contentColor = colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .size(inputHeight)
                    .testTag(cancelButtonTestTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_cancel_edit_tag),
                    modifier = Modifier.size(if (compact) 14.dp else 16.dp)
                )
            }
        }
    }

    if (isDuplicateInEdit) {
        Text(
            text = stringResource(R.string.tag_edit_duplicate_name_error),
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .testTag("tag_edit_duplicate_error_$scopeKey")
        )
    }

    // 固定 6 格非滑動液態圖示選擇列 (5 個標籤常用圖示 + 第 6 格「⋯」4x5 語意分組浮窗)
    AppIconPickerRow(
        mode = AppIconPickerMode.PURE_ICONS,
        frequentKeys = AppIconCatalog.TAG_FREQUENT_KEYS,
        outlined = scope == TagScope.CHECKLIST,
        selectedTagIconKey = selectedIconKey,
        onSelectIconKey = onSelectIconKey,
        testTagPrefix = "settings_tag_icon_$scopeKey",
        modifier = Modifier.fillMaxWidth(),
    )

    // 標籤晶片池
    if (compact) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (tags.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(emptyHintRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    TagPoolChipFlowGrid(
                        tags = tags,
                        compact = true,
                        editingTag = editingTag,
                        onSelectTagToEdit = onSelectTagToEdit,
                        onDeleteTag = onDeleteTag
                    )
                }
            }
        }
    } else {
        if (tags.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(emptyHintRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                )
            }
        } else {
            TagPoolChipFlowGrid(
                tags = tags,
                compact = false,
                editingTag = editingTag,
                onSelectTagToEdit = onSelectTagToEdit,
                onDeleteTag = onDeleteTag
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagPoolChipFlowGrid(
    tags: List<TagDefinition>,
    compact: Boolean,
    editingTag: TagDefinition?,
    onSelectTagToEdit: (TagDefinition) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val spacing = if (compact) 6.dp else 8.dp
    val pillShape = RoundedCornerShape(50)

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        tags.forEach { tagDef ->
            val isSelectedForEdit = editingTag != null &&
                editingTag.scope == tagDef.scope &&
                editingTag.name == tagDef.name
            val chipTestTag = if (compact) {
                "settings_pool_tag_${tagDef.storageToken}"
            } else {
                "global_settings_tag_chip_${tagDef.storageToken}"
            }
            val deleteTestTag = if (compact) {
                "delete_pool_tag_${tagDef.storageToken}"
            } else {
                "global_settings_delete_tag_${tagDef.storageToken}"
            }
            val editChipDesc = stringResource(R.string.cd_edit_tag_in_pool, tagDef.name)

            Surface(
                shape = pillShape,
                color = if (isSelectedForEdit) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHighest
                },
                border = BorderStroke(
                    width = if (isSelectedForEdit) 1.5.dp else 1.dp,
                    color = if (isSelectedForEdit) {
                        colorScheme.primary
                    } else {
                        colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier.testTag(chipTestTag)
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 2.dp,
                        end = if (compact) 4.dp else 5.dp,
                        top = if (compact) 2.dp else 3.dp,
                        bottom = if (compact) 2.dp else 3.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .slideOutCancelClickable(
                                shape = pillShape,
                                role = Role.Button,
                                clickHaptic = TactileClickFeedback.LightClick,
                                onClick = { onSelectTagToEdit(tagDef) }
                            )
                            .clip(pillShape)
                            .semantics {
                                selected = isSelectedForEdit
                                contentDescription = editChipDesc
                            }
                            .padding(
                                start = if (compact) 6.dp else 8.dp,
                                end = if (compact) 4.dp else 6.dp,
                                top = if (compact) 1.dp else 2.dp,
                                bottom = if (compact) 1.dp else 2.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(
                                TagIconCatalog.resolveTagIconRes(
                                    iconKey = tagDef.iconKey,
                                    scope = tagDef.scope
                                )
                            ),
                            contentDescription = null,
                            tint = if (isSelectedForEdit) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.primary
                            },
                            modifier = Modifier.size(if (compact) 13.dp else 15.dp)
                        )
                        Spacer(modifier = Modifier.width(if (compact) 4.dp else 5.dp))
                        Text(
                            text = tagDef.name,
                            style = if (compact) {
                                MaterialTheme.typography.labelSmall
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectedForEdit) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.onSurface
                            },
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.width(if (compact) 2.dp else 3.dp))
                    TactileIconButton(
                        onClick = { onDeleteTag(tagDef) },
                        clickHaptic = TactileClickFeedback.DestructiveConfirm,
                        modifier = Modifier
                            .size(if (compact) 20.dp else 22.dp)
                            .testTag(deleteTestTag),
                        shape = CircleShape,
                        containerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
                        contentColor = colorScheme.onErrorContainer
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                R.string.cd_delete_tag_from_pool,
                                tagDef.name
                            ),
                            modifier = Modifier.size(if (compact) 11.dp else 12.dp)
                        )
                    }
                }
            }
        }
    }
}
