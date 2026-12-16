# TotalCheck — 專案現況、里程碑與檔案索引（`PROJECT_STATE.md`）

| 項目 | 現行狀態 |
| :--- | :--- |
| **專案名稱** | TotalCheck（繁中顯示：**隨身清點板**） |
| **Application ID** | `com.example.totalcheck` |
| **目前版本** | `v1.0.1`（`versionCode = 10001`，Git Tag：`v1.0.1`） |
| **當前階段** | `refactor/v1.1-codebase-overhaul` 開發分支（Phase 1～6 全面大翻新已完成本地驗證，待實機驗收後封版） |
| **工具鏈與建置** | AGP `9.0.1`・Kotlin Compose `2.3.20`・KSP `2.3.6`・Compose BOM `2026.03.01`・Room `2.8.5`・DataStore `1.3.0`・JVM 17・`minSdk 26` / `targetSdk 36` / `compileSdk 36`・Release R8 + ShrinkResources 啟用・`app/compose_stability.conf` 啟用 |
| **程式碼與驗證快照** | 共 **136 支 `.kt`**（`main` 128、`test` 7、`androidTest` 1）・`testDebugUnitTest` **82 tests, 0 failures**・`assembleDebugAndroidTest` 通過・8 項靜態守門全綠（Guard 6 **0 豁免、0 債務**）・三語系各 **425 鍵**（`422 <string> + 3 <string-array>`）100% 對齊・**54 項**現役正式 UI 元件・**7 項**純離線權限（0 `INTERNET`） |
| **最後更新日期** | `2026-12-16` |

---

## 1. 已定案之技術與架構決策

1. **100% 純離線單頁原生 Android**：零 `INTERNET` 權限與零雲端依賴，所有清點、雙層標籤、離線語音、鬧鐘排程、備份與小工具皆於本機完成。
2. **單一 `:app` 模組＋嚴格 Package 分層隔離（0 跨層債務）**：不拆 Gradle 多模組，透過 `docs/ARCHITECTURE.md` §2 依賴矩陣、`app/compose_stability.conf` 與 `scripts/verify-guards.ps1` 守護層級邊界；`data/` 層零 `ui.*` 與零 `androidx.compose.*` 引用，`data/parser/` 零 `android.*` 引用。
3. **Room `v5` 無損持久化＋DataStore 偏好分流**：單例 `AppDatabase`（4 表、4 支無損遷移）搭配 18 個靜態鍵＋2 組按 `appWidgetId` 隔離之動態鍵，以及同步冷啟動語系快取 `totalcheck_language_sync`；跨表讀寫全數包覆 `withTransaction`，外部副作用嚴格於交易提交後觸發。
4. **原生 `RemoteViews` 雙形態桌面小工具**：拒絕 Jetpack Glance，以 `DirectWidgetRenderer` 搭配 API 31+ 閘控官方 API（`applyColorStateListCompat`）直出網格與計數條小工具，並由 `WidgetSyncManager` / `WidgetSnapshotStore` / `WidgetActionProcessor` 執行單通道序列化管線、失敗回滾、孤兒鍵清理與 `45ms` 防抖合併。
5. **零重組物理動效與雙感官引擎解耦**：18 項 Compose 物理動效全數下沉至 Draw / GraphicsLayer / Layout Placement；短促段落感觸覺（單一標準波形組）與純離線 16 語意操作音效（R8 安全 `fileKey` 與 `.tmp` 原子寫入）開關完全解耦。

---

## 2. 里程碑路線圖（Roadmap）

### 2.1 已完成里程碑總覽（M0 ～ `v1.0.1`）

