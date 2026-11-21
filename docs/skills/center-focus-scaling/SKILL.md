---
name: center-focus-scaling
description: 以滾動容器真實可見中心為基準計算中心距離，搭配 smoothstep 有限範圍縮放、高可讀性弱化、底緣錨定安全間距、Draw 階段零重組框線強化，以及視覺焦點與業務選擇解耦的中心聚焦輪播規範。
---

# Center-focus Scaling | 中心聚焦縮放

> 來源：`InfoCardSettingsPanel.kt`（`computeCenterFocusMetrics` 與設定面板 4 卡片無限循環 `HorizontalPager`）。

## 核心作用與適用場景

- **變化起點**：使用者左右拖曳、甩滑（Fling）或點擊相鄰卡片／頂部頁籤指示器進行橫向輪播切換。
- **操作落點**：靠近滾動容器真實可見中心（`containerCenterPx`）的卡片平滑放大至完整比例（`1.00f`）與滿飽和框線；離開中心之相鄰卡片逐漸縮小、微降並柔化邊框與透明度，讓視覺重心自然匯聚於中心卡片，同時清楚保留左右鄰卡邊緣作為結構暗示。
- **視覺與業務分離**：滑動途中「誰離中心最近」僅驅動視覺放大、框線深淺與上層 `zIndex`；業務狀態同步（寫入當前啟用分頁索引、收合鍵盤、清除焦點與觸覺段位回饋）嚴格等到 `pagerState.settledPage` 真正停靠或使用者明確點擊切換時才觸發。
- **適用場景**：卡片瀏覽、設定項目輪播、媒體選取與需突出當前焦點又須兼顧相鄰項目辨識與防誤觸之橫向內容流。

## 核心設計原則（5 大準則）

1. **以真實滾動容器為基準**：取 `pagerState.layoutInfo` 之真實 `viewportSize.width * 0.5f` 與 `beforeContentPadding + pageOffset + pageSize * 0.5f` 計算相對容器中心的距離，不預設等於螢幕幾何中心，確保任意內距或視窗寬度變動下仍準確居中。
2. **有限範圍縮放且不減損可讀性**：縮放區間收斂於 `1.00f → X:0.90f / Y:0.86f`，輔助弱化僅使用 `alpha 1.00f → 0.84f` 搭配 `0.14f` 極淺底色遮罩與 `outlineVariant` 框線漸層，鄰卡標題與內容仍維持清晰可讀。
3. **穩定佈局尺寸搭配安全間距**：每張卡片維持固定測量尺寸（`fillMaxSize()`），僅於 `graphicsLayer` 套用視覺縮放，避免每一幀變動佈局引發相鄰項跳動或重排；並透過底緣垂直軸心（`pivotY = 0.90f`）＋ `4.dp` 側卡微降，確保頂緣切頁時絕對低於右上角懸浮關閉鈕。
4. **視覺焦點與業務選擇解耦（含側卡防誤觸攔截）**：視覺聚焦完全由即時中心距離驅動；`onActiveCardIndexChanged`、鍵盤收合與段位震動只在 `settledPage` 停靠後執行。對於非正中央（`virtualPage != currentPage`）之側卡，掛載無波紋覆蓋層攔截點擊，改為平滑滾動該卡至中心焦點，防止使用者誤觸側卡內部按鈕。
5. **零重組與低測量開銷**：`computeCenterFocusMetrics` 僅於 `graphicsLayer {}` 與 `drawWithContent {}` 階段讀取 `pagerState.layoutInfo`；所有卡片 `Surface` 背景與框線皆固定不隨狀態重組，焦點框線強化直接於 Draw 階段線性插值繪製。

## 狀態機與數學物理參數 (Mathematical & Physics Specs)

| 項目 | 數值 / 公式 |
| :--- | :--- |
| 容器與卡片中心 | `containerCenterPx = viewportWidthPx * 0.5f`；`pageCenterPx = layoutInfo.beforeContentPadding + pageOffsetPx + pageSizePx * 0.5f` |
| 正規化中心距離 | `signedNorm = ((pageCenterPx - containerCenterPx) / (pageSizePx + pageSpacing)).coerceIn(-1f, 1f)`；`easedDistance = smoothstep(0f, 1f, abs(signedNorm))`；`focusWeight = 1f - easedDistance` |
| 縮放與透明度曲線 | `scaleX = lerp(1.00f, 0.90f, easedDistance)`；`scaleY = lerp(1.00f, 0.86f, easedDistance)`；`alpha = lerp(1.00f, 0.84f, easedDistance)` |
| 安全間距錨點 | `pivotX = (0.5f - signedNorm * 0.45f).coerceIn(0.05f, 0.95f)`、`pivotY = 0.90f`（貼近底緣縮放）；`sideDropY = lerp(0f, 4.dp, easedDistance)` |
| Draw 階段視覺強調 | `drawRoundRect` 疊加 `surfaceContainerLow.copy(alpha = 0.14f * easedDistance)`，並以 `lerpColor(outlineVariant.copy(0.65f), outlineVariant, focusWeight)` 繪製 `1.dp` 圓角外框 |
| 業務同步觸發點 | 頂部指示條跟隨 `currentPage`；`LaunchedEffect(settledLogicalIndex)`（即 `pagerState.settledPage`）才更新 `onActiveCardIndexChanged`、收合鍵盤並觸發 `TextHandleMove` |
| ReducedMotion | 側卡與指示條點擊切換改用 `pagerState.scrollToPage(...)`；靜止聚焦比例仍維持一致 |

