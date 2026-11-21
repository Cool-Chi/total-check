# TotalCheck — 版本里程碑紀錄與待辦路線圖 (`Milestone.md`)

> **當前基準版本**：`v0.24.0`（`versionCode = 16`，新增提醒排程「指定日期」與局部模態膠囊日曆彈窗）
> **關聯文件**：[系統規格書 (`SPEC.md`)](SPEC.md) ｜ [專案交接地圖 (`HANDOFF.md`)](HANDOFF.md) ｜ [性能與潛在問題待修復清單 (`docs/AUDIT_TODO.md`)](docs/AUDIT_TODO.md)

---

## 1. 歷代版本演進總表 (`[MILESTONE-TABLE]` — `v0.0.1` ~ `v0.24.0`)

| 版本標籤 | 里程碑階段 | 核心架構與交付重點 |
| :--- | :--- | :--- |
| `v0.0.1` ~ `v0.1.0` | **M0：UI 外殼定型** | 確立純離線單頁架構、「風格 C」`24.dp` 觸感膠囊模組、原地勾選狀態轉場、`0.97f` 按壓縮放與「只看未帶」過濾切換 |
| `v0.2.0` | **M1：資料持久化基底** | 串接 Room（`checklists` / `check_items`）、Preferences DataStore、首次啟動種子清單與 `WidgetSyncManager` 解耦架構 |
| `v0.3.0` ~ `v0.4.0` | **M2：Edge-to-Edge 與雙軌色彩** | `SystemBarStyle` 動態反轉、HyperOS 精調亮暗色盤 + Material 3 Dynamic Color、`RadialThemeTransitionContainer` 圓形擴散轉場與 `rememberReducedMotion()` |
| `v0.5.0` ~ `v0.6.1` | **M3：多清單分頁與 CRUD 閉環** | `HorizontalPager` 1:1 分頁、清單／項目 CRUD、冷啟動 `ThemeConfig?` 零閃爍、**底部快速輸入列**、**資訊卡重置鈕**與**底部提示條** Undo |
| `v0.7.0` ~ `v0.9.0` | **M4：高階物理動效與骨架屏** | **啟動骨架屏**（`TotalCheckSkeletonShimmer`）、`0.6f` 降採樣多波次主題擴散、**資訊卡進度條**過衝回彈、錯峰重置波浪、`DistantTabTransition` 遠距預熱 |
| `v0.10.0` | **M5：項目堆疊列表與拖曳重排** | 自訂**項目堆疊列表**（`StackedCardScrollLayout`：頂底 3 層立體堆疊、點擊展開、`ItemReflowAnim` / `NeighborRippleWave`）、**項目長按刪除環**、**項目拖曳手把**懸浮排序 |
| `v0.11.0` | **M6：頂部導覽與全域觸控優化** | **清單頁籤列**長按拖曳重排、`SlideOutCancelModifier`（`0.94f` 下沉與 `44.dp` 滑出取消）、**彈窗遮罩宿主**（記憶鍵盤高度首幀零跳動）、手風琴過捲動與三語系資源 |
| `v0.12.0` ~ `v0.12.1` | **M7：格式文檔解析與快速匯入** | 高容錯雙模式解析器 `ChecklistTextParser`、**新增清單彈窗**「空白清單 / 快速匯入」雙分頁（**彈窗液態分頁列**、剪貼簿貼上、`.txt`/`.md`/`.csv` 讀取、即時互動預覽） |
| `v0.13.0` ~ `v0.16.0` | **M8：原生雙形態桌面小工具** | `DirectWidgetRenderer` 直出**網格桌面小工具**（`2x2+` 1/2/3 欄 `<ListView>`）與**計數條桌面小工具**（`2x1~4x1`）；按 `appWidgetId` 隔離狀態、4 象限主題色票同步、`260ms` 水波紋延遲、空白處點擊進 App 與 `+ 新增` 自動聚焦輸入列 |
| `v0.17.0` ~ `v0.21.0` | **M9：智慧提醒、雙層標籤與基準定案** | Room `v1 → v4` 無損升級（`reminders`、`isArchived`、時間戳、`item_status_logs`）、`AlarmManager` 單次／週期提醒與 `AUTO_RESTORE` 自動復原、**3D 時間滾輪**（快滑門檻 `950 dp/s`）與 4 碼直輸、全域（實心）／清單（空心）雙層標籤與狀態窗 3D 翻轉長按快切、列表沉厚觸覺分層、1:1 向下推移之**資訊卡設定面板**與 `docs/COMPONENTS.md` 正式命名定案 |
| `v0.22.0` | **M10 - Part 1：全域設定面板、語言切換與全量備份** | 新增錨定**頂欄設定鈕**展開之**全域設定面板**（APP 即時語言切換、全域實心標籤管理、`AppBackupCodec` 全量 JSON 備份匯出入與合併／覆蓋還原）；**資訊卡設定面板**重構為 4 卡片輪播（清單標籤／封存／匯入匯出／單清單顯示設定 `ChecklistDisplayConfig`）；新增**項目遷移彈窗**與**底部快速輸入列**一鍵貼上／長按改提示 |
| `v0.23.0` | **M10 - Part 2：設定面板物理動效、Center-focus 輪播與全域面板精簡** | 新增 8 階漸進蓄力硬體震動＋藍框蓄力展開、單軸 `smoothstep` 重疊無縫展收 `1x ⇄ 2x (+16.dp)`、三層零重組 `LiquidSettingsPageIndicator` 液態圖示⇄圓點指示條、**Center-focus Scaling** 中心聚焦輪播（視覺焦點與 `settledPage` 解耦、Draw 階段零重組框線、側卡點擊聚焦、移除卡片頂部副標小字）；修復**資訊卡重置鈕**按壓淺色外圈繪製順序；下移**全域設定面板**（`top = 62.dp`）露出設定鈕並精簡標題列圖示與分組右上角小字；提煉 `#16`～`#18` 動效技能並完成全專案性能審查（`docs/AUDIT_TODO.md`）與基準文檔 AI 索引化重構 |
| `v0.23.1` | **M10 - Stage 1：資料完整性與邏輯錯誤修復（`BUG-01..06`）** | 為 `ChecklistRepository` 跨表多步驟寫入（全量覆蓋／合併備份、項目遷移、批次勾選／重置、種子資料）包覆 `database.withTransaction`；新增 `DocumentUriReader`（`2 MB` 匯入檔案大小上限防 OOM）；修正 `ReminderBootReceiver` 重掛週期鬧鐘保留「略過一次」狀態；`NotificationHelper` 與種子清單補上 `AppLanguageManager.wrapContext`；桌面 Widget 勾選／重置補寫 `ItemStatusLogEntity`；重建 `MainScreenViewModelTest` 單元測試套件 |
| `v0.23.2` | **M10 - Stage 2：性能瓶頸優化與 Release R8 瘦身（`PERF-01..05`）** | `WidgetSyncManager.notifyDataChanged` 新增「零桌面小工具快速跳過（0 DB 查詢）」與 `45ms` 防抖合併；消除 `MainViewModel` `combine` 轉換閉包內之 `_optimistic*` 副作用寫入並加上 `distinctUntilChanged`；`ChecklistRepository.deleteItemsByIds` 改為 `IN (:itemIds)` 批次查詢消除 N+1；`ArchivedItemsSettingsCard` 改用 `LazyColumn`；移除未引用之 `navigation3` 與 `kotlin.serialization` 依賴並啟用 Release R8 縮減（`isMinifyEnabled = true` / `isShrinkResources = true` + `proguard-rules.pro`） |
| `v0.23.3` | **M10 - Stage 3：程式結構模組化、重複邏輯提取與死碼清理（`DUP-01..04`, `CLEAN-01..04`）** | 拆出共用 `LiquidFixedTagIconRow.kt`（整合 `TagPoolEditorSection`、`LiquidFixedTagIconRow`、`MoreTagIconsPopup` 與 `smoothstep`）、`TopAppHeaderBar.kt` 與 `QuickInputBar.kt`（含原生 `ClipboardHelper` 消除 `LocalClipboardManager` 棄用警告）；`AppBackupCodec` 共用 `ChecklistTransferCodec` 解析輔助函式；移除廢棄之獨立封存彈窗 `ChecklistModalContent.ArchivedItems` 與 `archiveFocusRequesters` 傳遞鏈；清理未引用之 `lastToggledItemId`、`resetConfirmUntilMillis` 與 38 個三語系退役字串鍵值（剩餘 297 項鍵值三語系 100% 對齊，達成零編譯警告） |
| `v0.24.0` *(現行版本)* | **M11 - Part 1：提醒排程「指定日期」與膠囊日曆彈窗（`[HOOK-05]`）** | 於 **時間快捷與週期列（`UI-44`）** 的 **彈窗液態分頁列（`UI-38`）** 新增第 4 格「日期」分頁並掛載局部模態膠囊日曆彈窗（`CapsuleDatePickerOverlay`，`[HOOK-05]`）；支援清點提醒／自動復原雙分頁獨立日期、今日過時自動順延明天、單次觸發後原子停用與清除日期；Room `AppDatabase` 無損升級至 `version = 5`（`MIGRATION_4_5`）、備份 JSON 新增可選 `targetDate`（`YYYY-MM-DD`）及三語系 303 項鍵值同步 |

