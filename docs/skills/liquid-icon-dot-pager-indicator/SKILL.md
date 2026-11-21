---
name: liquid-icon-dot-pager-indicator
description: 整合四格極簡純圖示（未選中）⇄ 極簡實心圓點（已選中）的三層像素級 clipPath 無極過渡指示條，結合非對稱快慢雙彈簧與 Draw 階段跟手拖曳預拉伸。
---

# Liquid Icon-to-Dot Pager Indicator | 液態圖示⇄圓點無極切換指示條

> 來源：`InfoCardSettingsPanel.kt`（`LiquidSettingsPageIndicator`），衍生擴充自 [liquid-tab-indicator](../liquid-tab-indicator/SKILL.md)。

## 核心作用與適用場景

- **變化起點**：使用者左右拖曳下方多頁卡片輪播（`HorizontalPager`，支援無限循環），或直接點擊頂部指示條任一圖示槽位。
- **操作落點**：主色（`primary`）不透明液態膠囊滑過該位置並停駐於當前分頁；被膠囊覆蓋的像素自動呈現對比色（`onPrimary`）極簡圓點，未被覆蓋的其餘分頁維持極簡線條圖示（`onSurfaceVariant`）。
- **誰跟著回應**：兩邊緣雙 `Animatable` 在換頁時以非對稱快慢彈簧拉伸再收攏；手指左右拖曳尚未翻頁前，靠近滑動方向側的膠囊邊緣會先即時前伸預告（最高約 `44%` 格距），翻頁瞬間將既有拉伸量無縫吸收進目標 `Animatable` 避免 1 幀跳動；點擊反色文字／圖示／圓點皆在同軌道完成。
- **周圍是否讓位**：不讓位。軌道寬度與四格槽位寬度完全固定，與兩側頂部按鈕嚴格隔離。
- 適用：上方空間受限（`20~24.dp` 高）、需要兼具「未選中分頁圖示辨識度」與「極簡無縫圓點視覺焦點」之橫向多卡片設定／導覽輪播。

## 狀態機與物理參數規範 (Mathematical & Physics Specs)

| 項目 | 數值 / 公式 |
| :--- | :--- |
| 三層渲染架構 | **Layer 1 (Bottom)**：可互動等寬極簡圖示（`13.dp`）；**Layer 2 (Middle)**：`drawBehind` 不透明 `primary` 液態膠囊遮蔽底層圖示；**Layer 3 (Top)**：`clearAndSetSemantics {}` + `clipPath(indicatorPath)` 繪製 `6.dp` `onPrimary` 圓點 |
| 雙邊緣狀態 | `leadingEdge: Animatable<Float>`、`trailingEdge: Animatable<Float>`（相對軌道 px）；由 `onGloballyPositioned` 僅於尺寸變更時更新 `segmentBounds` |
| 非對稱雙彈簧 | `fastSpring = spring(0.82f, 550f, 0.5f)`；`slowSpring = spring(0.88f, 380f, 0.5f)`（右移時左慢右快，左移時左快右慢） |
| 拖曳預拉伸 (Draw) | 當 `isDragging && currentVirtualPage == settledVirtualPage`：`stretch = currentPageOffsetFraction.coerceIn(-0.5f, 0.5f) * segW * 0.44f`；正向伸長 `rawRight`、負向伸長 `rawLeft` |
| 跨頁無縫吸收 | `currentVirtualPage != settledVirtualPage` 時暫保 `dragStretchHolder.stretchPx`，直到 `LaunchedEffect(selectedIndex)` 啟動當幀用 `snapTo(edge + absorbedStretch)` 吸收後歸零並接續彈簧動畫 |
| 首尾循環處理 | 無限循環輪播（`3 ↔ 0`）直接由目前邊緣以非對稱雙彈簧橫越整條軌道歸位 |
| 尺寸與安全間距 | 外高 `22.dp`（內距 `2.dp`、圓角 `50%`）、寬 `156.dp`；圖示 `13.dp`、圓點 `6.dp`；觸控 `slideOutCancelClickable(sinkScale = 1f, maxDeepenAlpha = 0.08f)` |
| ReducedMotion | 停用跟手預拉伸，切頁直接 `snapTo(bounds.left / bounds.right)` |

