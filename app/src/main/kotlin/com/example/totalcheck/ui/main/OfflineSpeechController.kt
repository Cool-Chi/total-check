package com.example.totalcheck.ui.main

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import java.util.Locale

private const val ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT = 12
private const val ERROR_LANGUAGE_UNAVAILABLE_COMPAT = 13
private const val FINISH_SAFETY_TIMEOUT_MS = 1600L

@Immutable
internal data class OfflineSpeechAvailability(
    val isSupported: Boolean,
    val usesOnDeviceApi: Boolean
)

internal enum class OfflineSpeechPhase {
    IDLE,
    LISTENING_TAP,
    LISTENING_HOLD,
    FINISHING;

    val isActive: Boolean
        get() = this != IDLE
}

internal enum class OfflineSpeechError {
    NO_SPEECH,
    NO_MATCH,
    OFFLINE_PACK_UNAVAILABLE,
    ENGINE_ERROR
}

/**
 * 純離線語音辨識支援度檢查與系統語音輸入設定跳轉工具。
 * - API 31+（Android 12+）嚴格使用裝置端離線語音 API（isOnDeviceRecognitionAvailable / createOnDeviceSpeechRecognizer）。
 * - API 26–30 檢查系統 RecognitionService 可用性並搭配 EXTRA_PREFER_OFFLINE = true 執行離線辨識。
 */
internal object OfflineSpeechChecker {

    fun inspect(context: Context): OfflineSpeechAvailability {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val onDeviceSupported = runCatching {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            }.getOrDefault(false)
            if (onDeviceSupported) {
                return OfflineSpeechAvailability(
                    isSupported = true,
                    usesOnDeviceApi = true
                )
            }
        }
        val fallbackSupported = runCatching {
            SpeechRecognizer.isRecognitionAvailable(context)
        }.getOrDefault(false)
        return OfflineSpeechAvailability(
            isSupported = fallbackSupported,
            usesOnDeviceApi = false
        )
    }

    fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun openVoiceInputSettings(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(intent)
            }.isSuccess
            if (started) return
        }
    }
}

/**
 * 監聽 Lifecycle.Event.ON_RESUME 即時重新檢測裝置端離線語音辨識能力。
 */
