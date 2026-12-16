package com.example.totalcheck.ui.main.input

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.speech.EngineSupportSnapshot
import com.example.totalcheck.ui.main.speech.OfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.SpeechDiagnosticError
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

private class QuickBarHeightHolder(var value: Float)

private const val PLACEHOLDER_LONG_PRESS_TIMEOUT_MS = 380L
private val NEWLINE_TAB_REGEX = Regex("""[\r\n\t]+""")
private val MULTI_SPACE_REGEX = Regex(""" {2,}""")

/**
 * 未聚焦態專用的空實作 TextToolbar：
 * 作為手勢消費閘門之外的第二道防線，確保焦點切換邊界幀中系統文字工具選單絕不會於未聚焦態誤彈出。
 */
private object NoOpTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) = Unit

    override fun hide() = Unit
}

@Composable
internal fun QuickInputBarHost(
    activeChecklistId: Long?,
    activeChecklistIndex: Int = -1,
    customPlaceholder: String,
    inputTextState: MutableState<String>,
    onValueChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    onSaveCustomPlaceholder: (String) -> Unit,
    onClipboardEmpty: () -> Unit,
    appLanguage: AppLanguage,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    voiceInputSettings: VoiceInputSettings,
    speechSupportByKey: ImmutableMap<String, EngineSupportSnapshot> = ImmutableMap(emptyMap()),
    isVoiceInputBlocked: Boolean,
    onVoiceMessage: (Int) -> Unit,
    onSpeechDiagnosticError: (SpeechDiagnosticError) -> Unit = {},
    onSpeechDiagnosticSuccess: () -> Unit = {},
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
        activeChecklistIndex = activeChecklistIndex,
        customPlaceholder = customPlaceholder,
        value = inputTextState.value,
        onValueChange = onValueChange,
        canSubmit = canSubmit,
        onSubmit = onSubmit,
        onSaveCustomPlaceholder = onSaveCustomPlaceholder,
        onClipboardEmpty = onClipboardEmpty,
        appLanguage = appLanguage,
        offlineSpeechAvailability = offlineSpeechAvailability,
        voiceInputSettings = voiceInputSettings,
        speechSupportByKey = speechSupportByKey,
        isVoiceInputBlocked = isVoiceInputBlocked,
        onVoiceMessage = onVoiceMessage,
        onSpeechDiagnosticError = onSpeechDiagnosticError,
        onSpeechDiagnosticSuccess = onSpeechDiagnosticSuccess,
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
    activeChecklistIndex: Int,
    customPlaceholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    onSaveCustomPlaceholder: (String) -> Unit,
    onClipboardEmpty: () -> Unit,
    appLanguage: AppLanguage,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    voiceInputSettings: VoiceInputSettings,
    speechSupportByKey: ImmutableMap<String, EngineSupportSnapshot>,
    isVoiceInputBlocked: Boolean,
    onVoiceMessage: (Int) -> Unit,
    onSpeechDiagnosticError: (SpeechDiagnosticError) -> Unit,
    onSpeechDiagnosticSuccess: () -> Unit,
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
    val tactileHaptics = rememberTactileHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val viewConfig = LocalViewConfiguration.current
    val isReducedMotion = LocalReducedMotion.current
    val defaultTextToolbar = LocalTextToolbar.current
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
    val currentOnInputFocused by rememberUpdatedState(onInputFocused)
    val currentKeyboardController by rememberUpdatedState(keyboardController)

    val voiceController = rememberQuickInputVoiceController(
        activeChecklistId = activeChecklistId,
        isEditingPlaceholder = isEditingPlaceholder,
        canSubmit = canSubmit,
        isVoiceInputBlocked = isVoiceInputBlocked,
        appLanguage = appLanguage,
        offlineSpeechAvailability = offlineSpeechAvailability,
        voiceInputSettings = voiceInputSettings,
        speechSupportByKey = speechSupportByKey,
        onValueChange = onValueChange,
        onVoiceMessage = onVoiceMessage,
        onSpeechDiagnosticError = onSpeechDiagnosticError,
        onSpeechDiagnosticSuccess = onSpeechDiagnosticSuccess
    )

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
                tactileHaptics.performHoldChargeComplete()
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
        tactileHaptics.performUiToggle()
        onSaveCustomPlaceholder(clean)
    }

    BackHandler(enabled = isEditingPlaceholder) {
        cancelPlaceholderEdit()
    }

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
                        QuickInputPlaceholderEditor(
                            placeholderDraft = placeholderDraft,
                            onDraftChange = { placeholderDraft = it },
                            placeholderFocusRequester = placeholderFocusRequester,
                            onInputFocused = onInputFocused,
                            onCommit = commitPlaceholderEdit,
                            onCancel = cancelPlaceholderEdit,
                        )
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
                                        // 未聚焦且落點不在右側貼上鈕區：於 Initial 階段即消費所有事件，
                                        // 徹底阻斷底層 OutlinedTextField 啟動 400ms 系統長按與文字選取工具選單
                                        down.consume()
                                        var triggeredLongPress = false
                                        var movedBeyondSlop = false
                                        var gestureEnded = false
                                        val holdJob = scope.launch {
                                            delay(PLACEHOLDER_LONG_PRESS_TIMEOUT_MS)
                                            if (
                                                !gestureEnded &&
                                                !movedBeyondSlop &&
                                                currentCanSubmit &&
                                                currentActiveChecklistId != null &&
                                                !currentIsEditingPlaceholder &&
                                                !currentIsNormalFieldFocused
                                            ) {
                                                triggeredLongPress = true
                                                enterPlaceholderEditMode()
                                            }
                                        }
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                if (change == null) {
                                                    gestureEnded = true
                                                    break
                                                }
                                                change.consume()
                                                if (triggeredLongPress) {
                                                    if (!change.pressed) {
                                                        gestureEnded = true
                                                        break
                                                    }
                                                    continue
                                                }
                                                val dist = hypot(
                                                    change.position.x - down.position.x,
                                                    change.position.y - down.position.y
                                                )
                                                if (dist > touchSlop) {
                                                    movedBeyondSlop = true
                                                    holdJob.cancel()
                                                }
                                                if (!change.pressed) {
                                                    gestureEnded = true
                                                    if (!movedBeyondSlop && !triggeredLongPress) {
                                                        // 短按未超位移容差：主動聚焦一般輸入框並叫出軟鍵盤
                                                        tactileHaptics.performUiClick()
                                                        currentOnInputFocused()
                                                        runCatching {
                                                            inputFocusRequester.requestFocus()
                                                            currentKeyboardController?.show()
                                                        }
                                                    }
                                                    break
                                                }
                                            }
                                        } finally {
                                            gestureEnded = true
                                            holdJob.cancel()
                                        }
                                    }
                                }
                        ) {
                            val effectiveTextToolbar = if (isNormalFieldFocused) {
                                defaultTextToolbar
                            } else {
                                NoOpTextToolbar
                            }
                            CompositionLocalProvider(LocalTextToolbar provides effectiveTextToolbar) {
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { next ->
                                        voiceController.cancelIfActive()
                                        onValueChange(next)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(inputFocusRequester)
                                        .onFocusChanged { focusState ->
                                            isNormalFieldFocused = focusState.isFocused
                                            if (focusState.isFocused) {
                                                voiceController.cancelIfActive()
                                                onInputFocused()
                                            }
                                        }
                                        .testTag("quick_input_text_field"),
                                    placeholder = {
                                        QuickInputAnimatedPlaceholder(
                                            activeChecklistId = activeChecklistId,
                                            activeChecklistIndex = activeChecklistIndex,
                                            customPlaceholder = customPlaceholder,
                                            speechPhase = voiceController.speechPhase
                                        )
                                    },
                                    trailingIcon = {
                                        TactileIconButton(
                                            onClick = {
                                                if (!canSubmit) return@TactileIconButton
                                                voiceController.cancelIfActive()
                                                val rawText = ClipboardHelper.getText(context)
                                                val singleLine = rawText
                                                    .replace(NEWLINE_TAB_REGEX, " ")
                                                    .replace(MULTI_SPACE_REGEX, " ")
                                                    .trim()
                                                if (singleLine.isEmpty()) {
                                                    tactileHaptics.performErrorShake()
                                                    onClipboardEmpty()
                                                } else {
                                                    tactileHaptics.performUiToggle()
                                                    onValueChange(singleLine)
                                                }
                                            },
                                            enabled = canSubmit,
                                            clickHaptic = TactileClickFeedback.None,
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
                                        unfocusedBorderColor = if (voiceController.isVoiceActive) {
                                            colorScheme.primary
                                        } else {
                                            colorScheme.outlineVariant
                                        }
                                    ),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        if (canSubmit) onSubmit()
                                    })
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        val showSendButton = value.isNotBlank() && !voiceController.isVoiceActive
                        AnimatedContent(
                            targetState = showSendButton,
                            transitionSpec = {
                                val transform = if (isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(animationSpec = tween(durationMillis = 170)) +
                                        scaleIn(
                                            initialScale = 0.82f,
                                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f)
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(durationMillis = 120)) +
                                            scaleOut(
                                                targetScale = 0.82f,
                                                animationSpec = tween(durationMillis = 120)
                                            ))
                                }
                                transform.using(SizeTransform(clip = false))
                            },
                            label = "quickInputActionMorph"
                        ) { isSendMode ->
                            if (isSendMode) {
                                TactileIconButton(
                                    onClick = onSubmit,
                                    enabled = canSubmit && value.isNotBlank(),
                                    clickHaptic = TactileClickFeedback.None,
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
                            } else {
                                val isVoiceUsable = offlineSpeechAvailability.isUsable(voiceInputSettings.mode)
                                QuickInputVoiceButton(
                                    enabled = canSubmit && !isVoiceInputBlocked && isVoiceUsable,
                                    isOfflineSupported = isVoiceUsable,
                                    voiceInputMode = voiceInputSettings.mode,
                                    speechPhase = voiceController.speechPhase,
                                    rmsLevelProvider = voiceController.rmsLevelProvider,
                                    isReducedMotion = isReducedMotion,
                                    onLaunchSystemDialog = voiceController.launchSystemDialog,
                                    onRequestPermissionAndStart = voiceController.requestPermissionAndStart,
                                    onStartListening = voiceController.startListening,
                                    onPromoteToHoldMode = voiceController.promoteToHoldMode,
                                    onStopListening = voiceController.stopListening
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.windowInsetsBottomHeight(navBarInsets))
        }
    }
}
