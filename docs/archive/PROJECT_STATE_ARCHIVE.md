# TotalCheck 專案狀態歸檔 (`PROJECT_STATE_ARCHIVE.md`)

> 本檔歸檔自 `PROJECT_STATE.md` (M5 文件瘦身遷移, `2026-12-23`), 保存已完成里程碑之詳細 Phase Checklist (`v1.1.0` 與 `v1.2.0`) 與 `v1.2.0` 基準之詳細檔案及測試清單快照. 預設不於冷啟動讀取 (見 `AGENTS.md` §1).

---

## 1. `refactor/v1.1-codebase-overhaul` 重構進度 Checklist (`v1.1.0`)

- [x] **Phase 1 (架構層隔離與 Guard 6 清零)**: 拆分 `data/model/TagCatalog`, `data/theme/CorePaletteArgb` + `ThemeColorMath`, `data/reminder/SnoozeOverlayContract`, `data/io/DocumentUriReader`, 啟用 `app/compose_stability.conf`, Guard 6 白名單全數清零 (0 `[DEBT]`)
- [x] **Phase 2 (核心可靠性與併發加固)**: 小工具單通道序列化與異常回滾, 孤兒鍵清理, `SnoozeOverlayActivity` 重入 `sessionId` 重置, 過去日期防呆與時區 / 負值延後修復, 無重疊 `PendingIntent` 編碼, Room 交易完整性, 單次原子備份還原, 語音重試防競態, 音效 `@Synchronized` 與 R8 安全 `fileKey`, 頁籤動態擴容與設定輸入 `300ms` debounce
- [x] **Phase 3 (資料 / 小工具 / ViewModel 模組化與純 JVM DI)**: Phase 1 Max Mode 深度加固; 拆分 `ChecklistBackupRepository`, `ReminderRepository`, `RepositoryPorts`, 6 支小工具子模組, `OptimisticOverlayStore`, `TagFilterCoordinator`, `BackupTransferCoordinator`, `MainViewModelPorts` 與 4 組領域 `StateFlow` 切片; `ReminderScheduler` / `ReminderFormatter` 解鎖固定 `ZoneId` 注入
- [x] **Phase 4 (大型 UI 拆解 Batch A 與重組熱點消除)**: 拆解 `TotalCheckScreen`, `ExpandingChecklistTabBar`, `CapsuleProgressModule`, `ChecklistPageContent`, `StackedCardScrollLayout`, `CapsuleCheckItemRow`, `CapsuleCheckItemSubComponents`, 根除進度條 / 勾選 / 色彩過渡 / 3D 翻轉逐幀重組與 Placement O(N^2) 瓶頸
- [x] **Phase 5 (大型 UI 拆解 Batch B)**: 拆解 `InfoCardSettingsPanel` (`settings/infocard/`), `LiquidFixedTagIconRow`, `GlobalSettingsModal` (`settings/global/`), `OfflineSpeechSettingsCard`, `ReminderConfigContent` (含純 Kotlin `SmartTimeInputState`), `ThemeColorPickerModal` (快取漸層 `Brush` 零卡頓拖曳), `QuickInputBar`, `ScopedModalOverlay`, `SlideOutCancelModifier`, `SnoozeOverlayActivity` 與 `TactileHaptics`
- [x] **Phase 6 (測試擴充, 儀器測試修復與治理文件校正)**: 純 JVM 單元測試整併擴充至 7 支領域檔共 **82 tests (0 failures)**; 重寫 `MainScreenTest.kt` 並通過 `assembleDebugAndroidTest`; 同步校正 `ARCHITECTURE.md`, `COMPONENTS.md`, `DESIGN_SYSTEM.md`, `DECISIONS.md` 與 `PROJECT_STATE.md`
- [x] **Phase 7 (安全止血, 重組修復, 死碼大掃除與守門補漏)**: 抽出 `data/common/CoroutineUtils.kt` (`runSuspendCatching` 防吞取消) 與 `PendingIntentRequestCodes.kt`, 補齊 3 支背景 Receiver 例外防護, 修復備份覆寫主執行緒重置與 `toggleItemChecked` 單交易原子性; 消除 `UI-11` / `UI-24` 重組退化並刪除 `workspaceState`; 清除死碼 / 孤兒資源 / 2 組殘留字串 (三語系對齊 423 鍵), 補齊 `UI-12`/`UI-23` `testTag`, 補齊 Guard 3 `-Recurse` 與 `app/compose_stability.conf` 6 條規則
- [x] **Phase 8 (`ui/main/` 子套件重整, 破除循環, 大檔瘦身與補測)**: `ui/main/` 收斂至根目錄 17 檔 + 10 個功能子套件 (93 檔), 切斷全部 5 組跨檔雙向循環依賴, 13 組膨脹檔壓至 `<= 650` 行; 抽出共用 `testutil/TestFakes.kt` 並新增 `OptimisticOverlayStoreTest`, `BackupTransferCoordinatorTest`, `DocumentUriReaderTest`, `TotalCheckUiCoordinatorStateTest`, 純 JVM 測試擴充至 **96 tests (0 failures)**
- [x] **Phase 9 (治理文件零偏差對齊與 AI 單跳路由升級)**: 全面更新 6 份 `docs/*.md` (建立 12 功能域 AI 單跳路由表, 對齊 54 項元件路徑與 5 處 `testTag`, 升級 `DATA_CONTRACTS` `v1.0.1` 與位元位移編碼, 對齊 423 鍵與 6 條穩定性規則) 並同步更新 `PROJECT_STATE.md` 與 `AGENTS.md`
- [x] **正式封版 (`v1.1.0`)**: 歸檔 `R1_SPEC.md` 與 `R2_SPEC.md` 至 `docs/archive/`, 完成四處版號同步, 完整驗證矩陣, 以 `--no-ff` 合併回 `main`, 建立 `v1.1.0` Tag 並兩段式推送 `origin` 觸發自動化發版