| 階段 | 版本區間 | 核心交付摘要 | 狀態 |
| :--- | :--- | :--- | :---: |
| **M0** | `v0.0.1`～`v0.1.0` | 確立純離線單頁架構、`24.dp` 觸感膠囊卡片、原地勾選不沉底與「只看未帶」篩選 | 已完成 |
| **M1** | `v0.2.0` | 串接 Room 資料庫、Preferences DataStore、首次啟動種子清單與 `WidgetSyncManager` 解耦基底 | 已完成 |
| **M2** | `v0.3.0`～`v0.4.0` | Edge-to-Edge 系統列動態反轉、Curated 亮暗色盤＋Dynamic Color、圓形主題擴散轉場與 `LocalReducedMotion` | 已完成 |
| **M3** | `v0.5.0`～`v0.6.1` | `HorizontalPager` 多清單分頁、清單／項目 CRUD、冷啟動 `ThemeConfig?` 防閃爍、底部快速輸入列與 Undo 提示條 | 已完成 |
| **M4** | `v0.7.0`～`v0.9.0` | 單時鐘微光啟動骨架屏、降採樣多波次主題擴散、進度條過衝回彈、錯峰重置波浪與遠距頁籤預熱 | 已完成 |
| **M5** | `v0.10.0` | 自訂零重組項目堆疊列表（頂底 3 層堆疊、鄰項波紋）、長按外框刪除環與磁吸懸浮拖曳排序 | 已完成 |
| **M6** | `v0.11.0` | 頂部清單頁籤拖曳排序、全域按壓下沉滑出取消修飾符、記憶鍵盤高度彈窗宿主、手風琴過捲動與三語系資源 | 已完成 |
| **M7** | `v0.12.0`～`v0.12.1` | 高容錯雙模式文字解析器與新增清單彈窗快速匯入／即時預覽編修流程 | 已完成 |
| **M8** | `v0.13.0`～`v0.16.0` | 原生 `RemoteViews` 網格（`2x2+`）與計數條（`2x1~4x1`）桌面小工具、實例隔離、`260ms` 水波紋延遲與兩段式重置 | 已完成 |
| **M9** | `v0.17.0`～`v0.21.0` | Room 無損升級至 `v5`、單次／指定日期／週期提醒與自動復原、3D 時間滾輪、雙層標籤（實心全域／空心清單）、狀態窗 3D 翻轉與 1:1 推移設定面板 | 已完成 |
| **M10** | `v0.22.0`～`v0.23.3` | 全域設定面板、即時語言切換、全量 JSON 備份、資訊卡漸進蓄力與 4 卡 Center-focus 輪播、單清單顯示文案、19 項性能與結構技術審查全數結案並啟用 Release R8 | 已完成 |
| **M11** | `v0.24.0`～`v0.28.x` | `ui/main/` 單一職責拆分、`setAlarmClock` + `PARTIAL_WAKE_LOCK` + 12h 補發與可靠度健檢、`UI-47d` 雙角色自訂色彩彈窗、標籤原地再編輯、自動復原四定點與觸覺混合引擎 | 已完成 |
| **M12** | `v0.29.0`～`v0.33.0` | View 系統手勢直通觸覺與單一標準波形組、純離線語音輸入與 Android 13+ 模型診斷、16 語意純離線操作音效、行內編輯 `imeAnimationTarget` 單次鎖定置中、通知三鍵升級與透明單手刻度延後浮層（`UI-50`） | 已完成 |
| **v1.0.0** | `v1.0.0` | 正式穩定版封板：全新適應性啟動圖標（68% 安全區、`#0B0D10` 底色與單色主題層）、MIT 開源授權與雙語門面、GitHub Actions CI 與 8 項靜態守門、停用系統自動備份與 `SnoozeOverlayActivity` ProGuard 保留規則 | 已完成 |
| **v1.0.1** | `v1.0.1` | 修正啟動圖標安全區留白（適應性前景 `50%` / 可見區 `75%` 光學置中），同步修正 `PLAYBOOKS.md` SOP 6 規格 | 已完成 |

### 2.2 `refactor/v1.1-codebase-overhaul` 重構進度 Checklist

- [x] **Phase 1（架構層隔離與 Guard 6 清零）**：拆分 `data/model/TagCatalog`、`data/theme/CorePaletteArgb` + `ThemeColorMath`、`data/reminder/SnoozeOverlayContract`、`data/io/DocumentUriReader`，啟用 `app/compose_stability.conf`，Guard 6 白名單全數清零（0 `[DEBT]`）
- [x] **Phase 2（核心可靠性與併發加固）**：小工具單通道序列化與異常回滾、孤兒鍵清理、`SnoozeOverlayActivity` 重入 `sessionId` 重置、過去日期防呆與時區／負值延後修復、無重疊 `PendingIntent` 編碼、Room 交易完整性、單次原子備份還原、語音重試防競態、音效 `@Synchronized` 與 R8 安全 `fileKey`、頁籤動態擴容與設定輸入 `300ms` debounce
- [x] **Phase 3（資料／小工具／ViewModel 模組化與純 JVM DI）**：Phase 1 Max Mode 深度加固；拆分 `ChecklistBackupRepository`、`ReminderRepository`、`RepositoryPorts`、6 支小工具子模組、`OptimisticOverlayStore`、`TagFilterCoordinator`、`BackupTransferCoordinator`、`MainViewModelPorts` 與 4 組領域 `StateFlow` 切片；`ReminderScheduler` / `ReminderFormatter` 解鎖固定 `ZoneId` 注入
- [x] **Phase 4（大型 UI 拆解 Batch A 與重組熱點消除）**：拆解 `TotalCheckScreen`、`ExpandingChecklistTabBar`、`CapsuleProgressModule`、`ChecklistPageContent`、`StackedCardScrollLayout`、`CapsuleCheckItemRow`、`CapsuleCheckItemSubComponents`，根除進度條／勾選／色彩過渡／3D 翻轉逐幀重組與 Placement $O(N^2)$ 瓶頸
- [x] **Phase 5（大型 UI 拆解 Batch B）**：拆解 `InfoCardSettingsPanel`（`settings/infocard/`）、`LiquidFixedTagIconRow`、`GlobalSettingsModal`（`settings/global/`）、`OfflineSpeechSettingsCard`、`ReminderConfigContent`（含純 Kotlin `SmartTimeInputState`）、`ThemeColorPickerModal`（快取漸層 `Brush` 零卡頓拖曳）、`QuickInputBar`、`ScopedModalOverlay`、`SlideOutCancelModifier`、`SnoozeOverlayActivity` 與 `TactileHaptics`
- [x] **Phase 6（測試擴充、儀器測試修復與治理文檔校正）**：純 JVM 單元測試整併擴充至 7 支領域檔共 **82 tests（0 failures）**；重寫 `MainScreenTest.kt` 並通過 `assembleDebugAndroidTest`；同步校正 `ARCHITECTURE.md`、`COMPONENTS.md`、`DESIGN_SYSTEM.md`、`DECISIONS.md` 與 `PROJECT_STATE.md`
- [ ] **實機全流程驗收與後續封版**：透過 Google Drive 下載 Release APK 實機驗收，確認無異常後再依 `AGENTS.md` §6 進行合併回 `main`、四處版號同步與發版

