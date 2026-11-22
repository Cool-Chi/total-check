package com.example.totalcheck.ui.main

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.example.totalcheck.data.preferences.HapticSettings

/**
 * 統一按鈕／互動元件之點擊觸覺層級：
 * - [LightClick]：一般短按按鈕、頁籤、篩選與彈窗按鈕的清脆極輕點回饋
 * - [ToggleConfirm]：勾選、開關、篩選狀態切換、重置／儲存確認
 * - [DestructiveConfirm]：刪除確認、兩段式覆蓋武裝等警示確認
 * - [None]：由外層手勢（如長按蓄力）自行管理，或靜音按鈕
 */
enum class TactileClickFeedback {
    LightClick,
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
 * 全應用程式統一硬體觸覺震動協調器：
 * - 預先配置所有 [VibrationEffect] 實體，捲動、蓄力與滾輪高頻更新期間維持 0 物件分配（[RULE-07]）。
 * - 嚴格依序檢查：硬體馬達 → Android 系統觸覺開關 → App 總開關 → 對應分組開關 → 毫秒防抖。
 * - API 30+/31+ 使用硬體組合原語（TICK / CLICK / LOW_TICK / THUD），API 26–29 精準降級為分層 OneShot 波形。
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

    // 分組 1：介面點擊
    private val uiClickEffect: VibrationEffect? = buildUiClickEffect()
    private val uiToggleEffect: VibrationEffect? = buildUiToggleEffect()
    private val destructiveConfirmEffect: VibrationEffect? = buildDestructiveConfirmEffect()

    // 分組 2：列表與拖曳
    private val listScrollDetentEffect: VibrationEffect? = buildListScrollDetentEffect()
    private val listBoundaryThudEffect: VibrationEffect? = buildListBoundaryThudEffect()
    private val dragPickupEffect: VibrationEffect? = buildDragPickupEffect()
    private val dragReorderSwapEffect: VibrationEffect? = buildDragReorderSwapEffect()

    // 分組 3：長按蓄力與滾輪
    private val holdChargePulseEffects: Array<VibrationEffect?> = buildHoldChargePulseEffects()
    private val holdChargeCompleteEffect: VibrationEffect? = buildHoldChargeCompleteEffect()
    private val wheelTickEffect: VibrationEffect? = buildWheelTickEffect()

    private var lastUiActionUptimeMs: Long = 0L
    private var lastScrollDetentUptimeMs: Long = 0L
    private var lastBoundaryThudUptimeMs: Long = 0L
    private var lastDragSwapUptimeMs: Long = 0L
    private var lastHoldPulseUptimeMs: Long = 0L
    private var lastWheelTickUptimeMs: Long = 0L

    private fun supportsPrimitive(primitiveId: Int): Boolean {
        val vib = vibrator ?: return false
        if (!hasVibrator || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            vib.areAllPrimitivesSupported(primitiveId)
        }.getOrDefault(false)
    }

