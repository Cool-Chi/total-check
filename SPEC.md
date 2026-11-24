# TotalCheck — 系統規格、資料綱要與互動動效契約 (`SPEC.md`)

> **基準版本**：`v0.28.1`（`versionCode = 20`）
> **關聯索引**：[AI 開發憲法 (`AGENT.md`)](AGENT.md) ｜ [程式碼交接地圖 (`HANDOFF.md`)](HANDOFF.md) ｜ [53 項現役 UI 元件表 (`docs/COMPONENTS.md`)](docs/COMPONENTS.md) ｜ [18 項動效技能庫 (`docs/skills/README.md`)](docs/skills/README.md)

## 0. 章節錨點索引 (`[SPEC-INDEX]`)
- **§1 `[SPEC-CORE]`**：核心定位與功能矩陣
- **§2 `[SPEC-DATA-ROOM]`**：Room `version = 5` 資料表、索引與外鍵綱要
- **§3 `[SPEC-DATA-PREFS]`**：Preferences DataStore、SharedPreferences 與 JSON 備份鍵值註冊表
- **§4 `[SPEC-IPC]`**：離線權限、Activity Intent、Broadcast Action、精準鬧鐘加固與可靠度健檢規格
- **§5 `[SPEC-THEME]`**：三軌色彩系統規格（Dynamic Color + 自訂雙角色推導 + Curated Palette 與小工具同步）
- **§6 `[SPEC-MOTION]`**：11 大進階物理互動動效契約（`[SPEC-MOTION-01]` ～ `[SPEC-MOTION-11]`）與三檔混合觸覺震動引擎規格

---

## 1. 核心定位與功能矩陣 (`[SPEC-CORE]`)

- **核心定位**：100% 純離線（無 `INTERNET` 權限）、單頁極速清點的隨身工具檢查板 Android App。
- **操作哲學**：單畫面完成所有高頻清點（點擊原地勾選不跳動、長按蓄力原地展開設定面板、記憶鍵盤高度首幀零跳動彈窗、紮實有層次之混合硬體觸覺回饋）。

| 功能域 | 涵蓋正式 UI 元件 (`docs/COMPONENTS.md`) | 核心實作類別 |
| :--- | :--- | :--- |
| **多清單導覽與頁籤管理** | `UI-07` 清單頁籤列、`UI-08` 清單頁籤、`UI-09` 頁籤改名輸入框、`UI-10` 頁籤新增鈕、`UI-39..41` 新增/改名/刪除清單彈窗 | `ExpandingChecklistTabBar`, `ScopedModalHost`, `ChecklistTextParser`, `DocumentUriReader` |
| **項目 CRUD、排序與遷移** | `UI-23` 項目堆疊列表、`UI-24..34` 項目卡片與子元件、`UI-35` 底部快速輸入列、`UI-36` 底部提示條、`UI-47b` 項目遷移彈窗 | `BidirectionalStackedCardList`, `CapsuleCheckItemRow`, `CapsuleCheckItemSubComponents`, `QuickInputBar`, `TotalCheckSnackbarHost` |
| **清單資訊卡與單清單設定** | `UI-11..18` 清單資訊卡與操作鈕、`UI-19` 資訊卡設定面板、`UI-20` 設定面板頂部標題列、`UI-21..22c` 四張設定卡片 | `CapsuleProgressModule`, `InfoCardSettingsPanelContent`, `ChecklistTransferCodec`, `ChecklistDisplayConfig` |
| **雙層標籤、原地編輯與篩選** | `UI-15` 資訊卡篩選鈕、`UI-21` 設定面板標籤管理區、`UI-29` 項目狀態窗・標籤面、`UI-45` 項目標籤彈窗、`UI-46` 標籤篩選彈窗 | `TagCatalog`, `ChecklistFilterState`, `LiquidFixedTagIconRow`, `TagModalsContent` |
| **離線精準鬧鐘、提醒與自動復原** | `UI-05` 頂欄設定鈕（警示點）、`UI-16` 資訊卡提醒鈕、`UI-27` 項目提醒時間、`UI-28` 項目狀態窗・提醒面、`UI-42` 提醒排程彈窗、`UI-43` 3D 時間滾輪、`UI-44` 時間快捷與週期列 | `ReminderConfigBody`, `ReminderModalContent`, `ReminderScheduler`, `ReminderReliabilityChecker`, `ReminderReliabilityComponents`, `NotificationHelper`, `ReminderBroadcastReceiver`, `ReminderBootReceiver` |
| **全域設定、色彩自訂、觸覺與備份** | `UI-05` 頂欄設定鈕、`UI-06` 頂欄主題鈕、`UI-17` 資訊卡編輯鈕（長按入口）、`UI-47c` 全域設定面板、`UI-47d` 自訂應用程式色彩彈窗 | `GlobalSettingsModalOverlay`, `ThemeColorPickerModal`, `ThemeColorDerivation`, `TactileHaptics`, `AppLanguageManager`, `AppBackupCodec`, `RadialThemeTransitionContainer` |
| **雙形態原生桌面小工具** | `UI-48` 網格桌面小工具（`2x2+`）、`UI-49` 計數條桌面小工具（`2x1~4x1`） | `DirectWidgetRenderer`, `WidgetSyncManager`, `WidgetThemePalette`, `TotalCheckWidgetReceiver`, `TotalCheckCounterWidgetReceiver` |

