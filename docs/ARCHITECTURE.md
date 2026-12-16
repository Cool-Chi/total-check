# TotalCheck — 系統架構、分層契約與防護規範（`docs/ARCHITECTURE.md`）

> **基準版本**：`v1.1.0`（`versionCode = 10100`）｜**架構形態**：單一 `:app` 模組、純離線、單向資料流（UDF）

---

## 1. 單向資料流與架構總覽

App 前景雙 Activity、桌面小工具 Receiver 與背景鬧鐘 Receiver 統一透過進程級單例 `AppDatabase` 與 `ChecklistRepository`（協同 `ReminderRepository`、`ChecklistBackupRepository`）讀寫持久化狀態，避免跨入口資料分叉與狀態競態：

```text
┌─────────────────────────────┐    ┌──────────────────────────────────────┐
│      MainActivity (UI)      │    │   SnoozeOverlayActivity (UI-50)      │
│  Compose M3 + RadialTheme   │    │  隔離透明任務棧 / 8 段刻度延後滑桿      │
│  ProvideTactileSounds/Haptic│    │  訂閱 ThemeConfig/Language/Haptic/Sfx │
└──────────────┬──────────────┘    └──────────────────┬───────────────────┘
               │ StateFlow / Event                    │ scheduleSnooze + cancelNotif
               ▼                                      ▼
┌─────────────────────────────┐    ┌──────────────────────────────────────┐
│       MainViewModel         │    │  ReminderScheduler / Notification    │
│  3 領域切片 + 核心清單流     │    │  setAlarmClock / 滿編 3 鍵 Direct     │
│  OptimisticOverlay / Filter │    └──────────────────▲───────────────────┘
└──────────────┬──────────────┘                       │
               │                                      │
               ▼                                      │
┌─────────────────────────────────────────────────────┴───────────────────┐
│     ChecklistRepository (+ ReminderRepository / ChecklistBackupRepo)    │
│  Room withTransaction / 異動紀錄 / 標籤跨項同步 / 備份匯入 / 鬧鐘連動      │
└───────┬──────────────────────────┬──────────────────────────┬───────────┘
        │                          │                          │
        ▼                          ▼                          ▼
┌───────────────┐        ┌───────────────────┐      ┌─────────────────────┐
│  AppDatabase  │        │ UserPreferences   │      │  WidgetSyncManager  │
│  Singleton v5 │        │ Repository (DS)   │      │  SnapshotStore /    │
│  4 表無損遷移  │        │ 18 靜態 + 2 動態鍵 │      │  ActionProcessor    │
└───────▲───────┘        └─────────▲─────────┘      └─────────┬───────────┘
        │                          │                          │
        │ 共用單例 DB               │ 按 appWidgetId 隔離       ▼
┌───────┴──────────────────────────┴─────────┐      ┌─────────────────────┐
│ ReminderBroadcastReceiver / BootReceiver   │      │ DirectWidgetRenderer│
│ goAsync() + 10s PARTIAL_WAKE_LOCK + 12h補發 │      │ Grid / CounterBar   │
└────────────────────────────────────────────┘      │ + WidgetThemePalette│
                                                    └─────────▲───────────┘
                                                              │
                                            ┌─────────────────┴───────────┐
                                            │ TotalCheckWidgetReceiver    │
                                            │ TotalCheckCounterWidgetRcvr │
                                            │ TotalCheckWidgetViewsService│
                                            └─────────────────────────────┘
```

---

## 2. 單模組 Package 分層依賴隔離矩陣

本專案維持單一 `:app` 模組，以 Package 作為邏輯架構邊界。Phase 8 重構後將 `ui/main/` 根目錄收斂至 **17 支**頂層協調／入口檔，並拆分為 **10 個高內聚子套件**（Phase 8 新增 `tabbar`、`list`、`infocard`、`input`、`speech`、`reminder`、`colorpicker`、`tactile`、`modal` 等 9 大功能子套件＋原有 `settings/global`），同時於 `data/` 層新增 `data/common` 共用編碼與協程工具套件。下表為現行強制依賴契約，所有程式碼均須嚴格遵守並由 `scripts/verify-guards.ps1`（`Guard 6`）把關：

