package com.example.totalcheck.ui.main.tactile

import androidx.annotation.RawRes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 操作音效分組定義（對應全域設定面板「操作音效」卡片 3 個分組開關）：
 * - [UI_CLICKS]：一般按鈕點擊、分頁／清單切換、勾選確認、彈窗開合、刪除確認、錯誤提示、離線語音啟停。
 * - [LIST_AND_DRAG]：新增項目／清單、全部完成慶祝和弦、拖曳抓起／換位極輕微滴答／落位。
 * - [HOLD_AND_WHEEL]：長按蓄力達標提示、3D 時間滾輪與色彩滑桿極輕微低頻刻度滴答。
 */
internal enum class SoundEffectGroup {
    UI_CLICKS,
    LIST_AND_DRAG,
    HOLD_AND_WHEEL,
}

/**
 * 全 App 語意化操作音效識別鍵（共 16 種）。
 *
 * 【日後替換音效檔或微調參數說明】
 * 1. 如欲將任一音效替換為自訂音訊檔（建議短於 0.4 秒、16-bit PCM WAV 或 OGG，44.1 kHz 單聲道）：
 *    - 將音訊檔放入 `app/src/main/res/raw/`（例如 `res/raw/sfx_ui_click.ogg`）。
 *    - 於下方 [SoundEffectCatalog.specs] 對應項目中填入 `rawResId = R.raw.sfx_ui_click`。
 *    - 當 `rawResId != null` 時，[TactileSounds] 會優先直接載入該 `res/raw` 資源，不再合成預設音檔。
 * 2. 如僅欲微調音量、音高或節流間隔：
 *    - 調整 `defaultVolume`（0.0f..1.0f，為相對於系統音量的混音比例）。
 *    - 調整 `defaultRate`（0.5f..2.0f，播放速度／音高倍率，預設 1.0f）。
 *    - 調整 `cooldownMs`（同語意音效最短間隔毫秒數，避免快速連點或滑動過度干擾）。
 * 3. 如欲調整程式合成音色（溫潤清脆預設配方）：
 *    - 修改對應項目的 [SynthRecipe] 頻率、延遲、泛音或衰減係數；快取檔名自動附帶配方雜湊，
 *      變更後無須手動清除 App 快取即會自動重生 WAV。
 * 4. 完整對照表與替換範例請參閱 `docs/SOUND_EFFECTS_GUIDE.md`。
 */
internal enum class SoundEffectId(val fileKey: String) {
    UI_CLICK("ui_click"),
    TAB_SWITCH("tab_switch"),
    UI_TOGGLE("ui_toggle"),
    ITEM_ADD("item_add"),
    MODAL_OPEN("modal_open"),
    MODAL_CLOSE("modal_close"),
    DESTRUCTIVE_CONFIRM("destructive_confirm"),
    ERROR_ALERT("error_alert"),
    VOICE_START("voice_start"),
    VOICE_STOP("voice_stop"),
    ALL_COMPLETED("all_completed"),
    DRAG_PICKUP("drag_pickup"),
    DRAG_SWAP_TICK("drag_swap_tick"),
    DRAG_DROP("drag_drop"),
    HOLD_CHARGE_COMPLETE("hold_charge_complete"),
    WHEEL_TICK("wheel_tick"),
}

/**
 * 單一合成音符段落描述（純離線 PCM 正弦／柔泛音木質音色合成器使用）。
 */
internal data class SynthToneSegment(
    val startMs: Float = 0f,
    val durationMs: Float,
    val startFreqHz: Float,
    val endFreqHz: Float = startFreqHz,
    val gain: Float = 1f,
    val attackMs: Float = 2.5f,
    val decayRate: Float = 6.5f,
    val harmonic2: Float = 0.20f,
    val harmonic3: Float = 0.05f,
)

/**
 * 單一音效之程式合成配方。
 */
