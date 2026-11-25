package com.example.totalcheck.ui.main

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.example.totalcheck.data.preferences.HapticIntensity
import com.example.totalcheck.data.preferences.HapticSettings
import java.lang.ref.WeakReference

/**
 * 統一按鈕／互動元件之點擊觸覺層級：
 * - [LightClick]：一般短按按鈕、篩選與彈窗按鈕的清脆點擊回饋
 * - [TabSwitch]：清單頁籤切換、資訊卡設定頁切換與水平滑頁的段落切換感
 * - [ToggleConfirm]：勾選、開關、篩選狀態切換、重置／儲存確認
 * - [DestructiveConfirm]：刪除確認、兩段式覆蓋武裝等警示確認
 * - [None]：由外層手勢（如長按蓄力或自訂邏輯）自行管理，或靜音按鈕
 */
enum class TactileClickFeedback {
    LightClick,
    TabSwitch,
    ToggleConfirm,
    DestructiveConfirm,
    None
}

/**
 * 預覽回饋對應分組（於全域設定面板將開關由關切開時即時試震）。
 */
internal enum class HapticPreviewGroup {
    Master,
    UiClicks,
    ListAndDrag,
    HoldAndWheel
}

/**
 * 預先配置的單一強度檔位完整震動波形庫（全程不可變，執行期零物件分配）。
 */
private class TierEffectBank(
    val uiClick: VibrationEffect?,
    val tabSwitch: VibrationEffect?,
    val uiToggle: VibrationEffect?,
    val destructiveConfirm: VibrationEffect?,
    val errorShake: VibrationEffect?,
    val allCompleted: VibrationEffect?,
    val listScrollDetent: VibrationEffect?,
    val listBoundaryThud: VibrationEffect?,
    val dragPickup: VibrationEffect?,
    val dragReorderSwap: VibrationEffect?,
    val dragDrop: VibrationEffect?,
    val holdChargePulses: Array<VibrationEffect?>,
    val holdChargeComplete: VibrationEffect?,
    val wheelTick: VibrationEffect?,
    val intensityPreview: VibrationEffect?,
    val toggleOffTick: VibrationEffect?
)

/**
 * 全應用程式統一硬體觸覺震動混合引擎（系統全域手勢級短促、零餘震段落感）：
 * 1. **View 系統手勢直通通道**：於 [ProvideTactileHaptics] 透過 [WeakReference] 綁定 [LocalView]，
 *    針對 `GENTLE`／`STANDARD` 核心互動直通 OEM 主動煞車系統手勢波形（帶 [HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING]），
 *    若系統全域觸控震動關閉則自動無縫回退至 `Vibrator` 觸控通道，確保仍嚴格獨立依 App 內 [HapticSettings] 運作。
 * 2. **三順位零拖尾波形分派**：
 *    - 第一順位：API 30+ 硬體原語組合（僅當目標原語 `areAllPrimitivesSupported == true`）。
 *    - 第二順位：API 29+ 預定義主動煞車波形 [VibrationEffect.createPredefined]（不被 `hasAmplitudeControl` 跳過）。
 *    - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰脈衝（160..255），徹底消除長方波餘震。
 * 3. **充足煞車靜音間隔（45–65ms）**：所有雙段／三段組合拉開靜音煞停空檔，確保段落分明不糊成一團。
 * 4. **搶佔式 `vibrator.cancel()`**：連續快速點擊（`< 60ms`）與高優先權事件先切斷殘餘佇列再擊發，杜絕波形重疊。
 */
@Stable
internal class TactileHaptics(context: Context) {
    private val appContext: Context = context.applicationContext

    @Volatile
    var settings: HapticSettings = HapticSettings()

    @Volatile
    private var hostViewRef: WeakReference<View>? = null

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true
    private val hasAmplitudeControl: Boolean = hasVibrator && runCatching {
        vibrator?.hasAmplitudeControl() == true
    }.getOrDefault(false)

