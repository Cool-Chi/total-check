# TotalCheck — 專案現況、里程碑與檔案索引（`PROJECT_STATE.md`）

| 項目 | 現行狀態 |
| :--- | :--- |
| **專案名稱** | TotalCheck（繁中顯示：**隨身清點板**） |
| **Application ID** | `com.example.totalcheck` |
| **目前版本** | `v1.1.0`（`versionCode = 10100`，Git Tag：`v1.1.0`） |
| **當前階段** | `feat/v1.2-live-updates-notifications` 開發驗證中（Phase 0～4 實作、單元／儀器驗證與文檔對齊完成，待實機驗收後封版；目前版本維持 `v1.1.0`） |
| **工具鏈與建置** | AGP `9.0.1`・Kotlin Compose `2.3.20`・KSP `2.3.6`・Compose BOM `2026.03.01`・Room `2.8.5`・DataStore `1.3.0`・`hyperisland_kit` `0.4.5`（核准純離線開源套件）・JVM 17・`minSdk 26` / `targetSdk 36` / `compileSdk 36`・Release R8 + ShrinkResources 啟用・`app/compose_stability.conf` 啟用 |
| **程式碼與驗證快照** | 共 **201 支 `.kt`**（`main` 184、`test` 16、`androidTest` 1）・`testDebugUnitTest` **120 tests, 0 failures**・`assembleDebugAndroidTest` 通過・`assembleRelease` 通過・8 項靜態守門全綠（Guard 3 遞迴掃描 `ui/main/**`、Guard 6 **0 豁免、0 債務**）・三語系各 **517 鍵**（`514 <string> + 3 <string-array>`）100% 對齊・**56 項**現役正式 UI 元件・**8 項**純離線權限（含 `POST_PROMOTED_NOTIFICATIONS`，0 `INTERNET`） |
| **最後更新日期** | `2026-12-17` |

---

## 1. 已定案之技術與架構決策

1. **100% 純離線單頁原生 Android**：零 `INTERNET` 權限與零雲端依賴，所有清點、雙層標籤、離線語音、鬧鐘排程、備份與小工具皆於本機完成。
2. **單一 `:app` 模組＋嚴格 Package 分層隔離（0 跨層債務）**：不拆 Gradle 多模組，透過 `docs/ARCHITECTURE.md` §2 依賴矩陣、`app/compose_stability.conf` 與 `scripts/verify-guards.ps1` 守護層級邊界；`data/` 層零 `ui.*` 與零 `androidx.compose.*` 引用，`data/parser/` 零 `android.*` 引用。
3. **Room `v6` 無損持久化＋DataStore 偏好分流**：單例 `AppDatabase`（4 表、5 支無損遷移）搭配 22 個靜態鍵（含 4 組排除跨機備份之本機裝置鍵）＋2 組按 `appWidgetId` 隔離之動態鍵，以及同步冷啟動語系快取 `totalcheck_language_sync`；跨表讀寫全數包覆 `withTransaction`，外部副作用嚴格於交易提交後透過 `WidgetSyncPort` 與 `LiveUpdateSyncPort` 觸發。
4. **原生 `RemoteViews` 雙形態桌面小工具**：拒絕 Jetpack Glance，以 `DirectWidgetRenderer` 搭配 API 31+ 閘控官方 API（`applyColorStateListCompat`）直出網格與計數條小工具，並由 `WidgetSyncManager` / `WidgetSnapshotStore` / `WidgetActionProcessor` 執行單通道序列化管線、失敗回滾、孤兒鍵清理與 `45ms` 防抖合併。
5. **零重組物理動效與雙感官引擎解耦**：18 項 Compose 物理動效全數下沉至 Draw / GraphicsLayer / Layout Placement；短促段落感觸覺（單一標準波形組）與純離線 16 語意操作音效（R8 安全 `fileKey` 與 `.tmp` 原子寫入）開關完全解耦。

---

## 2. 里程碑路線圖（Roadmap）

### 2.1 已完成里程碑總覽（M0 ～ `v1.1.0`）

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
| **v1.1.0** | `v1.1.0` | 零新增功能全面架構與品質大翻新（Phase 1～9）：單模組嚴格分層隔離與 Guard 6 清零、併發與排程可靠性加固、Compose 重組效能優化、大檔拆解與 `ui/main/` 10 子套件重整（0 循環依賴）、純 JVM 測試擴充至 96 項與 AI 單跳治理文檔對齊 | 已完成 |