---

## 2. 已結案里程碑關鍵設計決策摘要 (`M8` ～ `M10 - Part 2`)

### 🔹 M8（`v0.13.0` ~ `v0.16.0`）：原生 Direct RemoteViews 雙桌面小工具
- **拒絕 Glance 與反射**：全面採用原生 `RemoteViews` + `<ListView>`（API 31+ `RemoteCollectionItems`，API 26–30 `TotalCheckWidgetViewsService`）與 4 象限靜態 Drawable 映射（`WidgetThemePalette`）。
- **水波紋與防誤觸體驗**：勾選項目由 `WidgetSyncManager.tryHandleFastCommand` 延遲 `260ms` 刷新以完整呈現白色水波紋；列表未滿同行空槽位與底部空白填充列綁定 `CMD_OPEN_APP`（兼顧垂直滑動與點擊進 App）；重置採 5 秒兩段式 `↺ ⇄ 確認?`。

### 🔹 M9（`v0.17.0` ~ `v0.21.0`）：智慧清點提醒、自動復原與雙層標籤系統
- **排程與通知閉環**：單次提醒（`repeatDaysBitmask == 0`）到點後自動關閉且重置清單時不重啟；週期提醒自動掛載下一週期並支援長按「略過一次」；單品支援 `AUTO_RESTORE` 定時靜默恢復為待備（僅將**項目卡片**外框與**項目狀態指示條**轉藍）。
- **雙層標籤與狀態窗 3D 翻轉**：`64.dp` 狀態窗支援全狀態左右滑動 3D 翻轉至**項目狀態窗・標籤面**（短按開合併式**項目標籤彈窗**、長按快切 `lastAddedTagTokenByChecklist`）；全域標籤採實心圖示、清單標籤採 `#list:` 前綴與空心圖示。
- **零跳動行內編輯與觸覺分層**：軟鍵盤高度 `imeExtra / observedImeHeight` 1:1 驅動**清單資訊卡**收合；一般結束編輯恢復 `preEditScrollOffset`（僅封存移除時啟用鄰居錨點交接）；**項目堆疊列表**導入 `TactileHaptics` 跨項沉厚震動與邊界撞牆回饋。

