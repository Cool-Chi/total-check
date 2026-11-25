package com.example.totalcheck.ui.main

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import java.util.Locale

private const val ERROR_SERVER_DISCONNECTED_COMPAT = 11
private const val ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT = 12
private const val ERROR_LANGUAGE_UNAVAILABLE_COMPAT = 13
private const val FINISH_SAFETY_TIMEOUT_MS = 1600L
private const val RETRY_BIND_DELAY_MS = 45L

private const val PKG_GOOGLE_SPEECH_SERVICES = "com.google.android.tts"
private const val PKG_ANDROID_SYSTEM_INTELLIGENCE = "com.google.android.as"
private const val PKG_GOOGLE_APP = "com.google.android.googlequicksearchbox"

@Immutable
internal data class DiscoveredSpeechService(
    val flattenedComponent: String,
    val packageName: String,
    val serviceName: String,
    val displayName: String,
    val priorityRank: Int
) {
    fun toComponentName(): ComponentName = ComponentName(packageName, serviceName)
}

@Immutable
internal data class OfflineSpeechAvailability(
    val discoveredServices: List<DiscoveredSpeechService>,
    val hasOnDeviceApi: Boolean,
    val hasDefaultRecognitionApi: Boolean,
    val hasSystemDialogActivity: Boolean
) {
    val hasInlineEngine: Boolean
        get() = discoveredServices.isNotEmpty() || hasOnDeviceApi || hasDefaultRecognitionApi

    val hasAnySupport: Boolean
        get() = hasInlineEngine || hasSystemDialogActivity

    fun isUsable(mode: VoiceInputMode): Boolean = when (mode) {
        VoiceInputMode.INLINE -> hasInlineEngine
        VoiceInputMode.SYSTEM_DIALOG -> hasSystemDialogActivity
    }

    fun resolveSelectedService(preferredFlattened: String?): DiscoveredSpeechService? {
        if (!preferredFlattened.isNullOrBlank()) {
            val exact = discoveredServices.firstOrNull { it.flattenedComponent == preferredFlattened }
            if (exact != null) return exact
        }
        return discoveredServices.firstOrNull()
    }

    fun hasExplicitMatch(preferredFlattened: String?): Boolean {
        return !preferredFlattened.isNullOrBlank() &&
            discoveredServices.any { it.flattenedComponent == preferredFlattened }
    }
}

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

private data class RecognitionAttempt(
    val service: DiscoveredSpeechService?,
    val useOnDeviceApi: Boolean,
    val languageTag: String?
)

/**
 * 純離線語音辨識環境掃描、引擎優先排序、系統語音彈窗 Intent 建置與系統語音設定頁安全跳轉工具。
 * - 透過 PackageManager.queryIntentServices 掃描裝置上所有 RecognitionService，優先排序高離線相容引擎
 *   （例如 Google 語音識別與合成 com.google.android.tts），繞過 HyperOS / OEM 系統預設綁定錯誤問題。
 * - 嚴守純離線架構，絕不宣告或使用 INTERNET 權限。
 */
internal object OfflineSpeechChecker {

    fun inspect(context: Context): OfflineSpeechAvailability {
        val pm = context.packageManager
        val discovered = querySpeechServices(pm)
        val hasOnDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
        }
        val hasDefault = runCatching {
            SpeechRecognizer.isRecognitionAvailable(context)
        }.getOrDefault(false)
        val hasDialog = hasSystemSpeechDialog(pm)

