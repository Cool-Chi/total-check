# TotalCheck — 專案現況、里程碑與檔案索引（`PROJECT_STATE.md`）

| 項目 | 現行狀態 |
| :--- | :--- |
| **專案名稱** | TotalCheck（繁中顯示：**隨身清點板**） |
| **Application ID** | `com.example.totalcheck` |
| **目前版本** | `v1.0.1`（`versionCode = 10001`，Git Tag：`v1.0.1`） |
| **當前階段** | `v1.0.1` 維護版（準備進入 `v1.1.0` 全面大翻新：架構債清理與測試強化） |
| **工具鏈與建置** | AGP `9.0.1`・Kotlin Compose `2.3.20`・KSP `2.3.6`・Compose BOM `2026.03.01`・Room `2.8.5`・DataStore `1.3.0`・JVM 17・`minSdk 26` / `targetSdk 36` / `compileSdk 36`・Release R8 + ShrinkResources 啟用 |
| **程式碼與驗證快照** | 共 **72 支 `.kt`**（`main` 70、`test` 1、`androidTest` 1）・`testDebugUnitTest` **12 tests, 0 failures**・三語系各 **425 鍵**（`422 <string> + 3 <string-array>`）100% 對齊・**54 項**現役正式 UI 元件・**7 項**純離線權限（0 `INTERNET`） |
| **最後更新日期** | `2026-12-15` |

---

## 1. 已定案之技術與架構決策

1. **100% 純離線單頁原生 Android**：零 `INTERNET` 權限與零雲端依賴，所有清點、雙層標籤、離線語音、鬧鐘排程、備份與小工具皆於本機完成。
2. **單一 `:app` 模組＋嚴格 Package 分層隔離**：不拆 Gradle 多模組，透過 `docs/ARCHITECTURE.md` §2 依賴矩陣與 `scripts/verify-guards.ps1` 守護層級邊界。
3. **Room `v5` 無損持久化＋DataStore 偏好分流**：單例 `AppDatabase`（4 表、4 支無損遷移）搭配 18 個靜態鍵＋2 組按 `appWidgetId` 隔離之動態鍵，以及同步冷啟動語系快取 `totalcheck_language_sync`。
4. **原生 `RemoteViews` 雙形態桌面小工具**：拒絕 Jetpack Glance，以 `DirectWidgetRenderer` 搭配 API 31+ 閘控官方 API 直出網格與計數條小工具，並由 `WidgetSyncManager` 執行零小工具快跳與 `45ms` 防抖合併。
5. **零重組物理動效與雙感官引擎解耦**：18 項 Compose 物理動效全數下沉至 Draw / GraphicsLayer / Layout Placement；短促段落感觸覺（單一標準波形組）與純離線 16 語意操作音效開關完全解耦。

---

## 2. 里程碑路線圖（Roadmap）

### 2.1 已完成里程碑總覽（M0 ～ M12）

