# TotalCheck — AI 開發最佳化與深度收斂規格書（`R2_SPEC.md`）

> **文件狀態**：已拍板定案｜**延續基準**：`v1.0.1`（`versionCode = 10001`）＋ `R1_SPEC.md` Phase 1 至 Phase 6 完成態（`82 tests, 0 failures`，Guard 6 0 債務）
> **工作分支**：延續 `refactor/v1.1-codebase-overhaul`（本規格書涵蓋 Phase 7 至 Phase 9，**不預設於 Phase 9 進行 `v1.1.0` 封版、不改版號、不合併回 `'main'`、不打 Tag**）
> **核心目標**：消除健檢揭露之隱藏併發／崩潰／重組退化與死碼債務，並將專案目錄與模組結構重整為**最適合 AI Studio 與本地 Agent 開發**的低噪音、無循環依賴架構。

---

## 1. 整體目標與量化驗收指標

| 面向 | Phase 6 完成態基準 | Phase 9 完成態目標 |
| :--- | :--- | :--- |
| **併發、協程與崩潰安全** | 19 處 `suspend` 內 `runCatching` 吞沒取消；3 支 Receiver 缺 `CoroutineExceptionHandler`；備份覆寫跨執行緒操作非同步安全 `HashMap` | **0 處吞沒 `CancellationException`**；全 Receiver 具異常防護；備份狀態重置於成功後回主執行緒執行 |
| **靜態守門與穩定性** | Guard 3 漏掃 `'ui/main/settings/**'`（缺 `-Recurse`）；`'app/compose_stability.conf'` 漏列 `ReminderReliabilityStatus` 與 `data.parser.*` | Guard 3 全遞迴掃描（含全部子套件）；穩定性設定補齊；消除**清單資訊卡（`UI-11`）**與**項目卡片（`UI-24`）**重組退化 |
| **死碼、重複邏輯與孤兒資源** | 約 500+ 行零呼叫死碼、4 支孤兒資源、3 組未用色鍵、2 組未用保留字串、6 處重複樣板與 11 處冗餘 FQN | **全數清除並收斂**；三語系對齊至 **423 鍵**（`420 <string> + 3 <string-array>`，0 差集） |
| **AI Studio 目錄適配度** | `'ui/main/'` 根目錄堆放 **74 支 `.kt` 檔**；存在 **5 組跨檔雙向循環依賴**；主程式仍有 9 檔 > 800 行 | `'ui/main/'` 根目錄收斂至 **~12 檔**＋9 個功能子套件；**0 組跨檔雙向循環依賴**；非高度內聚大檔均壓在 650 行以下 |
| **測試品質與覆蓋率** | 82 tests，兩支大測試檔內嵌 ~830 行重複 Fake；缺備份協調器與 2 MB 檔案上限測試 | 抽出共用 `'TestFakes.kt'`；補齊高風險純 JVM 測試（**95+ tests, 0 failures**，零新增依賴） |
| **治理文檔與實碼一致性** | 存在 12 處偏差（含 5 處 `testTag` 落差與過時 `'docs/DATA_CONTRACTS.md'`） | **0 偏差**，並於 `'docs/ARCHITECTURE.md'` 建立「功能域 → 子套件」AI 單跳路由表 |

---

## 2. 階段推進路線（Phase 7 → Phase 8 → Phase 9）

為確保 Git 歷史可追蹤（`git log --follow`）且 Diff 易於審閱，嚴格區分「行為修補與死碼清理（Phase 7）」、「純目錄分層與模組瘦身（Phase 8）」與「治理文檔零偏差對齊（Phase 9）」：

