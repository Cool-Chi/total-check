<!-- tpl: AGENTS v1.5 | snapshot: tpl-2026.12.4 -->
# TotalCheck 專案治理憲法 (`AGENTS.md`)

> 本檔為常駐單一權威來源 (SSoT), 派工單僅載當輪 Delta 與 1 行錨點. 易變統計與現行版號見 `PROJECT_STATE.md`; 發版 / 分支 / 推送細節見 `docs/PLAYBOOKS.md` SOP 4/5; `/goal` 熔斷與橋接細節見 SOP 7.
> **規則不重述**: 本檔已載規範不於派工單重複, Agent 仍須全數遵守, 僅使用者明確指定例外時可調整.

---

## 0. 專案設定表 (唯一填寫處, 其餘章節以鍵名引用)

| 鍵 | 值 |
| :--- | :--- |
| `PROJECT_STACK` | Native Android (Kotlin + Jetpack Compose M3 + 原生 `RemoteViews` + Room + DataStore + Gradle) |
| `IMMUTABLE_ID` | `com.example.totalcheck` (嚴禁變更) |
| `ENV_WARNING` | 非 Web 專案, 嚴禁建立 `package.json`, `index.html`, `vite.config.*`, `tsconfig.json` 等 Web 設定檔或啟動 Web 預覽 |
| `TOOLCHAIN_MODE` | Mode B (僅本機具工具鏈, 見 §5.1) |
| `VERIFY_CMD` | 無 (Mode B 雲端無 Android SDK / Gradle / ADB, 僅做靜態結構與邊界自檢) |
| `LOCAL_VERIFY_CMD` | `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1` + `.\gradlew testDebugUnitTest` (改動 `androidTest/` 或核心 `testTag` 加跑 `.\gradlew assembleDebugAndroidTest`) |
| `GUARD_CMD` | `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1` |
| `CODE_DIRS` / `TEST_DIRS` | `app/src/main/` / `app/src/test/`, `app/src/androidTest/` |
| `LOCAL_ONLY_FILES` | `AGENTS.md`, `PROJECT_STATE.md`, `CHANGELOG.md`, `docs/skills/`, `docs/advanced-interaction-design/`, `docs/SOUND_EFFECTS_GUIDE.md`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/compose_stability.conf`, `keystore.properties`, `.gitignore`, `.aistudio-relay.json`, `scripts/*.ps1`, `.local-plans/`, `.github/` (必含項見 §5.3; 須同步寫入 `.aistudio-relay.json` `excludePaths`) |
| `READONLY_DIRS` | 無 |
| `VERSION_FILE_1` | `app/build.gradle.kts` (`versionCode` / `versionName`) |
| `SENSITIVE_SCAN_SCRIPT` | `scripts/test-sensitive-words.ps1` (搭配 `scripts/sensitive-scan-whitelist.txt`; local-only, gitignored) |
| `PHASE_CLOSEOUT_SCRIPT` | `scripts/phase-closeout.ps1` (local-only, gitignored) |
| `AUDIT_REF_SCRIPT` / `RELEASE_SCRIPT` | `scripts/check-audit-refs.ps1` / `scripts/release.ps1` (local-only, gitignored) |

---

## 1. 按需讀取路由表

- **嚴禁全量盲讀**: 開工前僅讀對應權威文件.
- **同對話防重讀**: 同一對話內已讀且未異動之基準文件不重複讀取.
- **歷史歸檔禁讀**: `docs/archive/` 僅保留 `CHANGELOG_ARCHIVE.md` 受版控 (供歷史更新日誌查詢), 其餘舊規格與快照歸檔已退出版控僅留本機且預設禁讀, 僅使用者明確點名考古時可查.
- **技能邊界**: 全域 `.agents/skills/*` 通用不入庫; `docs/skills/*` (僅 18 份自研動效 Skill 與索引入庫) 與 `docs/SOUND_EFFECTS_GUIDE.md` 僅本機寫 (`excludePaths` 防覆蓋, 可供讀), 觸及才讀; 第三方／來源未確認之 Skill (`android-intent-security`, `jetpack-compose-performance`, `kotlin-coroutines-flows`, `advanced-interaction-design`) 已退出版控僅留本機.

| 任務類型 | 必讀文件 (上限) | 按需延伸 |
| :--- | :--- | :--- |
| **核心 / 資料層 / 演算法 / I/O** | 核心: `PROJECT_STATE.md` -> `docs/ARCHITECTURE.md` -> `docs/DECISIONS.md` (<=40000); 資料層: `docs/ARCHITECTURE.md` -> `docs/DATA_CONTRACTS.md` (<=26000) | `docs/PLAYBOOKS.md`, `docs/DECISIONS.md` (索引), `docs/decisions/` |
| **UI 元件 / 視覺設計 / 動效 / 多語系** | UI (含多語系): `docs/DESIGN_SYSTEM.md` -> `docs/COMPONENTS.md` (<=22000); 動效: `docs/DESIGN_SYSTEM.md` -> `docs/DECISIONS.md` (<=18000) | `docs/PLAYBOOKS.md`, `docs/skills/README.md`, `docs/SOUND_EFFECTS_GUIDE.md` |
| **中繼回流 / 里程碑收尾 / 發版** | `PROJECT_STATE.md` -> `CHANGELOG.md` (<=18000) | `docs/PLAYBOOKS.md` (SOP 4/5), 全域 `backport-and-release` / `git-workflow-and-versioning` |
| **新對話全盤接手 / 規劃排程** | `PROJECT_STATE.md` -> `docs/DECISIONS.md` (<=24000) | `CHANGELOG.md`, 依子任務再查對應分冊 |

---

## 2. 專案定位與非目標

- **專案定位**: 100% 純離線, 單頁極速清點之原生 Android 隨身檢查板 (繁中名稱: **隨身清點板**), 涵蓋多清單分頁, 原地勾選, 雙層標籤, 離線精準鬧鐘與自動復原, 免開主程式單手刻度延後浮層 (`UI-50`), 離線語音快速新增, 原生雙形態桌面小工具與全量 JSON 備份.
- **明確非目標**:
  - **零網路與雲端同步**: 不宣告 `INTERNET`, 不接入任何雲端帳號, 遙測或第三方網路 SDK.
  - **不拆 Gradle 多模組**: 維持單一 `:app` 模組, 改採嚴格 Package 分層隔離契約.
  - **不導入 Jetpack Glance**: 桌面小工具永遠使用原生 `RemoteViews` XML 直出引擎.
  - **非 Web 專案防呆**: 嚴禁建立 `package.json`, `index.html`, `vite.config.*`, `tsconfig.json` 等 Web 設定檔或啟動 Web 預覽 (即 §0 `ENV_WARNING`).

---

## 3. 架構鐵律 (詳見 `docs/ARCHITECTURE.md`)

1. **單模組 Package 分層隔離 (0 豁免, 0 債務)**: `data/` 11 個子套件 (`common`, `io`, `liveupdate`, `local`, `model`, `parser`, `preferences`, `reminder`, `repository`, `theme`, `widget`), `ui/theme` 與 `ui/main` (根目錄協調層 + 10 個功能子套件 `tabbar`, `list`, `infocard`, `input`, `speech`, `reminder`, `colorpicker`, `tactile`, `modal`, `settings/global`) 依隔離矩陣單向依賴, 維持 0 循環依賴; `data/` 零 `ui.*` 與 `androidx.compose.*` 引用, `data/parser/` 零 `android.*` 引用; 純資料模型穩定性統一由 `app/compose_stability.conf` 宣告.
2. **UDF 單向資料流, 寫入序列化與原位排序**: `MainActivity`, `SnoozeOverlayActivity` (強制保留於 `ui.main` 原套件) 與背景 `BroadcastReceiver` 共用 `AppDatabase` Double-Checked Locking Singleton 與 `ChecklistRepository`; 寫入經 `OptimisticOverlayStore` FIFO 佇列合併與失敗回滾, 跨表寫入全程包覆 `withTransaction` (外部副作用嚴格於交易提交後觸發); 主清單查詢強制 `ORDER BY sortOrder ASC, id DESC`, 勾選狀態改變**絕不沉底或改變排序位置**.
3. **純離線與背景安全邊界**: SAF 檔案讀取強制經 `DocumentUriReader` (`2 MB` 上限防 OOM); 協程容錯一律使用 `data/common/CoroutineUtils.kt` 之 `runSuspendCatching` (嚴禁吞掉 `CancellationException`); `KIND_REMINDER` 與延後採用 `setAlarmClock` 免疫 Doze, `PendingIntent` 編碼收斂於 `PendingIntentRequestCodes.kt` 零碰撞, 背景 Receiver 全程包覆 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK`.
4. **Native `RemoteViews` 直出引擎**: `data/widget/` 嚴禁使用 Jetpack Glance; `RemoteViews.setColorStateList` **僅限 `DirectWidgetRenderer.kt` 於 `Build.VERSION_CODES.S` (API 31+) 閘控分支**使用官方 API, 禁止反射或無閘控呼叫; 小工具更新採 `WidgetSyncManager` 單通道序列化管線, 失敗回滾, 孤兒鍵清理與 `45ms` 防抖合併.
5. **零重組物理動效與感官回饋解耦**: 高頻手勢, 捲動與進度動畫下沉至 `graphicsLayer` / `drawBehind` / 自訂 `Layout` Placement, 遵守 `LocalReducedMotion`; 短促段落感觸覺 (`TactileHaptics` 單一標準波形組) 與純離線操作音效 (`TactileSounds` 16 語意, `@Synchronized` 與 R8 安全 `fileKey`) 開關完全解耦且獨立控制.

---

## 4. 領域, 設計系統, 多語系與防回歸紅線

### 4.1 跨專案固定紅線
- **零未核准依賴**: 未經使用者明確核准, 嚴禁新增任何第三方套件或外部依賴.
- **文案與標點通則**: 新增半形標點; 文案, 程式碼與註解禁 em-dash 或帶空白 en-dash. ADR 引用一律以 ADR-NNN 三位補零 (含程式碼註解與測試名稱).
- **台灣繁體慣用語**: 繁體中文介面, 文件與發版說明一律採台灣慣用語.

### 4.2 專案專屬紅線矩陣

| 面向 | 強制紅線 (單一權威定義來源) |
| :--- | :--- |
| **純離線權限與受控依賴** | `AndroidManifest.xml` 僅允許 8 項離線權限 (`POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `USE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `VIBRATE`, `RECORD_AUDIO`) 與 4 項語音 `<queries>`, **0 `INTERNET`**; 已核准離線套件與決策詳見 `docs/DATA_CONTRACTS.md` §4 與 `docs/DECISIONS.md`. |
| **Room 無損升級** | `totalcheck.db` 任何 Schema 異動必須撰寫明確 `Migration` 並補單元測試, **嚴禁 `fallbackToDestructiveMigration()`** (詳見 `docs/DATA_CONTRACTS.md` §1). |
| **三軌色彩與白名單** | `ui/main/**` 嚴禁硬編碼 `Color(0x<AARRGGBB>)`, 一律透過 `MaterialTheme.colorScheme` 語意 Token (Guard 3 遞迴掃描 `-Recurse`, 僅 `ui/main/colorpicker/ThemeColorPickerModal.kt` 光譜常數與亮色勾號對比色為唯一白名單; 詳見 `docs/DESIGN_SYSTEM.md` §1/§3). |
| **三語系 100% 同步** | 所有可見字串須同步寫入 `values`, `values-zh`, `values-b+zh+Hant` (0 差集, 現行鍵數基準見 `PROJECT_STATE.md`); 遇含 `+` 號路徑寫入失敗時, 先改 `values-zh/strings.xml` 再以 PowerShell `Copy-Item` 覆蓋 `values-b+zh+Hant/strings.xml`. |
| **正式 UI 命名唯一標準** | 規劃, 溝通與註解提及任何介面元素, 一律使用 `docs/COMPONENTS.md` 定義之現役正式名稱 (編號清單與退役規則見 `docs/COMPONENTS.md`). |
| **靜態守門機檢** | 提交前必須通過 `GUARD_CMD` 全部 8 項靜態守門 (0 違規, Guard 6 0 豁免 0 債務, 0 循環依賴; 規則定義於 `docs/DESIGN_SYSTEM.md` §3.2). |

---

## 5. 開發工作流, 驗證門檻與雙端職責

### 5.1 驗證模式
- **Mode B 僅本機具工具鏈 (Android / Gradle / ADB)**: AI Studio 僅做靜態結構, import 與邊界自檢; 本機回流後必須完整執行 `LOCAL_VERIFY_CMD` 至全綠 (`PHASE_CLOSEOUT_SCRIPT` 依 `CODE_DIRS` 是否有差異機械判定「實跑」或「沿用快取」).
- **實機部署與驗證邊界**: 有連線實機時, 本地改碼後僅執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity`, 交由使用者手動體驗; 未連線實機時略過 `installDebug` 與 `adb`, 改走 Release APK 雲端分發. **嚴禁 Agent 自行執行** `android screen`, `android layout` 或任何 UI 自動化點擊腳本.
- **基準與腳本慣例**: 實測基準與統計數見 `PROJECT_STATE.md`; Windows PowerShell 腳本一律以 `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File ...` 呼叫, 逾 60 秒之腳本須內建逾時.
- **自檢與測試防復發紀律**:
  1. **先證失敗再上線 (Red-before-Green)**: 新增守門, 掃描規則或防回歸測試前, 必先透過突變驗證其確實攔截失敗, 再還原確認綠燈.
  2. **禁止自比常數**: 測試斷言不得引用被測程式常數作為預期值, 須以規格字面值斷言.
  3. **假物件必配真實邊界驗證**: 涉及 SQL, Room Migration, DataStore 或合併 Manifest 之核心契約, 除輕量 Fake 單測外須搭配真實 SQLite / DataStore / 合併產物驗證.
  4. **PowerShell 讀檔一律 `@(Get-Content ...)`**: 逐行處理檔案內容一律強制陣列化, 避免單行檔案退化為 `[string]` 導致漏掃.
- **發版與連續執行**: 發版, 建置, 分發見 `docs/PLAYBOOKS.md` SOP 5 (有 `RELEASE_SCRIPT` 優先呼叫); `/goal` 連續執行, 橋接與熔斷見 SOP 7.

### 5.2 AI Studio 中繼與自動決策授權
- **派工**: 程式碼實作預設經全域 `aistudio-plan-relay` Skill 派發 (開新對話; 規劃 `<Plan Mode>` 模型 `<4 Neon>`, 實作強制切換 `<Max Mode>`; 配額不足時回報並依指示換備援模型). 只能使用 `aistudio_bridge.py` 既有旗標, 嚴禁臨時自動化腳本; 旗標, 結束碼與重試熔斷見 SOP 7.1 / 7.2, **遇橋接異常或重試前必先讀**.
- **路徑與回報**: 派工提示詞中給 AI Studio 的檔案路徑一律加半形單引號 (如 `'docs/ARCHITECTURE.md'`); 每次回報 AI Studio 狀態 (Plan, 問答, 實作摘要) 必附執行時間 (`Ran for ...` / `Worked for ...`).
- **計畫自主審核**: Plan 由本機 Agent 直接審核, 下列**全數符合**即直接核准並派發 `<Max Mode>`, 無須等待使用者: 未觸碰本機專屬檔與唯讀保護區; 無新增依賴; 預估異動檔數合理 (單 Phase 約 18 檔內); 含對應測試; 未違反 §4 紅線. 任一不符則退回修正. 計畫含「規格書未定案之重大 UI 版面 / 互動取捨」時, 改攔截並經 `/grill-me` 請使用者決策.
- **提問分流**: 技術類且無重大歧異之問題 (架構, 型別, 效能, 演算法, 邊界容錯) 由本機 Agent 依工程專業直接答覆; 產品取捨, 視覺風格, 互動習慣或個人偏好才經 `/grill-me` (`ask_question`) 交使用者決策.

### 5.3 雙端檔案寫入邊界與 Milestone 收尾
- **本機專屬檔 (嚴禁 AI Studio 修改或回流覆蓋)**: 即 §0 `LOCAL_ONLY_FILES`, 必含 `AGENTS.md`, `PROJECT_STATE.md`, `CHANGELOG.md`, `docs/skills/`, `.local-plans/`, `.github/`, 版號宣告檔, 根目錄組態與建置腳本, 守門 / 引用驗證 / 敏感字掃描 / 階段收尾 / 發版腳本; 須同步寫入 `.aistudio-relay.json` `excludePaths` (腳本層雙重鎖).
- **`.local-plans/`**: 僅放本機進度劇本, 臨時草稿與稽核工具, 列入 `.gitignore` 與 `excludePaths`, 嚴禁 AI Studio 讀取; 版本更新大綱仍置於 `docs/*_SPEC.md`, 結案後歸檔至本機 `docs/archive/` (僅 `CHANGELOG_ARCHIVE.md` 受版控).
- **AI Studio 負責範圍**: `CODE_DIRS`, `TEST_DIRS`, 收尾 Phase 受影響 `docs/` (含 `docs/DECISIONS.md`; 排除 `docs/archive/`, `docs/skills/*`; 禁改版號; 一般 Phase 決策附草稿由本機寫); `READONLY_DIRS` 禁改.
- **回流**: 自 `aistudio` 僅依上列「AI Studio 負責範圍」白名單提取, 預設不帶 `-Force`, 並列出遠端 `D` 狀態檔案 (細節見 SOP 7.4).
- **收尾 Phase 數據包**: `PROJECT_STATE.md` 屬本機專屬, AI Studio 於收尾 Phase 回覆末段附最新檔數, 測試數與索引摘要 (數據包), 由本機統一寫入 (統計僅寫 PS).

---

## 6. Git, 分支治理與發版規則

### 6.1 全域三技能固定銜接
- **中繼**: 派工與增量拉取一律透過全域 `aistudio-plan-relay` Skill 與根目錄 `.aistudio-relay.json`.
- **回流, 歸檔, 發版**: 白名單回流審查, 里程碑規格歸檔, 分支合併與發版檢核一律遵循全域 `backport-and-release` Skill.
- **提交與版號契約**: 同一對話首次 `commit` / `merge` / `tag` 前, 先載入一次全域 `git-workflow-and-versioning` Skill (英文 Conventional Commits / Annotated Tag, 繁體中文 `CHANGELOG.md`).

### 6.2 雙遠端, 分支, 提交與版號同步
- **雙遠端邊界**: `origin` 可寫, `aistudio` 唯讀.
- **分級分支預設**: `vX.Y.0` 凍結保留 / 大規模 Patch 合併後刪除 / 小 Patch 與文件直接線性提交.
- **實作與發版提交分離**: 實作變更與發版準備提交嚴格分離; 單次發版僅允許 1 筆 `chore(release): prepare release vX.Y.Z` (僅異動 `VERSION_FILE_1`, `PROJECT_STATE.md`, `CHANGELOG.md`, 禁夾帶程式碼或無關文件), Annotated Tag `vX.Y.Z` 必須指向該筆發版提交.
- **版號四處同步與全版次 Draft 發版**: `VERSION_FILE_1` / `PROJECT_STATE.md` / `CHANGELOG.md` `## [vX.Y.Z]` / Git Tag 四處同步 (其他文件標頭禁版號); 所有 `vX.Y.Z` (`v*.*.*`, 含 Patch) 一律走正式發版流程, CI 須設 `concurrency` (`cancel-in-progress: false`) 並以 `gh release create --draft` 建立 Draft Release 待人工核對後發布.
- **`CHANGELOG.md` 撰寫風格**: 面向使用者與維護者精煉撰寫 (台灣繁體, 半形標點, 保留 `>` 前言, 階層子條列與底部 Compare 連結; `[Unreleased]` 小修可單行), 不摻入實際代碼, 內部類別/函式/常數名, XML 檔名, 色碼或像素數值; 詳見 `docs/PLAYBOOKS.md` SOP 4 / 5 (優先 `RELEASE_SCRIPT`).
- **敏感字掃描**: 樣式僅定義於 `SENSITIVE_SCAN_SCRIPT` (搭配白名單檔), 全域 Skill 樣式不適用.