### 2.3 預留擴充掛鉤狀態（`[HOOK-01]` ～ `[HOOK-06]`）

| 編號 | 狀態 | 位置 | 用途說明 |
| :--- | :---: | :--- | :--- |
| `HOOK-01` | **已實作** | `ProgressSummaryContent.kt` / `CapsuleProgressModule.kt` → `ThemeColorPickerModal.kt`（`UI-47d`） | 長按**資訊卡編輯鈕**（`350ms`）開啟自訂應用程式色彩彈窗，同步小工具與備份 |
| `HOOK-02` | 預留中 | `ItemMoveToBottomTransition.kt`（`DragSwipeBottomTransitionSpec`） | **項目拖曳手把**左滑超過 `56.dp` 置底之專屬滑出／落底物理動畫 |
| `HOOK-03` | 預留中 | `CheckItemEntity`（`category`/`priority`/`note`/`quantity`）+ `ChecklistFilterState` | 多維度分類、優先級、數量、備註展示與複合篩選列 |
| `HOOK-04` | 預留中 | `ItemStatusLogEntity` / `ItemStatusLogDao`（`item_status_logs`） | 清點歷程統計視圖與歷史異動趨勢分析 |
| `HOOK-05` | 預留中 | `CapsuleDatePickerOverlay.kt`（`CapsuleDatePickerBody`） | 以自訂物理滾動膠囊日曆替換內嵌 Material 3 `DatePicker` |
| `HOOK-06` | **已預留** | `SoundEffectCatalog.kt`（`SoundEffectSpec.rawResId`） | 填入 `res/raw` 資源 ID 即可零侵入覆蓋內建 16 語意合成音效（見 `docs/SOUND_EFFECTS_GUIDE.md`） |

---

## 3. 目前檔案結構（136 支 `.kt` + `docs/` + `scripts/`）

### 3.1 入口與畫面層（`app/src/main/kotlin/com/example/totalcheck/` — 87 支）

#### 應用入口與主題層（6 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `MainActivity.kt` | 啟動入口、語系 Context 包裹、冷啟動 `ThemeConfig?` 防閃爍、`MainViewModel.Factory` 注入、觸覺與音效根節點注入、Edge-to-Edge 與 Intent 導頁 |
| `ui/theme/Color.kt` | 薄封裝 `data/theme/CorePaletteArgb` 之 Curated OLED Dark 與 Warm Daylight Compose `Color` 常數 |
| `ui/theme/Type.kt` | Material 3 字體排版階層定義 |
| `ui/theme/Theme.kt` | 三軌色彩系統入口（Dynamic Color > 自訂雙角色推導 > Curated 預設）與 `LocalReducedMotion` / `LocalThemeTransitioning` |
| `ui/theme/ThemeColorDerivation.kt` | 薄封裝 `data/theme/ThemeColorMath` 轉換為 Compose `Color` / `ColorScheme` |
| `ui/theme/RadialThemeTransitionContainer.kt` | `0.6f` 降採樣離屏快照與多波次 `clipPath` 圓形擴散主題轉場容器 |

#### ViewModel、狀態協調與主畫面框架（14 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/MainViewModel.kt` | 繼承 `ViewModel`（支援純 JVM DI 建構子與 `Factory`），暴露 `workspaceState` / `themeState` / `settingsState` / `reminderState` 四組細粒度 `StateFlow` 切片 |
| `ui/main/MainViewModelPorts.kt` | `MainRepositoryPort`、`MainPreferencesPort`、`MainWidgetPort`、`MainNotificationPort` 純介面與預設適配層 |
| `ui/main/OptimisticOverlayStore.kt` | `SerialMutationQueue` FIFO 寫入佇列、樂觀覆蓋層合併、失敗回滾與 Room 追上自動修剪 |
| `ui/main/TagFilterCoordinator.kt` | 雙層標籤池操作、篩選狀態、快速切換記憶與改名／刪除失敗補償回滾 |
| `ui/main/BackupTransferCoordinator.kt` | 剪貼簿智慧匯入、單清單匯出入與全量 JSON 備份還原協作 |
| `ui/main/ChecklistFilterState.kt` | 清單項目篩選狀態模型（未帶篩選、單一標籤篩選、暫留與 `[HOOK-03]` 預留分類） |
| `ui/main/TotalCheckScreen.kt` | 主畫面根容器（`UI-01`）：訂閱細粒度領域切片與水平分頁路由 |
| `ui/main/TotalCheckUiCoordinatorState.kt` | 彈窗路由、底部回饋協調、行內編輯焦點與 5 組 IME 避讓狀態機 |
| `ui/main/TotalCheckModalWiring.kt` | 底部快速輸入列（`UI-35`）、彈窗遮罩宿主（`UI-37`）與全域設定面板（`UI-47c`）串接組裝 |
| `ui/main/TopAppHeaderBar.kt` | 頂部標題列（`UI-03`～`UI-06`）：品牌標題、旋轉設定鈕（含權限警示點）與圓形波紋主題鈕 |
| `ui/main/SkeletonShimmer.kt` | 啟動骨架屏（`UI-02`）：`withFrameNanos` 單時鐘微光掃描（最短 `700ms`） |
| `ui/main/TotalCheckSnackbarHost.kt` | 底部提示條（`UI-36`）視覺宿主（隨 IME／輸入列平移）與統一短提示／復原協調器 |
| `ui/main/ChecklistPageContent.kt` | 單一清單頁內容：資訊卡與堆疊列表協調、全完成慶祝回饋與穩定化項目 Callback |
| `ui/main/ItemMoveToBottomTransition.kt` | 拖曳手把左滑超過 `56.dp` 置底之物理過渡狀態機接口（`[HOOK-02]`） |

