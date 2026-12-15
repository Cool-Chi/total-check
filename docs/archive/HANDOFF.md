# TotalCheck — AI 專案交接地圖與程式碼符號索引 (`HANDOFF.md`)

> **用途**：本文件為 **TotalCheck** 跨對話快速定位索引，讓 AI Agent 在 1 次讀取內掌握專案現況、UI 階層樹、70 支正式 `.kt` 原始檔符號職責、8 條踩坑不變量（`[INV-01..08]`）與擴充掛鉤（`[HOOK-01..06]`）。

---

## 1. 專案快照 (`[PROJECT-SNAPSHOT]`)

| 屬性 | 現行設定 / 狀態 |
| :--- | :--- |
| **App 名稱 / Package** | TotalCheck（繁中顯示：**隨身清點板**） / `com.example.totalcheck`（**嚴禁變更**） |
| **現行版本** | `versionCode = 29`、`versionName = "0.33.0"`（Git Tag: `v0.33.0`） |
| **SDK / 建置工具鏈** | `minSdk = 26`、`targetSdk = 36`、`compileSdk = 36`、JVM 17、Kotlin + Jetpack Compose (Material 3)、Release R8 + ShrinkResources 啟用 |
| **純離線權限宣告** | 7 項純離線權限：`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`、`VIBRATE`、`RECORD_AUDIO`（搭配離線語音服務 `<queries>`；**嚴禁 `INTERNET`**） |
| **持久化架構** | Room `AppDatabase` `version = 5`（含 `MIGRATION_1_2`～`4_5`）+ Preferences DataStore (`user_preferences`) + 語系同步快取 (`SharedPreferences`) |
| **正式 UI 元件數** | **54 項現役正式元件**（`UI-01`～`UI-50` 扣除已退役 `UI-47`，含子號 `UI-22b/c`、`UI-47b/c/d` 與透明延後浮層 `UI-50`，完整定義於 [docs/COMPONENTS.md](docs/COMPONENTS.md)） |
| **可複用動效與感官引擎** | **18 項**動效技能（`#1`～`#18`，索引於 [docs/skills/README.md](docs/skills/README.md)）＋單一最佳化短促段落感觸覺引擎（`TactileHaptics`，View 系統手勢直通＋主動煞車回退）＋純離線低延遲操作音效系統（`TactileSounds` / `SoundEffectCatalog`，指南見 [docs/SOUND_EFFECTS_GUIDE.md](docs/SOUND_EFFECTS_GUIDE.md)） |
| **多語系資源狀態** | `values`、`values-zh`、`values-b+zh+Hant` 三語系各 **422 項 `<string>` 鍵值**（另含 3 組種子 `<string-array>`）100% 對齊，全台灣繁體中文慣用語 |
| **審查歸檔狀態** | [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md) 之 19 項審查（`BUG-01..06`、`PERF-01..05`、`DUP-01..04`、`CLEAN-01..04`）已**全數結案歸檔** |

---

## 2. UI 正式命名階層樹 (`[UI-TREE]`)

> **強制規範 (`[RULE-09]`)**：溝通、規劃與註解一律使用下列括號前之**粗體正式名稱**（對應 [docs/COMPONENTS.md](docs/COMPONENTS.md)）。