| 階段 | 版本區間 | 核心交付摘要 | 狀態 |
| :--- | :--- | :--- | :---: |
| **M0** | `v0.0.1`～`v0.1.0` | 確立純離線單頁架構、`24.dp` 觸感膠囊卡片、原地勾選不沉底與「只看未帶」篩選 | 已完成 |
| **M1** | `v0.2.0` | 串接 Room 資料庫、Preferences DataStore、首次啟動種子清單與 `WidgetSyncManager` 解耦基底 | 已完成 |
| **M2** | `v0.3.0`～`v0.4.0` | Edge-to-Edge 系統列動態反轉、Curated 亮暗色盤＋Dynamic Color、圓形主題擴散轉場與 `LocalReducedMotion` | 已完成 |
| **M3** | `v0.5.0`～`v0.6.1` | `HorizontalPager` 多清單分頁、清單／項目 CRUD、冷啟動 `ThemeConfig?` 防閃爍、底部快速輸入列與 Undo 提示條 | 已完成 |
| **M4** | `v0.7.0`～`v0.9.0` | 單時鐘微光啟動骨架屏、降採樣多波次主題擴散、進度條過衝回彈、錯峰重置波浪與遠距頁籤預熱 | 已完成 |
| **M5** | `v0.10.0` | 自訂零重組項目堆疊列表（頂底 3 層堆疊、鄰項波紋）、長按外框刪除環與磁吸懸浮拖曳排序 | 已完成 |
| **M6** | `v0.11.0` | 頂部清單頁籤拖曳排序、全域按壓下沉滑出取消修飾符、記憶鍵盤高度彈窗宿主、手風琴過捲動與三語系資源 | 已完成 |
| **M7** | `v0.12.0`～`v0.12.1` | 高容錯雙模式文字解析器與新增清單彈窗快速匯入／即時預覽編修流程 | 已完成 |
| **M8** | `v0.13.0`～`v0.16.0` | 原生 `RemoteViews` 網格（`2x2+`）與計數條（`2x1~4x1`）桌面小工具、實例隔離、`260ms` 水波紋延遲與兩段式重置 | 已完成 |
| **M9** | `v0.17.0`～`v0.21.0` | Room 無損升級至 `v5`、單次／指定日期／週期提醒與自動復原、3D 時間滾輪、雙層標籤（實心全域／空心清單）、狀態窗 3D 翻轉與 1:1 推移設定面板 | 已完成 |
| **M10** | `v0.22.0`～`v0.23.3` | 全域設定面板、即時語言切換、全量 JSON 備份、資訊卡漸進蓄力與 4 卡 Center-focus 輪播、單清單顯示文案、19 項性能與結構技術審查全數結案並啟用 Release R8 | 已完成 |
| **M11** | `v0.24.0`～`v0.28.x` | `ui/main/` 單一職責拆分、`setAlarmClock` + `PARTIAL_WAKE_LOCK` + 12h 補發與可靠度健檢、`UI-47d` 雙角色自訂色彩彈窗、標籤原地再編輯、自動復原四定點與觸覺混合引擎 | 已完成 |
| **M12** | `v0.29.0`～`v0.33.0` | View 系統手勢直通觸覺與單一標準波形組、純離線語音輸入與 Android 13+ 模型診斷、16 語意純離線操作音效、行內編輯 `imeAnimationTarget` 單次鎖定置中、通知三鍵升級與透明單手刻度延後浮層（`UI-50`） | 已完成 |
| **v1.0.0** | `v1.0.0` | 正式穩定版封板：全新適應性啟動圖標（68% 安全區、`#0B0D10` 底色與單色主題層）、MIT 開源授權與雙語門面、GitHub Actions CI 與 8 項靜態守門、停用系統自動備份與 `SnoozeOverlayActivity` ProGuard 保留規則 | 已完成 |
| **v1.0.1** | `v1.0.1` | 修正啟動圖標安全區留白（適應性前景 `50%` / 可見區 `75%` 光學置中），同步修正 `PLAYBOOKS.md` SOP 6 規格 | 已完成 |

### 2.2 當前階段與邁向 `v1.0.0` Checklist

- [x] **治理重構 Phase 1**：本地核實 `v0.33.0` 全部原始碼事實、72 支檔盤點與單元測試實測通過
- [x] **治理重構 Phase 2**：建立／重構 8 份 SSOT 核心治理文檔（`AGENTS.md`、`PROJECT_STATE.md`、`docs/` 6 份專冊）
- [x] **治理重構 Phase 3**：完成舊文檔歸檔至 `docs/archive/`、建立 8 項靜態守門 `scripts/verify-guards.ps1`、對齊全域 `aistudio-plan-relay`（`.aistudio-relay.json`）與 `.github/workflows/ci.yml`
- [ ] **架構債清理（`v0.34.0` 候選）**：解除 `data/` 對 `ui/` 的 8 支檔耦合與 `DocumentUriReader` 分層歸位，將靜態豁免降為零或最小集合
- [ ] **`v1.0.0` 封板準備**：補齊儀器測試（更新 `MainScreenTest.kt` 範本）、評估 `[HOOK-02..06]` 取捨、完成 Release R8 混淆與全流程實機回歸驗證