### 🔹 M10 - Part 1 & Part 2（`v0.22.0` ~ `v0.23.0`）：雙設定面板架構與高階動效打磨
- **全域 vs 單清單設定分流**：跨清單設定（APP 語言、全域實心標籤、全量 `totalcheck.app_backup` JSON 備份還原）收斂至由**頂欄設定鈕**展開之**全域設定面板**（頂部留白 `62.dp` 露出設定鈕）；單清單設定（清單空心標籤、封存項目、`totalcheck.checklist.v1` 轉移、`ChecklistDisplayConfig` 文案與範本）收斂至**清單資訊卡**長按展開之 4 卡片**資訊卡設定面板**。
- **物理開關與中心聚焦輪播**：長按資訊卡經 `80ms + 420ms` 8 階漸進震動與藍框蓄力後，以單軸 `smoothstep` 重疊溶轉展開並 1:1 推擠下方列表；頂部配三層液態圖示⇄圓點指示條（`Y = 18..40.dp`），下方輪播起於 `Y = 48.dp` 並以容器真實可見中心驅動 **Center-focus Scaling**（`X: 0.90f / Y: 0.86f`、`pivotY = 0.90f`、Draw 階段零重組框線、`settledPage` 業務解耦）。

---

## 3. 下一階段開發目標：M10 - Part 3+ 待辦路線圖 (`[ROADMAP]`)

