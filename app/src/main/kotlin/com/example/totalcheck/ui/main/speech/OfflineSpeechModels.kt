package com.example.totalcheck.ui.main.speech

import android.content.ComponentName
import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.preferences.VoiceInputMode
import java.util.Locale

internal const val OFFLINE_ON_DEVICE_PROBE_KEY = "__system_on_device__"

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
