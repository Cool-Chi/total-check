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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

    /**
     * 自動模式依實測結果動態排序：實際已安裝離線模型的引擎優先於無已安裝模型的引擎，
     * 同等級則維持原本離線相容度優先序（Google TTS → ASI → Google App → 其他）。
     */
    fun rankedServicesForAuto(
        supportByKey: Map<String, EngineSupportSnapshot>
    ): List<DiscoveredSpeechService> {
        if (supportByKey.isEmpty()) return discoveredServices
        return discoveredServices.sortedWith(
            compareByDescending<DiscoveredSpeechService> { service ->
                val count = supportByKey[service.flattenedComponent]?.installedLanguages?.size ?: 0
                if (count > 0) 1 else 0
            }.thenBy { it.priorityRank }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    fun resolveBestAutoService(
        supportByKey: Map<String, EngineSupportSnapshot>
    ): DiscoveredSpeechService? = rankedServicesForAuto(supportByKey).firstOrNull()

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
    val languageTag: String?,
    val engineLabel: String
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
        prompt: String,
        matchedLanguageTag: String? = null
    ): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            val resolvedLang = matchedLanguageTag ?: when (appLanguage) {
                AppLanguage.ZH_HANT -> "zh-TW"
                AppLanguage.EN -> "en-US"
                AppLanguage.SYSTEM -> null
            }
            if (!resolvedLang.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedLang)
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
 * 封裝系統原生離線 SpeechRecognizer 生命週期、顯式 ComponentName 綁定、
 * API 33+ 已安裝語系自動對齊與多引擎級聯重試，以及即時草稿串流、RMS 振幅追蹤與錯誤碼診斷回報。
 */
internal class OfflineSpeechSession(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onError: (OfflineSpeechError) -> Unit,
    private val onDiagnosticError: (SpeechDiagnosticError) -> Unit = {},
    private val onDiagnosticSuccess: () -> Unit = {}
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
        settings: VoiceInputSettings,
        supportByKey: Map<String, EngineSupportSnapshot> = emptyMap()
    ): Boolean {
        if (!availability.hasInlineEngine) return false
        cancelInternal(resetState = false)

        val plan = buildAttemptPlan(appLanguage, availability, settings, supportByKey)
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
        settings: VoiceInputSettings,
        supportByKey: Map<String, EngineSupportSnapshot>
    ): List<RecognitionAttempt> {
        val defaultLang = resolveSpeechLanguageTag(appLanguage)
        val rawPlan = ArrayList<RecognitionAttempt>(10)

        fun addAttemptsForService(service: DiscoveredSpeechService, includeDefaultFallbacks: Boolean) {
            val installed = supportByKey[service.flattenedComponent]?.installedLanguages.orEmpty()
            val matchedInstalled = resolveMatchingInstalledLanguage(appLanguage, installed)
            val label = "${service.displayName} (${service.packageName})"
            if (matchedInstalled != null) {
                rawPlan.add(
                    RecognitionAttempt(
                        service = service,
                        useOnDeviceApi = false,
                        languageTag = matchedInstalled,
                        engineLabel = label
                    )
                )
            }
            if (includeDefaultFallbacks) {
                if (defaultLang != null && !defaultLang.equals(matchedInstalled, ignoreCase = true)) {
                    rawPlan.add(
                        RecognitionAttempt(
                            service = service,
                            useOnDeviceApi = false,
                            languageTag = defaultLang,
                            engineLabel = label
                        )
                    )
                }
                rawPlan.add(
                    RecognitionAttempt(
                        service = service,
                        useOnDeviceApi = false,
                        languageTag = null,
                        engineLabel = label
                    )
                )
            } else if (matchedInstalled == null) {
                rawPlan.add(
                    RecognitionAttempt(
                        service = service,
                        useOnDeviceApi = false,
                        languageTag = null,
                        engineLabel = label
                    )
                )
            }
        }

        val explicitManual = settings.preferredServiceComponent
            ?.takeIf { it.isNotBlank() }
            ?.let { target -> availability.discoveredServices.firstOrNull { it.flattenedComponent == target } }

        if (explicitManual != null) {
            // 手動指定單一引擎：優先使用已對齊的實測離線語系，再降級嘗試預設語系與引擎自動語系
            addAttemptsForService(explicitManual, includeDefaultFallbacks = true)
        } else {
            // 自動模式：先將實際有已安裝離線模型的引擎排到最前，依序級聯嘗試
            val rankedServices = availability.rankedServicesForAuto(supportByKey)
            val topService = rankedServices.firstOrNull()
            if (topService != null) {
                addAttemptsForService(topService, includeDefaultFallbacks = true)
            }

            if (availability.hasOnDeviceApi) {
                val onDeviceInstalled = supportByKey[OFFLINE_ON_DEVICE_PROBE_KEY]?.installedLanguages.orEmpty()
                val matchedOnDevice = resolveMatchingInstalledLanguage(appLanguage, onDeviceInstalled)
                val onDeviceLabel = "On-Device SpeechRecognizer"
                if (matchedOnDevice != null) {
                    rawPlan.add(
                        RecognitionAttempt(
                            service = null,
                            useOnDeviceApi = true,
                            languageTag = matchedOnDevice,
                            engineLabel = onDeviceLabel
                        )
                    )
                }
                if (defaultLang != null && !defaultLang.equals(matchedOnDevice, ignoreCase = true)) {
                    rawPlan.add(
                        RecognitionAttempt(
                            service = null,
                            useOnDeviceApi = true,
                            languageTag = defaultLang,
                            engineLabel = onDeviceLabel
                        )
                    )
                }
                rawPlan.add(
                    RecognitionAttempt(
                        service = null,
                        useOnDeviceApi = true,
                        languageTag = null,
                        engineLabel = onDeviceLabel
                    )
                )
            }

            for (candidate in rankedServices.drop(1).take(3)) {
                addAttemptsForService(candidate, includeDefaultFallbacks = false)
            }

            if (rawPlan.isEmpty() && availability.hasDefaultRecognitionApi) {
                val defaultLabel = "System Default SpeechRecognizer"
                if (defaultLang != null) {
                    rawPlan.add(
                        RecognitionAttempt(
                            service = null,
                            useOnDeviceApi = false,
                            languageTag = defaultLang,
                            engineLabel = defaultLabel
                        )
                    )
                }
                rawPlan.add(
                    RecognitionAttempt(
                        service = null,
                        useOnDeviceApi = false,
                        languageTag = null,
                        engineLabel = defaultLabel
                    )
                )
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
            onDiagnosticError(
                SpeechDiagnosticError(
                    errorCode = SpeechRecognizer.ERROR_CLIENT,
                    errorName = speechErrorCodeName(SpeechRecognizer.ERROR_CLIENT),
                    engineLabel = attempt.engineLabel,
                    attemptedLanguage = attempt.languageTag
                )
            )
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
                    onDiagnosticSuccess()
                    onFinalText(fallbackDraft)
                    return
                }

                // 尚未收得有效文字且遭遇語系不符／離線包拒接／服務綁定錯誤：僅於仍在錄音聆聽階段透明切換下一個候選方案重試
                val currentPhase = phaseState.value
                val isListeningPhase = currentPhase == OfflineSpeechPhase.LISTENING_TAP ||
                    currentPhase == OfflineSpeechPhase.LISTENING_HOLD
                if (isListeningPhase && fallbackDraft.isEmpty() && isRetryableError(error) && attemptIndex + 1 < attemptPlan.size) {
                    val nextIndex = attemptIndex + 1
                    destroyCurrentRecognizerOnly()
                    clearRetryRunnable()
                    val runnable = Runnable {
                        val phaseNow = phaseState.value
                        if (token == sessionToken &&
                            (phaseNow == OfflineSpeechPhase.LISTENING_TAP || phaseNow == OfflineSpeechPhase.LISTENING_HOLD)
                        ) {
                            launchAttempt(token, nextIndex)
                        }
                    }
                    retryRunnable = runnable
                    mainHandler.postDelayed(runnable, RETRY_BIND_DELAY_MS)
                    return
                }

                val failedAttempt = attemptPlan.getOrNull(attemptIndex) ?: attempt
                cleanupSession()
                onDiagnosticError(
                    SpeechDiagnosticError(
                        errorCode = error,
                        errorName = speechErrorCodeName(error),
                        engineLabel = failedAttempt.engineLabel,
                        attemptedLanguage = failedAttempt.languageTag
                    )
                )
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
                    onDiagnosticSuccess()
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
            onDiagnosticError(
                SpeechDiagnosticError(
                    errorCode = SpeechRecognizer.ERROR_CLIENT,
                    errorName = speechErrorCodeName(SpeechRecognizer.ERROR_CLIENT),
                    engineLabel = attempt.engineLabel,
                    attemptedLanguage = attempt.languageTag
                )
            )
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
        clearRetryRunnable()
        val activeRecognizer = recognizer
        if (activeRecognizer == null) {
            val fallbackDraft = lastPartialText.trim()
            cleanupSession()
            if (fallbackDraft.isNotEmpty()) {
                onDiagnosticSuccess()
                onFinalText(fallbackDraft)
            }
            return
        }
        phaseState.value = OfflineSpeechPhase.FINISHING
        rmsLevelState.floatValue = 0f
        scheduleFinishSafetyTimeout(activeToken)
        runCatching {
            activeRecognizer.stopListening()
        }.onFailure {
            val fallbackDraft = lastPartialText.trim()
            cleanupSession()
            if (fallbackDraft.isNotEmpty()) {
                onDiagnosticSuccess()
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
                onDiagnosticSuccess()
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