---

## 2. `feat/v1.2-live-updates-notifications` 開發進度 Checklist (`v1.2.0`)

- [x] **Phase 0 (雙通道實機 PoC 與診斷入口)**: 核准純離線開源套件 `hyperisland_kit:0.4.5`, 宣告 `POST_PROMOTED_NOTIFICATIONS`, 新增隱藏長按 `UI-05` 診斷面板與 HyperOS 3 / Android 16 雙通道實機上島驗證
- [x] **Phase 1 (資料層, Room `v6`, IPC 與同步埠)**: `MIGRATION_5_6` (`liveUpdateEnabled`, `windowEndMinuteOfDay`), 純 Kotlin `LiveSessionWindowMath`, 備份雙向相容, 5 組新 IPC 號段 (`0x13`, `0x25`~`0x28`, PoC 移至 `0x2F`), 4 組本機 DataStore 鍵, `prependItemsToChecklist` 與 `LiveUpdateSyncPort`
- [x] **Phase 2 (雙軌通知基礎設施引擎)**: 三層策略渲染器 (`HyperIsland` -> `Android 16 Native` -> `Legacy`), `LiveSessionCoordinator` (`Mutex` + `45ms` 防抖), `QuickAddNotificationManager` (`0x30000001` + 顯式 `FLAG_MUTABLE` `RemoteInput`), `LiveNotificationActionReceiver` (Manifest + ProGuard `-keep`) 與排程 / 開機 / 小工具同步接線
- [x] **Phase 3A (ViewModel 與清單端即時動態互動)**: `MainViewModel` 細粒度 `liveUpdateState` 切片, `UI-42` 清單級提醒時段視窗設定, `UI-22c` 頂部 60 分鐘手動上島操作列與 Android 13+ 權限請求流
- [x] **Phase 3B (全域設定與診斷面板升級)**: `UI-47c` 新增常駐快速新增設定卡 (`UI-51`) 與 API 36+ `Promoted Notifications` 授權健檢列; 升級長按 `UI-05` 隱藏診斷面板 (`UI-52`, 含通道覆寫與活躍摘要); 三語系 517 鍵 100% 對齊
- [x] **Phase 4 (治理文件校正與實測 RC APK 分發)**: 校正 5 份 `docs/*.md` 分冊 (新增 `ADR-016`/`ADR-017`), 同步 `AGENTS.md` / `PROJECT_STATE.md`, 通過完整驗證矩陣與 Release R8 建置並上傳 RC APK 至 Google Drive 待實機驗收

---

## 3. 詳細檔案與測試清單快照 (`v1.2.0` 基準, 201 支 `.kt`)