#### 頁籤列、堆疊列表、資訊卡與項目卡片（21 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/ExpandingChecklistTabBar.kt` | 清單頁籤列（`UI-07`）與頁籤新增鈕（`UI-10`）：`snapshotFlow` 捲動監聽與 `32.dp` 尾端漸層遮罩 |
| `ui/main/ExpandingChecklistTabItem.kt` | 單一清單頁籤（`UI-08`）、空槽佔位與頁籤改名輸入框（`UI-09`） |
| `ui/main/TabBarReflowState.kt` | 頁籤列純位移計算與動態擴容邊界測量容器（無 64 清單上限） |
| `ui/main/TabBarDragController.kt` | 頁籤長按懸浮拖曳排序與邊緣自動捲動狀態機 |
| `ui/main/CapsuleProgressModule.kt` | 清單資訊卡（`UI-11`）容器與設定面板單軸無縫展收協調 |
| `ui/main/InfoCardHoldExpandState.kt` | `SettingsPanelPhase` 狀態機、8 階漸進蓄力手勢與單軸彈簧高度計算 |
| `ui/main/ProgressSummaryContent.kt` | 資訊卡進度摘要（`UI-12`）、Draw 階段進度條（`UI-13`）與底部 4 顆操作鈕（`UI-15`～`UI-18`） |
| `ui/main/MorphingResetCloseButton.kt` | 資訊卡重置鈕（`UI-14`）`88x40dp` ⇄ `30x30dp` 關閉鈕同步形變元件（嚴守 `ADR-09`） |
| `ui/main/ItemDragReorderController.kt` | 項目拖曳排序、左滑沉底手勢狀態機與 VSYNC 自動捲動迴圈 |
| `ui/main/InlineEditCenteringEffect.kt` | Android 11+ `imeAnimationTarget` 行內編輯單次鎖定置中與退場錨點防誤觸（`ADR-05`） |
| `ui/main/StackedCardScrollLayout.kt` | 堆疊列表公開容器入口與參數橋接 |
| `ui/main/BidirectionalStackedCardList.kt` | 項目堆疊列表（`UI-23`）自訂零重組 `Layout`、`indexByKey` $O(1)$ 查詢與 1:1 高度推移（`ADR-06`） |
| `ui/main/StackedCardListState.kt` | 捲動、置中、錨點、Reflow 與鄰項波紋狀態機 |
| `ui/main/MagneticSpringPhysics.kt` | `MagneticSpringTracker` 與 `MagneticAttractorState` 磁吸彈簧物理計算 |
| `ui/main/CapsuleCheckItemRow.kt` | 項目卡片主容器（`UI-24`～`UI-26`, `30`～`31`）：原地勾選、提醒展開、自動復原藍框與拖曳手把 |
| `ui/main/HoldToDeleteGestureState.kt` | 項目長按刪除環（`UI-33`）進度狀態機、8 階觸覺與 4 秒連刪時間遞減 |
| `ui/main/CapsuleItemInlineEditor.kt` | 項目行內編輯 `BasicTextField` 與焦點控制 |
| `ui/main/CapsuleCheckItemSubComponents.kt` | 純視覺雙行項目提醒時間（`UI-27`，`ADR-11`）、項目編輯工具列（`UI-32`）、虛線佔位槽（`UI-34`）與外框路徑計算 |
| `ui/main/CapsuleItemStatusFlipWindow.kt` | 項目狀態窗・提醒面（`UI-28`）與標籤面（`UI-29`）3D 翻轉膠囊（`derivedStateOf` 零逐幀重組） |
| `ui/main/TagIconCatalog.kt` | 12 組實心（全域）／空心（清單）Compose 圖示映射與舊鍵相容解析 |
| `ui/main/LiquidTabBar.kt` | 非對稱雙彈簧液態分段控制器（`UI-38`）與雙層 `clipPath` 文字反色 |