### 2.3 預留擴充掛鉤狀態（`[HOOK-01]` ～ `[HOOK-06]`）

| 編號 | 狀態 | 位置 | 用途說明 |
| :--- | :---: | :--- | :--- |
| `HOOK-01` | **已實作** | `CapsuleProgressModule.kt` → `ThemeColorPickerModal.kt`（`UI-47d`） | 長按**資訊卡編輯鈕**（`350ms`）開啟自訂應用程式色彩彈窗，同步小工具與備份 |
| `HOOK-02` | 預留中 | `ItemMoveToBottomTransition.kt`（`DragSwipeBottomTransitionSpec`） | **項目拖曳手把**左滑超過 `56.dp` 置底之專屬滑出／落底物理動畫 |
| `HOOK-03` | 預留中 | `CheckItemEntity`（`category`/`priority`/`note`/`quantity`）+ `ChecklistFilterState` | 多維度分類、優先級、數量、備註展示與複合篩選列 |
| `HOOK-04` | 預留中 | `ItemStatusLogEntity` / `ItemStatusLogDao`（`item_status_logs`） | 清點歷程統計視圖與歷史異動趨勢分析 |
| `HOOK-05` | 預留中 | `CapsuleDatePickerOverlay.kt`（`CapsuleDatePickerBody`） | 以自訂物理滾動膠囊日曆替換內嵌 Material 3 `DatePicker` |
| `HOOK-06` | **已預留** | `SoundEffectCatalog.kt`（`SoundEffectSpec.rawResId`） | 填入 `res/raw` 資源 ID 即可零侵入覆蓋內建 16 語意合成音效（見 `docs/SOUND_EFFECTS_GUIDE.md`） |

---

## 3. 目前檔案結構（72 支 `.kt` + `docs/` + `scripts/`）

### 3.1 入口與畫面層（`app/src/main/kotlin/com/example/totalcheck/` — 42 支）

#### 應用入口與主題層（6 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `MainActivity.kt` | 啟動入口、語系 Context 包裹、冷啟動 `ThemeConfig?` 防閃爍、觸覺與音效根節點注入、Edge-to-Edge 與 Intent 導頁 |
| `ui/theme/Color.kt` | Curated OLED Dark 與 Warm Daylight 精確語意色碼常數表 |
| `ui/theme/Type.kt` | Material 3 字體排版階層定義 |
| `ui/theme/Theme.kt` | 三軌色彩系統入口（Dynamic Color > 自訂雙角色推導 > Curated 預設）與 `LocalReducedMotion` / `LocalThemeTransitioning` |
| `ui/theme/ThemeColorDerivation.kt` | 雙角色（Primary / Tertiary）WCAG ≥ 4.2 亮暗色票自動推導引擎與預設色票 |
| `ui/theme/RadialThemeTransitionContainer.kt` | `0.6f` 降採樣離屏快照與多波次 `clipPath` 圓形擴散主題轉場容器 |