### 3.1 應用入口, 主題與 `ui/main/` 根目錄 (25 支)

| 檔案路徑 (相對於 `com/example/totalcheck/`) | 職責摘要 |
| :--- | :--- |
| `MainActivity.kt` | 啟動入口, 冷啟動 `ThemeConfig?` 防閃爍, `MainViewModel.Factory` 注入 (含 `AndroidLiveUpdateSyncPort` 與 `MainLiveUpdatePort`), 透過 `TotalCheckActivityRoot` 統一語系 / 觸覺 / 音效 / Edge-to-Edge 與 Intent 導頁 |
| `ui/theme/` (5 支) | `Color.kt`, `Type.kt`, `Theme.kt` (三軌色彩與 `LocalReducedMotion`), `ThemeColorDerivation.kt`, `RadialThemeTransitionContainer.kt` (`0.6f` 降採樣多波次圓形轉場) |
| `ui/main/MainViewModel.kt` / `MainViewModelPorts.kt` / `MainViewModelHelpers.kt` | 暴露 4 組細粒度 `StateFlow` 切片 (`themeState`, `settingsState`, `reminderState`, `liveUpdateState`) 與核心工作區資料流, 搭配純介面, 輔助函式與預設適配層 |
| `ui/main/LiveUpdateViewModelCoordinator.kt` | 封裝手動啟動 / 結束即時動態, 空清單與全勾完防呆, 常駐快速新增與通道覆寫委派邏輯 |
| `ui/main/OptimisticOverlayStore.kt` | `SerialMutationQueue` FIFO 寫入佇列, 樂觀覆蓋層合併, 失敗回滾與 Room 追上自動修剪 |
| `ui/main/TagFilterCoordinator.kt` / `TagFeedbackHelper.kt` / `ChecklistFilterState.kt` | 雙層標籤池操作, 頂層 `UpdateTagOutcome` 與共用 Snackbar 提示, 篩選狀態與補償回滾 |
| `ui/main/BackupTransferCoordinator.kt` | 剪貼簿智慧匯入, 單清單匯出入與全量 JSON 備份還原協作 (覆寫成功後切回主執行緒重置 UI 狀態) |
| `ui/main/TotalCheckScreen.kt` / `TotalCheckActivityRoot.kt` | 主畫面根容器 (`UI-01`) 與 `MainActivity` / `SnoozeOverlayActivity` 共用主題 / 語系 / 感官根包裝 |
| `ui/main/TotalCheckUiCoordinatorState.kt` / `TotalCheckUiCoordinatorEffects.kt` / `UiOverlayStateMachine.kt` / `UiStatePrimitives.kt` | 彈窗與全域設定互斥純 Kotlin 狀態機, 副作用協調, 5 組 IME 避讓與跨子套件穩定原語 (`ImmutableList`, `ImmutableMap`, `FloatValueHolder`, `EditingDraftHolder`) |
| `ui/main/TopAppHeaderBar.kt` / `TotalCheckSnackbarHost.kt` / `SkeletonShimmer.kt` | 頂部標題列 (`UI-03`~`UI-06`, 長按 `UI-05` 開啟 `UI-52`), 底部提示條宿主 (`UI-36`) 與單時鐘啟動骨架屏 (`UI-02`) |
| `ui/main/SnoozeOverlayActivity.kt` | 獨立透明單手刻度延後浮層 Activity (`UI-50`, 強制保留於 `ui.main` 原套件; 介面委派至 `reminder/SnoozeOverlayContent.kt`) |

### 3.2 `ui/main/` 10 大功能子套件 (98 支)