```text
[UI-01] 主畫面根容器 (TotalCheckScreen) ── 冷啟動： [UI-02] 啟動骨架屏 (TotalCheckSkeletonShimmer)
├── [UI-03] 頂部標題列 (TopAppHeaderBar, 高 56.dp)
│   ├── [UI-04] 頂欄品牌標題 ("隨身清點板")
│   ├── [UI-05] 頂欄設定鈕 (⚙, 40.dp) ── 點擊旋轉 0°⇄+120° 並錨定展開 → [UI-47c] 全域設定面板；通知／精準鬧鐘／電池優化任一異常時於右上顯示動態警示點 (global_settings_attention_dot)
│   └── [UI-06] 頂欄主題鈕 (40.dp) ── 短按圓形波紋切亮/暗主題、長按切 Material You 動態取色
├── [UI-07] 清單頁籤列 (ExpandingChecklistTabBar, 右側 32.dp DstIn 漸層遮罩)
│   ├── [UI-08] 清單頁籤 (ExpandingChecklistTag) ── 點擊觸發 TabSwitch 震動與音效、雙擊展開 → [UI-09] 頁籤改名輸入框 (InlineEditingChecklistTag)
│   └── [UI-10] 頁籤新增鈕 (+, 固定最右側 40.dp) ── 點擊開啟 → [UI-39] 新增清單彈窗
├── [UI-11] 清單資訊卡 (CapsuleProgressModule) ── 長按 80ms+420ms 漸進蓄力震動＋藍框 → 單軸彈簧 1x⇄2x(+16.dp) 展開 ↓
│   ├── 一般模式：[UI-12] 資訊卡進度摘要 / [UI-13] 資訊卡進度條 / [UI-14] 資訊卡重置鈕 (88×40dp ⇄ 30×30dp 關閉鈕 ✕)
│   │            [UI-15] 資訊卡篩選鈕 (短按只看未帶、長按開 [UI-46] 標籤篩選彈窗)
│   │            [UI-16] 資訊卡提醒鈕 / [UI-17] 資訊卡編輯鈕 (短按開 [UI-40] 清單改名彈窗、長按 350ms 開 [UI-47d] 自訂應用程式色彩彈窗) / [UI-18] 資訊卡刪除鈕 (開 [UI-41])
│   └── [UI-19] 資訊卡設定面板 (InfoCardSettingsPanelContent, 1:1 向下推移項目堆疊列表, Center-focus Scaling 4 卡無限輪播)
│       ├── [UI-20] 設定面板頂部標題列 (LiquidSettingsPageIndicator: 22.dp 三層零重組液態圖示⇄圓點指示條，第 4 格為 TextFields 圖示，與 ✕ 同軸齊平)
│       ├── [UI-21] 設定面板標籤管理區 (Card 0: 清單空心標籤 + 6 格 LiquidFixedTagIconRow + MoreTagIconsPopup + 點擊既有標籤晶片帶入原地再編輯名稱/圖示)
│       ├── [UI-22] 設定面板封存區 (Card 1: LazyColumn 封存項目還原／永久刪除)
│       ├── [UI-22b] 設定面板匯入匯出區 (Card 2: 剪貼簿智慧匯入 / 複製文字 / 複製 JSON / 存 JSON 檔)
│       └── [UI-22c] 設定面板設定區 (Card 3「顯示文字」: 3 組語意範本清點／待辦／採買 + 三區即時迷你元件對照表單)
├── [UI-23] 項目堆疊列表 (BidirectionalStackedCardList, 自訂零重組 Layout + 頂底 3 層堆疊 + 行內編輯單次鎖定置中與首尾補齊 + 背景項目 0.92f/0.25f 淡化 + 手風琴過捲動)
│   ├── [UI-24] 項目卡片 (CapsuleCheckItemRow) ── 勾選觸發全完成雙連震＋和弦琶音；提醒出現／消失採彈簧展開與 animateContentSize 平滑過渡；長按 120ms 外框順時針填滿：[UI-33] 項目長按刪除環
│   │   ├── [UI-25] 項目狀態指示條 (啟用自動復原時與卡片外框同步轉為 primary 藍色)
│   │   ├── [UI-26] 項目名稱
│   │   ├── [UI-27] 項目提醒時間 (位於狀態窗左側，純視覺顯示不攔截點擊；onSurfaceVariant 中性色；指定日期與週期提醒採置中雙行垂直排列，週期略過一次時上行緊接「略過」前綴如「略過每日」並整體淡化至 0.68f)
│   │   ├── [UI-28] 項目狀態窗・提醒面 ⇄ (左右滑動 3D rotationY 翻轉) ⇄ [UI-29] 項目狀態窗・標籤面 (短按開 [UI-45]、長按快切)
│   │   ├── [UI-30] 項目編輯鈕 (鉛筆) ── 點擊鎖定置中聚焦並切換右側為 → [UI-32] 項目編輯工具列 [封存][遷移][✓][✗]（點擊背景空白自動儲存平滑復歸）
│   │   └── [UI-31] 項目拖曳手把 (上下懸浮拖曳排序與微滴答換位／落位回饋 / 左滑 > 56.dp 移至清單底部)
│   └── [UI-34] 項目拖曳佔位槽 (DashedCapsuleEmptySlot)
├── [UI-35] 底部快速輸入列 (QuickInputBar, 隨 IME 升降 + 一鍵貼上 + 純離線語音輸入點擊/長按雙互動與系統彈窗切換 + 方向性 320ms 提示文字滑動轉場 + 未聚焦雙重防線長按編輯提示文字)
├── [UI-36] 底部提示條 (TotalCheckSnackbarHost)
├── [UI-47c] 全域設定面板 (GlobalSettingsModalOverlay, top = 62.dp 露出頂欄設定鈕：語言切換 / 觸覺回饋總開關＋3 分組開關 / 操作音效總開關＋3 分組開關 / 通知與精準鬧鐘可靠度健檢卡 / 離線語音輸入管理與 Android 13+ 模型診斷下載卡 / 全域實心標籤原地再編輯 / 全量 JSON 備份還原)
└── [UI-37] 彈窗遮罩宿主 (ScopedModalHost, 記憶鍵盤高度首幀零跳動) ── 內含 [UI-38] 彈窗液態分頁列 (LiquidTabBar)
    ├── [UI-39] 新增清單彈窗 / [UI-40] 清單改名彈窗 / [UI-41] 清單刪除彈窗
    ├── [UI-42] 提醒排程彈窗 (頂部整合行內可靠度警示條 ReminderReliabilityInlineBanner + [UI-43] 3D 時間滾輪 + [UI-44] 時間快捷與週期列：提醒維持 +15m/+1h/+4h/現在、自動復原提供 00:00/06:00/12:00/18:00 四定點)
    └── [UI-45] 項目標籤彈窗 / [UI-46] 標籤篩選彈窗 / [UI-47b] 項目遷移彈窗 / [UI-47d] 自訂應用程式色彩彈窗 (迷你主畫面預覽＋亮暗預覽切換＋主強調色/待備色雙自訂＋預設色票＋2D SV 色盤＋色相滑桿＋Hex 輸入)

獨立透明延後浮層 Activity (Notification Direct Action → PendingIntent.getActivity)
└── [UI-50] 通知延後刻度浮層 (SnoozeOverlayActivity / SnoozeOverlayContent — 隔離任務棧、不拉起 MainActivity、不留存多工紀錄；底部 24.dp 膠囊卡＋8 段非線性等距刻度 5/10/15/20/30/40/50/60 分滑桿，放手即排程並清除原通知，垂直滑出 >64.dp 取消並保留原通知)

桌面小工具 (Native RemoteViews / DirectWidgetRenderer)
├── [UI-48] 網格桌面小工具 (2x2+, TotalCheckWidgetReceiver — 同步單清單顯示文字與自訂雙角色色盤、1 欄狀態短標、自動復原主色框＋主色圓點、右側固定提醒/標籤微符號區)
└── [UI-49] 計數條桌面小工具 (2x1~4x1, TotalCheckCounterWidgetReceiver — 同步單清單全完成／尚缺前綴文案與自訂雙角色色盤)
```

---

## 3. 程式碼檔案與符號索引表 (`[CODE-INDEX]` — 共 70 支正式 `.kt` 檔 + 1 支測試檔)

> **模組拆分註記**：原超大檔案 `CapsuleComponents.kt` 已完全移除並拆分為 `CapsuleProgressModule.kt`、`CapsuleCheckItemRow.kt`、`CapsuleCheckItemSubComponents.kt`；`v0.29.0`～`v0.33.0` 陸續新增離線語音三模組（`OfflineSpeechController`、`OfflineSpeechDiagnostics`、`OfflineSpeechSettingsCard`）、操作音效雙模組（`SoundEffectCatalog`、`TactileSounds`）與透明單手延後浮層（`SnoozeOverlayActivity`）。

### 3.1 入口與 UI 層 (`com.example.totalcheck` & `ui/` — 共 42 支)