| Package 層級 | 允許依賴 | 禁止依賴（靜態守門目標） |
| :--- | :--- | :--- |
| `data/common` | Kotlin 標準庫、`kotlinx.coroutines`（`PendingIntentRequestCodes` 位元編碼與 `runSuspendCatching`） | `android.*`、`ui/*`、`androidx.compose.*`、Room DAO |
| `data/model` | Kotlin 標準庫、`org.json`（純領域模型與雙層標籤 Token 編解碼） | `android.*`、`ui/*`、`androidx.compose.*`、Room DAO |
| `data/theme` | Kotlin 標準庫（純 ARGB 色票與 WCAG 對比推導演算法） | `android.*`、`ui/*`、`androidx.compose.*`、Room DAO |
| `data/io` | Android SAF `Context` / `Uri` / `OpenableColumns`（`DocumentUriReader` 2 MB 串流讀取） | `ui/*`、`androidx.compose.*`、Room DAO |
| `data/local` | Room、Kotlin 標準庫、`android.content.Context`（僅 `AppDatabase.getInstance`） | `ui/*`、`androidx.compose.*`、`data/widget`、`data/reminder` |
| `data/parser`（純編解碼器） | `data/local` Entity、`data/model`、`data/theme`、`data/preferences` 純資料模型、`org.json`、`java.time` | `android.*`、`ui/*`、`androidx.compose.*`、Room DAO |
| `data/preferences` | Preferences DataStore、`SharedPreferences`（僅 `AppLanguage`）、`data/model`、`org.json` | `ui/*`、`androidx.compose.*`、Room DAO |
| `data/reminder` | `data/common`、`data/local`、`data/repository`、`data/preferences`、`AlarmManager` / `NotificationCompat` / `PowerManager`（透過 `SnoozeOverlayContract` 顯式 `ComponentName` 啟動 `UI-50`） | `ui/*`、`androidx.compose.*` |
| `data/repository` | `data/common`、`data/local`、`data/model`、`data/preferences`、`data/parser`、`data/reminder`、`data/widget`（透過 `RepositoryPorts` 注入可測邊界） | `ui/*`、`androidx.compose.*` |
| `data/widget` | `data/common`、`data/local`、`data/model`、`data/theme`、`data/preferences`、`data/repository`、原生 `RemoteViews` / `AppWidgetManager` | `androidx.glance.*`、無 API 31+ 閘控之 `setColorStateList`、`ui/*`、`androidx.compose.*` |
| `ui/theme` | `data/theme`、Jetpack Compose Material 3 / Graphics、`android.os.Build`（Dynamic Color） | `data/local`、`data/repository`、`data/reminder` |
| `ui/main`（根目錄 17 檔） | `ui/theme`、`ui/main/*` 10 子套件、`data/*`（經 `MainViewModel` 或顯式協調器）、Compose M3、Android 系統 API | 直接繞過 `AppDatabase.getInstance` 自建資料庫連線；反向被 `data/` 依賴 |
| `ui/main/tabbar` | `ui/main` 狀態原語、`ui/main/tactile`、`ui/theme`、`data/local` Entity、`data/model` | 直接操作 Room DAO 或產生對外雙向循環依賴 |
| `ui/main/list` | `ui/main` 狀態原語、`ui/main/infocard`、`ui/main/modal`、`ui/main/tactile`、`ui/theme`、`data/local` Entity、`data/model`、`data/preferences`、`data/reminder` | 直接操作 Room DAO；於捲動或 Placement 每幀寫入 Composition 狀態 |
| `ui/main/infocard` | `ui/main` 狀態原語、`ui/main/modal`、`ui/main/tactile`、`ui/theme`、`data/local` Entity、`data/model`、`data/preferences`、`data/parser`、`data/reminder` | 直接繞過 `MainViewModel` 操作 Room DAO（原 `settings/infocard` 已整併入本套件） |
| `ui/main/input` | `ui/main` 狀態原語、`ui/main/speech`、`ui/main/tactile`、`ui/theme`、`data/preferences` | 直接操作 Room DAO |
| `ui/main/speech` | `ui/main` 狀態原語、`ui/main/modal`、`ui/main/tactile`、`ui/theme`、`data/preferences`、`android.speech.*` | 宣告 `INTERNET` 或納入雲端語音依賴；將裝置語音設定寫入全量備份 |
| `ui/main/reminder` | `ui/main` 狀態原語、`ui/main/modal`、`ui/main/tactile`、`ui/theme`、`data/local` Entity、`data/preferences`、`data/reminder`、`data/repository` | 違反 `ADR-11`/`ADR-13` 安全閉環或恢復 `UI-27` 點擊事件 |
| `ui/main/colorpicker` | `ui/main` 狀態原語、`ui/main/modal`、`ui/main/tactile`、`ui/theme`、`data/theme` | 於 `ThemeColorPickerModal.kt` 以外引入硬編碼 `Color(0x...)`（Guard 3 唯一豁免檔） |
| `ui/main/tactile` | `ui/theme`、`data/preferences`（`HapticSettings` / `SoundSettings`）、Android `Vibrator` / `SoundPool` | 依賴其他業務 UI 子套件（保持純底層感官／動效原語層） |
| `ui/main/modal` | `ui/main` 狀態原語、`ui/main/colorpicker`、`ui/main/reminder`、`ui/main/tactile`、`ui/theme`、`data/io`、`data/local` Entity、`data/model`、`data/parser`、`data/preferences` | 直接繞過 `MainViewModel` 操作 Room DAO |
| `ui/main/settings/global` | `ui/main` 狀態原語、`ui/main/modal`、`ui/main/reminder`、`ui/main/speech`、`ui/main/tactile`、`ui/theme`、`data/io`、`data/model`、`data/parser`、`data/preferences` | 直接繞過 `MainViewModel` 操作 Room DAO |