```text
[refactor/v1.1-codebase-overhaul @ Phase 6 完成態]
      │
      ▼
┌──────────────────────────────────────────────────────────────┐
│ Phase 7：安全止血、重組修復、死碼大掃除與 Guard 3 補漏        │ ← AI Studio + 本機補組態
├──────────────────────────────────────────────────────────────┤
│ Phase 8：ui/main/ 9 子套件重整、破除循環依賴、大檔瘦身與補測  │ ← AI Studio + 本機驗證
├──────────────────────────────────────────────────────────────┤
│ Phase 9：治理文檔零偏差對齊、AI 單跳路由升級與總體複檢        │ ← AI Studio + 本機同步
└──────────────────────────────────────────────────────────────┘
      │
      ▼  停在開發分支，待使用者拍板後再另行執行 v1.1.0 封板發版
```

| 階段 | 核心目標 | 派工方式 | 關鍵驗收門檻 |
| :--- | :--- | :--- | :--- |
| **Phase 7** | 協程安全、重組修復、清除死碼與孤兒資源、補 `testTag` 與 Guard 3 `-Recurse` | AI Studio（`app/src/`）→ 本機補 `'verify-guards.ps1'` 與 `'compose_stability.conf'` | 0 取消吞沒、0 死碼、三語系 423 鍵 0 差集、82+ tests 全綠 |
| **Phase 8** | `'ui/main/'` 9 子套件分層、破除 5 組循環依賴、剩餘大檔瘦身、共用測試 Fake 與補測 | AI Studio（`app/src/`）→ 本機驗證與 Release APK 上傳 | `'ui/main/'` 根目錄 ~12 檔、0 雙向循環、95+ tests 全綠 |
| **Phase 9** | 修正 12 處文檔偏差、建立 AI 路由表、同步 `'PROJECT_STATE.md'` 與最終驗證 | AI Studio（`docs/`）→ 本機同步 `'PROJECT_STATE.md'` 與總檢 | Guard 1–8 全綠、文檔與實碼 100% 一致（不改版號不封板） |

---

## 3. Phase 7 詳細修改規格：安全止血、重組修復、死碼清除與守門補漏

* **核心原則**：本階段**不搬動目錄結構**，先確保既有程式碼在安全性、穩定性與潔淨度上達到零缺陷。
* **已拍板決策落實**：
  - 直接刪除生產 UI 未消費之 `MainViewModel.workspaceState`，單元測試改測實戰 UI 消費之切片。
  - 一併移除零呼叫之 `TactileFilterChip` 與 2 組 `[HOOK-01]` 殘留保留字串（三語系同步對齊 423 鍵）。
  - 實碼補上 `progress_summary_text`（`UI-12`）與 `checklist_items_list`（`UI-23`）之 `testTag`。

### 3.1 P0 併發、協程取消與崩潰邊界修補
1. **修復備份覆寫執行緒競態與失敗破窗（`'ui/main/BackupTransferCoordinator.kt'`）**：
   - 將 `onOverwriteResetState()` 移至 `importAppBackupOverwrite` **成功完成之後**，並透過 `withContext(Dispatchers.Main.immediate)`（或主執行緒回呼）執行，避免在 IO 執行緒操作 `'TagFilterCoordinator.kt'` 之非同步安全 `HashMap`，並防止資料庫覆寫失敗時提前破壞當前 UI 狀態。
2. **補齊背景 Receiver 異常防護**：
   - 為 `'data/reminder/ReminderBroadcastReceiver.kt'`（`receiverScope`）、`'data/widget/TotalCheckWidgetReceiver.kt'`（`coldScope`）、`'data/widget/TotalCheckCounterWidgetReceiver.kt'`（`coldScope`）補上 `CoroutineExceptionHandler`。
3. **全面根除 `suspend` 內 `runCatching` 吞沒 `CancellationException`（19 處）**：
   - 新增共用 `inline fun <T> runSuspendCatching(block: () -> T): Result<T>`（遇 `CancellationException` 立即重拋），替換 `'ChecklistRepository.kt'`（9 處）、`'ReminderRepository.kt'`（1 處）、`'ChecklistBackupRepository.kt'`（4 處）、`'WidgetActionProcessor.kt'`（1 處）、`'WidgetSnapshotStore.kt'`（3 處）與 `'SnoozeOverlayActivity.kt'`（1 處）。