internal data class SynthRecipe(
    val totalDurationMs: Float,
    val segments: List<SynthToneSegment>,
) {
    /** 產生穩定雜湊字串供快取檔名使用，修改任何合成參數即自動刷新快取 WAV。 */
    fun cacheSignature(): String {
        var acc = 17
        acc = 31 * acc + totalDurationMs.toBits()
        for (seg in segments) {
            acc = 31 * acc + seg.startMs.toBits()
            acc = 31 * acc + seg.durationMs.toBits()
            acc = 31 * acc + seg.startFreqHz.toBits()
            acc = 31 * acc + seg.endFreqHz.toBits()
            acc = 31 * acc + seg.gain.toBits()
            acc = 31 * acc + seg.attackMs.toBits()
            acc = 31 * acc + seg.decayRate.toBits()
            acc = 31 * acc + seg.harmonic2.toBits()
            acc = 31 * acc + seg.harmonic3.toBits()
        }
        return (acc and 0x7FFFFFFF).toString(16)
    }
}

/**
 * 單一語意音效的完整規格定義。
 */
internal data class SoundEffectSpec(
    val id: SoundEffectId,
    val fileKey: String = id.fileKey,
    val group: SoundEffectGroup,
    @RawRes val rawResId: Int? = null,
    val defaultVolume: Float,
    val defaultRate: Float = 1.0f,
    val cooldownMs: Long,
    val priority: Int = 1,
    val synthRecipe: SynthRecipe,
)

/**
 * TotalCheck 集中式操作音效目錄（溫潤清脆風格）。
 *
 * 所有音色皆採柔和餘弦淡入（杜絕爆音）、自然指數衰減與低失真溫潤二次泛音設計，
 * 音量比例已針對 `USAGE_ASSISTANCE_SONIFICATION` 與系統音量曲線平衡校準。
 */
internal object SoundEffectCatalog {
    const val SAMPLE_RATE_HZ: Int = 44_100
    const val CACHE_SUBDIR: String = "tactile_sfx_v1"

