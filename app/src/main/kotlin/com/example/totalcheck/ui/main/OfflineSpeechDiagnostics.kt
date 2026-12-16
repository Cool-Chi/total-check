package com.example.totalcheck.ui.main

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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.VoiceInputSettings
import java.util.Locale

internal const val OFFLINE_ON_DEVICE_PROBE_KEY = "__system_on_device__"
private const val PROBE_TIMEOUT_MS = 3500L
private const val API33_DOWNLOAD_CLEANUP_DELAY_MS = 1400L
private const val SCHEDULED_REPROBE_DELAY_MS = 1600L
private const val ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS_COMPAT = 15

@Immutable
internal data class EngineSupportSnapshot(
    val installedLanguages: List<String> = emptyList(),
    val pendingLanguages: List<String> = emptyList(),
    val supportedLanguages: List<String> = emptyList(),
    val probeErrorCode: Int? = null,
    val isProbing: Boolean = false
)

@Immutable
internal sealed interface SpeechModelDownloadState {
    data object Idle : SpeechModelDownloadState
    data class Downloading(val languageTag: String, val progressPercent: Int) : SpeechModelDownloadState
    data class Scheduled(val languageTag: String) : SpeechModelDownloadState
    data class Completed(val languageTag: String) : SpeechModelDownloadState
    data class Failed(val languageTag: String, val errorCode: Int) : SpeechModelDownloadState
}

@Immutable
internal data class SpeechDiagnosticError(
    val errorCode: Int,
    val errorName: String,
    val engineLabel: String,
    val attemptedLanguage: String?
)

internal fun speechErrorCodeName(code: Int): String = when (code) {
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
    SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
    SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
    SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
    SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
    SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
    10 -> "ERROR_TOO_MANY_REQUESTS"
    11 -> "ERROR_SERVER_DISCONNECTED"
    12 -> "ERROR_LANGUAGE_NOT_SUPPORTED"
    13 -> "ERROR_LANGUAGE_UNAVAILABLE"
    14 -> "ERROR_CANNOT_CHECK_SUPPORT"
    15 -> "ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"
    else -> "ERROR_$code"
}

/**
 * 依據引擎實際回報的已安裝 BCP-47 語系清單，智慧對齊與當前 App 語系最相符的精確標籤。
 * 可化解 Google 語音服務以 cmn-Hant-TW / zh-Hant-TW / zh-TW / zh-CN 等不同格式註冊離線模型所造成的誤拒。
 */
internal fun resolveMatchingInstalledLanguage(
    appLanguage: AppLanguage,
    installedLanguages: List<String>
): String? {
    if (installedLanguages.isEmpty()) return null

    fun findExact(tag: String): String? =
        installedLanguages.firstOrNull { it.equals(tag, ignoreCase = true) }

    fun findByPrefix(vararg prefixes: String): String? =
        installedLanguages.firstOrNull { candidate ->
            val lower = candidate.lowercase(Locale.ROOT)
            prefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix-") }
        }

    val preferredOrder: List<String> = when (appLanguage) {
        AppLanguage.ZH_HANT -> listOf(
            "zh-TW", "cmn-Hant-TW", "zh-Hant-TW", "zh-Hant",
            "zh-HK", "yue-Hant-HK", "zh-CN", "cmn-Hans-CN", "zh-Hans-CN"
        )
        AppLanguage.EN -> listOf("en-US", "en-GB", "en-AU", "en-CA")
        AppLanguage.SYSTEM -> {
            val sysLocale = Locale.getDefault()
            val sysTag = sysLocale.toLanguageTag()
            val list = ArrayList<String>(8)
            if (sysTag.isNotBlank()) list.add(sysTag)
            if (sysLocale.language.equals("zh", ignoreCase = true)) {
                val isTraditional = sysLocale.script.equals("Hant", ignoreCase = true) ||
                    sysLocale.country.equals("TW", ignoreCase = true) ||
                    sysLocale.country.equals("HK", ignoreCase = true) ||
                    sysLocale.country.equals("MO", ignoreCase = true)
                if (isTraditional) {
                    list.addAll(listOf("zh-TW", "cmn-Hant-TW", "zh-Hant-TW", "zh-Hant", "zh-CN", "cmn-Hans-CN"))
                } else {
                    list.addAll(listOf("zh-CN", "cmn-Hans-CN", "zh-Hans-CN", "zh-TW", "cmn-Hant-TW"))
                }
            } else if (sysLocale.language.equals("en", ignoreCase = true)) {
                list.addAll(listOf("en-US", "en-GB"))
            }
            list
        }
    }

    for (tag in preferredOrder) {
        findExact(tag)?.let { return it }
    }

    when (appLanguage) {
        AppLanguage.ZH_HANT -> {
            findByPrefix("cmn-hant", "zh-hant", "zh", "cmn")?.let { return it }
            findByPrefix("en")?.let { return it }
        }
        AppLanguage.EN -> {
            findByPrefix("en")?.let { return it }
        }
        AppLanguage.SYSTEM -> {
            val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
            if (sysLang == "zh") {
                findByPrefix("zh", "cmn")?.let { return it }
            } else if (sysLang.isNotBlank()) {
                findByPrefix(sysLang)?.let { return it }
            }
            findByPrefix("en")?.let { return it }
        }
    }

    return installedLanguages.firstOrNull()
}

