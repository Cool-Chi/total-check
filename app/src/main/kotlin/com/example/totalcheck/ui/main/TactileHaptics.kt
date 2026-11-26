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
 * 預先配置的單一最佳化震動波形庫（全程不可變，執行期零物件分配）。
 */
private class HapticEffectBank(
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
 * 全應用程式統一硬體觸覺震動混合引擎（統一採用單一最佳化「系統手勢級短促、零餘震」波形組）：
 * 1. **View 系統手勢直通通道**：於 [ProvideTactileHaptics] 透過 [WeakReference] 綁定 [LocalView]，
 *    核心互動直通 OEM 主動煞車系統手勢波形（帶 [HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING]），
 *    若系統全域觸控震動關閉則自動無縫回退至 `Vibrator` 觸控通道，確保仍嚴格獨立依 App 內 [HapticSettings] 運作。
 * 2. **三順位零拖尾波形分派**：
 *    - 第一順位：API 30+ 硬體原語組合（僅當目標原語 `areAllPrimitivesSupported == true`）。
 *    - 第二順位：API 29+ 預定義主動煞車波形 [VibrationEffect.createPredefined]（不被 `hasAmplitudeControl` 跳過）。
 *    - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰脈衝（160..255），徹底消除長方波餘震。
 * 3. **充足煞車靜音間隔（48–65ms）**：所有雙段組合拉開靜音煞停空檔，確保段落分明不糊成一團。
 * 4. **搶佔式 `vibrator.cancel()`**：連續快速點擊（`< 60ms`）與高優先權事件先切斷殘餘佇列再擊發，杜絕波形重疊。
 * 5. **橋接操作音效（解耦開關）**：於 [ProvideTactileHaptics] 自動掛載 [LocalTactileSounds]，
 *    各語意事件會獨立分派至 [TactileSounds]（嚴格依 [com.example.totalcheck.data.preferences.SoundSettings]
 *    各自判斷，關閉震動絕不靜音音效，關閉音效亦不影響震動）。
 */
@Stable
internal class TactileHaptics(context: Context) {
    private val appContext: Context = context.applicationContext

    @Volatile
    var settings: HapticSettings = HapticSettings()

    @Volatile
    var sounds: TactileSounds? = null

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

    // 單一固定最佳化波形庫（啟動期建立一次，執行期 O(1) 讀取）
    private val effectBank: HapticEffectBank = buildStandardBank()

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
     * - 第三順位（僅舊裝置兜底）：4–8ms 高振幅尖峰搭配 48–65ms 煞車靜音間隔。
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

    // ─── 統一標準波形組：系統手勢級俐落短脈衝 ───

    private fun buildStandardBank(): HapticEffectBank {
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

        val holdChargePulses = buildHoldPulses(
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

    private fun buildHoldPulses(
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

    private fun emptyBank(): HapticEffectBank = HapticEffectBank(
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

    fun performUiClick(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playUiClick()
        }
        if (!settings.effectiveUiClicks) return
        if (!tryClaimChannel(PRIO_LIGHT, UI_CLICK_DEBOUNCE_MS)) return
        dispatchViewThenFallback(
            viewConstant = HapticFeedbackConstants.KEYBOARD_TAP,
            fallbackEffect = effectBank.uiClick,
            preemptRapid = true
        )
    }

    fun performTabSwitch(fromListSwipe: Boolean = false, playSound: Boolean = true) {
        if (playSound) {
            sounds?.playTabSwitch(fromListSwipe = fromListSwipe)
        }
        val enabled = if (fromListSwipe) settings.effectiveListAndDrag else settings.effectiveUiClicks
        if (!enabled) return
        if (!tryClaimChannel(PRIO_TAB, TAB_SWITCH_DEBOUNCE_MS)) return
        dispatchViewThenFallback(
            viewConstant = standardTabSwitchViewConstant(),
            fallbackEffect = effectBank.tabSwitch,
            preemptRapid = true
        )
    }

    fun performUiToggle(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playUiToggle()
        }
        if (!settings.effectiveUiClicks) return
        if (!tryClaimChannel(PRIO_TOGGLE, UI_TOGGLE_DEBOUNCE_MS)) return
        dispatchViewThenFallback(
            viewConstant = standardToggleViewConstant(),
            fallbackEffect = effectBank.uiToggle,
            preemptRapid = true
        )
    }

    fun performDestructiveConfirm(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playDestructiveConfirm()
        }
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        dispatchViewThenFallback(
            viewConstant = standardDestructiveViewConstant(),
            fallbackEffect = effectBank.destructiveConfirm,
            preemptRapid = true
        )
    }

    fun performErrorShake(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playErrorAlert()
        }
        if (!settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(effectBank.errorShake, preemptRapid = true)
    }

    // ─── 分組 2：列表、拖曳與全部完成 ───

    fun performAllCompleted(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playAllCompleted()
        }
        if (!settings.effectiveListAndDrag && !settings.effectiveUiClicks) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(effectBank.allCompleted, preemptRapid = true)
    }

    fun performListScrollDetent() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastScrollDetentUptimeMs < SCROLL_DETENT_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 10L)) return
        lastScrollDetentUptimeMs = nowMs
        emit(effectBank.listScrollDetent, preemptRapid = false)
    }

    fun performListBoundaryThud() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastBoundaryThudUptimeMs < BOUNDARY_THUD_DEBOUNCE_MS) return
        tryClaimChannel(PRIO_DRAG, 0L)
        lastBoundaryThudUptimeMs = nowMs
        emit(effectBank.listBoundaryThud, preemptRapid = true)
    }

    fun performDragPickup(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playDragPickup()
        }
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(effectBank.dragPickup, preemptRapid = true)
    }

    fun performDragReorderSwap(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playDragReorderSwap()
        }
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastDragSwapUptimeMs < DRAG_SWAP_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_DRAG, 12L)) return
        lastDragSwapUptimeMs = nowMs
        emit(effectBank.dragReorderSwap, preemptRapid = false)
    }

    fun performDragDrop(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playDragDrop()
        }
        if (!settings.effectiveListAndDrag) return
        tryClaimChannel(PRIO_DRAG, 0L)
        emit(effectBank.dragDrop, preemptRapid = true)
    }

    // ─── 分組 3：長按蓄力與滾輪 ───

    fun performHoldChargePulse(progress: Float) {
        if (!settings.effectiveHoldAndWheel) return
        val pulses = effectBank.holdChargePulses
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

    fun performHoldChargeComplete(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playHoldChargeComplete()
        }
        if (!settings.effectiveHoldAndWheel) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        emit(effectBank.holdChargeComplete, preemptRapid = true)
    }

    fun performWheelTick(playSound: Boolean = true) {
        if (playSound) {
            sounds?.playWheelTick()
        }
        if (!settings.effectiveHoldAndWheel) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastWheelTickUptimeMs < WHEEL_TICK_DEBOUNCE_MS) return
        if (!tryClaimChannel(PRIO_TICK, 8L)) return
        lastWheelTickUptimeMs = nowMs
        emit(effectBank.wheelTick, preemptRapid = false)
    }

    /**
     * 全域設定面板將觸覺開關由「關」切為「開」時的即時代表試震，不等待非同步 DataStore 回寫。
     */
    fun performGroupEnablePreview(group: HapticPreviewGroup) {
        tryClaimChannel(PRIO_CRITICAL, 0L)
        when (group) {
            HapticPreviewGroup.Master,
            HapticPreviewGroup.UiClicks -> {
                dispatchViewThenFallback(
                    viewConstant = standardToggleViewConstant(),
                    fallbackEffect = effectBank.uiToggle,
                    preemptRapid = true
                )
            }
            HapticPreviewGroup.ListAndDrag -> emit(effectBank.dragPickup, preemptRapid = true)
            HapticPreviewGroup.HoldAndWheel -> emit(effectBank.wheelTick, preemptRapid = true)
        }
    }

    /**
     * 全域設定面板將觸覺開關由「開」切為「關」時的收尾輕擊回饋（確認開關已被點擊關閉）。
     */
    fun performGroupToggleOffFeedback() {
        if (!settings.masterEnabled) return
        tryClaimChannel(PRIO_CRITICAL, 0L)
        dispatchViewThenFallback(
            viewConstant = HapticFeedbackConstants.KEYBOARD_TAP,
            fallbackEffect = effectBank.toggleOffTick,
            preemptRapid = true
        )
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
 * 根節點觸覺引擎提供器：統一建立單例 [TactileHaptics]、同步 [HapticSettings]、
 * 綁定根視圖 [LocalView.current]，並掛載 [LocalTactileSounds] 以橋接獨立控制之操作音效。
 */
@Composable
internal fun ProvideTactileHaptics(
    settings: HapticSettings,
    content: @Composable () -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val view = LocalView.current
    val sounds = LocalTactileSounds.current
    val tactileHaptics = remember(appContext) { TactileHaptics(appContext) }
    tactileHaptics.settings = settings
    tactileHaptics.sounds = sounds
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
    val sounds = LocalTactileSounds.current
    val provided = LocalTactileHaptics.current
    if (provided != null) {
        provided.sounds = sounds
        provided.attachView(view, force = false)
        return provided
    }
    val appContext = LocalContext.current.applicationContext
    val settings = LocalHapticSettings.current
    val fallback = remember(appContext) { TactileHaptics(appContext) }
    fallback.settings = settings
    fallback.sounds = sounds
    fallback.attachView(view, force = false)
    return fallback
}
