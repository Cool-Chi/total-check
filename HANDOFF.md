# TotalCheck — AI 專案交接地圖與程式碼符號索引 (`HANDOFF.md`)

> **用途**：本文件為 **TotalCheck** 跨對話快速定位索引，讓 AI Agent 在 1 次讀取內掌握專案現況、UI 階層樹、60 支 `.kt` 原始檔符號職責、8 條踩坑不變量（`[INV-01..08]`）與擴充掛鉤（`[HOOK-01..04]`）。

---

## 1. 專案快照 (`[PROJECT-SNAPSHOT]`)

| 屬性 | 現行設定 / 狀態 |
| :--- | :--- |
| **App 名稱 / Package** | TotalCheck（繁中顯示：**隨身清點板**） / `com.example.totalcheck`（**嚴禁變更**） |
| **現行版本** | `versionCode = 15`、`versionName = "0.23.3"`（Git Tag: `v0.23.3`） |
| **SDK / 建置工具鏈** | `minSdk = 26`、`targetSdk = 36`、`compileSdk = 36`、JVM 17、Kotlin + Jetpack Compose (Material 3)、Release R8 + ShrinkResources 啟用 |
| **持久化架構** | Room `AppDatabase` `version = 5`（含 `MIGRATION_1_2`～`4_5`）+ Preferences DataStore (`user_preferences`) |
| **正式 UI 元件數** | **51 項**（`UI-01`～`UI-49` 含子號，`UI-47` 已退役移除，完整定義於 [docs/COMPONENTS.md](docs/COMPONENTS.md)） |
| **可複用動效技能數** | **18 項**（`#1`～`#18`，索引於 [docs/skills/README.md](docs/skills/README.md)） |
| **多語系資源狀態** | `values`、`values-zh`、`values-b+zh+Hant` 三語系各 **310 項鍵值** 100% 對齊（0 未引用鍵值，全台灣繁體中文慣用語） |
| **待優化審查清單** | 詳見 [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md)（19 項 `BUG-01..06`、`PERF-01..05`、`DUP-01..04`、`CLEAN-01..04` 已全數完成） |

---

## 2. UI 正式命名階層樹 (`[UI-TREE]`)

> **強制規範 (`[RULE-09]`)**：溝通、規劃與註解一律使用下列括號前之**粗體正式名稱**（對應 [docs/COMPONENTS.md](docs/COMPONENTS.md)）。