4. **交易與背景排程細節修補**：
   - `'ChecklistRepository.kt'`：`toggleItemChecked` 改於 `withTransaction` 內讀取最新項目再寫入，消除 TOCTOU 競態；為 `restoreItem` 與 `restoreCheckedStates` 補註是否寫入 `ItemStatusLogEntity` 之明確契約。
   - `'ReminderBroadcastReceiver.kt'`：移除 `checkAllChecklistItems` 與 `setItemChecked` 後多餘的 `syncWidgetsNow()`，消除雙重小工具同步。
   - `'ReminderScheduler.kt'`：`scheduleSnooze` 內建 `delayMinutes.coerceAtLeast(1)` 下界防呆。

### 3.2 Compose 重組退化與穩定性補齊
1. **修復穩定包裝器拆箱退化（`'ChecklistPageContent.kt'` / `'TotalCheckModalWiring.kt'`）**：
   - `'ChecklistPageContent.kt'` 保留 `ImmutableList` 透傳至**清單資訊卡（`UI-11`）**與**項目卡片（`UI-24`）**，不再立刻解箱回原生 `List`；將傳遞給資訊卡與項目卡片的 15+ 個 Callback 以 `remember` 穩定化。
   - `'TotalCheckModalWiring.kt'` 傳給**底部快速輸入列（`UI-35`）**的 `supportByKey` 與傳給**彈窗遮罩宿主（`UI-37`）**的集合參數改以穩定包裝器傳遞。
2. **補齊穩定性宣告（AI Studio + 本機）**：
   - AI Studio 為 `'SmartTimeInputState.kt'` 與 `'settings/global/BackupSessionController.kt'`（`PendingBackupReview`）補上 `@Immutable`。
   - 本機於 `'app/compose_stability.conf'` 補列 `com.example.totalcheck.data.reminder.ReminderReliabilityStatus` 與 `com.example.totalcheck.data.parser.*`。

### 3.3 死碼、重複邏輯、孤兒資源與 `testTag` 清理
1. **刪除零呼叫死碼與過時流**：
   - `'SlideOutCancelModifier.kt'`：`expandingTabSlideOutCancel`（200 行）。
   - `'UserPreferencesRepository.kt'`：`removeChecklistDisplayConfig`、`replaceAllGlobalTags`、`replaceAllChecklistTagPools`、`replaceAllChecklistDisplayConfigs`、`applyBackupPreferences`（125 行）。
   - `'StackedCardListState.kt'`：`scrollToCenterItem`、`computeMinimalScrollForEditVisibility`（79 行）。
   - `'ReminderRepository.kt'` 與 `'ChecklistRepository.kt'`：`QuickReminderResult`、`scheduleQuickReminderIn15Min`；將 `ReminderRepository.undoQuickReminder` 改為 `private`。
   - `'DirectWidgetRenderer.kt'`：單參數重載 `renderAll(context)`。
   - `'TactileButtons.kt'`：`TactileFilterChip`（66 行）。
   - `'MainViewModel.kt'`：刪除 `isDarkMode`、`useDynamicColor` 與 `workspaceState`（並同步改寫 `'MainViewModelAndStateTest.kt'` 改測 UI 實戰切片）；將 `reminders` 改為 `private`。
   - `'CreateChecklistModalContent.kt'`：刪除 `LoadedDocument` 與 `readImportDocumentFromUri` 空轉包裝層。
   - `'RadialThemeTransitionContainer.kt'`：刪除未用 `graphicsLayer` import；清理全專案 11 處冗餘 FQN 與 6 檔 8 處舊 `[INV-XX]` 註解（改為 `ADR-XX`）。
