# TotalCheck — 資料綱要、偏好鍵與 IPC 契約（`docs/DATA_CONTRACTS.md`）

> **核實基準**：100% 對齊現行原始碼常數與綱要

---

## 1. Room 資料庫綱要（`totalcheck.db`, `version = 6`）

- **實例化**：`AppDatabase.getInstance(context)` 採 Double-Checked Locking Singleton，**嚴禁使用 `fallbackToDestructiveMigration()`**。
- **無損遷移鏈（共 5 支）**：
  1. `MIGRATION_1_2`：建立 `reminders` 資料表與 `checklistId`、`itemId` 索引。
  2. `MIGRATION_2_3`：`check_items` 新增 `isArchived INTEGER NOT NULL DEFAULT 0`。
  3. `MIGRATION_3_4`：`check_items` 新增 `createdAt`、`updatedAt`、`lastCheckedAt`、`archivedAt`、`tags`、`note`、`quantity`、`priority`（並回填時間戳）；`reminders` 新增 `scheduleKind TEXT NOT NULL DEFAULT 'REMINDER'`；建立 `item_status_logs` 表與 3 組索引。
  4. `MIGRATION_4_5`：`reminders` 新增可空 `targetDateEpochDay INTEGER DEFAULT NULL`。
  5. `MIGRATION_5_6`：`reminders` 新增 `liveUpdateEnabled INTEGER NOT NULL DEFAULT 0` 與 `windowEndMinuteOfDay INTEGER DEFAULT NULL`。
- **即時動態跨午夜視窗規則（`LiveSessionWindowMath`）**：
  - 僅清單級 `KIND_REMINDER`（`itemId == null`）可啟用 `liveUpdateEnabled`；`KIND_AUTO_RESTORE` 與單品級提醒（`itemId != null`）強制排除。
  - 有效視窗須滿足 `startMinuteOfDay in 0..1439`、`windowEndMinuteOfDay in 0..1439` 且 `windowEndMinuteOfDay != startMinuteOfDay`；當 `endMinute < startMinute` 時視為**跨午夜至隔日**（`plusDays(1)`）。

| 資料表 (`tableName`) | Entity / DAO | 主鍵 / 外鍵 (FK) / 索引 | 完整欄位與預設值 |
| :--- | :--- | :--- | :--- |
| `checklists` | `ChecklistEntity` / `ChecklistDao` | PK：`id`（auto） | `id: Long`, `name: String`, `sortOrder: Int = 0`, `createdAt: Long` |
| `check_items` | `CheckItemEntity` / `ChecklistDao` | PK：`id`（auto）<br>FK：`checklistId → checklists.id`（`CASCADE`）<br>Index：`checklistId` | `id: Long`, `checklistId: Long`, `label: String`, `isChecked: Boolean = false`, `sortOrder: Int = 0`, `category: String = ""`, `iconKey: String = "default"`, `isArchived: Boolean = false`, `createdAt: Long`, `updatedAt: Long`, `lastCheckedAt: Long? = null`, `archivedAt: Long? = null`, `tags: String = ""`, `note: String = ""`, `quantity: Int = 1`, `priority: Int = 0` |
| `reminders` | `ReminderEntity` / `ReminderDao` | PK：`id`（auto）<br>FK1：`checklistId → checklists.id`（`CASCADE`）<br>FK2：`itemId → check_items.id`（`CASCADE`）<br>Indices：`checklistId`, `itemId` | `id: Long`, `checklistId: Long`, `itemId: Long? = null`（`null` 為清單級）, `hour: Int`, `minute: Int`, `repeatDaysBitmask: Int = 0`（`0` 單次，`Bit 0..6` 週一～週日）, `triggerEpochMillis: Long = 0L`, `onlyIfUnchecked: Boolean = true`, `isEnabled: Boolean = true`, `createdAt: Long`, `scheduleKind: String = "REMINDER"`（`"REMINDER"` \| `"AUTO_RESTORE"`）, `targetDateEpochDay: Long? = null`（與 `repeatDaysBitmask` 互斥，單次觸發後停用清除）, `liveUpdateEnabled: Boolean = false`, `windowEndMinuteOfDay: Int? = null`（`0..1439`） |
| `item_status_logs` | `ItemStatusLogEntity` / `ItemStatusLogDao` | PK：`id`（auto）<br>FK1：`itemId → check_items.id`（`CASCADE`）<br>FK2：`checklistId → checklists.id`（`CASCADE`）<br>Indices：`itemId`, `checklistId`, `occurredAt` | `id: Long`, `itemId: Long`, `checklistId: Long`, `actionType: String`（`CREATED` / `CHECKED` / `UNCHECKED` / `RENAMED` / `TAGS_UPDATED` / `ARCHIVED` / `UNARCHIVED` / `MIGRATED` / `AUTO_RESTORED` / `RESET` / `SCHEDULE_UPDATED`）, `previousValue: String = ""`, `newValue: String = ""`, `occurredAt: Long` |