    private fun composePrimitive(primitiveId: Int, scale: Float): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            VibrationEffect.startComposition()
                .addPrimitive(primitiveId, scale.coerceIn(0.05f, 1.0f))
                .compose()
        }.getOrNull()
    }

    private fun buildUiClickEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.36f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(9L, 62)
    }

    private fun buildUiToggleEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.58f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.72f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(12L, 95)
    }

    private fun buildDestructiveConfirmEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.68f)?.let { return it }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.82f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(18L, 155)
    }

    private fun buildListScrollDetentEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.85f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(18L, 115)
    }

    private fun buildListBoundaryThudEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.90f)?.let { return it }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(26L, 165)
    }

    private fun buildDragPickupEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.74f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.78f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(16L, 130)
    }

    private fun buildDragReorderSwapEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.65f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.55f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(11L, 90)
    }

    private fun buildHoldChargePulseEffects(): Array<VibrationEffect?> {
        if (vibrator == null || !hasVibrator) return emptyArray()
        val supportsLowTick = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)

        return Array(HOLD_CHARGE_STEP_COUNT) { idx ->
            val f = idx.toFloat() / (HOLD_CHARGE_STEP_COUNT - 1).coerceAtLeast(1)
            if (supportsLowTick && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val scale = (0.18f + 0.77f * f).coerceIn(0.18f, 0.95f)
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
            } else {
                val durationMs = (8L + (8f * f).toLong()).coerceIn(8L, 16L)
                val amplitude = (35 + (150f * f).toInt()).coerceIn(1, 255)
                VibrationEffect.createOneShot(durationMs, amplitude)
            }
        }
    }

    private fun buildHoldChargeCompleteEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.85f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f)?.let { return it }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 1.0f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(24L, 210)
    }

    private fun buildWheelTickEffect(): VibrationEffect? {
        if (vibrator == null || !hasVibrator) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.52f)?.let { return it }
            }
            if (supportsPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                composePrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.35f)?.let { return it }
            }
        }
        return VibrationEffect.createOneShot(8L, 58)
    }

    private fun isSystemHapticEnabled(): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            Settings.System.getInt(
                appContext.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) != 0
        }.getOrDefault(true)
    }

    private fun emit(effect: VibrationEffect?) {
        val vib = vibrator ?: return
        val nonNullEffect = effect ?: return
        if (!isSystemHapticEnabled()) return
        runCatching { vib.vibrate(nonNullEffect) }
    }

    // ─── 分組 1：介面點擊 ───

    fun performClickFeedback(feedback: TactileClickFeedback) {
        when (feedback) {
            TactileClickFeedback.LightClick -> performUiClick()
            TactileClickFeedback.ToggleConfirm -> performUiToggle()
            TactileClickFeedback.DestructiveConfirm -> performDestructiveConfirm()
            TactileClickFeedback.None -> Unit
        }
    }

    fun performUiClick() {
        if (!settings.effectiveUiClicks) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastUiActionUptimeMs < UI_CLICK_DEBOUNCE_MS) return
        lastUiActionUptimeMs = nowMs
        emit(uiClickEffect)
    }

    fun performUiToggle() {
        if (!settings.effectiveUiClicks) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastUiActionUptimeMs < UI_CLICK_DEBOUNCE_MS) return
        lastUiActionUptimeMs = nowMs
        emit(uiToggleEffect)
    }

    fun performDestructiveConfirm() {
        if (!settings.effectiveUiClicks) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastUiActionUptimeMs < UI_CLICK_DEBOUNCE_MS) return
        lastUiActionUptimeMs = nowMs
        emit(destructiveConfirmEffect)
    }

    // ─── 分組 2：列表與拖曳 ───

    fun performListScrollDetent() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastScrollDetentUptimeMs < SCROLL_DETENT_DEBOUNCE_MS) return
        lastScrollDetentUptimeMs = nowMs
        emit(listScrollDetentEffect)
    }

    fun performListBoundaryThud() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastBoundaryThudUptimeMs < BOUNDARY_THUD_DEBOUNCE_MS) return
        lastBoundaryThudUptimeMs = nowMs
        emit(listBoundaryThudEffect)
    }

    fun performDragPickup() {
        if (!settings.effectiveListAndDrag) return
        emit(dragPickupEffect)
    }

    fun performDragReorderSwap() {
        if (!settings.effectiveListAndDrag) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastDragSwapUptimeMs < DRAG_SWAP_DEBOUNCE_MS) return
        lastDragSwapUptimeMs = nowMs
        emit(dragReorderSwapEffect)
    }

    // ─── 分組 3：長按蓄力與滾輪 ───

    fun performHoldChargePulse(progress: Float) {
        if (!settings.effectiveHoldAndWheel) return
        if (holdChargePulseEffects.isEmpty()) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastHoldPulseUptimeMs < HOLD_PULSE_DEBOUNCE_MS) return
        val idx = (progress.coerceIn(0f, 1f) * (holdChargePulseEffects.size - 1))
            .toInt()
            .coerceIn(0, holdChargePulseEffects.lastIndex)
        val effect = holdChargePulseEffects[idx] ?: return
        lastHoldPulseUptimeMs = nowMs
        emit(effect)
    }

    fun performHoldChargeComplete() {
        if (!settings.effectiveHoldAndWheel) return
        emit(holdChargeCompleteEffect)
    }

    fun performWheelTick() {
        if (!settings.effectiveHoldAndWheel) return
        val nowMs = SystemClock.uptimeMillis()
        if (nowMs - lastWheelTickUptimeMs < WHEEL_TICK_DEBOUNCE_MS) return
        lastWheelTickUptimeMs = nowMs
        emit(wheelTickEffect)
    }

    /**
     * 全域設定面板將開關由「關」切為「開」時的即時代表試震，不等待非同步 DataStore 回寫，
     * 讓使用者立刻感受該分組的手感層次。
     */
    fun performGroupEnablePreview(group: HapticPreviewGroup) {
        val effect = when (group) {
            HapticPreviewGroup.Master,
            HapticPreviewGroup.UiClicks -> uiToggleEffect
            HapticPreviewGroup.ListAndDrag -> listScrollDetentEffect
            HapticPreviewGroup.HoldAndWheel -> wheelTickEffect
        }
        emit(effect)
    }

    companion object {
        private const val UI_CLICK_DEBOUNCE_MS = 22L
        private const val SCROLL_DETENT_DEBOUNCE_MS = 32L
        private const val BOUNDARY_THUD_DEBOUNCE_MS = 140L
        private const val DRAG_SWAP_DEBOUNCE_MS = 28L
        private const val HOLD_PULSE_DEBOUNCE_MS = 24L
        private const val WHEEL_TICK_DEBOUNCE_MS = 20L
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