### 2.1 跨層解耦完成狀態（0 豁免、0 債務）

既有歷史跨層依賴（原 8 支 `data/` 檔案與 `DocumentUriReader.kt`）**已於重構階段全數清零（0 豁免、0 債務）**，現行 `data/` 層對 `ui/*` 與 `androidx.compose.*` 依賴為 **0 條**、`data/parser/` 對 `android.*` 依賴為 **0 條**：

| 原耦合類別 | 已完成解耦方案 | 現行實作位置 |
| :--- | :--- | :--- |
| **`data/` 引用 `TagCatalog` 模型（原 5 支）** | 將 `TagScope`、`TagDefinition` 與純 Token／JSON 編解碼下沉至 `data/model/TagCatalog.kt`；`ui/main/modal/TagIconCatalog.kt` 僅保留 `ImageVector` 圖示對應 | `data/model/TagCatalog.kt`、`ui/main/modal/TagIconCatalog.kt` |
| **`data/` 引用 `ui.theme` 色盤（原 2 支）** | 抽離純 ARGB 色票與 WCAG ≥ 4.2 演算法至 `data/theme/CorePaletteArgb.kt` 與 `data/theme/ThemeColorMath.kt`；`WidgetThemePalette.kt` 與 `AppBackupCodec.kt` 完全解除 Compose 依賴 | `data/theme/CorePaletteArgb.kt`、`data/theme/ThemeColorMath.kt`、`ui/theme/ThemeColorDerivation.kt` |
| **`data/reminder` 引用 Activity（原 1 支）** | 改由 `SnoozeOverlayContract` 定義 `ACTIVITY_CLASS_NAME` 與 Extra 常數，`NotificationHelper.kt` 以顯式 `ComponentName` 建立 `PendingIntent.getActivity` | `data/reminder/SnoozeOverlayContract.kt`、`data/reminder/NotificationHelper.kt` |
| **`data/preferences` 引用 Compose 註解（原 1 支）** | 移除 `ChecklistDisplayConfig.kt` 與 `UserPreferencesRepository.kt` 之 `@Immutable` 註解，改由 `app/compose_stability.conf` 宣告資料模型穩定性 | `data/preferences/ChecklistDisplayConfig.kt`、`app/compose_stability.conf` |
| **`data/parser` 含 Android SAF 工具（原 1 支）** | 將 `DocumentUriReader.kt` 移出純 Kotlin `data/parser/` 至專屬 Android I/O 套件 `data/io/`，確保 `data/parser/` 三支編解碼器 100% 純 JVM 可測 | `data/io/DocumentUriReader.kt`、`data/parser/*` |

### 2.2 AI Studio / Agent 功能域單跳路由表（Feature-to-Package Single-Hop Table）

新對話視窗或協作 Agent 接手任務時，可依下表**單跳直接定位**目標子套件與核心入口檔（所有路徑相對於 `app/src/main/kotlin/com/example/totalcheck/`），免於掃描全目錄：

