<!-- tpl: ARCHITECTURE v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 架構契約 (`ARCHITECTURE.md`)

> 寫入者: AI Studio 於收尾 Phase 寫入 (AGENTS §5.3), 本機審. 規則皆附 ADR 或 Guard 指標; 常數只留實碼指標 (`路徑#符號`); 沿革見 git 與 `CHANGELOG.md`. 鐵律總綱見 AGENTS §3.

## 1. 總覽與資料流

本 App 為單一 `:app` 模組, 純離線, 單向資料流 (UDF) 架構. 前景雙 Activity, 桌面小工具與背景鬧鐘 Receiver 統一透過進程級單例 `AppDatabase` 與 `ChecklistRepository` 讀寫持久化狀態, 杜絕跨入口分叉與競態.

1. **前景 UI 入口**: `MainActivity` (Compose M3, 觸覺與音效注入) 與隔離透明浮層 `SnoozeOverlayActivity` (`UI-50`) 訂閱主題, 語系與狀態流.
2. **狀態協調層**: `MainViewModel` (核心清單流, 領域切片與 `LiveUpdateViewModelCoordinator`) 轉換 UI 事件為單向狀態.
3. **倉儲與交易層**: `ChecklistRepository` 協同 `ReminderRepository` 與 `ChecklistBackupRepository` 執行 Room `withTransaction`, 異動紀錄與雙層標籤同步.
4. **單一持久化底層**: 進程級單例 `AppDatabase` (Room 無損遷移) 與 `UserPreferencesRepository` (DataStore 與同步語系快取) 提供唯一事實來源.
5. **提交後雙口同步**: 倉儲經 `WidgetSyncPort` 驅動 `WidgetSyncManager` / `DirectWidgetRenderer`, 經 `LiveUpdateSyncPort` 驅動軌道 A (`LiveSessionCoordinator`) 與軌道 B (`QuickAddNotificationManager`).
6. **背景排程與喚醒恢復**: `ReminderScheduler` 排程系統鬧鐘; `ReminderBroadcastReceiver`, `ReminderBootReceiver` 與 `LiveNotificationActionReceiver` 以 `withBroadcastWakeLock` 共用單例 DB 恢復排程與雙軌通知.

為何如此: 前景 Activity, 桌面小工具與背景 Receiver 可能在不同程序喚醒路徑同時存取資料, 統一收斂於單例 `AppDatabase` 與提交後 `WidgetSyncPort` / `LiveUpdateSyncPort` 才能避免狀態分叉與競態.

為何如此: 維持單一 `:app` 模組並以 Package 隔離取代多模組拆包, 可在零跨模組介面樣板下保持 `Guard 6` 靜態 0 豁免邊界 (`ADR-003`).

## 2. 分層隔離

### 2.1 依賴方向與契約常數表

- 維持單一 `:app` 模組並以 Package 作為邏輯架構邊界, 嚴禁拆多模組 (ADR-003)
- `ui/main/` 根目錄僅保留頂層協調與入口檔, 業務拆分為高內聚子套件 (ADR-003)
- `data/` 嚴禁依賴 `ui/*` 與 `androidx.compose.*`; `data/parser/` 嚴禁依賴 `android.*` (ADR-003, Guard 6)
- `data/liveupdate` 與 `ui/main/speech` 嚴禁宣告 `INTERNET` 或網路套件; 語音偏好不入全量備份 (ADR-004, ADR-016, Guard 1)
- `data/widget` 嚴禁引入 `androidx.glance.*`; `setColorStateList` 僅限 `DirectWidgetRenderer.kt` API 31+ 閘控 (ADR-002, Guard 4)
- `ui/main/*` 禁止繞過 `AppDatabase.getInstance` 或 `MainViewModel` 操作 Room DAO; `tactile` 維持零業務 UI 依賴 (ADR-003)
- `ui/main/list` 捲動或排版每幀禁止寫入 Composition 狀態; `colorpicker` 除 `ThemeColorPickerModal.kt` 外禁 `Color(0x...)` (ADR-006, ADR-019, Guard 3)
- 全 App 統一圖示庫單向分層: 純 Kotlin 目錄與免遷移協定下沉 `data/model/` (`AppIconCatalog`, `LiveIconSpec`), 實心/空心純白 2D VectorDrawable 映射置於 `data/common/AppIconDrawableRegistry.kt`, 深淺面著色與 1..2 字素簇離線 Bitmap 繪製全面收斂至 `data/liveupdate/LiveIconBitmapRenderer.kt`; `ui/main/modal/TagIconCatalog.kt` 僅保留資源與三語系名稱門面, 並以共用原語 `AppIconPickerRow` / `AppIconLibraryPopup` 統一供應標籤與即時動態選取 (ADR-003, ADR-010, ADR-016, Guard 6)
- `checklistLiveProgressStyles` 僅保留於 DataStore/備份與非超級島降級通知文字條相容層 (`BackupPreferencesStore`, `UserPreferencesRepository`, `LiveSessionCoordinator`), UI 與 ViewModel 層 (`MainViewModelPorts.kt`, `LiveUpdateViewModelCoordinator.kt`, `MainViewModel.kt`) 已無死接線 (ADR-017)

