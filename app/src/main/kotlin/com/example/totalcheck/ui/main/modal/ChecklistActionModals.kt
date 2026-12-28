package com.example.totalcheck.ui.main.modal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.ui.main.reminder.ReminderLiveEmojiPickerSection
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * UI-40 清單改名彈窗內容。
 */
@Composable
internal fun RenameChecklistModalBody(
    checklist: ChecklistEntity,
    sessionKey: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onExpectImeChange: (Boolean) -> Unit,
    onPrimaryInputFocusedChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onConfirmRename: (ChecklistEntity, String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var nameInput by remember(sessionKey) {
        mutableStateOf(
            TextFieldValue(
                text = checklist.name,
                selection = TextRange(checklist.name.length)
            )
        )
    }
    val confirmEnabled = nameInput.text.isNotBlank()
    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = true,
        confirmEnabled = confirmEnabled,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest
    ) { onFocusIndexChanged ->
        Text(
            text = stringResource(R.string.dialog_rename_checklist_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(primaryFocus)
                .onFocusChanged {
                    val focused = it.hasFocus || it.isFocused
                    onPrimaryInputFocusedChange(focused)
                    if (focused) {
                        onFocusIndexChanged(0)
                        onExpectImeChange(true)
                    }
                },
            label = { Text(stringResource(R.string.dialog_checklist_name_label)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (isOpen && nameInput.text.isNotBlank()) {
                        onConfirmRename(checklist, nameInput.text)
                    }
                }
            )
        )
        Spacer(modifier = Modifier.height(24.dp))
        ModalActionRow(
            cancelFocus = cancelFocus,
            confirmFocus = confirmFocus,
            confirmLabel = stringResource(R.string.action_save),
            confirmEnabled = confirmEnabled,
            isDestructive = false,
            onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(1 + btnIdx) },
            onCancel = { if (isOpen) onRequestClose(true) },
            onConfirm = { if (isOpen) onConfirmRename(checklist, nameInput.text) }
        )
    }
}

/**
 * UI-41 清單刪除彈窗內容。
 */
@Composable
internal fun DeleteChecklistConfirmModalBody(
    checklist: ChecklistEntity,
    itemCount: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onConfirmDelete: (ChecklistEntity) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest
    ) { onFocusIndexChanged ->
        Text(
            text = stringResource(R.string.dialog_delete_checklist_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (itemCount > 0) {
                stringResource(
                    R.string.dialog_delete_checklist_message,
                    checklist.name,
                    itemCount
                )
            } else {
                stringResource(
                    R.string.dialog_delete_checklist_empty_message,
                    checklist.name
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(24.dp))
        ModalActionRow(
            cancelFocus = cancelFocus,
            confirmFocus = confirmFocus,
            confirmLabel = stringResource(R.string.action_delete),
            confirmEnabled = true,
            isDestructive = true,
            onFocusIndexChanged = onFocusIndexChanged,
            onCancel = { if (isOpen) onRequestClose(true) },
            onConfirm = { if (isOpen) onConfirmDelete(checklist) }
        )
    }
}

/**
 * UI-47b 項目遷移彈窗內容。
 */
@Composable
internal fun MigrateItemModalBody(
    modalContent: ChecklistModalContent.MigrateItem,
    isOpen: Boolean,
    allChecklists: List<ChecklistEntity>,
    itemsByChecklist: Map<Long, List<CheckItemEntity>>,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onConfirmMigrateItem: (item: CheckItemEntity, targetChecklistId: Long, updatedLabel: String) -> Unit,
    onSwitchToCreateChecklist: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetItem = modalContent.item
    val pendingLabel = modalContent.pendingLabel.trim().ifEmpty { targetItem.label }
    val sourceChecklistId = modalContent.sourceChecklistId
    val otherChecklists = remember(allChecklists, sourceChecklistId) {
        allChecklists.filter { it.id != sourceChecklistId }
    }
    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = otherChecklists.isEmpty(),
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = stringResource(R.string.dialog_migrate_item_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.primaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = pendingLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            if (otherChecklists.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.dialog_migrate_item_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileButton(
                    onClick = { if (isOpen) onRequestClose(true) },
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                        .testTag("migrate_modal_close_button")
                ) {
                    Text(stringResource(R.string.action_close))
                }
                if (otherChecklists.isEmpty()) {
                    TactileButton(
                        onClick = {
                            if (isOpen) {
                                onSwitchToCreateChecklist()
                            }
                        },
                        shape = RoundedCornerShape(50),
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                        modifier = Modifier
                            .focusRequester(confirmFocus)
                            .onFocusChanged { if (it.isFocused) onFocusIndexChanged(1) }
                            .testTag("migrate_modal_create_checklist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_create_new_checklist))
                    }
                }
            }
        }
    ) { _ ->
        if (otherChecklists.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("migrate_modal_empty_state")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.secondaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = null,
                                tint = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.dialog_migrate_item_empty_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.dialog_migrate_item_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                otherChecklists.forEach { targetChecklist ->
                    val count = itemsByChecklist[targetChecklist.id]?.size ?: 0
                    MigrateTargetChecklistRow(
                        name = targetChecklist.name,
                        itemCount = count,
                        testTag = "migrate_target_checklist_${targetChecklist.id}",
                        onClick = {
                            if (isOpen) {
                                onConfirmMigrateItem(
                                    targetItem,
                                    targetChecklist.id,
                                    pendingLabel
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MigrateTargetChecklistRow(
    name: String,
    itemCount: Int,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.Button,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Checklist,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = stringResource(R.string.migrate_item_target_count, itemCount),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * UI-22d 清單即時動態 Emoji 圖示輕量選擇彈窗:
 * 複用 [ReminderLiveEmojiPickerSection] 單排高頻捷徑與自訂單一 Emoji 輸入框,
 * 確認後即時寫入清單偏好並同步重繪進行中之清單即時動態通知.
 */
@Composable
internal fun ChecklistLiveEmojiPickerModalBody(
    modalContent: ChecklistModalContent.SelectChecklistLiveEmoji,
    sessionKey: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onExpectImeChange: (Boolean) -> Unit,
    onPrimaryInputFocusedChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onSaveChecklistLiveEmoji: (checklistId: Long, emoji: String?) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedEmoji by remember(sessionKey) {
        mutableStateOf(EmojiIconRenderer.sanitizeSingleEmoji(modalContent.currentEmoji))
    }

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = stringResource(R.string.dialog_checklist_live_emoji_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.primaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = modalContent.checklistName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(18.dp))
            ModalActionRow(
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                confirmLabel = stringResource(R.string.action_save),
                confirmEnabled = true,
                isDestructive = false,
                onFocusIndexChanged = onFocusIndexChanged,
                onCancel = { if (isOpen) onRequestClose(true) },
                onConfirm = {
                    if (isOpen) {
                        onSaveChecklistLiveEmoji(modalContent.checklistId, selectedEmoji)
                    }
                }
            )
        }
    ) { _ ->
        ReminderLiveEmojiPickerSection(
            selectedEmoji = selectedEmoji,
            onSelectEmoji = { selectedEmoji = it },
            onInputFocusChanged = { focused ->
                onPrimaryInputFocusedChange(focused)
                onExpectImeChange(focused)
            },
        )
    }
}