### 2.2 `refactor/v1.1-codebase-overhaul` 重構進度 Checklist

- [x] **Phase 1（架構層隔離與 Guard 6 清零）**：拆分 `data/model/TagCatalog`、`data/theme/CorePaletteArgb` + `ThemeColorMath`、`data/reminder/SnoozeOverlayContract`、`data/io/DocumentUriReader`，啟用 `app/compose_stability.conf`，Guard 6 白名單全數清零（0 `[DEBT]`）
- [x] **Phase 2（核心可靠性與併發加固）**：小工具單通道序列化與異常回滾、孤兒鍵清理、`SnoozeOverlayActivity` 重入 `sessionId` 重置、過去日期防呆與時區／負值延後修復、無重疊 `PendingIntent` 編碼、Room 交易完整性、單次原子備份還原、語音重試防競態、音效 `@Synchronized` 與 R8 安全 `fileKey`、頁籤動態擴容與設定輸入 `300ms` debounce
- [x] **Phase 3（資料／小工具／ViewModel 模組化與純 JVM DI）**：Phase 1 Max Mode 深度加固；拆分 `ChecklistBackupRepository`、`ReminderRepository`、`RepositoryPorts`、6 支小工具子模組、`OptimisticOverlayStore`、`TagFilterCoordinator`、`BackupTransferCoordinator`、`MainViewModelPorts` 與 4 組領域 `StateFlow` 切片；`ReminderScheduler` / `ReminderFormatter` 解鎖固定 `ZoneId` 注入
- [x] **Phase 4（大型 UI 拆解 Batch A 與重組熱點消除）**：拆解 `TotalCheckScreen`、`ExpandingChecklistTabBar`、`CapsuleProgressModule`、`ChecklistPageContent`、`StackedCardScrollLayout`、`CapsuleCheckItemRow`、`CapsuleCheckItemSubComponents`，根除進度條／勾選／色彩過渡／3D 翻轉逐幀重組與 Placement $O(N^2)$ 瓶頸
- [x] **Phase 5（大型 UI 拆解 Batch B）**：拆解 `InfoCardSettingsPanel`（`settings/infocard/`）、`LiquidFixedTagIconRow`、`GlobalSettingsModal`（`settings/global/`）、`OfflineSpeechSettingsCard`、`ReminderConfigContent`（含純 Kotlin `SmartTimeInputState`）、`ThemeColorPickerModal`（快取漸層 `Brush` 零卡頓拖曳）、`QuickInputBar`、`ScopedModalOverlay`、`SlideOutCancelModifier`、`SnoozeOverlayActivity` 與 `TactileHaptics`
- [x] **Phase 6（測試擴充、儀器測試修復與治理文檔校正）**：純 JVM 單元測試整併擴充至 7 支領域檔共 **82 tests（0 failures）**；重寫 `MainScreenTest.kt` 並通過 `assembleDebugAndroidTest`；同步校正 `ARCHITECTURE.md`、`COMPONENTS.md`、`DESIGN_SYSTEM.md`、`DECISIONS.md` 與 `PROJECT_STATE.md`
- [x] **Phase 7（安全止血、重組修復、死碼大掃除與守門補漏）**：抽出 `data/common/CoroutineUtils.kt`（`runSuspendCatching` 防吞取消）與 `PendingIntentRequestCodes.kt`、補齊 3 支背景 Receiver 例外防護、修復備份覆寫主執行緒重置與 `toggleItemChecked` 單交易原子性；消除 `UI-11`／`UI-24` 重組退化並刪除 `workspaceState`；清除死碼／孤兒資源／2 組殘留字串（三語系對齊 423 鍵）、補齊 `UI-12`/`UI-23` `testTag`、補齊 Guard 3 `-Recurse` 與 `app/compose_stability.conf` 6 條規則
- [x] **Phase 8（`ui/main/` 子套件重整、破除循環、大檔瘦身與補測）**：`ui/main/` 收斂至根目錄 17 檔＋10 個功能子套件（93 檔）、切斷全部 5 組跨檔雙向循環依賴、13 組膨脹檔壓至 `<= 650` 行；抽出共用 `testutil/TestFakes.kt` 並新增 `OptimisticOverlayStoreTest`、`BackupTransferCoordinatorTest`、`DocumentUriReaderTest`、`TotalCheckUiCoordinatorStateTest`，純 JVM 測試擴充至 **96 tests（0 failures）**
- [x] **Phase 9（治理文檔零偏差對齊與 AI 單跳路由升級）**：全面更新 6 份 `docs/*.md`（建立 12 功能域 AI 單跳路由表、對齊 54 項元件路徑與 5 處 `testTag`、升級 `DATA_CONTRACTS` `v1.0.1` 與位元位移編碼、對齊 423 鍵與 6 條穩定性規則）並同步更新 `PROJECT_STATE.md` 與 `AGENTS.md`
- [x] **正式封版（`v1.1.0`）**：歸檔 `R1_SPEC.md` 與 `R2_SPEC.md` 至 `docs/archive/`，完成四處版號同步、完整驗證矩陣、以 `--no-ff` 合併回 `main`、建立 `v1.1.0` Tag 並兩段式推送 `origin` 觸發自動化發版

