package com.example.totalcheck.ui.main.modal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.io.DocumentUriReader
import com.example.totalcheck.data.parser.ChecklistTextParser
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.ui.main.input.ClipboardHelper
import com.example.totalcheck.ui.main.tactile.TactileButton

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

    val clearFocusAndHideIme: () -> Unit = {
        onExpectImeChange(false)
        onPrimaryInputFocusedChange(false)
        onTitleInputFocusedChange(false)
        keyboardController?.hide()
        focusManager.clearFocus()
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
            val loaded = DocumentUriReader.readUtf8Document(context, uri)
            if (loaded != null) {
                isQuickImportMode = true
                clearFocusAndHideIme()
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
                clearFocusAndHideIme()
            }
        } else {
            clearFocusAndHideIme()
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
                        clearFocusAndHideIme()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))
        },
        footerContent = { onFocusIndexChanged ->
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
                CreateChecklistAiPromptHintCard(sessionKey = sessionKey)
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                CreateChecklistImportPreviewSection(
                    previewTitle = previewTitle,
                    detectedMode = parsedDraft.detectedMode,
                    previewItems = previewItems,
                    onTitleChange = { updatedTitle ->
                        hasEditedTitleManually = true
                        previewTitle = updatedTitle
                    },
                    onTitleInputFocusedChange = onTitleInputFocusedChange,
                    onExpectImeChange = onExpectImeChange,
                    onTitleDone = clearFocusAndHideIme,
                    onToggleItemChecked = { idx ->
                        previewItems = previewItems.toMutableList().also { list ->
                            list[idx] = list[idx].copy(isChecked = !list[idx].isChecked)
                        }
                    },
                    onRemoveItem = { idx ->
                        previewItems = previewItems.toMutableList().also { list ->
                            list.removeAt(idx)
                        }
                    }
                )
            }
        }
    }
}
