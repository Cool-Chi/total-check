<!-- tpl: DATA_CONTRACTS v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 資料與介面契約 (`DATA_CONTRACTS.md`)

> 寫入者: AI Studio 於收尾 Phase 寫入 (AGENTS §5.3), 本機審. 本檔為持久層, 鍵值, 備份與權限契約唯一家; 數值與版號以實碼為準, 遷移歷史不入.

## 1. 資料庫與遷移

| 契約 (路徑#符號) | 一句話契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- |
| `app/src/main/kotlin/com/example/totalcheck/data/local/AppDatabase.kt#AppDatabase` | Singleton, Room `v7` 無損遷移鏈 (含 `MIGRATION_6_7`) | `Guard 5` |
| `app/src/main/kotlin/com/example/totalcheck/data/local/ChecklistEntity.kt#ChecklistEntity` | checklists 主表 (id/sortOrder) | `ADR-001` |
| `app/src/main/kotlin/com/example/totalcheck/data/local/CheckItemEntity.kt#CheckItemEntity` | check_items 子表 (FK CASCADE) | `ADR-001` |
| `app/src/main/kotlin/com/example/totalcheck/data/local/ReminderEntity.kt#ReminderEntity` | reminders 排程表 (FK CASCADE, 含 `KIND_LIVE_UPDATE` 與 `liveIconEmoji` Token 欄位) | `ADR-011, ADR-016` |
| `app/src/main/kotlin/com/example/totalcheck/data/local/ItemStatusLogEntity.kt#ItemStatusLogEntity` | item_status_logs 異動紀錄表 | `Guard 5` |
| `app/src/main/kotlin/com/example/totalcheck/data/model/LiveIconSpec.kt#LiveIconSpec` | `liveIconEmoji` 免遷移 Token 協定 (`null` / `icon:` / `text:`) 與舊版回退 | `ADR-016, Guard 5` |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionWindowMath.kt#LiveSessionWindowMath` | 清單與單項目提醒跨午夜視窗規則 | `ADR-016` |

- `AppDatabase` 採 DCL 單例 (`version = 7`, 經 `MIGRATION_1_2` 至 `MIGRATION_6_7` 補齊 `reminders.liveIconEmoji`), 嚴禁使用 `fallbackToDestructiveMigration()` (Guard 5)
- 清單級 (`itemId == null`) 與單項目 (`itemId != null`) 之 `KIND_REMINDER` 與獨立即時動態 `KIND_LIVE_UPDATE` 皆可設定 `liveUpdateEnabled`, `windowEndMinuteOfDay` 與可選 `liveIconEmoji`; `KIND_AUTO_RESTORE` 強制排除 (ADR-011, ADR-016)
- `ReminderEntity.liveIconEmoji` 維持 Room `v7` 零遷移重用, 透過 `LiveIconSpec` 前綴協定區分三種語意: `null` 或空白對應預設鈴鐺 (`DefaultBell`); `"icon:<key>"` 經 `AppIconCatalog.findByKey()` 驗證 20 組主庫鍵後解析為 `LibraryIcon` (無效鍵回退 `DefaultBell`); `"text:<1..2字>"` 經 `LiveIconSpec.sanitizeCustomText()` 去控制字元並依 UAX #29 擴充規則擷取 1..2 個完整字素簇 (含複合 Emoji/旗幟/膚色修飾符) 解析為 `CustomText` (清洗後為空回退 `DefaultBell`); 舊版不具前綴之裸 Emoji 字串 (如 `"💊"`) 於讀取與匯入時一律自動回退預設鈴鐺 (ADR-016, Guard 5)
- 即時動態有效視窗須滿足起訖皆在 `0..1439` 且 `end != start`; `end < start` 視為跨午夜至隔日 (`plusDays(1)`) (ADR-016)

## 2. 偏好與鍵值

| 契約 (路徑#符號) | 一句話契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- |
| `app/src/main/kotlin/com/example/totalcheck/data/preferences/BackupPreferencesStore.kt#UserPreferencesKeys` | DataStore 鍵定義 | `ADR-004, ADR-017` |
| `app/src/main/kotlin/com/example/totalcheck/data/preferences/UserPreferencesRepository.kt#themeConfig` | 主題/感官/標籤/雙軌讀寫 | `ADR-009, ADR-014` |
| `app/src/main/kotlin/com/example/totalcheck/data/preferences/ChecklistDisplayConfig.kt#ChecklistDisplayConfig` | 單清單顯示文案與長度上限 | `ADR-015` |
| `app/src/main/kotlin/com/example/totalcheck/data/preferences/AppLanguage.kt#AppLanguageManager` | totalcheck_language_sync 快取 | `ADR-015` |

- 離線語音本機鍵 `voice_input_mode` 與 `voice_preferred_service` 排除跨機備份覆寫 (ADR-004)
- 常駐快增本機鍵 `quick_add_notif_enabled` 與 `quick_add_checklist_id` 排除跨機備份覆寫; 目標失效回退首張, 零清單自動關閉 (ADR-017)
- 即時動態本機鍵 `live_update_channel_mode`, `active_live_sessions_json` (含清單可選 `previewItemId` 預覽游標, 向下相容舊紀錄) 與 `checklist_live_progress_styles_json` (供非超級島降級路徑相容讀取, `UI-22d` 已移除樣式切換介面, 預設 `CONTINUOUS`, 容錯忽略孤兒鍵) 排除跨機備份覆寫 (ADR-017)
- `totalcheck_language_sync` 同步快取 `app_language` 供冷啟動與小工具零延遲讀取, 變更語系須以 `.commit()` 寫入 (ADR-015)

## 3. 備份與還原

| 契約 (路徑#符號) | 一句話契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- |
| `app/src/main/kotlin/com/example/totalcheck/data/parser/AppBackupCodec.kt#AppBackupCodec` | 全量備份 v1 與本機鍵排除 | `ADR-004, ADR-014, ADR-017` |
| `app/src/main/kotlin/com/example/totalcheck/data/parser/ChecklistTransferCodec.kt#ChecklistTransferCodec` | 單清單 JSON/Markdown 傳輸 | `ADR-010` |
| `app/src/main/kotlin/com/example/totalcheck/data/io/DocumentUriReader.kt#MAX_IMPORT_BYTES` | SAF UTF-8 2MB 雙上限讀取 | `ADR-018` |

- 全量備份忽略已移除 `haptics.intensity`, 舊版缺失 `sounds`, 即時動態欄位與 `liveIconEmoji` 自動補齊預設值 (`null`), 匯出入統一經 `LiveIconSpec.decode().encode()` 驗證 `icon:`/`text:` 協定並使舊版裸 Emoji 回退預設鈴鐺, 並排除語音與雙軌本機鍵覆寫 (ADR-004, ADR-014, ADR-016, ADR-017)
- 單清單匯入自動辨識 JSON 或 Markdown 並補齊缺欄 (`liveIconEmoji` 統一委派 `LiveIconSpec.decode().encode()` 驗證 `icon:<key>` 與 `text:<1..2字素簇>`, 舊版裸 Emoji 自動回退 `null`); 若誤送入全量還原須回傳 `SingleChecklistFormatDetected` 導引 (ADR-010, ADR-016)
- `DocumentUriReader` 強制實施 `MAX_IMPORT_BYTES` (2 MB) 位元組與字元雙上限防 OOM, 並統一解析顯示檔名 (ADR-018)

## 4. 權限與跨程序介面

| 契約 (路徑#符號) | 一句話契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- |
| `app/src/main/AndroidManifest.xml#POST_PROMOTED_NOTIFICATIONS` | 8 項離線權限, 4 queries, 8 元件 | `Guard 1, ADR-004` |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/NotificationHelper.kt#CHANNEL_ID` | 定時提醒頻道與 3 鍵動作 | `ADR-012, ADR-013` |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSurfaceModels.kt#LIVE_SESSION_CHANNEL_ID` | 雙軌頻道與高位 ID 隔離 (清單 0x20 / 單項 0x22) | `ADR-016, ADR-017` |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveUpdatePocTester.kt#CHANNEL_ID` | PoC 隔離頻道與雙軌/實驗 C~G 測試 ID (0x200000F1..F2, 0x21000003..07) | `ADR-016` |
| `app/src/main/kotlin/com/example/totalcheck/data/common/PendingIntentRequestCodes.kt#encode` | 高 8 位 kind / 低 24 位 id 編碼 | `ADR-017` |
| `app/src/main/kotlin/com/example/totalcheck/data/widget/TotalCheckWidgetReceiver.kt#ACTION_WIDGET_COMMAND` | 小工具 0x01~0x09 命令熱路徑 | `ADR-002` |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/ReminderBroadcastReceiver.kt#onReceive` | 提醒延後 0x10~0x12/0x20~0x24 | `ADR-012, ADR-013` |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveNotificationActionReceiver.kt#onReceive` | 雙軌 0x13~0x16/0x25~0x2E/0x30~0x32 接收器 | `ADR-017` |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/ReminderBootReceiver.kt#ReminderBootReceiver` | 系統廣播重掛排程與雙軌恢復 | `ADR-012, ADR-017` |

- `AndroidManifest.xml` 僅允許 8 項純離線權限與 4 項離線語音 queries, 嚴禁宣告 `INTERNET` (Guard 1, ADR-004)
- 4 組通知頻道與通知 ID 採高位命名空間隔離 (一般 / 軌道 A 清單 `0x20000000` / 軌道 A 單項目 `0x22000000` / 軌道 B `0x30000001` / PoC `0x200000F1..F2` 與 `0x21000003..07` 互不重疊), 杜絕跨子系統覆蓋 (ADR-016, ADR-017)
- `PendingIntentRequestCodes` 以高 8 位 `kind` 與低 24 位 `id` 位元位移編碼, 杜絕跨子系統請求碼碰撞 (ADR-017)
- 提醒通知 `0x20~0x24` 全採 `FLAG_IMMUTABLE`; 調時間強制 `PendingIntent.getActivity` 遵守 Trampoline 禁令, 排程成功才清原通知 (ADR-013)
- `0x25` 為通知唯一允許 `FLAG_MUTABLE` (須顯式 `exported="false"` Receiver + Action + URI); `0x26~0x32` 一律 `FLAG_IMMUTABLE` (ADR-017)
- 小工具 `0x01~0x09` 除 `0x01` 列表樣板依系統規定採 `FLAG_MUTABLE` 外一律 `FLAG_IMMUTABLE` (ADR-002)
- `ReminderBootReceiver` 以 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 重掛排程 (保留略過一次並補發 12h 內過期單次) 與雙軌通知 (ADR-012, ADR-017)