```text
[UI-01] 主畫面根容器 (TotalCheckScreen) ── 冷啟動： [UI-02] 啟動骨架屏 (TotalCheckSkeletonShimmer)
├── [UI-03] 頂部標題列 (TopAppHeaderBar, 高 56.dp)
│   ├── [UI-04] 頂欄品牌標題 ("隨身清點板")
│   ├── [UI-05] 頂欄設定鈕 (⚙, 40.dp) ── 點擊旋轉 0°⇄+120° 並錨定展開 → [UI-47c] 全域設定面板
│   └── [UI-06] 頂欄主題鈕 (40.dp) ── 短按圓形波紋切亮/暗主題、長按切 Material You 動態取色
├── [UI-07] 清單頁籤列 (ExpandingChecklistTabBar, 右側 32.dp DstIn 漸層遮罩)
│   ├── [UI-08] 清單頁籤 (ExpandingChecklistTag) ── 雙擊展開 → [UI-09] 頁籤改名輸入框 (InlineEditingChecklistTag)
│   └── [UI-10] 頁籤新增鈕 (+, 固定最右側 40.dp) ── 點擊開啟 → [UI-39] 新增清單彈窗
├── [UI-11] 清單資訊卡 (CapsuleProgressModule) ── 長按 80ms+420ms 漸進蓄力震動＋藍框 → 單軸彈簧 1x⇄2x(+16.dp) 展開 ↓
│   ├── 一般模式：[UI-12] 資訊卡進度摘要 / [UI-13] 資訊卡進度條 / [UI-14] 資訊卡重置鈕 (88×40dp ⇄ 30×30dp 關閉鈕 ✕)
│   │            [UI-15] 資訊卡篩選鈕 (短按只看未帶、長按開 [UI-46] 標籤篩選彈窗)
│   │            [UI-16] 資訊卡提醒鈕 / [UI-17] 資訊卡編輯鈕 (短按開 [UI-40] 清單改名彈窗) / [UI-18] 資訊卡刪除鈕 (開 [UI-41])
│   └── [UI-19] 資訊卡設定面板 (InfoCardSettingsPanelContent, 1:1 向下推移項目堆疊列表, Center-focus Scaling 4 卡無限輪播)
│       ├── [UI-20] 設定面板頂部標題列 (LiquidSettingsPageIndicator: 22.dp 三層零重組液態圖示⇄圓點指示條，第 4 格為 TextFields 圖示，與 ✕ 同軸齊平)
│       ├── [UI-21] 設定面板標籤管理區 (Card 0: 清單空心標籤 + 6 格 LiquidFixedTagIconRow + MoreTagIconsPopup)
│       ├── [UI-22] 設定面板封存區 (Card 1: 封存項目還原／永久刪除)
│       ├── [UI-22b] 設定面板匯入匯出區 (Card 2: 剪貼簿智慧匯入 / 複製文字 / 複製 JSON / 存 JSON 檔)
│       └── [UI-22c] 設定面板設定區 (Card 3「顯示文字」: 3 組語意範本清點／待辦／採買 + 三區即時迷你元件對照表單)
├── [UI-23] 項目堆疊列表 (BidirectionalStackedCardList, 自訂零重組 Layout + 頂底 3 層堆疊 + 沉厚觸覺 + 手風琴過捲動)
│   ├── [UI-24] 項目卡片 (CapsuleCheckItemRow) ── 長按 120ms 外框順時針填滿：[UI-33] 項目長按刪除環
│   │   ├── [UI-25] 項目狀態指示條 (啟用自動復原時與卡片外框同步轉為 primary 藍色)
│   │   ├── [UI-26] 項目名稱
│   │   ├── [UI-27] 項目提醒時間 (位於狀態窗左側，onSurfaceVariant 中性色；指定日期改為置中上下兩行排列)
│   │   ├── [UI-28] 項目狀態窗・提醒面 ⇄ (左右滑動 3D rotationY 翻轉) ⇄ [UI-29] 項目狀態窗・標籤面 (短按開 [UI-45]、長按快切)
│   │   ├── [UI-30] 項目編輯鈕 (鉛筆) ── 點擊切換右側為 → [UI-32] 項目編輯工具列 [封存][遷移][✓][✗]
│   │   └── [UI-31] 項目拖曳手把 (上下懸浮拖曳排序 / 左滑 > 56.dp 移至清單底部)
│   └── [UI-34] 項目拖曳佔位槽 (DashedCapsuleEmptySlot)
├── [UI-35] 底部快速輸入列 (QuickInputBar, 隨 IME 升降 + 設定面板鍵盤收合即恢復 + 方向性 320ms 提示文字滑動轉場 + 未聚焦雙重防線長按編輯提示文字)
├── [UI-36] 底部提示條 (TotalCheckSnackbarHost)
├── [UI-47c] 全域設定面板 (GlobalSettingsModalOverlay, top = 62.dp 露出頂欄設定鈕：語言切換 / 觸覺回饋總開關＋3 分組開關 / 全域實心標籤 / 全量 JSON 備份還原)
└── [UI-37] 彈窗遮罩宿主 (ScopedModalHost, 記憶鍵盤高度首幀零跳動) ── 內含 [UI-38] 彈窗液態分頁列 (LiquidTabBar)
    ├── [UI-39] 新增清單彈窗 / [UI-40] 清單改名彈窗 / [UI-41] 清單刪除彈窗
    ├── [UI-42] 提醒排程彈窗 (內含 [UI-43] 3D 時間滾輪 + [UI-44] 時間快捷與週期列)
    └── [UI-45] 項目標籤彈窗 / [UI-46] 標籤篩選彈窗 / [UI-47b] 項目遷移彈窗 / [UI-47] 獨立封存彈窗(舊備用)

桌面小工具 (Native RemoteViews / DirectWidgetRenderer)
├── [UI-48] 網格桌面小工具 (2x2+, TotalCheckWidgetReceiver — 同步單清單顯示文字、1 欄狀態短標、自動復原主色框＋主色圓點、右側固定提醒/標籤微符號區)
└── [UI-49] 計數條桌面小工具 (2x1~4x1, TotalCheckCounterWidgetReceiver — 同步單清單全完成與尚缺前綴文案)
```

