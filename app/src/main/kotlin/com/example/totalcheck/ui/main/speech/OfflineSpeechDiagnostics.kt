package com.example.totalcheck.ui.main.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.totalcheck.data.preferences.VoiceInputSettings

private const val PROBE_TIMEOUT_MS = 3500L
private const val API33_DOWNLOAD_CLEANUP_DELAY_MS = 1400L
private const val SCHEDULED_REPROBE_DELAY_MS = 1600L
private const val ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS_COMPAT = 15

/**
 * Android 13+（API 33/34+）離線語音模型探測器、系統委派模型下載器與實機錯誤碼診斷狀態管理器。
 * - 全程純 IPC 委派系統語音服務（com.google.android.tts / com.google.android.as），
 *   TotalCheck 本身零 INTERNET 權限。
 */
internal class OfflineSpeechDiagnosticsController(
    private val context: Context
) {
    val supportsModelManagementApi: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    var supportByKey: Map<String, EngineSupportSnapshot> by mutableStateOf(emptyMap())
        private set

    var downloadState: SpeechModelDownloadState by mutableStateOf(SpeechModelDownloadState.Idle)
        private set

    var lastError: SpeechDiagnosticError? by mutableStateOf(null)
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var probeGeneration: Long = 0L
    private val activeProbeRecognizers = HashMap<String, SpeechRecognizer>()
    private val activeProbeTimeouts = HashMap<String, Runnable>()

    private var downloadGeneration: Long = 0L
    private var downloadRecognizer: SpeechRecognizer? = null
    private var downloadCleanupRunnable: Runnable? = null

    fun recordError(error: SpeechDiagnosticError) {
        lastError = error
    }

    fun clearError() {
        lastError = null
    }

    fun probeAll(availability: OfflineSpeechAvailability) {
        cancelActiveProbes()
        val generation = ++probeGeneration

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            supportByKey = emptyMap()
            return
        }

        val targets = ArrayList<Pair<String, DiscoveredSpeechService?>>()
        for (service in availability.discoveredServices) {
            targets.add(service.flattenedComponent to service)
        }
        if (availability.hasOnDeviceApi) {
            targets.add(OFFLINE_ON_DEVICE_PROBE_KEY to null)
        }

        if (targets.isEmpty()) {
            supportByKey = emptyMap()
            return
        }

        val initialMap = LinkedHashMap<String, EngineSupportSnapshot>(targets.size)
        for ((key, _) in targets) {
            val previous = supportByKey[key]
            initialMap[key] = (previous ?: EngineSupportSnapshot()).copy(isProbing = true)
        }
        supportByKey = initialMap

        for ((key, service) in targets) {
            probeSingleTargetApi33(
                generation = generation,
                key = key,
                service = service
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun probeSingleTargetApi33(
        generation: Long,
        key: String,
        service: DiscoveredSpeechService?
    ) {
        val recognizer = runCatching {
            if (service != null) {
                SpeechRecognizer.createSpeechRecognizer(context, service.toComponentName())
            } else {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }
        }.getOrNull()

        if (recognizer == null) {
            updateSnapshot(generation, key) {
                EngineSupportSnapshot(
                    probeErrorCode = SpeechRecognizer.ERROR_CLIENT,
                    isProbing = false
                )
            }
            return
        }

        activeProbeRecognizers[key] = recognizer
        val timeoutRunnable = Runnable {
            if (generation != probeGeneration) return@Runnable
            releaseProbeRecognizer(key)
            updateSnapshot(generation, key) { current ->
                current.copy(isProbing = false)
            }
        }
        activeProbeTimeouts[key] = timeoutRunnable
        mainHandler.postDelayed(timeoutRunnable, PROBE_TIMEOUT_MS)

        val intent = buildBaseOfflineIntent(languageTag = null)
        val invoked = runCatching {
            recognizer.checkRecognitionSupport(
                intent,
                mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                        if (generation != probeGeneration) {
                            runCatching { recognizer.destroy() }
                            return
                        }
                        releaseProbeRecognizer(key)
                        val installed = recognitionSupport.installedOnDeviceLanguages
                            .filter { it.isNotBlank() }
                            .distinct()
                        val pending = recognitionSupport.pendingOnDeviceLanguages
                            .filter { it.isNotBlank() }
                            .distinct()
                        val supported = recognitionSupport.supportedOnDeviceLanguages
                            .filter { it.isNotBlank() }
                            .distinct()
                        updateSnapshot(generation, key) {
                            EngineSupportSnapshot(
                                installedLanguages = installed,
                                pendingLanguages = pending,
                                supportedLanguages = supported,
                                probeErrorCode = null,
                                isProbing = false
                            )
                        }
                    }

                    override fun onError(error: Int) {
                        if (generation != probeGeneration) {
                            runCatching { recognizer.destroy() }
                            return
                        }
                        releaseProbeRecognizer(key)
                        updateSnapshot(generation, key) { current ->
                            current.copy(
                                probeErrorCode = error,
                                isProbing = false
                            )
                        }
                    }
                }
            )
        }.isSuccess

        if (!invoked) {
            releaseProbeRecognizer(key)
            updateSnapshot(generation, key) {
                EngineSupportSnapshot(
                    probeErrorCode = SpeechRecognizer.ERROR_CLIENT,
                    isProbing = false
                )
            }
        }
    }

    fun triggerModelDownload(
        availability: OfflineSpeechAvailability,
        settings: VoiceInputSettings,
        requestedTag: String
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        cancelActiveDownload()
        val generation = ++downloadGeneration

        val targetService = resolveDownloadTargetService(availability, settings, requestedTag)
        val targetKey = targetService?.flattenedComponent ?: OFFLINE_ON_DEVICE_PROBE_KEY
        val targetSnapshot = supportByKey[targetKey]
        val resolvedTag = resolveDownloadLanguageTag(
            requestedTag = requestedTag,
            supportedLanguages = targetSnapshot?.supportedLanguages.orEmpty()
        )

        val recognizer = runCatching {
            when {
                targetService != null -> {
                    SpeechRecognizer.createSpeechRecognizer(context, targetService.toComponentName())
                }
                availability.hasOnDeviceApi -> {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                }
                else -> {
                    SpeechRecognizer.createSpeechRecognizer(context)
                }
            }
        }.getOrNull()

        if (recognizer == null) {
            downloadState = SpeechModelDownloadState.Failed(
                languageTag = resolvedTag,
                errorCode = SpeechRecognizer.ERROR_CLIENT
            )
            return
        }

        downloadRecognizer = recognizer
        val intent = buildBaseOfflineIntent(languageTag = resolvedTag)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            triggerModelDownloadApi34(
                generation = generation,
                recognizer = recognizer,
                intent = intent,
                resolvedTag = resolvedTag,
                availability = availability
            )
        } else {
            triggerModelDownloadApi33(
                generation = generation,
                recognizer = recognizer,
                intent = intent,
                resolvedTag = resolvedTag,
                availability = availability
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun triggerModelDownloadApi34(
        generation: Long,
        recognizer: SpeechRecognizer,
        intent: Intent,
        resolvedTag: String,
        availability: OfflineSpeechAvailability
    ) {
        downloadState = SpeechModelDownloadState.Downloading(
            languageTag = resolvedTag,
            progressPercent = 0
        )

        val invoked = runCatching {
            recognizer.triggerModelDownload(
                intent,
                mainExecutor,
                object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) {
                        if (generation != downloadGeneration) return
                        downloadState = SpeechModelDownloadState.Downloading(
                            languageTag = resolvedTag,
                            progressPercent = completedPercent.coerceIn(0, 100)
                        )
                    }

                    override fun onSuccess() {
                        if (generation != downloadGeneration) return
                        releaseDownloadRecognizer()
                        downloadState = SpeechModelDownloadState.Completed(resolvedTag)
                        probeAll(availability)
                    }

                    override fun onScheduled() {
                        if (generation != downloadGeneration) return
                        releaseDownloadRecognizer()
                        downloadState = SpeechModelDownloadState.Scheduled(resolvedTag)
                        scheduleDelayedReprobe(generation, availability, SCHEDULED_REPROBE_DELAY_MS)
                    }

                    override fun onError(error: Int) {
                        if (generation != downloadGeneration) return
                        // 若系統服務不支援監聽進度（ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS = 15），
                        // 降級改以無監聽器單參數 API 觸發系統背景排程下載。
                        if (error == ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS_COMPAT) {
                            triggerModelDownloadApi33(
                                generation = generation,
                                recognizer = recognizer,
                                intent = intent,
                                resolvedTag = resolvedTag,
                                availability = availability
                            )
                            return
                        }
                        releaseDownloadRecognizer()
                        downloadState = SpeechModelDownloadState.Failed(
                            languageTag = resolvedTag,
                            errorCode = error
                        )
                    }
                }
            )
        }.isSuccess

        if (!invoked) {
            releaseDownloadRecognizer()
            downloadState = SpeechModelDownloadState.Failed(
                languageTag = resolvedTag,
                errorCode = SpeechRecognizer.ERROR_CLIENT
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun triggerModelDownloadApi33(
        generation: Long,
        recognizer: SpeechRecognizer,
        intent: Intent,
        resolvedTag: String,
        availability: OfflineSpeechAvailability
    ) {
        val invoked = runCatching {
            recognizer.triggerModelDownload(intent)
        }.isSuccess

        if (!invoked) {
            releaseDownloadRecognizer()
            downloadState = SpeechModelDownloadState.Failed(
                languageTag = resolvedTag,
                errorCode = SpeechRecognizer.ERROR_CLIENT
            )
            return
        }

        downloadState = SpeechModelDownloadState.Scheduled(resolvedTag)
        val cleanup = Runnable {
            if (generation != downloadGeneration) return@Runnable
            releaseDownloadRecognizer()
            probeAll(availability)
        }
        downloadCleanupRunnable = cleanup
        mainHandler.postDelayed(cleanup, API33_DOWNLOAD_CLEANUP_DELAY_MS)
    }

    private fun resolveDownloadTargetService(
        availability: OfflineSpeechAvailability,
        settings: VoiceInputSettings,
        requestedTag: String
    ): DiscoveredSpeechService? {
        val explicit = settings.preferredServiceComponent
            ?.takeIf { it.isNotBlank() }
            ?.let { target -> availability.discoveredServices.firstOrNull { it.flattenedComponent == target } }
        if (explicit != null) return explicit

        // 優先選擇實測回報支援該語系的服務（例如 com.google.android.tts）
        val supportingService = availability.discoveredServices.firstOrNull { service ->
            val snapshot = supportByKey[service.flattenedComponent] ?: return@firstOrNull false
            snapshot.supportedLanguages.isNotEmpty() &&
                isLanguageFamilyInstalled(requestedTag, snapshot.supportedLanguages)
        }
        if (supportingService != null) return supportingService

        val nonErrorService = availability.discoveredServices.firstOrNull { service ->
            val snapshot = supportByKey[service.flattenedComponent]
            snapshot != null && snapshot.probeErrorCode == null
        }
        return nonErrorService ?: availability.discoveredServices.firstOrNull()
    }

    private fun buildBaseOfflineIntent(languageTag: String?): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (!languageTag.isNullOrBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            }
        }
    }

    private fun updateSnapshot(
        generation: Long,
        key: String,
        transform: (EngineSupportSnapshot) -> EngineSupportSnapshot
    ) {
        if (generation != probeGeneration) return
        val next = LinkedHashMap(supportByKey)
        val current = next[key] ?: EngineSupportSnapshot()
        next[key] = transform(current)
        supportByKey = next
    }

    private fun scheduleDelayedReprobe(
        generation: Long,
        availability: OfflineSpeechAvailability,
        delayMs: Long
    ) {
        downloadCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (generation == downloadGeneration) {
                probeAll(availability)
            }
        }
        downloadCleanupRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun releaseProbeRecognizer(key: String) {
        activeProbeTimeouts.remove(key)?.let { mainHandler.removeCallbacks(it) }
        activeProbeRecognizers.remove(key)?.let { rec ->
            runCatching { rec.destroy() }
        }
    }

    private fun cancelActiveProbes() {
        for (runnable in activeProbeTimeouts.values) {
            mainHandler.removeCallbacks(runnable)
        }
        activeProbeTimeouts.clear()
        for (rec in activeProbeRecognizers.values) {
            runCatching { rec.destroy() }
        }
        activeProbeRecognizers.clear()
    }

    private fun releaseDownloadRecognizer() {
        downloadCleanupRunnable?.let { mainHandler.removeCallbacks(it) }
        downloadCleanupRunnable = null
        val rec = downloadRecognizer
        downloadRecognizer = null
        if (rec != null) {
            runCatching { rec.destroy() }
        }
    }

    private fun cancelActiveDownload() {
        downloadGeneration++
        releaseDownloadRecognizer()
    }

    fun dispose() {
        probeGeneration++
        cancelActiveProbes()
        cancelActiveDownload()
    }
}

@Composable
internal fun rememberOfflineSpeechDiagnosticsController(
    availability: OfflineSpeechAvailability
): OfflineSpeechDiagnosticsController {
    val context = LocalContext.current
    val controller = remember(context) {
        OfflineSpeechDiagnosticsController(context.applicationContext)
    }

    LaunchedEffect(controller, availability) {
        controller.probeAll(availability)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.dispose()
        }
    }

    return controller
}