## 零重組與渲染管線設計 (Zero-Recomposition Pipeline)

1. **圖示與圓點雙重語意隔離**：底層保留 `Role.Tab`、`selectableGroup()` 與每個分頁的完整無障礙描述；頂層圓點 `Row` 使用 `clearAndSetSemantics {}` 且不掛載點擊修飾符，觸控穿透直達底層並避免螢幕閱讀器重複報讀。
2. **三層同構座標與零物件分配**：Layer 2（膠囊背景）與 Layer 3（圓點遮罩）共用同一個即時幾何函式 `computeLiquidRange(size.width)`，共用單一預配置 `Path`（每幀只呼叫 `reset()` + `addRoundRect()`），動畫與手指慢拖全程 0 次 Composition 重組。
3. **C⁰ 連續預拉伸交接**：拖曳跨越 `0.5` 換頁門檻當下透過 `snapTo(edge + absorbedStretch)` 把已繪製位移轉交給主彈簧，消除跨頁剎那的視覺回彈跳動。

## 核心實作骨架 (Jetpack Compose Reference Snippet)

```kotlin
// Inside clipToBounds() track Box:
// Layer 1 (Bottom interactive Row): weight(1f) slots with slideOutCancelClickable + minimalist 13.dp Icons
// Layer 2 (Middle opaque pill Box matchParentSize):
//   .drawBehind {
//       val (l, r) = computeLiquidRange(size.width)
//       drawRoundRect(color = primary, topLeft = Offset(l, 0f), size = Size(r - l, size.height), cornerRadius = CornerRadius(size.height / 2f))
//   }
// Layer 3 (Top clipped dots Row matchParentSize):
//   .clearAndSetSemantics {}.drawWithContent {
//       val (l, r) = computeLiquidRange(size.width)
//       path.reset(); path.addRoundRect(RoundRect(l, 0f, r, size.height, CornerRadius(size.height / 2f)))
//       clipPath(path) { drawContent() }
//   } // inside: 4 equal weight(1f) boxes each containing a 6.dp CircleShape onPrimary dot
```

## Copyable Implementation Prompt (English)

```text
Implement a 3-layer zero-recomposition liquid icon-to-dot pager indicator in Jetpack Compose (22dp pill height, 156dp width, 4 equal-width segments):
1. Architecture (Bottom -> Middle -> Top inside a clipToBounds track Box):
   - Layer 1 (Interactive): Row of 4 equal weight(1f) Role.Tab slots using slideOutCancelClickable(sinkScale=1f, maxDeepenAlpha=0.08f), each displaying a minimalist 13dp outline/line icon in onSurfaceVariant. Measure segment (left, right) bounds in onGloballyPositioned only when changed.
   - Layer 2 (Opaque Liquid Mask): matchParentSize Box drawing an opaque primary capsule via drawBehind, completely masking any underlying icon pixels within [left, right].
   - Layer 3 (Minimalist Dot Overlay): non-interactive matchParentSize Row (clearAndSetSemantics) of 4 equal weight(1f) centered 6dp solid onPrimary circles, clipped strictly to the exact same liquid pill RoundRect via clipPath in drawWithContent (reuse a single Path).
2. Physics & Drag Pre-Stretch:
   - Drive leadingEdge and trailingEdge Animatable<Float>s with liquid-tab-indicator asymmetric springs (fast = spring(0.82, 550, 0.5), slow = spring(0.88, 380, 0.5); right movement uses slow leading + fast trailing, reversed when moving left). Supports wrap-around sweeps across the full track.
   - In Draw phase only (reading pagerState.currentPageOffsetFraction while dragging on settledPage), extend the leading or trailing edge in the drag direction up to 44% of one segment width; hold that stretch across the page-flip boundary and snap-absorb it into the target edge inside LaunchedEffect before launching the asymmetric springs so handoff has 0px discontinuity. Snap on init or ReducedMotion.
```
