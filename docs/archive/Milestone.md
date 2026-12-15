# TotalCheck — 版本里程碑紀錄與待辦路線圖 (`Milestone.md`)

> **當前基準版本**：`v0.33.0`（`versionCode = 29`，M0 ～ M12 核心演進與 19 項技術審查已全數結案）
> **關聯文件**：[系統規格書 (`SPEC.md`)](SPEC.md) ｜ [專案交接地圖 (`HANDOFF.md`)](HANDOFF.md) ｜ [54 項現役 UI 元件表 (`docs/COMPONENTS.md`)](docs/COMPONENTS.md) ｜ [操作音效系統指南 (`docs/SOUND_EFFECTS_GUIDE.md`)](docs/SOUND_EFFECTS_GUIDE.md) ｜ [性能與潛在問題審查歸檔 (`docs/AUDIT_TODO.md`)](docs/AUDIT_TODO.md)

---

## 1. 歷代版本演進總表 (`[MILESTONE-TABLE]` — `v0.0.1` ~ `v0.33.0`)

| 版本標籤 | 里程碑階段 | 核心架構與交付重點 |
| :--- | :--- | :--- |
| `v0.0.1` ~ `v0.1.0` | **M0：UI 外殼定型** | 確立純離線單頁架構、「風格 C」`24.dp` 觸感膠囊模組、原地勾選狀態轉場、`0.97f` 按壓縮放與「只看未帶」過濾切換 |
| `v0.2.0` | **M1：資料持久化基底** | 串接 Room（`checklists` / `check_items`）、Preferences DataStore、首次啟動種子清單與 `WidgetSyncManager` 解耦架構 |
| `v0.3.0` ~ `v0.4.0` | **M2：Edge-to-Edge 與雙軌色彩** | `SystemBarStyle` 動態反轉、HyperOS 精調亮暗色盤 + Material 3 Dynamic Color、`RadialThemeTransitionContainer` 圓形擴散轉場與 `rememberReducedMotion()` |
| `v0.5.0` ~ `v0.6.1` | **M3：多清單分頁與 CRUD 閉環** | `HorizontalPager` 1:1 分頁、清單／項目 CRUD、冷啟動 `ThemeConfig?` 零閃爍、**底部快速輸入列**、**資訊卡重置鈕**與**底部提示條** Undo |
| `v0.7.0` ~ `v0.9.0` | **M4：高階物理動效與骨架屏** | **啟動骨架屏**（`TotalCheckSkeletonShimmer`）、`0.6f` 降採樣多波次主題擴散、**資訊卡進度條**過衝回彈、錯峰重置波浪、`DistantTabTransition` 遠距預熱 |
| `v0.10.0` | **M5：項目堆疊列表與拖曳重排** | 自訂**項目堆疊列表**（`StackedCardScrollLayout`：頂底 3 層立體堆疊、點擊展開、`ItemReflowAnim` / `NeighborRippleWave`）、**項目長按刪除環**、**項目拖曳手把**懸浮排序 |
| `v0.11.0` | **M6：頂部導覽與全域觸控優化** | **清單頁籤列**長按拖曳重排、`SlideOutCancelModifier`（`0.94f` 下沉與 `44.dp` 滑出取消）、**彈窗遮罩宿主**（記憶鍵盤高度首幀零跳動）、手風琴過捲動與三語系資源 |
| `v0.12.0` ~ `v0.12.1` | **M7：格式文檔解析與快速匯入** | 高容錯雙模式解析器 `ChecklistTextParser`、**新增清單彈窗**「空白清單 / 快速匯入」雙分頁（**彈窗液態分頁列**、剪貼簿貼上、`.txt`/`.md`/`.csv` 讀取、即時互動預覽） |
| `v0.13.0` ~ `v0.16.0` | **M8：原生雙形態桌面小工具** | `DirectWidgetRenderer` 直出**網格桌面小工具**（`2x2+` 1/2/3 欄 `<ListView>`）與**計數條桌面小工具**（`2x1~4x1`）；按 `appWidgetId` 隔離狀態、4 象限主題色票同步、`260ms` 水波紋延遲、空白處點擊進 App 與 `+ 新增` 自動聚焦輸入列 |
| `v0.17.0` ~ `v0.21.0` | **M9：智慧提醒、雙層標籤與基準定案** | Room `v1 → v5` 無損升級（`reminders`、`isArchived`、時間戳、`item_status_logs`、`targetDateEpochDay`）、`AlarmManager` 單次／指定日期／週期提醒與 `AUTO_RESTORE` 自動復原、**3D 時間滾輪**（快滑門檻 `950 dp/s`）與 4 碼直輸、全域（實心）／清單（空心）雙層標籤與狀態窗 3D 翻轉長按快切、1:1 向下推移之**資訊卡設定面板**與 `docs/COMPONENTS.md` 正式命名定案 |
| `v0.22.0` | **M10 - Part 1：全域設定面板、語言切換與全量備份** | 新增錨定**頂欄設定鈕**展開之**全域設定面板**（APP 即時語言切換、全域實心標籤管理、`AppBackupCodec` 全量 JSON 備份匯出入與合併／覆蓋還原）；**資訊卡設定面板**重構為 4 卡片輪播（清單標籤／封存／匯入匯出／單清單顯示設定 `ChecklistDisplayConfig`）；新增**項目遷移彈窗**與**底部快速輸入列**一鍵貼上／長按改提示 |
| `v0.23.0` | **M10 - Part 2：設定面板物理動效、Center-focus 輪播與全域面板精簡** | 新增 8 階漸進蓄力硬體震動＋藍框蓄力展開、單軸 `smoothstep` 重疊無縫展收 `1x ⇄ 2x (+16.dp)`、三層零重組 `LiquidSettingsPageIndicator` 液態圖示⇄圓點指示條、**Center-focus Scaling** 中心聚焦輪播；修復**資訊卡重置鈕**按壓外圈繪製順序；下移**全域設定面板**（`top = 62.dp`）露出設定鈕；提煉 `#16`～`#18` 動效技能並完成全專案性能審查（`docs/AUDIT_TODO.md`）與基準文檔 AI 索引化重構 |
| `v0.23.1` | **M10 - Stage 1：資料完整性與邏輯錯誤修復（`BUG-01..06`）** | 為 `ChecklistRepository` 跨表多步驟寫入包覆 `database.withTransaction`；新增 `DocumentUriReader`（`2 MB` 上限防 OOM）；修正 `ReminderBootReceiver` 重掛週期鬧鐘保留「略過一次」狀態；`NotificationHelper` 與種子清單補上 `AppLanguageManager.wrapContext`；桌面 Widget 勾選／重置補寫 `ItemStatusLogEntity`；重建 `MainScreenViewModelTest` 單元測試套件 |
| `v0.23.2` | **M10 - Stage 2：性能瓶頸優化與 Release R8 瘦身（`PERF-01..05`）** | `WidgetSyncManager.notifyDataChanged` 新增零小工具快速跳過與 `45ms` 防抖合併；消除 `MainViewModel` `combine` 內 `_optimistic*` 副作用寫入；`deleteItemsByIds` 消除 N+1；`ArchivedItemsSettingsCard` 改用 `LazyColumn`；移除未使用之 `navigation3` 與 `kotlin.serialization` 依賴並啟用 Release R8 縮減與資源壓縮 |
| `v0.23.3` | **M10 - Stage 3：重複邏輯提取與死碼清理（`DUP-01..04`, `CLEAN-01..04`）** | 拆出共用 `LiquidFixedTagIconRow.kt`、`TopAppHeaderBar.kt`、`QuickInputBar.kt`（含原生 `ClipboardHelper`）；`AppBackupCodec` 共用 `ChecklistTransferCodec` 輔助函式；移除廢棄之獨立封存彈窗 `UI-47` 與 `archiveFocusRequesters` 傳遞鏈；清理未引用欄位與 38 組退役字串鍵值 |
| `v0.24.0` | **M11 - Theme 1：`ui/main/` 結構全面拆分與邊界整理** | 徹底拆解並移除舊版超大檔案 `CapsuleComponents.kt`，細分為 `CapsuleProgressModule.kt`、`CapsuleCheckItemRow.kt`、`CapsuleCheckItemSubComponents.kt`；自 `TotalCheckScreen.kt` 與 `ScopedModalOverlay.kt` 拆出 `ChecklistPageContent.kt`、`TotalCheckSnackbarHost.kt`、`CreateChecklistModalContent.kt`、`ChecklistActionModals.kt`、`TagModalsContent.kt`、`ReminderModalContent.kt`，確立單一職責模組邊界 |
| `v0.25.0` | **M11 - Theme 2：離線背景通知與精準鬧鐘可靠度加固** | `AndroidManifest.xml` 新增 `WAKE_LOCK`（維持 0 `INTERNET`）與 `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` 攔截；`ReminderScheduler` 改為 `KIND_REMINDER`／延後採 `setAlarmClock` 免疫 Doze、`KIND_AUTO_RESTORE` 採 `setExactAndAllowWhileIdle`、無權限降級 `setAndAllowWhileIdle`；雙 Receiver 皆採 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 與 12 小時過期補發；新增 `ReminderReliabilityChecker` 與三處健檢介面（`UI-05` 頂欄警示點、`UI-47c` 健檢卡片含 Xiaomi/HyperOS 提示、`UI-42` 行內警示條） |
| `v0.26.0` | **M11 - Theme 3：App 色彩自訂彈窗（`UI-47d`，完成 `[HOOK-01]`）** | 長按**資訊卡編輯鈕**（`UI-17`）正式開啟 **`UI-47d` 自訂應用程式色彩彈窗**（`ThemeColorPickerModal.kt`）；新增 `ThemeColorDerivation` 雙角色色彩推導引擎（主強調色＋待備色自動推導 WCAG ≥ 4.2 亮暗色盤）、迷你主畫面即時預覽與亮暗切換、8 組預設色票＋二維飽和明度方塊＋色相滑桿＋Hex 輸入／貼上；儲存時自動關閉動態取色、即時同步桌面小工具（`WidgetThemePalette`）並納入 `AppBackupCodec` 全量備份 |
| `v0.27.0` | **M11 - Theme 4：標籤原地再編輯、自動復原四定點與週期提醒垂直排版** | `UI-21` 與 `UI-47c` 支援點擊既有標籤晶片帶入上方輸入列與圖示列原地編輯名稱／圖示（含同池重名防呆，同步更新全套用項目與小工具）；`UI-44` 自動復原分頁快捷時間改為 **`00:00`／`06:00`／`12:00`／`18:00`** 四定點（清點提醒維持相對加時間）；`UI-27` 週期提醒改為置中雙行垂直排列 |
| `v0.28.1` | **M11 - Theme 5：觸覺震動混合引擎初版與全互動覆蓋** | 重構 `TactileHaptics.kt` 獨立觸覺通道、優先權搶佔防抖、全完成連震、`TabSwitch`、拖曳落位與全互動元件震動覆蓋 |
| `v0.29.0` | **M12 - Part 1：短促段落感觸覺重構與提醒顯示細部優化** | `TactileHaptics.kt` 與 `MainActivity.kt` 改採 `WeakReference<View>` 系統手勢直通通道（`FLAG_IGNORE_VIEW_SETTING`）、優先 API 29+ 主動煞車預定義波形、`48–65ms` 靜音煞停間隔與 `60ms` 搶佔防重疊；`UI-27` 項目提醒時間移除獨立點擊防誤觸、略過文案簡化為緊接「略過」（無空白與相隔符號），並為提醒出現／消失與換行高度加入彈簧展開與 `animateContentSize` 平滑過渡 |
| `v0.30.0` | **M12 - Part 2：底部純離線語音輸入與 Android 13+ 模型診斷** | 新增 `OfflineSpeechController.kt`、`OfflineSpeechDiagnostics.kt`、`OfflineSpeechSettingsCard.kt` 與 `RECORD_AUDIO` 權限（零 `INTERNET`）；`QuickInputBar` 整合點擊自動停頓／長按放開即停雙互動、RMS 零重組光環與系統語音彈窗模式；支援 `queryIntentServices` 引擎顯式綁定、Android 13+ `checkRecognitionSupport` 離線語系對齊、`triggerModelDownload` 系統委派下載與錯誤碼診斷 |
| `v0.31.0` | **M12 - Part 3：全面操作音效系統與統一單一觸覺波形組** | 新增 `SoundEffectCatalog.kt`、`TactileSounds.kt` 與 `docs/SOUND_EFFECTS_GUIDE.md`（`[HOOK-06]`），純 Kotlin 44.1 kHz PCM 合成 16 種溫潤清脆音效（零外部檔案），於 `UI-47c` 提供「操作音效」總開關與 3 分組開關、完全跟隨系統音量且於靜音／震動模式自動靜音、納入全量 JSON 備份；同步移除觸覺「輕柔／標準／紮實」三檔強度 UI 與 `HapticIntensity`，統一單一最佳波形組並向下相容舊版備份 |
| `v0.32.0` | **M12 - Part 4：編輯項目名稱單次鎖定置中與連續性修復** | 重構 `ChecklistPageContent.kt`、`StackedCardScrollLayout.kt`、`CapsuleCheckItemRow.kt` 與 `TotalCheckScreen.kt` 之行內編輯置中管線：優先以 Android 11+ `WindowInsets.imeAnimationTarget` 單次鎖定目標位置（徹底消除「上、下、上」多次移動與 IME 收縮干擾）、首尾項目位移補齊、背景非編輯項縮放淡化（`0.92f` / `0.25f`）、鎖定捲動與點擊空白自動儲存平滑復歸 |
| `v0.33.0` *(現行版本)* | **M12 - Part 5：通知欄三鍵升級與透明浮層單手刻度延後視窗 (`UI-50`)** | 升級 `NotificationHelper.kt` 與 `ReminderBroadcastReceiver.kt` 通知列為滿編 3 鍵（`+5 分` 背景延後、`調時間` 以 `PendingIntent.getActivity` 直啟浮層、`✓ 已備／全備`）；新增 `SnoozeOverlayActivity.kt`（透明主題 `Theme.TotalCheck.TranslucentOverlay`、隔離任務棧不拉起主程式、不留存多工紀錄），提供底部 8 段非線性等距刻度（`5/10/15/20/30/40/50/60` 分）零重組滑桿、放手即生效與垂直滑出 `>64.dp` 安全取消（不清除未確認原通知） |