    private val supportsClick: Boolean = checkPrimitiveSupport(VibrationEffect.Composition.PRIMITIVE_CLICK)
    private val supportsTick: Boolean = checkPrimitiveSupport(VibrationEffect.Composition.PRIMITIVE_TICK)
    private val supportsLowTick: Boolean = checkPrimitiveSupport(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
    private val supportsThud: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        checkPrimitiveSupport(VibrationEffect.Composition.PRIMITIVE_THUD)

    private val touchVibrationAttributes: VibrationAttributes? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_TOUCH)
                    .build()
            }.getOrNull()
        } else {
            null
        }

    @Suppress("DEPRECATION")
    private val legacyAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .build()

    // 三段強度各自預先配置（啟動期建立一次，執行期直接 O(1) 讀取）
    private val gentleBank: TierEffectBank = buildGentleBank()
    private val standardBank: TierEffectBank = buildStandardBank()
    private val firmBank: TierEffectBank = buildFirmBank()

    // 優先權搶佔狀態與各高頻事件冷卻時間戳
    private var lastActionUptimeMs: Long = 0L
    private var lastActionPriority: Int = 0
    private var lastEmitUptimeMs: Long = 0L
    private var lastScrollDetentUptimeMs: Long = 0L
    private var lastBoundaryThudUptimeMs: Long = 0L
    private var lastDragSwapUptimeMs: Long = 0L
    private var lastHoldPulseUptimeMs: Long = 0L
    private var lastWheelTickUptimeMs: Long = 0L

    /**
     * 以 [WeakReference] 綁定宿主 [View]，供直通系統全域手勢觸覺通道使用。
     * - [force] = `true`（由 [ProvideTactileHaptics] 呼叫）時直接更新為根視圖。
     * - [force] = `false` 時僅在目前無有效附加視圖時補綁，避免彈窗／Popup 暫態視圖覆蓋主視圖。
     */
    fun attachView(view: View?, force: Boolean = false) {
        if (view == null) return
        val current = hostViewRef?.get()
        if (current === view) return
        if (force || current == null || !current.isAttachedToWindow) {
            hostViewRef = WeakReference(view)
        }
    }

    private fun isSystemTouchHapticsEnabled(): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }

    /**
     * 透過宿主 [View.performHapticFeedback] 直通系統全域手勢波形通道（帶 [HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING]）。
     * 若 API 33+ 系統全域觸控震動關閉或無有效宿主視圖則回傳 `false`，由呼叫端自動無縫回退至 `Vibrator` 主動煞車波形。
     */
    fun performViewHaptic(constant: Int): Boolean {
        val view = hostViewRef?.get()?.takeIf { it.isAttachedToWindow } ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isSystemTouchHapticsEnabled()) {
            return false
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        } else {
            @Suppress("DEPRECATION")
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        }
        val performed = runCatching {
            view.performHapticFeedback(constant, flags)
        }.getOrDefault(false)
        if (performed) {
            lastEmitUptimeMs = SystemClock.uptimeMillis()
        }
        return performed
    }

    private fun bankFor(intensity: HapticIntensity): TierEffectBank = when (intensity) {
        HapticIntensity.GENTLE -> gentleBank
        HapticIntensity.STANDARD -> standardBank
        HapticIntensity.FIRM -> firmBank
    }

    private fun currentBank(): TierEffectBank = bankFor(settings.intensity)

    private fun checkPrimitiveSupport(primitiveId: Int): Boolean {
        val vib = vibrator ?: return false
        if (!hasVibrator || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            vib.areAllPrimitivesSupported(primitiveId)
        }.getOrDefault(false)
    }

    private fun composeSingle(primitiveId: Int, scale: Float): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            VibrationEffect.startComposition()
                .addPrimitive(primitiveId, scale.coerceIn(0.05f, 1.0f))
                .compose()
        }.getOrNull()
    }

    private fun composeDual(
        firstId: Int,
        firstScale: Float,
        delayMs: Int,
        secondId: Int,
        secondScale: Float
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            VibrationEffect.startComposition()
                .addPrimitive(firstId, firstScale.coerceIn(0.05f, 1.0f))
                .addPrimitive(secondId, secondScale.coerceIn(0.05f, 1.0f), delayMs.coerceAtLeast(0))
                .compose()
        }.getOrNull()
    }

    private fun composeTriple(
        firstId: Int,
        firstScale: Float,
        delay1Ms: Int,
        secondId: Int,
        secondScale: Float,
        delay2Ms: Int,
        thirdId: Int,
        thirdScale: Float
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            VibrationEffect.startComposition()
                .addPrimitive(firstId, firstScale.coerceIn(0.05f, 1.0f))
                .addPrimitive(secondId, secondScale.coerceIn(0.05f, 1.0f), delay1Ms.coerceAtLeast(0))
                .addPrimitive(thirdId, thirdScale.coerceIn(0.05f, 1.0f), delay2Ms.coerceAtLeast(0))
                .compose()
        }.getOrNull()
    }

    private fun predefinedOrNull(effectId: Int): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching { VibrationEffect.createPredefined(effectId) }.getOrNull()
    }

    /**
     * 單段波形回退鏈：
     * - 第二順位：API 29+ [VibrationEffect.createPredefined] OEM 主動煞車波形（絕不被 `hasAmplitudeControl` 跳過）。
     * - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰脈衝（160..255），徹底消除長方波拖尾。
     */
    private fun oneShotFallback(
        predefinedEffectId: Int?,
        ampDurationMs: Long,
        amplitude: Int,
        ermDurationMs: Long
    ): VibrationEffect? {
        if (!hasVibrator) return null
        if (predefinedEffectId != null) {
            predefinedOrNull(predefinedEffectId)?.let { return it }
        }
        val crispAmpMs = ampDurationMs.coerceIn(MIN_CRISP_ONESHOT_MS, MAX_CRISP_ONESHOT_MS)
        if (hasAmplitudeControl) {
            return VibrationEffect.createOneShot(
                crispAmpMs,
                amplitude.coerceIn(MIN_CRISP_AMPLITUDE, 255)
            )
        }
        val crispErmMs = ermDurationMs.coerceIn(MIN_CRISP_ONESHOT_MS, MAX_CRISP_ONESHOT_MS)
        return VibrationEffect.createOneShot(crispErmMs, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    /**
     * 多段波形回退鏈：
     * - 第二順位：API 29+ [VibrationEffect.createPredefined] 主動煞車波形（絕不被 `hasAmplitudeControl` 跳過）。
     * - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰搭配 45–65ms 煞車靜音間隔。
     */
    private fun waveformFallback(
        predefinedEffectId: Int?,
        ampTimings: LongArray,
        amplitudes: IntArray,
        ermTimings: LongArray
    ): VibrationEffect? {
        if (!hasVibrator) return null
        if (predefinedEffectId != null) {
            predefinedOrNull(predefinedEffectId)?.let { return it }
        }
        if (hasAmplitudeControl) {
            return runCatching {
                VibrationEffect.createWaveform(ampTimings, amplitudes, -1)
            }.getOrNull()
        }
        return runCatching {
            VibrationEffect.createWaveform(ermTimings, -1)
        }.getOrNull()
    }

    // ─── 檔位 1：輕柔（GENTLE）— 短促細膩、零拖尾 ───

    private fun buildGentleBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        val uiClick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.40f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 165,
                ermDurationMs = 5L
            )
        }

        val tabSwitch = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.58f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.48f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 5L,
                amplitude = 178,
                ermDurationMs = 5L
            )
        }

        val uiToggle = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.56f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.68f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 190,
                ermDurationMs = 6L
            )
        }

        val destructiveConfirm = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.64f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.74f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 210,
                ermDurationMs = 7L
            )
        }

        val errorShake = when {
            supportsLowTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.66f,
                50,
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.78f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.60f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 5L, 50L, 6L),
                amplitudes = intArrayOf(0, 178, 0, 205),
                ermTimings = longArrayOf(0L, 5L, 50L, 6L)
            )
        }

        val allCompleted = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f,
                65,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.82f
            )
            supportsTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.66f,
                65,
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.90f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 5L, 65L, 7L),
                amplitudes = intArrayOf(0, 180, 0, 225),
                ermTimings = longArrayOf(0L, 5L, 65L, 7L)
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.52f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 160,
                ermDurationMs = 4L
            )
        }

        val listBoundaryThud = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.64f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.74f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 200,
                ermDurationMs = 7L
            )
        }

        val dragPickup = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.62f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.66f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 192,
                ermDurationMs = 6L
            )
        }

        val dragReorderSwap = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.54f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.50f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 172,
                ermDurationMs = 5L
            )
        }

        val dragDrop = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.58f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.60f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 192,
                ermDurationMs = 6L
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.22f,
            maxScale = 0.72f,
            minAmpMs = 4L,
            maxAmpMs = 6L,
            minAmp = 160,
            maxAmp = 215,
            minErmMs = 4L,
            maxErmMs = 6L
        )

        val holdChargeComplete = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.72f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 218,
                ermDurationMs = 7L
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.44f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.36f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 160,
                ermDurationMs = 4L
            )
        }

        val intensityPreview = when {
            supportsTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f)
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampTimings = longArrayOf(0L, 4L, 50L, 5L),
                amplitudes = intArrayOf(0, 168, 0, 195),
                ermTimings = longArrayOf(0L, 4L, 50L, 5L)
            )
        }

        val toggleOffTick = uiClick

        return TierEffectBank(
            uiClick = uiClick,
            tabSwitch = tabSwitch,
            uiToggle = uiToggle,
            destructiveConfirm = destructiveConfirm,
            errorShake = errorShake,
            allCompleted = allCompleted,
            listScrollDetent = listScrollDetent,
            listBoundaryThud = listBoundaryThud,
            dragPickup = dragPickup,
            dragReorderSwap = dragReorderSwap,
            dragDrop = dragDrop,
            holdChargePulses = holdChargePulses,
            holdChargeComplete = holdChargeComplete,
            wheelTick = wheelTick,
            intensityPreview = intensityPreview,
            toggleOffTick = toggleOffTick
        )
    }

    // ─── 檔位 2：標準（STANDARD）— 系統手勢級俐落短脈衝 ───

    private fun buildStandardBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        val uiClick = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.68f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 205,
                ermDurationMs = 6L
            )
        }

        // STANDARD 切換清單採單一極致俐落短脈衝，不疊加模糊尾段
        val tabSwitch = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.88f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 6L,
                amplitude = 220,
                ermDurationMs = 6L
            )
        }

        val uiToggle = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.84f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 232,
                ermDurationMs = 7L
            )
        }

        val destructiveConfirm = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.82f,
                48,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.88f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 242,
                ermDurationMs = 7L
            )
        }

        val errorShake = when {
            supportsThud -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.80f,
                50,
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.84f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 6L, 50L, 7L),
                amplitudes = intArrayOf(0, 215, 0, 245),
                ermTimings = longArrayOf(0L, 6L, 50L, 7L)
            )
        }

        // 全部備齊雙連震：CLICK(0.8f) + 65ms 煞停靜音 + CLICK(1.0f)
        val allCompleted = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f,
                65,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.82f,
                65,
                VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 6L, 65L, 8L),
                amplitudes = intArrayOf(0, 215, 0, 255),
                ermTimings = longArrayOf(0L, 6L, 65L, 8L)
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.76f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.66f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 5L,
                amplitude = 185,
                ermDurationMs = 5L
            )
        }

        val listBoundaryThud = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.88f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.94f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 235,
                ermDurationMs = 7L
            )
        }

        val dragPickup = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.86f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.88f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 228,
                ermDurationMs = 7L
            )
        }

        val dragReorderSwap = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.68f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 200,
                ermDurationMs = 5L
            )
        }

        val dragDrop = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.84f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.86f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 230,
                ermDurationMs = 7L
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.28f,
            maxScale = 0.94f,
            minAmpMs = 4L,
            maxAmpMs = 7L,
            minAmp = 170,
            maxAmp = 242,
            minErmMs = 4L,
            maxErmMs = 7L
        )

        val holdChargeComplete = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 244,
                ermDurationMs = 7L
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.66f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.56f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 180,
                ermDurationMs = 5L
            )
        }

        val intensityPreview = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f,
                52,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampTimings = longArrayOf(0L, 5L, 52L, 6L),
                amplitudes = intArrayOf(0, 205, 0, 238),
                ermTimings = longArrayOf(0L, 5L, 52L, 6L)
            )
        }

        val toggleOffTick = uiClick

        return TierEffectBank(
            uiClick = uiClick,
            tabSwitch = tabSwitch,
            uiToggle = uiToggle,
            destructiveConfirm = destructiveConfirm,
            errorShake = errorShake,
            allCompleted = allCompleted,
            listScrollDetent = listScrollDetent,
            listBoundaryThud = listBoundaryThud,
            dragPickup = dragPickup,
            dragReorderSwap = dragReorderSwap,
            dragDrop = dragDrop,
            holdChargePulses = holdChargePulses,
            holdChargeComplete = holdChargeComplete,
            wheelTick = wheelTick,
            intensityPreview = intensityPreview,
            toggleOffTick = toggleOffTick
        )
    }

    // ─── 檔位 3：紮實（FIRM）— 主動煞車高對比段落感、滿載紮實回饋 ───

    private fun buildFirmBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        // 一般短按：極致俐落單段高能擊點，絕無長方波拖尾
        val uiClick = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.94f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 245,
                ermDurationMs = 7L
            )
        }

        // 清單頁籤／翻頁切換：TICK(0.75f) + 45ms 煞停靜音 + CLICK(1.0f)，兩段俐落分明
        val tabSwitch = when {
            supportsTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f,
                45,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 255,
                ermDurationMs = 8L
            )
        }

        // 勾選／開關／儲存確認：滿載單段硬脆鎖定，連點清點零拖泥帶水
        val uiToggle = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 255,
                ermDurationMs = 8L
            )
        }

        // 刪除／覆蓋警示確認：50ms 煞車空檔雙段厚重落錘
        val destructiveConfirm = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 7L, 50L, 8L),
                amplitudes = intArrayOf(0, 248, 0, 255),
                ermTimings = longArrayOf(0L, 7L, 50L, 8L)
            )
        }

        // 錯誤／空剪貼簿提醒：50ms 分明節奏頓挫
        val errorShake = when {
            supportsThud && supportsClick -> composeTriple(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.96f,
                50,
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.94f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f,
                50,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 7L, 50L, 8L, 50L, 6L),
                amplitudes = intArrayOf(0, 245, 0, 255, 0, 232),
                ermTimings = longArrayOf(0L, 7L, 50L, 8L, 50L, 6L)
            )
        }

        // 全部備齊慶祝雙連震：CLICK(0.8f) + 65ms 煞停靜音 + CLICK(1.0f)
        val allCompleted = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f,
                65,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.86f,
                65,
                VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 7L, 65L, 8L),
                amplitudes = intArrayOf(0, 232, 0, 255),
                ermTimings = longArrayOf(0L, 7L, 65L, 8L)
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.96f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 5L,
                amplitude = 218,
                ermDurationMs = 6L
            )
        }

        val listBoundaryThud = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 8L,
                amplitude = 255,
                ermDurationMs = 8L
            )
        }

        val dragPickup = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.96f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 252,
                ermDurationMs = 8L
            )
        }

        val dragReorderSwap = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.96f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 6L,
                amplitude = 228,
                ermDurationMs = 6L
            )
        }

        val dragDrop = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 7L,
                amplitude = 255,
                ermDurationMs = 8L
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.40f,
            maxScale = 1.0f,
            minAmpMs = 5L,
            maxAmpMs = 8L,
            minAmp = 185,
            maxAmp = 255,
            minErmMs = 5L,
            maxErmMs = 8L
        )

        val holdChargeComplete = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.96f,
                46,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 8L,
                amplitude = 255,
                ermDurationMs = 8L
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.82f)
            else -> oneShotFallback(
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 5L,
                amplitude = 212,
                ermDurationMs = 6L
            )
        }

        // 切換至「紮實」檔位時的專屬試震：48ms 清晰煞停間隔展現兩段機械棘輪段落感
        val intensityPreview = when {
            supportsTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f,
                48,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f,
                48,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                predefinedEffectId = VibrationEffect.EFFECT_DOUBLE_CLICK,
                ampTimings = longArrayOf(0L, 6L, 48L, 8L),
                amplitudes = intArrayOf(0, 235, 0, 255),
                ermTimings = longArrayOf(0L, 6L, 48L, 8L)
            )
        }

        val toggleOffTick = uiClick

        return TierEffectBank(
            uiClick = uiClick,
            tabSwitch = tabSwitch,
            uiToggle = uiToggle,
            destructiveConfirm = destructiveConfirm,
            errorShake = errorShake,
            allCompleted = allCompleted,
            listScrollDetent = listScrollDetent,
            listBoundaryThud = listBoundaryThud,
            dragPickup = dragPickup,
            dragReorderSwap = dragReorderSwap,
            dragDrop = dragDrop,
            holdChargePulses = holdChargePulses,
            holdChargeComplete = holdChargeComplete,
            wheelTick = wheelTick,
            intensityPreview = intensityPreview,
            toggleOffTick = toggleOffTick
        )
    }

    private fun buildHoldPulsesForTier(
        minScale: Float,
        maxScale: Float,
        minAmpMs: Long,
        maxAmpMs: Long,
        minAmp: Int,
        maxAmp: Int,
        minErmMs: Long,
        maxErmMs: Long
    ): Array<VibrationEffect?> {
        if (!hasVibrator) return emptyArray()
        return Array(HOLD_CHARGE_STEP_COUNT) { idx ->
            val f = idx.toFloat() / (HOLD_CHARGE_STEP_COUNT - 1).coerceAtLeast(1)
            when {
                supportsLowTick -> {
                    val scale = (minScale + (maxScale - minScale) * f).coerceIn(0.10f, 1.0f)
                    composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                }
                supportsTick -> {
                    val scale = (minScale + (maxScale - minScale) * f).coerceIn(0.10f, 1.0f)
                    composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
                }
                hasAmplitudeControl -> {
                    val durationMs = (minAmpMs + ((maxAmpMs - minAmpMs) * f).toLong())
                        .coerceIn(MIN_CRISP_ONESHOT_MS, MAX_CRISP_ONESHOT_MS)
                    val amplitude = (minAmp + ((maxAmp - minAmp) * f).toInt())
                        .coerceIn(MIN_CRISP_AMPLITUDE, 255)
                    VibrationEffect.createOneShot(durationMs, amplitude)
                }
                else -> {
                    predefinedOrNull(VibrationEffect.EFFECT_TICK) ?: run {
                        val durationMs = (minErmMs + ((maxErmMs - minErmMs) * f).toLong())
                            .coerceIn(MIN_CRISP_ONESHOT_MS, MAX_CRISP_ONESHOT_MS)
                        VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    }
                }
            }
        }
    }

    private fun emptyBank(): TierEffectBank = TierEffectBank(
        uiClick = null,
        tabSwitch = null,
        uiToggle = null,
        destructiveConfirm = null,
        errorShake = null,
        allCompleted = null,
        listScrollDetent = null,
        listBoundaryThud = null,
        dragPickup = null,
        dragReorderSwap = null,
        dragDrop = null,
        holdChargePulses = emptyArray(),
        holdChargeComplete = null,
        wheelTick = null,
        intensityPreview = null,
        toggleOffTick = null
    )

    private fun tryClaimChannel(priority: Int, minGapMs: Long): Boolean {
        val nowMs = SystemClock.uptimeMillis()
        val elapsed = nowMs - lastActionUptimeMs
        if (elapsed < minGapMs && priority <= lastActionPriority) {
            return false
        }
        lastActionUptimeMs = nowMs
        lastActionPriority = priority
        return true
    }

    /**
     * 若距離上次擊發小於 [RAPID_PREEMPT_WINDOW_MS]（60ms），先行呼叫 `vibrator.cancel()` 切斷殘餘佇列，
     * 避免連續快速點擊時前後波形重疊模糊。
     */
    private fun preemptIfRapid() {
        val vib = vibrator ?: return
        if (!hasVibrator) return
        val nowMs = SystemClock.uptimeMillis()
        val elapsed = nowMs - lastEmitUptimeMs
        if (lastEmitUptimeMs != 0L && elapsed in 0L until RAPID_PREEMPT_WINDOW_MS) {
            runCatching { vib.cancel() }
        }
    }

    private fun emit(effect: VibrationEffect?, preemptRapid: Boolean = false) {
        val vib = vibrator ?: return
        val nonNullEffect = effect ?: return
        if (!hasVibrator) return
        if (preemptRapid) {
            preemptIfRapid()
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && touchVibrationAttributes != null) {
                vib.vibrate(nonNullEffect, touchVibrationAttributes)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(nonNullEffect, legacyAudioAttributes)
            }
            lastEmitUptimeMs = SystemClock.uptimeMillis()
        }
    }

    private fun dispatchViewThenFallback(
        viewConstant: Int?,
        fallbackEffect: VibrationEffect?,
        preemptRapid: Boolean = false
    ) {
        if (preemptRapid) {
            preemptIfRapid()
        }
        if (viewConstant != null && performViewHaptic(viewConstant)) {
            return
        }
        emit(fallbackEffect, preemptRapid = false)
    }

    private fun gentleTickViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
    }

    private fun standardTabSwitchViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
    }

    private fun standardToggleViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
    }

    private fun standardDestructiveViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    }

    // ─── 分組 1：介面點擊與切換 ───

    fun performClickFeedback(feedback: TactileClickFeedback) {
        when (feedback) {
            TactileClickFeedback.LightClick -> performUiClick()
            TactileClickFeedback.TabSwitch -> performTabSwitch()
            TactileClickFeedback.ToggleConfirm -> performUiToggle()
            TactileClickFeedback.DestructiveConfirm -> performDestructiveConfirm()
            TactileClickFeedback.None -> Unit
        }
    }

    fun performUiClick() {
        if (!settings.effectiveUiClicks) return
        if (!tryClaimChannel(PRIO_LIGHT, UI_CLICK_DEBOUNCE_MS)) return
        val bank = currentBank()
        val viewConstant = when (settings.intensity) {
            HapticIntensity.GENTLE -> gentleTickViewConstant()
            HapticIntensity.STANDARD -> HapticFeedbackConstants.KEYBOARD_TAP
            HapticIntensity.FIRM -> null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = bank.uiClick,
            preemptRapid = true
        )
    }

    fun performTabSwitch(fromListSwipe: Boolean = false) {
        val enabled = if (fromListSwipe) settings.effectiveListAndDrag else settings.effectiveUiClicks
        if (!enabled) return
        if (!tryClaimChannel(PRIO_TAB, TAB_SWITCH_DEBOUNCE_MS)) return
        val bank = currentBank()
        val viewConstant = when (settings.intensity) {
            HapticIntensity.GENTLE -> HapticFeedbackConstants.CLOCK_TICK
            HapticIntensity.STANDARD -> standardTabSwitchViewConstant()
            HapticIntensity.FIRM -> null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = bank.tabSwitch,
            preemptRapid = true
        )
    }

    fun performUiToggle() {
        if (!settings.effectiveUiClicks) return
        if (!tryClaimChannel(PRIO_TOGGLE, UI_TOGGLE_DEBOUNCE_MS)) return
        val bank = currentBank()
        val viewConstant = when (settings.intensity) {
            HapticIntensity.GENTLE -> HapticFeedbackConstants.CLOCK_TICK
            HapticIntensity.STANDARD -> standardToggleViewConstant()
            HapticIntensity.FIRM -> null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = bank.uiToggle,
            preemptRapid = true
        )
    }

    fun performDestructiveConfirm() {
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        val bank = currentBank()
        val viewConstant = when (settings.intensity) {
            HapticIntensity.STANDARD -> standardDestructiveViewConstant()
            HapticIntensity.GENTLE, HapticIntensity.FIRM -> null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = bank.destructiveConfirm,
            preemptRapid = true
        )
    }

    fun performErrorShake() {
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().errorShake, preemptRapid = true)
    }

    // ─── 分組 2：列表、拖曳與全部完成 ───

    fun performAllCompleted() {
        if (!settings.effectiveListAndDrag && !settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().allCompleted, preemptRapid = true)
    }

    fun performListScrollDetent() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastScrollDetentUptimeMs < SCROLL_DETENT_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 10L)) return
        lastScrollDetentUptimeMs = nowMs
        val viewConstant = if (settings.intensity == HapticIntensity.GENTLE) {
            gentleTickViewConstant()
        } else {
            null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = currentBank().listScrollDetent,
            preemptRapid = false
        )
    }

    fun performListBoundaryThud() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastBoundaryThudUptimeMs < BOUNDARY_THUD_DEBOUNCE_MS) return
        tryClaimChannel(PRIO_DRAG, 0L)
        lastBoundaryThudUptimeMs = nowMs
        emit(currentBank().listBoundaryThud, preemptRapid = true)
    }

    fun performDragPickup() {
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(currentBank().dragPickup, preemptRapid = true)
    }

    fun performDragReorderSwap() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastDragSwapUptimeMs < DRAG_SWAP_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_DRAG, 12L)) return
        lastDragSwapUptimeMs = nowMs
        emit(currentBank().dragReorderSwap, preemptRapid = false)
    }

    fun performDragDrop() {
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(currentBank().dragDrop, preemptRapid = true)
    }

    // ─── 分組 3：長按蓄力與滾輪 ───

    fun performHoldChargePulse(progress: Float) {
        if (!settings.effectiveHoldAndWheel) return
        val pulses = currentBank().holdChargePulses
        if (pulses.isEmpty()) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastHoldPulseUptimeMs < HOLD_PULSE_DEBOUNCE_MS) return
        val idx = (progress.coerceIn(0f, 1f) * (pulses.size - 1))
            .toInt()
            .coerceIn(0, pulses.lastIndex)
        val effect = pulses[idx] ?: return
        lastHoldPulseUptimeMs = nowMs
        lastActionUptimeMs = nowMs
        lastActionPriority = PRIO_TICK
        emit(effect, preemptRapid = false)
    }

    fun performHoldChargeComplete() {
        if (!settings.effectiveHoldAndWheel) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().holdChargeComplete, preemptRapid = true)
    }

    fun performWheelTick() {
        if (!settings.effectiveHoldAndWheel) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastWheelTickUptimeMs < WHEEL_TICK_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 8L)) return
        lastWheelTickUptimeMs = nowMs
        val viewConstant = if (settings.intensity == HapticIntensity.GENTLE) {
            gentleTickViewConstant()
        } else {
            null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = currentBank().wheelTick,
            preemptRapid = false
        )
    }

    /**
     * 全域設定面板將開關由「關」切為「開」時的即時代表試震，不等待非同步 DataStore 回寫，
     * 讓使用者立刻感受該分組在目前強度下的手感層次。
     */
    fun performGroupEnablePreview(group: HapticPreviewGroup) {
        val bank = currentBank()
        tryClaimChannel(PRIO_CRITICAL, 0L)
        when (group) {
            HapticPreviewGroup.Master,
            HapticPreviewGroup.UiClicks -> {
                val viewConstant = when (settings.intensity) {
                    HapticIntensity.GENTLE -> HapticFeedbackConstants.CLOCK_TICK
                    HapticIntensity.STANDARD -> standardToggleViewConstant()
                    HapticIntensity.FIRM -> null
                }
                dispatchViewThenFallback(
                    viewConstant = viewConstant,
                    fallbackEffect = bank.uiToggle,
                    preemptRapid = true
                )
            }
            HapticPreviewGroup.ListAndDrag -> emit(bank.dragPickup, preemptRapid = true)
            HapticPreviewGroup.HoldAndWheel -> {
                val viewConstant = if (settings.intensity == HapticIntensity.GENTLE) {
                    gentleTickViewConstant()
                } else {
                    null
                }
                dispatchViewThenFallback(
                    viewConstant = viewConstant,
                    fallbackEffect = bank.wheelTick,
                    preemptRapid = true
                )
            }
        }
    }

    /**
     * 全域設定面板將開關由「開」切為「關」時的收尾輕擊回饋（確認開關已被點擊關閉）。
     */
    fun performGroupToggleOffFeedback() {
        if (!settings.masterEnabled) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        val viewConstant = when (settings.intensity) {
            HapticIntensity.GENTLE -> gentleTickViewConstant()
            HapticIntensity.STANDARD -> HapticFeedbackConstants.KEYBOARD_TAP
            HapticIntensity.FIRM -> null
        }
        dispatchViewThenFallback(
            viewConstant = viewConstant,
            fallbackEffect = currentBank().toggleOffTick,
            preemptRapid = true
        )
    }

    /**
     * 全域設定面板選擇三段震動強度時的即時試震：
     * 直接讀取目標強度波形庫，無需等待 DataStore 非同步回寫。
     */
    fun performIntensityPreview(intensity: HapticIntensity) {
        if (!settings.masterEnabled) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(bankFor(intensity).intensityPreview, preemptRapid = true)
    }

    companion object {
        private const val PRIO_LIGHT = 1
        private const val PRIO_TICK = 2
        private const val PRIO_TAB = 3
        private const val PRIO_TOGGLE = 4
        private const val PRIO_DRAG = 5
        private const val PRIO_CRITICAL = 6

        private const val RAPID_PREEMPT_WINDOW_MS = 60L
        private const val MIN_CRISP_ONESHOT_MS = 4L
        private const val MAX_CRISP_ONESHOT_MS = 8L
        private const val MIN_CRISP_AMPLITUDE = 160

        private const val UI_CLICK_DEBOUNCE_MS = 12L
        private const val TAB_SWITCH_DEBOUNCE_MS = 12L
        private const val UI_TOGGLE_DEBOUNCE_MS = 12L
        private const val SCROLL_DETENT_DEBOUNCE_MS = 26L
        private const val BOUNDARY_THUD_DEBOUNCE_MS = 120L
        private const val DRAG_SWAP_DEBOUNCE_MS = 24L
        private const val HOLD_PULSE_DEBOUNCE_MS = 22L
        private const val WHEEL_TICK_DEBOUNCE_MS = 16L
        private const val HOLD_CHARGE_STEP_COUNT = 8
    }
}