---

## 3. 程式碼檔案與符號索引表 (`[CODE-INDEX]` — 共 60 支 `.kt` 檔)

### 3.1 入口與 UI 層 (`com.example.totalcheck` & `ui/`)

| 檔案路徑 (`app/src/main/kotlin/com/example/totalcheck/...`) | 行數 | 核心類別 / Composable | 對應 UI / 技能 | 職責摘要 |
| :--- | :---: | :--- | :---: | :--- |
| `MainActivity.kt` | 128 | `MainActivity` | `UI-01` | 首幀 `ThemeConfig?` 防閃爍、`AppLanguage` Context 包裹、全域單例 `TactileHaptics` + `LocalHapticSettings` 注入、`enableEdgeToEdge`、`RadialThemeTransitionContainer`、Widget/通知 Intent 導頁 |
| `ui/main/MainViewModel.kt` | 1399 | `MainViewModel`, `DeletedTagSnapshot`, `ClipboardImportOutcome`, `AppBackupImportOutcome` | 全域狀態 | 組合 Room + DataStore `StateFlow`、樂觀更新覆蓋層、Undo 快照、雙層標籤池、單清單/全量備份匯出入與桌面小工具即時刷新 |
| `ui/main/TotalCheckScreen.kt` | 1447 | `TotalCheckScreen` | `UI-01` | 主畫面根容器、頂層狀態訂閱、IME 1:1 進度卡收合校準、頁籤與水平清單 Pager 路由、彈窗遮罩與全域設定面板協調 |
| `ui/main/ChecklistPageContent.kt` | 1231 | `ChecklistPageContent`, `TabScrollJobHolder`, `VisibleListTopTracker`, `ChecklistPageViewModelHolder`, `ResetWaveState`, `ConsecutiveDeleteTracker` | `UI-01, 23` | 單一清單頁內容：清單資訊卡與項目堆疊列表 `Layout` 協調、磁吸懸浮拖曳重排、左滑置底狀態機、行內編輯捲動歸位與連刪加速計時器 |
| `ui/main/TotalCheckSnackbarHost.kt` | 302 | `TotalCheckSnackbarHost`, `TotalCheckFeedbackCoordinator`, `rememberTotalCheckFeedbackCoordinator` | `UI-36` | 底部提示條視覺宿主（隨軟鍵盤與底部快速輸入列動態平移）與主畫面／全域設定面板統一短提示與「復原」回饋協調器 |
| `ui/main/TopAppHeaderBar.kt` | 158 | `TopAppHeaderBar` | `UI-03..06` | 頂部標題列、頂欄品牌標題、頂欄設定鈕（`0° ⇄ +120°` 旋轉錨點）與頂欄主題鈕 |
| `ui/main/QuickInputBar.kt` | 695 | `QuickInputBarHost`, `QuickInputBar`, `ClipboardHelper` | `UI-35` | 底部快速輸入列（隨 IME 升降、一鍵貼上、方向性 `160ms+160ms` 提示文字滑動轉場：右切水平滑／左切垂直滑／同清單原地淡化、未聚焦手勢消費＋空 `LocalTextToolbar` 穩定長按編輯提示文字）與零警告原生剪貼簿輔助物件 |
| `ui/main/LiquidFixedTagIconRow.kt` | 955 | `TagPoolEditorSection`, `LiquidFixedTagIconRow`, `MoreTagIconsPopup`, `smoothstep` | `UI-21, 47c` | 共用標籤池編輯區塊（緊湊／標準雙模式＋安全焦點上報）、固定 6 格非滑動液態圖示選擇列＋錨定「⋯」微彈簧展開／加速收回氣泡浮窗與共用 `smoothstep` 函式 |
| `ui/main/CapsuleProgressModule.kt` | 1024 | `CapsuleProgressModule`, `SettingsPanelPhase` | `UI-11..18`, `SKILL-11, 16` | 清單資訊卡：8 階蓄力震動＋藍框微沉、單軸 `smoothstep` 1x⇄2x 展收推移、進度條回彈與重置鈕⇄關閉鈕形變 |
| `ui/main/CapsuleCheckItemRow.kt` | 970 | `CapsuleCheckItemRow` | `UI-24..26, 30..31, 33`, `SKILL-12, 16` | 項目卡片主容器：原地勾選／自動復原藍框、長按外框順時針刪除環、行內重命名輸入、拖曳手把與壓縮堆疊互動 |
| `ui/main/CapsuleCheckItemSubComponents.kt` | 889 | `DashedCapsuleEmptySlot`, `CapsuleItemEditActionToolbar`, `CapsuleItemReminderTimeBadge`, `CapsuleItemStatusFlipWindow`, `buildClockwisePerimeterPath` | `UI-27..29, 32..34`, `SKILL-12` | 項目卡片子元件：項目拖曳佔位槽、項目編輯工具列、項目提醒時間標記、項目狀態窗 3D 翻轉（提醒面⇄標籤面）與長按刪除環路徑建構 |
| `ui/main/InfoCardSettingsPanel.kt` | 1840 | `InfoCardSettingsPanelContent`, `LiquidSettingsPageIndicator`, `TagScopeSettingsCard`, `ArchivedItemsSettingsCard`, `ImportExportSettingsCard`, `ChecklistGeneralSettingsCard` | `UI-19..22c`, `SKILL-17, 18` | 資訊卡設定面板：三層液態圖示⇄圓點指示條（第 4 格 `TextFields`）、4 卡片無限循環 Center-focus Scaling 輪播與「顯示文字」三區即時迷你元件對照表單 |
| `ui/main/GlobalSettingsModal.kt` | 1477 | `GlobalSettingsModalOverlay`, `AppLanguageSettingsCard`, `HapticSettingsCard`, `GlobalTagsSettingsCard`, `AppBackupSettingsCard` | `UI-47c` | 全域設定面板：錨定頂欄設定鈕縮放（`top = 62.dp`）、APP 語言切換、觸覺回饋（總開關＋介面點擊／列表與拖曳／長按蓄力與滾輪 3 分組開關與即時預覽）、全域實心標籤管理、全量 JSON 備份匯出入與摘要確認 |
| `ui/main/ScopedModalOverlay.kt` | 815 | `ScopedModalHost`, `ChecklistModalContent`, `ModalPanelContainer`, `ModalActionRow` | `UI-37`, `SKILL-05, 15` | 局部模態彈窗宿主：跨會話記憶軟鍵盤高度首幀零跳動定錨、凍結背景 IME、共用彈窗面板容器與 7 類業務彈窗路由 |
| `ui/main/CreateChecklistModalContent.kt` | 634 | `CreateChecklistModalContent`, `PreviewDraftCapsuleRow`, `LoadedDocument` | `UI-39` | 新增清單彈窗：手動建立與剪貼簿／檔案智慧解析匯入（含預覽草稿編修與檔案內容讀取） |
| `ui/main/ChecklistActionModals.kt` | 466 | `RenameChecklistModalContent`, `DeleteChecklistConfirmContent`, `MigrateItemModalContent` | `UI-40, 41, 47b` | 清單與項目操作彈窗：清單改名、清單刪除二次確認與項目跨清單遷移選擇器 |
| `ui/main/TagModalsContent.kt` | 418 | `ItemTagPickerModalContent`, `SelectFilterTagModalContent` | `UI-45, 46` | 標籤相關彈窗：項目標籤合併選取器（上限 2 個，區分實心全域／空心清單）與單一標籤篩選選取器 |
| `ui/main/ReminderModalContent.kt` | 463 | `ConfigureReminderModalContent` | `UI-42` | 提醒排程彈窗外殼：整合 `ReminderConfigBody`、Android 13+ 通知權限申請與精確鬧鐘測試／儲存／刪除回呼 |
| `ui/main/ExpandingChecklistTabBar.kt` | 1921 | `ExpandingChecklistTabBar`, `ExpandingChecklistTag`, `InlineEditingChecklistTag`, `DistantTabTransition` | `UI-07..10`, `SKILL-02, 09` | 頂部清單頁籤列：選中放大 `1.08f` 推擠鄰項、遠距預熱過渡、長按懸浮拖曳排序、雙擊原地改名、右側 `32.dp` `DstIn` 漸層淡化 |
| `ui/main/StackedCardScrollLayout.kt` | 1688 | `BidirectionalStackedCardList`, `StackedCardListState`, `StackedCardSlotState` | `UI-23`, `SKILL-07, 08, 13, 14` | 自訂零重組堆疊列表：頂底 3 層立體堆疊、手風琴過捲動、進度卡高度 1:1 推移、鄰項波紋擴散、磁吸拖曳重排 |
| `ui/main/ReminderConfigContent.kt` | 1585 | `ReminderConfigBody`, `TactileDrumWheel`, `SmartFourSlotTimeInput` | `UI-42..44` | 提醒／自動復原雙分頁設定、3D 圓柱時間滾輪（快滑門檻 `950 dp/s`）、4 格智慧數字直輸、4 格液態分頁列（平日／假日／每天／指定日期）與星期週期選取 |
| `ui/main/CapsuleDatePickerOverlay.kt` | 298 | `CapsuleDatePickerOverlay`, `CapsuleDatePickerBody` | `UI-42, 44`, `[HOOK-05]` | 專案風格局部模態膠囊日曆彈窗（內嵌未來日期 Material 3 `DatePicker`、UTC 無時區誤差轉換與自訂日曆替換掛鉤 `[HOOK-05]`） |
| `ui/main/SlideOutCancelModifier.kt` | 880 | `Modifier.slideOutCancelClickable`, `TactileButton`, `TactileTextButton`, `TactileIconButton`, `TactileFilterChip` | `SKILL-04` | 全域觸控回饋修飾符：按壓 `0.94f` 下沉、`44.dp` 滑出衰減取消、統一 `TactileClickFeedback` 分級點擊震動與鍵盤無障礙焦點外框 |
| `ui/main/SkeletonShimmer.kt` | 696 | `TotalCheckSkeletonShimmer` | `UI-02`, `SKILL-06` | `withFrameNanos` 單時鐘微光掃描啟動骨架屏（最短顯示 `700ms`） |
| `ui/main/LiquidTabBar.kt` | 400 | `LiquidTabBar` | `UI-38`, `SKILL-01` | 非對稱雙彈簧液態分段指示器（雙層文字 `clipPath` 反色） |
| `ui/main/TagCatalog.kt` | 342 | `TagCatalog`, `TagDefinition`, `TagScope`, `TagIconOption` | `UI-21, 29, 45..47c` | 12 組實心（全域）／空心（清單）圖示對照、`#list:` Token 編解碼、預設「重要」五角星與 JSON 序列化 |
| `ui/main/TactileHaptics.kt` | 400 | `TactileHaptics`, `TactileClickFeedback`, `HapticPreviewGroup`, `LocalHapticSettings`, `LocalTactileHaptics`, `rememberTactileHaptics` | `SKILL-07, 16` | 全域零配置分層硬體震動協調器（總開關＋3 分組防抖閘控、介面點擊／切換／破壞確認、列表跨項與邊界、拖曳抓起與換位、8 階漸進蓄力與 3D 滾輪刻度，含 API 26–29 降級） |
| `ui/main/ItemMoveToBottomTransition.kt` | 145 | `DragSwipeBottomTransitionSpec`, `ItemMoveToBottomState` | `UI-31`, `[HOOK-02]` | 項目拖曳手把左滑 `> 56.dp` 置底之物理過渡動畫狀態機接口 |
| `ui/main/ChecklistFilterState.kt` | 64 | `ChecklistFilterState` | `UI-15, 46`, `[HOOK-03]` | 項目篩選模型（`showUncheckedOnly`、`selectedTags`、`selectedTagChecklistId` 及預留 `selectedCategories`） |
| `ui/theme/RadialThemeTransitionContainer.kt` | 482 | `RadialThemeTransitionContainer`, `rememberReducedMotion` | `UI-06`, `SKILL-03` | `0.6f` 降採樣離屏快照 + 多波次 `clipPath` 圓形擴散主題／動態取色轉場容器 |
| `ui/theme/Theme.kt` / `Color.kt` / `Type.kt` | 170 | `TotalCheckTheme`, `LocalReducedMotion`, `LocalThemeTransitioning` | 雙軌色彩 | HyperOS 精調高對比亮暗色盤（Dark `#0E1116` / Light `#F8FAFC`）與 Material 3 Dynamic Color 切換 |