---

## 2. 已結案里程碑關鍵設計決策摘要 (`M8` ～ `M12`)

### 🔹 M8（`v0.13.0` ~ `v0.16.0`）：原生 Direct RemoteViews 雙桌面小工具
- **拒絕 Glance 與反射**：全面採用原生 `RemoteViews` + `<ListView>`（API 31+ `RemoteCollectionItems`，API 26–30 `TotalCheckWidgetViewsService`）與多軌靜態／動態色票映射（`WidgetThemePalette`）。
- **水波紋與防誤觸體驗**：勾選項目由 `WidgetSyncManager.tryHandleFastCommand` 延遲 `260ms` 刷新以完整呈現白色水波紋；列表未滿同行空槽位與底部空白填充列綁定 `CMD_OPEN_APP`；重置採 5 秒兩段式 `↺ ⇄ 確認?`。

### 🔹 M9（`v0.17.0` ~ `v0.21.0`）：智慧清點提醒、自動復原與雙層標籤系統
- **排程與通知閉環**：單次與指定日期提醒到點後自動停用且重置清單時不重啟；週期提醒自動掛載下一週期並支援長按「略過一次」；單品支援 `AUTO_RESTORE` 定時靜默恢復為待備（僅將**項目卡片**外框與**項目狀態指示條**轉藍）。
- **雙層標籤與狀態窗 3D 翻轉**：`64.dp` 狀態窗支援全狀態左右滑動 3D 翻轉至**項目狀態窗・標籤面**（短按開合併式**項目標籤彈窗**、長按快切 `lastAddedTagTokenByChecklist`）；全域標籤採實心圖示、清單標籤採 `#list:` 前綴與空心圖示。

