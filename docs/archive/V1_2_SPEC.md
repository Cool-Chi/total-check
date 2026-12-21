# TotalCheck `v1.2.0` 技術規格書（`.local-plans/V1_2_SPEC.md`）

> **目標版本**：`v1.2.0`（`versionCode = 10200`，開發期維持 `v1.1.0` 不提前改版號）｜**開發分支**：`feat/v1.2-live-updates-notifications`
> **適用範圍**：本機 Agent 與 AI Studio 共用之唯一技術規格基準（純技術契約，不含 `/goal` 本機編排劇本）。

---

## 1. 版本願景與雙軌通知架構

`v1.2.0` 在嚴守「100% 純離線、單一 `:app` 模組、0 `INTERNET` 權限、原位排序不沉底」前提下，建置可長期擴充的**即時動態（Live Update）基礎設施**並全面升級通知體驗，拆分為兩條互不干擾的通知軌道：

1. **軌道 A：時段視窗型 Live Session（Time-Windowed Live Session）**
   - 針對固定時段必做任務（如每日早間維生素）或臨時出門清點，於設定起訖時間窗自動上島（或於清單設定頁手動臨時啟動 60 分鐘視窗），即時同步完成進度。
   - **全部項目勾選完成後立即自動收島**；超時到點自動結束；使用者手動滑掉後記錄為 `DISMISSED`，本輪視窗內不再重複彈出。
   - 點擊通知本體維持單純行為：以 `PendingIntent.getActivity` 帶 `EXTRA_WIDGET_CHECKLIST_ID` 直接開啟對應清單頁。
2. **軌道 B：選定清單常駐快速新增（Pinned Quick-Add via `RemoteInput`）**
   - 獨立低干擾常駐通知，讓使用者於全域設定（`UI-47c`）指定一張常用清單常駐於通知列底部，隨時免開 App 透過 `RemoteInput` 鍵入單項或多項文字，統一**置頂**寫入該清單並即時刷新進度、小工具與 Live Session。

---

## 2. 實機 PoC 驗證定案與三層渲染策略

經 Phase 0 於小米 17T（HyperOS 3 / Android 16）實機驗證，Android 16 原生即時動態通知與 `io.github.d4viddf:hyperisland_kit:0.4.5` 焦點通知皆可成功上島、同步變動進度（`hyperisland_kit` 具系統級進度環）並乾淨收回。`data/liveupdate/` 採**策略模式（Strategy Pattern）**建立 `LiveSurfaceRenderer` 介面與三層實作：

| 優先級 | 渲染器實作 | 啟用條件與行為 | 降級規則 |
| :---: | :--- | :--- | :--- |
| **1** | `HyperIslandLiveRenderer` | 通道模式為 `AUTO` 且 `ReminderReliabilityChecker.isXiaomiOrHyperOsDevice() == true`；透過 `hyperisland_kit:0.4.5` 輸出焦點通知＋進度環＋剩餘時間／計數 | 任何建構或系統異常由 `runCatching` 攔截，自動無縫回退至優先級 2 或 3 |
| **2** | `Android16LiveUpdateRenderer` | `Build.VERSION.SDK_INT >= 36`（非小米預設，或模式覆寫為 `ANDROID_NATIVE`）；使用 `NotificationCompat.ProgressStyle` + `setRequestPromotedOngoing(true)` + `shortCriticalText`（如 `"1/3"`） | 低於 API 36 或發送異常時回退至優先級 3 |
| **3** | `LegacyOngoingLiveRenderer` | API 26–35 預設（或模式覆寫為 `LEGACY`）；標準 `NotificationCompat` 進行中進度條通知 | 兜底層，全版本零崩潰 |

---

## 3. 通知頻道、ID 命名空間與 IPC 號段契約

### 3.1 獨立通知頻道與 ID 隔離

| 軌道 | Channel ID | 重要度與防打擾 | Notification ID 命名空間 |
| :--- | :--- | :--- | :--- |
| **既有鬧鐘提醒** | `totalcheck_reminders_channel` | `IMPORTANCE_HIGH`（不變） | `reminder.id`（`1..0x0FFFFFFF`）或 `10_000_000+` |
| **軌道 A：Live Session** | `totalcheck_live_session_channel` | `IMPORTANCE_DEFAULT` + `setOnlyAlertOnce(true)`（上島首發後更新進度全程靜默） | `0x20000000 or (checklistId.toInt() and 0x00FFFFFF)` |
| **隱藏診斷測試** | `totalcheck_live_session_channel` | 同上（供 `UI-05` 長按測試） | `0x21000001`（測試 A）/ `0x21000002`（測試 B） |
| **軌道 B：常駐快速新增** | `totalcheck_quick_add_channel` | `IMPORTANCE_LOW` + `setOngoing(true)`（完全靜默） | `0x30000001`（單例固定） |