#### 雙設定面板與標籤編輯（12 支，含 `settings/infocard/` 4 支、`settings/global/` 3 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/InfoCardSettingsPanel.kt` | 資訊卡設定面板（`UI-19`）4 卡無限循環 Center-focus 輪播宿主（`ADR-07`） |
| `ui/main/LiquidSettingsPageIndicator.kt` | 設定面板頂部標題列（`UI-20`）三層液態圖示⇄圓點指示條 |
| `ui/main/settings/infocard/TagScopeSettingsCard.kt` | 設定面板標籤管理區（`UI-21`） |
| `ui/main/settings/infocard/ArchivedItemsSettingsCard.kt` | 設定面板封存區（`UI-22`） |
| `ui/main/settings/infocard/ImportExportSettingsCard.kt` | 設定面板匯入匯出區（`UI-22b`） |
| `ui/main/settings/infocard/ChecklistGeneralSettingsCard.kt` | 設定面板設定區（`UI-22c`）與 `CompactSettingsTextField`（`300ms` debounce 與離場沖刷） |
| `ui/main/TagPoolEditorSection.kt` | 共用標籤池原地再編輯區與重名防呆 |
| `ui/main/LiquidFixedTagIconRow.kt` | 固定 6 格非滑動液態圖示列與「⋯」氣泡浮窗 `MoreTagIconsPopup` |
| `ui/main/GlobalSettingsModal.kt` | 全域設定面板（`UI-47c`）錨點縮放展開容器（`top = 62.dp`、`ADR-08` 零副標） |
| `ui/main/settings/global/GlobalPreferenceCards.kt` | 語言、觸覺、音效、群組開關與全域標籤設定卡 |
| `ui/main/settings/global/AppBackupSettingsCard.kt` | 全量 JSON 備份匯出入卡片與覆蓋／合併確認流程 |
| `ui/main/settings/global/BackupSessionController.kt` | 備份讀寫工作階段控制器（`try / finally` 確保 `isApplyingBackup = false`） |

#### 局部彈窗、排程設定、色盤與延後浮層（19 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/ScopedModalOverlay.kt` | 彈窗遮罩宿主（`UI-37`）：記憶鍵盤高度首幀零跳動定錨、背景 IME 凍結與路由分派 |
| `ui/main/ChecklistModalContent.kt` | 8 類業務彈窗 sealed 契約定義 |
| `ui/main/ModalPanelContainer.kt` | 統一彈窗面板外框、標題列與操作按鈕列原語 |
| `ui/main/CreateChecklistModalContent.kt` | 新增清單彈窗（`UI-39`）：手動建立與剪貼簿／SAF 檔案智慧解析匯入預覽 |
| `ui/main/ChecklistActionModals.kt` | 清單改名（`UI-40`）、清單刪除確認（`UI-41`）與項目跨清單遷移彈窗（`UI-47b`） |
| `ui/main/TagModalsContent.kt` | 合併式項目標籤選取（`UI-45`，上限 2 個）與單一標籤篩選彈窗（`UI-46`） |
| `ui/main/ReminderModalContent.kt` | 提醒排程彈窗外殼（`UI-42`）：行內可靠度警示條、通知權限申請與排程儲存回呼 |
| `ui/main/ReminderConfigContent.kt` | 提醒／自動復原雙分頁設定與時間快捷／週期列（`UI-44`） |
| `ui/main/TactileDrumWheel.kt` | 3D 時間滾輪（`UI-43`）：手勢協程直接 `snapTo` 零短命協程配置 |
| `ui/main/SmartFourSlotTimeInput.kt` | 4 格直輸時間編輯 UI 元件 |
| `ui/main/SmartTimeInputState.kt` | 純 Kotlin 4 格時間直輸狀態機（自動補零、非法拒收與智慧退格，0 Android 依賴） |
| `ui/main/CapsuleDatePickerOverlay.kt` | 局部模態膠囊日曆彈窗（UTC 無時區誤差轉換與 `[HOOK-05]` 替換點） |
| `ui/main/ThemeColorPickerModal.kt` | 自訂應用程式色彩彈窗（`UI-47d`）主殼與 Guard 3 白名單色譜常數 |
| `ui/main/ColorPickerState.kt` | 雙角色草稿、HSV 與 Hex 雙向同步狀態機 |
| `ui/main/MiniAppColorPreviewWindow.kt` | 自訂色彩彈窗內嵌迷你主畫面亮暗即時預覽窗 |
| `ui/main/HsvColorControls.kt` | 2D SV 色盤、色相滑桿（`remember` 快取 `Brush` 零卡頓拖曳）、Hex 輸入與 8 組預設色票 |
| `ui/main/SnoozeOverlayActivity.kt` | 獨立透明單手刻度延後浮層 Activity（`UI-50`）：`key(sessionId)` 重入重置與 `ADR-13` 安全取消閉環 |
| `ui/main/SnoozeSliderTrack.kt` | 8 段非線性等距延後滑桿與 `drawBehind` 刻度軌道 |
| `ui/main/ReminderReliabilityComponents.kt` | `ON_RESUME` 三項權限與 Xiaomi/HyperOS 背景提示健檢卡片與行內警示條 |