        return OfflineSpeechAvailability(
            discoveredServices = discovered,
            hasOnDeviceApi = hasOnDevice,
            hasDefaultRecognitionApi = hasDefault,
            hasSystemDialogActivity = hasDialog
        )
    }

    private fun querySpeechServices(pm: PackageManager): List<DiscoveredSpeechService> {
        val intent = Intent(RecognitionService.SERVICE_INTERFACE)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
        }.getOrDefault(emptyList())

        val seenComponents = HashSet<String>()
        val results = ArrayList<DiscoveredSpeechService>(resolved.size)
        for (info in resolved) {
            val serviceInfo = info.serviceInfo ?: continue
            val pkg = serviceInfo.packageName.orEmpty().trim()
            val cls = serviceInfo.name.orEmpty().trim()
            if (pkg.isEmpty() || cls.isEmpty()) continue
            val flattened = ComponentName(pkg, cls).flattenToString()
            if (!seenComponents.add(flattened)) continue

            val appLabel = runCatching {
                serviceInfo.applicationInfo?.let { pm.getApplicationLabel(it).toString() }.orEmpty()
            }.getOrDefault("").trim()
            val serviceLabel = runCatching {
                info.loadLabel(pm)?.toString().orEmpty()
            }.getOrDefault("").trim()
            val displayName = when {
                serviceLabel.isNotEmpty() && !serviceLabel.contains('.') -> serviceLabel
                appLabel.isNotEmpty() -> appLabel
                serviceLabel.isNotEmpty() -> serviceLabel
                else -> pkg
            }

            results.add(
                DiscoveredSpeechService(
                    flattenedComponent = flattened,
                    packageName = pkg,
                    serviceName = cls,
                    displayName = displayName,
                    priorityRank = computePriorityRank(pkg)
                )
            )
        }

        return results.sortedWith(
            compareBy<DiscoveredSpeechService> { it.priorityRank }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    private fun computePriorityRank(packageName: String): Int {
        val lower = packageName.lowercase(Locale.ROOT)
        return when {
            lower == PKG_GOOGLE_SPEECH_SERVICES -> 0
            lower == PKG_ANDROID_SYSTEM_INTELLIGENCE -> 1
            lower == PKG_GOOGLE_APP -> 2
            lower.contains("google") || lower.contains("tts") || lower.contains("speech") -> 3
            else -> 4
        }
    }

    private fun hasSystemSpeechDialog(pm: PackageManager): Boolean {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        return runCatching {
            val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            activities.isNotEmpty()
        }.getOrDefault(false)
    }

    fun hasRecordAudioPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildSystemDialogIntent(
        context: Context,
        appLanguage: AppLanguage,
        prompt: String
    ): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            when (appLanguage) {
                AppLanguage.ZH_HANT -> putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-TW")
                AppLanguage.EN -> putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                AppLanguage.SYSTEM -> Unit
            }
        }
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
 * 監聽 Lifecycle.Event.ON_RESUME 即時重新掃描裝置語音辨識引擎與系統語音彈窗支援狀態。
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
 * 封裝系統原生離線 SpeechRecognizer 生命週期、顯式 ComponentName 綁定、語系與多引擎自動級聯重試，
 * 以及即時草稿串流與 RMS 振幅追蹤（零重組驅動聲波光環）。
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
    private var retryRunnable: Runnable? = null
    private var attemptPlan: List<RecognitionAttempt> = emptyList()
    private var attemptIndex: Int = 0

    fun startListening(
        initialPhase: OfflineSpeechPhase,
        appLanguage: AppLanguage,
        availability: OfflineSpeechAvailability,
        settings: VoiceInputSettings
    ): Boolean {
        if (!availability.hasInlineEngine) return false
        cancelInternal(resetState = false)

        val plan = buildAttemptPlan(appLanguage, availability, settings)
        if (plan.isEmpty()) {
            phaseState.value = OfflineSpeechPhase.IDLE
            onError(OfflineSpeechError.ENGINE_ERROR)
            return false
        }

        val token = ++sessionToken
        attemptPlan = plan
        attemptIndex = 0
        lastPartialText = ""
        rmsLevelState.floatValue = 0f
        phaseState.value = initialPhase

        return launchAttempt(token = token, index = 0)
    }

    private fun buildAttemptPlan(
        appLanguage: AppLanguage,
        availability: OfflineSpeechAvailability,
        settings: VoiceInputSettings
    ): List<RecognitionAttempt> {
        val primaryLang = resolveSpeechLanguageTag(appLanguage)
        val rawPlan = ArrayList<RecognitionAttempt>(8)

        val explicitManual = settings.preferredServiceComponent
            ?.takeIf { it.isNotBlank() }
            ?.let { target -> availability.discoveredServices.firstOrNull { it.flattenedComponent == target } }

        if (explicitManual != null) {
            // 手動指定單一引擎：先嘗試帶目標語系，若因地區語系代碼不符失敗再以引擎預設語系重試一次
            rawPlan.add(RecognitionAttempt(service = explicitManual, useOnDeviceApi = false, languageTag = primaryLang))
            if (primaryLang != null) {
                rawPlan.add(RecognitionAttempt(service = explicitManual, useOnDeviceApi = false, languageTag = null))
            }
        } else {
            // 自動模式：依離線相容度優先順序建立級聯計畫（Google TTS → ASI → Google App → 其他引擎）
            val topService = availability.discoveredServices.firstOrNull()
            if (topService != null) {
                rawPlan.add(RecognitionAttempt(service = topService, useOnDeviceApi = false, languageTag = primaryLang))
                if (primaryLang != null) {
                    rawPlan.add(RecognitionAttempt(service = topService, useOnDeviceApi = false, languageTag = null))
                }
            }
            if (availability.hasOnDeviceApi) {
                rawPlan.add(RecognitionAttempt(service = null, useOnDeviceApi = true, languageTag = primaryLang))
                if (primaryLang != null) {
                    rawPlan.add(RecognitionAttempt(service = null, useOnDeviceApi = true, languageTag = null))
                }
            }
            for (candidate in availability.discoveredServices.drop(1).take(3)) {
                rawPlan.add(RecognitionAttempt(service = candidate, useOnDeviceApi = false, languageTag = null))
            }
            if (rawPlan.isEmpty() && availability.hasDefaultRecognitionApi) {
                rawPlan.add(RecognitionAttempt(service = null, useOnDeviceApi = false, languageTag = primaryLang))
                if (primaryLang != null) {
                    rawPlan.add(RecognitionAttempt(service = null, useOnDeviceApi = false, languageTag = null))
                }
            }
        }

        return rawPlan.distinct()
    }

    private fun launchAttempt(token: Long, index: Int): Boolean {
        if (token != sessionToken) return false
        val attempt = attemptPlan.getOrNull(index) ?: return false
        attemptIndex = index

        destroyCurrentRecognizerOnly()

        val created = runCatching {
            when {
                attempt.service != null -> {
                    SpeechRecognizer.createSpeechRecognizer(context, attempt.service.toComponentName())
                }
                attempt.useOnDeviceApi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                }
                else -> {
                    SpeechRecognizer.createSpeechRecognizer(context)
                }
            }
        }.getOrNull()

        if (created == null) {
            if (index + 1 < attemptPlan.size) {
                return launchAttempt(token, index + 1)
            }
            cleanupSession()
            onError(OfflineSpeechError.ENGINE_ERROR)
            return false
        }

        recognizer = created
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (token != sessionToken) return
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
                if (
                    fallbackDraft.isNotEmpty() &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    cleanupSession()
                    onFinalText(fallbackDraft)
                    return
                }

                // 尚未收得有效文字且遭遇語系不符／離線包拒接／服務綁定錯誤：透明切換下一個候選方案重試
                if (fallbackDraft.isEmpty() && isRetryableError(error) && attemptIndex + 1 < attemptPlan.size) {
                    val nextIndex = attemptIndex + 1
                    destroyCurrentRecognizerOnly()
                    clearRetryRunnable()
                    val runnable = Runnable {
                        if (token == sessionToken && phaseState.value.isActive) {
                            launchAttempt(token, nextIndex)
                        }
                    }
                    retryRunnable = runnable
                    mainHandler.postDelayed(runnable, RETRY_BIND_DELAY_MS)
                    return
                }

                cleanupSession()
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
                cleanupSession()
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

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (attempt.languageTag != null) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, attempt.languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, attempt.languageTag)
            }
        }

        val started = runCatching {
            created.startListening(intent)
        }.isSuccess

        if (!started) {
            if (index + 1 < attemptPlan.size) {
                return launchAttempt(token, index + 1)
            }
            cleanupSession()
            onError(OfflineSpeechError.ENGINE_ERROR)
            return false
        }

        return true
    }

    private fun isRetryableError(error: Int): Boolean {
        return error == SpeechRecognizer.ERROR_NETWORK ||
            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
            error == SpeechRecognizer.ERROR_SERVER ||
            error == SpeechRecognizer.ERROR_CLIENT ||
            error == ERROR_SERVER_DISCONNECTED_COMPAT ||
            error == ERROR_LANGUAGE_NOT_SUPPORTED_COMPAT ||
            error == ERROR_LANGUAGE_UNAVAILABLE_COMPAT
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
            cleanupSession()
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
        clearRetryRunnable()
        attemptPlan = emptyList()
        attemptIndex = 0
        lastPartialText = ""
        rmsLevelState.floatValue = 0f
        destroyCurrentRecognizerOnly(cancelFirst = true)
        if (resetState) {
            phaseState.value = OfflineSpeechPhase.IDLE
        }
    }

    private fun cleanupSession() {
        clearFinishSafetyTimeout()
        clearRetryRunnable()
        attemptPlan = emptyList()
        attemptIndex = 0
        lastPartialText = ""
        rmsLevelState.floatValue = 0f
        destroyCurrentRecognizerOnly(cancelFirst = false)
        phaseState.value = OfflineSpeechPhase.IDLE
    }

    private fun destroyCurrentRecognizerOnly(cancelFirst: Boolean = false) {
        val existing = recognizer
        recognizer = null
        if (existing != null) {
            if (cancelFirst) {
                runCatching { existing.cancel() }
            }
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
            cleanupSession()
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

    private fun clearRetryRunnable() {
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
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

    private fun resolveSpeechLanguageTag(appLanguage: AppLanguage): String? {
        return when (appLanguage) {
            AppLanguage.ZH_HANT -> "zh-TW"
            AppLanguage.EN -> "en-US"
            AppLanguage.SYSTEM -> Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() }
        }
    }
}

/**
 * 全域設定面板（UI-47c）常駐「離線語音輸入」管理卡片：
 * - 嚴守 [INV-04] 潔淨卡片標頭規範（無右上角說明副標），風格與通知可靠度、觸覺回饋卡片一致。
 * - 提供即時支援狀態摘要、原地即時／系統彈窗模式切換、已掃描 RecognitionService 引擎手動指定與前往系統語音設定捷徑。
 */
@Composable
internal fun OfflineSpeechSettingsCard(
    availability: OfflineSpeechAvailability,
    settings: VoiceInputSettings,
    onSelectMode: (VoiceInputMode) -> Unit,
    onSelectPreferredService: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()

    val isModeUsable = availability.isUsable(settings.mode)
    val resolvedService = availability.resolveSelectedService(settings.preferredServiceComponent)
    val isAutoSelected = !availability.hasExplicitMatch(settings.preferredServiceComponent)

    val modeOptions = remember {
        listOf(VoiceInputMode.INLINE, VoiceInputMode.SYSTEM_DIALOG)
    }
    val modeLabels = listOf(
        stringResource(R.string.global_settings_offline_speech_mode_inline),
        stringResource(R.string.global_settings_offline_speech_mode_dialog)
    )
    val selectedModeIndex = modeOptions.indexOf(settings.mode).coerceAtLeast(0)

    val statusSummaryText = when {
        !isModeUsable -> stringResource(R.string.global_settings_offline_speech_summary_unavailable)
        settings.mode == VoiceInputMode.SYSTEM_DIALOG -> {
            stringResource(R.string.global_settings_offline_speech_summary_dialog_ready)
        }
        resolvedService != null -> {
            stringResource(
                R.string.global_settings_offline_speech_summary_inline_ready,
                resolvedService.displayName,
                availability.discoveredServices.size
            )
        }
        else -> stringResource(R.string.global_settings_offline_speech_summary_inline_system_default)
    }

    val badgeBg = if (isModeUsable) colorScheme.primaryContainer else colorScheme.tertiaryContainer
    val badgeFg = if (isModeUsable) colorScheme.onPrimaryContainer else colorScheme.onTertiaryContainer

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
            // 嚴守 [INV-04]：標題列僅置放圖示與標題，不放右上角副標文字
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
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

            // 狀態摘要與膠囊標籤
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = statusSummaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg
                ) {
                    Text(
                        text = stringResource(
                            if (isModeUsable) {
                                R.string.global_settings_offline_speech_status_ready
                            } else {
                                R.string.global_settings_offline_speech_status_setup
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // 模式切換：原地即時 ⇄ 系統彈窗
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.global_settings_offline_speech_mode_label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
                LiquidTabBar(
                    labels = modeLabels,
                    selectedIndex = selectedModeIndex,
                    onSelect = { idx ->
                        val target = modeOptions.getOrNull(idx) ?: return@LiquidTabBar
                        if (target != settings.mode) {
                            onSelectMode(target)
                        }
                    },
                    equalWidth = true,
                    scrollable = false,
                    containerColor = colorScheme.surfaceContainerHighest,
                    indicatorColor = colorScheme.primaryContainer,
                    selectedContentColor = colorScheme.onPrimaryContainer,
                    unselectedContentColor = colorScheme.onSurfaceVariant,
                    containerPadding = 3.dp,
                    itemSpacing = 3.dp,
                    itemContentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                    textStyle = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("global_settings_offline_speech_mode_bar")
                )
                Text(
                    text = stringResource(
                        if (settings.mode == VoiceInputMode.INLINE) {
                            R.string.global_settings_offline_speech_mode_inline_hint
                        } else {
                            R.string.global_settings_offline_speech_mode_dialog_hint
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            // 原地即時模式下的語音辨識引擎選擇清單
            AnimatedVisibility(
                visible = settings.mode == VoiceInputMode.INLINE,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_offline_speech_engine_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )

                    if (availability.discoveredServices.isEmpty()) {
                        Text(
                            text = stringResource(R.string.global_settings_offline_speech_engine_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                        )
                    } else {
                        val autoPrimaryName = availability.discoveredServices.first().displayName
                        SpeechEngineOptionRow(
                            title = stringResource(R.string.global_settings_offline_speech_engine_auto),
                            subtitle = stringResource(
                                R.string.global_settings_offline_speech_engine_auto_desc,
                                autoPrimaryName
                            ),
                            selected = isAutoSelected,
                            testTag = "global_settings_offline_speech_engine_auto",
                            onClick = {
                                if (!isAutoSelected) {
                                    tactileHaptics.performUiToggle()
                                    onSelectPreferredService(null)
                                }
                            }
                        )

                        availability.discoveredServices.forEachIndexed { idx, service ->
                            val isSelected = !isAutoSelected &&
                                settings.preferredServiceComponent == service.flattenedComponent
                            SpeechEngineOptionRow(
                                title = service.displayName,
                                subtitle = service.packageName,
                                selected = isSelected,
                                testTag = "global_settings_offline_speech_engine_$idx",
                                onClick = {
                                    if (!isSelected) {
                                        tactileHaptics.performUiToggle()
                                        onSelectPreferredService(service.flattenedComponent)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 前往系統語音輸入設定捷徑按鈕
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

@Composable
private fun SpeechEngineOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (selected) {
        colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        colorScheme.surfaceContainer
    }
    val borderColor = if (selected) {
        colorScheme.primary.copy(alpha = 0.55f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .slideOutCancelClickable(
                shape = RoundedCornerShape(14.dp),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics { this.selected = selected }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (selected) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