---

## 2. Preferences DataStore 與冷啟動快取註冊表

### 2.1 Preferences DataStore（`name = "user_preferences"`, `data/preferences/UserPreferencesRepository.kt`・`UserPreferencesModels.kt`・`BackupPreferencesStore.kt`）

共 **22 個靜態鍵 + 2 組按 `appWidgetId` 隔離之動態鍵**：

| 分類 | 鍵名（字串常數） | 型別 | 預設值 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| **主題** | `is_dark_mode` | `Boolean` | `true` | 深色／淺色主題開關 |
| **主題** | `use_dynamic_color` | `Boolean` | `false` | Android 12+ Material You 動態取色（於 `UI-47d` 存色時自動改為 `false`） |
| **主題** | `custom_primary_argb` | `Int`（可缺省） | 未設定 | 自訂主強調色 ARGB 值；移除即回復 Curated 預設 |
| **主題** | `custom_tertiary_argb` | `Int`（可缺省） | 未設定 | 自訂待備色 ARGB 值；同時驅動 `secondary` 與 `tertiary` 角色 |
| **語言** | `app_language` | `String` | `"system"` | APP 顯示語系代碼（`"system"` / `"zh-Hant"` / `"en"`） |
| **觸覺** | `haptics_master_enabled` | `Boolean` | `true` | 觸覺回饋總開關（統一單一標準波形 `HapticEffectBank`，**無**三檔強度鍵） |
| **觸覺** | `haptics_ui_clicks_enabled` | `Boolean` | `true` | 觸覺分組 1：按鈕點擊、頁籤切換與開關確認 |
| **觸覺** | `haptics_list_and_drag_enabled` | `Boolean` | `true` | 觸覺分組 2：列表捲動跨項、過捲動邊界與拖曳排序／落位 |
| **觸覺** | `haptics_hold_and_wheel_enabled` | `Boolean` | `true` | 觸覺分組 3：長按蓄力、刪除環、3D 時間滾輪與延後滑桿刻度 |
| **音效** | `sounds_master_enabled` | `Boolean` | `true` | 純離線 `SoundPool` 操作音效總開關（跟隨系統音量、靜音／震動自動靜音） |
| **音效** | `sounds_ui_clicks_enabled` | `Boolean` | `true` | 音效分組 1：點擊、頁籤、勾選、彈窗開合、刪除、錯誤與語音啟停 |
| **音效** | `sounds_list_and_drag_enabled` | `Boolean` | `true` | 音效分組 2：新增項目／清單、全部完成和弦、拖曳抓起／換位／落位 |
| **音效** | `sounds_hold_and_wheel_enabled` | `Boolean` | `true` | 音效分組 3：長按蓄力達標、3D 時間滾輪、色相滑桿與延後刻度微滴答 |
| **離線語音** | `voice_input_mode` | `String` | `"inline"` | 離線語音輸入模式（`"inline"` 原地即時串流 / `"system_dialog"` 系統彈窗）；**排除跨機備份覆寫** |
| **離線語音** | `voice_preferred_service` | `String`（可缺省） | 未設定 | 手動指定之 `RecognitionService` `ComponentName` 字串；**排除跨機備份覆寫** |
| **標籤** | `tag_pool_json` | `String` | 預設 `"重要"` | 全域實心標籤池 JSON 陣列 `[{"name":"重要","iconKey":"star"}]` |
| **標籤** | `checklist_tag_pools_json` | `String` | `"{}"` | 依 `checklistId` 隔離之清單空心標籤池 `{"<checklistId>":[{"name":"<名稱>","iconKey":"<鍵名>"}]}` |
| **顯示文案** | `checklist_display_configs_json` | `String` | `"{}"` | 依 `checklistId` 隔離之單清單顯示文案物件（鍵含 `uncheckedLabel`、`checkedLabel`、`remainingPrefix`、`allDoneLabel`、`quickInputPlaceholder`；短標上限 4 字、全完成上限 6 字、輸入提示上限 24 字） |
| **常駐快增（本機專屬）** | `quick_add_notif_enabled` | `Boolean` | `false` | 軌道 B 通知列常駐快速新增總開關；屬裝置本機狀態，**排除跨機備份覆寫** |
| **常駐快增（本機專屬）** | `quick_add_checklist_id` | `Long` | `-1L` | 軌道 B 綁定之目標 `checklistId`（目標失效回退首張清單，零清單自動關閉）；**排除跨機備份覆寫** |
| **即時動態（本機專屬）** | `live_update_channel_mode` | `String` | `"AUTO"` | 軌道 A 渲染策略模式（`"AUTO"` / `"ANDROID_NATIVE"` / `"LEGACY"`）；屬裝置韌體相依，**排除跨機備份覆寫** |
| **即時動態（本機專屬）** | `active_live_sessions_json` | `String` | `"[]"` | 軌道 A 活躍工作階段陣列（欄位：`checklistId`, `startAtMillis`, `endAtMillis`, `source` [`"SCHEDULED"`/`"MANUAL"`], `dismissed`）；屬本機進行中狀態，**排除跨機備份覆寫** |
| **小工具（動態）** | `widget_selected_checklist_<appWidgetId>` | `Long` | 首張清單 ID | 指定桌面小工具實例當前綁定顯示之 `checklistId` |
| **小工具（動態）** | `widget_show_unchecked_<appWidgetId>` | `Boolean` | `false` | 指定桌面小工具實例是否啟用「只看未帶」篩選 |

