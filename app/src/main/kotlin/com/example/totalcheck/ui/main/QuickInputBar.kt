package com.example.totalcheck.ui.main

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * 原生剪貼簿讀寫工具：取代 Compose 已標記過時的 `LocalClipboardManager`，保持同步、零警告的純文字讀寫體驗。
 */
internal object ClipboardHelper {
    fun getText(context: Context): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return ""
        val clip = clipboard.primaryClip ?: return ""
        if (clip.itemCount <= 0) return ""
        return clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    fun setText(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("TotalCheck", text))
    }
}

private class QuickBarHeightHolder(var value: Float)

@Composable
internal fun QuickInputBarHost(
    activeChecklistId: Long?,
    customPlaceholder: String,
    inputTextState: MutableState<String>,
    onValueChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    onSaveCustomPlaceholder: (String) -> Unit,
    onClipboardEmpty: () -> Unit,
    imeInsets: WindowInsets,
    navBarInsets: WindowInsets,
    shouldFreezeImeProvider: () -> Boolean,
    hideProgressProvider: () -> Float,
    onBodyHeightChanged: (Float) -> Unit,
    onInputFocused: () -> Unit,
    inputFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    QuickInputBar(
        activeChecklistId = activeChecklistId,
        customPlaceholder = customPlaceholder,
        value = inputTextState.value,
        onValueChange = onValueChange,
        canSubmit = canSubmit,
        onSubmit = onSubmit,
        onSaveCustomPlaceholder = onSaveCustomPlaceholder,
        onClipboardEmpty = onClipboardEmpty,
        imeInsets = imeInsets,
        navBarInsets = navBarInsets,
        shouldFreezeImeProvider = shouldFreezeImeProvider,
        hideProgressProvider = hideProgressProvider,
        onBodyHeightChanged = onBodyHeightChanged,
        onInputFocused = onInputFocused,
        inputFocusRequester = inputFocusRequester,
        modifier = modifier
    )
}