### 3.2 資料、排程與桌面小工具層 (`data/`)

| 檔案路徑 (`app/src/main/kotlin/com/example/totalcheck/data/...`) | 行數 | 核心類別 / 物件 | 職責摘要 |
| :--- | :---: | :--- | :--- |
| `local/AppDatabase.kt` | 153 | `AppDatabase` | Room `version = 5` Double-Checked Locking Singleton 與 `MIGRATION_1_2`、`2_3`、`3_4`、`4_5` |
| `local/ChecklistEntity.kt` / `CheckItemEntity.kt` / `ReminderEntity.kt` / `ItemStatusLogEntity.kt` | 147 | 4 張 Room Entity | `checklists`、`check_items`（含 `isArchived`, `tags`, 時間戳）、`reminders`（`REMINDER` / `AUTO_RESTORE`）、`item_status_logs` |
| `local/ChecklistDao.kt` / `ReminderDao.kt` / `ItemStatusLogDao.kt` | 291 | 3 組 Room DAO | 維持 `ORDER BY sortOrder ASC, id DESC` 原位排序之 SQL 查詢與批次更新 |
| `repository/ChecklistRepository.kt` | 1054 | `ChecklistRepository` | 封裝 Room 讀寫、狀態異動紀錄、項目跨清單遷移、鬧鐘連動、單清單／全量備份匯入與 `WidgetSyncManager` 觸發 |
| `preferences/UserPreferencesRepository.kt` | 575 | `UserPreferencesRepository`, `ThemeConfig`, `HapticSettings`, `WidgetPreferences` | DataStore 讀寫：主題、語言、觸覺回饋 4 項分組開關、全域／清單標籤池、清單顯示設定、按 `appWidgetId` 隔離之小工具狀態 |
| `preferences/ChecklistDisplayConfig.kt` | 129 | `ChecklistDisplayConfig` | 單清單自訂狀態文案（待備／已備／尚缺前綴／全完成）、快速輸入提示與 JSON 映射 |
| `preferences/AppLanguage.kt` | 92 | `AppLanguage`, `AppLanguageManager` | `SYSTEM` / `ZH_HANT` / `EN` 語系枚舉、SharedPreferences 同步快取與 `wrapContext` |
| `parser/ChecklistTextParser.kt` | 430 | `ChecklistTextParser` | 單行分隔／多行 Markdown／表格／CSV／TSV／JSON 高容錯雙模式清單文字解析器 |
| `parser/ChecklistTransferCodec.kt` | 413 | `ChecklistTransferCodec` | `totalcheck.checklist.v1` 單清單完整 JSON 與 Markdown 文字匯出入編解碼器 |
| `parser/AppBackupCodec.kt` | 316 | `AppBackupCodec` | `totalcheck.app_backup.v1` (`schemaVersion = 1`) 全量偏好（含向下相容可選 `haptics` 欄位）、標籤、清單、封存與排程備份編解碼器 |
| `reminder/ReminderScheduler.kt` / `ReminderFormatter.kt` | 337 | `ReminderScheduler`, `ReminderFormatter` | `AlarmManager.setExactAndAllowWhileIdle` 排程、單次／週期／略過一次時間推算與徽章格式化 |
| `reminder/NotificationHelper.kt` | 247 | `NotificationHelper` | 通知頻道建立、「有缺才響」檢查、清單／單品通知推播與「延後 15 分鐘／標為已備」Direct Actions |
| `reminder/ReminderBroadcastReceiver.kt` / `ReminderBootReceiver.kt` | 261 | 2 個 `BroadcastReceiver` | 處理鬧鐘到點、AUTO_RESTORE 靜默復原、延後 15m、一鍵勾選，以及重開機／改時區重掛鬧鐘 |
| `widget/DirectWidgetRenderer.kt` | 1512 | `DirectWidgetRenderer`, `WidgetDisplayTextFormatter` | 原生 `RemoteViews` 直出渲染引擎：網格 `2x2+`（1/2/3 欄 `<ListView>`、同步 `ChecklistDisplayConfig` 與 1 欄狀態短標、自動復原主色框＋主色圓點、右側固定提醒鈴鐺與實心/空心標籤微符號區）與計數條 `2x1~4x1` 雙槽位 `<ViewFlipper>` |
| `widget/WidgetSyncManager.kt` / `WidgetThemePalette.kt` | 1014 | `WidgetSyncManager`, `WidgetThemePalette`, `buildWidgetReminderSummaries` | 跨進程記憶體快照、`KIND_REMINDER` 與 `KIND_AUTO_RESTORE` 分離彙整、`260ms` 水波紋延遲合併、兩段式重置倒數與 4 象限主題色票（含自動復原邊框與圓點／鈴鐺／實空心標籤向量映射） |
| `widget/TotalCheckWidgetReceiver.kt` / `TotalCheckCounterWidgetReceiver.kt` / `TotalCheckWidgetViewsService.kt` | 350 | 2 個 `AppWidgetProvider` + 1 個 `RemoteViewsService` | 桌面小工具廣播接收、快速指令分派與 API 26–30 多語系 `<ListView>` Adapter 回退（完整對齊顯示文字、自動復原與微符號區） |