### 3.2 `PendingIntentRequestCodes.kt` 擴充號段與安全邊界

現有位元編碼 `((kind and 0xFF) shl 24) or (id and 0x00FFFFFF)` 保持不變，新增 5 組 `kind`（`id` 參數嚴格限低 24 位元安全值）：

| 常數名稱 | `kind` | 對應元件與 Intent Flag | 用途 |
| :--- | :---: | :--- | :--- |
| `KIND_LIVE_SESSION_END_ALARM` | `0x13` | `getBroadcast` / `FLAG_IMMUTABLE` | AlarmManager 排程時段視窗結束自動收島 |
| `KIND_QUICK_ADD_REPLY` | `0x25` | `getBroadcast` / **`FLAG_MUTABLE`**（唯一允許） | `RemoteInput` 常駐快速新增送出；強制綁定顯式 `LiveNotificationActionReceiver::class.java` 與唯一 `data` URI (`totalcheck://quick_add/reply/<cid>`) |
| `KIND_QUICK_ADD_OPEN` | `0x26` | `getActivity` / `FLAG_IMMUTABLE` | 點擊常駐快速新增通知本體開啟對應清單頁（帶 `EXTRA_WIDGET_CHECKLIST_ID`） |
| `KIND_LIVE_SESSION_DISMISS` | `0x27` | `getBroadcast` / `FLAG_IMMUTABLE` | Live Session `DeleteIntent`，使用者手動滑掉時標記 `DISMISSED` 防重彈 |
| `KIND_LIVE_SESSION_OPEN` | `0x28` | `getActivity` / `FLAG_IMMUTABLE` | 點擊 Live Session 膠囊／通知開啟對應清單頁（帶 `EXTRA_WIDGET_CHECKLIST_ID`） |

> **安全紅線（`ADR-12` / `ADR-13`）**：嚴禁透過 Broadcast Trampoline 開啟 Activity；所有背景 Receiver 入口全程包覆 `withBroadcastWakeLock`（`goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK`）；新增 Receiver 須同步宣告於 `AndroidManifest.xml`（`exported="false"`）並補齊 `app/proguard-rules.pro` `-keep` 規則。

---

## 4. 資料層與持久化契約

### 4.1 Room `v5 -> v6` 無損遷移（`AppDatabase` & `ReminderEntity`）

- `AppDatabase` 升版至 `version = 6`，撰寫 `MIGRATION_5_6`（嚴守 `Guard 5`，禁止破壞性遷移）：
  ```sql
  ALTER TABLE reminders ADD COLUMN liveUpdateEnabled INTEGER NOT NULL DEFAULT 0;
  ALTER TABLE reminders ADD COLUMN windowEndMinuteOfDay INTEGER DEFAULT NULL;
  ```
- `ReminderEntity` 主建構子尾端新增具預設值欄位：`val liveUpdateEnabled: Boolean = false`、`val windowEndMinuteOfDay: Int? = null`（值域 `0..1439`）。
- **跨午夜時段計算規則（純 Kotlin 可測函式）**：
  - 設開始時間為 `startMinute = hour * 60 + minute`，結束時間為 `endMinute = windowEndMinuteOfDay`。
  - 僅在 `liveUpdateEnabled == true && endMinute != null && endMinute != startMinute` 時視為有效時段視窗。
  - 若 `endMinute > startMinute`：結束時間為觸發當日之 `endMinute`。
  - 若 `endMinute < startMinute`：自動視為**跨午夜至隔日**之 `endMinute`（例如 `22:00 ~ 02:00`）。
  - 僅清單層級 `KIND_REMINDER` 支援 Live Session；`KIND_AUTO_RESTORE` 維持靜默還原，不觸發通知或 Live Session。
- **`AppBackupCodec` 雙向相容**：匯出提醒物件時寫入 `liveUpdateEnabled` 與 `windowEndMinuteOfDay`；匯入 `v1.1.0` 舊版備份缺欄時補預設值 `false` 與 `null`。

### 4.2 DataStore 新增本機偏好鍵（排除於跨機備份覆寫）

於 `UserPreferencesModels.kt` / `BackupPreferencesStore.kt` / `UserPreferencesRepository.kt` 新增 4 組本機裝置專屬鍵（比照 `VoiceInputSettings` 不納入 `AppBackupCodec` 跨機覆寫）：

