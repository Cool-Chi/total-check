# 更新日誌（CHANGELOG）

本專案遵循 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.1.0/) 格式與[語意化版本（Semantic Versioning）](https://semver.org/lang/zh-TW/)規範。

> **發版與版號同步規則**：
> - 每次建立 Annotated Tag `vX.Y.Z` 前，必須四處同步更新：`app/build.gradle.kts`（`versionName` 與遞增 `versionCode`）、`PROJECT_STATE.md`、`CHANGELOG.md`（對應 `## [X.Y.Z] - YYYY-MM-DD` 條目）與 Git Annotated Tag。
> - 自 `v1.0.0` 起，凡 Minor / Major 版本（`vX.Y.0`）發版時，除依規範將簽名 APK 上傳至 Google Drive `根目錄/文件/` 並保留最新 3 份外，必須同時於 GitHub 建立對應 Release 並附加簽名 `TotalCheck-vX.Y.0.apk`。

---

## [Unreleased]

### 計畫項目
- 更新應用程式啟動圖標資源，準備邁向 `v1.0.0` 正式封板
- 評估架構債清理（解除 `data/` 對 `ui/` 之既有依賴與 `DocumentUriReader` 分層歸位）
- 翻新儀器測試（`MainScreenTest.kt`）、確認預留掛鉤（`[HOOK-02]`～`[HOOK-05]`）取捨並完成 `v1.0.0` 全流程實機回歸驗證

---

## [0.33.0] - 2026-11-28

### 新增
- **通知三鍵操作升級**：清點提醒通知新增「延後 / 調時間」、「已帶 / 完成」與「關閉」三項 Direct Actions，支援不開主程式直接完成清點或延後排程
- **獨立透明單手刻度延後浮層（`UI-50` / `SnoozeOverlayActivity`）**：由通知欄直接啟動隔離任務棧之透明浮層，提供 8 段非線性等距刻度（`5 / 10 / 15 / 20 / 30 / 40 / 50 / 60` 分鐘，預設 `15` 分），放手即吸附排程並於確認完成後才清除原通知；垂直拉離軌道超過 `64.dp`、點擊遮罩或返回鍵可安全取消

---

## [0.32.1] - 2026-11-27

### 修復
- **行內編輯置中鎖定**：以 `imeAnimationTarget` 進行單次鎖定置中計算，消除編輯項目名稱時因軟鍵盤升降動畫產生的二次跳動與不連續現象

---

## [0.32.0] - 2026-11-26

### 新增
- **純離線 16 語意操作音效引擎**：以純 Kotlin 合成 44.1 kHz PCM WAV 並透過低延遲 `SoundPool` 預載播放，支援全域總開關與分組獨立開關，音量跟隨系統並於靜音／震動模式自動靜音（預留 `[HOOK-06]` `res/raw` 覆蓋介面）

### 變更
- **觸覺引擎簡化**：移除原有三檔震動強度切換，收斂為單一標準波形組，維持觸覺與操作音效開關完全解耦

---

## [0.31.1] - 2026-11-26

### 修復
- **Android 13+ 離線語音模型診斷與下載**：補齊 `RecognitionSupport` 離線語系支援檢測、BCP-47 語系自動對齊、`triggerModelDownload` 系統委派下載與錯誤碼診斷資訊

---

## [0.31.0] - 2026-11-26

### 新增
- **多語音引擎顯式綁定與 Xiaomi HyperOS 相容強化**：支援掃描系統離線語音服務並顯式綁定 `ComponentName` 級聯重試，提供全域設定面板診斷卡片與系統語音彈窗模式切換

---

## [0.30.0] - 2026-11-26

### 新增
- **純離線語音快速新增**：底部快速輸入列（`UI-35`）右側鈕於送出與語音輸入間平滑形變，支援短按自動停頓與長按放開即停、即時草稿串流與零重組 RMS 聲波光環

### 變更
- **提醒時間防誤觸與切換動畫**：移除項目列提醒時間標記（`UI-27`）的獨立點擊事件避免誤觸，簡化略過一次顯示文案，並加入提醒顯隱之彈簧展開與高度過渡動畫

---

## [0.29.0] - 2026-11-25

### 變更
- **行內編輯焦點置中與背景淡化**：進入項目名稱行內編輯時自動將目標卡片平滑置中，其餘項目縮小淡化，點擊空白處自動儲存並復歸

---

## [0.28.2] - 2026-11-25

### 修復
- **短促段落感混合觸覺引擎**：重構 `TactileHaptics`，透過 View 系統手勢直通通道、三順位零拖尾回退、`48–65ms` 煞停間隔與 `60ms` 搶佔機制實現清脆段落感回饋

---

## [0.28.0] - 2026-11-25

### 新增
- **標籤原地再編輯與自動復原快捷定點**：支援點擊既有全域／清單標籤晶片原地修改名稱與圖示（含同池重名防呆）；自動復原分頁新增 `00:00 / 06:00 / 12:00 / 18:00` 四組定點時間快捷晶片，指定日期與週期提醒標記改為置中上下雙行垂直排列

---

## [0.27.0] - 2026-11-23

### 新增
- **自訂應用程式色彩彈窗（`UI-47d`）**：長按資訊卡編輯鈕開啟雙角色（主強調色／待備色）色盤視窗，支援迷你主畫面亮暗即時預覽、8 組預設色票、2D SV 色盤、色相滑桿與 Hex 輸入，並自動推導 WCAG ≥ 4.2 亮暗色盤同步至桌面小工具與全量備份

---

## [0.26.2] - 2026-11-23

### 修復
- **離線鬧鐘全鏈路可靠度加固**：提醒排程改用 `setAlarmClock` 免疫 Doze 模式，背景接收器包覆 `goAsync()` 與 10 秒 `PARTIAL_WAKE_LOCK`，開機／改時／授權變更後自動補發 12 小時內過期排程，並新增系統權限健檢警示 UI

---

## [0.26.0] - 2026-11-22

### 新增
- **小工具文案與狀態視覺同步**：網格與計數條雙形態桌面小工具同步套用單清單自訂顯示文案（`ChecklistDisplayConfig`），並呈現項目自動復原藍框、提醒鈴鐺與雙層標籤微符號

---

## [0.25.0] - 2026-11-22

### 新增
- **分組觸覺控制**：於全域設定面板提供觸覺回饋總開關與分組開關，搭配即時試震回饋

---

## [0.24.0] - 2026-11-22

### 新增
- **指定日期提醒與 Room `v5` 無損遷移**：新增「日期」排程分頁與局部模態膠囊日曆彈窗（`[HOOK-05]`），資料庫無損升級至 `v5`（`MIGRATION_4_5`）並補齊過時順延與備份相容測試

---

## [0.23.3] - 2026-11-21

### 變更
- **Release R8 與架構審查結案**：啟用 Release 版 R8 混淆與資源壓縮，完成 19 項性能與結構技術審查，以內嵌封存區取代並移除舊版獨立封存彈窗（`UI-47`）死碼

---

## [0.23.0] - 2026-11-21

### 新增
- **雙設定面板與全量 JSON 備份**：完成頂部錨定展開之**全域設定面板（`UI-47c`）**與資訊卡長按展開之 **4 卡 Center-focus 輪播資訊卡設定面板（`UI-19`）**，支援三語系即時切換與 `totalcheck.app_backup.v1` 全量 JSON 備份還原

---

## [0.21.0] - 2026-11-19

### 新增
- **智慧提醒與雙層標籤系統（M9）**：導入清單級／單品級清點提醒與定時自動復原、3D 時間滾輪（`UI-43`）、實心全域／空心清單雙層標籤、項目狀態窗 3D 翻轉（`UI-28`／`UI-29`）與項目跨清單遷移

---

## [0.16.0] - 2026-11-15

### 新增
- **原生 `RemoteViews` 雙形態桌面小工具（M8）**：提供自適應 1/2/3 欄**網格桌面小工具（`UI-48`）**與單列高密度**計數條桌面小工具（`UI-49`）**，依 `appWidgetId` 隔離狀態，支援三軌主題同步、`260ms` 水波紋延遲與兩段式重置

---

## [0.12.1] - 2026-11-15

### 新增
- **高容錯雙模式格式解析匯入（M7）**：支援單行分隔、Markdown 核取清單、Markdown 表格、CSV/TSV 與 JSON 匯入，於新增清單彈窗（`UI-39`）提供剪貼簿或 SAF 檔案讀取後即時預覽微調

---

## [0.10.0] - 2026-11-14

### 新增
- **自訂零重組項目堆疊列表（M5）**：推出 `StackedCardScrollLayout`（`UI-23`）頂底 3 層立體堆疊壓縮與鄰項波紋、長按外框順時針刪除環（`UI-33`）與磁吸懸浮拖曳排序

[Unreleased]: https://github.com/Cool-Chi/total-check/compare/v0.33.0...HEAD
[0.33.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.33.0
[0.32.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.32.1
[0.32.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.32.0
[0.31.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.31.1
[0.31.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.31.0
[0.30.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.30.0
[0.29.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.29.0
[0.28.2]: https://github.com/Cool-Chi/total-check/releases/tag/v0.28.2
[0.28.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.28.0
[0.27.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.27.0
[0.26.2]: https://github.com/Cool-Chi/total-check/releases/tag/v0.26.2
[0.26.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.26.0
[0.25.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.25.0
[0.24.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.24.0
[0.23.3]: https://github.com/Cool-Chi/total-check/releases/tag/v0.23.3
[0.23.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.23.0
[0.21.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.21.0
[0.16.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.16.0
[0.12.1]: https://github.com/Cool-Chi/total-check/releases/tag/v0.12.1
[0.10.0]: https://github.com/Cool-Chi/total-check/releases/tag/v0.10.0
