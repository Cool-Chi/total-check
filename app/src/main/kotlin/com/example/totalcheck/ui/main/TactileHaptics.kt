package com.example.totalcheck.ui.main

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.example.totalcheck.data.preferences.HapticIntensity
import com.example.totalcheck.data.preferences.HapticSettings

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
 * 全應用程式統一硬體觸覺震動混合引擎：
 * 1. **強制觸控通道屬性**：API 33+ 使用 [VibrationAttributes.USAGE_TOUCH]，API 26–32 使用
 *    [AudioAttributes.USAGE_ASSISTANCE_SONIFICATION]，避免被 OEM 靜音／通知通道吞掉。
 * 2. **獨立運作**：嚴格依 App 內 [HapticSettings] 總開關與分組開關運作，不受系統觸控震動開關阻擋。
 * 3. **三段強度獨立預配置波形庫**：啟動時為 [HapticIntensity.GENTLE]、[HapticIntensity.STANDARD]、
 *    [HapticIntensity.FIRM] 各別預建立完整 [VibrationEffect]（[RULE-07] 零執行期配置），
 *    其中「紮實」檔位採用雙原語段落組合／高振幅短脈衝，確保鮮明段落感與清脆回饋。
 * 4. **三層硬體混合分發**：API 30+/31+ 原語組合 → 振幅可控高對比短波／API 29 預定義波形 → ERM 校正短波。
 * 5. **優先權搶佔防抖**：高語意事件（切換、勾選、全完成、刪除、錯誤）可立即搶佔低語意事件，連點不吃震。
 */
@Stable
internal class TactileHaptics(context: Context) {
    private val appContext: Context = context.applicationContext

    @Volatile
    var settings: HapticSettings = HapticSettings()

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
    private var lastScrollDetentUptimeMs: Long = 0L
    private var lastBoundaryThudUptimeMs: Long = 0L
    private var lastDragSwapUptimeMs: Long = 0L
    private var lastHoldPulseUptimeMs: Long = 0L
    private var lastWheelTickUptimeMs: Long = 0L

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

    private fun oneShotFallback(
        ampDurationMs: Long,
        amplitude: Int,
        ermDurationMs: Long,
        predefinedIfNoAmp: Int? = null
    ): VibrationEffect? {
        if (!hasVibrator) return null
        if (hasAmplitudeControl) {
            return VibrationEffect.createOneShot(ampDurationMs, amplitude.coerceIn(1, 255))
        }
        if (predefinedIfNoAmp != null) {
            predefinedOrNull(predefinedIfNoAmp)?.let { return it }
        }
        return VibrationEffect.createOneShot(ermDurationMs, VibrationEffect.DEFAULT_AMPLITUDE)
    }

    private fun waveformFallback(
        ampTimings: LongArray,
        amplitudes: IntArray,
        ermTimings: LongArray,
        predefinedIfNoAmp: Int? = null
    ): VibrationEffect? {
        if (!hasVibrator) return null
        if (hasAmplitudeControl) {
            return runCatching {
                VibrationEffect.createWaveform(ampTimings, amplitudes, -1)
            }.getOrNull()
        }
        if (predefinedIfNoAmp != null) {
            predefinedOrNull(predefinedIfNoAmp)?.let { return it }
        }
        return runCatching {
            VibrationEffect.createWaveform(ermTimings, -1)
        }.getOrNull()
    }

    // ─── 檔位 1：輕柔（GENTLE）— 細膩清脆但清楚可感 ───

