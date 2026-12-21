# TotalCheck 專案治理憲法 (`AGENTS.md`)

> **平台與技術棧**: Native Android (Kotlin + Jetpack Compose M3 + 原生 `RemoteViews` + Room `v6` + DataStore) | **不可變識別符**: `com.example.totalcheck` (嚴禁變更) | **現行版號與統計基準**: 見 `PROJECT_STATE.md`

> **規則不重述原則 (Prompt Deduplication Rule)**
> 凡本文件已明確記載之通用規範 (含按需讀檔, 雙端寫入邊界, AI Studio 自動審核與提問分流, 零新增套件, 文案與語系通則, 雙遠端隔離, 分級分支治理與全域 Skill 銜接), 後續每輪任務提示詞不再重複詳述; Agent 執行任何任務時仍須自動全數遵守, 僅於使用者明確指定例外覆寫時才可調整.

---

## 1. 按需讀取路由表 (Context Routing Table)

- **嚴禁全量盲讀**: 開始任何任務前, 依任務類型僅讀取對應權威文檔.
- **同對話防重讀**: 同一對話視窗內, 已讀取且未異動之基準文檔嚴禁重複讀取.
- **歷史歸檔禁讀**: `docs/archive/*` (所有已歸檔之歷史里程碑規格) 預設禁止讀取, 僅於使用者明確點名考古時才可查閱.
- **全域與專案技能邊界**: 全域 `.agents/skills/*` 與 `.gemini/config/skills/*` 為跨專案通用參考技能 (不入單一專案 Git); 專案內 `docs/skills/*` (18 份動效 + 3 份工程品質與安全技能), `docs/advanced-interaction-design/*` 與 `docs/SOUND_EFFECTS_GUIDE.md` 為專案專屬按需葉節點 (入庫且可同步給 AI Studio), 僅於觸及對應任務時讀取.

| 任務類型 | 必讀權威文檔 (按序讀取) | 按需延伸葉節點 (選填) |
| :--- | :--- | :--- |
| **資料層 / 排程 / 備份 / Widget IPC** | `docs/ARCHITECTURE.md` (含 §2.2 12 功能域單跳路由) -> `docs/DATA_CONTRACTS.md` | `docs/DECISIONS.md`, `docs/PLAYBOOKS.md` (SOP 2/3), 現行版本規格書 (`docs/*_SPEC.md`), `docs/skills/kotlin-coroutines-flows/SKILL.md`, `docs/skills/android-intent-security/SKILL.md` |
| **UI 元件 / 視覺色彩 / 多語系** | `docs/COMPONENTS.md` -> `docs/DESIGN_SYSTEM.md` | `docs/ARCHITECTURE.md` (§2.2 單跳路由), `docs/PLAYBOOKS.md` (SOP 1), 現行版本規格書 (`docs/*_SPEC.md`), `docs/skills/jetpack-compose-performance/SKILL.md` |
| **物理動效 / 觸覺 / 操作音效** | `docs/DESIGN_SYSTEM.md` -> `docs/DECISIONS.md` | `docs/skills/README.md`, `docs/skills/jetpack-compose-performance/SKILL.md`, `docs/SOUND_EFFECTS_GUIDE.md` |
| **中繼回流 / 里程碑收尾 / 發版** | `PROJECT_STATE.md` -> `CHANGELOG.md` -> `docs/PLAYBOOKS.md` (SOP 4/5) | `LICENSE`, 全域 `backport-and-release` / `git-workflow-and-versioning` |
| **新對話全盤接手 / 規劃排程** | `PROJECT_STATE.md` -> `docs/DECISIONS.md` | `CHANGELOG.md`, 依子任務再查對應分冊 |

---

## 2. 專案定位與非目標 (Scope & Non-Goals)

- **專案定位**: 100% 純離線, 單頁極速清點之原生 Android 隨身檢查板 (繁中名稱: **隨身清點板**), 涵蓋多清單分頁, 原地勾選, 雙層標籤, 離線精準鬧鐘與自動復原, 免開主程式單手刻度延後浮層 (`UI-50`), 離線語音快速新增, 原生雙形態桌面小工具與全量 JSON 備份.
- **明確非目標 (Non-Goals)**:
  - **零網路與雲端同步**: 不宣告 `INTERNET`, 不接入任何雲端帳號, 遙測或第三方網路 SDK.
  - **不拆 Gradle 多模組**: 維持單一 `:app` 模組, 改採嚴格 Package 分層隔離契約.
  - **不導入 Jetpack Glance**: 桌面小工具永遠使用原生 `RemoteViews` XML 直出引擎.
  - **非 Web 專案防呆**: 嚴禁於儲存庫建立任何 Web 設定檔 (如 `package.json`, `index.html`, `vite.config.*`, `tsconfig.json`) 或試圖啟動 Web 預覽.