| 子套件 (相對於 `ui/main/`) | 檔數 | 核心檔案與職責摘要 |
| :--- | :---: | :--- |
| `tabbar/` | 7 | `ExpandingChecklistTabBar.kt`, `ExpandingChecklistTabItem.kt`, `ExpandingTabAuxSlots.kt`, `ExpandingTabBarHost.kt`, `FloatingChecklistTagOverlay.kt`, `TabBarDragController.kt`, `TabBarReflowState.kt` (頁籤列 `UI-07`~`UI-10`, 拖曳排序與動態擴容) |
| `list/` | 18 | `ChecklistPageContent.kt`, `ChecklistPageSlotHost.kt`, `ChecklistPageCallbacks.kt`, `ChecklistPageItemSlot.kt`, `BidirectionalStackedCardList.kt` (`UI-23`), `StackedCardListState.kt`, `StackedCardReflowTracker.kt`, `StackedCardScrollLayout.kt`, `MagneticSpringPhysics.kt`, `InlineEditCenteringEffect.kt`, `ItemDragReorderController.kt`, `ItemMoveToBottomTransition.kt` (`HOOK-02`), `CapsuleCheckItemRow.kt`, `CapsuleCheckItemSubComponents.kt`, `CapsuleCheckItemVisualParts.kt`, `CapsuleItemInlineEditor.kt`, `CapsuleItemStatusFlipWindow.kt`, `HoldToDeleteGestureState.kt` |
| `infocard/` | 13 | `CapsuleProgressModule.kt` (`UI-11`), `InfoCardHoldExpandState.kt`, `ProgressSummaryContent.kt` (`UI-12`~`UI-18`), `MorphingResetCloseButton.kt`, `InfoCardSettingsPanel.kt` (`UI-19`), `InfoCardSettingsContract.kt`, `LiquidSettingsPageIndicator.kt` (`UI-20`), `TagScopeSettingsCard.kt` (`UI-21`), `ArchivedItemsSettingsCard.kt` (`UI-22`), `ImportExportSettingsCard.kt` (`UI-22b`), `ChecklistGeneralSettingsCard.kt` (`UI-22c`), `ChecklistGeneralSettingsFieldComponents.kt`, `ChecklistLiveUpdateSection.kt` |
| `input/` | 7 | `QuickInputBar.kt` (`UI-35`), `QuickInputPlaceholderEditor.kt`, `QuickInputPlaceholderAnimator.kt`, `QuickInputVoiceButton.kt`, `QuickInputVoiceController.kt`, `ClipboardHelper.kt`, `TotalCheckQuickInputWiring.kt` |
| `speech/` | 7 | `OfflineSpeechController.kt`, `OfflineSpeechChecker.kt`, `OfflineSpeechDiagnostics.kt`, `OfflineSpeechLocaleMatcher.kt`, `OfflineSpeechModels.kt`, `OfflineSpeechSettingsCard.kt`, `OfflineSpeechDiagnosticsPanel.kt` |
| `reminder/` | 12 | `ReminderModalContent.kt` (`UI-42`), `ReminderConfigContent.kt`, `ReminderConfigChips.kt`, `ReminderConfigSections.kt`, `ReminderLiveWindowSection.kt`, `ReminderReliabilityComponents.kt`, `TactileDrumWheel.kt` (`UI-43`), `SmartFourSlotTimeInput.kt`, `SmartTimeInputState.kt`, `CapsuleDatePickerOverlay.kt` (`HOOK-05`), `SnoozeSliderTrack.kt`, `SnoozeOverlayContent.kt` (`UI-50` 介面) |
| `colorpicker/` | 4 | `ThemeColorPickerModal.kt` (`UI-47d`, Guard 3 唯一色盤白名單), `ColorPickerState.kt`, `HsvColorControls.kt`, `MiniAppColorPreviewWindow.kt` |
| `tactile/` | 8 | `SlideOutCancelModifier.kt` (`ADR-009`), `TactileButtons.kt`, `KeyboardFocusTracker.kt`, `TactileHaptics.kt`, `HapticWaveformCatalog.kt`, `TactileSounds.kt`, `SoundEffectCatalog.kt` (`HOOK-06`), `MotionMath.kt` |
| `modal/` | 15 | `ScopedModalOverlay.kt` (`UI-37`), `TotalCheckScopedModalWiring.kt`, `ModalPanelContainer.kt`, `ChecklistModalContent.kt`, `ChecklistActionModals.kt` (`UI-40`/`41`/`47b`), `CreateChecklistModalContent.kt` (`UI-39`), `CreateChecklistPreviewSection.kt`, `TagModalsContent.kt` (`UI-45`/`46`), `LiquidTabBar.kt` (`UI-38`), `LiquidFixedTagIconRow.kt`, `MoreTagIconsPopup.kt`, `TagPoolEditorSection.kt`, `TagIconCatalog.kt`, `LiveUpdateDiagnosticsModal.kt` (`UI-52`), `LiveUpdateDiagnosticsSections.kt` |
| `settings/global/` | 7 | `GlobalSettingsModal.kt` (`UI-47c`), `TotalCheckGlobalSettingsWiring.kt`, `GlobalPreferenceCards.kt`, `QuickAddNotificationSettingsCard.kt` (`UI-51`), `AppBackupSettingsCard.kt`, `AppBackupConfirmCard.kt`, `BackupSessionController.kt` |

