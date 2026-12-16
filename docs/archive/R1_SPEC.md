# TotalCheck — `v1.1.0` 全面修補與重構優化規格書（`R1_SPEC.md`）

> **文件狀態**：已拍板定案｜**基準版本**：`v1.0.1`（`versionCode = 10001`）｜**目標版本**：`v1.1.0`（`versionCode = 10100`）
> **工作分支**：自 `main` 切出 `refactor/v1.1-codebase-overhaul`（驗收完成後以 `--no-ff` 合併回 `main`）
> **核心鐵律**：**零新功能（Zero Feature Creep）**——不新增任何使用者端新功能或新 UI 入口，100% 聚焦架構邊界淨化、潛在 Bug 根除、超大單體檔模組化拆解、Compose 重組效能優化與單元測試覆蓋率強化。

---

## 1. 整體目標與量化驗收指標

| 面向 | `v1.0.1` 現行基準 | `v1.1.0` 目標基準 |
| :--- | :--- | :--- |
| **Package 分層隔離（Guard 6）** | 8 支 `data/` 檔（33 條 import）＋ 1 支 `DocumentUriReader.kt` 列為 `[DEBT]` 白名單 | **0 `[DEBT]`、0 `[FAIL]`**，清空 Guard 6a / 6b 白名單 |
| **核心缺陷與競態（P0 / P1 / P2）** | 前置實碼審計確認 14 項（P0×4、P1×6、P2×4） | **14 項全數修補並完成回歸驗證** |
| **超大單體檔（> 800 行）** | 22 支檔案超過 800 行（最高達 1,944 行） | 全數依單一職責拆解為高內聚子元件與無框架狀態機（單檔目標 < 600～700 行） |
| **Compose 重組與穩定性** | 未啟用 Stability Configuration；存在多處高頻逐幀全頁／全卡片重組熱點 | 啟用 `compose_stability.conf`；消除進度條、勾選、色盤拖曳與 Placement $O(N^2)$ 等高嚴重度熱點 |
| **純 JVM 單元測試（零新增依賴）** | 單一檔案 12 tests（`MainViewModel` 與 `ChecklistRepository` 0 覆蓋） | **60+ tests**（依領域拆檔覆蓋純模型、Codec、排程、Repository、ViewModel） |
| **儀器測試（`androidTest`）** | `MainScreenTest.kt` 為失效死碼，無法編譯 | 重寫對齊 `TotalCheckScreen` 之冒煙測試，`assembleDebugAndroidTest` 編譯通過 |

---

## 2. 整體階段路線總覽（Bottom-Up 推進）

本重構採**由底層而上（Bottom-Up）**推進策略：先清零架構依賴並啟用 Compose 穩定性設定 → 修補全部 P0～P2 缺陷 → 拆解資料／小工具／ViewModel 並解鎖 DI 可測性 → 分兩批同步完成 UI 大檔拆解與重組效能優化 → 擴充測試套件與封板發版。

```text
[main @ v1.0.1]
      │
      ▼  切出分支 refactor/v1.1-codebase-overhaul
┌──────────────────────────────────────────────────────────┐
│ Phase 1：架構解耦、Compose Stability 啟用與 Guard 6 清零    │  ← 本地 Antigravity
├──────────────────────────────────────────────────────────┤
│ Phase 2：14 項 P0 / P1 / P2 核心缺陷與競態修補              │  ← 本地 Antigravity
├──────────────────────────────────────────────────────────┤
│ Phase 3：資料層、小工具層與 ViewModel 模組化拆解（解鎖 DI） │  ← AI Studio → 本地驗證
├──────────────────────────────────────────────────────────┤
│ Phase 4：UI 重構批次 A（主畫面／頁籤／資訊卡／列表＋重組修復）│  ← AI Studio → 本地驗證
├──────────────────────────────────────────────────────────┤
│ Phase 5：UI 重構批次 B（設定面板／滾輪／輸入列／色盤／感官） │  ← AI Studio → 本地驗證
├──────────────────────────────────────────────────────────┤
│ Phase 6：60+ JVM 測試、修復儀器測試、文檔校正與 v1.1.0 封板 │  ← AI Studio → 本地發版
└──────────────────────────────────────────────────────────┘
      │
      ▼  --no-ff 合併回 main，同步四處版號並打標 v1.1.0
```