#### 主畫面容器、狀態管理與共用原語（12 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/MainViewModel.kt` | 組合 Room + DataStore `StateFlow`、樂觀更新覆蓋層、Undo 快照、標籤／色彩／感官／語音／備份與小工具同步協調 |
| `ui/main/TotalCheckScreen.kt` | 主畫面根容器（`UI-01`）、水平分頁路由、IME 進度卡收合協調、離線語音診斷與可靠度監聽 |
| `ui/main/ChecklistPageContent.kt` | 單一清單頁內容：資訊卡與堆疊列表協調、行內編輯單次鎖定置中、全完成慶祝回饋、磁吸拖曳與連刪加速 |
| `ui/main/TopAppHeaderBar.kt` | 頂部標題列（`UI-03`～`UI-06`）：品牌標題、旋轉設定鈕（含權限警示點）與圓形波紋主題鈕 |
| `ui/main/ExpandingChecklistTabBar.kt` | 清單頁籤列（`UI-07`～`UI-10`）：選中放大推擠、遠距預熱、懸浮拖曳排序、雙擊原地改名與 `32.dp` 尾端漸層遮罩 |
| `ui/main/StackedCardScrollLayout.kt` | 項目堆疊列表（`UI-23`）：自訂零重組 `Layout`、頂底 3 層立體堆疊、編輯焦點置中、手風琴過捲動與鄰項波紋 |
| `ui/main/TotalCheckSnackbarHost.kt` | 底部提示條（`UI-36`）視覺宿主（隨 IME／輸入列平移）與統一短提示／復原協調器 |
| `ui/main/SkeletonShimmer.kt` | 啟動骨架屏（`UI-02`）：`withFrameNanos` 單時鐘微光掃描（最短 `700ms`） |
| `ui/main/SlideOutCancelModifier.kt` | 全域按壓下沉 `0.94f` 與 `44.dp` 滑出取消修飾符及 `TactileButton` / `TactileTextButton` / `TactileIconButton` / `TactileFilterChip` 原語 |
| `ui/main/LiquidTabBar.kt` | 非對稱雙彈簧液態分段控制器（`UI-38`）與雙層 `clipPath` 文字反色 |
| `ui/main/ChecklistFilterState.kt` | 清單項目篩選狀態模型（未帶篩選、單一標籤篩選與預留分類 `[HOOK-03]`） |
| `ui/main/ItemMoveToBottomTransition.kt` | 拖曳手把左滑超過 `56.dp` 置底之物理過渡狀態機接口（`[HOOK-02]`） |

#### 清單資訊卡、項目卡片與雙設定面板（7 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/CapsuleProgressModule.kt` | 清單資訊卡（`UI-11`～`UI-18`）：8 階漸進蓄力展開、單軸無縫展收、進度條回彈、重置⇄關閉鈕形變與長按編輯鈕入色盤 |
| `ui/main/InfoCardSettingsPanel.kt` | 資訊卡設定面板（`UI-19`～`UI-22c`）：三層液態圖示⇄圓點指示條、4 卡無限循環 Center-focus 輪播 |
| `ui/main/CapsuleCheckItemRow.kt` | 項目卡片主容器（`UI-24`～`UI-26`, `30`～`31`, `33`）：原地勾選、提醒彈簧展開、自動復原藍框、長按刪除環與拖曳手把 |
| `ui/main/CapsuleCheckItemSubComponents.kt` | 項目卡片子元件（`UI-27`～`UI-29`, `32`, `34`）：純視覺雙行提醒時間標記、3D 狀態翻轉窗、編輯四鈕工具列與虛線佔位槽 |
| `ui/main/GlobalSettingsModal.kt` | 全域設定面板（`UI-47c`）：`top = 62.dp` 露出設定鈕，整合語言、觸覺、音效、可靠度、語音、全域標籤與全量備份 7 張卡片 |
| `ui/main/LiquidFixedTagIconRow.kt` | 共用標籤池編輯區（原地再編輯與重名防呆）、固定 6 格非滑動液態圖示列與「⋯」氣泡浮窗 |
| `ui/main/TagCatalog.kt` | 12 組實心（全域）／空心（清單）圖示映射、`#list:` Token 編解碼與 JSON 序列化 |