### 3.3 資料, 排程, 即時動態與桌面小工具層 (`data/`, 61 支)

| 子套件 (相對於 `data/`) | 檔數 | 核心檔案與職責摘要 |
| :--- | :---: | :--- |
| `common/` | 2 | `CoroutineUtils.kt` (`runSuspendCatching`), `PendingIntentRequestCodes.kt` (32 位元位移編碼與 22 組 `kind` 號段) |
| `io/` | 1 | `DocumentUriReader.kt` (SAF 讀取與 `readUtf8StreamWithLimit` `2 MB` 上限防 OOM) |
| `liveupdate/` | 11 | `LiveSessionWindowMath.kt`, `LiveSurfaceModels.kt`, `LiveSurfaceRenderer.kt`, `HyperIslandLiveRenderer.kt`, `Android16LiveUpdateRenderer.kt`, `LegacyOngoingLiveRenderer.kt`, `LiveSessionCoordinator.kt`, `QuickAddNotificationManager.kt`, `LiveNotificationActionReceiver.kt`, `AndroidLiveUpdateSyncPort.kt`, `LiveUpdatePocTester.kt` |
| `local/` | 8 | `AppDatabase.kt` (Room `v6` Singleton 與 5 支無損遷移鏈), `ChecklistEntity.kt`, `CheckItemEntity.kt`, `ReminderEntity.kt`, `ItemStatusLogEntity.kt`, `ChecklistDao.kt`, `ReminderDao.kt`, `ItemStatusLogDao.kt` |
| `model/` | 1 | `TagCatalog.kt` (純 Kotlin 雙層標籤模型, `#list:` Token 與 JSON 編解碼) |
| `parser/` | 3 | `ChecklistTextParser.kt`, `ChecklistTransferCodec.kt`, `AppBackupCodec.kt` (0 `android.*` 純編解碼器) |
| `preferences/` | 5 | `UserPreferencesRepository.kt`, `UserPreferencesModels.kt`, `BackupPreferencesStore.kt`, `ChecklistDisplayConfig.kt`, `AppLanguage.kt` |
| `reminder/` | 8 | `ReminderScheduler.kt`, `ReminderFormatter.kt`, `ReminderReliabilityChecker.kt`, `NotificationHelper.kt`, `SnoozeOverlayContract.kt`, `BroadcastWakeLock.kt`, `ReminderBroadcastReceiver.kt`, `ReminderBootReceiver.kt` |
| `repository/` | 7 | `ChecklistRepository.kt`, `ChecklistBackupRepository.kt`, `ReminderRepository.kt`, `RepositoryPorts.kt` (含 `LiveUpdateSyncPort`), `TagSyncHelper.kt`, `DefaultChecklistSeeder.kt`, `ItemStatusMutationHelper.kt` |
| `theme/` | 2 | `CorePaletteArgb.kt`, `ThemeColorMath.kt` (純 Kotlin WCAG >= 4.2 色盤推導引擎) |
| `widget/` | 13 | `DirectWidgetRenderer.kt` (唯一合法 API 31+ `setColorStateList` 閘控), `GridWidgetRenderer.kt`, `GridWidgetTileBinder.kt`, `CounterBarWidgetRenderer.kt`, `WidgetRenderShared.kt`, `WidgetDisplayTextFormatter.kt`, `WidgetThemePalette.kt`, `WidgetSyncManager.kt`, `WidgetSnapshotStore.kt`, `WidgetActionProcessor.kt`, `TotalCheckWidgetReceiver.kt`, `TotalCheckCounterWidgetReceiver.kt`, `TotalCheckWidgetViewsService.kt` |

### 3.4 測試套件快照 (17 支, 120 項純 JVM 單元測試)