---

## 4. 關鍵物理與架構不變量 (`[INV-01]` ~ `[INV-08]` — 嚴禁破壞)

1. **`[INV-01]` 行內編輯零跳動與軟鍵盤 1:1 同步**：
   - **清單資訊卡**收合／展開進度直接由 `imeExtra / observedImeHeight` 1:1 逐幀驅動；但當 `openSettingsChecklistIds`（資訊卡設定面板開啟）或 `isTabInlineRenameActive`（頁籤改名中）為 `true` 時，**必須凍結資訊卡收合邏輯**，防止卡片在輸入標籤或改名時塌縮。
   - **一般結束行內編輯絕不可呼叫 `beginExitAnchorLock`**（會將中間項目錯誤頂到列表頂端）；僅在編輯中點擊「封存」移除項目時才啟用鄰居錨點交接，一般結束編輯須平滑復原 `preEditScrollOffset`。
2. **`[INV-02]` 資訊卡設定面板展開 1:1 向下推移項目列表**：
   - `ChecklistPageContent` 之 `progressCardHeightState` 為 `MutableFloatState`，由**清單資訊卡**於 Layout 階段即時寫入並傳遞予**項目堆疊列表**的 `topInsetPxProvider`，在零重組 Placement 階段逐幀向下推移**項目卡片**。