| 階段 | 核心目標 | 建議派工端 | 關鍵驗收門檻 |
| :--- | :--- | :--- | :--- |
| **Phase 1** | Guard 6 清零＋Compose Stability 設定 | 本地 Antigravity | Guard 6 達 **0 `[DEBT]` / 0 `[FAIL]`**；12 tests 通過 |
| **Phase 2** | 14 項 P0 / P1 / P2 缺陷與競態修補 | 本地 Antigravity | 小工具／`UI-50`／備份／交易／排程／語音／音效全數修復 |
| **Phase 3** | Repository、Widget、ViewModel 拆解＋DI | AI Studio → 本地驗證 | 資料／小工具／VM 模組化、解鎖純 JVM 可測性 |
| **Phase 4** | 主畫面／頁籤／資訊卡／列表拆解＋重組修復 | AI Studio → 本地驗證 | 消除進度條／勾選逐幀重組與 Placement $O(N^2)$ |
| **Phase 5** | 設定面板／滾輪／輸入列／色盤／感官拆解＋優化 | AI Studio → 本地驗證 | 消除色盤拖曳全量重組、全專案 God Files 拆解完成 |
| **Phase 6** | 60+ JVM 測試、修復 `MainScreenTest`、`v1.1.0` 封板 | AI Studio → 本地發版 | `testDebugUnitTest` 60+ 全過、R8 實機回歸、四處同步 `v1.1.0` |

---

## 3. 各階段詳細修改規格

### Phase 1：架構解耦、Compose Stability 啟用與 Guard 6 清零

* **派工端**：本地 Antigravity（觸及 `app/build.gradle.kts`、`scripts/verify-guards.ps1` 與跨層 import 重構）。
* **前置確認**：確認本地 `main` 處於 `v1.0.1`（`versionCode = 10001`）最新基準，自 `main` 切出 `refactor/v1.1-codebase-overhaul`。
* **詳細修改項目**：
  1. **切分 `TagCatalog`**：
     * 將 `TagScope`、`TagDefinition`（移除 `@Immutable`）與所有純 Token／JSON 編解碼方法下沉至 `data/model/TagCatalog.kt`。
     * `ui/main/TagIconCatalog.kt` 僅保留 `TagIconOption`、`PRESET_ICONS`、`LEGACY_ICON_KEY_FALLBACK` 與 `resolveTagIcon()`（`ImageVector` 映射）。
     * 更新 `AppBackupCodec.kt`、`ChecklistTransferCodec.kt`（順帶清除未使用之 `TagScope` import）、`UserPreferencesRepository.kt`、`ChecklistRepository.kt`（清除 FQN 呼叫）與 `DirectWidgetRenderer.kt` 引用。
  2. **抽離純 ARGB 色盤與去 Compose 化**：
     * 於 `data/theme/` 建立 `CorePaletteArgb.kt`（16 個 `@ColorInt Int` 常數）與 `ThemeColorMath.kt`（純 `Int` 推導、`DerivedAccentArgb`、Hex 編解碼；將 HSV／WCAG 相對亮度公式改為純 Kotlin 數學函式，脫離 `android.graphics.Color` / `ColorUtils` 以解鎖純 JVM 測試）。
     * `ui/theme/Color.kt` 與 `ui/theme/ThemeColorDerivation.kt` 改為薄封裝轉出 Compose `Color` 與 `ColorScheme`。
     * `data/widget/WidgetThemePalette.kt` 移除 `dynamicDarkColorScheme` / `dynamicLightColorScheme` 與 `.toArgb()`；於 API 31+（`Build.VERSION_CODES.S`）改以 `ContextCompat.getColor()` 讀取 `android.R.color.system_neutral1_*` / `system_neutral2_*` / `system_accent1_*` / `system_accent3_*`（或擴充 `res/values-v31/widget_dynamic_colors.xml`），100% 移除 `androidx.compose.*` 依賴。
  3. **解耦 `NotificationHelper` → `SnoozeOverlayActivity`**：
     * 於 `data/reminder/SnoozeOverlayContract.kt` 集中宣告 6 個 `EXTRA_*` 常數與 `ACTIVITY_CLASS_NAME = "com.example.totalcheck.ui.main.SnoozeOverlayActivity"`。
     * `NotificationHelper.kt` 改以顯式 `ComponentName(context.packageName, SnoozeOverlayContract.ACTIVITY_CLASS_NAME)` 建構 `PendingIntent.getActivity`。
  4. **搬移 `DocumentUriReader`**：
     * 自 `data/parser/DocumentUriReader.kt` 移至 `data/io/DocumentUriReader.kt`。
     * 更新 `GlobalSettingsModal.kt`（移除 FQN）與 `CreateChecklistModalContent.kt` 兩處呼叫點。
  5. **啟用 Compose Stability Configuration**：
     * 新增 `app/compose_stability.conf`（納入 `com.example.totalcheck.data.preferences.*`、`com.example.totalcheck.data.model.*`、`com.example.totalcheck.data.local.*` 等純資料類別）。
     * 於 `app/build.gradle.kts` 新增 `composeCompiler { stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf")) }`。
     * 移除 `ChecklistDisplayConfig.kt` 與 `UserPreferencesRepository.kt`（`HapticSettings`、`SoundSettings`、`VoiceInputSettings`）內所有 `@Immutable` 標註。
  6. **清空 Guard 6 白名單**：
     * 清空 `scripts/verify-guards.ps1` 中 Guard 6a（8 檔）與 Guard 6b（1 檔）白名單。