---

## 2. Room 資料庫綱要 (`[SPEC-DATA-ROOM]` — `totalcheck.db`, `version = 5`)

- **無損遷移鏈**：`MIGRATION_1_2`（新增 `reminders` 表）→ `MIGRATION_2_3`（`check_items` 新增 `isArchived`）→ `MIGRATION_3_4`（`check_items` 新增時間戳／`tags`／擴充欄位、`reminders` 新增 `scheduleKind`、新增 `item_status_logs` 表）→ `MIGRATION_4_5`（`reminders` 新增可空 `targetDateEpochDay` 指定日期欄位）。
- **主列表排序鐵律**：主清單查詢排除 `isArchived = 1`，強制使用 `ORDER BY sortOrder ASC, id DESC`；勾選狀態改變時**絕不改變排序位置**。

| 資料表 (`tableName`) | Entity 類別 | 主鍵 / 外鍵 (FK) / 索引 (Indices) | 欄位清單與預設值 |
| :--- | :--- | :--- | :--- |
| `checklists` | `ChecklistEntity` | PK: `id` (auto) | `id: Long`, `name: String`, `sortOrder: Int = 0`, `createdAt: Long` |
| `check_items` | `CheckItemEntity` | PK: `id` (auto)<br>FK: `checklistId → checklists.id` (`CASCADE`)<br>Index: `checklistId` | `id: Long`, `checklistId: Long`, `label: String`, `isChecked: Boolean = false`, `sortOrder: Int = 0`, `category: String = ""`, `iconKey: String = "default"`, `isArchived: Boolean = false`, `createdAt: Long`, `updatedAt: Long`, `lastCheckedAt: Long? = null`, `archivedAt: Long? = null`, `tags: String = ""`, `note: String = ""`, `quantity: Int = 1`, `priority: Int = 0` |
| `reminders` | `ReminderEntity` | PK: `id` (auto)<br>FK1: `checklistId → checklists.id` (`CASCADE`)<br>FK2: `itemId → check_items.id` (`CASCADE`)<br>Indices: `checklistId`, `itemId` | `id: Long`, `checklistId: Long`, `itemId: Long? = null` (`null` 為清單級、非空為單品級), `hour: Int`, `minute: Int`, `repeatDaysBitmask: Int = 0` (`0` = 單次，`Bit 0..6` = 週一～週日), `triggerEpochMillis: Long = 0L`, `onlyIfUnchecked: Boolean = true`, `isEnabled: Boolean = true`, `createdAt: Long`, `scheduleKind: String = "REMINDER"` (`"REMINDER"` \| `"AUTO_RESTORE"`), `targetDateEpochDay: Long? = null` (`LocalDate.toEpochDay()`，與 `repeatDaysBitmask` 互斥，單次觸發後自動停用清除) |
| `item_status_logs` | `ItemStatusLogEntity` | PK: `id` (auto)<br>FK1: `itemId → check_items.id` (`CASCADE`)<br>FK2: `checklistId → checklists.id` (`CASCADE`)<br>Indices: `itemId`, `checklistId`, `occurredAt` | `id: Long`, `itemId: Long`, `checklistId: Long`, `actionType: String` (`CREATED` / `CHECKED` / `UNCHECKED` / `RENAMED` / `TAGS_UPDATED` / `ARCHIVED` / `UNARCHIVED` / `MIGRATED` / `AUTO_RESTORED` / `RESET` / `SCHEDULE_UPDATED`), `previousValue: String = ""`, `newValue: String = ""`, `occurredAt: Long` |