1. `quick_add_notif_enabled`（`Boolean`，預設 `false`）：常駐快速新增通知開關。
2. `quick_add_checklist_id`（`Long`，預設 `-1L`）：常駐快速新增綁定之目標清單 ID。
   - **失效防呆**：刪除清單或全量備份覆蓋還原時，若目標清單已不存在，自動回退至剩餘第一張清單 ID；若無任何清單則安全關閉並取消通知。
3. `live_update_channel_mode`（`String`，預設 `"AUTO"`，值域 `AUTO` / `ANDROID_NATIVE` / `LEGACY`）：供長按 `UI-05` 隱藏診斷面板切換除錯用。
4. `active_live_sessions_json`（`String`，預設 `"[]"`）：記錄進行中與本輪已手動滑掉（`DISMISSED`）的 Live Session 輕量快照（含 `checklistId`、`startAtMillis`、`endAtMillis`、`source` [`SCHEDULED`/`MANUAL`]、`dismissed`），供跨行程存活與 `ReminderBootReceiver` 重開機恢復。

### 4.3 批次置頂寫入與三端同步鏈路（SSOT）

- **`ChecklistRepository.prependItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>): List<Long>`**：
  - 保留既有 `appendItemsToChecklist`（尾端附加）不破壞匯入流程；新增專屬批次置頂方法。
  - 在單一 `runInTransaction` 內讀取 `baseMin = dao.getMinItemSortOrder(checklistId) ?: 1`，過濾空白標籤後依原輸入順序以 `baseMin - validItems.size + index` 寫入 `sortOrder`（例如輸入 `"護照 充電器"` 時，`護照` 排在最頂端、`充電器` 緊隨其後，皆位於原有項目之上），並寫入 `CREATED` 紀錄。
  - 交易提交後於外層觸發 `widgetSyncPort.notifyDataChanged()` 與 `liveUpdateSyncPort.notifyDataChanged()`。
- **`LiveUpdateSyncPort`（新增於 `RepositoryPorts.kt`）**：
  - 定義 `notifyDataChanged()`（防抖合併）與 `notifyDataChangedNow()`（背景即時同步），預設 `NoOpLiveUpdateSyncPort` 確保既有單元測試零破壞。
  - 掛載於 `ChecklistRepository`、`ReminderRepository`、`ItemStatusMutationHelper` 所有交易提交後出口，以及 `ReminderBroadcastReceiver` 與 `ReminderBootReceiver` 批次結尾。

---

## 5. 核心管線與 UI 互動規格

### 5.1 Live Session 生命週期（`LiveSessionCoordinator`）

1. **排程觸發**：`ReminderBroadcastReceiver` 觸發 `ACTION_FIRE_REMINDER` 時，若該提醒為清單級且啟用有效時段視窗：
   - 依既有邏輯發送一般提醒（若設定 `onlyIfUnchecked` 且已全勾完則略過上島）。
   - 建立 `SCHEDULED` Live Session（`startAtMillis = now`，`endAtMillis = computedEndMillis`），透過 `ReminderScheduler` 註冊 `KIND_LIVE_SESSION_END_ALARM` 收島鬧鐘，並立即呼叫 `LiveSurfaceRenderer` 上島。
2. **手動臨時上島**：使用者於 `UI-22c` 點擊「啟動即時動態」後，為當前清單建立預設 **60 分鐘**的 `MANUAL` Live Session（若該清單已全勾完則以 Snackbar 提示無需啟動；若該清單已有活躍 Live Session 則可於同一按鈕一鍵提前結束收島），註冊結束鬧鐘並立即上島。
3. **即時同步與自動收島**：任意來源（App、小工具、`RemoteInput`、自動復原）變更清單項目後，`LiveSessionCoordinator` 經 `Mutex` + `45ms` 防抖重算所有活躍 Session：
   - 若清單已刪除、`now >= endAtMillis` 或 `totalCount > 0 && checkedCount >= totalCount`：自動清除該通知、取消結束鬧鐘並自 `active_live_sessions_json` 移除。
   - 若 `dismissed == true`：跳過重送通知，等待視窗過期後自然清理。
   - 其餘活躍狀態：重繪最新進度（`checkedCount / totalCount` 與剩餘時間）。
4. **開機與時區恢復**：`ReminderBootReceiver` 於開機、App 更新、改時間或改時區後，重建所有未過期且未完成之 Live Session 與其結束鬧鐘，同時若 `quick_add_notif_enabled == true` 則自動恢復常駐快速新增通知。

### 5.2 常駐快速新增管線（`QuickAddNotificationManager` & `LiveNotificationActionReceiver`）

