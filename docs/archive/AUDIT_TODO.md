# TotalCheck — 全面性能審查、潛在問題與結構優化紀錄（已全數結案歸檔） (`docs/AUDIT_TODO.md`)

> **歸檔狀態**：✅ **19 項審查項目（`PERF-01..05`、`BUG-01..06`、`DUP-01..04`、`CLEAN-01..04`）已於 `v0.23.1` ～ `v0.23.3` 全數修復驗證完畢，本文件轉為歷史設計脈絡歸檔，供後續維護回溯防踩坑之用。**
> **最新專案對齊基準**：`v0.28.1`（`versionCode = 20`，共 64 支正式 `.kt` 檔、1 支單元測試檔、355 項三語系 `<string>` 鍵值、53 項現役正式 UI 元件）。
> **後續演進備註**：原 `DUP-04` 提及之超大檔案已完成徹底拆分（原 `CapsuleComponents.kt` 已完全移除並拆分為 `CapsuleProgressModule.kt`、`CapsuleCheckItemRow.kt`、`CapsuleCheckItemSubComponents.kt`，並延伸拆出 `ChecklistPageContent.kt`、獨立彈窗檔、`ReminderReliabilityComponents.kt` 與 `ThemeColorPickerModal.kt`）；下表保留原 `v0.23.0` 審查時之行號與脈絡以供對照。
>
> **原審查嚴重度定義**：
> - **P0（高危／資料完整性或測試阻斷）**：可能導致使用者資料遺失、跨表狀態不一致或編譯／測試任務失敗。
> - **P1（顯著性能瓶頸／功能邏輯瑕疵）**：造成不必要的高頻資料庫 I/O、二次 Flow 重算、特定情境功能失效或 APK 體積膨脹。
> - **P2（架構重複／中度效能與可維護性）**：跨檔案重複邏輯（違反 DRY）、超大單一檔案（God File）、非惰性列表渲染或過時 API。
> - **P3（死碼／未引用資源與編譯器警告清理）**：演進過程遺留之死碼、未引用函式、未引用字串鍵值與 Kotlin 編譯器警告。

---

## 1. 歷史審查總覽索引（全數已結案）