| 檔案路徑 (`app/src/main/kotlin/com/example/totalcheck/...`) | 行數 | 核心類別 / Composable | 對應 UI / 技能 | 職責摘要 |
| :--- | :---: | :--- | :---: | :--- |
| `MainActivity.kt` | 128 | `MainActivity` | `UI-01` | 首幀 `ThemeConfig?`（含 `customPrimaryArgb`/`customTertiaryArgb`）防閃爍、`AppLanguage` Context 包裹、全域單例 `ProvideTactileSounds` + `ProvideTactileHaptics`（綁定根視圖直通系統手勢通道）注入、`enableEdgeToEdge`、`RadialThemeTransitionContainer`、Widget／通知／鬧鐘 Intent 導頁 |
| `ui/main/MainViewModel.kt` | 1620+ | `MainViewModel`, `DeletedTagSnapshot`, `ClipboardImportOutcome`, `AppBackupImportOutcome` | 全域狀態 | 組合 Room + DataStore `StateFlow`、樂觀更新覆蓋層、Undo 快照、雙層標籤池新增／原地編輯／刪除、自訂雙角色主題色、觸覺與操作音效分組設定、離線語音偏好、單清單／全量備份匯出入與桌面小工具即時刷新 |
| `ui/main/TotalCheckScreen.kt` | 1650+ | `TotalCheckScreen` | `UI-01` | 主畫面根容器、頂層狀態訂閱、IME 1:1 進度卡收合校準（含行內編輯焦點模式凍結與單次鎖定協調）、頁籤與水平清單 Pager（含橫滑換頁回饋）路由、離線語音診斷控制器與可靠度狀態監聽、`UI-47d` 色彩彈窗與 `UI-47c` 全域設定面板協調 |
| `ui/main/ChecklistPageContent.kt` | 1512 | `ChecklistPageContent`, `TabScrollJobHolder`, `VisibleListTopTracker`, `ChecklistPageViewModelHolder`, `ResetWaveState`, `ConsecutiveDeleteTracker` | `UI-01, 23` | 單一清單頁內容：清單資訊卡與項目堆疊列表 `Layout` 協調、行內編輯單次鎖定置中（優先讀取 Android 11+ `WindowInsets.imeAnimationTarget` 消除「上、下、上」跳動、首尾位移補齊、非編輯項 `0.92f`/`0.25f` 淡化、點擊背景自動儲存復歸）、全完成連震與和弦偵測、磁吸懸浮拖曳排序與連刪加速計時器 |
| `ui/main/TotalCheckSnackbarHost.kt` | 308 | `TotalCheckSnackbarHost`, `TotalCheckFeedbackCoordinator`, `rememberTotalCheckFeedbackCoordinator` | `UI-36` | 底部提示條視覺宿主（隨軟鍵盤與底部快速輸入列動態平移）與主畫面／全域設定面板統一短提示與「復原」回饋協調器 |
| `ui/main/TopAppHeaderBar.kt` | 194 | `TopAppHeaderBar` | `UI-03..06` | 頂部標題列、頂欄品牌標題、頂欄設定鈕（`0° ⇄ +120°` 旋轉錨點＋權限異常警示點 `global_settings_attention_dot`）與頂欄主題鈕 |
| `ui/main/QuickInputBar.kt` | 1345 | `QuickInputBarHost`, `QuickInputBar`, `QuickInputVoiceButton`, `ClipboardHelper` | `UI-35` | 底部快速輸入列（隨 IME 升降、一鍵貼上、方向性 `160ms+160ms` 提示文字滑動轉場、未聚焦雙重防線長按編輯提示文字），整合右側 `48.dp` 離線語音／送出形變鈕（短按自動停頓／長按 `≥300ms` 放開即停、RMS 零重組聲波光環、系統語音彈窗回退與 `RECORD_AUDIO` 動態權限請求） |
| `ui/main/OfflineSpeechController.kt` | 800 | `OfflineSpeechChecker`, `OfflineSpeechSession`, `OfflineSpeechAvailability`, `DiscoveredSpeechService`, `OfflineSpeechPhase`, `OfflineSpeechError`, `rememberOfflineSpeechAvailability` | `UI-35, 47c` | 純離線語音辨識引擎掃描（`queryIntentServices` 優先排序 `com.google.android.tts` → `com.google.android.as`）、顯式 `ComponentName` 綁定、多引擎級聯重試、已安裝語系自動對齊、即時草稿串流與 RMS 振幅追蹤（零 `INTERNET` 權限） |
| `ui/main/OfflineSpeechDiagnostics.kt` | 680 | `OfflineSpeechDiagnosticsController`, `EngineSupportSnapshot`, `SpeechModelDownloadState`, `SpeechDiagnosticError`, `resolveMatchingInstalledLanguage`, `rememberOfflineSpeechDiagnosticsController` | `UI-35, 47c` | Android 13+（API 33/34+）`checkRecognitionSupport` 離線語系模型檢測、BCP-47 語系智慧對齊（`zh-TW`/`cmn-Hant-TW`/`zh-CN`/`en-US`）、`triggerModelDownload` 系統委派下載（含 API 34 進度回報與 API 33 降級）與最近一次錯誤碼診斷 |
| `ui/main/OfflineSpeechSettingsCard.kt` | 838 | `OfflineSpeechSettingsCard`, `OfflineSpeechDiagnosticsPanel`, `SpeechEngineOptionRow` | `UI-47c` | 全域設定面板「離線語音輸入」管理與診斷卡片（嚴守 `[INV-04]` 無右上副標）：原地即時／系統彈窗切換、偵測引擎列表手動指定、已安裝離線語系與重新檢測、繁中／簡中／英文系統模型一鍵下載、最近一次錯誤碼提示與系統語音設定頁捷徑 |
| `ui/main/SnoozeOverlayActivity.kt` | 632 | `SnoozeOverlayActivity`, `SnoozeOverlayContent`, `SnoozeScaleLabelsRow`, `SNOOZE_STOPS` | `UI-50` | 獨立透明單手延後浮層 Activity（隔離任務棧、不拉起主畫面、不留存多工紀錄）：讀取主題／語言／觸覺／音效偏好，呈現底部 `24.dp` 浮動膠囊卡與 8 段非線性刻度（`5, 10, 15, 20, 30, 40, 50, 60` 分）零重組滑桿，放手即吸附排程並清除原通知，垂直滑出 `>64.dp`／遮罩／返回鍵取消並保留原通知 |
| `ui/main/LiquidFixedTagIconRow.kt` | 1066 | `TagPoolEditorSection`, `LiquidFixedTagIconRow`, `MoreTagIconsPopup`, `smoothstep` | `UI-21, 47c` | 共用標籤池編輯區塊（緊湊／標準雙模式、點擊既有晶片帶入原地再編輯名稱與圖示、重名錯誤防呆與取消編輯鈕）、固定 6 格非滑動液態圖示列＋「⋯」氣泡浮窗與共用 `smoothstep` |
| `ui/main/CapsuleProgressModule.kt` | 1027 | `CapsuleProgressModule`, `SettingsPanelPhase` | `UI-11..18`, `SKILL-11, 16` | 清單資訊卡：8 階蓄力震動＋藍框微沉、單軸 `smoothstep` 1x⇄2x 展收推移、進度條回彈、重置鈕⇄關閉鈕形變、長按**資訊卡編輯鈕**（`350ms`）開啟 `UI-47d` 色彩彈窗 |
| `ui/main/CapsuleCheckItemRow.kt` | 1045 | `CapsuleCheckItemRow` | `UI-24..26, 30..31, 33`, `SKILL-12, 16` | 項目卡片主容器：原地勾選／自動復原藍框、提醒出現／消失彈簧展開（`expandHorizontally`/`shrinkHorizontally`）與 `animateContentSize` 換行高度平滑過渡、行內編輯焦點抬升陰影（`10.dp`）、長按外框順時針刪除環、拖曳手把與壓縮堆疊互動 |
| `ui/main/CapsuleCheckItemSubComponents.kt` | 877 | `DashedCapsuleEmptySlot`, `CapsuleItemEditActionToolbar`, `CapsuleItemReminderTimeBadge`, `CapsuleItemStatusFlipWindow`, `buildClockwisePerimeterPath` | `UI-27..29, 32..34`, `SKILL-12` | 項目卡片子元件：拖曳佔位槽、編輯工具列、提醒時間標記（純視覺資訊顯示不攔截點擊；指定日期與週期統一雙行居中垂直排列，週期略過一次時上行緊接「略過」前綴無空白符號並整體淡化至 `0.68f`）、狀態窗 3D 翻轉與刪除環路徑建構 |
| `ui/main/InfoCardSettingsPanel.kt` | 1914 | `InfoCardSettingsPanelContent`, `LiquidSettingsPageIndicator`, `TagScopeSettingsCard`, `ArchivedItemsSettingsCard`, `ImportExportSettingsCard`, `ChecklistGeneralSettingsCard` | `UI-19..22c`, `SKILL-17, 18` | 資訊卡設定面板：三層液態圖示⇄圓點指示條、4 卡片無限循環 Center-focus Scaling 輪播、清單空心標籤原地再編輯、`LazyColumn` 封存清單與「顯示文字」三區即時迷你元件表單 |
| `ui/main/GlobalSettingsModal.kt` | 1710+ | `GlobalSettingsModalOverlay`, `AppLanguageSettingsCard`, `HapticSettingsCard`, `SoundSettingsCard`, `GlobalTagsSettingsCard`, `AppBackupSettingsCard` | `UI-47c` | 全域設定面板（`top = 62.dp`）：語言切換、觸覺回饋（總開關＋3 分組開關即時試震，統一單一最佳標準波形組）、操作音效（總開關＋3 分組開關即時試聽，完全跟隨系統音量並自動靜音）、通知可靠度健檢卡、離線語音設定卡、全域實心標籤原地再編輯、全量 JSON 備份還原 |
| `ui/main/ThemeColorPickerModal.kt` | 1246 | `CustomizeThemeColorsModalBody`, `MiniAppColorPreviewWindow`, `PresetSwatchRow`, `HsvSaturationValuePad`, `HueSpectrumSlider`, `HexColorInputRow` | `UI-47d` | 自訂應用程式色彩彈窗：迷你主畫面即時預覽（支援亮／暗預覽切換）、動態取色自動停用提示、主強調色／待備色角色 `LiquidTabBar`、8 組預設色票、二維飽和明度方塊、色相滑桿（刻度觸覺與輕微滴答聲）、Hex 輸入／貼上、重置預設與套用按鈕 |
| `ui/main/ReminderReliabilityComponents.kt` | 424 | `rememberReminderReliabilityStatus`, `NotificationReliabilitySettingsCard`, `ReminderReliabilityInlineBanner` | `UI-05, 42, 47c` | 離線通知可靠度 UI 模組：`ON_RESUME` 自動重新檢查三項權限（通知、精準鬧鐘、忽略電池優化）與 Xiaomi/HyperOS 背景提示，提供全域設定健檢卡片與提醒彈窗行內警示條 |
| `ui/main/ScopedModalOverlay.kt` | 860+ | `ScopedModalHost`, `ChecklistModalContent`, `ModalPanelContainer`, `ModalActionRow` | `UI-37`, `SKILL-05, 15` | 局部模態彈窗宿主：跨會話記憶軟鍵盤高度首幀零跳動定錨、凍結背景 IME、彈窗開合音效、共用彈窗面板容器與 8 類業務彈窗路由（含 `CustomizeThemeColors`） |
| `ui/main/CreateChecklistModalContent.kt` | 634+ | `CreateChecklistModalContent`, `PreviewDraftCapsuleRow`, `LoadedDocument` | `UI-39` | 新增清單彈窗：手動建立與剪貼簿／檔案（`DocumentUriReader`）智慧解析匯入與預覽草稿編修 |
| `ui/main/ChecklistActionModals.kt` | 466+ | `RenameChecklistModalContent`, `DeleteChecklistConfirmContent`, `MigrateItemModalContent` | `UI-40, 41, 47b` | 清單與項目操作彈窗：清單改名、清單刪除二次確認與項目跨清單遷移選擇器 |
| `ui/main/TagModalsContent.kt` | 419 | `ItemTagPickerModalContent`, `SelectFilterTagModalContent` | `UI-45, 46` | 標籤相關彈窗：項目標籤合併選取器（上限 2 個，區分實心全域／空心清單）與單一標籤篩選選取器 |
| `ui/main/ReminderModalContent.kt` | 472 | `ConfigureReminderModalContent` | `UI-42` | 提醒排程彈窗外殼：整合頂部 `ReminderReliabilityInlineBanner` 行內權限警示條、`ReminderConfigBody`、Android 13+ 通知權限申請與排程儲存／刪除回呼 |
| `ui/main/ExpandingChecklistTabBar.kt` | 1921+ | `ExpandingChecklistTabBar`, `ExpandingChecklistTag`, `InlineEditingChecklistTag`, `DistantTabTransition` | `UI-07..10`, `SKILL-02, 09` | 頂部清單頁籤列：選中放大 `1.08f` 推擠鄰項、遠距預熱過渡、長按懸浮拖曳排序、雙擊原地改名、右側 `32.dp` `DstIn` 漸層淡化 |
| `ui/main/StackedCardScrollLayout.kt` | 1850+ | `BidirectionalStackedCardList`, `StackedCardListState`, `StackedCardSlotState` | `UI-23`, `SKILL-07, 08, 13, 14` | 自訂零重組堆疊列表：頂底 3 層立體堆疊、行內編輯焦點單次鎖定置中與首尾虛擬補齊、非編輯項縮小淡化、鎖定捲動與點擊空白退場、手風琴過捲動、進度卡高度 1:1 推移、鄰項波紋擴散、磁吸拖曳重排 |
| `ui/main/ReminderConfigContent.kt` | 1676 | `ReminderConfigBody`, `TactileDrumWheel`, `SmartFourSlotTimeInput` | `UI-42..44` | 提醒／自動復原雙分頁設定、3D 圓柱時間滾輪（快滑門檻 `950 dp/s`，每格觸覺＋微滴答）、4 格智慧數字直輸；提醒模式提供 `+15分/+1時/+4時/現在`、自動復原模式提供 `00:00/06:00/12:00/18:00` 四定點快捷鍵與 4 格週期／日期選擇 |
| `ui/main/CapsuleDatePickerOverlay.kt` | 298+ | `CapsuleDatePickerOverlay`, `CapsuleDatePickerBody` | `UI-42, 44`, `[HOOK-05]` | 專案風格局部模態膠囊日曆彈窗（內嵌未來日期 Material 3 `DatePicker`、UTC 無時區誤差轉換與自訂日曆替換掛鉤 `[HOOK-05]`） |
| `ui/main/SlideOutCancelModifier.kt` | 867 | `Modifier.slideOutCancelClickable`, `Modifier.expandingTabSlideOutCancel`, `TactileButton`, `TactileTextButton`, `TactileIconButton`, `TactileFilterChip` | `SKILL-04` | 全域觸控回饋修飾符：按壓 `0.94f` 下沉、`44.dp` 滑出衰減取消、統一 `TactileClickFeedback`（含 `TabSwitch`）全互動震動與音效派發及鍵盤無障礙焦點外框 |
| `ui/main/SkeletonShimmer.kt` | 696 | `TotalCheckSkeletonShimmer` | `UI-02`, `SKILL-06` | `withFrameNanos` 單時鐘微光掃描啟動骨架屏（最短顯示 `700ms`） |
| `ui/main/LiquidTabBar.kt` | 400+ | `LiquidTabBar` | `UI-38`, `SKILL-01` | 非對稱雙彈簧液態分段指示器（雙層文字 `clipPath` 反色，點擊觸發 `TabSwitch` 震動與音效） |
| `ui/main/TagCatalog.kt` | 342 | `TagCatalog`, `TagDefinition`, `TagScope`, `TagIconOption` | `UI-21, 29, 45..47c` | 12 組實心（全域）／空心（清單）圖示對照、`#list:` Token 編解碼、預設「重要」五角星與 JSON 序列化 |
| `ui/main/TactileHaptics.kt` | 903 | `TactileHaptics`, `TactileClickFeedback`, `HapticPreviewGroup`, `LocalHapticSettings`, `LocalTactileHaptics`, `ProvideTactileHaptics`, `rememberTactileHaptics` | `SKILL-07, 16` | 單一最佳化短促段落感混合觸覺引擎：透過 `WeakReference<View>` 直通 OEM 系統手勢主動煞車通道（`FLAG_IGNORE_VIEW_SETTING`）、三順位零拖尾回退（API 30+ 硬體原語 → API 29+ 預定義主動煞車波形 → 4–8ms 尖峰脈衝）、`48–65ms` 煞車靜音間隔、`60ms` 搶佔防重疊，並解耦橋接 `TactileSounds` |
| `ui/main/TactileSounds.kt` | 329 | `TactileSounds`, `SoundPreviewGroup`, `LocalSoundSettings`, `LocalTactileSounds`, `ProvideTactileSounds`, `rememberTactileSounds` | `[HOOK-06]` | 純離線低延遲 `SoundPool`（`USAGE_ASSISTANCE_SONIFICATION`）操作音效播放引擎：預設開啟、完全跟隨系統音量、自動尊重系統靜音／震動模式、背景快取預載與毫秒級防抖節流 |
| `ui/main/SoundEffectCatalog.kt` | 739 | `SoundEffectCatalog`, `SoundEffectGroup`, `SoundEffectId`, `SoundEffectSpec`, `SynthRecipe`, `SynthToneSegment` | `[HOOK-06]` | 集中式 16 語意溫潤清脆音效目錄與純 Kotlin 44.1 kHz PCM WAV 合成器（零外部音訊檔）；每項預留 `@RawRes rawResId` 零侵入式替換接口（詳見 `docs/SOUND_EFFECTS_GUIDE.md`） |
| `ui/main/ItemMoveToBottomTransition.kt` | 145 | `DragSwipeBottomTransitionSpec`, `ItemMoveToBottomState` | `UI-31`, `[HOOK-02]` | 項目拖曳手把左滑 `> 56.dp` 置底之物理過渡動畫狀態機接口 |
| `ui/main/ChecklistFilterState.kt` | 64 | `ChecklistFilterState` | `UI-15, 46`, `[HOOK-03]` | 項目篩選模型（`showUncheckedOnly`、`selectedTags`、`selectedTagChecklistId` 及預留 `selectedCategories`） |
| `ui/theme/RadialThemeTransitionContainer.kt` | 482 | `RadialThemeTransitionContainer`, `rememberReducedMotion` | `UI-06`, `SKILL-03` | `0.6f` 降採樣離屏快照 + 多波次 `clipPath` 圓形擴散主題／動態取色轉場容器 |
| `ui/theme/ThemeColorDerivation.kt` | 240 | `ThemeColorDerivation`, `DerivedAccentTokens`, `ThemeColorPreset` | `UI-47d`, 三軌色彩 | 雙角色自訂色盤推導引擎：保留 OLED Dark／Warm Daylight 表面基底，依 Primary 與 Tertiary（同步映射至 secondary／tertiary）自動計算符合 WCAG ≥ 4.2 對比度之亮暗色票，並提供各 8 組預設色票 |
| `ui/theme/Theme.kt` / `Color.kt` / `Type.kt` | 200+ | `TotalCheckTheme`, `LocalReducedMotion`, `LocalThemeTransitioning` | 三軌色彩 | 統整動態取色（Dynamic）／自訂雙角色推導（`ThemeColorDerivation`）／精選預設（Curated）三軌色彩引擎與字體階層 |