2. **清除孤兒資源與殘留字串**：
   - 刪除 `'res/drawable/widget_pill_tertiary_container.xml'`、`'res/drawable/widget_progress_done.xml'`、`'res/xml/backup_rules.xml'`、`'res/xml/data_extraction_rules.xml'`。
   - 刪除 `'res/values/widget_colors.xml'` 之 `widget_on_tertiary_container` 與 `'res/values/widget_dynamic_colors.xml'` 之 `widget_dyn_dark_error_container`、`widget_dyn_light_error_container`。
   - 三語系 `'strings.xml'` 同步刪除 `a11y_edit_card_layout_reserved`、`snackbar_edit_card_layout_reserved`（對齊 423 鍵）。
3. **收斂 6 處跨檔重複樣板**：
   - 抽出 `'data/reminder/BroadcastWakeLock.kt'`（`withBroadcastWakeLock`）、`'data/PendingIntentRequestCodes.kt'`（集中 3 處 `encodeRequestCode`）、`'ui/main/TotalCheckActivityRoot.kt'`（共用 `MainActivity` 與 `SnoozeOverlayActivity` 根容器）、`'ui/main/TagFeedbackHelper.kt'`（共用 `UpdateTagOutcome` 提示分支）、`'ui/main/MotionMath.kt'`（將 `smoothstep` 移出 `'LiquidFixedTagIconRow.kt'`）；收斂 `'BackupTransferCoordinator.kt'`、`'ChecklistBackupRepository.kt'` 與 `'UserPreferencesRepository.kt'` 內部重複寫入迴圈。
4. **補齊實碼 `testTag`**：
   - 於**資訊卡進度摘要（`UI-12`）**補上 `Modifier.testTag("progress_summary_text")`。
   - 於**項目堆疊列表（`UI-23`）**補上 `Modifier.testTag("checklist_items_list")`。
5. **本機修補 Guard 3 守門盲區**：
   - `'scripts/verify-guards.ps1:117'` 補上 `-Recurse` 並更新腳本頂部 Guard 6 過時註解。

---

## 4. Phase 8 詳細修改規格：AI Studio 最佳目錄結構、破除循環與大檔瘦身

* **核心原則**：不拆 Gradle 多模組，透過高內聚子套件將 `'ui/main/'` 根目錄由 74 檔壓縮至 ~12 檔，消除全部 5 組跨檔循環依賴，並將剩餘偏膨脹檔案拆至 650 行以下。

### 4.1 `'ui/main/'` 9 大功能子套件分層架構
* **`'ui/main/'` 根目錄（~12 檔，入口與頂層協調）**：
  - `MainViewModel.kt`、`TotalCheckScreen.kt`、`TotalCheckModalWiring.kt`（拆為 2 檔）、`TotalCheckUiCoordinatorState.kt`、`TopAppHeaderBar.kt`、`TotalCheckSnackbarHost.kt`、`TotalCheckFeedbackCoordinator.kt`、`SkeletonShimmer.kt`、`OptimisticOverlayStore.kt`、`TagFilterCoordinator.kt`、`BackupTransferCoordinator.kt`、`TotalCheckActivityRoot.kt`、`SnoozeOverlayActivity.kt`（**強制保留原套件**，避免異動 `'AndroidManifest.xml'`、`'SnoozeOverlayContract.kt'` 與 `'app/proguard-rules.pro'`）。