### 🔹 M10（`v0.22.0` ~ `v0.23.3`）：雙設定面板架構、高階動效與全面技術審查結案
- **全域 vs 單清單設定分流**：跨清單設定收斂至**全域設定面板**（`UI-47c`，`top = 62.dp` 露出設定鈕）；單清單設定收斂至**清單資訊卡**長按 8 階漸進蓄力展開之 4 卡片 Center-focus 輪播（`UI-19`）。
- **19 項審查全數清零**：Stage 1～3 依序完成 `BUG-01..06`、`PERF-01..05` 與 `DUP/CLEAN-01..04`，歸檔於 `docs/AUDIT_TODO.md`。

### 🔹 M11（`v0.24.0` ~ `v0.28.1`）：模組拆分、通知可靠度加固與色彩自訂
- **模組拆分與零 God File**：徹底移除 `CapsuleComponents.kt`，並將 `TotalCheckScreen` 與 `ScopedModalOverlay` 按單一職責拆分。
- **純離線背景準時觸達**：以 `setAlarmClock` 保障重要清點提醒免疫 Doze、以 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 防止 Receiver 休眠中斷，並由 `ReminderReliabilityChecker` 與三處介面即時引導授權與省電白名單。
- **雙角色色彩推導與全端同步**：以 `UI-47d` 落地 `[HOOK-01]`，選定主強調色與待備色即自動推導符合 WCAG ≥ 4.2 的亮暗雙模式色盤，同步桌面小工具與 JSON 備份。

