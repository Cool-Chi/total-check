# TotalCheck — 系統架構、分層契約與防護規範（`docs/ARCHITECTURE.md`）

> **基準版本**：`v0.33.0`（`versionCode = 29`）｜**架構形態**：單一 `:app` 模組、純離線、單向資料流（UDF）

---

## 1. 單向資料流與架構總覽

App 前景雙 Activity、桌面小工具 Receiver 與背景鬧鐘 Receiver 統一透過進程級單例 `AppDatabase` 與 `ChecklistRepository` 讀寫持久化狀態，避免跨入口資料分叉與狀態競態：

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
│  Room+DataStore combine     │    │  setAlarmClock / 滿編 3 鍵 Direct     │
│  樂觀覆蓋層 / Undo / Codec   │    └──────────────────▲───────────────────┘
└──────────────┬──────────────┘                       │
               │                                      │
               ▼                                      │
┌─────────────────────────────────────────────────────┴───────────────────┐
│                         ChecklistRepository                             │
│  Room withTransaction / 異動紀錄 / 標籤跨項同步 / 備份匯入 / 鬧鐘連動      │
└───────┬──────────────────────────┬──────────────────────────┬───────────┘
        │                          │                          │
        ▼                          ▼                          ▼
┌───────────────┐        ┌───────────────────┐      ┌─────────────────────┐
│  AppDatabase  │        │ UserPreferences   │      │  WidgetSyncManager  │
│  Singleton v5 │        │ Repository (DS)   │      │  45ms 防抖 / 260ms  │
│  4 表無損遷移  │        │ 18 靜態 + 2 動態鍵 │      │  水波紋 / 熱路徑快照  │
└───────▲───────┘        └─────────▲─────────┘      └─────────┬───────────┘
        │                          │                          │
        │ 共用單例 DB               │ 按 appWidgetId 隔離       ▼
┌───────┴──────────────────────────┴─────────┐      ┌─────────────────────┐
│ ReminderBroadcastReceiver / BootReceiver   │      │ DirectWidgetRenderer│
│ goAsync() + 10s PARTIAL_WAKE_LOCK + 12h補發 │      │ Native RemoteViews  │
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

本專案維持單一 `:app` 模組，以 Package 作為邏輯架構邊界。下表為**目標依賴契約**，所有新增或重構程式碼均須嚴格遵守：

| Package 層級 | 允許依賴 | 禁止依賴（靜態守門目標） |
| :--- | :--- | :--- |
| `data/local` | Room、Kotlin 標準庫、`android.content.Context`（僅 `AppDatabase.getInstance`） | `ui/*`、`androidx.compose.*`、`data/widget`、`data/reminder` |
| `data/parser`（純編解碼器） | `data/local` Entity、`data/preferences` 純資料模型、`org.json`、`java.time` | `android.*`、`ui/*`、`androidx.compose.*`、Room DAO |
| `data/preferences` | Preferences DataStore、`SharedPreferences`（僅 `AppLanguage`）、`org.json` | `ui/*`、`androidx.compose.*`、Room DAO |
| `data/reminder` | `data/local`、`data/repository`、`data/preferences`、`AlarmManager` / `NotificationCompat` / `PowerManager` | `ui/*`、`androidx.compose.*` |
| `data/repository` | `data/local`、`data/preferences`、`data/parser`、`data/reminder`、`data/widget` | `ui/*`、`androidx.compose.*` |
| `data/widget` | `data/local`、`data/preferences`、`data/repository`、原生 `RemoteViews` / `AppWidgetManager` | `androidx.glance.*`、無 API 31+ 閘控之 `setColorStateList`、`ui/main/*` |
| `ui/theme` | Jetpack Compose Material 3 / Graphics、`android.os.Build`（Dynamic Color） | `data/local`、`data/repository`、`data/reminder` |
| `ui/main` | `ui/theme`、`data/*`（建議經 `MainViewModel` 或顯式控制器）、Compose M3、Android 系統 API | 直接繞過 `AppDatabase.getInstance` 自建資料庫連線 |

### 2.1 現行豁免與待解耦明細表（`v0.33.0` 實測核對）

下列既有依賴為歷代演進遺留之**現行豁免清單**（已納為靜態守門基線，**嚴禁新增**，並排入 `PROJECT_STATE.md` Next Actions 分批解耦）：

| 類別 | 涉及檔案（`app/src/main/kotlin/com/example/totalcheck/`） | 實測耦合內容（總計 8 支檔 / 33 條 import + 1 支 SAF 工具） | 目標解耦方向 |
| :--- | :--- | :--- | :--- |
| **`data/` 引用 `TagCatalog` 模型（5 支）** | `data/parser/AppBackupCodec.kt`、`data/parser/ChecklistTransferCodec.kt`、`data/preferences/UserPreferencesRepository.kt`、`data/repository/ChecklistRepository.kt`、`data/widget/DirectWidgetRenderer.kt` | 共 11 條 import 引用 `ui.main.TagCatalog` / `TagDefinition` / `TagScope` | 將純資料定義與 `#list:` Token 邏輯下移至 `data/model/TagCatalog.kt`，`ui/main/` 僅保留圖示 `ImageVector` 對應表 |
| **`data/` 引用 `ui.theme` 色盤（2 支）** | `data/widget/WidgetThemePalette.kt`（20 條 import）、`data/parser/AppBackupCodec.kt`（1 條 `ThemeColorDerivation`） | `WidgetThemePalette` 引用 `androidx.compose.material3.dynamic*ColorScheme`、`toArgb`、16 項 `Dark*`/`Light*` 色票與 `ThemeColorDerivation` | 抽離純 ARGB 演算法與色票常數至無 Compose 依賴之共享色盤模組，保留 `WidgetThemePalette` 僅做 Android Color 轉換 |
| **`data/reminder` 引用 Activity（1 支）** | `data/reminder/NotificationHelper.kt`（1 條 import） | 直接引用 `ui.main.SnoozeOverlayActivity` 建立 `PendingIntent.getActivity` | 改由常數 `ComponentName` 或注入 Intent Factory 解除編譯期反向依賴 |
| **`data/preferences` 引用 Compose 註解（1 支）** | `data/preferences/ChecklistDisplayConfig.kt`（1 條 import） | 引用 `@androidx.compose.runtime.Immutable` | 改以 Compose Stability Configuration File 宣告穩定性，移除註解依賴 |
| **`data/parser` 含 Android SAF 工具（1 支）** | `data/parser/DocumentUriReader.kt`（3 條 `android.*` import） | 引用 `android.content.Context`、`android.net.Uri`、`android.provider.OpenableColumns`（其餘 3 支編解碼器 0 `android.*`） | 將 `DocumentUriReader` 移出純 Kotlin `data/parser/` 至獨立 Android I/O 套件 |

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