* **9 個功能子套件（外加既有 `'settings/global/'`）**：
  1. `'ui/main/tabbar/'`：頁籤列、頁籤元件、拖曳控制器、Reflow 狀態機（`UI-07`～`UI-10`）。
  2. `'ui/main/list/'`：單清單頁內容、堆疊列表、物理引擎、項目卡片、行內編輯、長按刪除環、3D 狀態翻轉窗（`UI-23`～`UI-34`）。
  3. `'ui/main/infocard/'`：整併**清單資訊卡（`UI-11`～`UI-18`）**與原 `'settings/infocard/'` 4 張設定卡（`UI-19`～`UI-22c`），消除跨層分裂。
  4. `'ui/main/input/'`：**底部快速輸入列（`UI-35`）**、提示編輯器、語音按鈕、剪貼簿工具。
  5. `'ui/main/speech/'`：離線語音控制器、服務探測器、診斷控制器與診斷面板。
  6. `'ui/main/reminder/'`：提醒排程彈窗、3D 時間滾輪、4 格直輸、膠囊日曆、可靠度元件與 `SnoozeSliderTrack`（`UI-42`～`UI-44`、`UI-50` 滑桿）。
  7. `'ui/main/colorpicker/'`：**自訂應用程式色彩彈窗（`UI-47d`）**、狀態機、HSV 控制與迷你預覽窗（須確認 Guard 3 白名單路徑對齊 `'ThemeColorPickerModal.kt'`）。
  8. `'ui/main/tactile/'`：按壓滑出取消修飾符、觸覺按鈕、觸覺／音效引擎與目錄、動效常數與 `MotionMath`。
  9. `'ui/main/modal/'`：**彈窗遮罩宿主（`UI-37`）**、液態分頁列（`UI-38`）、新增／改名／刪除／遷移／標籤彈窗、標籤池編輯器與圖示目錄（`UI-39`～`UI-47b`）。

### 4.2 切斷 5 組跨檔雙向循環依賴（0 2-Cycle）
1. `ChecklistPageContent` ↔ `InlineEditCenteringEffect`：抽離共享狀態契約或改由 `ChecklistPageContent` 單向注入回呼。
2. `ExpandingChecklistTabItem` ↔ `TabBarDragController`：將 `FloatingChecklistTagOverlay` 獨立或反轉依賴由主頁籤列組裝。
3. `InfoCardSettingsPanel` ↔ `LiquidSettingsPageIndicator`：共享頁數／色系常數抽至 `InfoCardSettingsContract.kt`。
4. `MainViewModel` ↔ `TagFilterCoordinator`：將 `TagFilterCoordinator` 所需狀態型別獨立，移除對 `MainViewModel` 之反向依賴。
5. `OfflineSpeechController` ↔ `OfflineSpeechDiagnostics`：將共用服務快照與錯誤分類抽至 `OfflineSpeechModels.kt`。

### 4.3 剩餘偏膨脹大檔精準瘦身（目標 < 650 行）
* **資料與小工具層**：
  - `'UserPreferencesRepository.kt'`：拆離設定資料類（`PreferencesModels.kt`）與備份讀寫正規化（`PreferencesBackupStore.kt`）。
  - `'ChecklistRepository.kt'`：拆離批次標籤同步（`ChecklistTagSyncHelper.kt`）與初始種子資料（`DefaultChecklistSeeder.kt`）。
  - `'GridWidgetRenderer.kt'`：拆離多欄格子綁定與頂欄／空態外框渲染。
* **UI 層**：
  - 依健檢建議精準拆解 `QuickInputBar.kt`、`ChecklistPageContent.kt`、`OfflineSpeechController.kt`、`ReminderConfigContent.kt`、`ChecklistGeneralSettingsCard.kt`、`TotalCheckUiCoordinatorState.kt`、`TotalCheckModalWiring.kt`、`CapsuleCheckItemRow.kt`、`AppBackupSettingsCard.kt`、`CreateChecklistModalContent.kt`、`LiquidFixedTagIconRow.kt`。
  - **保留合理內聚檔不強拆**：`BidirectionalStackedCardList.kt`、`SoundEffectCatalog.kt`、`SkeletonShimmer.kt`、`OptimisticOverlayStore.kt`。

### 4.4 測試夾具共用與高風險純 JVM 補測（零新增依賴）
* 抽出 `'app/src/test/kotlin/com/example/totalcheck/TestFakes.kt'` 統一管理 In-Memory DAO / Preferences Fake，消除 `'MainViewModelAndStateTest.kt'` 與 `'ChecklistRepositoryTest.kt'` 約 800 行重複程式碼。
* 新增純 JVM 單元測試覆蓋：`BackupTransferCoordinator`（覆寫／合併失敗回滾與主執行緒安全）、`DocumentUriReader`（`2 MB` 位元組與字元上限，採純輸入流輔助可測化）與 `TotalCheckUiCoordinatorState`（多彈窗互斥與狀態重置）。
* *(註：因零新增依賴紅線，不於純 JVM 強寫 Room SQLite 遷移測試。)*