---

## 3. DataStore、快取與全量備份契約 (`[SPEC-DATA-PREFS]`)

### 3.1 Preferences DataStore (`name = "user_preferences"`, `UserPreferencesRepository.kt`)

| 鍵名常數 / 格式 | 型別 | 預設值 | 用途與結構說明 |
| :--- | :---: | :--- | :--- |
| `is_dark_mode` | `Boolean` | `true` | 深色／淺色主題開關 |
| `use_dynamic_color` | `Boolean` | `false` | Material 3 Dynamic Color（Android 12+）動態取色開關（儲存自訂色彩時自動關閉） |
| `custom_primary_argb` | `Int` (可缺省) | 未設定 (`null`) | 使用者自訂主強調色 ARGB 值（`UI-47d`）；清空即恢復 Curated 預設 |
| `custom_tertiary_argb` | `Int` (可缺省) | 未設定 (`null`) | 使用者自訂待備色 ARGB 值（`UI-47d`）；同時映射至 `secondary` 與 `tertiary` 語意角色 |
| `app_language` | `String` | `"system"` | APP 語言代碼（`"system"` / `"zh-Hant"` / `"en"`） |
| `haptics_master_enabled` | `Boolean` | `true` | App 內觸覺回饋總開關（獨立運作，不受系統觸控震動開關阻擋） |
| `haptics_ui_clicks_enabled` | `Boolean` | `true` | 觸覺分組 1：介面按鈕點擊、頁籤切換與開關確認 |
| `haptics_list_and_drag_enabled` | `Boolean` | `true` | 觸覺分組 2：列表捲動跨項、過捲動邊界與拖曳排序／落位 |
| `haptics_hold_and_wheel_enabled` | `Boolean` | `true` | 觸覺分組 3：長按蓄力 8 階遞增、長按刪除環與 3D 時間滾輪刻度 |
| `haptics_intensity` | `String` | `"standard"` | 觸覺三檔強度：`gentle`（輕柔）／`standard`（標準）／`firm`（紮實），對應 `HapticIntensity` |
| `tag_pool_json` | `String` | 預設 `"重要"` (star) | 全域實心標籤池 JSON 陣列 `[{"name":"重要","iconKey":"star"}]`（支援原地更新名稱與圖示） |
| `checklist_tag_pools_json` | `String` | `"{}"` | 依 `checklistId` 隔離之清單空心標籤池 JSON 物件 `{"<checklistId>":[...]}`（支援原地更新） |
| `checklist_display_configs_json` | `String` | `"{}"` | 依 `checklistId` 隔離之單清單顯示文案設定 `{"<checklistId>":{...}}` |
| `widget_selected_checklist_<appWidgetId>` | `Long` | 首張清單 ID | 指定桌面小工具實例當前綁定顯示之 `checklistId` |
| `widget_show_unchecked_<appWidgetId>` | `Boolean` | `false` | 指定桌面小工具實例是否啟用「只看未帶」篩選 |

### 3.2 同步啟動快取 (`SharedPreferences`, `name = "totalcheck_language_cache"`, `AppLanguage.kt`)
- `key = "app_language_code"`：於 `MainActivity.attachBaseContext()`、`DirectWidgetRenderer`、`NotificationHelper` 與種子資料初始化時同步讀取當前 `AppLanguage`，確保冷啟動與背景推播語系一致且零閃爍。

### 3.3 全量 JSON 備份契約 (`AppBackupCodec.kt`, `totalcheck.app_backup.v1`, `schemaVersion = 1`)
- `preferences` 節點完整收錄：`isDarkMode`、`useDynamicColor`、`customPrimaryHex`（可選 `#RRGGBB`）、`customTertiaryHex`（可選 `#RRGGBB`）、`appLanguage`，以及 `haptics` 物件（`masterEnabled`、`uiClicksEnabled`、`listAndDragEnabled`、`holdAndWheelEnabled`、`intensity`）；還原舊版備份時缺失欄位自動回退預設值以維持 100% 向下相容。
- 檔案匯入全面經由 `DocumentUriReader.readUtf8Document()` 讀取，強制實施 **`2 MB` 大小上限**以杜絕 OOM。

---

## 4. 離線權限、IPC 註冊表與背景通知加固規格 (`[SPEC-IPC]`)

