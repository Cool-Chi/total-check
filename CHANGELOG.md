# 更新日誌（CHANGELOG）

本專案遵循 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.1.0/) 格式與[語意化版本（Semantic Versioning）](https://semver.org/lang/zh-TW/)規範。

> **發版與版號同步規則**：
> - 每次建立 Annotated Tag `vX.Y.Z` 前，必須四處同步更新：`app/build.gradle.kts`（`versionName` 與遞增 `versionCode`）、`PROJECT_STATE.md`、`CHANGELOG.md`（對應 `## [vX.Y.Z] - YYYY-MM-DD` 條目）與 Git Annotated Tag。
> - 自 `v1.0.0` 起，凡 Minor / Major 版本（`vX.Y.0`）發版時，除依規範將簽名 APK 上傳至 Google Drive `根目錄/文件/` 並保留最新 3 份外，必須同時於 GitHub 建立對應 Release 並附加簽名 `TotalCheck-vX.Y.0.apk`。

---

## [Unreleased]

---

## [v1.2.0] - 2026-12-21

> 待基準文檔遷移完成後補齊正式更新內容。

---

## [v1.1.0] - 2026-12-17

> 本次為零新增功能（Zero Feature Creep）之全面架構翻新與品質強化版本（涵蓋 Phase 1 至 Phase 9），專注於模組解耦、併發與排程穩定性、介面渲染流暢度、程式碼可維護性與自動化測試覆蓋率，所有既有使用者操作體驗維持完全相容。

### 架構與效能優化
- **單模組嚴格分層隔離與零債務守門**：抽離純領域模型、色盤推導引擎、延後浮層契約與 SAF 串流讀取器至 `data/`，啟用 `app/compose_stability.conf` 穩定性設定，達成 `data/` 零 UI 與 Compose 依賴（Guard 6 零豁免、零債務）
- **`ui/main/` 子套件重整與零循環依賴**：將主畫面層收斂為根目錄 17 支協調入口檔與 10 個功能子套件（`tabbar`、`list`、`infocard`、`input`、`speech`、`reminder`、`colorpicker`、`tactile`、`modal`、`settings/global`），全面切斷 5 組跨檔雙向循環依賴，並將 13 組大型檔案模組化瘦身至 650 行以內
- **Compose 重組效能強化**：消除進度條、勾選狀態、主題色過渡、3D 翻轉與堆疊列表排版之逐幀重組熱點；保留 `ImmutableList` 與 `ImmutableMap` 穩定包裝透傳至資訊卡（`UI-11`）、項目卡片（`UI-24`）、底部快速輸入列（`UI-35`）與彈窗宿主（`UI-37`），穩定化事件回呼並移除未消費之 `workspaceState` 組合流，同時快取自訂色彩彈窗漸層畫筆以確保零卡頓拖曳
- **死碼、孤兒資源與重複樣板清理**：移除未使用的舊版修飾符、元件、淘汰偏好方法、4 支孤兒 XML／Drawable 資源與 2 組保留字串（三語系同步對齊 423 鍵），並整併廣播喚醒鎖、活動根容器與 32 位元位移 `PendingIntent` 編碼工具

### 問題修復
- **併發安全與協程取消防吞**：抽出 `runSuspendCatching` 工具確保不吞掉 `CancellationException`，為 3 支背景 `BroadcastReceiver` 補齊 `CoroutineExceptionHandler`，並將全量備份覆寫後之 UI 狀態重置移至寫入成功後於主執行緒執行，消除跨執行緒競態與失敗破窗
- **資料庫交易與排程邊界加固**：將 `toggleItemChecked` 讀取與翻轉收斂至單一 `withTransaction` 消除 TOCTOU 競態，確保跨表寫入與備份還原具單次原子性；強化提醒排程之過去日期防呆、時區與負值延後下界鉗制（至少 1 分鐘），並修復透明單手延後浮層重入與離線語音重試競態
- **桌面小工具與音效執行緒安全**：建立小工具單通道序列化同步管線、失敗回滾與孤兒偏好鍵清理機制，移除提醒廣播內之重複小工具刷新呼叫；為純離線音效引擎補上 `@Synchronized`、`.tmp` 原子寫入與 R8 安全 `fileKey`

### 測試與工程品質
- **純 JVM 單元測試與儀器測試強化**：抽出共用 `TestFakes` 測試夾具，新增樂觀覆蓋層、備份協作、SAF 2 MB 串流上限與彈窗互斥狀態機測試，純 JVM 單元測試擴充至 96 項全數通過；重寫儀器冒煙測試並補齊 `UI-12` 與 `UI-23` 正式 `testTag`
- **靜態守門升級與治理文檔零偏差對齊**：將 Guard 3 色票監控升級為遞迴掃描 `ui/main/**`，同步更新 6 份核心架構／契約／設計／決策文檔並新增 12 功能域單跳路由表，同時將已結案之 `R1_SPEC.md` 與 `R2_SPEC.md` 歸檔至 `docs/archive/`

---

## [v1.0.1] - 2026-12-15

### 修復
- **修正啟動圖標安全區留白過小問題**：裁切原圖緊密邊界光學置中，將 Android 適應性前景與單色層縮放至 `108dp` 畫布 `50%`（佔 `72dp` 可見視窗 `75%`，四周保留約 `12.5%` 邊距），消除桌面圓角方形裁切觸邊現象，並同步舊版圖示與展示圖比例至 `75%`

---

## [v1.0.0] - 2026-12-15

### 新增
- **首個正式穩定版封板**：整合純離線單頁清點、原地勾選、雙層標籤、離線精準鬧鐘、單手刻度延後浮層、離線語音快速輸入、雙形態原生桌面小工具、三軌色彩引擎與雙感官回饋等完整核心功能
- **開源專案基礎設施**：新增 MIT 開放原始碼授權條款、繁體中文與英文雙語專案說明文件、版本更新日誌，以及自動化靜態檢查與單元測試 CI 流程

### 變更
- **全新應用程式啟動圖標**：全面換新各解析度啟動圖標與 `#0B0D10` 深色底圖，套用 68% 安全區留白以相容主流桌面形狀裁切，並同步支援 Android 13+ 主題單色圖標
- **停用系統雲端自動備份**：關閉系統預設自動備份，避免跨裝置還原時帶入無效的本機離線語音設定，統一由應用程式內建之全量 JSON 備份還原管理資料

### 修復
- **Release 混淆規則補強**：為獨立透明單手延後浮層補齊正式版混淆保留規則，確保發佈版本通知延後操作穩定運作

---

## [v0.33.0] - 2026-11-28

### 新增
- **通知三鍵操作升級**：清點提醒通知新增「延後 / 調時間」、「已帶 / 完成」與「關閉」三項 Direct Actions，支援不開主程式直接完成清點或延後排程
- **獨立透明單手刻度延後浮層（`UI-50` / `SnoozeOverlayActivity`）**：由通知欄直接啟動隔離任務棧之透明浮層，提供 8 段非線性等距刻度（`5 / 10 / 15 / 20 / 30 / 40 / 50 / 60` 分鐘，預設 `15` 分），放手即吸附排程並於確認完成後才清除原通知；垂直拉離軌道超過 `64.dp`、點擊遮罩或返回鍵可安全取消

---

## [v0.32.1] - 2026-11-27

### 修復
- **行內編輯置中鎖定**：以 `imeAnimationTarget` 進行單次鎖定置中計算，消除編輯項目名稱時因軟鍵盤升降動畫產生的二次跳動與不連續現象

---

## [v0.32.0] - 2026-11-26

### 新增
- **純離線 16 語意操作音效引擎**：以純 Kotlin 合成 44.1 kHz PCM WAV 並透過低延遲 `SoundPool` 預載播放，支援全域總開關與分組獨立開關，音量跟隨系統並於靜音／震動模式自動靜音（預留 `[HOOK-06]` `res/raw` 覆蓋介面）

### 變更
- **觸覺引擎簡化**：移除原有三檔震動強度切換，收斂為單一標準波形組，維持觸覺與操作音效開關完全解耦

---

## [v0.31.1] - 2026-11-26

### 修復
- **Android 13+ 離線語音模型診斷與下載**：補齊 `RecognitionSupport` 離線語系支援檢測、BCP-47 語系自動對齊、`triggerModelDownload` 系統委派下載與錯誤碼診斷資訊

---

## [v0.31.0] - 2026-11-26

### 新增
- **多語音引擎顯式綁定與 Xiaomi HyperOS 相容強化**：支援掃描系統離線語音服務並顯式綁定 `ComponentName` 級聯重試，提供全域設定面板診斷卡片與系統語音彈窗模式切換

---

## [v0.30.0] - 2026-11-26

### 新增
- **純離線語音快速新增**：底部快速輸入列（`UI-35`）右側鈕於送出與語音輸入間平滑形變，支援短按自動停頓與長按放開即停、即時草稿串流與零重組 RMS 聲波光環

### 變更
- **提醒時間防誤觸與切換動畫**：移除項目列提醒時間標記（`UI-27`）的獨立點擊事件避免誤觸，簡化略過一次顯示文案，並加入提醒顯隱之彈簧展開與高度過渡動畫

---

## [v0.29.0] - 2026-11-25

### 變更
- **行內編輯焦點置中與背景淡化**：進入項目名稱行內編輯時自動將目標卡片平滑置中，其餘項目縮小淡化，點擊空白處自動儲存並復歸

---

## [v0.28.2] - 2026-11-25

### 修復
- **短促段落感混合觸覺引擎**：重構 `TactileHaptics`，透過 View 系統手勢直通通道、三順位零拖尾回退、`48–65ms` 煞停間隔與 `60ms` 搶佔機制實現清脆段落感回饋

---

## [v0.28.0] - 2026-11-25

### 新增
- **標籤原地再編輯與自動復原快捷定點**：支援點擊既有全域／清單標籤晶片原地修改名稱與圖示（含同池重名防呆）；自動復原分頁新增 `00:00 / 06:00 / 12:00 / 18:00` 四組定點時間快捷晶片，指定日期與週期提醒標記改為置中上下雙行垂直排列

---

## [v0.27.0] - 2026-11-23

### 新增
- **自訂應用程式色彩彈窗（`UI-47d`）**：長按資訊卡編輯鈕開啟雙角色（主強調色／待備色）色盤視窗，支援迷你主畫面亮暗即時預覽、8 組預設色票、2D SV 色盤、色相滑桿與 Hex 輸入，並自動推導 WCAG ≥ 4.2 亮暗色盤同步至桌面小工具與全量備份

---

## [v0.26.2] - 2026-11-23

### 修復
- **離線鬧鐘全鏈路可靠度加固**：提醒排程改用 `setAlarmClock` 免疫 Doze 模式，背景接收器包覆 `goAsync()` 與 10 秒 `PARTIAL_WAKE_LOCK`，開機／改時／授權變更後自動補發 12 小時內過期排程，並新增系統權限健檢警示 UI

---

## [v0.26.0] - 2026-11-22

### 新增
- **小工具文案與狀態視覺同步**：網格與計數條雙形態桌面小工具同步套用單清單自訂顯示文案（`ChecklistDisplayConfig`），並呈現項目自動復原藍框、提醒鈴鐺與雙層標籤微符號

---

## [v0.25.0] - 2026-11-22

### 新增
- **分組觸覺控制**：於全域設定面板提供觸覺回饋總開關與分組開關，搭配即時試震回饋

---

## [v0.24.0] - 2026-11-22

### 新增
- **指定日期提醒與 Room `v5` 無損遷移**：新增「日期」排程分頁與局部模態膠囊日曆彈窗（`[HOOK-05]`），資料庫無損升級至 `v5`（`MIGRATION_4_5`）並補齊過時順延與備份相容測試

---

## [v0.23.3] - 2026-11-21

### 變更
- **Release R8 與架構審查結案**：啟用 Release 版 R8 混淆與資源壓縮，完成 19 項性能與結構技術審查，以內嵌封存區取代並移除舊版獨立封存彈窗（`UI-47`）死碼

---

## [v0.23.0] - 2026-11-21

### 新增
- **雙設定面板與全量 JSON 備份**：完成頂部錨定展開之**全域設定面板（`UI-47c`）**與資訊卡長按展開之 **4 卡 Center-focus 輪播資訊卡設定面板（`UI-19`）**，支援三語系即時切換與 `totalcheck.app_backup.v1` 全量 JSON 備份還原

---

## [v0.21.0] - 2026-11-19

### 新增
- **智慧提醒與雙層標籤系統（M9）**：導入清單級／單品級清點提醒與定時自動復原、3D 時間滾輪（`UI-43`）、實心全域／空心清單雙層標籤、項目狀態窗 3D 翻轉（`UI-28`／`UI-29`）與項目跨清單遷移

---

## [v0.16.0] - 2026-11-15

### 新增
- **原生 `RemoteViews` 雙形態桌面小工具（M8）**：提供自適應 1/2/3 欄**網格桌面小工具（`UI-48`）**與單列高密度**計數條桌面小工具（`UI-49`）**，依 `appWidgetId` 隔離狀態，支援三軌主題同步、`260ms` 水波紋延遲與兩段式重置

---

## [v0.12.1] - 2026-11-15

### 新增
- **高容錯雙模式格式解析匯入（M7）**：支援單行分隔、Markdown 核取清單、Markdown 表格、CSV/TSV 與 JSON 匯入，於新增清單彈窗（`UI-39`）提供剪貼簿或 SAF 檔案讀取後即時預覽微調

---

## [v0.10.0] - 2026-11-14

### 新增
- **自訂零重組項目堆疊列表（M5）**：推出 `StackedCardScrollLayout`（`UI-23`）頂底 3 層立體堆疊壓縮與鄰項波紋、長按外框順時針刪除環（`UI-33`）與磁吸懸浮拖曳排序

[Unreleased]: https://github.com/Cool-Chi/total-check/compare/v1.1.0...HEAD
[v1.1.0]: https://github.com/Cool-Chi/total-check/compare/v1.0.1...v1.1.0
[v1.0.1]: https://github.com/Cool-Chi/total-check/compare/v1.0.0...v1.0.1
[v1.0.0]: https://github.com/Cool-Chi/total-check/compare/v0.33.0...v1.0.0
[v0.33.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.33.0
[v0.32.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.32.1
[v0.32.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.32.0
[v0.31.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.31.1
[v0.31.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.31.0
[v0.30.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.30.0
[v0.29.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.29.0
[v0.28.2]: https://github.com/Cool-Chi/total-check/releases/tag/v0.28.2
[v0.28.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.28.0
[v0.27.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.27.0
[v0.26.2]: https://github.com/Cool-Chi/total-check/releases/tag/v0.26.2
[v0.26.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.26.0
[v0.25.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.25.0
[v0.24.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.24.0
[v0.23.3]: https://github.com/Cool-Chi/total-check/releases/tag/v0.23.3
[v0.23.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.23.0
[v0.21.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.21.0
[v0.16.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.16.0
[v0.12.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.12.1
[v0.10.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.10.0