#### 局部彈窗、排程設定與透明延後浮層（9 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/ScopedModalOverlay.kt` | 彈窗遮罩宿主（`UI-37`）：記憶鍵盤高度首幀零跳動定錨、背景 IME 凍結與 8 類業務彈窗路由 |
| `ui/main/CreateChecklistModalContent.kt` | 新增清單彈窗（`UI-39`）：手動建立與剪貼簿／SAF 檔案智慧解析匯入預覽 |
| `ui/main/ChecklistActionModals.kt` | 清單改名（`UI-40`）、清單刪除確認（`UI-41`）與項目跨清單遷移彈窗（`UI-47b`） |
| `ui/main/TagModalsContent.kt` | 合併式項目標籤選取（`UI-45`，上限 2 個）與單一標籤篩選彈窗（`UI-46`） |
| `ui/main/ReminderModalContent.kt` | 提醒排程彈窗外殼（`UI-42`）：整合行內可靠度警示條、通知權限申請與排程儲存回呼 |
| `ui/main/ReminderConfigContent.kt` | 提醒／自動復原雙分頁設定、3D 時間滾輪（`UI-43`）、4 格直輸與快捷時間／週期列（`UI-44`） |
| `ui/main/CapsuleDatePickerOverlay.kt` | 局部模態膠囊日曆彈窗（UTC 無時區誤差轉換與 `[HOOK-05]` 替換點） |
| `ui/main/ThemeColorPickerModal.kt` | 自訂應用程式色彩彈窗（`UI-47d`）：迷你主畫面亮暗預覽、雙角色選色、8 組預設色票、2D SV 色盤、色相滑桿與 Hex 輸入 |
| `ui/main/SnoozeOverlayActivity.kt` | 獨立透明單手刻度延後浮層 Activity（`UI-50`）：隔離任務棧、8 段非線性等距滑桿、放手即生效與垂直 `>64.dp` 安全取消 |

#### 快速輸入、離線語音、可靠度與雙感官引擎（8 支）
| 檔案路徑（相對於 `com/example/totalcheck/`） | 職責摘要 |
| :--- | :--- |
| `ui/main/QuickInputBar.kt` | 底部快速輸入列（`UI-35`）：IME 升降、一鍵貼上、方向性提示滑動、長按原地改提示與右側語音／送出形變鈕 |
| `ui/main/OfflineSpeechController.kt` | 純離線語音引擎掃描、顯式 `ComponentName` 綁定、多引擎級聯重試、即時草稿串流與 RMS 振幅追蹤 |
| `ui/main/OfflineSpeechDiagnostics.kt` | Android 13+ 離線語系模型支援檢測、BCP-47 語系對齊、`triggerModelDownload` 系統委派下載與錯誤碼診斷 |
| `ui/main/OfflineSpeechSettingsCard.kt` | 全域設定面板離線語音管理與診斷卡片（輸入模式切換、引擎指定、離線語系檢視與模型下載） |
| `ui/main/ReminderReliabilityComponents.kt` | `ON_RESUME` 三項權限與 Xiaomi/HyperOS 背景提示健檢，提供全域設定卡片與提醒彈窗行內警示條 |
| `ui/main/TactileHaptics.kt` | 單一標準波形混合觸覺引擎：View 系統手勢直通、三順位零拖尾回退、`48–65ms` 煞停間隔、`60ms` 搶佔與音效橋接 |
| `ui/main/TactileSounds.kt` | 純離線低延遲 `SoundPool` 操作音效播放引擎：解耦開關、跟隨系統音量、靜音／震動自動靜音與冷卻節流 |
| `ui/main/SoundEffectCatalog.kt` | 16 語意操作音效規格目錄、純 Kotlin 44.1 kHz PCM WAV 合成器與 `[HOOK-06]` `res/raw` 替換接口 |

### 3.2 資料、排程與桌面小工具層（`app/src/main/kotlin/com/example/totalcheck/data/` — 28 支）

#### Room 本地持久化（`data/local/` — 8 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `local/AppDatabase.kt` | Room `totalcheck.db` `version = 5` Double-Checked Locking Singleton 與 `MIGRATION_1_2`～`4_5` 無損遷移鏈 |
| `local/ChecklistEntity.kt` | `checklists` 資料表實體定義 |
| `local/CheckItemEntity.kt` | `check_items` 資料表實體定義（含封存、標籤、時間戳與 `[HOOK-03]` 擴充欄位） |
| `local/ReminderEntity.kt` | `reminders` 資料表實體定義（`REMINDER` / `AUTO_RESTORE` 與 `targetDateEpochDay`） |
| `local/ItemStatusLogEntity.kt` | `item_status_logs` 異動歷程實體定義（`[HOOK-04]`） |
| `local/ChecklistDao.kt` | 清單與項目 CRUD 及維持 `ORDER BY sortOrder ASC, id DESC` 原位排序查詢 |
| `local/ReminderDao.kt` | 清單級／單品級提醒排程與單次停用清除查詢 |
| `local/ItemStatusLogDao.kt` | 項目狀態異動紀錄寫入與歷程查詢 |