### 2.2 同步冷啟動語系快取（`SharedPreferences`, `AppLanguage.kt`）

- **檔案名稱**：`PREFS_NAME = "totalcheck_language_sync"`（`Context.MODE_PRIVATE`）
- **鍵名**：`KEY_APP_LANGUAGE = "app_language"`（儲存 `AppLanguage.storageCode`：`"system"` / `"zh-Hant"` / `"en"`）
- **用途**：供 `MainActivity.attachBaseContext()`、`SnoozeOverlayActivity.attachBaseContext()`、`DirectWidgetRenderer`、`NotificationHelper` 與首次啟動種子清單於同步上下文零延遲取得正確語系，每次於 DataStore 變更語言時以 `.commit()` 同步寫入。

---

## 3. JSON 備份與傳輸編解碼契約

| 編解碼器 | Format / Version | 涵蓋範圍 | 相容性與安全規則 |
| :--- | :--- | :--- | :--- |
| **`AppBackupCodec`** | `totalcheck.app_backup.v1`<br>`schemaVersion = 1` | `preferences`（`isDarkMode`, `useDynamicColor`, `customPrimaryHex`, `customTertiaryHex`, `appLanguage`, `haptics` 4 鍵, `sounds` 4 鍵）、`globalTags`、全部 `checklists`（排序、顯示文案、清單標籤、活動與封存項目、提醒與自動復原排程，含清單級 `liveUpdateEnabled` / `windowEndMinuteOfDay`） | 1. 匯入舊版 JSON 自動忽略已移除之 `haptics.intensity`。<br>2. 舊版缺失 `sounds` 節點自動補齊預設全開；舊版提醒缺失 `liveUpdateEnabled` / `windowEndMinuteOfDay` 自動預設 `false` / `null` 雙向相容。<br>3. 刻意**排除跨機備份覆寫**裝置相依與本機專屬鍵：`VoiceInputSettings`（`voice_input_mode`, `voice_preferred_service`）與 4 組即時動態／常駐快增本機鍵（`quick_add_notif_enabled`, `quick_add_checklist_id`, `live_update_channel_mode`, `active_live_sessions_json`）。<br>4. 預設檔名 `TotalCheck_Backup_yyyyMMdd_HHmm.json`。 |
| **`ChecklistTransferCodec`** | `totalcheck.checklist.v1`<br>`schemaVersion = 1` | 單張清單結構化 JSON（`checklistName`, `items`, `checklistTags`, `referencedGlobalTags`, `reminders` 含 `liveUpdateEnabled` / `windowEndMinuteOfDay`, `displayConfig`）及精簡 Markdown 純文字匯出 | 剪貼簿匯入自動辨識單清單 JSON 或純文字／Markdown（舊版缺欄自動預設 `false` / `null`）；若偵測到單清單格式被送入全量還原流程則回傳 `SingleChecklistFormatDetected` 導引使用者。 |
| **`DocumentUriReader`** | SAF UTF-8 安全讀取 | 統一服務單清單檔案匯入與全量備份檔案還原 | 強制實施 **`MAX_IMPORT_BYTES = 2 MB`**（位元組與字元雙上限）防 OOM，統一解析 `OpenableColumns.DISPLAY_NAME`。 |

