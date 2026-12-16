package com.example.totalcheck.ui.main.speech

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.data.preferences.AppLanguage
import java.util.Locale

private const val PKG_GOOGLE_SPEECH_SERVICES = "com.google.android.tts"
private const val PKG_ANDROID_SYSTEM_INTELLIGENCE = "com.google.android.as"
private const val PKG_GOOGLE_APP = "com.google.android.googlequicksearchbox"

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
