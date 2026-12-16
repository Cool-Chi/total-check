package com.example.totalcheck.ui.main.modal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.parser.ImportFormatMode
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.ui.main.input.ClipboardHelper
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import kotlinx.coroutines.delay

@Composable
internal fun CreateChecklistAiPromptHintCard(
    sessionKey: Int,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val aiPromptText = stringResource(R.string.import_ai_prompt_text)
    var promptCopied by remember(sessionKey) { mutableStateOf(false) }

    LaunchedEffect(promptCopied) {
        if (promptCopied) {
            delay(1500L)
            promptCopied = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.import_ai_prompt_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = aiPromptText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            TactileIconButton(
                onClick = {
                    ClipboardHelper.setText(context, aiPromptText)
                    promptCopied = true
                },
                modifier = Modifier.size(34.dp),
                shape = CircleShape,
                containerColor = if (promptCopied) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHighest
                },
                contentColor = if (promptCopied) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                }
            ) {
                Icon(
                    imageVector = if (promptCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(
                        if (promptCopied) R.string.import_ai_prompt_copied else R.string.cd_copy_ai_prompt
                    ),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun CreateChecklistImportPreviewSection(
    previewTitle: String,
    detectedMode: ImportFormatMode,
    previewItems: List<ParsedItemDraft>,
    onTitleChange: (String) -> Unit,
    onTitleInputFocusedChange: (Boolean) -> Unit,
    onExpectImeChange: (Boolean) -> Unit,
    onTitleDone: () -> Unit,
    onToggleItemChecked: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

    OutlinedTextField(
        value = previewTitle,
        onValueChange = onTitleChange,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                val focused = it.hasFocus || it.isFocused
                onTitleInputFocusedChange(focused)
                if (focused) {
                    onExpectImeChange(true)
                }
            },
        label = { Text(stringResource(R.string.dialog_checklist_name_label)) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onTitleDone() })
    )

    Spacer(modifier = Modifier.height(8.dp))

    val statsText = when {
        previewItems.isEmpty() || detectedMode == ImportFormatMode.EMPTY ->
            stringResource(R.string.import_preview_empty_hint)
        detectedMode == ImportFormatMode.SINGLE_LINE ->
            stringResource(R.string.import_preview_stats_single_line, previewItems.size)
        else ->
            stringResource(R.string.import_preview_stats_multiline, previewItems.size)
    }
    val statsContainer = if (previewItems.isNotEmpty()) {
        colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        colorScheme.errorContainer.copy(alpha = 0.65f)
    }
    val statsColor = if (previewItems.isNotEmpty()) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onErrorContainer
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = statsContainer
    ) {
        Text(
            text = statsText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = statsColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }

    if (previewItems.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 188.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            previewItems.forEachIndexed { idx, draft ->
                PreviewDraftCapsuleRow(
                    draft = draft,
                    onToggleChecked = { onToggleItemChecked(idx) },
                    onRemove = { onRemoveItem(idx) }
                )
            }
        }
    }
}

@Composable
internal fun PreviewDraftCapsuleRow(
    draft: ParsedItemDraft,
    onToggleChecked: () -> Unit,
    onRemove: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (draft.isChecked) {
        colorScheme.surfaceContainerLow
    } else {
        colorScheme.surfaceContainer
    }
    val borderColor = if (draft.isChecked) {
        colorScheme.outlineVariant.copy(alpha = 0.45f)
    } else {
        colorScheme.tertiary.copy(alpha = 0.5f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.Checkbox,
                onClick = onToggleChecked
            ),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (draft.isChecked) {
                    colorScheme.surfaceContainerHighest
                } else {
                    colorScheme.tertiaryContainer
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (draft.isChecked) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = stringResource(R.string.status_checked),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.status_unchecked),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = draft.label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (draft.isChecked) {
                    colorScheme.onSurface.copy(alpha = 0.5f)
                } else {
                    colorScheme.onSurface
                },
                textDecoration = if (draft.isChecked) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TactileIconButton(
                onClick = onRemove,
                modifier = Modifier.size(28.dp),
                shape = CircleShape,
                contentColor = colorScheme.onSurfaceVariant
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_remove_preview_item, draft.label),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