---

## 4. 純離線權限與跨元件 IPC 註冊表

### 4.1 權限與 `<queries>`（`AndroidManifest.xml`）

- **允許宣告之純離線權限（共 8 項，嚴禁 `INTERNET`）**：
  `POST_NOTIFICATIONS`、`POST_PROMOTED_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`、`VIBRATE`、`RECORD_AUDIO`。
- **允許宣告之 `<queries>`（共 4 項，僅供離線語音服務探索）**：
  - `<intent><action android:name="android.speech.RecognitionService" /></intent>`
  - `<intent><action android:name="android.speech.action.RECOGNIZE_SPEECH" /></intent>`
  - `<package android:name="com.google.android.tts" />`
  - `<package android:name="com.google.android.as" />`
- **已宣告元件（2 Activity + 5 Receiver + 1 Service）**：
  `MainActivity`、`SnoozeOverlayActivity`、`TotalCheckWidgetReceiver`、`TotalCheckCounterWidgetReceiver`、`ReminderBroadcastReceiver`、`ReminderBootReceiver`、`LiveNotificationActionReceiver`（`android:exported="false"`）、`TotalCheckWidgetViewsService`。

### 4.2 通知頻道隔離命名空間、Intent Extra 與位元位移 RequestCode 編碼空間

全應用程式 4 組通知頻道與通知 ID 命名空間採高位隔離，杜絕單例、軌道 A、軌道 B 與工程測試互相覆蓋：

| 頻道 ID（實碼常數） | 重要性 / 靜音設定 | 通知 ID 命名空間（實碼） | 職責來源 |
| :--- | :--- | :--- | :--- |
| `totalcheck_reminders_channel` | `IMPORTANCE_HIGH`（震動、指示燈） | `1..0x0FFFFFFF`（按 `reminderId` 雜湊或映射） | `NotificationHelper`（定時清點提醒與 3 鍵 Direct Action） |
| `totalcheck_live_session_channel` | `IMPORTANCE_DEFAULT`（關閉角標） | `0x20000000 or (checklistId.toInt() and 0x00FFFFFF)` | 軌道 A `LiveSessionCoordinator` / `LiveSurfaceRenderer`（每張清單獨立常駐進度） |
| `totalcheck_quick_add_channel` | `IMPORTANCE_LOW`（關閉角標、`setSound(null, null)`、停用震動／指示燈） | 單例 `0x30000001`（`QUICK_ADD_NOTIFICATION_ID`） | 軌道 B `QuickAddNotificationManager`（選定清單常駐 `RemoteInput` 快速新增） |
| `totalcheck_live_poc_channel` | `IMPORTANCE_DEFAULT`（關閉角標） | `0x200000F1`（Android 16 Native PoC）、`0x200000F2`（HyperIsland Kit PoC） | `LiveUpdatePocTester`（`UI-52` 工程診斷雙通道測試） |

全應用程式之 `PendingIntent` 請求碼統一由 `data/common/PendingIntentRequestCodes.kt` 編碼器產生：
- **位元位移規格**：`PendingIntentRequestCodes.encode(kind, id) = ((kind and 0xFF) shl 24) or (id and 0x00FFFFFF)`
- **位元配置**：高 8 位（`bit 24..31`）存放不重疊功能號段 `kind`，低 24 位（`bit 0..23`）存放實體 ID（`appWidgetId`、`reminderId`、`checklistId`、`stableKey` 或 `notificationId`），徹底杜絕跨子系統碰撞覆蓋。