### 3.2 資料、排程與桌面小工具層 (`data/` — 共 28 支)

| 檔案路徑 (`app/src/main/kotlin/com/example/totalcheck/data/...`) | 行數 | 核心類別 / 物件 | 職責摘要 |
| :--- | :---: | :--- | :--- |
| `local/AppDatabase.kt` | 153 | `AppDatabase` | Room `version = 5` Double-Checked Locking Singleton 與 `MIGRATION_1_2`、`2_3`、`3_4`、`4_5` |
| `local/ChecklistEntity.kt` / `CheckItemEntity.kt` / `ReminderEntity.kt` / `ItemStatusLogEntity.kt` | 147 | 4 張 Room Entity | `checklists`、`check_items`（含 `isArchived`, `tags`, 時間戳）、`reminders`（`REMINDER` / `AUTO_RESTORE` / `targetDateEpochDay`）、`item_status_logs` |
| `local/ChecklistDao.kt` / `ReminderDao.kt` / `ItemStatusLogDao.kt` | 291 | 3 組 Room DAO | 維持 `ORDER BY sortOrder ASC, id DESC` 原位排序之 SQL 查詢與批次更新 |
| `repository/ChecklistRepository.kt` | 1054+ | `ChecklistRepository` | 封裝 Room Transaction 讀寫、狀態異動紀錄、標籤跨項改名同步、項目跨清單遷移、鬧鐘連動、單清單／全量備份匯入與 `WidgetSyncManager` 觸發 |
| `preferences/UserPreferencesRepository.kt` | 788 | `UserPreferencesRepository`, `ThemeConfig`, `HapticSettings`, `SoundSettings`, `VoiceInputMode`, `VoiceInputSettings`, `WidgetPreferences` | DataStore 讀寫：主題與雙自訂色（`custom_primary_argb`/`custom_tertiary_argb`，存色自動關動態取色）、語言、觸覺回饋 4 項分組鍵值（已移除 `haptics_intensity`）、操作音效 4 項分組鍵值、離線語音輸入模式與偏好引擎、全域／清單標籤池（含原地更新）、清單顯示設定、按 `appWidgetId` 隔離之小工具狀態 |
| `preferences/ChecklistDisplayConfig.kt` | 129 | `ChecklistDisplayConfig` | 單清單自訂狀態文案（待備／已備／尚缺前綴／全完成）、快速輸入提示與 JSON 映射 |
| `preferences/AppLanguage.kt` | 92 | `AppLanguage`, `AppLanguageManager` | `SYSTEM` / `ZH_HANT` / `EN` 語系枚舉、SharedPreferences 同步快取與 `wrapContext` |
| `parser/ChecklistTextParser.kt` | 430 | `ChecklistTextParser` | 單行分隔／多行 Markdown／表格／CSV／TSV／JSON 高容錯雙模式清單文字解析器 |
| `parser/ChecklistTransferCodec.kt` | 413 | `ChecklistTransferCodec` | `totalcheck.checklist.v1` 單清單完整 JSON 與 Markdown 文字匯出入編解碼器 |
| `parser/AppBackupCodec.kt` | 351 | `AppBackupCodec` | `totalcheck.app_backup.v1` (`schemaVersion = 1`) 全量備份編解碼器：涵蓋主題（含 `customPrimaryHex`/`customTertiaryHex`）、語言、觸覺與操作音效分組（匯入舊版自動忽略 `haptics.intensity` 並補齊預設 `sounds`）、雙層標籤、清單、封存與排程，全程向下相容 |
| `parser/DocumentUriReader.kt` | 84 | `DocumentUriReader`, `LoadedUriDocument` | SAF 文件安全讀取工具（強制 `2 MB` 上限防 OOM，統一解析 `OpenableColumns.DISPLAY_NAME` 與 UTF-8 內容） |
| `reminder/ReminderScheduler.kt` | 357 | `ReminderScheduler` | 分級離線排程：`KIND_REMINDER` 與延後提醒採 `setAlarmClock`（附 `totalcheck://alarm/open/{cid}` 喚醒頁免疫 Doze），`KIND_AUTO_RESTORE` 採 `setExactAndAllowWhileIdle`，權限缺漏自動降級 `setAndAllowWhileIdle` |
| `reminder/ReminderFormatter.kt` | 180+ | `ReminderFormatter` | 單次／指定日期／週期／略過一次時間推算與徽章文字格式化 |
| `reminder/ReminderReliabilityChecker.kt` | 144 | `ReminderReliabilityChecker`, `ReminderReliabilityStatus` | 即時健檢系統通知開關、API 31+ 精準鬧鐘授權與忽略電池優化狀態；識別 Xiaomi／HyperOS 裝置並提供安全跳轉系統設定（含 `ACTION_APPLICATION_DETAILS_SETTINGS` 回退） |
| `reminder/NotificationHelper.kt` | 296 | `NotificationHelper` | 通知頻道建立（套用 `AppLanguageManager.wrapContext`）、「有缺才響」檢查與滿編 3 鍵 Direct Actions：`+5 分`（`410_000` 廣播）、`調時間`（`430_000` `PendingIntent.getActivity` 直啟 `SnoozeOverlayActivity`，遵守 Android 12+ 禁令）、`✓ 已備／全備`（`420_000` 廣播） |
| `reminder/ReminderBroadcastReceiver.kt` | 186 | `ReminderBroadcastReceiver` | 以 `goAsync()` + 10 秒逾時 `PARTIAL_WAKE_LOCK` 安全處理到點提醒、`AUTO_RESTORE` 靜默復原、彈性延後廣播（`ACTION_SNOOZE_5M` + `EXTRA_SNOOZE_MINUTES` 並相容舊版 `ACTION_SNOOZE_15M`）與一鍵勾選 |
| `reminder/ReminderBootReceiver.kt` | 140 | `ReminderBootReceiver` | 以 `goAsync()` + 10 秒逾時 `PARTIAL_WAKE_LOCK` 監聽開機／更新／改時／時區／精準鬧鐘權限變更等 6 類廣播，重掛排程（保留略過一次狀態）並執行 12 小時內過期補發 |
| `widget/DirectWidgetRenderer.kt` | 1512+ | `DirectWidgetRenderer`, `WidgetDisplayTextFormatter` | 原生 `RemoteViews` 直出渲染引擎：網格 `2x2+`（1/2/3 欄 `<ListView>`、同步 `ChecklistDisplayConfig` 與自訂雙角色色盤、自動復原主色框＋圓點、右側微符號區）與計數條 `2x1~4x1` 雙槽位 `<ViewFlipper>` |
| `widget/WidgetSyncManager.kt` | 770+ | `WidgetSyncManager`, `buildWidgetReminderSummaries` | 跨進程記憶體快照、零小工具快速跳過與 `45ms` 防抖合併、`KIND_REMINDER` 與 `KIND_AUTO_RESTORE` 分離彙整、`260ms` 水波紋延遲合併與兩段式重置倒數 |
| `widget/WidgetThemePalette.kt` | 236 | `WidgetThemePalette` | 桌面小工具色彩解析器：整合動態取色、自訂雙角色色盤（呼叫 `ThemeColorDerivation.buildColorScheme`）與精選預設，映射至原生 Drawable 與文字色票 |
| `widget/TotalCheckWidgetReceiver.kt` / `TotalCheckCounterWidgetReceiver.kt` / `TotalCheckWidgetViewsService.kt` | 350 | 2 個 `AppWidgetProvider` + 1 個 `RemoteViewsService` | 桌面小工具廣播接收、快速指令分派與 API 26–30 多語系 `<ListView>` Adapter 回退 |