---

## 5. Phase 9 詳細修改規格：治理文檔零偏差對齊與 AI 路由升級（不封板）

* **本階段不修改任何版號（維持 `v1.0.1` / `10001`）、不填寫 `'CHANGELOG.md'` `1.1.0`、不合併回 `'main'`、不打 Tag**。
* **全量修正 12 處文檔偏差**：
  1. `'docs/DATA_CONTRACTS.md'`：更新頂部基準版本至 `v1.0.1`；將 §3 舊版十進位 `RequestCode` 更新為位元位移編碼表（對齊 `'PendingIntentRequestCodes.kt'` 與 `'docs/PLAYBOOKS.md'`）。
  2. `'docs/COMPONENTS.md'`：更新全 54 項正式 UI 元件之「所在原始檔」至 Phase 8 的 9 子套件路徑；對齊 `UI-28`/`UI-29`（`reminder_item_button_<id>`）與 `UI-37`（`modal_scrim`）`testTag`，確認 `progress_summary_text` 與 `checklist_items_list` 與實碼 100% 一致；移除已刪除之 `TactileFilterChip`。
  3. `'docs/ARCHITECTURE.md'`：更新 Package 分層矩陣納入 9 個 UI 子套件，並**新增「功能域 → 子套件」AI 單跳路由表**，讓新視窗 AI 不需掃描全目錄即可精準定位。
  4. `'docs/DESIGN_SYSTEM.md'`：更新 Guard 3 全遞迴說明、補齊 `'app/compose_stability.conf'` 完整項目、移除 `TactileFilterChip` 條目、更新三語系基準為 423 鍵。
  5. `'docs/DECISIONS.md'`：更新 `ADR-15` 標題與內文鍵數口徑（`423 鍵：420 <string> + 3 <string-array>`）及各條 ADR 對應程式碼路徑。
  6. `'PROJECT_STATE.md'`（本機更新）：修正 `[HOOK-02]` 介面名稱為 `ItemMoveToBottomTransitionSpec`、修正 `'StackedCardScrollLayout.kt'` 描述、移除 `workspaceState` 過時描述、更新最新 `.kt` 檔數、單元測試總數與 9 子套件檔案索引。
  7. `'AGENTS.md'`（本機微調）：同步最新三語系鍵數（423 鍵）、單元測試實測基準與子套件路徑說明。

---

## 6. 跨平台分工與 AI Studio 派工強制聲明

* **AI Studio 專責**：`'app/src/'` 程式碼修補、重構、搬檔、單元測試與 `'docs/'` 分冊更新（經 `[aistudio-plan-relay](slashCommand;aistudio-plan-relay)` 白名單回流）。
* **本地 Antigravity 專責**：`'scripts/verify-guards.ps1'`、`'app/compose_stability.conf'`、`'PROJECT_STATE.md'`、`'AGENTS.md'`、總驗證（`verify-guards.ps1` + `testDebugUnitTest` + `assembleDebugAndroidTest`）、原子提交與 Release APK 上傳 Google Drive（無連線手機，略過 `installDebug` 與 `adb`）。
* **AI Studio 派工必附聲明**：
  > **平台與環境強制聲明**
  > 本專案為原生 Android 應用程式：使用 Kotlin + Jetpack Compose (Material 3) + 原生 RemoteViews XML 桌面小工具 + Room + DataStore
  > 非 Web 專案警告：雖然此 AI Studio 視窗未選取 Android 模板，但嚴禁建立任何 Web 檔案或試圖啟動 Web 預覽。