@Composable
internal fun rememberOfflineSpeechAvailability(): OfflineSpeechAvailability {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var availability by remember(context) {
        mutableStateOf(OfflineSpeechChecker.inspect(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                availability = OfflineSpeechChecker.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return availability
}

/**
 * 封裝系統原生離線 SpeechRecognizer 生命週期、即時草稿串流與 RMS 振幅追蹤（零重組驅動聲波光環）。
 */
internal class OfflineSpeechSession(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onError: (OfflineSpeechError) -> Unit
) {
    val phaseState: MutableState<OfflineSpeechPhase> = mutableStateOf(OfflineSpeechPhase.IDLE)
    val rmsLevelState: MutableFloatState = mutableFloatStateOf(0f)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var sessionToken: Long = 0L
    private var lastPartialText: String = ""
    private var finishTimeoutRunnable: Runnable? = null

    fun startListening(
        initialPhase: OfflineSpeechPhase,
        appLanguage: AppLanguage,
        availability: OfflineSpeechAvailability
    ): Boolean {
        if (!availability.isSupported) return false
        cancelInternal(resetState = false)

        val token = ++sessionToken
        lastPartialText = ""
        rmsLevelState.floatValue = 0f

        val created = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && availability.usesOnDeviceApi) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()

        if (created == null) {
            phaseState.value = OfflineSpeechPhase.IDLE
            onError(OfflineSpeechError.ENGINE_ERROR)
            return false
        }

        recognizer = created
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (token != sessionToken) return
                // 將常見 dB 區間 (-2f..10f) 歸一化至 0f..1f 供 drawBehind 零重組讀取
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                rmsLevelState.floatValue = normalized
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (token != sessionToken) return
                rmsLevelState.floatValue = 0f
                if (phaseState.value == OfflineSpeechPhase.LISTENING_TAP ||
                    phaseState.value == OfflineSpeechPhase.LISTENING_HOLD
                ) {
                    phaseState.value = OfflineSpeechPhase.FINISHING
                    scheduleFinishSafetyTimeout(token)
                }
            }

            override fun onError(error: Int) {
                if (token != sessionToken) return
                val fallbackDraft = lastPartialText.trim()
                cleanupRecognizer()
                if (
                    fallbackDraft.isNotEmpty() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    onFinalText(fallbackDraft)
                    return
                }
                val mappedError = when (error) {
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> OfflineSpeechError.NO_SPEECH
                    SpeechRecognizer.ERROR_NO_MATCH -> OfflineSpeechError.NO_MATCH
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT,
                    ERROR_LANGUAGE_UNAVAILABLE_COMPAT -> OfflineSpeechError.OFFLINE_PACK_UNAVAILABLE
                    else -> OfflineSpeechError.ENGINE_ERROR
                }
                onError(mappedError)
            }

            override fun onResults(results: Bundle?) {
                if (token != sessionToken) return
                val best = extractBestTranscript(results).ifEmpty { lastPartialText.trim() }
                cleanupRecognizer()
                if (best.isNotEmpty()) {
                    onFinalText(best)
                } else {
                    onError(OfflineSpeechError.NO_MATCH)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (token != sessionToken) return
                val partial = extractBestTranscript(partialResults)
                if (partial.isNotEmpty() && partial != lastPartialText) {
                    lastPartialText = partial
                    onPartialText(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val languageTag = resolveSpeechLanguageTag(appLanguage)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
        }

        val started = runCatching {
            created.startListening(intent)
        }.isSuccess

        if (!started) {
            cleanupRecognizer()
            onError(OfflineSpeechError.ENGINE_ERROR)
            return false
        }

        phaseState.value = initialPhase
        return true
    }

    fun promoteToHoldMode() {
        if (phaseState.value == OfflineSpeechPhase.LISTENING_TAP) {
            phaseState.value = OfflineSpeechPhase.LISTENING_HOLD
        }
    }

    fun stopListening() {
        val currentPhase = phaseState.value
        if (currentPhase != OfflineSpeechPhase.LISTENING_TAP &&
            currentPhase != OfflineSpeechPhase.LISTENING_HOLD
        ) {
            return
        }
        val activeToken = sessionToken
        phaseState.value = OfflineSpeechPhase.FINISHING
        rmsLevelState.floatValue = 0f
        scheduleFinishSafetyTimeout(activeToken)
        runCatching {
            recognizer?.stopListening()
        }.onFailure {
            val fallbackDraft = lastPartialText.trim()
            cleanupRecognizer()
            if (fallbackDraft.isNotEmpty()) {
                onFinalText(fallbackDraft)
            }
        }
    }

    fun cancel() {
        cancelInternal(resetState = true)
    }

    fun dispose() {
        cancelInternal(resetState = true)
    }

    private fun cancelInternal(resetState: Boolean) {
        sessionToken++
        clearFinishSafetyTimeout()
        val existing = recognizer
        recognizer = null
        lastPartialText = ""
        rmsLevelState.floatValue = 0f
        if (resetState) {
            phaseState.value = OfflineSpeechPhase.IDLE
        }
        if (existing != null) {
            runCatching { existing.cancel() }
            runCatching { existing.destroy() }
        }
    }

    private fun cleanupRecognizer() {
        clearFinishSafetyTimeout()
        val existing = recognizer
        recognizer = null
        lastPartialText = ""
        rmsLevelState.floatValue = 0f
        phaseState.value = OfflineSpeechPhase.IDLE
        if (existing != null) {
            runCatching { existing.destroy() }
        }
    }

    private fun scheduleFinishSafetyTimeout(token: Long) {
        clearFinishSafetyTimeout()
        val runnable = Runnable {
            if (token != sessionToken || phaseState.value != OfflineSpeechPhase.FINISHING) {
                return@Runnable
            }
            val fallbackDraft = lastPartialText.trim()
            cleanupRecognizer()
            if (fallbackDraft.isNotEmpty()) {
                onFinalText(fallbackDraft)
            }
        }
        finishTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, FINISH_SAFETY_TIMEOUT_MS)
    }

    private fun clearFinishSafetyTimeout() {
        finishTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        finishTimeoutRunnable = null
    }

    private fun extractBestTranscript(bundle: Bundle?): String {
        val raw = bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
        return raw
            .replace(Regex("""[\r\n\t]+"""), " ")
            .replace(Regex(""" {2,}"""), " ")
            .trim()
    }

    private fun resolveSpeechLanguageTag(appLanguage: AppLanguage): String {
        return when (appLanguage) {
            AppLanguage.ZH_HANT -> "zh-TW"
            AppLanguage.EN -> "en-US"
            AppLanguage.SYSTEM -> Locale.getDefault().toLanguageTag().ifBlank { "zh-TW" }
        }
    }
}

/**
 * 全域設定面板（UI-47c）條件顯示之「離線語音輸入」引導卡片。
 * 僅在裝置未具備離線語音辨識支援時顯示；嚴守 [INV-04] 潔淨標頭規範（無右上角說明副標）。
 */
@Composable
internal fun OfflineSpeechUnavailableSettingsCard(
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_settings_offline_speech_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Text(
                text = stringResource(R.string.global_settings_offline_speech_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )

            TactileButton(
                onClick = { OfflineSpeechChecker.openVoiceInputSettings(context) },
                shape = RoundedCornerShape(14.dp),
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_settings_offline_speech_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_open_settings),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