### 2.2b `feat/v1.2-live-updates-notifications` 開發進度 Checklist

- [x] **Phase 0（雙通道實機 PoC 與診斷入口）**：核准純離線開源套件 `hyperisland_kit:0.4.5`、宣告 `POST_PROMOTED_NOTIFICATIONS`、新增隱藏長按 `UI-05` 診斷面板與 HyperOS 3 / Android 16 雙通道實機上島驗證
- [x] **Phase 1（資料層、Room `v6`、IPC 與同步埠）**：`MIGRATION_5_6`（`liveUpdateEnabled`、`windowEndMinuteOfDay`）、純 Kotlin `LiveSessionWindowMath`、備份雙向相容、5 組新 IPC 號段（`0x13`、`0x25`～`0x28`，PoC 移至 `0x2F`）、4 組本機 DataStore 鍵、`prependItemsToChecklist` 與 `LiveUpdateSyncPort`
- [x] **Phase 2（雙軌通知基礎設施引擎）**：三層策略渲染器（`HyperIsland` -> `Android 16 Native` -> `Legacy`）、`LiveSessionCoordinator`（`Mutex` + `45ms` 防抖）、`QuickAddNotificationManager`（`0x30000001` + 顯式 `FLAG_MUTABLE` `RemoteInput`）、`LiveNotificationActionReceiver`（Manifest + ProGuard `-keep`）與排程／開機／小工具同步接線
- [x] **Phase 3A（ViewModel 與清單端即時動態互動）**：`MainViewModel` 細粒度 `liveUpdateState` 切片、`UI-42` 清單級提醒時段視窗設定、`UI-22c` 頂部 60 分鐘手動上島操作列與 Android 13+ 權限請求流
- [x] **Phase 3B（全域設定與診斷面板升級）**：`UI-47c` 新增常駐快速新增設定卡（`UI-51`）與 API 36+ `Promoted Notifications` 授權健檢列；升級長按 `UI-05` 隱藏診斷面板（`UI-52`，含通道覆寫與活躍摘要）；三語系 517 鍵 100% 對齊
- [x] **Phase 4（治理文檔校正與實測 RC APK 分發）**：校正 5 份 `docs/*.md` 分冊（新增 `ADR-16`/`ADR-17`）、同步 `AGENTS.md` / `PROJECT_STATE.md`、通過完整驗證矩陣與 Release R8 建置並上傳 RC APK 至 Google Drive 待實機驗收

### 2.3 預留擴充掛鉤狀態（`[HOOK-01]` ～ `[HOOK-06]`）