### 4.1 純離線系統權限（共 6 項，嚴禁 `INTERNET`）
`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`、`VIBRATE`。

### 4.2 跨元件 Intent、Broadcast 與 PendingIntent 註冊表

| 來源 / 接收端 | Action / Extra 常數 | URI Scheme / RequestCode Base | 行為說明 |
| :--- | :--- | :--- | :--- |
| **Widget / 通知 / 鬧鐘 → `MainActivity`** | `EXTRA_WIDGET_CHECKLIST_ID = "extra_widget_checklist_id"`<br>`EXTRA_AUTO_FOCUS_INPUT = "extra_auto_focus_input"` | `totalcheck://widget/<id>/checklist/<cid>` (`104_000`)<br>`totalcheck://widget/<id>/add/<cid>` (`106_000`)<br>`totalcheck://alarm/open/<cid>` (`250_000`)<br>`totalcheck://notification/open/<cid>/<iid>` (`400_000`) | 跳轉定位至目標清單分頁；若 `EXTRA_AUTO_FOCUS_INPUT == true`，切頁後自動展開**底部快速輸入列**並喚起軟鍵盤；`250_000` 作為 `AlarmClockInfo.showIntent` 喚醒入口 |
| **Widget 控制 → `TotalCheckWidgetReceiver`** | `ACTION_WIDGET_COMMAND = "com.example.totalcheck.action.WIDGET_COMMAND"`<br>`CMD_TOGGLE_ITEM` / `CMD_TOGGLE_FILTER` / `CMD_SHOW_ALL` / `CMD_SWITCH_CHECKLIST` / `CMD_RESET_STAGE` / `CMD_FORCE_RESET` / `CMD_OPEN_APP` | `totalcheck://widget/<id>/cmd/<cmd>/<dir>`<br>`REQ_PREV = 100_000`, `REQ_NEXT = 101_000`, `REQ_FILTER = 102_000`, `REQ_RESET = 103_000`, `REQ_LIST_TEMPLATE = 105_000` | 先由 `WidgetSyncManager.tryHandleFastCommand()` 執行 `< 3ms` 記憶體熱路徑（勾選項目給予 `260ms` 水波紋延遲後刷新並補寫 `ItemStatusLogEntity`；面板切換僅刷新單一 `appWidgetId`） |
| **鬧鐘排程 → `ReminderBroadcastReceiver`** | `ACTION_FIRE_REMINDER`<br>`ACTION_FIRE_SNOOZE`<br>`ACTION_SNOOZE_15M`<br>`ACTION_MARK_ALL_CHECKED`<br>`ACTION_MARK_ITEM_CHECKED` | `totalcheck://reminder/fire/<rid>` (`200_000`)<br>`totalcheck://reminder/snooze/<key>` (`300_000`)<br>`totalcheck://notif/<nid>/snooze` (`410_000`)<br>`totalcheck://notif/<nid>/mark_*` (`420_000`) | 全程包覆 `goAsync()` + 非計數 `PARTIAL_WAKE_LOCK`（tag: `totalcheck:reminder_wake`，10 秒逾時、`finally` 釋放）；單次提醒到點自動停用（後續重置清單絕不重啟）；週期提醒自動掛載下一週期；`AUTO_RESTORE` 靜默恢復項目為待備 |
| **系統事件 → `ReminderBootReceiver`** | `BOOT_COMPLETED`, `QUICKBOOT_POWERON`, `MY_PACKAGE_REPLACED`, `TIME_SET`/`TIME_CHANGED`, `TIMEZONE_CHANGED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` | — | 同樣以 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 保護；重掛所有 `isEnabled = true` 排程（保留週期提醒「略過一次」未來時間不洗掉），並針對過去 **`12 小時`（`OVERDUE_CATCHUP_WINDOW_MS`）內**過期之單次排程執行補發或自動復原 |

### 4.3 離線排程分級與可靠度健檢 (`ReminderScheduler.kt` & `ReminderReliabilityChecker.kt`)
- **分級鬧鐘排程**：
  1. **`KIND_REMINDER` 與延後 15 分鐘（Snooze）**：在具備精準鬧鐘授權時，優先使用 `AlarmManager.setAlarmClock(AlarmClockInfo(triggerAtMillis, showIntent), operation)`，使關鍵清點提醒完全免疫系統 Doze 深度休眠延遲。
  2. **`KIND_AUTO_RESTORE`**：採靜默背景 `AlarmManager.setExactAndAllowWhileIdle(...)`，不於系統狀態列顯示鬧鐘圖示。
  3. **權限降級保護**：若 API 31+ 未授權精準鬧鐘，統一降級 `setAndAllowWhileIdle(...)` 防止崩潰，並於介面引導補授權。