#### 倉儲與偏好層（`data/repository/` & `data/preferences/` — 4 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `repository/ChecklistRepository.kt` | 跨表 Transaction 寫入、異動紀錄、標籤跨項改名同步、項目遷移、鬧鐘連動、備份匯入與小工具觸發 |
| `preferences/UserPreferencesRepository.kt` | Preferences DataStore 18 靜態鍵＋2 組按 `appWidgetId` 隔離動態鍵之讀寫與資料模型 |
| `preferences/ChecklistDisplayConfig.kt` | 單清單自訂狀態文案（待備／已備／尚缺前綴／全完成／輸入提示）與 JSON 映射 |
| `preferences/AppLanguage.kt` | `AppLanguage` 枚舉、`SharedPreferences("totalcheck_language_sync")` 同步快取與 Context 語系包裝 |

#### 解析與編解碼層（`data/parser/` — 4 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `parser/ChecklistTextParser.kt` | 單行分隔、Markdown、表格、CSV/TSV 與 JSON 高容錯清單文字解析器（純 Kotlin，0 `android.*`） |
| `parser/ChecklistTransferCodec.kt` | `totalcheck.checklist.v1` 單清單結構化 JSON 與 Markdown 匯出入編解碼器（0 `android.*`） |
| `parser/AppBackupCodec.kt` | `totalcheck.app_backup.v1` 全量備份編解碼器（含 `sounds` 並向下相容忽略舊版 `haptics.intensity`，0 `android.*`） |
| `parser/DocumentUriReader.kt` | SAF 文件讀取安全工具（強制 `2 MB` 上限防 OOM，提取檔名與 UTF-8 內容） |