| 編號 | 狀態 | 位置 | 用途說明 |
| :--- | :---: | :--- | :--- |
| `HOOK-01` | **已實作** | `infocard/ProgressSummaryContent.kt` / `infocard/CapsuleProgressModule.kt` → `colorpicker/ThemeColorPickerModal.kt`（`UI-47d`） | 長按**資訊卡編輯鈕**（`350ms`）開啟自訂應用程式色彩彈窗，同步小工具與備份 |
| `HOOK-02` | 預留中 | `list/ItemMoveToBottomTransition.kt`（`ItemMoveToBottomTransitionSpec`） | **項目拖曳手把**左滑超過 `56.dp` 置底之專屬滑出／落底物理動畫 |
| `HOOK-03` | 預留中 | `CheckItemEntity`（`category`/`priority`/`note`/`quantity`）+ `ChecklistFilterState` | 多維度分類、優先級、數量、備註展示與複合篩選列 |
| `HOOK-04` | 預留中 | `ItemStatusLogEntity` / `ItemStatusLogDao`（`item_status_logs`） | 清點歷程統計視圖與歷史異動趨勢分析 |
| `HOOK-05` | 預留中 | `reminder/CapsuleDatePickerOverlay.kt`（`CapsuleDatePickerBody`） | 以自訂物理滾動膠囊日曆替換內嵌 Material 3 `DatePicker` |
| `HOOK-06` | **已預留** | `tactile/SoundEffectCatalog.kt`（`SoundEffectSpec.rawResId`） | 填入 `res/raw` 資源 ID 即可零侵入覆蓋內建 16 語意合成音效（見 `docs/SOUND_EFFECTS_GUIDE.md`） |

---

## 3. 目前檔案結構（201 支 `.kt` + `docs/` + `scripts/`）

### 3.1 入口、主題與主畫面層（`app/src/main/kotlin/com/example/totalcheck/`，123 支）

#### 應用入口與主題層（6 支：`MainActivity.kt` 1 + `ui/theme/` 5）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `MainActivity.kt` | 啟動入口、冷啟動 `ThemeConfig?` 防閃爍、`MainViewModel.Factory` 注入（含 `AndroidLiveUpdateSyncPort` 與 `MainLiveUpdatePort`）、透過 `TotalCheckActivityRoot` 統一語系／觸覺／音效／Edge-to-Edge 與 Intent 導頁 |
| `ui/theme/`（5 支） | `Color.kt`、`Type.kt`、`Theme.kt`（三軌色彩與 `LocalReducedMotion`）、`ThemeColorDerivation.kt`、`RadialThemeTransitionContainer.kt`（`0.6f` 降採樣多波次圓形轉場） |

#### `ui/main/` 根目錄協調與入口層（19 支）
| 檔案路徑（相對於 `ui/main/`） | 職責摘要 |
| :--- | :--- |
| `MainViewModel.kt` / `MainViewModelPorts.kt` / `MainViewModelHelpers.kt` | 暴露 4 組細粒度 `StateFlow` 切片（`themeState`、`settingsState`、`reminderState`、`liveUpdateState`）與核心工作區資料流，搭配純介面、輔助函式與預設適配層 |
| `LiveUpdateViewModelCoordinator.kt` | 封裝手動啟動／結束即時動態、空清單與全勾完防呆、常駐快速新增與通道覆寫委派邏輯 |
| `OptimisticOverlayStore.kt` | `SerialMutationQueue` FIFO 寫入佇列、樂觀覆蓋層合併、失敗回滾與 Room 追上自動修剪 |
| `TagFilterCoordinator.kt` / `TagFeedbackHelper.kt` / `ChecklistFilterState.kt` | 雙層標籤池操作、頂層 `UpdateTagOutcome` 與共用 Snackbar 提示、篩選狀態與補償回滾 |
| `BackupTransferCoordinator.kt` | 剪貼簿智慧匯入、單清單匯出入與全量 JSON 備份還原協作（覆寫成功後切回主執行緒重置 UI 狀態） |
| `TotalCheckScreen.kt` / `TotalCheckActivityRoot.kt` | 主畫面根容器（`UI-01`）與 `MainActivity`／`SnoozeOverlayActivity` 共用主題／語系／感官根包裝 |
| `TotalCheckUiCoordinatorState.kt` / `TotalCheckUiCoordinatorEffects.kt` / `UiOverlayStateMachine.kt` / `UiStatePrimitives.kt` | 彈窗與全域設定互斥純 Kotlin 狀態機、副作用協調、5 組 IME 避讓與跨子套件穩定原語（`ImmutableList`、`ImmutableMap`、`FloatValueHolder`、`EditingDraftHolder`） |
| `TopAppHeaderBar.kt` / `TotalCheckSnackbarHost.kt` / `SkeletonShimmer.kt` | 頂部標題列（`UI-03`～`UI-06`，長按 `UI-05` 開啟 `UI-52`）、底部提示條宿主（`UI-36`）與單時鐘啟動骨架屏（`UI-02`） |
| `SnoozeOverlayActivity.kt` | 獨立透明單手刻度延後浮層 Activity（`UI-50`，強制保留於 `ui.main` 原套件；介面委派至 `reminder/SnoozeOverlayContent.kt`） |