---

## 3. 架構鐵律 (詳見 `docs/ARCHITECTURE.md`)

1. **單模組 Package 分層隔離 (0 豁免, 0 債務)**: `data/` 11 個子套件 (`common`, `io`, `liveupdate`, `local`, `model`, `parser`, `preferences`, `reminder`, `repository`, `theme`, `widget`), `ui/theme` 與 `ui/main` (根目錄協調層 + 10 個功能子套件 `tabbar`, `list`, `infocard`, `input`, `speech`, `reminder`, `colorpicker`, `tactile`, `modal`, `settings/global`) 依隔離矩陣單向依賴, 維持 0 循環依賴; `data/` 零 `ui.*` 與 `androidx.compose.*` 引用, `data/parser/` 零 `android.*` 引用; 純資料模型穩定性統一由 `app/compose_stability.conf` (6 條規則) 宣告.
2. **UDF 單向資料流, 寫入序列化與原位排序**: `MainActivity`, `SnoozeOverlayActivity` (強制保留於 `ui.main` 原套件) 與背景 `BroadcastReceiver` 共用 `AppDatabase` Double-Checked Locking Singleton 與 `ChecklistRepository`; 寫入經 `OptimisticOverlayStore` FIFO 佇列合併與失敗回滾, 跨表寫入全程包覆 `withTransaction` (外部副作用嚴格於交易提交後觸發); 主清單查詢強制 `ORDER BY sortOrder ASC, id DESC`, 勾選狀態改變**絕不沉底或改變排序位置**.
3. **純離線與背景安全邊界**: SAF 檔案讀取強制經 `DocumentUriReader` (`2 MB` 上限防 OOM); 協程容錯一律使用 `data/common/CoroutineUtils.kt` 之 `runSuspendCatching` (嚴禁吞掉 `CancellationException`); `KIND_REMINDER` 與延後採用 `setAlarmClock` 免疫 Doze, `PendingIntent` 編碼收斂於 `PendingIntentRequestCodes.kt` 零碰撞, 背景 Receiver 全程包覆 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK`.
4. **Native `RemoteViews` 直出引擎**: `data/widget/` 嚴禁使用 Jetpack Glance; `RemoteViews.setColorStateList` **僅限 `DirectWidgetRenderer.kt` 於 `Build.VERSION_CODES.S` (API 31+) 閘控分支**使用官方 API, 禁止反射或無閘控呼叫; 小工具更新採 `WidgetSyncManager` 單通道序列化管線, 失敗回滾, 孤兒鍵清理與 `45ms` 防抖合併.
5. **零重組物理動效與感官回饋解耦**: 高頻手勢, 捲動與進度動畫下沉至 `graphicsLayer` / `drawBehind` / 自訂 `Layout` Placement, 遵守 `LocalReducedMotion`; 短促段落感觸覺 (`TactileHaptics` 單一標準波形組) 與純離線操作音效 (`TactileSounds` 16 語意, `@Synchronized` 與 R8 安全 `fileKey`) 開關完全解耦且獨立控制.

---

## 4. 領域, 設計系統, 多語系與防回歸紅線

### 4.1 跨專案固定紅線
- **受控離線依賴**: 僅允許經使用者明確核准之純離線, 開源, 零網路權限第三方套件進入 `gradle/libs.versions.toml` 與 `app/build.gradle.kts` (目前已核准 `io.github.d4viddf:hyperisland_kit:0.4.5`, 合併 Manifest 必須維持 0 `INTERNET`, 並於 `docs/DECISIONS.md` 記錄 `ADR-16`); 未經核准嚴禁擅自新增任何外部依賴.
- **文案與標點通則**: 新增與修改之 UI 文案, 程式碼與註解中嚴禁出現 em-dash 或前後帶空白之 en-dash.
- **台灣繁體慣用語**: 所有繁體中文介面, 文件與發版說明一律採用台灣慣用語.

### 4.2 專案專屬紅線矩陣

| 面向 | 強制紅線 (單一權威定義來源) |
| :--- | :--- |
| **純離線權限** | `AndroidManifest.xml` 僅允許 8 項離線權限 (`POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `USE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `VIBRATE`, `RECORD_AUDIO`) 與 4 項語音 `<queries>`, **0 `INTERNET`** (詳見 `docs/DATA_CONTRACTS.md` §4). |
| **Room 無損升級** | `totalcheck.db` (現行 `v6`) 任何 Schema 異動必須撰寫明確 `Migration` 並補單元測試, **嚴禁 `fallbackToDestructiveMigration()`** (詳見 `docs/DATA_CONTRACTS.md` §1). |
| **三軌色彩與白名單** | `ui/main/**` 嚴禁硬編碼 `Color(0x<AARRGGBB>)`, 一律透過 `MaterialTheme.colorScheme` 語意 Token (Guard 3 遞迴掃描 `-Recurse`, 僅 `ui/main/colorpicker/ThemeColorPickerModal.kt` 光譜常數與亮色勾號對比色為唯一白名單; 詳見 `docs/DESIGN_SYSTEM.md` §1/§3). |
| **三語系 100% 同步** | 所有可見字串須同步寫入 `values`, `values-zh`, `values-b+zh+Hant` (0 差集, 現行鍵數基準見 `PROJECT_STATE.md`); 遇含 `+` 號路徑寫入失敗時, 先改 `values-zh/strings.xml` 再以 PowerShell `Copy-Item` 覆蓋 `values-b+zh+Hant/strings.xml`. |
| **正式 UI 命名唯一標準** | 規劃, 溝通與註解提及任何介面元素, 一律使用 `docs/COMPONENTS.md` 定義之現役正式名稱 (`UI-01` ~ `UI-52`, 已退役 `UI-47` 除外; 總數見 `PROJECT_STATE.md`). |
| **靜態守門機檢** | 提交前必須通過 `scripts/verify-guards.ps1` 全部 8 項靜態守門 (0 違規, Guard 6 0 豁免 0 債務, 0 循環依賴; 規則定義於 `docs/DESIGN_SYSTEM.md` §3.2). |

---

## 5. 開發工作流, 驗證門檻與 AI Studio 雙端職責

### 5.1 驗證模式, 總驗證指令與產物交付
- **工具鏈模式 (Mode B: 僅本機具工具鏈)**: AI Studio 端僅做靜態結構, package, import, 簽章與邊界自檢 (雲端無 Android SDK / Gradle / ADB, 自然豁免本機工具鏈實跑與實機部署); 本機白名單回流後**必須**執行完整總驗證至全綠.
- **單一總驗證指令與基準** (Windows 11 PowerShell 一律使用 `.\gradlew`, Agent 呼叫腳本一律使用 `-NoProfile -NonInteractive -ExecutionPolicy Bypass -File`, 超過 60 秒之長腳本須內建逾時):
  ```powershell
  powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
  .\gradlew testDebugUnitTest
  ```
  *(實測基準見 `PROJECT_STATE.md`; 若修改 `androidTest/` 或核心 `testTag`, 須加跑 `.\gradlew assembleDebugAndroidTest`.)*
- **實機部署與驗證邊界 (強制)**:
  - 有連線實機時, 本地改碼後僅執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity`, 隨即交由使用者於實機手動體驗; 未連線實機時略過 `installDebug` 與 `adb`, 改走 Release APK 雲端分發.
  - **嚴禁 Agent 自行執行** `android screen`, `android layout` 或任何 UI 自動化點擊腳本.
- **Release 簽名、自動化發佈與雲端分發**: 見 `docs/PLAYBOOKS.md` SOP 5 (實作優先呼叫 `scripts/release.ps1`).
- **`/goal` 連續執行與熔斷規則**: 雙軌熔斷、卡住偵測、嚴禁臨時自動化腳本與分段模板見 `docs/PLAYBOOKS.md` SOP 7.
- **敏感字掃描規則**: 敏感字樣式僅定義於 `scripts/test-sensitive-words.ps1` (搭配 `scripts/sensitive-scan-whitelist.txt`), 全域 Skill 樣式不適用.

### 5.2 AI Studio 中繼與自動決策授權
- **預設派工規格**: 程式碼實作任務預設透過全域 `aistudio-plan-relay` Skill 派發至 AI Studio (開新對話, 規劃 `<Plan Mode>` 模型 `<4 Neon>`, 實作強制切換 `<Max Mode>`, 配額不足時回報並依指示切換備援模型; 只能使用 `aistudio_bridge.py` 既有旗標含 `--clear-overlay`, 並依結束碼 `11`/`12`/`13` 分類處理).
- **路徑單引號防呆**: 派工提示詞給 AI Studio 讀取之所有檔案路徑, 前後必須加上半形單引號 (如 `'docs/ARCHITECTURE.md'`), 避免路徑解析粘連.
- **執行時間必報**: 每次向使用者回報 AI Studio 狀態 (Plan 回覆, 問答或實作摘要) 時, 必附該次任務執行時間 (`Ran for ...` / `Worked for ...`).
- **計畫書自主審核與提問分流授權**:
  - AI Studio 在 `<Plan Mode>` 產出的計畫書, 由**本機 Agent 直接審核**; 若無重大缺失且完全符合規格與紅線, **直接核准並派發 `<Max Mode>` 實作**, 無須中斷等待使用者批准 (僅當計畫內含「規格書未定案之重大 UI 版面 / 互動取捨」時, 才主動攔截經 `/grill-me` 請使用者確認).
  - 實作或規劃問答中, **技術類且無重大歧異的問題** (架構, 型別, 效能, 演算法, 邊界容錯等) 由本機 Agent 依工程專業直接答覆; 僅**產品取捨, 視覺風格, 互動習慣或個人偏好問題**才經 `/grill-me` (`ask_question`) 交由使用者決策.

### 5.3 雙端檔案寫入邊界與 Milestone 收尾
- **本機專屬檔 (嚴禁 AI Studio 修改或回流覆蓋)**: 根目錄組態與建置腳本 (`build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/compose_stability.conf`, `keystore.properties`, `.gitignore`, `.aistudio-relay.json`), 版號宣告檔, 本機自動化與守門腳本 (`scripts/verify-guards.ps1`, `scripts/check-audit-refs.ps1`, `scripts/test-sensitive-words.ps1`, `scripts/goal-snapshot.ps1`, `scripts/goal-assert.ps1`, `scripts/phase-closeout.ps1`, `scripts/release.ps1`), 本地編排目錄 (`.local-plans/` 僅含本機進度劇本, 臨時草稿與稽核工具, 列入 `.gitignore` 與 `.aistudio-relay.json` `excludePaths`; 版本更新大綱仍置於 `docs/*_SPEC.md` 並於結案後歸檔至 `docs/archive/`), CI 組態 (`.github/`), `AGENTS.md`, `PROJECT_STATE.md`, `CHANGELOG.md`.
- **AI Studio 負責範圍**: 業務程式碼 (`app/src/main/`), 單元與儀器測試 (`app/src/test/`, `app/src/androidTest/`), 以及收尾 Phase 受影響之 `docs/` 分冊 (排除 `docs/archive/`, 且不改版號字樣).
- **收尾 Phase 數據包契約**: 因 `PROJECT_STATE.md` 屬本機專屬檔, AI Studio 於收尾 Phase 回覆末段提供最新檔數, 測試數與索引更新摘要 (數據包), 由本機回流時統一寫入 `PROJECT_STATE.md`, 徹底避免雲端舊基準覆寫本機進度與版號.

---

## 6. Git, 分支治理與發版規則

### 6.1 全域三技能固定銜接
- **中繼協作**: AI Studio 派工與增量拉取一律透過全域 `aistudio-plan-relay` Skill 與根目錄 `.aistudio-relay.json`.
- **回流, 歸檔與發版 SOP**: 執行唯讀遠端白名單回流審查, 里程碑規格歸檔, 分支合併與發版檢核時, 一律遵循全域 `backport-and-release` Skill.
- **提交與版本號契約**: 同一對話視窗首次執行 `commit`, `merge` 或 `tag` 前, 必須先載入一次全域 `git-workflow-and-versioning` Skill (英文 Conventional Commits / Annotated Tag, 繁體中文 `CHANGELOG.md`).

### 6.2 雙遠端、分支治理、提交紀律與版號同步
- 雙遠端邊界 (`origin` vs 唯讀 `aistudio`)、分級分支治理預設、顯式路徑原子提交與敏感字掃描、四處版號同步 (`app/build.gradle.kts` / `PROJECT_STATE.md` / `CHANGELOG.md` / Git Tag) 與兩段式推送細節, 統一見 `docs/PLAYBOOKS.md` SOP 4 / SOP 5 (發版優先呼叫 `scripts/release.ps1`).