- **三項權限可靠度健檢**：
  - `ReminderReliabilityChecker.inspect(context)` 即時檢查：`notificationsEnabled`、`exactAlarmAllowed`（API 31+）、`ignoringBatteryOptimizations`，並以 `isXiaomiOrHyperOsDevice()` 偵測小米／Redmi／POCO／黑鯊裝置顯示自啟動與無限制省電指引；各開設定入口失敗時自動回退至 `ACTION_APPLICATION_DETAILS_SETTINGS`。
  - `rememberReminderReliabilityStatus()` 綁定 `Lifecycle.Event.ON_RESUME`，使用者自系統設定返回 App 瞬間自動重新驗算並消除三處提示：
    - `UI-05` **頂欄設定鈕**：任一項異常時右上顯示動態警示點（`global_settings_attention_dot`）。
    - `UI-47c` **全域設定面板**：顯示 `NotificationReliabilitySettingsCard` 三列狀態與一鍵修復。
    - `UI-42` **提醒排程彈窗**：異常時於頂部顯示 `ReminderReliabilityInlineBanner` 行內警示條與快捷跳轉鈕。

---

## 5. 三軌色彩系統規範 (`[SPEC-THEME]` — `ui/theme/` & `WidgetThemePalette.kt`)

### 5.1 色彩套用優先序（三軌架構）
1. **Material 3 Dynamic Color**（`useDynamicColor == true` 且 Android 12+）：使用系統 Monet 動態取色色盤。
2. **自訂雙角色推導色盤（`UI-47d` / `ThemeColorDerivation`）**：當 `useDynamicColor == false` 且 `customPrimaryArgb != null || customTertiaryArgb != null` 時啟用。使用者於 `UI-47d` 套用自訂色彩後，系統會**自動關閉 `useDynamicColor`**。
3. **Curated 精選預設色盤**：預設深色（OLED Dark）與暖白淺色（Warm Daylight）。

### 5.2 Curated 預設基準與雙角色自動推導規則

| 語意色票角色 | Curated Dark（OLED 深色預設） | Curated Light（高可視暖白） | 自訂推導規則 (`ThemeColorDerivation`) |
| :--- | :--- | :--- | :--- |
| `surface` / `background` | `#0E1116`（深石板灰） | `#F8FAFC`（極淺暖灰白） | 固定保留高對比表面基底，避免彩色背景干擾閱讀 |
| `surfaceContainerHigh` | `#1C222B` | `#FFFFFF`（搭 `#E2E8F0` 邊框） | 作為推導強調色對比度驗算基準背景 |
| `surfaceContainer` | `#161B22` | `#F1F5F9` | **清單資訊卡**、**資訊卡設定面板**卡片、**全域設定面板** |
| `surfaceContainerLow` | `#12161C` | `#F1F5F9` | 已勾選**項目卡片**（搭配文字 `alpha = 0.45f` 與刪除線） |
| `primary`（主強調色） | `#38BDF8`（電光青） | `#0284C7`（湛藍） | 依自訂色自動推導 `accent`、`onAccent`、`container`、`onContainer`，強制確保相對於 `surfaceContainerHigh` 之 **WCAG 對比度 ≥ 4.2**；內建 8 組精選預設色票 |
| `tertiary` / `secondary`（待備色） | `#F59E0B`（琥珀橘） | `#D97706`（深琥珀） | 單一「待備色」同時驅動 `tertiary` 與 `secondary` 及其容器色票（待備狀態窗、未完成進度條、實心提醒鈴鐺），同樣強制 **WCAG ≥ 4.2** 並內建 8 組精選預設色票 |

- **桌面小工具即時同步**：儲存自訂色盤後立即通知 `WidgetSyncManager`；`WidgetThemePalette.resolveWidgetStyle(...)` 直接呼叫 `ThemeColorDerivation.buildColorScheme(...)` 同步更新**網格桌面小工具（`UI-48`）**與**計數條桌面小工具（`UI-49`）**。

---

## 6. 主畫面進階物理動效與混合觸覺契約 (`[SPEC-MOTION]`)