* **驗收標準**：
  * `scripts/verify-guards.ps1` 全數通過且 Guard 6 達 **0 `[DEBT]`、0 `[FAIL]`**。
  * `.\gradlew testDebugUnitTest` 12 tests 全過。
  * 實機驗證主畫面、**網格桌面小工具（`UI-48`）**、**計數條桌面小工具（`UI-49`）**三軌色彩同步，以及**通知延後刻度浮層（`UI-50`）**直啟行為正常。

---

### Phase 2：14 項 P0 / P1 / P2 核心缺陷與競態修補

* **派工端**：本地 Antigravity（資料交易、背景 Receiver、小工具熱路徑與感官資源同步須即時編譯與實機驗證）。
* **詳細修改項目**：
  * **【P0 級修補】**
    1. **小工具熱路徑例外防護與序列管線（`WidgetSyncManager.kt` / `TotalCheckWidgetReceiver.kt`）**：
       * 為 IO `CoroutineScope` 補上 `CoroutineExceptionHandler`；`persistAction` 包覆 `runCatching`，失敗時重讀 DB 回滾 `_snapshotFlow`。
       * 將小工具指令（`CMD_TOGGLE_ITEM` 等）與 `notifyDataChangedNow()` 收斂至單一 `Channel(UNLIMITED)` 或同一把 `Mutex` 序列管線，消除快取覆寫競態。
    2. **通知延後刻度浮層（`UI-50`）`singleInstance` 重入修復（`SnoozeOverlayActivity.kt`）**：
       * 維護遞增 `sessionId` 並於 `onNewIntent()` 遞增，透過 `key(sessionId)` 重建 `SnoozeOverlayContent` 清除舊動畫／確認狀態；重建時同步重算 `nowEpochMillis`。
    3. **全量 JSON 備份原子化與防鎖死（`UserPreferencesRepository.kt` / `MainViewModel.kt` / `GlobalSettingsModal.kt`）**：
       * DataStore 還原合併為單一 `dataStore.edit { ... }` 原子寫入所有還原鍵。
       * `GlobalSettingsModal.kt` 備份套用外層加 `try / finally` 確保 `isApplyingBackup = false` 並回報錯誤。
    4. **刪除清單「復原」完整快照與孤兒鍵清理（`ChecklistRepository.kt` / `MainViewModel.kt`）**：
       * `deleteChecklistWithSnapshot` 包入 `withTransaction`，連同 `ReminderEntity` 一併快照，復原時重建並重排鬧鐘。
       * 確認永久刪除後同步清除 DataStore 中對應之 `checklistTagPools[id]` 與 `checklistDisplayConfigs[id]`。
  * **【P1 級修補】**
    5. **`MainViewModel` 樂觀覆蓋層序列化與失敗回滾**：
       * 針對同實體操作（勾選、改名、標籤）加入序列化機制避免亂序寫入 DB；修正 `updateTagInPool` 於 `preferencesRepository.updateTagInPool` 回傳 `false` 或拋例外時回滾 `_filterState`、`lastAddedTagTokenByChecklist` 與 `_optimisticItemTags`。
    6. **補齊 `ChecklistRepository` 與 `WidgetSyncManager` 交易邊界**：
       * `addChecklist`、`addItem`、`createChecklistWithItems`、`reorderChecklists`、`reorderChecklistItems`、`archiveItem`、`unarchiveItem`、`upsertReminder`、`handleReminderLongPress` 及小工具批次寫入全面包覆 `database.withTransaction { ... }`；`ReminderScheduler` / `WidgetSyncManager` 副作用一律移至交易提交後執行。
    7. **`OfflineSpeechController` `FINISHING` 重試競態**：
       * `stopListening()` 與 `cancel()` 先執行 `mainHandler.removeCallbacks(retryRunnable)`；`retryRunnable` 僅在 `phaseState == STARTING || phaseState == LISTENING` 時允許執行。
    8. **`TactileSounds` 同步鎖、原子快取與冷卻獨立檢查（`TactileSounds.kt` / `SoundEffectCatalog.kt`）**：
       * `soundPool` 載入與 `release()` 加同步保護防 `IllegalStateException`。
       * WAV 快取改寫入暫存檔再 `renameTo` 原子置換，防雙 Activity 同時初始化損毀。
       * 拆分 `bypassSettingsCheck` 與 `spec.cooldownMs` 檢查，避免 `playTabSwitch()` 繞過冷卻節流。
       * `SoundEffectId` 改用顯式 `fileKey: String` 命名快取檔，避免 R8 跨版混淆遺留舊檔。
    9. **排程、時區變更與解封存邊界（`ChecklistRepository.kt` / `ReminderScheduler.kt` / `ReminderBootReceiver.kt`）**：
       * `unarchiveItem` 重算觸發時間時傳入 `targetDateEpochDay`，避免過期指定日期提醒復活誤響。
       * `ReminderScheduler.resolveScheduledDateAndTrigger` 針對 `targetDateEpochDay < today` 加入防呆。
       * `ReminderBootReceiver` 處理 `TIMEZONE_CHANGED` / `TIME_CHANGED` 時，依新時區重算未指定日期單次提醒並保留週期「略過一次」狀態。
       * `ReminderScheduler.cancelSnooze` 移除 `reminderId <= 0L` 提前返回，支援取消合成／負值 ID 延後鬧鐘。
    10. **小工具刪除清理 `goAsync()` 與孤兒鍵修剪（雙 Widget Receiver / `WidgetSyncManager.kt`）**：
        * `onDeleted` 以 `goAsync()` 包覆非同步清理協程；`WidgetSyncManager` 刷新時順帶剪除不在 `activeWidgetIds` 中的殘留動態鍵。
  * **【P2 級修補】**
    11. **`PendingIntent` `requestCode` 無重疊編碼**：`NotificationHelper`、`DirectWidgetRenderer`、`ReminderScheduler` 改用 `(kind shl 24) or (id and 0xFFFFFF)` 位移編碼。
    12. **解除清單頁籤列（`UI-07`）64 清單硬上限**：`ExpandingChecklistTabBar.kt` 之 `TagRowBoundsHolder` 改為動態容量結構。
    13. **資訊卡設定輸入框去抖動**：`InfoCardSettingsPanel.kt` 之 `CompactSettingsTextField` 加入 `300ms` debounce 再落盤 DataStore 與刷新小工具。