### 3.3 單元測試 (`app/src/test/` — 1 支)

| 檔案路徑 (`app/src/test/kotlin/com/example/totalcheck/...`) | 核心類別 | 職責摘要 |
| :--- | :--- | :--- |
| `ui/main/MainScreenViewModelTest.kt` | 單元測試套件 | 涵蓋 `ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec`、`TagCatalog`、`ChecklistFilterState` 與 `ReminderScheduler` 核心邏輯驗證 |

---

## 4. 關鍵物理與架構不變量 (`[INV-01]` ~ `[INV-08]` — 嚴禁破壞)

1. **`[INV-01]` 行內編輯單次鎖定置中與軟鍵盤 1:1 同步**：
   - **清單資訊卡**收合／展開進度直接由 `imeExtra / observedImeHeight` 1:1 逐幀驅動；但當 `openSettingsChecklistIds`（資訊卡設定面板開啟）或 `isTabInlineRenameActive`（頁籤改名中）為 `true` 時，**必須凍結資訊卡收合邏輯**，防止卡片在輸入標籤或改名時塌縮。
   - **單次目標鎖定防跳動**：進入項目行內編輯時，優先透過 Android 11+ `WindowInsets.imeAnimationTarget`（或記憶之穩定鍵盤高度）一次性鎖定扣除上下邊距與軟鍵盤後的置中目標座標（首尾項目透過虛擬位移補齊置中），其餘非編輯項目同步縮放至 `0.92f` 並淡化至 `0.25f`，且編輯期間鎖定捲動不受鍵盤高度微變重算干擾（徹底消除「上、下、上」多次跳動）；點擊淡化背景空白處自動儲存並平滑復歸。
   - **一般結束行內編輯絕不可呼叫 `beginExitAnchorLock`**（會將中間項目錯誤頂到列表頂端）；僅在編輯中點擊「封存」移除項目時才啟用鄰居錨點交接，一般結束編輯須平滑復原 `preEditScrollOffset`。