#### 離線提醒排程與通知層（`data/reminder/` — 6 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `reminder/ReminderScheduler.kt` | 分級鬧鐘排程（`setAlarmClock` / `setExactAndAllowWhileIdle` / `setAndAllowWhileIdle` 降級）與跨時區日期換算 |
| `reminder/ReminderFormatter.kt` | 單次、指定日期、週期與略過一次之時間推算與顯示文案格式化 |
| `reminder/ReminderReliabilityChecker.kt` | 通知、精準鬧鐘、忽略電池優化狀態健檢、Xiaomi/HyperOS 辨識與系統設定安全跳轉 |
| `reminder/NotificationHelper.kt` | 通知頻道建立、有缺才響判定與滿編 3 鍵 Direct Actions（含 `SnoozeOverlayActivity` 直啟） |
| `reminder/ReminderBroadcastReceiver.kt` | `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 處理到點提醒、自動復原、延後與一鍵勾選廣播 |
| `reminder/ReminderBootReceiver.kt` | 監聽開機／更新／改時／時區／精準鬧鐘授權變更 6 類事件，重掛排程並補發 12 小時內過期排程 |

#### 原生桌面小工具層（`data/widget/` — 6 支）
| 檔案路徑（相對於 `data/`） | 職責摘要 |
| :--- | :--- |
| `widget/DirectWidgetRenderer.kt` | 原生 `RemoteViews` 直出渲染引擎：網格 `2x2+`（1/2/3 欄）與計數條 `2x1~4x1`、API 31+ 閘控著色與自訂文案同步 |
| `widget/WidgetSyncManager.kt` | 記憶體快照熱路徑、零小工具跳過、`45ms` 防抖合併、`260ms` 水波紋延遲與兩段式重置倒數 |
| `widget/WidgetThemePalette.kt` | 桌面小工具三軌色盤解析器（Dynamic Color / `ThemeColorDerivation` / Curated 預設） |
| `widget/TotalCheckWidgetReceiver.kt` | 網格桌面小工具（`UI-48`）`AppWidgetProvider` 與快速命令廣播入口 |
| `widget/TotalCheckCounterWidgetReceiver.kt` | 計數條桌面小工具（`UI-49`）`AppWidgetProvider` |
| `widget/TotalCheckWidgetViewsService.kt` | API 26–30 網格小工具 `<ListView>` 多語系 `RemoteViewsService` Adapter 回退 |

### 3.3 測試套件（`app/src/test/` & `app/src/androidTest/` — 2 支）

| 檔案路徑 | 類型 | 職責摘要 |
| :--- | :---: | :--- |
| `app/src/test/kotlin/com/example/totalcheck/ui/main/MainScreenViewModelTest.kt` | JVM 單元測試 | 12 項單元測試（0 failures），驗證 `ChecklistTextParser`、`ChecklistTransferCodec`、`AppBackupCodec`、`TagCatalog`、`ChecklistFilterState` 與 `ReminderScheduler` |
| `app/src/androidTest/kotlin/com/example/totalcheck/ui/main/MainScreenTest.kt` | 儀器測試範本 | 初始 Compose 儀器測試骨架（待 `v1.0.0` 前改寫對齊現行 `TotalCheckScreen`） |

### 3.4 治理文檔、自動化腳本與 CI（`docs/`、`scripts/` & `.github/`）

- **根目錄與 `docs/` 核心治理體系（8 份）**：`AGENTS.md`、`PROJECT_STATE.md`、`docs/ARCHITECTURE.md`、`docs/DATA_CONTRACTS.md`、`docs/DECISIONS.md`、`docs/DESIGN_SYSTEM.md`、`docs/COMPONENTS.md`、`docs/PLAYBOOKS.md`。
- **`docs/` 按需參考葉節點（只讀擴充庫）**：`docs/skills/`（18 份 Compose 物理動效 `SKILL.md` + `README.md`）、`docs/advanced-interaction-design/`、`docs/SOUND_EFFECTS_GUIDE.md`。
- **自動化守門與 CI**：`scripts/verify-guards.ps1`（8 項跨平台靜態守門總檢腳本）、`.github/workflows/ci.yml`（GitHub Actions `ubuntu-latest` CI，自動執行 `verify-guards.ps1` 與 `testDebugUnitTest`）、`.github/workflows/release.yml`（Minor / Major `v*.*.0` Tag 觸發自動簽名建置並發佈 GitHub Release）。

---

## 4. 下一步行動（Next Actions）

1. **[README 實機截圖與 `v1.0.0` 封板]** 補齊 `README.md` 實機畫面截圖（主畫面深／淺色、桌面小工具、通知單手延後浮層 `UI-50`，待使用者擷取放入 `docs/images/` 後嵌入），完成四處版號同步並正式封板 `v1.0.0`（本機簽名建置 APK、GitHub Release 與 Google Drive 分發）。
2. **[架構債解耦（`v1.1.0`）]** 清理 `docs/ARCHITECTURE.md` §2 所列之 `data/` 反向依賴：將純資料模型 `TagCatalog` / `TagDefinition` / `TagScope` 與純色盤演算法 `ThemeColorDerivation`（抽離 Compose `Color` 依賴）下移至 `data/` 或共用領域層；將 `DocumentUriReader` 移出純 Kotlin `data/parser/`（歸入 `data/io/` 或 `ui/main/`）；解耦 `NotificationHelper` 對 `SnoozeOverlayActivity` 之直接型別引用。
3. **[測試強化與掛鉤評估（`v1.1.0`）]** 翻新 `MainScreenTest.kt` 儀器測試、補齊 Room 遷移／`AppBackupCodec` 舊版相容／`SnoozeOverlayActivity` 邊界單元測試，並依需求評估 `[HOOK-02]`～`[HOOK-05]` 取捨。
