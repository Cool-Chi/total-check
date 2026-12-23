<!-- tpl: SKILLS v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 專案技能庫索引 (`docs/skills/README.md`)

> 供本機 Agent 與 AI Studio 按需讀取之專屬技能 (僅本機可寫, 以 `excludePaths` 防回流; 詳見 `AGENTS.md` §1, §5.3). 採漸進式載入: 依「適用場景」僅開啟命中之單一 `SKILL.md`.
> 另見獨立按需文件: 格式參考 [advanced-interaction-design](../advanced-interaction-design/SKILL.md), 音效指南 [SOUND_EFFECTS_GUIDE.md](../SOUND_EFFECTS_GUIDE.md).

## 1. 動效技能庫 (Compose Motion Skills)

由 TotalCheck Jetpack Compose 動效提煉之去業務耦合 `SKILL.md`:

| 名稱 | 路徑 | 核心物理參數摘要 | 適用場景 |
| :--- | :--- | :--- | :--- |
| Liquid Tab Indicator (液態分段指示器) | `liquid-tab-indicator/SKILL.md` | 雙 `Animatable`; fast `ζ0.82/k550`, slow `ζ0.88/k380`; `clipPath` 反色; 暗化 `0.08` | 2~4 段模式切換, 設定分段 |
| Expanding Tag Selection (標籤擠開預熱) | `expanding-tag-selection/SKILL.md` | 選中 `1.08f`; 鄰距 `+4.dp*t`; 重排 `ζ0.78/k460`; 遠距 `320ms`; `DstIn` 32dp | Pager 頁籤, 可排序標籤列 |
| Radial Theme Transition (圓形擴散切換) | `radial-theme-transition/SKILL.md` | 快照 `0.6f`; `R=hypot(max(X,W-X),max(Y,H-Y))`; `400ms` `EaseOut`; `Mutex` 防抖 | 亮暗主題切換, 整頁視圖互換 |
| Slide-Out Cancel Tactile (按壓滑出取消) | `slide-out-cancel-tactile/SKILL.md` | `0.94f`+`1.5.dp`; 按下 `ζ0.85/k920`; 回彈 `ζ0.82/k620`; 鎖定 `70ms`; `44.dp` | 按鈕/Chip/Tab 觸控回饋 |
| IME-Anchored Scoped Modal (鍵盤定錨彈窗) | `ime-anchored-scoped-modal/SKILL.md` | 預設 IME `300.dp`, 穩定 `180ms`; 抬升 `ime*0.5`; `0.92f`+`20.dp`; 200/250/150ms | 輸入型 Dialog / Sheet |
| Startup Skeleton Shimmer (微光骨架屏) | `startup-skeleton-shimmer/SKILL.md` | `withFrameNanos` 單時鐘; 週期 `1000ms`; 錯峰 `80ms*idx`; 最短 `700ms` | 冷啟動/首次載入占位 |
| Stacked Card Scroll (雙向卡片堆疊) | `stacked-card-scroll/SKILL.md` | `MAX_STACK_DEPTH 3`; 縮放 `0.04/層`; peek `8.dp`; 重排 `ζ0.8/k380`; 展開 `ζ0.85/k340` | 卡片/待辦長列表 |
| Overscroll Accordion Damping (手風琴阻尼) | `overscroll-accordion-damping/SKILL.md` | 斜率 `0.55f`; max `72.dp`; 0.76/0.24; 範圍 5 項; 回彈 `ζ1.0/k420`; Fling `0.55` | 自訂捲動容器邊界回饋 |
| Drag-to-Reorder (懸浮拖拽排序) | `drag-to-reorder/SKILL.md` | 升起 `1.06f`/`1.03f`; 虛線 `[12,8]`/`[14,10]`; 讓位 `ζ0.78/k460`; 落位 `ζ0.8/k420` | 頁籤/清單/網格排序 |
| Staggered Bulk Selection (錯峰批量切換) | `staggered-bulk-selection/SKILL.md` | 延遲 `20+idx*35ms` (<=560); 窗 `delay+450ms`; 脈衝 `1.045f` (`ζ0.7/k900`->`ζ0.45/k360`) | 全部重置/批量取消勾選 |
| Spring Stepper Progress (進度條過衝回彈) | `spring-stepper-progress/SKILL.md` | 進度 `ζ0.65/k320` (clamp 0..1); 過衝 `x0.08/y0.45`; 徽章 `1.18/0.90`->`ζ0.4/k420` | 任務/步驟/上傳進度條 |
| Hold-to-Delete Perimeter Ring (長按刪除環) | `hold-to-delete-perimeter-ring/SKILL.md` | 按住 `150ms`; 填滿 `1000ms`; 退回 `<=300ms`; 退出 `160ms`/`0.88f`; `PathMeasure` | 免對話框的危險操作 |
| Neighbor Ripple Wave (鄰近波紋連動) | `neighbor-ripple-wave/SKILL.md` | 層延遲 `35ms`; `320ms`; 衰減 `exp(-0.48(d-1))`; max 距離 `9`; 同時 `3` 波; `6.dp` | 勾選/開關列表連動回饋 |
| Magnetic Attraction (磁吸效果) | `magnetic-attraction/SKILL.md` | 遲滯 `enter`/`exit=1.25x`; 權重 `(1-d/r)^1.6`; `ζ0.85/k520` 追隨; `w>=0.35` 提交 | 拖放目標, 吸附槽位, 對齊 |
| Scoped Modal Transition (局部模態彈窗) | `scoped-modal-transition/SKILL.md` | 遮罩 `180ms` Linear; 面板 `220ms` 貝茲 (`0.98f`+`8.dp`); 退場 `150ms`; 焦點陷阱 | 卡片內嵌確認窗, 局部設定窗 |
| Progressive Hold Card Expansion (漸進展開) | `progressive-hold-card-expansion/SKILL.md` | `80ms`+`420ms` 蓄力; 8 階震動 (`72->34ms`); `0.985f`+藍框; 單軸 `smoothstep` | 長按展開內嵌設定卡片 |
| Liquid Icon-to-Dot Pager Indicator (液態指示條) | `liquid-icon-dot-pager-indicator/SKILL.md` | 三層 (圖示->膠囊->`clipPath` 6dp 圓點); `ζ0.82/k550`, `ζ0.88/k380`; Draw 預拉伸 | 高密度輪播分頁, 頂部導覽 |
| Center-focus Scaling (中心聚焦縮放) | `center-focus-scaling/SKILL.md` | `layoutInfo` 中心距+`smoothstep`; 縮放 `X:0.90/Y:0.86`, `alpha 0.84`; `settledPage` | 卡片瀏覽, 設定輪播 |