#### `ui/main/` 10 大功能子套件（98 支）
| 子套件（相對於 `ui/main/`） | 檔數 | 核心檔案與職責摘要 |
| :--- | :---: | :--- |
| `tabbar/` | 7 | `ExpandingChecklistTabBar.kt`、`ExpandingChecklistTabItem.kt`、`ExpandingTabAuxSlots.kt`、`ExpandingTabBarHost.kt`、`FloatingChecklistTagOverlay.kt`、`TabBarDragController.kt`、`TabBarReflowState.kt`（頁籤列 `UI-07`～`UI-10`、拖曳排序與動態擴容） |
| `list/` | 18 | `ChecklistPageContent.kt`、`ChecklistPageSlotHost.kt`、`ChecklistPageCallbacks.kt`、`ChecklistPageItemSlot.kt`、`BidirectionalStackedCardList.kt`（`UI-23` 公開零重組列表容器）、`StackedCardListState.kt`、`StackedCardReflowTracker.kt`、`StackedCardScrollLayout.kt`、`MagneticSpringPhysics.kt`、`InlineEditCenteringEffect.kt`、`ItemDragReorderController.kt`、`ItemMoveToBottomTransition.kt`（`[HOOK-02]`）、`CapsuleCheckItemRow.kt`、`CapsuleCheckItemSubComponents.kt`、`CapsuleCheckItemVisualParts.kt`、`CapsuleItemInlineEditor.kt`、`CapsuleItemStatusFlipWindow.kt`、`HoldToDeleteGestureState.kt` |
| `infocard/` | 13 | `CapsuleProgressModule.kt`（`UI-11`）、`InfoCardHoldExpandState.kt`、`ProgressSummaryContent.kt`（`UI-12`～`UI-18`）、`MorphingResetCloseButton.kt`、`InfoCardSettingsPanel.kt`（`UI-19`）、`InfoCardSettingsContract.kt`、`LiquidSettingsPageIndicator.kt`（`UI-20`）、`TagScopeSettingsCard.kt`（`UI-21`）、`ArchivedItemsSettingsCard.kt`（`UI-22`）、`ImportExportSettingsCard.kt`（`UI-22b`）、`ChecklistGeneralSettingsCard.kt`（`UI-22c`）、`ChecklistGeneralSettingsFieldComponents.kt`、`ChecklistLiveUpdateSection.kt`（頂部手動 60 分鐘即時動態操作區） |
| `input/` | 7 | `QuickInputBar.kt`（`UI-35`）、`QuickInputPlaceholderEditor.kt`、`QuickInputPlaceholderAnimator.kt`、`QuickInputVoiceButton.kt`、`QuickInputVoiceController.kt`、`ClipboardHelper.kt`、`TotalCheckQuickInputWiring.kt` |
| `speech/` | 7 | `OfflineSpeechController.kt`、`OfflineSpeechChecker.kt`、`OfflineSpeechDiagnostics.kt`、`OfflineSpeechLocaleMatcher.kt`、`OfflineSpeechModels.kt`、`OfflineSpeechSettingsCard.kt`、`OfflineSpeechDiagnosticsPanel.kt` |
| `reminder/` | 12 | `ReminderModalContent.kt`（`UI-42`）、`ReminderConfigContent.kt`、`ReminderConfigChips.kt`、`ReminderConfigSections.kt`、`ReminderLiveWindowSection.kt`（清單級提醒即時動態時段視窗開關與結束時間列）、`ReminderReliabilityComponents.kt`（含 API 36+ `Promoted Notifications` 狀態列）、`TactileDrumWheel.kt`（`UI-43`）、`SmartFourSlotTimeInput.kt`、`SmartTimeInputState.kt`、`CapsuleDatePickerOverlay.kt`（`[HOOK-05]`）、`SnoozeSliderTrack.kt`、`SnoozeOverlayContent.kt`（`UI-50` 介面） |
| `colorpicker/` | 4 | `ThemeColorPickerModal.kt`（`UI-47d`，Guard 3 唯一色盤白名單）、`ColorPickerState.kt`、`HsvColorControls.kt`、`MiniAppColorPreviewWindow.kt` |
| `tactile/` | 8 | `SlideOutCancelModifier.kt`（`ADR-09`）、`TactileButtons.kt`、`KeyboardFocusTracker.kt`、`TactileHaptics.kt`、`HapticWaveformCatalog.kt`、`TactileSounds.kt`、`SoundEffectCatalog.kt`（`[HOOK-06]`）、`MotionMath.kt` |
| `modal/` | 15 | `ScopedModalOverlay.kt`（`UI-37`）、`TotalCheckScopedModalWiring.kt`、`ModalPanelContainer.kt`、`ChecklistModalContent.kt`、`ChecklistActionModals.kt`（`UI-40`/`41`/`47b`）、`CreateChecklistModalContent.kt`（`UI-39`）、`CreateChecklistPreviewSection.kt`、`TagModalsContent.kt`（`UI-45`/`46`）、`LiquidTabBar.kt`（`UI-38`）、`LiquidFixedTagIconRow.kt`、`MoreTagIconsPopup.kt`、`TagPoolEditorSection.kt`、`TagIconCatalog.kt`、`LiveUpdateDiagnosticsModal.kt`（`UI-52` 隱藏診斷面板）、`LiveUpdateDiagnosticsSections.kt` |
| `settings/global/` | 7 | `GlobalSettingsModal.kt`（`UI-47c`）、`TotalCheckGlobalSettingsWiring.kt`、`GlobalPreferenceCards.kt`、`QuickAddNotificationSettingsCard.kt`（`UI-51` 通知列常駐快速新增設定卡）、`AppBackupSettingsCard.kt`、`AppBackupConfirmCard.kt`、`BackupSessionController.kt` |