| 需求功能域 | 目標子套件路徑 | 核心入口檔（2～3 檔） | 涵蓋正式元件 / 職責 |
| :--- | :--- | :--- | :--- |
| **主畫面狀態、ViewModel 與 Coordinator** | `ui/main/`（根目錄 17 檔） | `MainViewModel.kt`、`TotalCheckScreen.kt`、`TotalCheckUiCoordinatorState.kt` | `UI-01`～`UI-06`、`UI-36`、3 領域切片、`OptimisticOverlayStore.kt` |
| **頂部清單頁籤列與拖曳排序** | `ui/main/tabbar/` | `ExpandingChecklistTabBar.kt`、`ExpandingChecklistTabItem.kt`、`TabBarDragController.kt` | `UI-07`～`UI-10`、頁籤改名輸入框與懸浮位移 |
| **清單資訊卡與 4 卡設定輪播** | `ui/main/infocard/` | `CapsuleProgressModule.kt`、`ProgressSummaryContent.kt`、`InfoCardSettingsPanel.kt` | `UI-11`～`UI-22c`、1:1 展開推移與單清單設定卡 |
| **項目堆疊列表、卡片與行內編輯** | `ui/main/list/` | `BidirectionalStackedCardList.kt`、`ChecklistPageContent.kt`、`CapsuleCheckItemRow.kt` | `UI-23`～`UI-34`、3D 翻轉窗、長按刪除環與置底過渡 |
| **底部快速輸入列與即時貼上** | `ui/main/input/` | `QuickInputBar.kt`、`QuickInputVoiceButton.kt`、`TotalCheckQuickInputWiring.kt` | `UI-35`、提示詞編輯器與剪貼簿貼上 |
| **離線語音辨識與診斷面板** | `ui/main/speech/` | `OfflineSpeechController.kt`、`OfflineSpeechDiagnostics.kt`、`OfflineSpeechSettingsCard.kt` | 純離線 `RecognitionService` 級聯與 Android 13+ 模型診斷 |
| **提醒排程、3D 滾輪與延後浮層** | `ui/main/reminder/` | `ReminderModalContent.kt`、`ReminderConfigContent.kt`、`SnoozeOverlayContent.kt` | `UI-42`～`UI-44`、`UI-50` 滑桿、膠囊日曆與可靠度健檢 |
| **自訂應用程式色彩彈窗與 HSV 色盤** | `ui/main/colorpicker/` | `ThemeColorPickerModal.kt`、`ColorPickerState.kt`、`MiniAppColorPreviewWindow.kt` | `UI-47d`、雙角色預設色與 Guard 3 唯一豁免檔 |
| **局部彈窗宿主、CRUD 與標籤池** | `ui/main/modal/` | `ScopedModalOverlay.kt`、`CreateChecklistModalContent.kt`、`TagPoolEditorSection.kt` | `UI-37`～`UI-41`、`UI-45`～`UI-47b` 與 `TagIconCatalog.kt` |
| **全域設定面板與全量 JSON 備份** | `ui/main/settings/global/` | `GlobalSettingsModal.kt`、`GlobalPreferenceCards.kt`、`AppBackupSettingsCard.kt` | `UI-47c` 7 張設定卡與覆蓋／合併匯入確認 |
| **觸覺、音效與物理動效原語** | `ui/main/tactile/` | `SlideOutCancelModifier.kt`、`TactileHaptics.kt`、`TactileSounds.kt` | 標準觸覺波形、16 語意 WAV 音效與 `TactileButtons.kt` |
| **資料庫、倉儲、編解碼與背景排程** | `data/repository/` & `data/reminder/` | `ChecklistRepository.kt`、`ReminderScheduler.kt`、`AppBackupCodec.kt` | Room `v5`（`data/local/`）、`PendingIntentRequestCodes.kt`、`DocumentUriReader.kt` |
| **原生桌面小工具（網格與計數條）** | `data/widget/` | `DirectWidgetRenderer.kt`、`GridWidgetRenderer.kt`、`WidgetSyncManager.kt` | `UI-48`～`UI-49`、記憶體熱路徑與雙 Receiver |

---

## 3. 核心領域契約與語意分離

1. **原位排序不沉底鐵律**：
   - 主畫面與桌面小工具清單查詢一律排除 `isArchived = 1`，強制套用 `ORDER BY sortOrder ASC, id DESC`。
   - 勾選或取消勾選項目時**絕不移動該項目在清單中的位置**，保障肌肉記憶連續清點。
2. **雙層標籤契約（全域實心 vs 清單空心）**：
   - **全域標籤**：純名稱 Token（如 `"重要"`），儲存於 `tag_pool_json`，跨清單共用，全介面固定渲染實心圖示（`Icons.Rounded.*`）。
   - **清單標籤**：以 `"#list:<name>"` 編碼，儲存於按 `checklistId` 隔離之 `checklist_tag_pools_json`，僅對所屬清單有效，全介面固定渲染空心圖示（`Icons.Outlined.*`）。
   - **原地再編輯與同步**：於 `UI-21` 或 `UI-47c` 點擊既有晶片帶入編輯後，儲存必須在單一交易／協調流程內同步改寫所有套用該 Token 之 `check_items.tags`、近期使用快取與桌面小工具；跨清單遷移項目時自動剔除不相容之 `#list:` 標籤。