#### 快速輸入、離線語音、觸控原語與雙感官引擎（15 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/QuickInputBar.kt` | 底部快速輸入列（`UI-35`）主容器：IME 升降、一鍵貼上與語音／送出協調 |
| `ui/main/QuickInputVoiceButton.kt` | 右側語音／送出形變鈕（Draw 階段著色消除逐幀重組） |
| `ui/main/QuickInputPlaceholderEditor.kt` | 方向性提示滑動與長按原地編輯提示詞（含未聚焦 `NoOpTextToolbar` 雙重防線） |
| `ui/main/ClipboardHelper.kt` | 剪貼簿純文字安全讀取輔助工具 |
| `ui/main/OfflineSpeechController.kt` | 純離線語音引擎掃描、顯式 `ComponentName` 綁定、多引擎級聯重試（含 `FINISHING` 防競態）與 RMS 追蹤 |
| `ui/main/OfflineSpeechDiagnostics.kt` | Android 13+ 離線語系模型支援檢測、BCP-47 語系對齊、`triggerModelDownload` 與錯誤碼診斷 |
| `ui/main/OfflineSpeechSettingsCard.kt` | 全域設定面板離線語音管理卡片（輸入模式切換與引擎指定） |
| `ui/main/OfflineSpeechDiagnosticsPanel.kt` | 離線語音診斷明細面板（支援語系檢視、模型下載與錯誤狀態回饋） |
| `ui/main/SlideOutCancelModifier.kt` | 全域按壓下沉 `0.94f` 與 `44.dp` 滑出取消修飾符（`ADR-09`） |
| `ui/main/TactileButtons.kt` | `TactileButton`、`TactileTextButton`、`TactileIconButton`、`TactileFilterChip` 4 顆觸感按鈕原語 |
| `ui/main/KeyboardFocusTracker.kt` | 鍵盤高度記憶與彈窗首幀防跳動定錨追蹤器 |
| `ui/main/TactileHaptics.kt` | 單一標準波形混合觸覺引擎：View 系統手勢直通、三順位回退、`48–65ms` 煞停間隔、`60ms` 搶佔與音效橋接（`ADR-14`） |
| `ui/main/HapticWaveformCatalog.kt` | 單一標準觸覺波形常數表與語意分組映射 |
| `ui/main/TactileSounds.kt` | 純離線低延遲 `SoundPool` 操作音效播放引擎（`@Synchronized` 防釋放競態、`.tmp` 原子寫入與冷卻節流） |
| `ui/main/SoundEffectCatalog.kt` | 16 語意操作音效規格目錄、R8 安全顯式 `fileKey`、44.1 kHz PCM WAV 合成器與 `[HOOK-06]` 替換接口 |

### 3.2 資料、排程與桌面小工具層（`app/src/main/kotlin/com/example/totalcheck/data/` — 41 支）

#### 純領域模型、色彩數學與檔案 I/O（`data/model/`、`data/theme/`、`data/io/` — 4 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `model/TagCatalog.kt` | 純 Kotlin 雙層標籤領域模型（`TagScope`、`TagDefinition`、`#list:` Token 與 JSON 編解碼，0 Android/Compose 依賴） |
| `theme/CorePaletteArgb.kt` | Curated OLED Dark 與 Warm Daylight 純 `Int`（ARGB）語意色碼單一來源 |
| `theme/ThemeColorMath.kt` | 純 Kotlin Hex／HSV 轉換、sRGB 相對亮度與 WCAG ≥ 4.2 亮暗色盤推導引擎（0 Android/Compose 依賴） |
| `io/DocumentUriReader.kt` | SAF 文件讀取安全工具（串流強制 `2 MB` 上限防 OOM，提取檔名與 UTF-8 內容） |

#### Room 本地持久化（`data/local/` — 8 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `local/AppDatabase.kt` | Room `totalcheck.db` `version = 5` Double-Checked Locking Singleton 與 `MIGRATION_1_2`～`4_5` 無損遷移鏈 |
| `local/ChecklistEntity.kt` | `checklists` 資料表實體定義 |
| `local/CheckItemEntity.kt` | `check_items` 資料表實體定義（含封存、標籤、時間戳與 `[HOOK-03]` 擴充欄位） |
| `local/ReminderEntity.kt` | `reminders` 資料表實體定義（`REMINDER` / `AUTO_RESTORE` 與 `targetDateEpochDay`） |
| `local/ItemStatusLogEntity.kt` | `item_status_logs` 異動歷程實體定義（`[HOOK-04]`） |
| `local/ChecklistDao.kt` | 清單與項目 CRUD 及維持 `ORDER BY sortOrder ASC, id DESC` 原位排序查詢 |
| `local/ReminderDao.kt` | 清單級／單品級提醒排程與單次停用清除查詢 |
| `local/ItemStatusLogDao.kt` | 項目狀態異動紀錄寫入與歷程查詢 |

