package com.example.totalcheck.ui.main.tactile

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.example.totalcheck.data.preferences.SoundSettings
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 全域設定面板「操作音效」卡片開啟各開關時的即時試聽類型。
 */
internal enum class SoundPreviewGroup {
    Master,
    UiClicks,
    ListAndDrag,
    HoldAndWheel,
}

/**
 * 全 App 操作音效低延遲播放引擎（純離線 `SoundPool` + `USAGE_ASSISTANCE_SONIFICATION`）。
 *
 * 設計重點：
 * 1. **完全獨立於觸覺震動設定**：關閉觸覺回饋不會靜音音效，關閉音效也不會影響震動。
 * 2. **自動尊重系統靜音與震動模式**：當 `AudioManager.ringerMode != RINGER_MODE_NORMAL` 時自動靜音。
 * 3. **完全跟隨系統音量**：不提供 App 內音量檔位，僅於 [SoundEffectCatalog] 內平衡各語意音效的相對響度。
 * 4. **可替換資源介面**：優先載入 `SoundEffectSpec.rawResId`（`res/raw`），為 `null` 時於 `Dispatchers.IO`
 *    生成並快取溫潤清脆 PCM WAV 至 `cacheDir/tactile_sfx_v1/` 後預載入 `SoundPool`。
 * 5. **單語意防抖節流**：高頻操作（拖曳換位、滾輪刻度、連點）具備毫秒級冷卻，避免音效重疊或過度干擾。
 */
@Stable
internal class TactileSounds(context: Context) {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var settings: SoundSettings = SoundSettings()

    @Volatile
    private var released: Boolean = false

    private val poolLock = Any()

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds = ConcurrentHashMap<SoundEffectId, Int>()
    private val loadedSoundIds = ConcurrentHashMap<Int, Boolean>()
    private val lastPlayedAtMs = LongArray(SoundEffectId.entries.size) { 0L }