### 3.1 性能、正確性與架構修復優先佇列（詳見 [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md)）
- [ ] **P0 資料完整性與測試修復**：
  - `BUG-01`：為 `ChecklistRepository` 多步驟跨表寫入（尤其 `importAppBackupOverwrite`、`migrateItem`、`seedInitialDataIfNeeded`）包覆 `database.withTransaction`。
  - `BUG-02`：更新 `MainScreenViewModelTest.kt`，建立 Parser / Codec / TagCatalog / ReminderScheduler 單元測試。
- [ ] **P1 核心性能與邏輯修復**：
  - `PERF-01`：`WidgetSyncManager.notifyDataChanged` 加入「零桌面小工具快速跳過（0 DB 查詢）」與 `40~60ms` 防抖合併。
  - `PERF-02`：消除 `MainViewModel` `combine` 轉換閉包內對 `_optimistic*` 的副作用寫入，避免雙倍重算。
  - `PERF-03`：移除未使用之 `navigation3` / `kotlin.serialization` 依賴，並為 Release 建置配置 R8 縮減（`isMinifyEnabled = true`）。
  - `PERF-04`：消除 `deleteItemsByIds` N+1 查詢、`stripTagFromAllItems` 全表載入與批量匯入時之重複 Widget 刷新。
  - `BUG-03`：修正 `ReminderBootReceiver` 重開機／權限變更時無條件覆寫週期提醒 `triggerEpochMillis` 導致「略過一次」失效的問題。
  - `BUG-04`：`NotificationHelper` 與 `seedInitialDataIfNeeded` 補上 `AppLanguageManager.wrapContext` 以同步 App 內建語言。
  - `BUG-05`：桌面 Widget 勾選與重置補寫 `ItemStatusLogEntity` 異動紀錄。
- [ ] **P2 / P3 結構去重與死碼清理**：
  - `DUP-01..04` & `PERF-05`：合併全域／清單標籤編輯卡共用元件、共用 Codec/SAF 讀取工具、`ArchivedItemsSettingsCard` 改用 `LazyColumn`、加入匯入檔案大小上限（`BUG-06`）。
  - `CLEAN-01..04`：移除廢棄之獨立封存彈窗 `ChecklistModalContent.ArchivedItems`、清除 `LocalClipboardManager` 等編譯警告、清理未引用函式與 36 個退役字串鍵值。

### 3.2 新功能擴充方向（對應 [HANDOFF.md](HANDOFF.md) `[HOOK-01..04]`）
- **`[HOOK-01]` 清單資訊卡版面配置自訂**：對接**資訊卡編輯鈕**長按接口 `onLongClickRenameChecklist`。
- **`[HOOK-02]` 項目左滑置底專屬物理過渡動畫**：實作 `ItemMoveToBottomTransition.kt` 之 `DragSwipeBottomTransitionSpec`。
- **`[HOOK-03]` 進階分類與優先級篩選**：啟用 `CheckItemEntity` 之 `category`、`priority`、`quantity`、`note` 欄位。
- **`[HOOK-04]` 清點歷程統計檢視**：基於 `item_status_logs` 呈現清點頻率與歷史紀錄。