2. **`[INV-02]` 資訊卡設定面板展開 1:1 向下推移項目列表**：
   - `ChecklistPageContent` 之 `progressCardHeightState` 為 `MutableFloatState`，由**清單資訊卡**於 Layout 階段即時寫入並傳遞予**項目堆疊列表**的 `topInsetPxProvider`，在零重組 Placement 階段逐幀向下推移**項目卡片**。
3. **`[INV-03]` 資訊卡設定面板幾何隔離與 Center-focus Scaling 解耦**：
   - **設定面板頂部標題列**（`LiquidSettingsPageIndicator`，高 `22.dp`，`Y = 18..40.dp`）與右上角固定原位之關閉鈕（`30.dp`，`Y = 14..44.dp`）垂直同軸齊平；下方 `HorizontalPager` 起點固定於 `Y = 48.dp` 並搭配 `pivotY = 0.90f` 與 `+4.dp` 側卡微降，確保切頁全程與關閉鈕零重疊。
   - 視覺焦點（Draw / GraphicsLayer 階段讀取 `pagerState.layoutInfo` 容器中心距）與業務選擇（`LaunchedEffect(pagerState.settledPage)` 同步 `onActiveCardIndexChanged`、收合鍵盤與段位震動）必須保持解耦。
4. **`[INV-04]` 全域設定面板頂部留白與簡潔標題**：
   - **全域設定面板**外層定位容器固定保留 `top = 62.dp`（高於 `56.dp` **頂部標題列**），確保開啟時上方**頂欄設定鈕**完整可見；面板頂部標題列僅保留主文字與關閉鈕，且所有設定分組卡片（含觸覺、音效、可靠度、離線語音等）與資訊卡設定面板卡片均**不顯示**右上角 `labelSmall` 副標小字。
