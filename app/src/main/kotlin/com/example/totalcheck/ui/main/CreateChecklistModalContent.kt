package com.example.totalcheck.ui.main

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.parser.DocumentUriReader
import com.example.totalcheck.data.parser.ImportFormatMode
import com.example.totalcheck.data.parser.ParsedItemDraft
import kotlinx.coroutines.delay

/**
 * UI-39 新增清單彈窗內容（空白建立／文字與檔案匯入雙模式）。
 */
@Composable
internal fun CreateChecklistModalBody(
    sessionKey: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    isImeVisibleProvider: () -> Boolean,
    onExpectImeChange: (Boolean) -> Unit,
    onPrimaryInputFocusedChange: (Boolean) -> Unit,
    onTitleInputFocusedChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onConfirmCreate: (String) -> Unit,
    onConfirmImport: (title: String, items: List<ParsedItemDraft>) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val defaultImportTitle = stringResource(R.string.import_default_checklist_title)
    var isQuickImportMode by remember(sessionKey) { mutableStateOf(false) }
    var name by remember(sessionKey) { mutableStateOf("") }
    var rawImportText by remember(sessionKey) { mutableStateOf("") }
    var fileFallbackTitle by remember(sessionKey) { mutableStateOf<String?>(null) }
    var previewTitle by remember(sessionKey) { mutableStateOf("") }
    var hasEditedTitleManually by remember(sessionKey) { mutableStateOf(false) }
    var previewItems by remember(sessionKey) { mutableStateOf<List<ParsedItemDraft>>(emptyList()) }

    val parsedDraft = remember(rawImportText) {
        ChecklistTextParser.parse(rawImportText)
    }

    val applyImportSource: (newText: String, fallbackDocTitle: String?) -> Unit = { newText, fallbackDocTitle ->
        rawImportText = newText
        fileFallbackTitle = fallbackDocTitle
        val parsed = ChecklistTextParser.parse(newText)
        previewItems = parsed.items
        if (!hasEditedTitleManually || previewTitle.isBlank()) {
            previewTitle = parsed.title.ifBlank {
                fallbackDocTitle?.takeIf { it.isNotBlank() } ?: defaultImportTitle
            }
        }
    }

    LaunchedEffect(rawImportText.isBlank()) {
        if (rawImportText.isBlank()) {
            onTitleInputFocusedChange(false)
        }
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val loaded = readImportDocumentFromUri(context, uri)
            if (loaded != null) {
                isQuickImportMode = true
                onExpectImeChange(false)
                onPrimaryInputFocusedChange(false)
                onTitleInputFocusedChange(false)
                keyboardController?.hide()
                focusManager.clearFocus()
                hasEditedTitleManually = false
                applyImportSource(loaded.content, loaded.titleFallback)
            }
        }
    }

    val switchToQuickImportWithClipboard: (hideImeWhenClipboardHasText: Boolean) -> Unit = { hideOnHit ->
        isQuickImportMode = true
        val clipText = ClipboardHelper.getText(context)
        if (clipText.isNotBlank()) {
            hasEditedTitleManually = false
            applyImportSource(clipText, fileFallbackTitle)
            if (hideOnHit) {
                onExpectImeChange(false)
                onPrimaryInputFocusedChange(false)
                onTitleInputFocusedChange(false)
                keyboardController?.hide()
                focusManager.clearFocus()
            }
        } else {
            onExpectImeChange(false)
            onPrimaryInputFocusedChange(false)
            onTitleInputFocusedChange(false)
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    val confirmEnabled = if (isQuickImportMode) {
        previewItems.isNotEmpty() && previewTitle.isNotBlank()
    } else {
        name.isNotBlank()
    }

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = true,
        confirmEnabled = confirmEnabled,
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = stringResource(R.string.dialog_create_checklist_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Liquid Tab Indicator: 空白清單 vs 快速匯入
            LiquidTabBar(
                labels = listOf(
                    stringResource(R.string.modal_tab_blank_list),
                    stringResource(R.string.modal_tab_quick_import)
                ),
                selectedIndex = if (isQuickImportMode) 1 else 0,
                onSelect = { index ->
                    if (index == 0) {
                        isQuickImportMode = false
                        onPrimaryInputFocusedChange(false)
                        onTitleInputFocusedChange(false)
                        onExpectImeChange(isImeVisibleProvider())
                    } else {
                        isQuickImportMode = true
                        onExpectImeChange(false)
                        onPrimaryInputFocusedChange(false)
                        onTitleInputFocusedChange(false)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
        },
        footerContent = { onFocusIndexChanged ->
            // 共用固定底部操作列（兩頁位置與間距完全統一，且永遠停駐於鍵盤正上方不被遮擋）
            Spacer(modifier = Modifier.height(14.dp))
            ModalActionRow(
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                confirmLabel = if (isQuickImportMode) {
                    stringResource(R.string.action_import_create_count, previewItems.size)
                } else {
                    stringResource(R.string.action_create)
                },
                confirmEnabled = confirmEnabled,
                isDestructive = false,
                onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(1 + btnIdx) },
                onCancel = { if (isOpen) onRequestClose(true) },
                onConfirm = {
                    if (isQuickImportMode) {
                        if (isOpen && previewItems.isNotEmpty() && previewTitle.isNotBlank()) {
                            onConfirmImport(previewTitle.trim(), previewItems)
                        }
                    } else {
                        if (isOpen) onConfirmCreate(name)
                    }
                }
            )
        }
    ) { onFocusIndexChanged ->
        val auxButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)

        if (!isQuickImportMode) {
            // 第一層：主輸入框優先
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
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
                placeholder = {
                    Text(stringResource(R.string.dialog_create_checklist_placeholder))
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (isOpen && name.isNotBlank()) onConfirmCreate(name)
                    }
                )
            )
            Spacer(modifier = Modifier.height(10.dp))

            // 第二層：統一膠囊輔助按鈕列
            TactileButton(
                onClick = { switchToQuickImportWithClipboard(true) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(50),
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                contentPadding = auxButtonPadding
            ) {
                Text(
                    text = stringResource(R.string.action_import_from_clipboard_shortcut),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            // 第一層：主輸入框優先（單行起始高度與空白清單一致，可自動延展至 4 行）
            OutlinedTextField(
                value = rawImportText,
                onValueChange = { newText ->
                    applyImportSource(newText, fileFallbackTitle)
                },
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
                placeholder = {
                    Text(text = stringResource(R.string.import_raw_text_placeholder))
                },
                minLines = 1,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))

            // 第二層：統一膠囊輔助按鈕列（貼上剪貼簿 + 選擇文檔）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TactileButton(
                    onClick = { switchToQuickImportWithClipboard(true) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                    contentPadding = auxButtonPadding
                ) {
                    Text(
                        text = stringResource(R.string.action_paste_clipboard),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TactileButton(
                    onClick = {
                        documentLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer,
                    contentPadding = auxButtonPadding
                ) {
                    Text(
                        text = stringResource(R.string.action_select_document),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (rawImportText.isBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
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

            if (rawImportText.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = previewTitle,
                    onValueChange = { updatedTitle ->
                        hasEditedTitleManually = true
                        previewTitle = updatedTitle
                    },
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
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onExpectImeChange(false)
                            onPrimaryInputFocusedChange(false)
                            onTitleInputFocusedChange(false)
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                val statsText = when {
                    previewItems.isEmpty() || parsedDraft.detectedMode == ImportFormatMode.EMPTY ->
                        stringResource(R.string.import_preview_empty_hint)
                    parsedDraft.detectedMode == ImportFormatMode.SINGLE_LINE ->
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
                                onToggleChecked = {
                                    previewItems = previewItems.toMutableList().also { list ->
                                        list[idx] = list[idx].copy(isChecked = !list[idx].isChecked)
                                    }
                                },
                                onRemove = {
                                    previewItems = previewItems.toMutableList().also { list ->
                                        list.removeAt(idx)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewDraftCapsuleRow(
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

private data class LoadedDocument(
    val titleFallback: String?,
    val content: String
)

private fun readImportDocumentFromUri(context: Context, uri: Uri): LoadedDocument? {
    val loaded = DocumentUriReader.readUtf8Document(context, uri)
        ?: return null
    return LoadedDocument(
        titleFallback = loaded.titleFallback,
        content = loaded.content
    )
}