| 編號 | 類別 | 嚴重度 | 原審查目標檔案與行號 (`v0.23.0`) | 問題摘要（均已修復） |
| :--- | :---: | :---: | :--- | :--- |
| `BUG-01` | 資料完整性 | **P0** | `ChecklistRepository.kt:301-344` | 全量覆蓋還原（`importAppBackupOverwrite`）與多表寫入未包覆 `database.withTransaction`，中途異常將導致既有資料永久清空 |
| `BUG-02` | 測試阻斷 | **P0** | `MainScreenViewModelTest.kt:1-27` | 單元測試仍引用 M1 舊類別（`DataRepository`、`MainScreenViewModel`），導致 `:app:testDebugUnitTest` 編譯失敗 |
| `PERF-01` | I/O 與併發 | **P1** | `WidgetSyncManager.kt:153-197, 642-716` | 每次勾選或改名皆無防抖觸發 `notifyDataChanged`，即使桌面無任何 Widget 仍執行 6 次全表／DataStore 查詢 |
| `PERF-02` | 狀態流重算 | **P1** | `MainViewModel.kt:137-277` | 在 `combine` 轉換區塊內直接呼叫 `_optimistic*.update`，導致每次 DB 回寫皆觸發二次 `combine` 與全量 `groupBy` 重算 |
| `PERF-03` | APK 體積與建置 | **P1** | `app/build.gradle.kts:6, 57, 102, 126-128` | Release 未啟用 R8（`isMinifyEnabled = false`）且引入未使用的 `navigation3` 與 `material-icons-extended`，致離線 APK 膨脹至 14.3 MB |
| `PERF-04` | 資料庫查詢 | **P1** | `ChecklistRepository.kt:153-164, 464-532` | `deleteItemsByIds` 存在 N+1 排程查詢；`stripTagFromAllItems` 指定單一清單時仍呼叫 `dao.getAllItems()` 載入全庫項目 |
| `BUG-03` | 排程邏輯錯誤 | **P1** | `ReminderBootReceiver.kt:66-83` | 重開機、更新 App 或權限變更時，無條件重算週期提醒時間並覆寫 `triggerEpochMillis`，導致使用者「略過一次」狀態被洗掉 |
| `BUG-04` | 語系一致性 | **P1** | `NotificationHelper.kt:28-204`、`ChecklistRepository.kt:1027` | 通知推播、通知頻道與種子資料未套用 `AppLanguageManager.wrapContext`，切換 App 內建語言後推播仍顯示系統預設語系 |
| `BUG-05` | 歷程紀錄遺漏 | **P1** | `WidgetSyncManager.kt:419-423, 541-544, 572-575` | 從桌面 Widget 勾選項目或重置清單時直接呼叫 `checklistDao()`，繞過 `ChecklistRepository`，導致 `item_status_logs` 漏記異動 |
| `BUG-06` | 記憶體防護 | **P2** | `ScopedModalOverlay.kt:2248`、`GlobalSettingsModal.kt:250` | 匯入外部檔案時直接呼叫 `bufferedReader().readText()` 未限制檔案大小，若誤選大型檔案可能引發 OOM |
| `PERF-05` | 列表渲染與修飾符 | **P2** | `InfoCardSettingsPanel.kt:1116`、`ScopedModalOverlay.kt:1792`、`SlideOutCancelModifier.kt:154` | 封存項目與彈窗列表使用 `Column + verticalScroll + forEach` 非惰性渲染；高頻按鈕修飾符仍使用 `composed {}` 而非 `Modifier.Node` |
| `DUP-01` | 元件重複 | **P2** | `InfoCardSettingsPanel.kt:816-1049` vs `GlobalSettingsModal.kt:639-847` | 清單標籤管理卡（`TagScopeSettingsCard`）與全域標籤管理卡（`GlobalTagsSettingsCard`）約 220 行 UI 與輸入驗證邏輯高度重複 |
| `DUP-02` | 解析與 I/O 重複 | **P2** | `AppBackupCodec.kt:369-389` vs `ChecklistTransferCodec.kt:397-413` | `parseTagArray`、`normalizeScheduleKind` 與 SAF `ContentResolver` 檔名解析邏輯於多處重複實作 |
| `DUP-03` | 數學工具重複 | **P2** | `CapsuleComponents.kt:174` vs `InfoCardSettingsPanel.kt:146` | `smoothstep` 插值函式於多個 UI 檔案各自宣告 `private fun` |
| `DUP-04` | 檔案體積過大 | **P2** | `TotalCheckScreen.kt` (3478 行) 等 8 支逾千行檔案 | 8 支 UI／資料檔超過 1,300 行，單檔混合多組職責，增加 AI 局部讀取與維護成本 |
| `CLEAN-01` | 死碼與廢棄彈窗 | **P3** | `ScopedModalOverlay.kt:170, 1420-1560, 2327`、`CapsuleComponents.kt:195, 216` | 獨立封存彈窗 `ChecklistModalContent.ArchivedItems`、`archiveFocusRequesters` 與 `onOpenArchivedItems` 已完全無入口觸發 |
| `CLEAN-02` | 編譯警告與過時 API | **P3** | `TotalCheckScreen.kt:177, 1803, 2302, 3050`、`ScopedModalOverlay.kt:265, 1334` | `LocalClipboardManager` 棄用警告、`created != null` 恆真條件與 `targetItem?.id` 冗餘安全呼叫 |
| `CLEAN-03` | 未引用函式與欄位 | **P3** | `MainViewModel.kt`、`WidgetSyncManager.kt`、`UserPreferencesRepository.kt` | `WidgetInstanceState.lastToggledItemId` 只寫不讀、`setWidgetResetConfirmUntilMillis` 等 12 個未引用方法／欄位 |
| `CLEAN-04` | 未引用字串資源 | **P3** | `res/values*/strings.xml` | 介面精簡後遺留 36 個未在任何 Kotlin 或 XML 引用的字串鍵值（如 `*_subtitle`、`info_settings_tab_*`） |

---

## 2. 性能問題詳解 (`[PERF]`)