internal val LocalHapticSettings = staticCompositionLocalOf { HapticSettings() }

internal val LocalTactileHaptics = staticCompositionLocalOf<TactileHaptics?> { null }

/**
 * 根節點觸覺引擎提供器：統一建立單例 [TactileHaptics]、同步 [HapticSettings]，
 * 並以 [WeakReference] 將根視圖 [LocalView.current] 綁定至系統全域手勢觸覺通道。
 */
@Composable
internal fun ProvideTactileHaptics(
    settings: HapticSettings,
    content: @Composable () -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val view = LocalView.current
    val tactileHaptics = remember(appContext) { TactileHaptics(appContext) }
    tactileHaptics.settings = settings
    tactileHaptics.attachView(view, force = true)

    CompositionLocalProvider(
        LocalHapticSettings provides settings,
        LocalTactileHaptics provides tactileHaptics,
        content = content
    )
}

@Composable
internal fun rememberTactileHaptics(): TactileHaptics {
    val view = LocalView.current
    val provided = LocalTactileHaptics.current
    if (provided != null) {
        provided.attachView(view, force = false)
        return provided
    }
    val appContext = LocalContext.current.applicationContext
    val settings = LocalHapticSettings.current
    val fallback = remember(appContext) { TactileHaptics(appContext) }
    fallback.settings = settings
    fallback.attachView(view, force = false)
    return fallback
}