| 檔案路徑 | 類型 | 職責摘要 |
| :--- | :---: | :--- |
| `app/src/test/kotlin/com/example/totalcheck/testutil/TestFakes.kt` / `TestMainPortFakes.kt` | 共用夾具 (2 支) | 整併 In-Memory DAO, Preferences, Widget, Notification, Alarm 與 MainViewModel 介面替身 (含 `FakeLiveUpdateSyncPort`) |
| `app/src/test/kotlin/com/example/totalcheck/data/io/DocumentUriReaderTest.kt` | JVM (3 tests) | 驗證 `readUtf8StreamWithLimit` 正常 UTF-8, 剛好 2 MB 與超限拒絕邊界 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionWindowMathTest.kt` | JVM (6 tests) | 當日, 跨午夜, 起訖相等拒收, `AUTO_RESTORE` / 單品排除與時區 / DST 邊界 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinatorTest.kt` | JVM (8 tests) | 排程與手動上島, 進度重繪, 全勾完自動收島, `DISMISSED` 不重彈, 過期防誤殺, 開機恢復, 清單刪除回退與三層路由降級 |
| `app/src/test/kotlin/com/example/totalcheck/data/liveupdate/LiveUpdatePocTesterTest.kt` | JVM (1 test) | Phase 0 雙通道 PoC 輔助契約驗證 |
| `app/src/test/kotlin/com/example/totalcheck/data/model/TagCatalogTest.kt` | JVM (8 tests) | 雙層標籤編解碼, 名稱清洗, 重名去重, 上限截斷與異常 JSON 容錯 |
| `app/src/test/kotlin/com/example/totalcheck/data/theme/ThemeColorMathTest.kt` | JVM (8 tests) | Hex 邊界, HSV 往返精度與極端色碼亮暗模式 WCAG >= 4.2 推導驗證 |
| `app/src/test/kotlin/com/example/totalcheck/data/parser/ParserAndCodecTest.kt` | JVM (17 tests) | `ChecklistTextParser`, `ChecklistTransferCodec`, `AppBackupCodec` (含 v5/v6 雙向相容), `ChecklistDisplayConfig`, `HapticSettings` 與本機即時動態偏好容錯 |
| `app/src/test/kotlin/com/example/totalcheck/data/reminder/ReminderSchedulerAndFormatterTest.kt` | JVM (17 tests) | 固定 `ZoneId` / `Clock` 下跨午夜, DST, 過去日期防呆, `scheduleSnooze` 下界鉗制, `PendingIntentRequestCodes` 22 組零碰撞與格式化 |
| `app/src/test/kotlin/com/example/totalcheck/data/repository/ChecklistRepositoryTest.kt` | JVM (15 tests) | 原位排序, `prependItemsToChecklist` 批次置頂, `runSuspendCatching`, `toggleItemChecked` 單交易原子性, 標籤同步, `LiveUpdateSyncPort` 觸發與備份覆蓋 / 合併 |
| `app/src/test/kotlin/com/example/totalcheck/data/widget/WidgetFormatterAndSyncTest.kt` | JVM (10 tests) | 小工具序列化管線與回滾, 實例隔離, `WidgetDisplayTextFormatter`, `buildWidgetReminderSummaries` 與 `SoundEffectCatalog` |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/MainViewModelAndStateTest.kt` | JVM (14 tests) | `SmartTimeInputState`, `ChecklistFilterState`, `TagFilterCoordinator` 補償回滾與 `MainViewModel` 細粒度狀態流 (含手動上島防呆與常駐快速新增) |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/OptimisticOverlayStoreTest.kt` | JVM (4 tests) | `SerialMutationQueue` 與 `OptimisticOverlayStore` 序列化, 樂觀合併, 失敗回滾與自動修剪 |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/BackupTransferCoordinatorTest.kt` | JVM (4 tests) | 覆寫 / 合併模式, 失敗不破窗, 主執行緒重置順序與剪貼簿匯入 / 復原 |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/TotalCheckUiCoordinatorStateTest.kt` | JVM (6 tests) | `UiOverlayStateMachine` 多彈窗互斥, 全域設定生命週期, `UI-51` 目標清單回退與 `UI-52` 活躍工作階段摘要排序 |
| `app/src/androidTest/kotlin/com/example/totalcheck/ui/main/MainScreenTest.kt` | 儀器冒煙測試 | 驗證啟動核心 `testTag` 元件樹, 全域設定面板與可靠度 / 快速新增設定卡 (通過 `assembleDebugAndroidTest`) |