### [x] `PERF-01`（P1）：`WidgetSyncManager.notifyDataChanged` 無防抖且於「零桌面小工具」時仍執行 6 次全表／DataStore 查詢 *(已於 v0.23.2 優化)*
- **位置**：[WidgetSyncManager.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSyncManager.kt#L153-L197)、[WidgetSyncManager.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSyncManager.kt#L642-L716)
- **現況問題**：
  1. 主畫面每次勾選項目、修改名稱、更新標籤或新增項目，`ChecklistRepository` 皆立即呼叫 `WidgetSyncManager.notifyDataChanged(appContext)`。
  2. `loadSnapshotFromStorage()` 在檢查是否有桌面小工具前，無條件進入 `dbWriteMutex.withLock` 執行 `dao.getAllChecklists()`、`prefsRepo.readAllWidgetStates()`、`dao.getAllItems()`、`prefsRepo.themeConfig.first()`、`reminderDao.getEnabledReminders()` 與 `prefsRepo.readAllChecklistDisplayConfigs()`（含 JSON 反序列化）。即便使用者桌面上**沒有放置任何小工具**（`activeWidgetIds.isEmpty()`），每次點擊仍觸發整套 I/O。
  3. 連續快速勾選多個項目時，未做 Debounce／Coalesce，導致多個協程排隊爭搶 `dbWriteMutex` 並重複全量查詢與渲染。
- **修復方案**：
  1. 在 `notifyDataChangedNow()` 開頭先呼叫 `val activeWidgetIds = getAllActiveWidgetIds(appContext)`；若 `activeWidgetIds.isEmpty()`，直接將 `_snapshotFlow.value = null` 後快速返回（0 次 DB 查詢）。
  2. 為 `notifyDataChanged()` 加入 `Channel(Channel.CONFLATED)` 或 `Job` 防抖合併（例如 `40ms~60ms` 窗口），使批量連續寫入只觸發一次快照載入與 `DirectWidgetRenderer.renderAll()`。

### [x] `PERF-02`（P1）：`MainViewModel` 於 `combine` 轉換閉包內產生狀態寫入副作用，引發雙倍重算 *(已於 v0.23.2 優化)*
- **位置**：[MainViewModel.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/MainViewModel.kt#L137-L277)
- **現況問題**：
  - `resolvedAllItems` 將 `repository.observeAllItems()` 與 4 個 `_optimistic*` `MutableStateFlow` 進行 `combine`。當 Room 完成寫入並發出新清單時，`combine` 閉包內部直接呼叫 `_optimisticCheckedStates.update { it - staleCheckedKeys }`（第 218–229 行）與 `_optimisticItemOrders.update { it - staleOrderKeys }`（第 269 行）。
  - 修改上游 `MutableStateFlow` 會立即再次觸發同一個 `combine` 閉包執行第二遍，連帶使下游 `itemsByChecklist` 與 `archivedItemsByChecklist` 的 `filter` + `groupBy` 重複運算並發出相同內容的新 Map 實例。
- **修復方案**：
  - 不在 `combine` 純函數閉包中修改上游 Flow（或僅在實際寫入 DB 完成後的 `viewModelScope.launch` 內清理對應 key，亦或在下游加上 `.distinctUntilChanged()` 防止相同列表觸發 UI 重組）。

### [x] `PERF-03`（P1）：Release 建置未啟用 R8 縮減且包含未使用的 `navigation3` 與 `material-icons-extended` *(已於 v0.23.2 優化)*
- **位置**：[app/build.gradle.kts](file:///c:/Users/weiqi/Projects/total-check/app/build.gradle.kts#L6)、[app/build.gradle.kts](file:///c:/Users/weiqi/Projects/total-check/app/build.gradle.kts#L56-L60)、[app/build.gradle.kts](file:///c:/Users/weiqi/Projects/total-check/app/build.gradle.kts#L102)、[app/build.gradle.kts](file:///c:/Users/weiqi/Projects/total-check/app/build.gradle.kts#L125-L128)
- **現況問題**：
  1. `libs.androidx.navigation3.ui`、`libs.androidx.navigation3.runtime`、`libs.androidx.lifecycle.viewmodel.navigation3` 與 `libs.plugins.kotlin.serialization` 在全專案 47 支 `.kt` 檔中 **0 次引用**。
  2. `release` buildType 設定 `isMinifyEnabled = false`，使得 `androidx.compose.material:material-icons-extended` 數千個未使用的向量圖示全數打入 DEX，導致純離線工具 APK 高達 `14.3 MB`。
- **修復方案**：
  1. 移除未使用的 `navigation3` 依賴與 `kotlin.serialization` plugin。
  2. 於 `release` 啟用 `isMinifyEnabled = true` 與 `isShrinkResources = true`，並在 `proguard-rules.pro` 補齊 Room entities / Widget receivers keep 規則（預計可將 Release APK 由 `14.3 MB` 降至 `~3.5 MB` 以下並顯著提升冷啟動載入速度）。

### [x] `PERF-04`（P1）：`ChecklistRepository` 中的 N+1 查詢與全表掃描 *(已於 v0.23.2 優化)*
- **位置**：[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L153-L164)、[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L464-L532)
- **現況問題**：
  1. `deleteItemsByIds(itemIds)` 對每筆 `itemId` 迴圈呼叫 `reminderDao.getItemSchedules(itemId)` 與逐筆 `deleteReminderById`（N+1 查詢），且 `ReminderEntity` 已配置 `onDelete = ForeignKey.CASCADE`，刪除項目時資料庫會自動級聯刪除排程。
  2. `stripTagFromAllItems(tagToken, checklistId)` 即使傳入非空的 `checklistId`（刪除單一清單標籤），第 471 行仍呼叫 `dao.getAllItems()` 讀取所有清單項目後才在記憶體 `filter { it.checklistId == checklistId }`，而非直接呼叫 `dao.getItemsByChecklist(checklistId)`。
  3. `importAppBackupMerge` 與 `importAppBackupOverwrite` 迴圈呼叫 `importFullChecklist` 時，每匯入一個清單就在 `importFullChecklist` 第 260 行觸發一次 `WidgetSyncManager.notifyDataChanged(appContext)`，匯入 N 個清單會觸發 N+1 次全量 Widget 重繪。
- **修復方案**：
  1. 在 `ReminderDao` 新增 `@Query("SELECT * FROM reminders WHERE itemId IN (:itemIds)") suspend fun getSchedulesForItems(itemIds: List<Long>): List<ReminderEntity>`，一次查出並取消鬧鐘後直接呼叫 `dao.deleteItemsByIds(itemIds)`（交由 FK CASCADE 刪除排程列）。
  2. `stripTagFromAllItems` 於 `checklistId != null` 時改呼叫 `dao.getItemsByChecklist(checklistId)`。
  3. 為 `importFullChecklist` 增加 `notifyWidgets: Boolean = true` 參數，批量匯入時傳入 `false`，待外層迴圈結束後統一通知一次。

### [x] `PERF-05`（P2）：非惰性捲動列表與 `composed {}` 修飾符開銷 *(已於 v0.23.2 優化)*
- **位置**：[InfoCardSettingsPanel.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/InfoCardSettingsPanel.kt#L1116-L1207)、[ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L1792-L1840)、[SlideOutCancelModifier.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/SlideOutCancelModifier.kt#L154-L170)
- **現況問題**：
  1. `ArchivedItemsSettingsCard`（封存項目列表）使用 `Column(Modifier.verticalScroll(...)) { archivedItems.forEach { ... } }`，當長期累積上百筆封存項目時，開啟設定面板會一次組合並量測所有封存列。
  2. `ChecklistGeneralSettingsCard`（[InfoCardSettingsPanel.kt:1395-1415](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/InfoCardSettingsPanel.kt#L1395-L1415)）每次進入頁面時讀取 24 個 `stringResource` 並以 19 個字串作為 `remember` key。
  3. `Modifier.slideOutCancelClickable` 使用 `composed {}` 實作，每顆按鈕皆會建立獨立的子組合狀態與 `DisposableEffect`。
- **修復方案**：
  1. 將 `ArchivedItemsSettingsCard` 改為 `LazyColumn(key = { it.id })`。
  2. 將 `DisplayPresetOption` 改為存放 `@StringRes` ID，只在點擊套用範本或渲染標題時解析字串。

---

## 3. 潛在問題與邏輯錯誤詳解 (`[BUG]`)

### [x] `BUG-01`（P0）：`ChecklistRepository` 多步驟跨表寫入未包覆 `database.withTransaction` *(已於 v0.23.1 修復)*
- **位置**：[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L166-L344)、[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L612-L680)、[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L1027-L1053)
- **現況問題**：
  1. `importAppBackupOverwrite` 先執行 `reminderDao.deleteAllReminders()`、`itemStatusLogDao.deleteAllLogs()`、`dao.deleteAllChecklists()`，隨後才在迴圈中逐一插入新清單與項目；全程未包在 Room `withTransaction` 中。一旦寫入中途發生例外或進程中斷，舊資料已被清空且無法回滾。
  2. 此外，缺少 Transaction 會導致刪除與插入過程中的每一步都即時觸發 Room `InvalidationTracker`，使 UI 收到多次「資料庫為空或半成品」的中間態 Flow。
  3. `migrateItem` / `undoMigrateItem`（跨 `check_items`、`reminders`、`item_status_logs` 三表更新）與 `seedInitialDataIfNeeded`（主程式與 Widget 冷啟動可能同時檢查 `getChecklistCount() == 0` 並重複寫入種子清單）亦未使用 `withTransaction`。
- **修復方案**：
  - 為 `ChecklistRepository` 注入 `private val database: AppDatabase = AppDatabase.getInstance(context)`，使用 `database.withTransaction { ... }` 包覆 `importFullChecklist`、`importAppBackupMerge`、`importAppBackupOverwrite`、`migrateItem`、`undoMigrateItem`、`resetChecklistItems`、`checkAllChecklistItems` 與 `seedInitialDataIfNeeded` 的資料庫讀寫區段（將 `AlarmManager` / `NotificationHelper` / `WidgetSyncManager` 副作用留在 Transaction 提交後執行）。

### [x] `BUG-02`（P0）：`MainScreenViewModelTest.kt` 引用已移除之舊架構類別導致測試編譯失敗 *(已於 v0.23.1 修復)*
- **位置**：[MainScreenViewModelTest.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/test/kotlin/com/example/totalcheck/ui/main/MainScreenViewModelTest.kt#L1-L27)
- **現況問題**：
  - 檔案仍引用 `com.example.totalcheck.data.DataRepository`、`MainScreenViewModel`、`MainScreenUiState`，執行 `.\gradlew :app:testDebugUnitTest` 時於 `:app:compileDebugUnitTestKotlin` 直接編譯失敗。
- **修復方案**：
  - 重寫單元測試以覆蓋現行核心純邏輯元件：`ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec`、`TagCatalog`、`ChecklistFilterState` 與 `ReminderScheduler` 時間推算測試。

### [x] `BUG-03`（P1）：`ReminderBootReceiver` 重掛週期鬧鐘時洗掉「略過一次（Skipped Once）」狀態 *(已於 v0.23.1 修復)*
- **位置**：[ReminderBootReceiver.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/reminder/ReminderBootReceiver.kt#L66-L83)
- **現況問題**：
  - 當使用者在週期提醒上長按切換為「已略過（略過下一次觸發）」時，`reminder.triggerEpochMillis` 會被推遲至下下一個週期點（大於 `standardNext`）。
  - 但當手機重開機（`ACTION_BOOT_COMPLETED`）、App 更新（`ACTION_MY_PACKAGE_REPLACED`）或精確鬧鐘權限變更時，`ReminderBootReceiver` 第 67 行無條件以 `nowMillis` 重新計算 `nextTrigger = computeNextTriggerEpochMillis(...)` 並寫回 DB，導致原本略過的那一次提醒又復活。
- **修復方案**：
  - 若 `action !in setOf(Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)` 且 `reminder.triggerEpochMillis > nowMillis`，應保留既有的 `reminder.triggerEpochMillis` 直接呼叫 `ReminderScheduler.scheduleReminder(appContext, reminder)`；僅在 `triggerEpochMillis <= nowMillis` 或系統時間／時區變更時才重新推算。

### [x] `BUG-04`（P1）：系統通知與種子資料未套用 App 內建語言（`AppLanguageManager.wrapContext`） *(已於 v0.23.1 修復)*
- **位置**：[NotificationHelper.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/reminder/NotificationHelper.kt#L28-L204)、[ChecklistRepository.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/repository/ChecklistRepository.kt#L1027-L1053)
- **現況問題**：
  - `DirectWidgetRenderer` 已使用 `AppLanguageManager.wrapContext(appContext)` 確保小工具跟隨 App 內建語言切換；但 `NotificationHelper.evaluateAndNotifyIfNeeded()` 與 `ensureChannel()` 直接使用未封裝的 `context.applicationContext.getString(...)`。
  - 當使用者在全域設定面板將語言切為 English（系統為中文）或繁體中文（系統為英文）時，彈出的清點提醒通知與動作按鈕仍顯示系統語言；且 `ensureChannel` 因 `if (manager.getNotificationChannel(CHANNEL_ID) != null) return` 不會在語言切換後更新頻道名稱。
- **修復方案**：
  - 在 `NotificationHelper.ensureChannel()` 與 `evaluateAndNotifyIfNeeded()` 開頭以 `val localizedContext = AppLanguageManager.wrapContext(context.applicationContext)` 取得在地化 Context，並移除 `ensureChannel` 的提早返回（`createNotificationChannel` 對既有 channel ID 呼叫時僅會安全更新名稱與描述，不會重置使用者通知偏好）。
  - `ChecklistRepository.seedInitialDataIfNeeded()` 同樣改用 `AppLanguageManager.wrapContext(appContext).resources`。

### [x] `BUG-05`（P1）：桌面 Widget 勾選與重置直接呼叫 `ChecklistDao`，漏寫 `ItemStatusLogEntity` 狀態異動紀錄 *(已於 v0.23.1 修復)*
- **位置**：[WidgetSyncManager.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSyncManager.kt#L419-L423)、[WidgetSyncManager.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSyncManager.kt#L541-L544)、[WidgetSyncManager.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSyncManager.kt#L572-L575)
- **現況問題**：
  - 開發規範要求所有寫入透過 `ChecklistRepository` 並於勾選／重置時記錄 `item_status_logs`。
  - 但 `WidgetSyncManager` 的 `CMD_TOGGLE_ITEM`、`CMD_RESET_STAGE` 與 `CMD_FORCE_RESET` 在 `persistAction` 中直接呼叫 `AppDatabase.getInstance(ctx).checklistDao().updateItemChecked(...)` 與 `resetChecklistItems(...)`，完全未寫入 `ItemStatusLogEntity`。
- **修復方案**：
  - 在 `persistAction` 中改為寫入對應的 `ItemStatusLogEntity`（或呼叫 `ChecklistRepository` 提供之無重複 Widget 刷新的內部持久化方法）。

### [x] `BUG-06`（P2）：外部檔案匯入未限制讀取大小（潛在 OOM 風險） *(已於 v0.23.1 修復)*
- **位置**：[ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L2248-L2282)、[GlobalSettingsModal.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/GlobalSettingsModal.kt#L250-L267)
- **現況問題**：
  - 使用者透過系統檔案選取器選擇匯入檔案時，`openInputStream(uri)?.bufferedReader()?.use { it.readText() }` 未檢查 `OpenableColumns.SIZE` 或限制最大讀取字元數。若誤選數十 MB 的非預期檔案，將直接在記憶體建立巨型字串導致 OOM。
- **修復方案**：
  - 抽取共用之安全檔案讀取輔助函式（限制上限如 `2 MB` / `2_000_000` bytes，超過時直接回傳錯誤提示）。

---

## 4. 程式結構與邏輯重複問題 (`[DUP]`)

### [x] `DUP-01`（P2）：全域標籤卡與清單標籤卡 ~220 行 UI 結構高度重複 *(已於 v0.23.3 重構)*
- **位置**：[InfoCardSettingsPanel.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/InfoCardSettingsPanel.kt#L816-L1049)（`TagScopeSettingsCard`） vs [GlobalSettingsModal.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/GlobalSettingsModal.kt#L639-L847)（`GlobalTagsSettingsCard`）
- **現況問題**：
  - 兩者皆實作「新增標籤輸入框 + 建立按鈕 + `LiquidFixedTagIconRow` 6 格圖示列 + 空狀態提示 + `FlowRow` 標籤晶片池與刪除按鈕」。
  - `TagScopeSettingsCard` 甚至仍保留 `if (scope == TagScope.GLOBAL)` 的分支（第 882、963 行），但現在只會被傳入 `TagScope.CHECKLIST`。
- **修復方案**：
  - 提煉共用之 `TagPoolEditorSection(scope: TagScope, compact: Boolean, ...)` 元件，由 `InfoCardSettingsPanel`（緊湊尺寸）與 `GlobalSettingsModal`（標準尺寸）共用同一套驗證與晶片渲染邏輯。

### [x] `DUP-02`（P2）：`AppBackupCodec` 與 `ChecklistTransferCodec` 序列化／解析輔助函式重複，以及 SAF 檔名讀取重複 *(已於 v0.23.3 重構)*
- **位置**：
  - [AppBackupCodec.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/parser/AppBackupCodec.kt#L369-L389) vs [ChecklistTransferCodec.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/data/parser/ChecklistTransferCodec.kt#L397-L413)
  - [ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L2248-L2282) vs [GlobalSettingsModal.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/GlobalSettingsModal.kt#L1446-L1471)
- **現況問題**：
  - `parseTagArray` / `parseTagSpecArray` 與 `normalizeScheduleKind` 在兩個 Codec 檔案中完全重複。
  - 查詢 `OpenableColumns.DISPLAY_NAME` 與讀取 Uri 文字的邏輯分別寫在 `ScopedModalOverlay.kt` 與 `GlobalSettingsModal.kt`。
- **修復方案**：
  - 將 `parseTagSpecArray` 與 `normalizeScheduleKind` 在 `ChecklistTransferCodec` 設為 `internal`，供 `AppBackupCodec` 直接呼叫；將 SAF 文件讀取統一抽至 `data/parser/DocumentUriReader.kt`。

### [x] `DUP-03`（P2）：數學插值輔助函式 `smoothstep` 重複定義 *(已於 v0.23.3 重構)*
- **位置**：[CapsuleComponents.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/CapsuleComponents.kt#L174-L178) vs [InfoCardSettingsPanel.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/InfoCardSettingsPanel.kt#L146-L150)
- **修復方案**：
  - 將 `internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float` 統一提取為 `ui/main/` 共用套件級函式。

### [x] `DUP-04`（P2）：超大單一原始碼檔案（God Files）拆分建議 *(已於 v0.23.3 重構)*
- **位置**：
  - [TotalCheckScreen.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckScreen.kt)（3,478 行）
  - [CapsuleComponents.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/CapsuleComponents.kt)（2,543 行）
  - [ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt)（2,514 行）
  - [InfoCardSettingsPanel.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/InfoCardSettingsPanel.kt)（2,254 行）
- **修復方案（結構重構時程）**：
  - 將 `QuickInputBar` / `QuickInputBarHost`（~450 行）與 `TopAppHeaderBar`（~130 行）自 `TotalCheckScreen.kt` 拆出為獨立檔案（`QuickInputBar.kt`、`TopAppHeaderBar.kt`）。
  - 將 `LiquidFixedTagIconRow` + `MoreTagIconsPopup` + `TagPoolEditorSection`（~480 行）自 `InfoCardSettingsPanel.kt` 拆出至 `LiquidFixedTagIconRow.kt` 供全域與清單設定面板共用。

---

## 5. 死碼、編譯警告與未引用資源清理 (`[CLEAN]`)

### [x] `CLEAN-01`（P3）：移除已廢棄之獨立封存彈窗 `ChecklistModalContent.ArchivedItems` 與無效參數鏈 *(已於 v0.23.3 清理)*
- **位置**：
  - [ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L170-L172)、`1420-1560`、`2327-2396`（`ArchivedItems` 彈窗分支與 `ArchivedItemCapsuleRow`）
  - [CapsuleComponents.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/CapsuleComponents.kt#L195)、`215-216`（未使用的 `onOpenArchivedItems` 與 `@Suppress("UNUSED_PARAMETER") archiveButtonFocusRequester`）
  - [TotalCheckScreen.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckScreen.kt#L193)、`1032`、`1137`、`1784`、`2261-2266`、`2466`（`archiveFocusRequesters` 配置與傳遞鏈）
- **說明**：自 M9 Part 5 移除清單資訊卡下排獨立封存鈕並將封存管理整合進 `InfoCardSettingsPanel`（`UI-22`）後，`onOpenArchivedItems` 在 `CapsuleProgressModule` 內已無任何呼叫點，整條傳遞鏈與 `ScopedModalOverlay` 內的 `ArchivedItems` 彈窗（約 210 行）均為死碼。

### [x] `CLEAN-02`（P3）：清除 Kotlin 編譯器警告（棄用 `LocalClipboardManager`、恆真判斷與冗餘 `?.`） *(已於 v0.23.3 清理)*
- **位置**：
  - [TotalCheckScreen.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckScreen.kt#L2302)：`if (created != null)`（`created: TagDefinition` 為非空型別，條件恆為 `true`）。
  - [ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L1334)：`targetItem?.id`（於 `isAutoRestoreMode` 分支下 `targetItem` 已確認非空）。
  - [TotalCheckScreen.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckScreen.kt#L177)（及 `1803`、`3050`）與 [ScopedModalOverlay.kt](file:///c:/Users/weiqi/Projects/total-check/app/src/main/kotlin/com/example/totalcheck/ui/main/ScopedModalOverlay.kt#L265)：`LocalClipboardManager` 於 Compose 1.10 已標記 Deprecated，封裝基於 Android `ClipboardManager` 的 `ClipboardHelper` 輔助物件統一讀寫剪貼簿，達成零編譯警告。

### [x] `CLEAN-03`（P3）：清理未引用之方法與狀態欄位 *(已於 v0.23.3 清理)*
- `WidgetSyncManager.kt:37`：`WidgetInstanceState.lastToggledItemId`（於 5 處寫入，但 `DirectWidgetRenderer` 0 次讀取）。
- `UserPreferencesRepository.kt:32, 485, 516`：`WidgetPreferences.resetConfirmUntilMillis`、`setWidgetResetConfirmUntilMillis()`、`keyResetConfirmUntil()`（重置確認倒數已改由記憶體管理，DataStore 鍵值從未寫入）。
- `MainViewModel.kt`：移除與 `toggleFilterUncheckedOnly()` 重複的 `toggleShowUncheckedOnly()`，以及已被 `handleReminderLongPress()` 取代的 `scheduleQuickReminder15m()` / `undoQuickReminder()`；保留 `[HOOK-01..04]` 擴充接口（`ItemStatusLogDao`、`ChecklistFilterState` 等）。

### [x] `CLEAN-04`（P3）：清理 38 個未引用之三語系字串資源鍵值 *(已於 v0.23.3 清理)*
- **位置**：`app/src/main/res/values/strings.xml`、`values-zh/strings.xml`、`values-b+zh+Hant/strings.xml`
- **已清理鍵值清單（共 38 項，三語系剩餘 297 項鍵值 100% 對齊）**：
  - 設定面板改版後退役之副標與舊分頁標籤（14 項）：`info_settings_panel_title`、`info_settings_card_global_subtitle`、`info_settings_card_checklist_subtitle`、`info_settings_card_archived_subtitle`、`info_settings_card_transfer_subtitle`、`info_settings_card_general_subtitle`、`info_settings_tab_tags`、`info_settings_tab_global_tags`、`info_settings_tab_checklist_tags`、`info_settings_tab_archived`、`info_settings_tab_archived_short`、`global_settings_subtitle`、`global_settings_language_subtitle`、`global_settings_backup_subtitle`。
  - 提醒設定面板與舊版封存／標籤彈窗退役文案（24 項）：`filter_unchecked_only`、`widget_left_filtered`、`widget_overflow_more`、`action_reminder_short`、`reminder_time_section_label`、`reminder_hour_label`、`reminder_minute_label`、`cd_increase_hour`、`cd_decrease_hour`、`cd_increase_minute`、`cd_decrease_minute`、`reminder_repeat_section_label`、`reminder_repeat_once_hint`、`reminder_only_if_unchecked_desc`、`action_send_test_notification`、`cd_open_archive_panel`、`cd_open_archive_panel_count`、`dialog_archived_items_title`、`archived_items_subtitle_checklist`、`a11y_item_tags_long_press_reserved`、`item_tags_create_section_label`、`item_tags_new_name_placeholder`、`snackbar_item_tags_long_press_reserved`、`a11y_toggle_dynamic_color_long_press`。