| 常數 (路徑#符號) | 影響面 |
| :--- | :--- |
| `app/src/main/kotlin/com/example/totalcheck/data/local/AppDatabase.kt#AppDatabase` | Room 單例與無損遷移版號 |
| `app/src/main/kotlin/com/example/totalcheck/data/io/DocumentUriReader.kt#MAX_IMPORT_BYTES` | SAF 匯入上限 |
| `app/src/main/kotlin/com/example/totalcheck/data/model/TagCatalog.kt#CHECKLIST_TAG_PREFIX` | 清單層標籤前綴 |
| `app/src/main/kotlin/com/example/totalcheck/data/model/AppIconCatalog.kt#AppIconCatalog` | 全 App 20 組圖示鍵, 4 語意分組與舊標籤鍵相容映射 |
| `app/src/main/kotlin/com/example/totalcheck/data/model/LiveIconSpec.kt#LiveIconSpec` | 即時動態圖示免遷移 Token 編解碼與 1..2 字素簇清洗 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/AppIconDrawableRegistry.kt#AppIconDrawableRegistry` | 全 App 實心/空心純白 VectorDrawable 資源映射 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveIconBitmapRenderer.kt#LiveIconBitmapRenderer` | 即時動態深淺通知面雙色著色與 1..2 字素簇 Bitmap 繪製 |
| `app/src/main/kotlin/com/example/totalcheck/data/theme/ThemeColorMath.kt#MIN_ACCENT_CONTRAST` | 自訂色 WCAG 對比 |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/BroadcastWakeLock.kt#REMINDER_WAKE_LOCK_TIMEOUT_MS` | 廣播喚醒鎖逾時 |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/ReminderBootReceiver.kt#OVERDUE_CATCHUP_WINDOW_MS` | 開機過期補發視窗 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/PendingIntentRequestCodes.kt#KIND_LIVE_SESSION_END_ALARM` | 軌道 A 結束鬧鐘號段 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/PendingIntentRequestCodes.kt#KIND_LIVE_EXPIRING_WARN` | 軌道 A 臨期 30 分鐘靜默預警鬧鐘號段 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/PendingIntentRequestCodes.kt#KIND_LIVE_EXTEND_30M` | 軌道 A 延長 30 分鐘動作號段 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/PendingIntentRequestCodes.kt#KIND_QUICK_ADD_REPLY` | 軌道 B 唯一可變號段 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSurfaceModels.kt#LIVE_ITEM_SESSION_NOTIFICATION_ID_NAMESPACE` | 軌道 A 單項目高位通知空間 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSurfaceModels.kt#QUICK_ADD_NOTIFICATION_ID` | 軌道 B 單例通知 ID |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinator.kt#SYNC_DEBOUNCE_MS` | 軌道 A 推播防抖 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinator.kt#DEFAULT_MANUAL_DURATION_MINUTES` | 手動動態預設時長 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinator.kt#UNDO_CLOSE_DELAY_MS` | 單項目反悔收島寬限 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinator.kt#EXTEND_DURATION_MILLIS` | 軌道 A 臨期延長時長 (30 分鐘) |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/LiveSessionCoordinator.kt#EXPIRING_WARN_LEAD_MILLIS` | 軌道 A 臨期預警提前量 (30 分鐘) |
| `app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetSnapshotStore.kt#NOTIFY_DEBOUNCE_MS` | 小工具刷新防抖 |
| `app/src/main/kotlin/com/example/totalcheck/data/widget/WidgetActionProcessor.kt#TOGGLE_RIPPLE_DELAY_MS` | 小工具水波紋延遲 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/MainViewModel.kt#MainViewModel` | 冷啟動骨架屏停留 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/settings/global/GlobalSettingsModal.kt#GlobalSettingsModalOverlay` | 全域設定頂部留白 |

### 2.2 功能域單跳路由表

入口路徑相對於 `app/src/main/kotlin/com/example/totalcheck/`.

| 功能域 | 入口 | 相關 ADR 或 Guard |
| :--- | :--- | :--- |
| 主畫面狀態與協調層 | `ui/main/MainViewModel.kt` | ADR-003, ADR-015 |
| 頂部清單頁籤列 | `ui/main/tabbar/ExpandingChecklistTabBar.kt` | ADR-005 |
| 清單資訊卡與設定輪播 | `ui/main/infocard/CapsuleProgressModule.kt` | ADR-006, ADR-007, ADR-008 |
| 項目堆疊列表與卡片 | `ui/main/list/BidirectionalStackedCardList.kt` | ADR-001, ADR-005, ADR-011 |
| 底部快速輸入列 | `ui/main/input/QuickInputBar.kt` | ADR-004 |
| 離線語音與診斷 | `ui/main/speech/OfflineSpeechController.kt` | ADR-004, Guard 1 |
| 提醒排程與延後浮層 | `ui/main/reminder/ReminderModalContent.kt` | ADR-011, ADR-012, ADR-013 |
| 自訂應用程式色彩 | `ui/main/colorpicker/ThemeColorPickerModal.kt` | ADR-009, Guard 3 |
| 局部彈窗, 共用圖示原語與動態診斷 | `ui/main/modal/ScopedModalOverlay.kt` | ADR-010, ADR-016 |
| 全域設定與全量備份 | `ui/main/settings/global/GlobalSettingsModal.kt` | ADR-008, ADR-014, ADR-017, ADR-018 |
| 觸覺與音效原語 | `ui/main/tactile/SlideOutCancelModifier.kt` | ADR-009, ADR-014 |
| 資料庫與倉儲排程 | `data/repository/ChecklistRepository.kt` | ADR-003, ADR-018, Guard 5, Guard 6 |
| 即時動態與常駐快增 | `data/liveupdate/LiveSessionCoordinator.kt` | ADR-016, ADR-017, Guard 1 |
| 原生桌面小工具 | `data/widget/DirectWidgetRenderer.kt` | ADR-002, Guard 4 |

## 3. 核心領域

- 主畫面與小工具查詢一律排除 `isArchived = 1` 並固定 `ORDER BY sortOrder ASC, id DESC`; 勾選絕不移動原位 (ADR-001)
- 全域標籤以純名稱存 `tag_pool_json` 渲染實心圖示; 清單標籤以 `#list:` 前綴隔離存 `checklist_tag_pools_json` 渲染空心圖示 (ADR-010)
- `UI-21` 與 `UI-47c` 標籤原地編輯必須在單一交易同步更新 `check_items.tags`, 快取與小工具; 跨清單遷移剔除 `#list:` 標籤 (ADR-010)
- `KIND_REMINDER` 支援清單與單品級通知並顯示 `UI-27` 純視覺時間標記; `KIND_AUTO_RESTORE` 僅限單品級靜默重置, 不發通知且不亮小工具鈴鐺 (ADR-011)
- 小工具實例依 `appWidgetId` 隔離綁定清單與篩選狀態; `ChecklistDisplayConfig` 按 `checklistId` 隔離並同步套用於主畫面與雙形態小工具 (ADR-002, ADR-015)

為何如此: 原位勾選保障使用者連續清點的肌肉記憶; 雙層標籤與 `REMINDER` / `AUTO_RESTORE` 語意分離避免跨清單汙染與靜默復原誤擾.

## 4. 宿主與效能

- 所有 SAF 文件匯入一律經 `DocumentUriReader.readUtf8Document()` 實施位元組與字元雙上限防 OOM (常數見 §2.1) (ADR-018)
- `KIND_REMINDER` 與延後優先採 `setAlarmClock` 免疫 Doze; `KIND_AUTO_RESTORE` 與軌道 A 結束／臨期預警鬧鐘採 `setExactAndAllowWhileIdle`, 撤權平滑降級 (ADR-012, ADR-016)
- 背景 Receiver 採 `withBroadcastWakeLock` 喚醒鎖與開機補發恢復雙軌通知, 並以 `runSuspendCatching` 嚴禁吞掉 `CancellationException` (ADR-012, ADR-018)
- `LiveSessionCoordinator` 以單例 `Mutex` 搭配防抖序列化推播, 支援清單級 (`0x20000000`) 與單項目 (`0x22000000`) 並存; HyperOS 超級島展開態與焦點卡片採原生 `RemoteViews` DIY 日/夜間共用版面 (`setCustomRemoteView` / `setCustomNightRemoteView` / `setCustomIslandExpandRemoteView`), 根容器 `minHeight="84dp"` 垂直置中且單項目態省略 `contentIntent` 去握把 (改由根容器直開 App) 而清單態保留握把, 上半部為 `42dp` 主圖示 (向量內距 `4%`), `16sp` Bold 標題 / `13sp` 低對比副標與 `68dp x 42dp` 毛玻璃半透明純文字膠囊 (`已備` / `復原`, 臨期 <= 30 分鐘且非反悔態時左側按需顯示 `+30 分`), 下半部僅於清單剩餘 >= 2 項時顯示 `34dp` 高一體式低對比膠囊導覽條 (`8dp` 底部握把避讓間距, 內含左右 `22dp` 向量箭頭與 `540x40` 路線 A 加寬 7 格滑動視窗純定位條 Bitmap), 支援 `previewItemId` 循環預覽 (依 `ORDER BY sortOrder ASC, id DESC`), 精準勾選自動推進與 4 秒反悔寬限 (附 5 秒保底鬧鐘); 上下切換, 延長, 臨期預警重繪與反悔態一律強制靜默防浮動 (`setEnableFloat(false)` / `setIslandFirstFloat(false)` / `setReopen(false)`), 到期或全完自動收島且手動滑掉後視窗內不再重彈 (ADR-001, ADR-016, ADR-017)
- 即時動態圖示統一經 `LiveIconSpec.decode()` 與 `LiveIconBitmapRenderer.renderToBitmap()` 離線繪製: `HyperIslandLiveRenderer` 分別生成深/淺雙色面 Bitmap 供應小島/夜間卡片與日間卡片, `Android16LiveUpdateRenderer` 與 `LegacyOngoingLiveRenderer` 依系統深淺色生成 `LargeIcon`, `DefaultBell` 回傳 `null` 沿用靜態鈴鐺資源 (ADR-003, ADR-016)
- 軌道 B 收到快速新增回覆後無論筆數皆於 `finally` 重發單例通知結束 `RemoteInput` 轉圈, 有新增時同步小工具與活躍工作階段 (ADR-017)
- `UI-50` 強制由 `PendingIntent.getActivity` 直啟並隔離任務棧; 僅排程成功才清原通知, 任何取消一律保留原通知 (ADR-013)
- 小工具刷新遇零實例直接跳過並防抖合併; 勾選走記憶體熱路徑並延遲呈現水波紋, 同時補寫異動日誌與同步雙軌進度 (ADR-002, ADR-016)
- 冷啟動首幀對 `ThemeConfig?` 為 `null` 採骨架屏閘控, 並於入口與背景預先包裹同步語系快取防錯色與語系閃爍 (ADR-015)
- 資訊卡依鍵盤高度收合但於設定面板開啟或頁籤改名期間必須凍結; 行內編輯採 `imeAnimationTarget` 單次鎖定置中防跳動 (ADR-005)

為何如此: 背景廣播, 系統休眠與多實例小工具均屬不可控宿主生命週期, 所有防抖, 喚醒鎖, 取消安全與首幀閘控皆為防漏響, 防 OOM 與防閃爍之底線 (常數指標集中於 §2.1).