3. **`REMINDER` 與 `AUTO_RESTORE` 語意分離**：
   - `KIND_REMINDER`（清點提醒）：可設於清單級（`itemId == null`）或單品級（`itemId != null`），觸發系統通知（支援「有缺才響」），介面顯示狀態窗實心鈴鐺與純視覺雙行時間標記（`UI-27`）。
   - `KIND_AUTO_RESTORE`（自動復原）：僅限單品級，到點後靜默將該項目重置為未勾選（`isChecked = false`）並寫入 `AUTO_RESTORED` 異動日誌，**不發送通知、不點亮桌面小工具頂部鈴鐺**，視覺僅以**項目卡片**外框與**項目狀態指示條**轉 `primary` 藍色區辨。
4. **多實例小工具隔離與自訂顯示文案**：
   - 每個桌面小工具實例依 `appWidgetId` 獨立保存綁定清單（`widget_selected_checklist_<id>`）與篩選狀態（`widget_show_unchecked_<id>`），切換某顆小工具清單時不影響其他實例。
   - `ChecklistDisplayConfig` 按 `checklistId` 隔離，單清單自訂「待備／已備／尚缺前綴／全完成／輸入提示」須同步套用於主畫面與雙形態桌面小工具。

---

## 4. 生命週期、背景可靠度與效能防護契約

| 防護面向 | 契約規格與實作機制 |
| :--- | :--- |
| **大檔讀取防 OOM** | 所有 SAF 文件匯入（單清單匯入、全量 JSON 還原）一律經 `DocumentUriReader.readUtf8Document()`，強制實施 **`2 MB`（`MAX_IMPORT_BYTES`）位元組與字元上限**。 |
| **背景鬧鐘與 Doze 免疫** | `KIND_REMINDER` 與延後（Snooze）於具備精準鬧鐘授權時優先採 `AlarmManager.setAlarmClock`（附 `totalcheck://alarm/open/<cid>`）免疫 Doze；`KIND_AUTO_RESTORE` 採 `setExactAndAllowWhileIdle`；權限遭撤銷時平滑降級 `setAndAllowWhileIdle`。 |
| **Receiver 喚醒與過期補發** | `ReminderBroadcastReceiver` 與 `ReminderBootReceiver` 全程採 `goAsync()` + 非計數 `PARTIAL_WAKE_LOCK`（tag `totalcheck:reminder_wake`，`10 秒` 逾時並於 `finally` 釋放）；`ReminderBootReceiver` 監聽開機／更新／改時／時區／精準鬧鐘授權等 6 類廣播，保留週期提醒「略過一次」未來時間，並針對過去 **`12 小時`**內過期單次排程執行補發或補復原。 |
| **透明延後浮層安全閉環** | `SnoozeOverlayActivity`（`UI-50`）強制由通知欄「調時間」以 `PendingIntent.getActivity` 直啟（遵守 Android 12+ Notification Trampoline 禁令），設定 `taskAffinity=""`、`excludeFromRecents="true"`、`noHistory="true"`、`launchMode="singleInstance"` 隔離任務棧；僅在 `ReminderScheduler.scheduleSnooze` 成功後才清除原通知，任何取消動作均保留原通知。 |
| **小工具刷新節流與水波紋** | `WidgetSyncManager.notifyDataChanged` 先檢查桌面是否存有任一現役小工具（零小工具直接跳過），再以 **`45ms` 防抖合併**高頻 DB 異動；小工具項目勾選先走 `< 3ms` 記憶體熱路徑並給予 **`260ms` 延遲**讓系統水波紋完整呈現，同時補寫 `ItemStatusLogEntity`。 |
| **冷啟動防閃爍與語系一致** | `MainActivity` 與 `SnoozeOverlayActivity` 首幀訂閱 `ThemeConfig?` 為 `null` 時不渲染錯色畫面（主畫面以最短 `700ms` **啟動骨架屏**銜接）；同步語系快取 `AppLanguageManager` 於 `attachBaseContext`、小工具渲染器、通知頻道與種子初始化前包裹 Context，確保冷啟動零閃爍。 |
| **IME 1:1 進度卡與編輯單次鎖定** | 清單資訊卡依 `imeExtra / observedImeHeight` 1:1 收合，但於資訊卡設定面板開啟或頁籤行內改名期間必須凍結收合；項目行內編輯優先讀取 Android 11+ `WindowInsets.imeAnimationTarget` 單次鎖定置中座標（首尾項目虛擬位移補齊、背景項 `0.92f`/`0.25f` 淡化、鎖定捲動），消除鍵盤動畫期間多次跳動。 |