    val specs: Map<SoundEffectId, SoundEffectSpec> = linkedMapOf(
        // ── 介面點擊與切換 ─────────────────────────────────────────────────
        SoundEffectId.UI_CLICK to SoundEffectSpec(
            id = SoundEffectId.UI_CLICK,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_ui_click
            defaultVolume = 0.42f,
            defaultRate = 1.0f,
            cooldownMs = 18L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 32f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 30f,
                        startFreqHz = 690f,
                        endFreqHz = 450f,
                        gain = 0.88f,
                        attackMs = 1.8f,
                        decayRate = 8.2f,
                        harmonic2 = 0.18f,
                        harmonic3 = 0.04f,
                    )
                )
            )
        ),
        SoundEffectId.TAB_SWITCH to SoundEffectSpec(
            id = SoundEffectId.TAB_SWITCH,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_tab_switch
            defaultVolume = 0.40f,
            defaultRate = 1.0f,
            cooldownMs = 30L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 44f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 42f,
                        startFreqHz = 510f,
                        endFreqHz = 640f,
                        gain = 0.85f,
                        attackMs = 2.4f,
                        decayRate = 7.4f,
                        harmonic2 = 0.22f,
                        harmonic3 = 0.04f,
                    )
                )
            )
        ),
        SoundEffectId.UI_TOGGLE to SoundEffectSpec(
            id = SoundEffectId.UI_TOGGLE,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_ui_toggle
            defaultVolume = 0.46f,
            defaultRate = 1.0f,
            cooldownMs = 25L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 88f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 38f,
                        startFreqHz = 587.33f, // D5
                        endFreqHz = 610f,
                        gain = 0.68f,
                        attackMs = 2.0f,
                        decayRate = 7.2f,
                        harmonic2 = 0.20f,
                        harmonic3 = 0.03f,
                    ),
                    SynthToneSegment(
                        startMs = 26f,
                        durationMs = 60f,
                        startFreqHz = 880f, // A5（溫潤微揚五度）
                        endFreqHz = 868f,
                        gain = 0.82f,
                        attackMs = 2.2f,
                        decayRate = 6.2f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.MODAL_OPEN to SoundEffectSpec(
            id = SoundEffectId.MODAL_OPEN,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_modal_open
            defaultVolume = 0.34f,
            defaultRate = 1.0f,
            cooldownMs = 60L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 84f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 82f,
                        startFreqHz = 392f, // G4
                        endFreqHz = 587.33f, // D5
                        gain = 0.78f,
                        attackMs = 10f,
                        decayRate = 5.4f,
                        harmonic2 = 0.18f,
                        harmonic3 = 0.02f,
                    )
                )
            )
        ),
        SoundEffectId.MODAL_CLOSE to SoundEffectSpec(
            id = SoundEffectId.MODAL_CLOSE,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_modal_close
            defaultVolume = 0.30f,
            defaultRate = 1.0f,
            cooldownMs = 60L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 72f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 70f,
                        startFreqHz = 523.25f, // C5
                        endFreqHz = 349.23f, // F4
                        gain = 0.76f,
                        attackMs = 7f,
                        decayRate = 6.0f,
                        harmonic2 = 0.14f,
                        harmonic3 = 0.02f,
                    )
                )
            )
        ),
        SoundEffectId.DESTRUCTIVE_CONFIRM to SoundEffectSpec(
            id = SoundEffectId.DESTRUCTIVE_CONFIRM,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_destructive_confirm
            defaultVolume = 0.48f,
            defaultRate = 1.0f,
            cooldownMs = 60L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 104f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 62f,
                        startFreqHz = 330f, // E4
                        endFreqHz = 220f, // A3
                        gain = 0.80f,
                        attackMs = 2.5f,
                        decayRate = 6.5f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.04f,
                    ),
                    SynthToneSegment(
                        startMs = 34f,
                        durationMs = 68f,
                        startFreqHz = 196f, // G3
                        endFreqHz = 155f,
                        gain = 0.72f,
                        attackMs = 3.0f,
                        decayRate = 5.8f,
                        harmonic2 = 0.12f,
                        harmonic3 = 0.02f,
                    )
                )
            )
        ),
        SoundEffectId.ERROR_ALERT to SoundEffectSpec(
            id = SoundEffectId.ERROR_ALERT,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_error_alert
            defaultVolume = 0.48f,
            defaultRate = 1.0f,
            cooldownMs = 100L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 148f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 62f,
                        startFreqHz = 440f, // A4
                        endFreqHz = 415f,
                        gain = 0.74f,
                        attackMs = 3.0f,
                        decayRate = 6.8f,
                        harmonic2 = 0.18f,
                        harmonic3 = 0.05f,
                    ),
                    SynthToneSegment(
                        startMs = 66f,
                        durationMs = 80f,
                        startFreqHz = 349.23f, // F4
                        endFreqHz = 315f,
                        gain = 0.78f,
                        attackMs = 3.0f,
                        decayRate = 5.8f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.04f,
                    )
                )
            )
        ),
        SoundEffectId.VOICE_START to SoundEffectSpec(
            id = SoundEffectId.VOICE_START,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_voice_start
            defaultVolume = 0.46f,
            defaultRate = 1.0f,
            cooldownMs = 80L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 116f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 48f,
                        startFreqHz = 523.25f, // C5
                        endFreqHz = 535f,
                        gain = 0.72f,
                        attackMs = 3.0f,
                        decayRate = 6.5f,
                        harmonic2 = 0.20f,
                        harmonic3 = 0.03f,
                    ),
                    SynthToneSegment(
                        startMs = 40f,
                        durationMs = 74f,
                        startFreqHz = 783.99f, // G5
                        endFreqHz = 790f,
                        gain = 0.84f,
                        attackMs = 3.0f,
                        decayRate = 5.6f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.VOICE_STOP to SoundEffectSpec(
            id = SoundEffectId.VOICE_STOP,
            group = SoundEffectGroup.UI_CLICKS,
            rawResId = null, // 替換範例：R.raw.sfx_voice_stop
            defaultVolume = 0.42f,
            defaultRate = 1.0f,
            cooldownMs = 80L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 108f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 46f,
                        startFreqHz = 740f, // F#5
                        endFreqHz = 720f,
                        gain = 0.70f,
                        attackMs = 3.0f,
                        decayRate = 6.6f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.02f,
                    ),
                    SynthToneSegment(
                        startMs = 38f,
                        durationMs = 68f,
                        startFreqHz = 493.88f, // B4
                        endFreqHz = 478f,
                        gain = 0.76f,
                        attackMs = 3.0f,
                        decayRate = 5.8f,
                        harmonic2 = 0.14f,
                        harmonic3 = 0.02f,
                    )
                )
            )
        ),

        // ── 列表、拖曳與全部完成 ────────────────────────────────────────────
        SoundEffectId.ITEM_ADD to SoundEffectSpec(
            id = SoundEffectId.ITEM_ADD,
            group = SoundEffectGroup.LIST_AND_DRAG,
            rawResId = null, // 替換範例：R.raw.sfx_item_add
            defaultVolume = 0.48f,
            defaultRate = 1.0f,
            cooldownMs = 35L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 112f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 46f,
                        startFreqHz = 659.25f, // E5
                        endFreqHz = 675f,
                        gain = 0.72f,
                        attackMs = 2.2f,
                        decayRate = 6.8f,
                        harmonic2 = 0.22f,
                        harmonic3 = 0.04f,
                    ),
                    SynthToneSegment(
                        startMs = 34f,
                        durationMs = 76f,
                        startFreqHz = 987.77f, // B5
                        endFreqHz = 978f,
                        gain = 0.84f,
                        attackMs = 2.5f,
                        decayRate = 5.8f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.ALL_COMPLETED to SoundEffectSpec(
            id = SoundEffectId.ALL_COMPLETED,
            group = SoundEffectGroup.LIST_AND_DRAG,
            rawResId = null, // 替換範例：R.raw.sfx_all_completed
            defaultVolume = 0.56f,
            defaultRate = 1.0f,
            cooldownMs = 260L,
            priority = 3,
            synthRecipe = SynthRecipe(
                totalDurationMs = 320f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 120f,
                        startFreqHz = 523.25f, // C5
                        gain = 0.62f,
                        attackMs = 3.0f,
                        decayRate = 5.2f,
                        harmonic2 = 0.22f,
                        harmonic3 = 0.04f,
                    ),
                    SynthToneSegment(
                        startMs = 56f,
                        durationMs = 125f,
                        startFreqHz = 659.25f, // E5
                        gain = 0.66f,
                        attackMs = 3.0f,
                        decayRate = 5.0f,
                        harmonic2 = 0.20f,
                        harmonic3 = 0.04f,
                    ),
                    SynthToneSegment(
                        startMs = 112f,
                        durationMs = 135f,
                        startFreqHz = 783.99f, // G5
                        gain = 0.72f,
                        attackMs = 3.0f,
                        decayRate = 4.8f,
                        harmonic2 = 0.18f,
                        harmonic3 = 0.03f,
                    ),
                    SynthToneSegment(
                        startMs = 168f,
                        durationMs = 150f,
                        startFreqHz = 1046.50f, // C6
                        gain = 0.80f,
                        attackMs = 3.2f,
                        decayRate = 4.4f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.DRAG_PICKUP to SoundEffectSpec(
            id = SoundEffectId.DRAG_PICKUP,
            group = SoundEffectGroup.LIST_AND_DRAG,
            rawResId = null, // 替換範例：R.raw.sfx_drag_pickup
            defaultVolume = 0.38f,
            defaultRate = 1.0f,
            cooldownMs = 40L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 48f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 46f,
                        startFreqHz = 420f,
                        endFreqHz = 610f,
                        gain = 0.82f,
                        attackMs = 2.4f,
                        decayRate = 7.2f,
                        harmonic2 = 0.18f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.DRAG_SWAP_TICK to SoundEffectSpec(
            id = SoundEffectId.DRAG_SWAP_TICK,
            group = SoundEffectGroup.LIST_AND_DRAG,
            rawResId = null, // 替換範例：R.raw.sfx_drag_swap_tick
            defaultVolume = 0.22f,
            defaultRate = 1.0f,
            cooldownMs = 45L,
            priority = 0,
            synthRecipe = SynthRecipe(
                totalDurationMs = 18f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 17f,
                        startFreqHz = 265f,
                        endFreqHz = 175f,
                        gain = 0.84f,
                        attackMs = 1.2f,
                        decayRate = 9.5f,
                        harmonic2 = 0.14f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),
        SoundEffectId.DRAG_DROP to SoundEffectSpec(
            id = SoundEffectId.DRAG_DROP,
            group = SoundEffectGroup.LIST_AND_DRAG,
            rawResId = null, // 替換範例：R.raw.sfx_drag_drop
            defaultVolume = 0.40f,
            defaultRate = 1.0f,
            cooldownMs = 40L,
            priority = 1,
            synthRecipe = SynthRecipe(
                totalDurationMs = 52f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 50f,
                        startFreqHz = 470f,
                        endFreqHz = 305f,
                        gain = 0.84f,
                        attackMs = 2.0f,
                        decayRate = 7.2f,
                        harmonic2 = 0.16f,
                        harmonic3 = 0.03f,
                    )
                )
            )
        ),

        // ── 長按完成與滾輪刻度 ──────────────────────────────────────────────
        SoundEffectId.HOLD_CHARGE_COMPLETE to SoundEffectSpec(
            id = SoundEffectId.HOLD_CHARGE_COMPLETE,
            group = SoundEffectGroup.HOLD_AND_WHEEL,
            rawResId = null, // 替換範例：R.raw.sfx_hold_charge_complete
            defaultVolume = 0.46f,
            defaultRate = 1.0f,
            cooldownMs = 80L,
            priority = 2,
            synthRecipe = SynthRecipe(
                totalDurationMs = 96f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 74f,
                        startFreqHz = 587.33f, // D5
                        endFreqHz = 594f,
                        gain = 0.70f,
                        attackMs = 2.5f,
                        decayRate = 5.8f,
                        harmonic2 = 0.22f,
                        harmonic3 = 0.04f,
                    ),
                    SynthToneSegment(
                        startMs = 18f,
                        durationMs = 76f,
                        startFreqHz = 1174.66f, // D6 柔和八度清脆鎖定音
                        endFreqHz = 1165f,
                        gain = 0.50f,
                        attackMs = 2.5f,
                        decayRate = 6.8f,
                        harmonic2 = 0.10f,
                        harmonic3 = 0.0f,
                    )
                )
            )
        ),
        SoundEffectId.WHEEL_TICK to SoundEffectSpec(
            id = SoundEffectId.WHEEL_TICK,
            group = SoundEffectGroup.HOLD_AND_WHEEL,
            rawResId = null, // 替換範例：R.raw.sfx_wheel_tick
            defaultVolume = 0.18f,
            defaultRate = 1.0f,
            cooldownMs = 36L,
            priority = 0,
            synthRecipe = SynthRecipe(
                totalDurationMs = 14f,
                segments = listOf(
                    SynthToneSegment(
                        startMs = 0f,
                        durationMs = 13f,
                        startFreqHz = 310f,
                        endFreqHz = 195f,
                        gain = 0.80f,
                        attackMs = 1.0f,
                        decayRate = 10.2f,
                        harmonic2 = 0.12f,
                        harmonic3 = 0.02f,
                    )
                )
            )
        ),
    )

    fun specOf(id: SoundEffectId): SoundEffectSpec = requireNotNull(specs[id]) {
        "Missing SoundEffectSpec for $id"
    }

    /**
     * 將 [SynthRecipe] 合成為標準 16-bit 單聲道 44.1 kHz RIFF WAV 位元組陣列。
     * 完全離線運算，不依賴任何外部音訊解碼庫，並確保頭尾零直流偏移與防削波正規化。
     */
    fun renderWavBytes(recipe: SynthRecipe): ByteArray {
        val sampleCount = ((recipe.totalDurationMs / 1000.0) * SAMPLE_RATE_HZ)
            .roundToInt()
            .coerceAtLeast(128)
        val mix = DoubleArray(sampleCount)

        for (seg in recipe.segments) {
            val startIdx = ((seg.startMs / 1000.0) * SAMPLE_RATE_HZ).roundToInt().coerceAtLeast(0)
            val segSamples = ((seg.durationMs / 1000.0) * SAMPLE_RATE_HZ).roundToInt().coerceAtLeast(16)
            val endIdx = (startIdx + segSamples).coerceAtMost(sampleCount)
            val attackSamples = ((seg.attackMs / 1000.0) * SAMPLE_RATE_HZ).roundToInt().coerceAtLeast(4)
            val tailFadeSamples = (segSamples * 0.18).roundToInt().coerceAtLeast(12)

            var phase = 0.0
            for (i in startIdx until endIdx) {
                val localIdx = i - startIdx
                val progress = localIdx.toDouble() / segSamples.toDouble()
                val instantFreq = seg.startFreqHz + (seg.endFreqHz - seg.startFreqHz) * progress
                phase += (2.0 * PI * instantFreq) / SAMPLE_RATE_HZ

                val attackEnv = if (localIdx < attackSamples) {
                    0.5 * (1.0 - cos(PI * localIdx.toDouble() / attackSamples.toDouble()))
                } else {
                    1.0
                }
                val decayEnv = exp(-seg.decayRate * progress)
                val remaining = endIdx - 1 - i
                val tailEnv = if (remaining < tailFadeSamples) {
                    0.5 * (1.0 - cos(PI * remaining.toDouble() / tailFadeSamples.toDouble()))
                } else {
                    1.0
                }
                val env = attackEnv * decayEnv * tailEnv

                // 基音＋溫潤二次泛音＋快速衰減之三次木質瞬態
                val sample = sin(phase) +
                    seg.harmonic2 * sin(2.0 * phase) * exp(-2.2 * progress) +
                    seg.harmonic3 * sin(3.0 * phase) * exp(-5.0 * progress)

                mix[i] += sample * env * seg.gain
            }
        }

        var peak = 0.0
        for (v in mix) {
            val absV = abs(v)
            if (absV > peak) peak = absV
        }
        val normScale = if (peak > 0.92) 0.92 / peak else 1.0

        val dataSize = sampleCount * 2
        val wav = ByteArray(44 + dataSize)
        writeAscii(wav, 0, "RIFF")
        writeIntLE(wav, 4, 36 + dataSize)
        writeAscii(wav, 8, "WAVE")
        writeAscii(wav, 12, "fmt ")
        writeIntLE(wav, 16, 16) // PCM fmt chunk size
        writeShortLE(wav, 20, 1) // PCM format
        writeShortLE(wav, 22, 1) // Mono
        writeIntLE(wav, 24, SAMPLE_RATE_HZ)
        writeIntLE(wav, 28, SAMPLE_RATE_HZ * 2) // Byte rate
        writeShortLE(wav, 32, 2) // Block align
        writeShortLE(wav, 34, 16) // Bits per sample
        writeAscii(wav, 36, "data")
        writeIntLE(wav, 40, dataSize)

        var offset = 44
        for (i in 0 until sampleCount) {
            val pcm = (mix[i] * normScale * 32767.0).roundToInt().coerceIn(-32767, 32767)
            wav[offset] = (pcm and 0xFF).toByte()
            wav[offset + 1] = ((pcm ushr 8) and 0xFF).toByte()
            offset += 2
        }
        return wav
    }

    private fun writeAscii(buffer: ByteArray, offset: Int, text: String) {
        for (i in text.indices) {
            buffer[offset + i] = text[i].code.toByte()
        }
    }

    private fun writeIntLE(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buffer[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buffer[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
}
