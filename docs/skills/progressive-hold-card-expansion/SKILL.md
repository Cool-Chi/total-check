---
name: progressive-hold-card-expansion
description: 長按蓄力（80ms 緩衝＋420ms 漸進硬體震動、微下沉 0.985f、邊框由灰漸變主色藍並加粗，提前放開 180ms 退回）接續單一連續物理軸無縫展開／對稱關閉卡片的混合感官動效。
---

# Progressive Hold Card Expansion | 漸進蓄力與單軸無縫卡片展開

> 來源：`CapsuleComponents.kt`（`CapsuleProgressModule` 蓄力展開與鏡像收合）、`TactileHaptics.kt`（`performHoldChargePulse`、`performHoldChargeComplete`）。

## 核心作用與適用場景

- **變化起點**：長按資訊卡非按鈕空白區域；經 `80ms` 點擊緩衝後啟動 `420ms` 蓄力。
- **操作落點**：蓄力達 `100%` 時觸發沉穩確認震動並由原卡片無縫展開為倍高多頁設定容器；點擊右上角變形關閉鈕（`✕`）或返回鍵時立即鏡像收回（關閉無需蓄力與持續震動）。
- **誰跟著回應**：卡片外框線色與線寬（漸變主色加粗）、卡片輕微按壓縮放（`0.985f` → 展開彈回 `1.0f`）、硬體低頻漸強脈衝震動、右上角按鈕雙向變形、內部圖層依 `smoothstep` 重疊溶轉，以及外層列表 1:1 讓位。
- **周圍是否讓位**：外層下方列表透過可觀察高度狀態在 `Layout` 階段 1:1 向下讓位；蓄力階段自身高度不變，僅微下沉呈現按壓張力。
- 適用：以「長按開啟進階內嵌面板」取代額外設定按鈕的高密度單頁介面。

## 狀態機與物理參數規範 (Mathematical & Physics Specs)

| 項目 | 數值 / 公式 |
| :--- | :--- |
| 階段狀態機 | `COLLAPSED → (HoldCharge 80ms+420ms) → EXPANDING → OPEN → (直接點擊關閉) → COLLAPSING → COLLAPSED` |
| 蓄力緩衝期 | `80ms`（過濾誤觸與滑動，僅超過時間且未按到子按鈕才開始蓄力動畫與震動） |
| 蓄力充填期 | `holdChargeAnim: Animatable(0f)`；`420ms` `LinearEasing` → `1f`；放開／滑離 `touchSlop`／消費 → 立即取消震動並 `180ms` `FastOutSlowInEasing` 退回 `0f` |
| 漸進震動階梯 | 預先配置 8 階效果（0 重組／0 分配）：API 30+ `PRIMITIVE_LOW_TICK` 強度 `0.18f → 0.95f`；API 26–29 `OneShot(8..16ms, 35..185)`；脈衝間隔 `lerp(72ms, 34ms, p)`；`24ms` 防抖 |
| 蓄力完成震動 | `holdCharge == 1f` 觸發：API 31+ `PRIMITIVE_THUD (0.85f)` / API 30 `LOW_TICK (1f)` / 降級 `OneShot(24ms, 210)`；同步彈簧釋放縮放 `spring(0.72f, 420f)` → `0f` |
| 蓄力視覺張力 | 卡片整體 `scale = lerp(1f, 0.985f, holdCharge)`；外框藍度 `borderBlue = COLLAPSED ? holdCharge : (EXPANDING && fromHold ? 1f : expandP)`（零閃爍無縫承接） |
| 藍框漸變規格 | 色票 `outlineVariant → primary@0.72f`；線寬 `lerp(1.dp, 1.6.dp, borderBlue)` |
| 單軸展開／收合 | 單一 `transitionProgressAnim: Animatable(0f)`；開啟 `spring(0.86f, 270f, 0.0005f)`；關閉 `spring(0.88f, 310f, 0.0005f)`（無退場等待鎖） |
| 無縫交疊子區間 | `p = transitionProgressAnim.value`：原內容淡出 `1 - smoothstep(0.00, 0.36, p)`；按鈕變形 `smoothstep(0.05, 0.85, p)`；頂列 `smoothstep(0.22, 0.72, p)`；主卡 `smoothstep(0.24, 0.82, p)`；鄰卡 `smoothstep(0.46, 1.00, p)` |
| ReducedMotion | `holdCharge` 略過漸進震動僅靜默延遲；`EXPANDING` / `COLLAPSING` 直接 `snapTo(1f / 0f)` |

