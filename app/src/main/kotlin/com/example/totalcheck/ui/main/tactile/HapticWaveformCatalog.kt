package com.example.totalcheck.ui.main.tactile

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants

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
 * 預先配置的單一最佳化震動波形庫（全程不可變，執行期零物件分配）。
 */
internal class HapticEffectBank(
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
    val toggleOffTick: VibrationEffect?
)

/**
 * 單一標準觸覺波形庫建構器（嚴守 ADR-014）：
 * 集中管理硬體原語探測、三順位零拖尾回退鏈與 View 手勢常數映射。
 */
internal object HapticWaveformCatalog {
    private const val MIN_CRISP_ONESHOT_MS = 4L
    private const val MAX_CRISP_ONESHOT_MS = 8L
    private const val MIN_CRISP_AMPLITUDE = 160
    private const val HOLD_CHARGE_STEP_COUNT = 8

    fun standardTabSwitchViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
    }

    fun standardToggleViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
    }

    fun standardDestructiveViewConstant(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    }

    fun buildStandardBank(
        vibrator: Vibrator?,
        hasVibrator: Boolean,
        hasAmplitudeControl: Boolean,
    ): HapticEffectBank {
        if (!hasVibrator) return emptyBank()

        val supportsClick = checkPrimitiveSupport(vibrator, hasVibrator, VibrationEffect.Composition.PRIMITIVE_CLICK)
        val supportsTick = checkPrimitiveSupport(vibrator, hasVibrator, VibrationEffect.Composition.PRIMITIVE_TICK)
        val supportsLowTick = checkPrimitiveSupport(vibrator, hasVibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
        val supportsThud = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkPrimitiveSupport(vibrator, hasVibrator, VibrationEffect.Composition.PRIMITIVE_THUD)

        val uiClick = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.68f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.78f)
            else -> oneShotFallback(
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
                predefinedEffectId = VibrationEffect.EFFECT_CLICK,
                ampDurationMs = 5L,
                amplitude = 205,
                ermDurationMs = 6L
            )
        }

        val tabSwitch = when {
            supportsClick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
            supportsTick -> composeSingle(VibrationEffect.Composition.PRIMITIVE_TICK, 0.88f)
            else -> oneShotFallback(
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
                predefinedEffectId = VibrationEffect.EFFECT_HEAVY_CLICK,
                ampDurationMs = 6L,
                amplitude = 230,
                ermDurationMs = 7L
            )
        }

        val holdChargePulses = buildHoldPulses(
            hasVibrator = hasVibrator,
            hasAmplitudeControl = hasAmplitudeControl,
            supportsLowTick = supportsLowTick,
            supportsTick = supportsTick,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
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
                hasVibrator = hasVibrator,
                hasAmplitudeControl = hasAmplitudeControl,
                predefinedEffectId = VibrationEffect.EFFECT_TICK,
                ampDurationMs = 4L,
                amplitude = 180,
                ermDurationMs = 5L
            )
        }

        return HapticEffectBank(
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
            toggleOffTick = uiClick
        )
    }

    fun emptyBank(): HapticEffectBank = HapticEffectBank(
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
        toggleOffTick = null
    )

    private fun checkPrimitiveSupport(
        vibrator: Vibrator?,
        hasVibrator: Boolean,
        primitiveId: Int,
    ): Boolean {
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
        hasVibrator: Boolean,
        hasAmplitudeControl: Boolean,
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
     * - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰搭配 48–65ms 煞車靜音間隔。
     */
    private fun waveformFallback(
        hasVibrator: Boolean,
        hasAmplitudeControl: Boolean,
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

    private fun buildHoldPulses(
        hasVibrator: Boolean,
        hasAmplitudeControl: Boolean,
        supportsLowTick: Boolean,
        supportsTick: Boolean,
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
}