> 所有動效皆遵循零重組管線（`[RULE-07]`）與 `LocalReducedMotion` 無障礙降級；詳細數學模型與程式碼骨架請查閱對應之 `docs/skills/<skill>/SKILL.md`。

### `[SPEC-MOTION-01]` 多波次圓形主題與動態取色轉場
- **技能索引**：[#3 radial-theme-transition](docs/skills/radial-theme-transition/SKILL.md)｜**元件**：`UI-01`, `UI-06`
- **行為契約**：按壓**頂欄主題鈕**時預擷取 `0.6f` 降採樣離屏快照（`LocalGraphicsContext` + `triggerMutex` 防抖，僅轉場時錄製 `liveLayer`）；短按切亮暗主題、長按切動態取色，皆以觸控點 `(x, y)` 為圓心透過 `clipPath` 多波次 `RevealWave`（`400ms EaseOut`，半徑 $R = \text{hypot}(\max(X, W-X), \max(Y, H-Y))$）擴散揭示新主題。

### `[SPEC-MOTION-02]` 清單頁籤選中擠開、遠距預熱與懸浮拖拽排序
- **技能索引**：[#2 expanding-tag-selection](docs/skills/expanding-tag-selection/SKILL.md)、[#9 drag-to-reorder](docs/skills/drag-to-reorder/SKILL.md)｜**元件**：`UI-07`～`UI-10`
- **行為契約**：**清單頁籤列**與主畫面 `HorizontalPager` 雙向同步（點擊頁籤與橫滑換頁皆觸發 `TabSwitch` 震動）；選中**清單頁籤**放大至 `1.08f` 並推開鄰項（`+4.dp × t`），右側常駐**頁籤新增鈕**並於可捲動區尾端施加 `32.dp` `BlendMode.DstIn` 漸層淡化；跨多頁點擊啟動 `DistantTabTransition`（`320ms` 鄰頁預熱）；長按頁籤升起 `1.06f` 懸浮拖曳並以 `spring(0.78f, 460f)` 讓位；雙擊已選中頁籤原地展開**頁籤改名輸入框**。

### `[SPEC-MOTION-03]` 資訊卡進度條過衝回彈與徽章脈衝
- **技能索引**：[#11 spring-stepper-progress](docs/skills/spring-stepper-progress/SKILL.md)｜**元件**：`UI-12`, `UI-13`
- **行為契約**：勾選項目使完成度推進時，**資訊卡進度條**以欠阻尼彈簧 `spring(0.65f, 320f)` 微幅過衝並伴隨 `x0.08 / y0.45` 擠壓形變後回穩；全部備齊瞬間觸發徽章 `1.18f` 彈簧脈衝並派發 `performAllCompleted()` 慶祝雙／三連震。

### `[SPEC-MOTION-04]` 資訊卡長按漸進蓄力、單軸無縫展收、液態指示條與 Center-focus 輪播
- **技能索引**：[#16 progressive-hold-card-expansion](docs/skills/progressive-hold-card-expansion/SKILL.md)、[#17 liquid-icon-dot-pager-indicator](docs/skills/liquid-icon-dot-pager-indicator/SKILL.md)、[#18 center-focus-scaling](docs/skills/center-focus-scaling/SKILL.md)、[#1 liquid-tab-indicator](docs/skills/liquid-tab-indicator/SKILL.md)｜**元件**：`UI-11`, `UI-14`, `UI-19`～`UI-22c`
- **行為契約**：
  1. **漸進蓄力（`80ms + 420ms`）**：長按**清單資訊卡**非按鈕區經 `80ms` 防誤觸後，於 `420ms` 內觸發 8 階遞增硬體震動（間隔 `72ms → 34ms`）、卡片微沉 `0.985f`、外框由 `outlineVariant` 漸變至 `primary` 藍並加粗至 `1.6.dp`；中途放手即刻停震並於 `180ms` 退回。
  2. **單軸重疊展收**：蓄力滿載觸發確認震動後，由單一 `transitionProgressAnim`（開啟 `spring(0.86f, 270f)`、關閉 `spring(0.88f, 310f)` 無蓄力震動）搭配 `smoothstep` 區間無縫展開 `1x → 2x (+16.dp)` **資訊卡設定面板**，並透過 `progressCardHeightState` 1:1 向下推移**項目堆疊列表**；右上角**資訊卡重置鈕**同步變形（`88×40dp ⇄ 30×30dp`）為關閉鈕 `✕`。
  3. **三層液態圖示⇄圓點指示條（`UI-20`）**：高 `22.dp` 與關閉鈕同軸齊平；底層 4 格極簡圖示、中層非對稱雙彈簧（`ζ0.82/k550`・`ζ0.88/k380`＋Draw 期 `44%` 跟手預拉伸與跨頁無縫吸收）主色膠囊、頂層 `clipPath` 揭示 `6.dp` `onPrimary` 圓點。
  4. **Center-focus Scaling 輪播（`UI-19`）**：4 張無限循環設定卡片固定起始於 `Y = 48.dp`（低於關閉鈕 `44.dp`）；於 Draw / GraphicsLayer 階段依 `pagerState.layoutInfo` 容器真實可見中心距離與 `smoothstep` 映射縮放（`X: 0.90f / Y: 0.86f`）、透明度（`0.84f`）、底緣軸心（`pivotY = 0.90f`）＋`4.dp` 微降與 Draw 階段漸層框線；視覺焦點與 `settledPage` 業務同步嚴格解耦，點擊側卡直接平滑聚焦。

### `[SPEC-MOTION-05]` 項目堆疊列表、手風琴過捲動、鄰項波紋與分檔觸覺
- **技能索引**：[#7 stacked-card-scroll](docs/skills/stacked-card-scroll/SKILL.md)、[#8 overscroll-accordion-damping](docs/skills/overscroll-accordion-damping/SKILL.md)、[#13 neighbor-ripple-wave](docs/skills/neighbor-ripple-wave/SKILL.md)｜**元件**：`UI-23`, `UI-24`
- **行為契約**：**項目堆疊列表**將接近視口頂／底緣之卡片壓縮為最多 3 層立體堆疊（每層縮放 `-0.04f` 並加深暗化遮罩，點擊壓縮卡自動展開捲入視野）；手動捲動每跨越一項步距觸發 `TactileHaptics` 分檔清單跨項震動，滑抵頂底拉出過捲動（斜率 `0.55f`、上限 `72.dp` 手風琴拉伸）達 `14.dp` 時觸發邊界沉震；勾選或改名時向鄰近 9 項傳遞 `NeighborRippleWave`（層延遲 `35ms`、峰值推移 `6.dp`）。

### `[SPEC-MOTION-06]` 單項勾選、狀態窗 3D 翻轉與標籤長按快切
- **技能索引**：[#4 slide-out-cancel-tactile](docs/skills/slide-out-cancel-tactile/SKILL.md)｜**元件**：`UI-24`～`UI-29`
- **行為契約**：點擊**項目卡片**原地切換勾選（按壓縮放 `0.97f`）；`64.dp` 狀態窗支援全狀態左右滑動 3D `rotationY`（含 `cameraDistance`）翻轉於**項目狀態窗・提醒面**與**項目狀態窗・標籤面**之間（遵循 `[INV-06]` 與 `[INV-07]` 視覺、週期雙行垂直排版與長按快切規範）。

### `[SPEC-MOTION-07]` 資訊卡重置鈕錯峰波浪批量切換
- **技能索引**：[#10 staggered-bulk-selection](docs/skills/staggered-bulk-selection/SKILL.md)｜**元件**：`UI-14`, `UI-24`
- **行為契約**：點擊**資訊卡重置鈕**時 DB 立即歸零，列表各**項目卡片**依 `20ms + idx * 35ms`（上限 `560ms`）由上而下錯峰執行取消勾選色彩過渡與 `1.045f` 脈衝回彈，並於**底部提示條**提供復原。

### `[SPEC-MOTION-08]` 項目長按外圈進度環加速連刪
- **技能索引**：[#12 hold-to-delete-perimeter-ring](docs/skills/hold-to-delete-perimeter-ring/SKILL.md)｜**元件**：`UI-24`, `UI-33`
- **行為契約**：按住**項目卡片** `120ms` 觸發震動後，沿 `24.dp` 圓角外框順時針繪製 `errorContainer` 進度環（首刪 `800ms` 線性填滿；4 秒內連續刪除每筆遞減 `100ms`，最低 `450ms`），填滿後 `160ms` 縮放淡出並支援復原；中途放開或觸發其他操作即於 `<= 300ms` 內退回 `0f`。

### `[SPEC-MOTION-09]` 項目拖曳手把磁吸排序與左滑置底
- **技能索引**：[#9 drag-to-reorder](docs/skills/drag-to-reorder/SKILL.md)、[#14 magnetic-attraction](docs/skills/magnetic-attraction/SKILL.md)｜**元件**：`UI-31`, `UI-34`
- **行為契約**：拖曳**項目拖曳手把**時卡片升起（`1.03f`、陰影 `10.dp`、`primary` 邊框），原位顯示**項目拖曳佔位槽**，支援磁吸插槽權重、上下緣自動捲動與放手落位震動（`performDragDrop()`）；按住手把向左橫滑超過 `56.dp` 放手則將項目移至清單底部。

### `[SPEC-MOTION-10]` 底部快速輸入列與行內編輯 IME 1:1 同步
- **元件**：`UI-11`, `UI-30`, `UI-32`, `UI-35`
- **行為契約**：**底部快速輸入列**隨 `WindowInsets.ime` 平滑升降、列表下滑時自動收合；點擊**項目編輯鈕**切換右側為**項目編輯工具列** `[封存][遷移][✓][✗]`（`✓` 對齊原鉛筆位置），軟鍵盤升降透過 `imeExtra / observedImeHeight` 1:1 驅動**清單資訊卡**收合／展開，結束編輯保留原捲動偏移（遵循 `[INV-01]`）。

### `[SPEC-MOTION-11]` 全域按鈕滑出取消、全域設定錨定縮放與記憶鍵盤高度彈窗
- **技能索引**：[#4 slide-out-cancel-tactile](docs/skills/slide-out-cancel-tactile/SKILL.md)、[#5 ime-anchored-scoped-modal](docs/skills/ime-anchored-scoped-modal/SKILL.md)、[#6 startup-skeleton-shimmer](docs/skills/startup-skeleton-shimmer/SKILL.md)、[#15 scoped-modal-transition](docs/skills/scoped-modal-transition/SKILL.md)｜**元件**：`UI-02`, `UI-05`, `UI-37`～`UI-47d`
- **行為契約**：全域按鈕採用 `SlideOutCancelModifier`（按下下沉 `0.94f` / `1.5.dp`，滑離 `44.dp` 依 $(1 - d/r)^{1.35}$ 衰減取消）；點擊**頂欄設定鈕**以其螢幕座標為 `TransformOrigin` 展開**全域設定面板**（頂部保留 `62.dp` 露出設定鈕）；所有局部彈窗（含 `UI-47d` 色彩彈窗）由**彈窗遮罩宿主**跨會話記憶軟鍵盤高度，首幀即定錨於鍵盤上方零二次跳動並凍結背景 IME。

### `[SPEC-HAPTICS]` 三檔混合觸覺震動引擎 (`TactileHaptics.kt`)
- **獨立通道與開關自主**：
  - API 33+ 一律透過 `VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_TOUCH).build()` 派發；API 26–32 使用 `AudioAttributes.USAGE_ASSISTANCE_SONIFICATION` + `CONTENT_TYPE_SONIFICATION`。
  - 嚴格由 App 內 `HapticSettings`（總開關＋3 分組開關）獨立控管，不因系統「觸控回饋」關閉而被攔截失效。
- **三檔預建不可變波形庫（`TierEffectBank`）**：
  - 支援 `HapticIntensity.GENTLE`（輕柔）、`STANDARD`（標準）、`FIRM`（紮實）三檔，於初始化階段依硬體能力一次性預建，執行期零物件配置。
  - 三層硬體分派：API 30+/31+ `VibrationEffect.Composition` 硬體原語（`PRIMITIVE_TICK` / `CLICK` / `LOW_TICK` / `THUD` / `QUICK_RISE`，紮實檔搭配多脈衝複合原語強化段落感）→ 振幅控制短波 / API 29 預定義波形 → ERM 校準短波回退。
- **優先權搶佔防抖與全互動覆蓋**：
  - 5 階優先權（`PRIO_TICK < PRIO_LIGHT < PRIO_TAB < PRIO_TOGGLE < PRIO_CRITICAL`）：高優先權回饋（確認、切換、破壞確認、全完成連震）可直接搶佔低優先權節流窗，避免連點漏震。
  - 全互動覆蓋：`TactileClickFeedback`（`LightClick`、`TabSwitch`、`ToggleConfirm`、`DestructiveConfirm`、`None`）、`performTabSwitch(fromListSwipe)`、`performAllCompleted()`（全完成雙／三連震）、`performDragDrop()`、`performErrorShake()`、`performWheelTick()`、`performIntensityPreview(intensity)`。
