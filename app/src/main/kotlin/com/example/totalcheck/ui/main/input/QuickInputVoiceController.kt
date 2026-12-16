package com.example.totalcheck.ui.main.input

import android.Manifest
import android.app.Activity
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.speech.EngineSupportSnapshot
import com.example.totalcheck.ui.main.speech.OfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.OfflineSpeechChecker
import com.example.totalcheck.ui.main.speech.OfflineSpeechError
import com.example.totalcheck.ui.main.speech.OfflineSpeechPhase
import com.example.totalcheck.ui.main.speech.OfflineSpeechSession
import com.example.totalcheck.ui.main.speech.SpeechDiagnosticError
import com.example.totalcheck.ui.main.speech.resolveMatchingInstalledLanguage
import com.example.totalcheck.ui.main.speech.speechErrorCodeName
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.rememberTactileSounds

private val VOICE_NEWLINE_TAB_REGEX = Regex("""[\r\n\t]+""")
private val VOICE_MULTI_SPACE_REGEX = Regex(""" {2,}""")

internal class QuickInputVoiceController(
    val speechPhase: OfflineSpeechPhase,
    val rmsLevelProvider: () -> Float,
    val cancelIfActive: () -> Unit,
    val launchSystemDialog: () -> Unit,
    val requestPermissionAndStart: () -> Unit,
    val startListening: () -> Boolean,
    val promoteToHoldMode: () -> Unit,
    val stopListening: () -> Unit,
) {
    val isVoiceActive: Boolean
        get() = speechPhase.isActive
}

