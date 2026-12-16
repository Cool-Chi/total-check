package com.example.totalcheck.ui.main.list

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * 項目卡片行內編輯輸入框與 UI-32 項目編輯工具列組裝。
 */
@Composable
internal fun RowScope.CapsuleItemInlineEditor(
    itemId: Long,
    initialLabel: String,
    fallbackLabel: String,
    onEditDraftChanged: ((String) -> Unit)?,
    onOptimisticLabelSet: (String) -> Unit,
    onConfirmEdit: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onArchive: () -> Unit,
    onMigrate: (String) -> Unit,
    onChildButtonPressedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val keyboardController = LocalSoftwareKeyboardController.current
    var editValue by remember(itemId) {
        mutableStateOf(
            TextFieldValue(
                text = initialLabel,
                selection = TextRange(initialLabel.length)
            )
        )
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(itemId) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BasicTextField(
        value = editValue,
        onValueChange = {
            editValue = it
            onEditDraftChanged?.invoke(it.text)
        },
        modifier = Modifier
            .weight(1f)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.Escape
                ) {
                    keyboardController?.hide()
                    val trimmed = editValue.text.trim()
                    if (trimmed.isNotEmpty()) {
                        onOptimisticLabelSet(trimmed)
                        onConfirmEdit(trimmed)
                    } else {
                        onCancelEdit()
                    }
                    true
                } else {
                    false
                }
            }
            .padding(vertical = 4.dp),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface
        ),
        cursorBrush = SolidColor(colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = {
                keyboardController?.hide()
                val trimmed = editValue.text.trim()
                if (trimmed.isNotEmpty()) {
                    onOptimisticLabelSet(trimmed)
                    onConfirmEdit(trimmed)
                } else {
                    onCancelEdit()
                }
            }
        )
    )
    Spacer(modifier = Modifier.width(6.dp))
    CapsuleItemEditActionToolbar(
        itemId = itemId,
        isConfirmEnabled = editValue.text.isNotBlank(),
        onPressChanged = onChildButtonPressedChange,
        onArchive = onArchive,
        onMigrate = {
            val draftLabel = editValue.text.trim().ifEmpty { fallbackLabel }
            onMigrate(draftLabel)
        },
        onConfirm = {
            val trimmed = editValue.text.trim()
            if (trimmed.isNotEmpty()) {
                onOptimisticLabelSet(trimmed)
                onConfirmEdit(trimmed)
            }
        },
        onCancel = onCancelEdit
    )
}