## 零重組與渲染管線設計 (Zero-Recomposition Pipeline)

1. **雙 `Animatable` 全程不上 Compose 樹**：`holdChargeAnim` 與 `transitionProgressAnim` 僅於 `.graphicsLayer`、`.layout`（單純高度插值）與 `.drawWithContent`（藍框繪製）讀取。
2. **硬體震動效果預先建立**：8 階 `VibrationEffect` 與完成 `THUD` 於 init 階段一次配置成陣列，蓄力迴圈內不產生任何 GC 物件。
3. **單軸 `smoothstep` 徹底消除兩段式斷層**：展開時 `p` 達 `0.22` 即開始淡入新介面（與 `0.00..0.36` 舊介面退場重疊 14%，零空白）；關閉時不鎖死容器高度，點擊即刻以同一條 `p` 軸鏡像收回並於 `p == 0` 卸載面板。

## 核心實作骨架 (Jetpack Compose Reference Snippet)

```kotlin
private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
fun ProgressiveHoldExpandableCard(
    phase: PanelPhase,
    onTriggeredByHold: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (pProvider: () -> Float) -> Unit
) {
    val holdCharge = remember { Animatable(0f) }
    val transition = remember { Animatable(0f) }
    // ... pointerInput: delay(80) -> parallel haptic pulse loop + holdCharge.animateTo(1f, 420ms Linear) -> complete haptic & open;
    // early release cancels job & rewinds holdCharge to 0f in 180ms.
    // Surface modifiers read holdCharge.value & transition.value inside graphicsLayer / layout / drawWithContent,
    // deriving border color/width, scale(1f -> 0.985f), height, and smoothstep sub-layer reveals with zero recomposition.
}
```

## Copyable Implementation Prompt (English)

```text
Implement a progressive hold-to-expand card interaction in Jetpack Compose with zero recomposition during animations:
1. Hold Charge Phase (80ms grace + 420ms charge): On pointer down on non-button area, wait 80ms; if not moved past touchSlop or consumed by children, animate holdChargeAnim (Animatable 0f -> 1f over 420ms LinearEasing) while running a parallel haptic pulse loop using 8 pre-allocated progressive VibrationEffects (API 30+ PRIMITIVE_LOW_TICK scaling 0.18..0.95, API 26-29 OneShot 8..16ms / amp 35..185; pulse interval ramping linearly from 72ms down to 34ms). Simultaneously scale card to 0.985f and interpolate border color from outlineVariant to primary@0.72 and stroke width 1dp -> 1.6dp in drawWithContent. On completion, fire a completion haptic (PRIMITIVE_THUD), release holdChargeAnim back to 0f with spring(0.72, 420), and keep border blue seamless (1f) into EXPANDING. On early release/cancel, stop pulses immediately and rewind holdChargeAnim to 0f in 180ms FastOutSlowInEasing.
2. Unified Single-Axis Expansion & Direct Collapse: Drive container height and all sub-layer transitions from a single transitionProgressAnim (Animatable 0f..1f) using spring(0.86, 270) on open and direct mirror collapse spring(0.88, 310) on close without waiting for sublayers or playing progressive vibration. Derive overlapping sub-progress curves strictly in graphicsLayer/layout/draw using smoothstep: normal content alpha = 1 - smoothstep(0.00, 0.36, p), corner button morph = smoothstep(0.05, 0.85, p), header = smoothstep(0.22, 0.72, p), center panel = smoothstep(0.24, 0.82, p), neighbor cards = smoothstep(0.46, 1.00, p). Support ReducedMotion by snapping animations.
```