    private fun buildGentleBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        val uiClick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.40f)
            else -> oneShotFallback(
                ampDurationMs = 9L,
                amplitude = 92,
                ermDurationMs = 12L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_TICK
            )
        }

        val tabSwitch = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.52f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.65f)
            else -> oneShotFallback(
                ampDurationMs = 12L,
                amplitude = 118,
                ermDurationMs = 15L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val uiToggle = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.60f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.72f)
            else -> oneShotFallback(
                ampDurationMs = 13L,
                amplitude = 138,
                ermDurationMs = 17L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val destructiveConfirm = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.65f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.76f)
            else -> oneShotFallback(
                ampDurationMs = 17L,
                amplitude = 170,
                ermDurationMs = 22L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val errorShake = when {
            supportsLowTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.68f,
                38,
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.78f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.62f,
                38,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 12L, 38L, 14L),
                amplitudes = intArrayOf(0, 145, 0, 170),
                ermTimings = longArrayOf(0L, 15L, 40L, 18L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        val allCompleted = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.56f,
                52,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.82f
            )
            supportsTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.65f,
                52,
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.90f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 12L, 50L, 17L),
                amplitudes = intArrayOf(0, 130, 0, 188),
                ermTimings = longArrayOf(0L, 14L, 52L, 21L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.54f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f)
            else -> oneShotFallback(ampDurationMs = 8L, amplitude = 76, ermDurationMs = 10L)
        }

        val listBoundaryThud = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.66f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.76f)
            else -> oneShotFallback(ampDurationMs = 18L, amplitude = 148, ermDurationMs = 22L)
        }

        val dragPickup = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.64f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.68f)
            else -> oneShotFallback(
                ampDurationMs = 14L,
                amplitude = 142,
                ermDurationMs = 18L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val dragReorderSwap = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.56f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.50f)
            else -> oneShotFallback(
                ampDurationMs = 10L,
                amplitude = 104,
                ermDurationMs = 13L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_TICK
            )
        }

        val dragDrop = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.60f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.62f)
            else -> oneShotFallback(
                ampDurationMs = 14L,
                amplitude = 142,
                ermDurationMs = 18L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.20f,
            maxScale = 0.72f,
            minAmpMs = 8L,
            maxAmpMs = 14L,
            minAmp = 48,
            maxAmp = 160,
            minErmMs = 10L,
            maxErmMs = 18L
        )

        val holdChargeComplete = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.74f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f)
            else -> oneShotFallback(
                ampDurationMs = 19L,
                amplitude = 182,
                ermDurationMs = 24L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.44f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.34f)
            else -> oneShotFallback(ampDurationMs = 7L, amplitude = 70, ermDurationMs = 10L)
        }

        val intensityPreview = when {
            supportsTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f,
                38,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 9L, 38L, 12L),
                amplitudes = intArrayOf(0, 96, 0, 134),
                ermTimings = longArrayOf(0L, 12L, 40L, 15L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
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

    // ─── 檔位 2：標準（STANDARD）— 清脆均衡、段落明確 ───

    private fun buildStandardBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        val uiClick = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.66f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f)
            else -> oneShotFallback(
                ampDurationMs = 13L,
                amplitude = 158,
                ermDurationMs = 17L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val tabSwitch = when {
            supportsLowTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.68f,
                12,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.76f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.88f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 10L, 14L, 13L),
                amplitudes = intArrayOf(0, 138, 0, 185),
                ermTimings = longArrayOf(0L, 12L, 18L, 17L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val uiToggle = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.84f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            else -> oneShotFallback(
                ampDurationMs = 16L,
                amplitude = 196,
                ermDurationMs = 22L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val destructiveConfirm = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.84f,
                16,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.88f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 15L, 22L, 18L),
                amplitudes = intArrayOf(0, 185, 0, 226),
                ermTimings = longArrayOf(0L, 18L, 24L, 22L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val errorShake = when {
            supportsThud -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.80f,
                36,
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.86f,
                36,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 16L, 36L, 20L),
                amplitudes = intArrayOf(0, 198, 0, 238),
                ermTimings = longArrayOf(0L, 20L, 38L, 24L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        val allCompleted = when {
            supportsClick && supportsThud -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f,
                56,
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f,
                56,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 15L, 52L, 22L),
                amplitudes = intArrayOf(0, 186, 0, 244),
                ermTimings = longArrayOf(0L, 18L, 54L, 28L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.78f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.66f)
            else -> oneShotFallback(ampDurationMs = 11L, amplitude = 128, ermDurationMs = 14L)
        }

        val listBoundaryThud = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.90f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.96f)
            else -> oneShotFallback(ampDurationMs = 22L, amplitude = 204, ermDurationMs = 27L)
        }

        val dragPickup = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.86f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.88f)
            else -> oneShotFallback(
                ampDurationMs = 17L,
                amplitude = 196,
                ermDurationMs = 22L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val dragReorderSwap = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.68f)
            else -> oneShotFallback(
                ampDurationMs = 12L,
                amplitude = 156,
                ermDurationMs = 16L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_CLICK
            )
        }

        val dragDrop = when {
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.84f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.86f)
            else -> oneShotFallback(
                ampDurationMs = 18L,
                amplitude = 202,
                ermDurationMs = 23L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.28f,
            maxScale = 0.95f,
            minAmpMs = 10L,
            maxAmpMs = 18L,
            minAmp = 76,
            maxAmp = 224,
            minErmMs = 12L,
            maxErmMs = 23L
        )

        val holdChargeComplete = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f,
                14,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 0.94f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 16L, 18L, 20L),
                amplitudes = intArrayOf(0, 198, 0, 242),
                ermTimings = longArrayOf(0L, 20L, 22L, 26L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.66f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.54f)
            else -> oneShotFallback(ampDurationMs = 10L, amplitude = 122, ermDurationMs = 13L)
        }

        val intensityPreview = when {
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f,
                42,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 13L, 42L, 17L),
                amplitudes = intArrayOf(0, 168, 0, 212),
                ermTimings = longArrayOf(0L, 16L, 44L, 22L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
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

    // ─── 檔位 3：紮實（FIRM）— 機械式高對比段落感、滿載紮實回饋 ───

    private fun buildFirmBank(): TierEffectBank {
        if (!hasVibrator) return emptyBank()

        // 一般短按：俐落紮實單段擊點，高振幅短脈衝絕不軟散
        val uiClick = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 1.0f)
            else -> oneShotFallback(
                ampDurationMs = 18L,
                amplitude = 238,
                ermDurationMs = 24L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        // 清單頁籤／翻頁切換：前導低頓點＋清脆滿載棘輪段落感
        val tabSwitch = when {
            supportsLowTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.86f,
                14,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.84f,
                18,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 13L, 18L, 19L),
                amplitudes = intArrayOf(0, 215, 0, 255),
                ermTimings = longArrayOf(0L, 16L, 22L, 24L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        // 勾選／開關／儲存確認：重頓底音＋滿載俐落棘輪鎖定
        val uiToggle = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.88f,
                12,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsLowTick && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.92f,
                14,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 14L, 16L, 22L),
                amplitudes = intArrayOf(0, 225, 0, 255),
                ermTimings = longArrayOf(0L, 18L, 20L, 26L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        // 刪除／覆蓋警示確認：雙段厚重落錘
        val destructiveConfirm = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                22,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f,
                26,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 22L, 24L, 25L),
                amplitudes = intArrayOf(0, 248, 0, 255),
                ermTimings = longArrayOf(0L, 24L, 28L, 30L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        // 錯誤／空剪貼簿搖晃提醒：三連緊湊頓挫
        val errorShake = when {
            supportsThud && supportsClick -> composeTriple(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.96f,
                32,
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                32,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f,
                34,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 20L, 32L, 22L, 32L, 16L),
                amplitudes = intArrayOf(0, 242, 0, 255, 0, 224),
                ermTimings = longArrayOf(0L, 22L, 34L, 24L, 34L, 20L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        // 全部備齊慶祝雙連震：第一拍清脆起音 → 停頓 58ms → 厚實雙重鎖定落錘
        val allCompleted = when {
            supportsClick && supportsThud -> composeTriple(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f,
                58,
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                12,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.94f,
                58,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 18L, 54L, 28L),
                amplitudes = intArrayOf(0, 230, 0, 255),
                ermTimings = longArrayOf(0L, 22L, 56L, 34L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
            )
        }

        val listScrollDetent = when {
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.98f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            else -> oneShotFallback(ampDurationMs = 14L, amplitude = 195, ermDurationMs = 17L)
        }

        val listBoundaryThud = when {
            supportsThud && supportsLowTick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                10,
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.92f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsLowTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f)
            else -> oneShotFallback(ampDurationMs = 26L, amplitude = 255, ermDurationMs = 34L)
        }

        val dragPickup = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.92f,
                10,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.98f
            )
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> oneShotFallback(
                ampDurationMs = 22L,
                amplitude = 248,
                ermDurationMs = 28L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val dragReorderSwap = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.96f)
            else -> oneShotFallback(
                ampDurationMs = 15L,
                amplitude = 214,
                ermDurationMs = 20L,
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val dragDrop = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.98f,
                12,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 16L, 16L, 20L),
                amplitudes = intArrayOf(0, 235, 0, 255),
                ermTimings = longArrayOf(0L, 20L, 18L, 24L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val holdChargePulses = buildHoldPulsesForTier(
            minScale = 0.42f,
            maxScale = 1.0f,
            minAmpMs = 12L,
            maxAmpMs = 22L,
            minAmp = 124,
            maxAmp = 255,
            minErmMs = 15L,
            maxErmMs = 28L
        )

        val holdChargeComplete = when {
            supportsThud && supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f,
                14,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsThud -> composeSingle(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 20L, 18L, 26L),
                amplitudes = intArrayOf(0, 242, 0, 255),
                ermTimings = longArrayOf(0L, 24L, 22L, 32L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_HEAVY_CLICK
            )
        }

        val wheelTick = when {
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.92f)
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f)
            else -> oneShotFallback(ampDurationMs = 13L, amplitude = 190, ermDurationMs = 16L)
        }

        // 切換至「紮實」檔位時的專屬試震：明確展現機械棘輪兩段紮實手感
        val intensityPreview = when {
            supportsThud && supportsClick -> composeTriple(
                VibrationEffect.Composition.PRIMITIVE_THUD, 0.90f,
                14,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f,
                48,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            supportsClick -> composeDual(
                VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f,
                46,
                VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f
            )
            else -> waveformFallback(
                ampTimings = longArrayOf(0L, 18L, 44L, 24L),
                amplitudes = intArrayOf(0, 238, 0, 255),
                ermTimings = longArrayOf(0L, 22L, 46L, 30L),
                predefinedIfNoAmp = VibrationEffect.EFFECT_DOUBLE_CLICK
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
                        .coerceIn(minAmpMs, maxAmpMs)
                    val amplitude = (minAmp + ((maxAmp - minAmp) * f).toInt())
                        .coerceIn(1, 255)
                    VibrationEffect.createOneShot(durationMs, amplitude)
                }
                else -> {
                    val durationMs = (minErmMs + ((maxErmMs - minErmMs) * f).toLong())
                        .coerceIn(minErmMs, maxErmMs)
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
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

    private fun emit(effect: VibrationEffect?) {
        val vib = vibrator ?: return
        val nonNullEffect = effect ?: return
        if (!hasVibrator) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && touchVibrationAttributes != null) {
                vib.vibrate(nonNullEffect, touchVibrationAttributes)
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(nonNullEffect, legacyAudioAttributes)
            }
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
        emit(currentBank().uiClick)
    }

    fun performTabSwitch(fromListSwipe: Boolean = false) {
        val enabled = if (fromListSwipe) settings.effectiveListAndDrag else settings.effectiveUiClicks
        if (!enabled) return
        if (!tryClaimChannel(PRIO_TAB, TAB_SWITCH_DEBOUNCE_MS)) return
        emit(currentBank().tabSwitch)
    }

    fun performUiToggle() {
        if (!settings.effectiveUiClicks) return
        if (!tryClaimChannel(PRIO_TOGGLE, UI_TOGGLE_DEBOUNCE_MS)) return
        emit(currentBank().uiToggle)
    }

    fun performDestructiveConfirm() {
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().destructiveConfirm)
    }

    fun performErrorShake() {
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().errorShake)
    }

    // ─── 分組 2：列表、拖曳與全部完成 ───

    fun performAllCompleted() {
        if (!settings.effectiveListAndDrag && !settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().allCompleted)
    }

    fun performListScrollDetent() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastScrollDetentUptimeMs < SCROLL_DETENT_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 10L)) return
        lastScrollDetentUptimeMs = nowMs
        emit(currentBank().listScrollDetent)
    }

    fun performListBoundaryThud() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastBoundaryThudUptimeMs < BOUNDARY_THUD_DEBOUNCE_MS) return
        tryClaimChannel(PRIO_DRAG, 0L)
        lastBoundaryThudUptimeMs = nowMs
        emit(currentBank().listBoundaryThud)
    }

    fun performDragPickup() {
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(currentBank().dragPickup)
    }

    fun performDragReorderSwap() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastDragSwapUptimeMs < DRAG_SWAP_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_DRAG, 12L)) return
        lastDragSwapUptimeMs = nowMs
        emit(currentBank().dragReorderSwap)
    }

    fun performDragDrop() {
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(currentBank().dragDrop)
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
        emit(effect)
    }

    fun performHoldChargeComplete() {
        if (!settings.effectiveHoldAndWheel) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().holdChargeComplete)
    }

    fun performWheelTick() {
        if (!settings.effectiveHoldAndWheel) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastWheelTickUptimeMs < WHEEL_TICK_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 8L)) return
        lastWheelTickUptimeMs = nowMs
        emit(currentBank().wheelTick)
    }

    /**
     * 全域設定面板將開關由「關」切為「開」時的即時代表試震，不等待非同步 DataStore 回寫，
     * 讓使用者立刻感受該分組在目前強度下的手感層次。
     */
    fun performGroupEnablePreview(group: HapticPreviewGroup) {
        val bank = currentBank()
        val effect = when (group) {
            HapticPreviewGroup.Master,
            HapticPreviewGroup.UiClicks -> bank.uiToggle
            HapticPreviewGroup.ListAndDrag -> bank.dragPickup
            HapticPreviewGroup.HoldAndWheel -> bank.wheelTick
        }
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(effect)
    }

    /**
     * 全域設定面板將開關由「開」切為「關」時的收尾輕擊回饋（確認開關已被點擊關閉）。
     */
    fun performGroupToggleOffFeedback() {
        if (!settings.masterEnabled) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(currentBank().toggleOffTick)
    }

    /**
     * 全域設定面板選擇三段震動強度時的即時試震：
     * 直接讀取目標強度波形庫，無需等待 DataStore 非同步回寫。
     */
    fun performIntensityPreview(intensity: HapticIntensity) {
        if (!settings.masterEnabled) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(bankFor(intensity).intensityPreview)
    }

    companion object {
        private const val PRIO_LIGHT = 1
        private const val PRIO_TICK = 2
        private const val PRIO_TAB = 3
        private const val PRIO_TOGGLE = 4
        private const val PRIO_DRAG = 5
        private const val PRIO_CRITICAL = 6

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

@Composable
internal fun rememberTactileHaptics(): TactileHaptics {
    val provided = LocalTactileHaptics.current
    if (provided != null) return provided
    val context = LocalContext.current
    val settings = LocalHapticSettings.current
    val fallback = remember(context) { TactileHaptics(context) }
    fallback.settings = settings
    return fallback
}