### 🔹 M12（`v0.29.0` ~ `v0.33.0`）：感官回饋定型、離線語音、編輯置中修復與單手延後浮層
- **觸覺與操作音效雙引擎解耦**：觸覺引擎改採 View 系統手勢直通＋主動煞車單一最佳波形組（移除無實質差異之三檔強度）；操作音效採純 Kotlin 合成溫潤清脆 16 語意（`[HOOK-06]` 預留 `res/raw` 零侵入替換），兩者獨立開關且同納入全量備份。
- **純離線語音與跨 OEM 相容**：在嚴守零 `INTERNET` 權限前提下，結合 `RECORD_AUDIO`、顯式 `RecognitionService` 綁定、Android 13+ `checkRecognitionSupport` 語系對齊與 `triggerModelDownload` 系統委派下載，兼顧 HyperOS 與原生 Android 體驗。
- **零跳動焦點編輯與免開主程式單手延後**：以 `WindowInsets.imeAnimationTarget` 單次鎖定置中徹底消除編輯跳動；通知欄滿編 3 鍵並以透明隔離任務棧 `SnoozeOverlayActivity`（`UI-50`）完成零打斷單手刻度延後閉環。

---

## 3. 下一階段擴充方向 (`[ROADMAP]`)

> **審查清單狀態**：原 M10 全面審查之 19 項待辦（`BUG-01..06`、`PERF-01..05`、`DUP-01..04`、`CLEAN-01..04`）均已結案歸檔於 [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md)。