* **驗收標準**：
  * `scripts/verify-guards.ps1` 與 `.\gradlew testDebugUnitTest` 全過。
  * 實機驗證：連續自兩則通知開啟 `UI-50`、小工具與主畫面交替快點、刪除清單後按復原檢查提醒保留、全量備份還原、離線語音快速啟停。

---

### Phase 3：資料層、小工具層與 ViewModel 模組化拆解（解鎖純 JVM DI）

* **派工端**：AI Studio（執行純 `app/src/` 結構拆解）→ 本地 Antigravity 回流編譯與驗證。
* **詳細修改項目**：
  1. **`ChecklistRepository.kt`（1,229 行）拆解＋DI**：
     * 依聚合拆出 `data/repository/ChecklistBackupRepository.kt`（單清單匯入、全量覆蓋／合併備份交易）與 `data/repository/ReminderRepository.kt`（提醒／自動復原／長按快設與略過）。
     * 抽出輕量介面（`TransactionRunner`、`Clock`、`ReminderPort`、`WidgetSyncPort`）並提供預設實作與可注入建構子，解鎖純 JVM Fake 測試。
  2. **`DirectWidgetRenderer.kt`（1,587 行）& `WidgetSyncManager.kt`（826 行）拆解**：
     * 拆出 `WidgetRenderShared.kt`、`GridWidgetRenderer.kt`（`UI-48`）、`CounterBarWidgetRenderer.kt`（`UI-49`）、`WidgetDisplayTextFormatter.kt`（純 JVM）、`WidgetActionProcessor.kt`、`WidgetSnapshotStore.kt`。
     * **Guard 4 強制約束**：`applyColorStateListCompat`（呼叫 `RemoteViews.setColorStateList`）必須保留於 `DirectWidgetRenderer.kt` 內且維持 `SDK_INT >= Build.VERSION_CODES.S` 閘控。
  3. **`MainViewModel.kt`（1,596 行）拆解＋細粒度 StateFlow 切片**：
     * 拆出 `OptimisticOverlayStore.kt`、`TagFilterCoordinator.kt`、`BackupTransferCoordinator.kt`。
     * 提供可注入依賴與 `uptimeMillisProvider: () -> Long` 之建構子（或純 Kotlin `MainStateHolder`）以利 `kotlinx-coroutines-test` 測試。
     * 將 16 條頂層 `StateFlow` 依 UI 訂閱邊界收斂為細粒度領域切片，為 Phase 4 降低重組扇出鋪路。
  4. **`ReminderScheduler.kt` / `ReminderFormatter.kt` 可測性擴充**：
     * 時間計算函式加入預設參數 `zone: ZoneId = ZoneId.systemDefault()` 與 `clock` 參數，抽出 `AlarmGateway` 與 `StringProvider` 介面。