#### 倉儲與偏好層（`data/repository/` & `data/preferences/` — 7 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `repository/ChecklistRepository.kt` | 清單與項目核心 CRUD、原位排序、封存／遷移、標籤同步、刪除復原與交易後副作用協調門面 |
| `repository/ChecklistBackupRepository.kt` | 單清單匯入與全量備份覆蓋／合併跨表交易倉儲 |
| `repository/ReminderRepository.kt` | 提醒與自動復原排程 CRUD、長按快設、略過與撤銷倉儲 |
| `repository/RepositoryPorts.kt` | `TransactionRunner`、`ReminderPort`、`WidgetSyncPort` 純 JVM DI 介面與預設實作 |
| `preferences/UserPreferencesRepository.kt` | Preferences DataStore 18 靜態鍵＋2 組動態鍵讀寫、單次原子備份還原與孤兒鍵清理（0 Compose 依賴） |
| `preferences/ChecklistDisplayConfig.kt` | 單清單自訂狀態文案（待備／已備／尚缺前綴／全完成／輸入提示）與 JSON 映射（0 Compose 依賴） |
| `preferences/AppLanguage.kt` | `AppLanguage` 枚舉、`SharedPreferences("totalcheck_language_sync")` 同步快取與 Context 語系包裝 |

#### 解析與編解碼層（`data/parser/` — 3 支，0 `android.*`）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `parser/ChecklistTextParser.kt` | 單行分隔、Markdown、表格、CSV/TSV 與 JSON 高容錯清單文字解析器 |
| `parser/ChecklistTransferCodec.kt` | `totalcheck.checklist.v1` 單清單結構化 JSON 與 Markdown 匯出入編解碼器 |
| `parser/AppBackupCodec.kt` | `totalcheck.app_backup.v1` 全量備份編解碼器（排除離線語音、向下相容忽略舊版 `haptics.intensity`） |

#### 離線提醒排程與通知層（`data/reminder/` — 7 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `reminder/ReminderScheduler.kt` | 分級鬧鐘排程（`AlarmGateway` 注入）、跨時區／DST 計算（固定 `ZoneId`）、過去日期防呆與無重疊 `PendingIntent` 編碼 |
| `reminder/ReminderFormatter.kt` | 單次、指定日期、週期與略過一次之時間推算與顯示文案格式化（支援 `ReminderStringProvider` 純 JVM 測試） |
| `reminder/ReminderReliabilityChecker.kt` | 通知、精準鬧鐘、忽略電池優化狀態健檢、Xiaomi/HyperOS 辨識與系統設定安全跳轉 |
| `reminder/NotificationHelper.kt` | 通知頻道建立、有缺才響判定與滿編 3 鍵 Direct Actions（透過 `SnoozeOverlayContract` 顯式 `ComponentName` 直啟） |
| `reminder/SnoozeOverlayContract.kt` | `SnoozeOverlayActivity` 相對類別名稱與 6 項 `EXTRA_*` 契約常數（解耦 `data/` 對 `ui/` 依賴） |
| `reminder/ReminderBroadcastReceiver.kt` | `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 處理到點提醒、自動復原、延後與一鍵勾選廣播 |
| `reminder/ReminderBootReceiver.kt` | 監聽開機／更新／改時／時區／精準鬧鐘授權變更 6 類事件，重掛排程、保留週期略過狀態並補發 12 小時內過期排程 |

#### 原生桌面小工具層（`data/widget/` — 12 支，0 Glance / 0 Compose）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `widget/DirectWidgetRenderer.kt` | 原生 `RemoteViews` 渲染入口分派與唯一合法 `applyColorStateListCompat`（Guard 4 API 31+ 閘控） |
| `widget/GridWidgetRenderer.kt` | 網格桌面小工具（`UI-48`）`2x2+`（1/2/3 欄）專屬渲染器 |
| `widget/CounterBarWidgetRenderer.kt` | 計數條桌面小工具（`UI-49`）`2x1~4x1` 專屬渲染器 |
| `widget/WidgetRenderShared.kt` | 共用無重疊 `PendingIntent` 建構、進度條繪製、尺寸解析與 View ID 對照表 |
| `widget/WidgetDisplayTextFormatter.kt` | 純 Kotlin 小工具自訂文案與提醒摘要格式化（0 `android.*`） |
| `widget/WidgetThemePalette.kt` | 桌面小工具三軌色盤解析器（API 31+ 系統動態色票 / `ThemeColorMath` / `CorePaletteArgb`，0 Compose 依賴） |
| `widget/WidgetSyncManager.kt` | 桌面小工具同步門面：整合 `WidgetSnapshotStore` 與 `WidgetActionProcessor`、孤兒鍵清理與兩段式重置 |
| `widget/WidgetSnapshotStore.kt` | 記憶體快照狀態流、單一 `Channel(UNLIMITED)` 序列化管線、`CoroutineExceptionHandler`、異常回滾與 `45ms` 防抖 |
| `widget/WidgetActionProcessor.kt` | 小工具勾選、篩選切換與兩段式重置之 `withTransaction` 寫入處理 |
| `widget/TotalCheckWidgetReceiver.kt` | 網格桌面小工具（`UI-48`）`AppWidgetProvider`（`onDeleted` 包覆 `goAsync()` 清理偏好） |
| `widget/TotalCheckCounterWidgetReceiver.kt` | 計數條桌面小工具（`UI-49`）`AppWidgetProvider`（`onDeleted` 包覆 `goAsync()` 清理偏好） |
| `widget/TotalCheckWidgetViewsService.kt` | API 26–30 網格小工具 `<ListView>` 多語系 `RemoteViewsService` Adapter 回退 |

### 3.3 測試套件（`app/src/test/` & `app/src/androidTest/` — 8 支，82 項純 JVM 單元測試）

| 檔案路徑 | 類型 | 職責摘要 |
| :--- | :---: | :--- |
| `app/src/test/kotlin/com/example/totalcheck/data/model/TagCatalogTest.kt` | JVM（8 tests） | 雙層標籤編解碼、名稱清洗、重名去重、上限截斷與異常 JSON 容錯 |
| `app/src/test/kotlin/com/example/totalcheck/data/theme/ThemeColorMathTest.kt` | JVM（8 tests） | Hex 邊界、HSV 往返精度與極端色碼亮暗模式 WCAG ≥ 4.2 推導驗證 |
| `app/src/test/kotlin/com/example/totalcheck/data/parser/ParserAndCodecTest.kt` | JVM（13 tests） | `ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec`（含 `ADR-04` 排除語音與向下相容）、`ChecklistDisplayConfig`、`HapticSettings` |
| `app/src/test/kotlin/com/example/totalcheck/data/reminder/ReminderSchedulerAndFormatterTest.kt` | JVM（16 tests） | 固定 `ZoneId`／`Clock` 下跨午夜、DST、過去日期防呆、時區跳變、負值延後取消、無重疊 `PendingIntent`、`ReminderScheduleEngine` 與 `ReminderFormatter` |
| `app/src/test/kotlin/com/example/totalcheck/data/repository/ChecklistRepositoryTest.kt` | JVM（11 tests） | 透過 Fake DI 介面驗證原位排序、交易後副作用、標籤跨項同步、遷移剔除 `#list:`、解封存過期提醒不復活、長按循環與備份覆蓋／合併 |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/MainViewModelAndStateTest.kt` | JVM（16 tests） | `SerialMutationQueue`、`OptimisticOverlayStore` 序列化與失敗回滾、`SmartTimeInputState`、`ChecklistFilterState`、`TagFilterCoordinator` 補償回滾與 `MainViewModel` 4 切片整合 |
| `app/src/test/kotlin/com/example/totalcheck/data/widget/WidgetFormatterAndSyncTest.kt` | JVM（10 tests） | 小工具序列化管線與回滾、實例隔離、`WidgetDisplayTextFormatter`、`buildWidgetReminderSummaries` 與 `SoundEffectCatalog`（R8 安全 `fileKey`） |
| `app/src/androidTest/kotlin/com/example/totalcheck/ui/main/MainScreenTest.kt` | 儀器冒煙測試 | 使用 `createAndroidComposeRule<MainActivity>()` 驗證啟動核心 `testTag` 元件樹與全域設定面板展開（通過 `assembleDebugAndroidTest`） |