### 3.2 資料、排程、即時動態與桌面小工具層（`app/src/main/kotlin/com/example/totalcheck/data/`，61 支，0 `ui.*` / 0 Compose）

| 子套件（相對於 `data/`） | 檔數 | 核心檔案與職責摘要 |
| :--- | :---: | :--- |
| `common/` | 2 | `CoroutineUtils.kt`（不吞 `CancellationException` 之 `runSuspendCatching`）、`PendingIntentRequestCodes.kt`（統一 32 位元位移編碼與 22 組 `kind` 號段） |
| `io/` | 1 | `DocumentUriReader.kt`（SAF 讀取與 `readUtf8StreamWithLimit` `2 MB` 上限防 OOM） |
| `liveupdate/` | 11 | `LiveSessionWindowMath.kt`（純 Kotlin 跨午夜時段計算）、`LiveSurfaceModels.kt`、`LiveSurfaceRenderer.kt`、`HyperIslandLiveRenderer.kt`、`Android16LiveUpdateRenderer.kt`、`LegacyOngoingLiveRenderer.kt`、`LiveSessionCoordinator.kt`、`QuickAddNotificationManager.kt`、`LiveNotificationActionReceiver.kt`、`AndroidLiveUpdateSyncPort.kt`、`LiveUpdatePocTester.kt` |
| `local/` | 8 | `AppDatabase.kt`（Room `v6` Singleton 與 5 支無損遷移鏈）、`ChecklistEntity.kt`、`CheckItemEntity.kt`、`ReminderEntity.kt`、`ItemStatusLogEntity.kt`、`ChecklistDao.kt`、`ReminderDao.kt`、`ItemStatusLogDao.kt` |
| `model/` | 1 | `TagCatalog.kt`（純 Kotlin 雙層標籤模型、`#list:` Token 與 JSON 編解碼） |
| `parser/` | 3 | `ChecklistTextParser.kt`、`ChecklistTransferCodec.kt`、`AppBackupCodec.kt`（0 `android.*` 純編解碼器） |
| `preferences/` | 5 | `UserPreferencesRepository.kt`、`UserPreferencesModels.kt`、`BackupPreferencesStore.kt`、`ChecklistDisplayConfig.kt`、`AppLanguage.kt` |
| `reminder/` | 8 | `ReminderScheduler.kt`、`ReminderFormatter.kt`、`ReminderReliabilityChecker.kt`、`NotificationHelper.kt`、`SnoozeOverlayContract.kt`、`BroadcastWakeLock.kt`、`ReminderBroadcastReceiver.kt`、`ReminderBootReceiver.kt` |
| `repository/` | 7 | `ChecklistRepository.kt`、`ChecklistBackupRepository.kt`、`ReminderRepository.kt`、`RepositoryPorts.kt`（含 `LiveUpdateSyncPort`）、`TagSyncHelper.kt`、`DefaultChecklistSeeder.kt`、`ItemStatusMutationHelper.kt` |
| `theme/` | 2 | `CorePaletteArgb.kt`、`ThemeColorMath.kt`（純 Kotlin WCAG ≥ 4.2 色盤推導引擎） |
| `widget/` | 13 | `DirectWidgetRenderer.kt`（唯一合法 API 31+ `setColorStateList` 閘控）、`GridWidgetRenderer.kt`、`GridWidgetTileBinder.kt`、`CounterBarWidgetRenderer.kt`、`WidgetRenderShared.kt`、`WidgetDisplayTextFormatter.kt`、`WidgetThemePalette.kt`、`WidgetSyncManager.kt`、`WidgetSnapshotStore.kt`、`WidgetActionProcessor.kt`、`TotalCheckWidgetReceiver.kt`、`TotalCheckCounterWidgetReceiver.kt`、`TotalCheckWidgetViewsService.kt` |