* **驗收標準**：
  * 拆解後單檔體積降至 < 600～700 行，原位排序（`ADR-01`）與外部行為 100% 維持。
  * Guard 1～8 與 `testDebugUnitTest` 全過。

---

### Phase 4：UI 重構批次 A — 主畫面、頁籤列、資訊卡與項目列表（同步消除高嚴重度重組）

* **派工端**：AI Studio（拆檔與重組優化）→ 本地 Antigravity 回流編譯與實機手感驗收。
* **詳細修改項目**：
  1. **`TotalCheckScreen.kt`（1,639 行）**：
     * 拆出 `TotalCheckUiCoordinatorState.kt`（Modal／Toast／編輯焦點／IME 狀態機）與 `TotalCheckModalWiring.kt`。
     * 下沉 `StateFlow` 訂閱點避免單根全頁扇出重組；以 `remember` 穩定化 `commitActiveInlineEdit` 與 `triggerReminderLongPress`，防止 `HorizontalPager` 預載頁因行內編輯連帶重組。
  2. **`ExpandingChecklistTabBar.kt`（1,944 行）**：
     * 拆出 `TabBarReflowState.kt`、`ExpandingChecklistTabItem.kt`、`TabBarDragController.kt`。
     * 改用 `snapshotFlow { pagerState.isScrollInProgress }`；拖曳抬升改以 `State<Float>` 於 `graphicsLayer` 讀取；`remember` 未勾選項目計數。
  3. **`CapsuleProgressModule.kt`（1,027 行）**：
     * 拆出 `InfoCardHoldExpandState.kt`、`ProgressSummaryContent.kt`、`MorphingResetCloseButton.kt`。
     * `isChildActionButtonPressed` 改為非 Snapshot Holder；`animatedAccentColor` 改以 `State<Color>` 延遲至 `drawBehind`/`Canvas` 讀取（嚴守 `ADR-09` 修飾符順序）。
  4. **`ChecklistPageContent.kt`（1,512 行）& `StackedCardScrollLayout.kt`（1,893 行）**：
     * 拆出 `ItemDragReorderController.kt`、`InlineEditCenteringEffect.kt`、`MagneticSpringPhysics.kt`、`StackedCardListState.kt`。
     * **高嚴重度修復**：移除 `ChecklistPageContent.kt` 於 Composition 讀取 `progressAnimatable.value`，改由 `progressProvider` 延遲讀取；`items.count` 包 `derivedStateOf`；抽離 `indexByKey` Map 消除 Placement 迴圈 $O(N^2)$ `keys.indexOf()`；穩定化每張卡片之 Callback（嚴守 `ADR-05`、`ADR-06`）。
  5. **`CapsuleCheckItemRow.kt`（1,045 行）& `CapsuleCheckItemSubComponents.kt`（877 行）**：
     * 拆出 `HoldToDeleteGestureState.kt`、`CapsuleItemInlineEditor.kt`、`CapsuleItemStatusFlipWindow.kt`。
     * **高嚴重度修復**：移除 `checkedProgress.value` Composition 讀取與 Composition 本體寫入 `mutableStateOf`；`isChildButtonPressed` 改普通 Holder；`flipDegrees` / `bellPressSinkScale` 保留為 `State<Float>` 搭 `derivedStateOf { flipDegrees.value > 90f }`；`PathEffect.dashPathEffect` 加 `remember` 快取。