@Composable
internal fun rememberQuickInputVoiceController(
    activeChecklistId: Long?,
    isEditingPlaceholder: Boolean,
    canSubmit: Boolean,
    isVoiceInputBlocked: Boolean,
    appLanguage: AppLanguage,
    offlineSpeechAvailability: OfflineSpeechAvailability,
    voiceInputSettings: VoiceInputSettings,
    speechSupportByKey: ImmutableMap<String, EngineSupportSnapshot>,
    onValueChange: (String) -> Unit,
    onVoiceMessage: (Int) -> Unit,
    onSpeechDiagnosticError: (SpeechDiagnosticError) -> Unit,
    onSpeechDiagnosticSuccess: () -> Unit,
): QuickInputVoiceController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()

    val currentCanSubmit by rememberUpdatedState(canSubmit)
    val currentKeyboardController by rememberUpdatedState(keyboardController)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnVoiceMessage by rememberUpdatedState(onVoiceMessage)
    val currentAppLanguage by rememberUpdatedState(appLanguage)
    val currentOfflineSpeechAvailability by rememberUpdatedState(offlineSpeechAvailability)
    val currentVoiceInputSettings by rememberUpdatedState(voiceInputSettings)
    val currentSpeechSupportByKey by rememberUpdatedState(speechSupportByKey.map)
    val currentIsVoiceInputBlocked by rememberUpdatedState(isVoiceInputBlocked)
    val currentOnSpeechDiagnosticError by rememberUpdatedState(onSpeechDiagnosticError)
    val currentOnSpeechDiagnosticSuccess by rememberUpdatedState(onSpeechDiagnosticSuccess)

    val speechSession = remember(context) {
        OfflineSpeechSession(
            context = context,
            onPartialText = { partial ->
                if (currentCanSubmit && !currentIsVoiceInputBlocked) {
                    currentOnValueChange(partial)
                }
            },
            onFinalText = { finalText ->
                if (currentCanSubmit && !currentIsVoiceInputBlocked) {
                    currentOnValueChange(finalText)
                    tactileHaptics.performUiToggle()
                }
            },
            onError = { error ->
                tactileHaptics.performErrorShake()
                val resId = when (error) {
                    OfflineSpeechError.NO_SPEECH -> R.string.snackbar_voice_no_speech
                    OfflineSpeechError.NO_MATCH -> R.string.snackbar_voice_no_match
                    OfflineSpeechError.OFFLINE_PACK_UNAVAILABLE -> R.string.snackbar_voice_offline_pack_missing
                    OfflineSpeechError.ENGINE_ERROR -> R.string.snackbar_voice_engine_error
                }
                currentOnVoiceMessage(resId)
            },
            onDiagnosticError = { err -> currentOnSpeechDiagnosticError(err) },
            onDiagnosticSuccess = { currentOnSpeechDiagnosticSuccess() }
        )
    }
    val speechPhase = speechSession.phaseState.value
    val isVoiceActive = speechPhase.isActive
    val voiceDialogPrompt = stringResource(R.string.voice_system_dialog_prompt)
    val currentVoiceDialogPrompt by rememberUpdatedState(voiceDialogPrompt)

    val systemSpeechDialogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val transcript = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
                .replace(VOICE_NEWLINE_TAB_REGEX, " ")
                .replace(VOICE_MULTI_SPACE_REGEX, " ")
                .trim()
            if (transcript.isNotEmpty() && currentCanSubmit && !currentIsVoiceInputBlocked) {
                currentOnSpeechDiagnosticSuccess()
                currentOnValueChange(transcript)
                tactileHaptics.performUiToggle()
            } else if (transcript.isEmpty()) {
                tactileHaptics.performErrorShake()
                currentOnVoiceMessage(R.string.snackbar_voice_no_match)
            }
        }
    }

    var pendingVoiceStartAfterPermission by remember { mutableStateOf(false) }
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldStart = pendingVoiceStartAfterPermission
        pendingVoiceStartAfterPermission = false
        if (granted) {
            if (
                shouldStart &&
                currentCanSubmit &&
                !currentIsVoiceInputBlocked &&
                currentVoiceInputSettings.mode == VoiceInputMode.INLINE &&
                currentOfflineSpeechAvailability.hasInlineEngine
            ) {
                currentKeyboardController?.hide()
                focusManager.clearFocus()
                if (speechSession.startListening(
                        initialPhase = OfflineSpeechPhase.LISTENING_TAP,
                        appLanguage = currentAppLanguage,
                        availability = currentOfflineSpeechAvailability,
                        settings = currentVoiceInputSettings,
                        supportByKey = currentSpeechSupportByKey
                    )
                ) {
                    tactileHaptics.performUiClick(playSound = false)
                    tactileSounds.playVoiceStart()
                }
            }
        } else {
            tactileHaptics.performErrorShake()
            currentOnVoiceMessage(R.string.snackbar_voice_permission_denied)
        }
    }

    // App 進入背景或元件銷毀時自動終止離線語音辨識並釋放麥克風資源
    DisposableEffect(lifecycleOwner, speechSession) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                speechSession.cancel()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            speechSession.dispose()
        }
    }

    // 切換清單、開啟彈窗、進入編輯、變更語音模式或失去輸入資格時取消收音
    LaunchedEffect(
        activeChecklistId,
        isEditingPlaceholder,
        isVoiceInputBlocked,
        canSubmit,
        voiceInputSettings,
        offlineSpeechAvailability
    ) {
        if (speechSession.phaseState.value.isActive) {
            speechSession.cancel()
        }
    }

    BackHandler(enabled = isVoiceActive) {
        speechSession.cancel()
        tactileHaptics.performUiClick(playSound = false)
        tactileSounds.playVoiceStop()
    }

    return QuickInputVoiceController(
        speechPhase = speechPhase,
        rmsLevelProvider = { speechSession.rmsLevelState.floatValue },
        cancelIfActive = {
            if (speechSession.phaseState.value.isActive) {
                speechSession.cancel()
            }
        },
        launchSystemDialog = {
            currentKeyboardController?.hide()
            focusManager.clearFocus()
            tactileHaptics.performUiClick(playSound = false)
            tactileSounds.playVoiceStart()
            val allInstalled = currentSpeechSupportByKey.values
                .flatMap { it.installedLanguages }
                .distinct()
            val matchedTag = resolveMatchingInstalledLanguage(
                appLanguage = currentAppLanguage,
                installedLanguages = allInstalled
            )
            val intent = OfflineSpeechChecker.buildSystemDialogIntent(
                context = context,
                appLanguage = currentAppLanguage,
                prompt = currentVoiceDialogPrompt,
                matchedLanguageTag = matchedTag
            )
            runCatching {
                systemSpeechDialogLauncher.launch(intent)
            }.onFailure {
                tactileHaptics.performErrorShake()
                currentOnSpeechDiagnosticError(
                    SpeechDiagnosticError(
                        errorCode = SpeechRecognizer.ERROR_CLIENT,
                        errorName = speechErrorCodeName(SpeechRecognizer.ERROR_CLIENT),
                        engineLabel = "ACTION_RECOGNIZE_SPEECH",
                        attemptedLanguage = matchedTag
                    )
                )
                currentOnVoiceMessage(R.string.snackbar_voice_engine_error)
            }
        },
        requestPermissionAndStart = {
            pendingVoiceStartAfterPermission = true
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        startListening = {
            currentKeyboardController?.hide()
            focusManager.clearFocus()
            val started = speechSession.startListening(
                initialPhase = OfflineSpeechPhase.LISTENING_TAP,
                appLanguage = currentAppLanguage,
                availability = currentOfflineSpeechAvailability,
                settings = currentVoiceInputSettings,
                supportByKey = currentSpeechSupportByKey
            )
            if (started) {
                tactileHaptics.performUiClick(playSound = false)
                tactileSounds.playVoiceStart()
            }
            started
        },
        promoteToHoldMode = {
            speechSession.promoteToHoldMode()
            tactileHaptics.performHoldChargeComplete()
        },
        stopListening = {
            speechSession.stopListening()
            tactileHaptics.performUiClick(playSound = false)
            tactileSounds.playVoiceStop()
        }
    )
}