    @Volatile
    private var suppressModalCloseUntilMs: Long = 0L

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedSoundIds[sampleId] = true
            }
        }
        preloadAllSoundsAsync()
    }

    private fun preloadAllSoundsAsync() {
        scope.launch {
            val cacheDir = File(appContext.cacheDir, SoundEffectCatalog.CACHE_SUBDIR)
            runCatching {
                if (!cacheDir.exists()) {
                    cacheDir.mkdirs()
                }
            }
            for (effectId in SoundEffectId.entries) {
                if (released) return@launch
                val spec = SoundEffectCatalog.specOf(effectId)
                val loadedId = runCatching {
                    val resId = spec.rawResId
                    if (resId != null) {
                        synchronized(poolLock) {
                            if (released) 0 else soundPool.load(appContext, resId, spec.priority)
                        }
                    } else {
                        val fileName = "${spec.fileKey}_${spec.synthRecipe.cacheSignature()}.wav"
                        val wavFile = File(cacheDir, fileName)
                        if (!wavFile.exists() || wavFile.length() <= 44L) {
                            val wavBytes = SoundEffectCatalog.renderWavBytes(spec.synthRecipe)
                            val tmpFile = File(cacheDir, "$fileName.tmp")
                            tmpFile.writeBytes(wavBytes)
                            if (!tmpFile.renameTo(wavFile)) {
                                tmpFile.copyTo(wavFile, overwrite = true)
                                tmpFile.delete()
                            }
                        }
                        synchronized(poolLock) {
                            if (released) 0 else soundPool.load(wavFile.absolutePath, spec.priority)
                        }
                    }
                }.getOrDefault(0)

                if (loadedId > 0 && !released) {
                    soundIds[effectId] = loadedId
                }
            }
        }
    }

    fun release() {
        val shouldRelease = synchronized(poolLock) {
            if (released) {
                false
            } else {
                released = true
                runCatching { soundPool.release() }
                true
            }
        }
        if (!shouldRelease) return
        scope.cancel()
        soundIds.clear()
        loadedSoundIds.clear()
    }

    private fun isSystemAudible(): Boolean {
        val am = audioManager ?: return true
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    private fun isGroupEnabled(group: SoundEffectGroup, current: SoundSettings): Boolean {
        return when (group) {
            SoundEffectGroup.UI_CLICKS -> current.effectiveUiClicks
            SoundEffectGroup.LIST_AND_DRAG -> current.effectiveListAndDrag
            SoundEffectGroup.HOLD_AND_WHEEL -> current.effectiveHoldAndWheel
        }
    }

    private fun playInternal(
        effectId: SoundEffectId,
        bypassSettingsCheck: Boolean = false,
        bypassCooldown: Boolean = false,
        volumeMultiplier: Float = 1.0f,
        rateMultiplier: Float = 1.0f,
    ) {
        if (released) return
        if (!isSystemAudible()) return
        val spec = SoundEffectCatalog.specOf(effectId)
        if (!bypassSettingsCheck && !isGroupEnabled(spec.group, settings)) return

        val now = SystemClock.uptimeMillis()
        val ordinal = effectId.ordinal
        val lastAt = lastPlayedAtMs[ordinal]
        if (!bypassCooldown && spec.cooldownMs > 0L && (now - lastAt) < spec.cooldownMs) {
            return
        }
        lastPlayedAtMs[ordinal] = now

        val sampleId = soundIds[effectId] ?: return
        if (loadedSoundIds[sampleId] != true) return

        val volume = (spec.defaultVolume * volumeMultiplier).coerceIn(0.02f, 1.0f)
        val rate = (spec.defaultRate * rateMultiplier).coerceIn(0.5f, 2.0f)
        synchronized(poolLock) {
            if (!released) {
                runCatching {
                    soundPool.play(sampleId, volume, volume, spec.priority, 0, rate)
                }
            }
        }
    }

    // ── 語意化播放方法 ───────────────────────────────────────────────────────

    fun playUiClick() {
        playInternal(SoundEffectId.UI_CLICK)
    }

    fun playTabSwitch(fromListSwipe: Boolean = false) {
        val enabled = if (fromListSwipe) {
            settings.effectiveListAndDrag
        } else {
            settings.effectiveUiClicks
        }
        if (!enabled) return
        playInternal(
            effectId = SoundEffectId.TAB_SWITCH,
            bypassSettingsCheck = true,
            bypassCooldown = false,
            volumeMultiplier = if (fromListSwipe) 0.88f else 1.0f,
            rateMultiplier = if (fromListSwipe) 0.96f else 1.0f,
        )
    }

    fun playUiToggle() {
        playInternal(SoundEffectId.UI_TOGGLE)
    }

    fun playItemAdd() {
        suppressModalCloseUntilMs = SystemClock.uptimeMillis() + 180L
        playInternal(SoundEffectId.ITEM_ADD)
    }

    fun playModalOpen() {
        playInternal(SoundEffectId.MODAL_OPEN)
    }

    fun playModalClose() {
        if (SystemClock.uptimeMillis() < suppressModalCloseUntilMs) return
        playInternal(SoundEffectId.MODAL_CLOSE)
    }

    fun playDestructiveConfirm() {
        suppressModalCloseUntilMs = SystemClock.uptimeMillis() + 180L
        playInternal(SoundEffectId.DESTRUCTIVE_CONFIRM)
    }

    fun playErrorAlert() {
        playInternal(SoundEffectId.ERROR_ALERT)
    }

    fun playVoiceStart() {
        playInternal(SoundEffectId.VOICE_START)
    }

    fun playVoiceStop() {
        playInternal(SoundEffectId.VOICE_STOP)
    }

    fun playAllCompleted() {
        playInternal(SoundEffectId.ALL_COMPLETED)
    }

    fun playDragPickup() {
        playInternal(SoundEffectId.DRAG_PICKUP)
    }

    fun playDragReorderSwap() {
        playInternal(SoundEffectId.DRAG_SWAP_TICK)
    }

    fun playDragDrop() {
        playInternal(SoundEffectId.DRAG_DROP)
    }

    fun playHoldChargeComplete() {
        playInternal(SoundEffectId.HOLD_CHARGE_COMPLETE)
    }

    fun playWheelTick() {
        playInternal(SoundEffectId.WHEEL_TICK)
    }

    /**
     * 全域設定面板「操作音效」開啟總開關或各分組開關時的即時預覽回饋。
     * 直接透過 `bypassSettingsCheck = true` 播放，避免 DataStore 非同步寫入尚未回傳時吞音。
     */
    fun playGroupEnablePreview(group: SoundPreviewGroup) {
        when (group) {
            SoundPreviewGroup.Master -> playInternal(
                effectId = SoundEffectId.UI_TOGGLE,
                bypassSettingsCheck = true,
                bypassCooldown = true,
            )
            SoundPreviewGroup.UiClicks -> playInternal(
                effectId = SoundEffectId.UI_CLICK,
                bypassSettingsCheck = true,
                bypassCooldown = true,
            )
            SoundPreviewGroup.ListAndDrag -> playInternal(
                effectId = SoundEffectId.ITEM_ADD,
                bypassSettingsCheck = true,
                bypassCooldown = true,
            )
            SoundPreviewGroup.HoldAndWheel -> playInternal(
                effectId = SoundEffectId.HOLD_CHARGE_COMPLETE,
                bypassSettingsCheck = true,
                bypassCooldown = true,
            )
        }
    }

    /**
     * 關閉音效開關瞬間播放極輕柔和收尾音（仍尊重系統靜音／震動模式）。
     */
    fun playGroupToggleOffFeedback() {
        playInternal(
            effectId = SoundEffectId.MODAL_CLOSE,
            bypassSettingsCheck = true,
            bypassCooldown = true,
            volumeMultiplier = 0.72f,
            rateMultiplier = 1.08f,
        )
    }
}

internal val LocalSoundSettings = compositionLocalOf { SoundSettings() }
internal val LocalTactileSounds = staticCompositionLocalOf<TactileSounds?> { null }

@Composable
internal fun ProvideTactileSounds(
    settings: SoundSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val sounds = remember(context) { TactileSounds(context) }
    sounds.settings = settings
    DisposableEffect(sounds) {
        onDispose {
            sounds.release()
        }
    }
    CompositionLocalProvider(
        LocalSoundSettings provides settings,
        LocalTactileSounds provides sounds,
        content = content
    )
}

@Composable
internal fun rememberTactileSounds(): TactileSounds {
    val provided = LocalTactileSounds.current
    if (provided != null) {
        return provided
    }
    val context = LocalContext.current
    val settings = LocalSoundSettings.current
    val fallback = remember(context) { TactileSounds(context) }
    fallback.settings = settings
    DisposableEffect(fallback) {
        onDispose {
            fallback.release()
        }
    }
    return fallback
}