### 動效通用約定

- **零重組**: 動畫值以 `() -> Float` 或 `Animatable` 傳遞, 僅於 `graphicsLayer` / `drawBehind` / `drawWithContent` / `Layout` placement 讀取.
- **ReducedMotion**: 各技能皆定義降級 (`snapTo`, 取消縮放/位移, 略過波次).
- **無障礙**: 保留語意, 鍵盤操作與自訂動作; 手勢動效須提供非手勢替代.
- **來源標註**: 位於呼叫端之規格值 (`DistantTabTransition` 320ms, 批量延遲公式, 骨架 700ms 門檻, 進度彈簧) 均於各 `SKILL.md` 標明.

## 2. 工程品質與安全技能庫 (Engineering & Security Skills)

依 TotalCheck 純離線單模組憲法 (零第三方網路/測試依賴, `app/compose_stability.conf`, Guard 1-8) 裁剪:

| 名稱 | 路徑 | 核心涵蓋範圍 | 適用場景 |
| :--- | :--- | :--- | :--- |
| Jetpack Compose Performance (Compose 效能審計) | `jetpack-compose-performance/SKILL.md` | 含 `references/` 細則; Phase Deferral, Backwards Write, `Modifier.Node`, `drawWithCache`, `Path.rewind()`, Strong Skipping, Effect 陷阱 | 新增/重構 Compose UI, 排查重組掉幀 |
| Kotlin Coroutines & Flows (協程併發與測試) | `kotlin-coroutines-flows/SKILL.md` | 結構化併發, `Channel(UNLIMITED)` FIFO, `StateFlow` 切片, `BroadcastReceiver` `goAsync()`, `kotlinx-coroutines-test` (`setMain` 外包 `runTest`) | ViewModel, 倉儲交易, 小工具與協程測試 |
| Android Intent Security (元件與 Intent 安全) | `android-intent-security/SKILL.md` | `AndroidManifest.xml` `exported`, `PendingIntent.FLAG_IMMUTABLE`, `onNewIntent` 重入驗證, `IntentSanitizer`, `ADR-013` 直啟契約 | Manifest, 通知/鬧鐘/小工具 Intent, SAF, `SnoozeOverlayActivity` |