3. **`[INV-03]` 資訊卡設定面板幾何隔離與 Center-focus Scaling 解耦**：
   - **設定面板頂部標題列**（`LiquidSettingsPageIndicator`，高 `22.dp`，`Y = 18..40.dp`）與右上角固定原位之關閉鈕（`30.dp`，`Y = 14..44.dp`）垂直同軸齊平；下方 `HorizontalPager` 起點固定於 `Y = 48.dp` 並搭配 `pivotY = 0.90f` 與 `+4.dp` 側卡微降，確保切頁全程與關閉鈕零重疊。
   - 視覺焦點（Draw / GraphicsLayer 階段讀取 `pagerState.layoutInfo` 容器中心距）與業務選擇（`LaunchedEffect(pagerState.settledPage)` 同步 `onActiveCardIndexChanged`、收合鍵盤與段位震動）必須保持解耦。
4. **`[INV-04]` 全域設定面板頂部留白與簡潔標題**：
   - **全域設定面板**外層定位容器固定保留 `top = 62.dp`（高於 `56.dp` **頂部標題列**），確保開啟時上方**頂欄設定鈕**完整可見；面板頂部標題列僅保留主文字與關閉鈕，且所有設定分組卡片與資訊卡設定面板卡片均**不顯示**右上角 `labelSmall` 副標小字。