5. **`[INV-05]` 自訂繪製按鈕之 `slideOutCancelClickable` 修飾符順序與自訂偏好一致性**：
   - 凡使用 `.drawBehind` 或 `.background` 自訂背景之按鈕（如**資訊卡重置鈕**），**必須將 `.slideOutCancelClickable(...)` 置於 `.clip()` 與 `.drawBehind {}` 之前**，使按壓 `0.94f` 縮放 `graphicsLayer` 與暗化遮罩包覆背景層，避免按住時外圍露出一圈未縮放的 `1.0x` 淺色背景。
   - 透過 `UI-47d` 儲存自訂色彩時，必須同步將 `use_dynamic_color` 設為 `false` 並刷新桌面小工具；所有新增偏好（自訂雙色、觸覺與操作音效分組）皆須納入 `AppBackupCodec` 全量備份且保持向下相容（自動忽略舊版 `haptics.intensity` 欄位）。
6. **`[INV-06]` 雙層標籤 Token、原地再編輯與實心／空心圖示規範**：
   - **全域標籤**：純字串 Token（如 `"重要"`），跨清單共用，全介面固定使用**實心圖示（`Icons.Rounded.*`）**，於**全域設定面板**管理。
   - **清單標籤**：以 `"#list:<name>"` 編碼存入該清單專屬池，僅在所屬清單生效（切頁時自動清除跨頁清單標籤篩選），全介面固定使用**空心圖示（`Icons.Outlined.*`）**，於**設定面板標籤管理區**管理。
   - **原地再編輯**：點擊既有標籤晶片會帶入上方輸入框與 6 格圖示列進行名稱／圖示修改（含同池重名防呆）；儲存後須同步更新所有套用該標籤之項目 `tags` 欄位、最近使用快取與桌面小工具。
   - **項目標籤彈窗**與**標籤篩選彈窗**採單一合併列表（不作分組標題）；長按**項目狀態窗・標籤面**即時切換 `lastAddedTagTokenByChecklist`（無紀錄時預設全域 `"重要"`，滿 2 個時不覆蓋並以**底部提示條**提示）。