* **驗收標準**：
  * 所有 `testTag` 與 54 項正式元件命名維持不變；Guard 1～8 與 `testDebugUnitTest` 全過。
  * 實機驗證：堆疊捲動、資訊卡 1:1 推移、行內編輯單次鎖定置中、長按刪除環、狀態窗 3D 翻轉、頁籤拖曳零掉幀與零回歸。

---

### Phase 5：UI 重構批次 B — 雙設定面板、排程滾輪、輸入列、色彩彈窗與感官模組

* **派工端**：AI Studio（拆檔與重組優化）→ 本地 Antigravity 回流編譯與實機驗收。
* **詳細修改項目**：
  1. **`InfoCardSettingsPanel.kt`（1,914 行）& `LiquidFixedTagIconRow.kt`（1,066 行）**：
     * 4 張設定卡（`UI-21`、`UI-22`、`UI-22b`、`UI-22c`）拆至 `ui/main/settings/infocard/`；獨立 `LiquidSettingsPageIndicator.kt` 與 `TagPoolEditorSection.kt`。
     * `preset.config.normalized()` 與 `extraOptions.chunked(4)` 加 `remember`；收斂 `dragStretchHolder` 計算位置（嚴守 `ADR-07`、`ADR-08`）。
  2. **`GlobalSettingsModal.kt`（1,769 行）& `OfflineSpeechSettingsCard.kt`（837 行）**：
     * 拆出 `AppBackupSettingsCard.kt`、`BackupSessionController.kt`、`OfflineSpeechDiagnosticsPanel.kt` 與其餘卡片至 `ui/main/settings/global/`（嚴守 `ADR-08` 頂部 `62.dp` 避讓與零副標）。
  3. **`ReminderConfigContent.kt`（1,676 行）**：
     * 拆出 `SmartTimeInputState.kt`（純 Kotlin 可測）、`TactileDrumWheel.kt`（`UI-43`）、`SmartFourSlotTimeInput.kt`。
     * `TactileDrumWheel` 拖曳期間於手勢協程內直接呼叫 `snapTo` 消除逐事件 `launch`；快捷清單改頂層常數／`remember`。
  4. **`ThemeColorPickerModal.kt`（1,246 行）**：
     * 拆出 `ColorPickerState.kt`、`MiniAppColorPreviewWindow.kt`、`HsvColorControls.kt`。
     * **高嚴重度修復**：拖曳 HSV／色相滑桿時，游標與 `Brush` 快取下沉 Draw 階段、`lastTickBucket` 改純變數、`MiniAppColorPreviewWindow` 與 Hex 同步採細粒度隔離消除全彈窗逐幀重組。
     * **Guard 3 強制約束**：光譜常數與亮色勾號對比色保留於白名單檔 `ThemeColorPickerModal.kt` 內。
  5. **`QuickInputBar.kt`（1,345 行）**：
     * 拆出 `QuickInputVoiceButton.kt`、`QuickInputPlaceholderEditor.kt`、`ClipboardHelper.kt`。
     * `QuickInputVoiceButton` 底色與外框改以 `State<Color>` 傳入 `drawBehind`。
  6. **其餘 > 800 行檔收斂**：
     * `ScopedModalOverlay.kt`（856 行）→ 拆出 `ChecklistModalContent.kt`、`ModalPanelContainer.kt`。
     * `SlideOutCancelModifier.kt`（866 行）→ 拆出 `TactileButtons.kt`、`KeyboardFocusTracker.kt`（嚴守 `ADR-09`）。
     * `SnoozeOverlayActivity.kt`（926 行）→ 拆出 `SnoozeSliderTrack.kt`（嚴守 `ADR-13`）。
     * `TactileHaptics.kt`（903 行）→ 拆出 `HapticWaveformCatalog.kt`（嚴守 `ADR-14`）。