### 3.1 預留擴充接口狀態（對應 [HANDOFF.md](HANDOFF.md) `[HOOK-01..06]`）
- [x] **`[HOOK-01]` 自訂應用程式色彩（已實作）**：已對接**資訊卡編輯鈕**（`UI-17`）長按接口 `onLongClickRenameChecklist`，實作為 **`UI-47d` 自訂應用程式色彩彈窗**（雙角色色盤推導、即時迷你預覽、桌面小工具與備份同步）。
- [ ] **`[HOOK-02]` 項目左滑置底專屬物理過渡動畫**：實作 `ItemMoveToBottomTransition.kt` 之 `DragSwipeBottomTransitionSpec` 專屬滑出與落底物理過渡。
- [ ] **`[HOOK-03]` 進階分類與優先級篩選**：啟用 `CheckItemEntity` 之 `category`、`priority`、`quantity`、`note` 欄位與 `ChecklistFilterState` 複合篩選列。
- [ ] **`[HOOK-04]` 清點歷程統計檢視**：基於 `item_status_logs` 呈現清點頻率、耗時趨勢與歷史異動分析報表。
- [ ] **`[HOOK-05]` 專屬物理動效膠囊日曆**：替換 `CapsuleDatePickerOverlay.kt` 內嵌之 Material 3 `DatePicker` 為自訂物理滾動日曆元件。
- [ ] **`[HOOK-06]` 操作音效自訂音訊資源替換**：依 [docs/SOUND_EFFECTS_GUIDE.md](docs/SOUND_EFFECTS_GUIDE.md) 填入 `res/raw` 資源 ID 即可覆蓋任一內建合成音色。