/**
 * 將使用者點選下載的快捷語系（zh-TW / zh-CN / en-US）對應為目標引擎實際支援清單中的精確語系代碼。
 */
internal fun resolveDownloadLanguageTag(
    requestedTag: String,
    supportedLanguages: List<String>
): String {
    if (supportedLanguages.isEmpty()) return requestedTag

    fun findExact(tag: String): String? =
        supportedLanguages.firstOrNull { it.equals(tag, ignoreCase = true) }

    findExact(requestedTag)?.let { return it }

    val aliases = when (requestedTag.lowercase(Locale.ROOT)) {
        "zh-tw" -> listOf("cmn-Hant-TW", "zh-Hant-TW", "zh-Hant", "zh-TW", "zh-HK")
        "zh-cn" -> listOf("cmn-Hans-CN", "zh-Hans-CN", "zh-Hans", "zh-CN")
        "en-us" -> listOf("en-US", "en-GB", "en")
        else -> emptyList()
    }
    for (alias in aliases) {
        findExact(alias)?.let { return it }
    }

    val prefix = requestedTag.substringBefore('-').lowercase(Locale.ROOT)
    if (prefix == "zh") {
        val isTraditional = requestedTag.contains("TW", ignoreCase = true) ||
            requestedTag.contains("Hant", ignoreCase = true)
        val filtered = supportedLanguages.firstOrNull { candidate ->
            val lower = candidate.lowercase(Locale.ROOT)
            if (isTraditional) {
                lower.contains("hant") || lower.endsWith("-tw")
            } else {
                lower.contains("hans") || lower.endsWith("-cn")
            }
        }
        if (filtered != null) return filtered
    } else if (prefix.isNotBlank()) {
        supportedLanguages.firstOrNull { candidate ->
            candidate.lowercase(Locale.ROOT).startsWith("$prefix-")
        }?.let { return it }
    }

    return requestedTag
}

/**
 * 判斷某一快捷語系（zh-TW / zh-CN / en-US）是否已存在於指定的已安裝離線語系清單中。
 */
internal fun isLanguageFamilyInstalled(
    requestedTag: String,
    installedLanguages: List<String>
): Boolean {
    if (installedLanguages.isEmpty()) return false
    val lowerSet = installedLanguages.map { it.lowercase(Locale.ROOT) }
    return when (requestedTag.lowercase(Locale.ROOT)) {
        "zh-tw" -> lowerSet.any {
            it == "zh-tw" || it == "cmn-hant-tw" || it == "zh-hant-tw" || it == "zh-hant"
        }
        "zh-cn" -> lowerSet.any {
            it == "zh-cn" || it == "cmn-hans-cn" || it == "zh-hans-cn" || it == "zh-hans"
        }
        "en-us" -> lowerSet.any { it == "en-us" || it.startsWith("en-") || it == "en" }
        else -> lowerSet.any { it.equals(requestedTag, ignoreCase = true) }
    }
}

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