## 驗收清單 (Acceptance Checklist)

- **連續性**：慢速拖曳、快速 Fling 甩滑與中途折返滑動均平滑連續；跨過 `0.5` 換頁點瞬間無縮放跳幀或閃爍。
- **尺寸自適應**：容器寬度調整、橫縱轉向或面板展開進退場途中，中心計算始終對齊真實滾動容器。
- **零循環重排**：縮放與外框強調完全在 Render Node / Canvas 層完成，不更動子元件測量尺寸。
- **防誤觸與解耦**：輕點側邊縮小的鄰卡只會將其滾動至中央而不誤觸其內部元件；快速滑過某頁但不停靠時不觸發該頁業務切換。

## 核心實作骨架 (Jetpack Compose Reference Snippet)

```kotlin
private fun computeCenterFocusMetrics(
    virtualPage: Int,
    pagerState: PagerState,
    fallbackViewportWidthPx: Int
): CenterFocusMetrics {
    val layoutInfo = pagerState.layoutInfo
    val pageSizePx = layoutInfo.pageSize
    val viewportWidthPx = if (layoutInfo.viewportSize.width > 0) layoutInfo.viewportSize.width else fallbackViewportWidthPx
    val rawSignedNorm = if (pageSizePx > 0 && viewportWidthPx > 0) {
        val pageStepPx = (pageSizePx + layoutInfo.pageSpacing).coerceAtLeast(1).toFloat()
        val containerCenterPx = viewportWidthPx * 0.5f
        val visiblePage = layoutInfo.visiblePagesInfo.firstOrNull { it.index == virtualPage }
        val pageOffsetPx = visiblePage?.offset?.toFloat()
            ?: layoutInfo.visiblePagesInfo.firstOrNull()?.let { anchor ->
                anchor.offset.toFloat() + (virtualPage - anchor.index) * pageStepPx
            }
            ?: (((virtualPage - pagerState.currentPage) - pagerState.currentPageOffsetFraction) * pageStepPx)
        val pageCenterPx = layoutInfo.beforeContentPadding + pageOffsetPx + pageSizePx * 0.5f
        ((pageCenterPx - containerCenterPx) / pageStepPx).coerceIn(-1f, 1f)
    } else {
        ((virtualPage - pagerState.currentPage) - pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
    }
    val absDistance = rawSignedNorm.absoluteValue.coerceIn(0f, 1f)
    val easedDistance = smoothstep(0f, 1f, absDistance)
    return CenterFocusMetrics(rawSignedNorm, absDistance, easedDistance, focusWeight = 1f - easedDistance)
}
```

## Copyable Implementation Prompt (English)

```text
Implement zero-recomposition Center-focus Scaling on a Jetpack Compose HorizontalPager carousel:
1. Measure true container center in draw/layer phase using pagerState.layoutInfo: compare each page's visual center (beforeContentPadding + pageOffset + pageSize * 0.5f) against containerCenterPx (viewportSize.width * 0.5f, with .onSizeChanged fallback), normalized by (pageSize + pageSpacing) and clamped to [-1f, 1f]. Apply smoothstep easing to obtain easedDistance [0..1] and focusWeight = 1f - easedDistance. Never write per-frame layout measurements back to Composition state.
2. Apply layout-stable transforms inside .graphicsLayer {}: scaleX = lerp(1f, 0.90f, easedDistance), scaleY = lerp(1f, 0.86f, easedDistance), alpha = lerp(1f, 0.84f, easedDistance), bottom-anchored TransformOrigin(pivotX, 0.90f), and subtle +4dp side drop so shrinking side cards never overlap floating header controls and remain legible.
3. Keep inner Surface background and border constant to prevent per-page recompositions; render the subtle unfocused dim overlay (surfaceContainerLow at 0.14f * easedDistance) and smooth 1dp border color interpolation via .drawWithContent {}.
4. Decouple visual focus from business selection: drive live indicator motion from currentPage, but sync active card selection callback, keyboard/focus dismissal, and haptic feedback strictly in LaunchedEffect(settledPage). Intercept taps on non-center pages (virtualPage != currentPage) via a transparent matchParentSize overlay that animates them smoothly into center focus.
```