### 3.4 治理文檔、自動化腳本與 CI（`docs/`、`scripts/` & `.github/`）

- **根目錄與 `docs/` 核心治理體系（8 份）**：`AGENTS.md`、`PROJECT_STATE.md`、`docs/ARCHITECTURE.md`、`docs/DATA_CONTRACTS.md`、`docs/DECISIONS.md`、`docs/DESIGN_SYSTEM.md`、`docs/COMPONENTS.md`、`docs/PLAYBOOKS.md`（另附重構規格 `docs/R1_SPEC.md`）。
- **`docs/` 按需參考葉節點（只讀擴充庫）**：`docs/skills/`（18 份 Compose 物理動效 `SKILL.md` + 3 份工程品質與安全技能 `jetpack-compose-performance`、`kotlin-coroutines-flows`、`android-intent-security` + `README.md`）、`docs/advanced-interaction-design/`、`docs/SOUND_EFFECTS_GUIDE.md`。
- **自動化守門與 CI**：`app/compose_stability.conf`（Compose 編譯器穩定性設定）、`scripts/verify-guards.ps1`（8 項跨平台靜態守門總檢腳本，0 豁免債務）、`.github/workflows/ci.yml`（GitHub Actions `ubuntu-latest` CI）、`.github/workflows/release.yml`（Minor / Major `v*.*.0` Tag 自動簽名建置並發佈 GitHub Release）。

---

## 4. 下一步行動（Next Actions）

1. **[實機全流程驗收]** 自 Google Drive 下載最新簽名 Release APK 於實機回歸驗證 Phase 1～6 全面大翻新（主畫面多清單與重組流暢度、自訂色彩拖曳、雙形態桌面小工具互動、提醒與單手刻度延後浮層 `UI-50`、離線語音與全量備份還原）。
2. **[`v1.1.0` 正式封版（待驗收核准後執行）]** 將 `refactor/v1.1-codebase-overhaul` 以 `--no-ff` 合併回 `main`，依 `AGENTS.md` §6 完成四處版號同步（`app/build.gradle.kts`、`PROJECT_STATE.md`、`CHANGELOG.md`、Annotated Tag `v1.1.0`）並兩段式推送 `origin` 觸發 GitHub Actions 自動發版。
3. **[後續功能掛鉤評估]** 依實測回饋評估 `[HOOK-02]`～`[HOOK-05]` 取捨與 `README.md` 實機截圖補齊。