5. **`[INV-05]` 自訂繪製按鈕之 `slideOutCancelClickable` 修飾符順序**：
   - 凡使用 `.drawBehind` 或 `.background` 自訂背景之按鈕（如**資訊卡重置鈕**），**必須將 `.slideOutCancelClickable(...)` 置於 `.clip()` 與 `.drawBehind {}` 之前**，使按壓 `0.94f` 縮放 `graphicsLayer` 與暗化遮罩包覆背景層，避免按住時外圍露出一圈未縮放的 `1.0x` 淺色背景。
6. **`[INV-06]` 雙層標籤 Token 與實心／空心圖示規範**：
   - **全域標籤**：純字串 Token（如 `"重要"`），跨清單共用，全介面固定使用**實心圖示（`Icons.Rounded.*`）**，於**全域設定面板**管理。
   - **清單標籤**：以 `"#list:<name>"` 編碼存入該清單專屬池，僅在所屬清單生效（切頁時自動清除跨頁清單標籤篩選），全介面固定使用**空心圖示（`Icons.Outlined.*`）**，於**設定面板標籤管理區**管理。
   - **項目標籤彈窗**與**標籤篩選彈窗**採單一合併列表（不作分組標題）；長按**項目狀態窗・標籤面**即時切換 `lastAddedTagTokenByChecklist`（無紀錄時預設全域 `"重要"`，滿 2 個時不覆蓋並以**底部提示條**提示）。