* **驗收標準**：
  * 全專案 22 支 > 800 行單體檔全數完成拆解；Guard 1～8 與 `testDebugUnitTest` 全過。
  * 實機驗證：雙設定面板、3D 滾輪 5 倍速快滑、`UI-47d` 自訂色盤拖曳流暢度、`UI-35` 離線語音輸入。

---

### Phase 6：測試覆蓋率擴充、儀器測試修復與 `v1.1.0` 封板發版

* **派工端**：AI Studio（撰寫純 JVM 單元測試與重寫 `MainScreenTest.kt`）→ 本地 Antigravity（驗證、治理文檔同步、R8 Release 實機回歸、四處版號同步與發版）。
* **詳細修改項目**：
  1. **純 JVM 單元測試擴充（零新增依賴，目標 `60+ tests`）**：
     * 依領域拆檔（取代單一 `MainScreenViewModelTest.kt`）：
       * `TagCatalogTest.kt`：雙層 Token、改名同步、非法字元與 JSON 邊界。
       * `ThemeColorMathTest.kt`：WCAG ≥ 4.2 對比度保證、HSV/ARGB 轉換、Hex 編解碼與異常輸入。
       * `ChecklistFilterStateTest.kt`：未帶篩選、單一標籤篩選與複合條件。
       * `SmartTimeInputStateTest.kt`：4 格直輸合法性與進位邊界。
       * `ChecklistCodecAndParserTest.kt`：`ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec` 異常格式、損毀 JSON 與舊版 `haptics.intensity` 向下相容。
       * `ReminderSchedulerAndFormatterTest.kt`：跨午夜、跨時區、DST 夏令時間、過去日期防呆、週期略過一次、合成 ID 取消。
       * `ChecklistRepositoryTest.kt`：原位排序、交易原子性、封存／解封存指定日期提醒、跨清單遷移剔除 `#list:` 標籤、刪除清單連同提醒快照復原。
       * `MainViewModelTest.kt`：樂觀覆蓋層序列化、失敗回滾（含 `updateTagInPool`）、篩選與備份協調流。
  2. **修復儀器測試**：
     * 重寫 `app/src/androidTest/kotlin/com/example/totalcheck/ui/main/MainScreenTest.kt`，改為對齊 `TotalCheckScreen` 之真實 Compose 冒煙測試，確認 `.\gradlew assembleDebugAndroidTest` 編譯通過。
  3. **治理文檔校正與發版收尾**：
     * 同步更新 `PROJECT_STATE.md`（檔案索引、測試數、移除舊 `v1.0.0` 待辦）、`docs/ARCHITECTURE.md`（標記 Guard 6 0 債務與新子套件結構）、`docs/COMPONENTS.md`（更新拆檔後檔案路徑）、`docs/DESIGN_SYSTEM.md`、`CHANGELOG.md`（新增 `## [1.1.0]` 條目）。
     * 本地執行 `verify-guards.ps1`、`testDebugUnitTest`、`assembleRelease`（R8 實機全流程回歸）。
     * 以 `--no-ff` 將 `refactor/v1.1-codebase-overhaul` 合併回 `main`，完成四處版號同步（`v1.1.0` / `versionCode = 10100`），上傳 Release APK 至 Google Drive，待指示兩段式推送 `origin` 觸發 GitHub Actions 自動發版。

---

## 4. 跨平台派工與協作規範

* **本地 Antigravity 專責**：根目錄組態、`app/build.gradle.kts`、`scripts/verify-guards.ps1`、`CHANGELOG.md`、`PROJECT_STATE.md`、Git 分支／合併／Tag、Gradle 編譯與測試、實機安裝與 Release 分發。
* **AI Studio 專責**：純 `app/src/` 程式碼拆解、重組優化與單元測試撰寫（透過 `aistudio-plan-relay` 白名單回流至本地驗證）。
* **AI Studio 派工強制聲明**：凡派發給 AI Studio 之指令，開頭一律附加以下聲明：
  > **平台與環境強制聲明**
  > 本專案為原生 Android 應用程式：使用 Kotlin + Jetpack Compose (Material 3) + 原生 RemoteViews XML 桌面小工具 + Room + DataStore
  > 非 Web 專案警告：雖然此 AI Studio 視窗未選取 Android 模板，但嚴禁建立任何 Web 檔案或試圖啟動 Web 預覽。