| 位元號段 (`kind`) | 來源 → 目標元件 | Action / Extra 常數（實碼） | URI Scheme / `PendingIntentRequestCodes` 常數 | 行為契約與安全紅線 |
| :--- | :--- | :--- | :--- | :--- |
| **`0x01`～`0x09`**<br>（小工具子系統） | 小工具操作 → `TotalCheckWidgetReceiver` / `MainActivity` | `ACTION_WIDGET_COMMAND = "com.example.totalcheck.widget.ACTION_COMMAND"`<br>`EXTRA_COMMAND = "extra_widget_command"`, `EXTRA_ITEM_ID = "extra_widget_item_id"`, `EXTRA_CHECKLIST_ID = "extra_widget_checklist_id"`, `EXTRA_DIRECTION = "extra_widget_direction"`<br>命令：`toggle_item`, `toggle_filter`, `show_all`, `switch_checklist`, `reset_stage`, `force_reset`, `open_app`<br>`MainActivity`：`extra_widget_checklist_id`, `extra_auto_focus_input` | `WIDGET_LIST_TEMPLATE (0x01)` (`totalcheck://widget/<id>/list`)<br>`WIDGET_TOGGLE_FILTER (0x02)`<br>`WIDGET_RESET_STAGE (0x03)`<br>`WIDGET_PREV_CHECKLIST (0x04)`<br>`WIDGET_NEXT_CHECKLIST (0x05)`<br>`WIDGET_FORCE_RESET (0x06)`<br>`WIDGET_SHOW_ALL (0x07)`<br>`WIDGET_OPEN_APP (0x08)` (`totalcheck://widget/<id>/checklist/<cid>`)<br>`WIDGET_OPEN_APP_ADD (0x09)` (`totalcheck://widget/<id>/add/<cid>`)<br>命令 URI：`totalcheck://widget/<id>/cmd/<cmd>/<dir>` | 全採 `FLAG_IMMUTABLE`（`WIDGET_LIST_TEMPLATE` 依系統規定搭配 `FLAG_MUTABLE` 供 `<ListView>` 填充 `fillInIntent` 除外）；先經 `WidgetSyncManager.tryHandleFastCommand` 熱路徑（勾選項目延遲 `260ms` 展現水波紋、寫入異動紀錄並觸發 `LiveUpdateSyncPort`）；`+ 新增` 攜帶 `extra_auto_focus_input = true`。 |
| **`0x10`～`0x13`**<br>（提醒／延後／即時動態結束鬧鐘） | `AlarmManager` → `ReminderBroadcastReceiver` / `LiveNotificationActionReceiver` / `MainActivity` | `ACTION_FIRE_REMINDER`, `ACTION_FIRE_SNOOZE`（`ReminderBroadcastReceiver`）<br>`ACTION_LIVE_SESSION_END = "com.example.totalcheck.liveupdate.ACTION_LIVE_SESSION_END"`（`LiveNotificationActionReceiver`）<br>Extras：`extra_reminder_id`, `extra_reminder_checklist_id`, `extra_reminder_item_id`, `extra_reminder_only_if_unchecked`；`extra_live_checklist_id`, `extra_live_end_at_millis` | `REMINDER_FIRE (0x10)` (`totalcheck://reminder/fire/<rid>`)<br>`REMINDER_SHOW_ALARM (0x11)` (`totalcheck://alarm/open/<cid>`)<br>`REMINDER_SNOOZE (0x12)` (`totalcheck://reminder/snooze/<key>`)<br>`KIND_LIVE_SESSION_END_ALARM (0x13)` (`totalcheck://live_session/end/<cid>`) | `KIND_REMINDER` 與延後優先採 `setAlarmClock`（`REMINDER_SHOW_ALARM` 作為 `showIntent`）；`KIND_AUTO_RESTORE` 與 `0x13` 採 `setExactAndAllowWhileIdle`（皆為 `FLAG_IMMUTABLE`），到點經 `LiveNotificationActionReceiver` 收島。 |
| **`0x20`～`0x24`**<br>（一般提醒通知欄動作） | 通知欄（`totalcheck_reminders_channel`）→ `MainActivity` / `ReminderBroadcastReceiver` / `SnoozeOverlayActivity` | 通知 3 鍵 Direct Actions：<br>1. **`+5 分`** → `ACTION_SNOOZE_5M`（相容 `ACTION_SNOOZE_15M`）+ `extra_snooze_minutes = 5`<br>2. **`調時間`** → **`PendingIntent.getActivity`** 直啟 `SnoozeOverlayActivity`（Extras：`extra_snooze_notification_id`, `extra_snooze_reminder_id`, `extra_snooze_checklist_id`, `extra_snooze_item_id`, `extra_snooze_only_if_unchecked`, `extra_snooze_title`）<br>3. **`✓ 全備` / `✓ 已備`** → `ACTION_MARK_ALL_CHECKED` / `ACTION_MARK_ITEM_CHECKED` | `NOTIF_CONTENT (0x20)` (`totalcheck://notification/open/<cid>/<iid>`)<br>`NOTIF_SNOOZE_ACTION (0x21)` (`totalcheck://notif/<nid>/snooze`)<br>`NOTIF_MARK_ALL_ACTION (0x22)` (`totalcheck://notif/<nid>/mark_all`)<br>`NOTIF_MARK_ITEM_ACTION (0x23)` (`totalcheck://notif/<nid>/mark_item`)<br>`NOTIF_SNOOZE_OVERLAY_ACTION (0x24)` (`totalcheck://notif/<nid>/snooze_overlay`) | 全採 `FLAG_IMMUTABLE`；通知頻道建立與文案全面套用 `AppLanguageManager.wrapContext`；`調時間` 強制使用 `getActivity` 遵守 Android 12+ Notification Trampoline 禁令；`SnoozeOverlayActivity` 須在排程成功後方取消原通知。 |
| **`0x25`～`0x28` 與 `0x2F`**<br>（雙軌通知與診斷 PoC） | 雙軌通知／PoC → `LiveNotificationActionReceiver` / `MainActivity` | `ACTION_QUICK_ADD_REPLY = "com.example.totalcheck.liveupdate.ACTION_QUICK_ADD_REPLY"`（`RemoteInput` key `"key_quick_add_text"`）<br>`ACTION_LIVE_SESSION_DISMISS = "com.example.totalcheck.liveupdate.ACTION_LIVE_SESSION_DISMISS"`<br>Extras：`extra_live_checklist_id`, `extra_live_end_at_millis`, `extra_widget_checklist_id` | `KIND_QUICK_ADD_REPLY (0x25)` (`totalcheck://quick_add/reply/<cid>`)<br>`KIND_QUICK_ADD_OPEN (0x26)` (`totalcheck://quick_add/open/<cid>`)<br>`KIND_LIVE_SESSION_DISMISS (0x27)` (`totalcheck://live_session/dismiss/<cid>`)<br>`KIND_LIVE_SESSION_OPEN (0x28)` (`totalcheck://live_session/open/<cid>`)<br>`NOTIF_LIVE_UPDATE_POC (0x2F)` (`totalcheck://live_poc/open/<nid>`) | **`KIND_QUICK_ADD_REPLY (0x25)` 為全專案通知系統唯一允許使用 `FLAG_MUTABLE` 之 `PendingIntent`**：強制顯式綁定 `LiveNotificationActionReceiver::class.java`（`exported="false"`）＋ `ACTION_QUICK_ADD_REPLY` ＋ 唯一 `data` URI，其餘 `0x26`～`0x28` 與移位後之 `0x2F` 一律強制 `FLAG_IMMUTABLE`。 |
| **系統廣播** | Android 系統 → `ReminderBootReceiver` | `BOOT_COMPLETED`, `QUICKBOOT_POWERON`, `MY_PACKAGE_REPLACED`, `TIME_SET`/`TIME_CHANGED`, `TIMEZONE_CHANGED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` | 無 | 以 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 重掛全部 `isEnabled = true` 排程（保留週期「略過一次」未來時間並補發過去 `12 小時` 內過期單次排程），並同步恢復軌道 A 與軌道 B 雙軌通知。 |