7. **`[INV-07]` 提醒鈴鐺、週期雙行垂直排版、自動復原分層與延後浮層安全閉環**：
   - **項目卡片**：啟用提醒時，**項目狀態窗・提醒面**顯示與「待備」同色（`onTertiaryContainer`）之實心鈴鐺，**項目提醒時間**置於狀態窗左側（`onSurfaceVariant` 中性色，純視覺顯示不攔截點擊）；指定日期與週期提醒皆採**居中雙行垂直排列**（上行日期或週期摘要、下行 `HH:mm`；週期單次略過時上行緊接「略過」前綴如「略過每日」，無空白與相隔符號並整體淡化至 `0.68f`）；提醒出現或消失引起換行與高度變化時，透過彈簧水平展開／收合與 `animateContentSize` 平滑過渡。啟用「自動復原」時，僅將**項目卡片**外框與**項目狀態指示條**轉為 `primary` 藍色，不疊加額外徽章。
   - **清單資訊卡**：清單級提醒啟用時**資訊卡提醒鈕**藍色高亮；無清單提醒但有未封存單品提醒時，維持中性底色並轉為實心鈴鐺。
   - **通知延後安全閉環**：`SnoozeOverlayActivity`（`UI-50`）須透過 `PendingIntent.getActivity` 啟動（遵守 Android 12+ Notification Trampoline 禁令）且完全隔離任務棧不拉起 `MainActivity`；唯有 `ReminderScheduler.scheduleSnooze(...)` 成功完成後才清除原通知，點擊遮罩、按返回鍵或垂直滑出 `>64.dp` 取消時絕不可清除原通知。
   - **網格桌面小工具**：`AUTO_RESTORE` 與 `REMINDER` 嚴格分離（自動復原不點亮頂部提醒鈴鐺徽章），啟用自動復原之項目方塊呈現 `primary` 主色細邊框並於未勾選時將左側圓點轉為主色，提醒鈴鐺與標籤微符號（實心全域／空心清單）固定於右側微符號區不被長名稱遮蔽。
8. **`[INV-08]` 三語系同步與含 `+` 路徑處理**：
   - 修改任何字串時須同步更新 `values/strings.xml`、`values-zh/strings.xml` 與 `values-b+zh+Hant/strings.xml`（現行各 **422 項 `<string>`**）；若工具不支援 `values-b+zh+Hant` 的 `+` 號路徑，請透過 PowerShell `Copy-Item` 由 `values-zh/strings.xml` 複製同步。

---

## 5. 擴充接口狀態 (`[HOOK-01]` ~ `[HOOK-06]`)

| 掛鉤編號 | 狀態 | 預埋／實作位置 | 用途說明 |
| :--- | :---: | :--- | :--- |
| `HOOK-01` | **已實作** | `CapsuleProgressModule.kt` (`onLongClickRenameChecklist`) → `ThemeColorPickerModal.kt` (`UI-47d`) | 長按**資訊卡編輯鈕**（`350ms`）開啟 **`UI-47d` 自訂應用程式色彩彈窗**，提供主強調色／待備色雙自訂、即時迷你預覽與桌面小工具／備份同步 |
| `HOOK-02` | 預留中 | `ItemMoveToBottomTransition.kt` (`DragSwipeBottomTransitionSpec`) | **項目拖曳手把**左滑超過 `56.dp` 移至清單底部之專屬滑出／落底物理動畫 |
| `HOOK-03` | 預留中 | `CheckItemEntity` (`category`, `priority`, `note`, `quantity`) + `ChecklistFilterState` | 多維度分類、優先級、數量與備註欄位展示及複合篩選列 |
| `HOOK-04` | 預留中 | `ItemStatusLogEntity` / `ItemStatusLogDao` (`item_status_logs` 表) | 清點歷程統計視圖與歷史異動分析報表 |
| `HOOK-05` | 預留中 | `CapsuleDatePickerOverlay.kt` (`CapsuleDatePickerBody`) | 局部模態膠囊日曆彈窗（目前內嵌 Material 3 `DatePicker`，預留日後替換為自訂物理動效日曆元件） |
| `HOOK-06` | **已預留** | `SoundEffectCatalog.kt` (`SoundEffectSpec.rawResId` / `defaultVolume` / `defaultRate` / `SynthRecipe`) | 操作音效零侵入式替換介面：將 `res/raw/*.ogg` 或 `.wav` 填入對應 `rawResId` 即可覆蓋內建溫潤清脆合成音色，無須更動任何 UI 或播放程式（詳見 `docs/SOUND_EFFECTS_GUIDE.md`） |

---

## 6. 新對話快速啟動 Prompt

```text
請先閱讀 AGENT.md 與 HANDOFF.md，對齊 TotalCheck (v0.33.0) 的 10 條開發紅線 [RULE-01..10]、8 條架構不變量 [INV-01..08] 與 docs/COMPONENTS.md 的 54 項現役正式 UI 元件名稱。
後續所有溝通、規劃與修改，請一律使用「正式名稱」與台灣繁體中文。閱讀完畢後請簡短回覆「已就緒」，接著處理以下任務：
[在此填入任務需求]
```