@Composable
private fun QuickInputBar(
    activeChecklistId: Long?,
    customPlaceholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    onSaveCustomPlaceholder: (String) -> Unit,
    onClipboardEmpty: () -> Unit,
    imeInsets: WindowInsets,
    navBarInsets: WindowInsets,
    shouldFreezeImeProvider: () -> Boolean,
    hideProgressProvider: () -> Float,
    onBodyHeightChanged: (Float) -> Unit,
    onInputFocused: () -> Unit,
    inputFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val bodyHeightHolder = remember { QuickBarHeightHolder(0f) }

    var isEditingPlaceholder by remember { mutableStateOf(false) }
    var placeholderDraft by remember { mutableStateOf(TextFieldValue("")) }
    var isNormalFieldFocused by remember { mutableStateOf(false) }
    val placeholderFocusRequester = remember { FocusRequester() }

    val currentCustomPlaceholder by rememberUpdatedState(customPlaceholder)
    val currentCanSubmit by rememberUpdatedState(canSubmit)
    val currentActiveChecklistId by rememberUpdatedState(activeChecklistId)
    val currentIsEditingPlaceholder by rememberUpdatedState(isEditingPlaceholder)
    val currentIsNormalFieldFocused by rememberUpdatedState(isNormalFieldFocused)

    // 切換清單時立即退出原地提示文字編輯，避免草稿誤存至其他清單
    LaunchedEffect(activeChecklistId) {
        if (isEditingPlaceholder) {
            isEditingPlaceholder = false
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(isEditingPlaceholder) {
        if (isEditingPlaceholder) {
            onInputFocused()
            runCatching {
                placeholderFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    val enterPlaceholderEditMode = remember {
        {
            if (currentCanSubmit && currentActiveChecklistId != null && !currentIsEditingPlaceholder) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val initial = currentCustomPlaceholder
                placeholderDraft = TextFieldValue(
                    text = initial,
                    selection = TextRange(initial.length)
                )
                isEditingPlaceholder = true
            }
        }
    }

    val cancelPlaceholderEdit = {
        isEditingPlaceholder = false
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    val commitPlaceholderEdit = {
        val clean = ChecklistDisplayConfig.sanitizeField(
            raw = placeholderDraft.text,
            maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN
        )
        isEditingPlaceholder = false
        keyboardController?.hide()
        focusManager.clearFocus()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSaveCustomPlaceholder(clean)
    }

    BackHandler(enabled = isEditingPlaceholder) {
        cancelPlaceholderEdit()
    }

    val defaultPlaceholder = stringResource(R.string.quick_add_placeholder)
    val resolvedPlaceholder = customPlaceholder.trim().ifEmpty { defaultPlaceholder }
    val editPlaceholderA11yLabel = stringResource(R.string.cd_edit_quick_input_placeholder)
    val pasteExclusionWidthPx = with(density) { 52.dp.toPx() }

    // 將導覽列靜態底部留白維持於 Surface 內，並於 GPU graphicsLayer 階段讀取 IME 高度，確保 1:1 上移與返回下移歸位且 0 Layout Placement
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val imePx = if (shouldFreezeImeProvider()) {
                    0
                } else {
                    imeInsets.getBottom(density)
                }
                val navPx = navBarInsets.getBottom(density)
                val imeLiftPx = (imePx - navPx).coerceAtLeast(0).toFloat()
                val hideFraction = hideProgressProvider().coerceIn(0f, 1f)
                val hideDropPx = bodyHeightHolder.value * hideFraction +
                    if (hideFraction >= 0.99f) 2000f else 0f
                translationY = hideDropPx - imeLiftPx
                alpha = (1f - hideFraction * 1.4f).coerceIn(0f, 1f)
            },
        color = colorScheme.surfaceContainer,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged {
                        val h = it.height.toFloat()
                        bodyHeightHolder.value = h
                        onBodyHeightChanged(h)
                    }
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditingPlaceholder) {
                        OutlinedTextField(
                            value = placeholderDraft,
                            onValueChange = { next ->
                                val sanitized = ChecklistDisplayConfig.sanitizeSingleLineInput(
                                    raw = next.text,
                                    maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN
                                )
                                placeholderDraft = if (sanitized == next.text) {
                                    next
                                } else {
                                    next.copy(
                                        text = sanitized,
                                        selection = TextRange(
                                            next.selection.start.coerceAtMost(sanitized.length),
                                            next.selection.end.coerceAtMost(sanitized.length)
                                        )
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(placeholderFocusRequester)
                                .onFocusChanged { if (it.isFocused) onInputFocused() }
                                .testTag("quick_input_placeholder_edit_field"),
                            leadingIcon = {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.tertiaryContainer,
                                    modifier = Modifier.padding(start = 6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.quick_input_edit_placeholder_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            },
                            trailingIcon = if (placeholderDraft.text.isNotEmpty()) {
                                {
                                    TactileIconButton(
                                        onClick = { placeholderDraft = TextFieldValue("") },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("clear_quick_input_placeholder_button"),
                                        shape = CircleShape,
                                        contentColor = colorScheme.onSurfaceVariant
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_clear_text),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.quick_input_edit_placeholder_hint),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = colorScheme.surfaceContainerHigh,
                                focusedBorderColor = colorScheme.tertiary,
                                unfocusedBorderColor = colorScheme.tertiary.copy(alpha = 0.72f)
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitPlaceholderEdit() })
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TactileIconButton(
                            onClick = commitPlaceholderEdit,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("save_quick_input_placeholder_button"),
                            containerColor = colorScheme.tertiary,
                            contentColor = colorScheme.onTertiary
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = stringResource(R.string.cd_save_quick_input_placeholder),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        TactileIconButton(
                            onClick = cancelPlaceholderEdit,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("cancel_quick_input_placeholder_button"),
                            containerColor = colorScheme.surfaceContainerHighest,
                            contentColor = colorScheme.onSurfaceVariant
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_cancel_quick_input_placeholder),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    if (canSubmit && activeChecklistId != null) {
                                        customActions = listOf(
                                            CustomAccessibilityAction(editPlaceholderA11yLabel) {
                                                enterPlaceholderEditMode()
                                                true
                                            }
                                        )
                                    }
                                }
                                .pointerInput(Unit) {
                                    val touchSlop = viewConfig.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial
                                        )
                                        if (
                                            !currentCanSubmit ||
                                            currentActiveChecklistId == null ||
                                            currentIsEditingPlaceholder ||
                                            currentIsNormalFieldFocused ||
                                            down.position.x >= size.width - pasteExclusionWidthPx
                                        ) {
                                            return@awaitEachGesture
                                        }
                                        var triggered = false
                                        var cancelled = false
                                        val holdJob = scope.launch {
                                            delay(420L)
                                            if (
                                                !cancelled &&
                                                currentCanSubmit &&
                                                currentActiveChecklistId != null &&
                                                !currentIsEditingPlaceholder &&
                                                !currentIsNormalFieldFocused
                                            ) {
                                                triggered = true
                                                enterPlaceholderEditMode()
                                            }
                                        }
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null) {
                                                    cancelled = true
                                                    break
                                                }
                                                if (triggered) {
                                                    change.consume()
                                                    if (!change.pressed) break
                                                    continue
                                                }
                                                if (!change.pressed) {
                                                    cancelled = true
                                                    break
                                                }
                                                val dist = hypot(
                                                    change.position.x - down.position.x,
                                                    change.position.y - down.position.y
                                                )
                                                if (dist > touchSlop) {
                                                    cancelled = true
                                                    break
                                                }
                                            }
                                        } finally {
                                            holdJob.cancel()
                                        }
                                    }
                                }
                        ) {
                            OutlinedTextField(
                                value = value,
                                onValueChange = onValueChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(inputFocusRequester)
                                    .onFocusChanged { focusState ->
                                        isNormalFieldFocused = focusState.isFocused
                                        if (focusState.isFocused) onInputFocused()
                                    }
                                    .testTag("quick_input_text_field"),
                                placeholder = {
                                    Text(
                                        text = resolvedPlaceholder,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingIcon = {
                                    TactileIconButton(
                                        onClick = {
                                            if (!canSubmit) return@TactileIconButton
                                            val rawText = ClipboardHelper.getText(context)
                                            val singleLine = rawText
                                                .replace(Regex("""[\r\n\t]+"""), " ")
                                                .replace(Regex(""" {2,}"""), " ")
                                                .trim()
                                            if (singleLine.isEmpty()) {
                                                onClipboardEmpty()
                                            } else {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onValueChange(singleLine)
                                            }
                                        },
                                        enabled = canSubmit,
                                        modifier = Modifier
                                            .padding(end = 4.dp)
                                            .size(36.dp)
                                            .testTag("quick_input_paste_button"),
                                        shape = CircleShape,
                                        contentColor = colorScheme.onSurfaceVariant
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = stringResource(R.string.cd_paste_to_input),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = colorScheme.surfaceContainerHigh,
                                    unfocusedContainerColor = colorScheme.surfaceContainerHigh,
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = colorScheme.outlineVariant
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    if (canSubmit) onSubmit()
                                })
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        TactileIconButton(
                            onClick = onSubmit,
                            enabled = canSubmit && value.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("quick_input_submit_button"),
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary,
                            disabledContainerColor = colorScheme.onSurface.copy(alpha = 0.12f),
                            disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.cd_add_item)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.windowInsetsBottomHeight(navBarInsets))
        }
    }
}