7. **`[INV-07]` 提醒鈴鐺與自動復原視覺分層**：
   - **項目卡片**：啟用提醒時，**項目狀態窗・提醒面**顯示與「待備」同色（`onTertiaryContainer`）之實心鈴鐺，**項目提醒時間**置於狀態窗左側（`onSurfaceVariant` 中性色）；啟用「自動復原」時，僅將**項目卡片**外框與**項目狀態指示條**轉為 `primary` 藍色，不疊加額外徽章。
   - **清單資訊卡**：清單級提醒啟用時**資訊卡提醒鈕**藍色高亮；無清單提醒但有未封存單品提醒時，維持中性底色並轉為實心鈴鐺。
   - **網格桌面小工具**：`AUTO_RESTORE` 與 `REMINDER` 嚴格分離（自動復原不點亮頂部提醒鈴鐺徽章），啟用自動復原之項目方塊呈現 `primary` 主色細邊框並於未勾選時將左側圓點轉為主色，提醒鈴鐺與標籤微符號（實心全域／空心清單）固定於右側微符號區不被長名稱遮蔽。
8. **`[INV-08]` 三語系同步與含 `+` 路徑處理**：
   - 修改任何字串時須同步更新 `values/strings.xml`、`values-zh/strings.xml` 與 `values-b+zh+Hant/strings.xml`；若工具不支援 `values-b+zh+Hant` 的 `+` 號路徑，請透過 PowerShell `Copy-Item` 由 `values-zh/strings.xml` 複製同步。

---

## 5. 已預留之 M10+ 擴充接口 (`[HOOK-01]` ~ `[HOOK-05]`)

| 掛鉤編號 | 預埋位置 | 擴充用途 |
| :--- | :--- | :--- |
| `HOOK-01` | `CapsuleProgressModule.kt` (`onLongClickRenameChecklist`) | 長按**資訊卡編輯鈕**觸發**清單資訊卡**版面配置／資訊密度自訂 |
| `HOOK-02` | `ItemMoveToBottomTransition.kt` (`DragSwipeBottomTransitionSpec`) | **項目拖曳手把**左滑超過 `56.dp` 移至清單底部之專屬滑出／落底物理動畫 |
| `HOOK-03` | `CheckItemEntity` (`category`, `priority`, `note`, `quantity`) + `ChecklistFilterState` | 多維度分類、優先級、數量與備註欄位展示及複合篩選列 |
| `HOOK-04` | `ItemStatusLogEntity` / `ItemStatusLogDao` (`item_status_logs` 表) | 清點歷程統計視圖與歷史異動分析報表 |
| `HOOK-05` | `CapsuleDatePickerOverlay.kt` (`CapsuleDatePickerBody`) | 局部模態膠囊日曆彈窗（目前內嵌 Material 3 `DatePicker`，預留日後替換為自訂物理動效日曆元件） |

---

## 6. 新對話快速啟動 Prompt

```text
請先閱讀 AGENT.md 與 HANDOFF.md，對齊 TotalCheck (v0.23.0) 的 10 條開發紅線 [RULE-01..10]、8 條架構不變量 [INV-01..08] 與 docs/COMPONENTS.md 的 52 項正式 UI 元件名稱。
後續所有溝通、規劃與修改，請一律使用「正式名稱」與台灣繁體中文。閱讀完畢後請簡短回覆「已就緒」，接著處理以下任務：
[在此填入任務需求，或指定修復 docs/AUDIT_TODO.md 中的項目]
```