### 3.3 測試套件（`app/src/test/` & `app/src/androidTest/`，17 支，120 項純 JVM 單元測試）

| 檔案路徑 | 類型 | 職責摘要 |
| :--- | :---: | :--- |
| `app/src/test/kotlin/com/example/totalcheck/testutil/TestFakes.kt` / `TestMainPortFakes.kt` | 共用夾具（2 支） | 整併 In-Memory DAO、Preferences、Widget、Notification、Alarm 與 MainViewModel 介面替身（含 `FakeLiveUpdateSyncPort`） |
| `app/src/test/kotlin/com/example/totalcheck/data/io/DocumentUriReaderTest.kt` | JVM（3 tests） | 驗證 `readUtf8StreamWithLimit` 正常 UTF-8、剛好 2 MB 與超限拒絕邊界 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionWindowMathTest.kt` | JVM（6 tests） | 當日、跨午夜、起訖相等拒收、`AUTO_RESTORE`／單品排除與時區／DST 邊界 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinatorTest.kt` | JVM（8 tests） | 排程與手動上島、進度重繪、全勾完自動收島、`DISMISSED` 不重彈、過期防誤殺、開機恢復、清單刪除回退與三層路由降級 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveUpdatePocTesterTest.kt` | JVM（1 test） | Phase 0 雙通道 PoC 輔助契約驗證 |
| `app/src/test/kotlin/com/example/totalcheck/data/model/TagCatalogTest.kt` | JVM（8 tests） | 雙層標籤編解碼、名稱清洗、重名去重、上限截斷與異常 JSON 容錯 |
| `app/src/test/kotlin/com/example/totalcheck/data/theme/ThemeColorMathTest.kt` | JVM（8 tests） | Hex 邊界、HSV 往返精度與極端色碼亮暗模式 WCAG ≥ 4.2 推導驗證 |
| `app/src/test/kotlin/com/example/totalcheck/data/parser/ParserAndCodecTest.kt` | JVM（17 tests） | `ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec`（含 v5/v6 雙向相容）、`ChecklistDisplayConfig`、`HapticSettings` 與本機即時動態偏好容錯 |
| `app/src/test/kotlin/com/example/totalcheck/data/reminder/ReminderSchedulerAndFormatterTest.kt` | JVM（17 tests） | 固定 `ZoneId`／`Clock` 下跨午夜、DST、過去日期防呆、`scheduleSnooze` 下界鉗制、`PendingIntentRequestCodes` 22 組零碰撞與格式化 |
| `app/src/test/kotlin/com/example/totalcheck/data/repository/ChecklistRepositoryTest.kt` | JVM（15 tests） | 原位排序、`prependItemsToChecklist` 批次置頂、`runSuspendCatching`、`toggleItemChecked` 單交易原子性、標籤同步、`LiveUpdateSyncPort` 觸發與備份覆蓋／合併 |
| `app/src/test/kotlin/com/example/totalcheck/data/widget/WidgetFormatterAndSyncTest.kt` | JVM（10 tests） | 小工具序列化管線與回滾、實例隔離、`WidgetDisplayTextFormatter`、`buildWidgetReminderSummaries` 與 `SoundEffectCatalog` |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/MainViewModelAndStateTest.kt` | JVM（14 tests） | `SmartTimeInputState`、`ChecklistFilterState`、`TagFilterCoordinator` 補償回滾與 `MainViewModel` 細粒度狀態流（含手動上島防呆與常駐快速新增） |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/OptimisticOverlayStoreTest.kt` | JVM（4 tests） | `SerialMutationQueue` 與 `OptimisticOverlayStore` 序列化、樂觀合併、失敗回滾與自動修剪 |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/BackupTransferCoordinatorTest.kt` | JVM（4 tests） | 覆寫／合併模式、失敗不破窗、主執行緒重置順序與剪貼簿匯入／復原 |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/TotalCheckUiCoordinatorStateTest.kt` | JVM（6 tests） | `UiOverlayStateMachine` 多彈窗互斥、全域設定生命週期、`UI-51` 目標清單回退與 `UI-52` 活躍工作階段摘要排序 |
| `app/src/androidTest/kotlin/com/example/totalcheck/ui/main/MainScreenTest.kt` | 儀器冒煙測試 | 驗證啟動核心 `testTag` 元件樹、全域設定面板與可靠度／快速新增設定卡（通過 `assembleDebugAndroidTest`） |

### 3.4 治理文檔、自動化腳本與 CI（`docs/`、`scripts/` & `.github/`）

- **根目錄與 `docs/` 核心治理體系（8 份）**：`AGENTS.md`、`PROJECT_STATE.md`、`docs/ARCHITECTURE.md`（含 AI 單跳路由表）、`docs/DATA_CONTRACTS.md`、`docs/DECISIONS.md`、`docs/DESIGN_SYSTEM.md`、`docs/COMPONENTS.md`、`docs/PLAYBOOKS.md`（已完成之階段規格 `R1_SPEC.md`、`R2_SPEC.md` 已歸檔至 `docs/archive/`）。
- **`docs/` 按需參考葉節點（只讀擴充庫）**：`docs/skills/`（18 份 Compose 物理動效 `SKILL.md` + 3 份工程品質與安全技能 `jetpack-compose-performance`、`kotlin-coroutines-flows`、`android-intent-security` + `README.md`）、`docs/advanced-interaction-design/`、`docs/SOUND_EFFECTS_GUIDE.md`。
- **自動化守門與 CI**：`app/compose_stability.conf`（6 條 Compose 編譯器穩定性設定）、`scripts/verify-guards.ps1`（8 項跨平台靜態守門總檢腳本，Guard 3 遞迴掃描 `ui/main/**`、Guard 6 0 豁免債務）、`.github/workflows/ci.yml`（GitHub Actions `ubuntu-latest` CI）、`.github/workflows/release.yml`（Minor / Major `v*.*.0` Tag 自動簽名建置並發佈 GitHub Release）。

---

## 4. 下一步行動（Next Actions）

1. **[`v1.1.0` 正式版實機回歸追蹤]** 自 Google Drive 或 GitHub Release 安裝 `v1.1.0` 簽名 Release APK，持續觀察實機日常使用下的多清單操作流暢度、桌面小工具同步、離線提醒與單手延後浮層（`UI-50`）表現。
2. **[後續功能掛鉤評估]** 依實際使用需求評估 `[HOOK-02]`～`[HOOK-05]` 規劃優先序（項目左滑置底專屬動畫、多維度分類篩選、清點歷程統計視圖、自訂膠囊日曆）。
3. **[門面素材完善]** 補齊 `README.md` 實機操作截圖與深淺主題展示圖。