- 啟用後顯示單例常駐通知 `0x30000001`，副標題顯示綁定清單名稱與即時進度（如 `待買清單 · 2/5`），附加 `RemoteInput` 動作鍵（提示文字如「輸入項目，空白或逗號可一次多筆」）。
- 使用者送出後，`LiveNotificationActionReceiver` 於 `withBroadcastWakeLock` 內解析 `RemoteInput` 文字 -> `ChecklistTextParser.parse()` -> `ChecklistRepository.prependItemsToChecklist()` -> 立刻以同 ID `0x30000001` 重發通知結束輸入轉圈並更新最新計數 -> 同步刷新小工具與 Live Session。

### 5.3 UI 元件與介面修改規格（0 硬編碼色票，三語系 100% 同步）

1. **`UI-42` 提醒設定彈窗（`ui/main/reminder/`）**：
   - 僅針對**清單層級提醒**顯示「啟用即時動態（Live Update）」開關（單品提醒與自動復原不顯示）。
   - 開啟後展開「結束時間」設定列，點擊複用既有 `UI-43`（`SmartFourSlotTimeInput` / `TactileDrumWheel`）設定自訂結束時間點（預設開始時間 `+60` 分鐘）；若結束時間等於開始時間則提示調整不可相等，跨午夜時顯示「隔日 HH:mm」輔助標籤。
2. **`UI-22c` 資訊卡一般設定（`ui/main/infocard/`）**：
   - 新增「即時動態（Live Update）」操作列：顯示當前清單是否正在進行 Live Session；未啟動時顯示「啟動即時動態（60 分鐘）」，進行中顯示剩餘時間與「結束即時動態」按鈕。
3. **`UI-47c` 全域設定面板（`ui/main/settings/global/`）**：
   - 新增 **「通知列常駐快速新增」設定卡（`UI-51`）**：提供總開關與目標清單下拉／膠囊選擇器；切換清單或開關立即更新常駐通知。
   - 升級既有通知可靠度健檢卡片：API 36+ 新增 `canPostPromotedNotifications()` 授權狀態列與一鍵跳轉系統即時動態設定頁按鈕（包覆 `ActivityNotFoundException`）。
4. **`UI-05` 長按隱藏診斷面板升級（`ui/main/modal/LiveUpdateDiagnosticsModal.kt`，`UI-52`）**：
   - 保留 Phase 0 的測試 A（Android 16 原生）、測試 B（`hyperisland_kit`）、清除按鈕與系統環境檢視。
   - 新增「渲染通道覆寫切換（自動 / 強制 Android 16 原生 / 強制標準降級）」與目前活躍 Live Session 狀態檢視，作為長期除錯入口。

---

## 6. 分階段交付規劃與總驗收標準

| Phase | 目標模組與核心交付 | 預估異動檔數 |
| :---: | :--- | :---: |
| **Phase 1** | Room `v5 -> v6`、`ReminderEntity` 跨午夜計算、`PendingIntentRequestCodes` 擴充、DataStore 4 鍵、`prependItemsToChecklist`、`LiveUpdateSyncPort`、`AppBackupCodec` 相容與純 JVM 單測 | ~13 檔 |
| **Phase 2** | `data/liveupdate/` 三層渲染引擎、`LiveSessionCoordinator`、`QuickAddNotificationManager`、`LiveNotificationActionReceiver`、`ReminderScheduler`/`BroadcastReceiver`/`BootReceiver` 串接、`AndroidManifest.xml` 與純 JVM 單測 | ~14 檔 |
| **Phase 3A** | `MainViewModel` 狀態流與動作串接、`UI-42` 時段視窗設定、`UI-22c` 手動臨時上島入口與對應單測 | ~11 檔 |
| **Phase 3B** | `UI-47c` 常駐快速新增設定卡（`UI-51`）＋通知健檢升級、`UI-05` 隱藏診斷面板升級（`UI-52`）、三語系 100% 同步與 UI 狀態單測 | ~11 檔 |
| **Phase 4** | 6 份 `docs/*.md` 分冊校正（含新增 ADR 記錄核准純離線套件與雙軌通知）、本機 `AGENTS.md` / `PROJECT_STATE.md` / `proguard-rules.pro` 校正、全驗證與 Release APK 上傳 Drive | ~10 檔 |

**全階段完成驗收標準**：
- `scripts/verify-guards.ps1` 8 項守門全綠（0 違規、Guard 6 0 豁免 0 債務）、Merged Manifest 維持 0 `INTERNET`。
- `.\gradlew testDebugUnitTest`、`.\gradlew assembleDebugAndroidTest` 與 `.\gradlew :app:assembleRelease` 全綠。
- 實機確認：排程時段自動上島＋全勾完自動收島、手動臨時上島與提前結束、常駐通知列 `RemoteInput` 置頂多項寫入與三端同步、長按 `UI-05` 診斷面板正常。
