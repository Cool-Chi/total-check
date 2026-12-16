# TotalCheck — 專案治理憲法（`AGENTS.md`）

> **基準版本**：`v1.0.1`（`versionCode = 10001`）｜**平台**：Native Android（Kotlin + Jetpack Compose M3 + 原生 `RemoteViews` + Room `v5` + DataStore）｜**Application ID**：`com.example.totalcheck`（嚴禁變更）

---

## 1. 按需讀取路由表（Context Routing Table）

開始任何任務前，依任務類型**僅讀取**對應權威文檔，禁止全量盲讀：

- **`docs/archive/*` 預設禁止讀取**（除非使用者明確指定考古）。
- **同對話防重讀**：同一對話已讀取且未異動之基準文檔嚴禁重複讀取。
- **技能與葉節點區分**：`.agents/skills/*` 為本地 IDE 通用參考技能（不入 Git 追蹤）；`docs/skills/*`（18 份動效＋3 份工程品質與安全技能）、`docs/advanced-interaction-design/*` 與 `docs/SOUND_EFFECTS_GUIDE.md` 為專案專屬按需葉節點（入庫並可同步給 AI Studio），僅在觸及對應任務時讀取。

| 任務類型 | 必讀權威文檔 | 按需延伸葉節點 |
| :--- | :--- | :--- |
| **資料層 / 排程 / 備份 / Widget IPC** | `docs/ARCHITECTURE.md` → `docs/DATA_CONTRACTS.md` | `docs/DECISIONS.md`、`docs/PLAYBOOKS.md`（SOP 2/3）、`docs/skills/kotlin-coroutines-flows/SKILL.md`、`docs/skills/android-intent-security/SKILL.md` |
| **UI 元件 / 視覺色彩 / 多語系** | `docs/COMPONENTS.md` → `docs/DESIGN_SYSTEM.md` | `docs/PLAYBOOKS.md`（SOP 1）、`docs/skills/jetpack-compose-performance/SKILL.md` |
| **物理動效 / 觸覺 / 操作音效** | `docs/DESIGN_SYSTEM.md` → `docs/DECISIONS.md` | `docs/skills/README.md`、`docs/skills/jetpack-compose-performance/SKILL.md`、`docs/SOUND_EFFECTS_GUIDE.md` |
| **跨平台 AI Studio 中繼 / 發版收尾** | `docs/PLAYBOOKS.md`（SOP 4/5） → `PROJECT_STATE.md` → `CHANGELOG.md` | `LICENSE`（授權核對） |
| **新對話全盤接手 / 規劃排程** | `PROJECT_STATE.md` → `docs/DECISIONS.md` | `CHANGELOG.md`、依子任務再查對應分冊 |

---

## 2. 專案定位與非目標（Scope & Non-Goals）

- **專案定位**：100% 純離線、單頁極速清點之原生 Android 隨身檢查板（繁中名稱：**隨身清點板**），涵蓋多清單分頁、原地勾選、雙層標籤、離線精準鬧鐘與自動復原、免開主程式單手延後浮層、離線語音快速新增、原生雙形態桌面小工具與全量 JSON 備份。
- **明確非目標（Non-Goals）**：
  - **零網路與雲端同步**：不宣告 `INTERNET`、不接入任何雲端帳號、遙測或第三方網路 SDK。
  - **不拆 Gradle 多模組**：維持單一 `:app` 模組，改採嚴格 Package 分層隔離契約。
  - **不導入 Jetpack Glance**：桌面小工具永遠使用原生 `RemoteViews` XML 直出引擎。
  - **非 Web 專案**：嚴禁於儲存庫建立任何 Web 設定檔（如 `package.json`、`index.html`、`vite.config.*`、`tsconfig.json`）。

---

## 3. 架構鐵律（詳見 `docs/ARCHITECTURE.md`）

1. **單模組 Package 分層隔離**：`data/common`、`data/io`、`data/local`、`data/model`、`data/parser`（純編解碼器）、`data/preferences`、`data/reminder`、`data/repository`、`data/theme`、`data/widget`、`ui/theme`、`ui/main`（含 `tabbar`、`list`、`infocard`、`input`、`speech`、`reminder`、`colorpicker`、`tactile`、`modal`、`settings/global`）依隔離矩陣單向依賴；`data/` 零 `ui.*` 與 `androidx.compose.*` 引用、`data/parser/` 零 `android.*` 引用（**0 豁免、0 債務**），純資料模型穩定性統一由 `app/compose_stability.conf` 宣告。
2. **UDF 單向資料流與原位排序鐵律**：`MainActivity`、`SnoozeOverlayActivity` 與背景 `BroadcastReceiver` 共用 `AppDatabase` Double-Checked Locking Singleton 與 `ChecklistRepository`；主清單查詢強制 `ORDER BY sortOrder ASC, id DESC`，勾選狀態改變**絕不沉底或改變排序位置**。
3. **純離線與背景安全邊界**：SAF 檔案讀取強制經 `DocumentUriReader`（`2 MB` 上限防 OOM）；`KIND_REMINDER` 與延後採用 `setAlarmClock` 免疫 Doze，背景 Receiver 全程包覆 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK`。
4. **Native `RemoteViews` 直出引擎**：`data/widget/` 嚴禁使用 Jetpack Glance；`RemoteViews.setColorStateList` **僅限 `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` 閘控分支**使用官方 API，禁止反射或無閘控呼叫。
5. **零重組動效與感官回饋解耦**：高頻手勢、捲動與進度動畫下沉至 `graphicsLayer` / `drawBehind` / 自訂 `Layout` Placement，遵守 `LocalReducedMotion`；觸覺（`TactileHaptics` 單一標準波形組）與操作音效（`TactileSounds` 16 語意）開關完全解耦且獨立控制。

---

## 4. 領域、設計系統、多語系與防回歸紅線

| 面向 | 強制紅線（單一權威定義來源） |
| :--- | :--- |
| **純離線權限** | `AndroidManifest.xml` 僅允許 7 項離線權限（`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`WAKE_LOCK`、`VIBRATE`、`RECORD_AUDIO`）與 4 項語音 `<queries>`，**0 `INTERNET`**（詳見 `docs/DATA_CONTRACTS.md` §4）。 |
| **Room 無損升級** | `totalcheck.db`（現行 `v5`）任何 Schema 異動必須撰寫明確 `Migration` 並補單元測試，**嚴禁 `fallbackToDestructiveMigration()`**（詳見 `docs/DATA_CONTRACTS.md` §1）。 |
| **三軌色彩與白名單** | UI 嚴禁硬編碼 `Color(0x<AARRGGBB>)`，一律透過 `MaterialTheme.colorScheme` 語意 Token（僅 `ThemeColorPickerModal.kt` 光譜常數與亮色勾號對比色列為色盤工具白名單；詳見 `docs/DESIGN_SYSTEM.md` §1/§3）。 |
| **三語系 100% 同步** | 所有可見字串須同步寫入 `values`、`values-zh`、`values-b+zh+Hant`（現行各 **423 鍵**：`420 <string> + 3 <string-array>`，0 差集），中文統一採台灣繁體中文慣用語；遇含 `+` 號路徑寫入失敗時，先改 `values-zh/strings.xml` 再以 PowerShell `Copy-Item` 覆蓋 `values-b+zh+Hant/strings.xml`。 |
| **正式 UI 命名唯一標準** | 規劃、溝通與註解提及任何介面元素，一律使用 `docs/COMPONENTS.md` 定義之 **54 項現役正式名稱**（`UI-01`～`UI-50`，已退役 `UI-47` 除外）。 |
| **靜態守門機檢** | 提交前必須通過 `scripts/verify-guards.ps1` 全部檢核項（規則與白名單定義於 `docs/DESIGN_SYSTEM.md` §3.2）。 |

---

## 5. 開發工作流、驗證門檻與文檔職責

1. **單一總驗證指令（本地變更程式碼後必跑）**：
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
   .\gradlew testDebugUnitTest
   ```
   *(實測基準：`96 tests, 0 failures`；Windows 11 PowerShell 下 Gradle 一律使用 `.\gradlew`；若修改 `androidTest/` 或核心 `testTag`，須加跑 `.\gradlew assembleDebugAndroidTest`)*
2. **實機部署與驗證邊界（強制）**：
   - 有連線實機時，本地修改程式碼後僅執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity`，隨即交由使用者於實機手動體驗。
   - 未連線實機時，略過 `installDebug` 與 `adb` 啟動，改走 §5.4 建置 Release APK 上傳 Google Drive 供下載實測。
   - **嚴禁 Agent 自行執行** `android screen`、`android layout` 或任何 UI 自動化點擊腳本。
3. **依賴與機密凍結**：
   - 未經使用者明確核准，**嚴禁新增任何第三方依賴**至 `gradle/libs.versions.toml` 或 `app/build.gradle.kts`。
   - Release 簽名僅由未追蹤之 `keystore.properties` 讀取；嚴禁修改 `debug.keystore` 或提交任何金鑰／明文密碼。
4. **Release APK 雲端分發（僅本地 Antigravity 適用）**：
   - 產出 `app-release.apk` 更名為 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk` 上傳至 **`Google Drive 根目錄/文件/`**；該目錄中符合 `TotalCheck-*.apk` 之檔案**僅保留最新 3 份**，其餘移至垃圾桶（Trash）。
5. **雙端檔案寫入邊界、AI Studio 協作慣例與 Milestone 收尾**：
   - **本地 Agent**：負責根目錄組態、Gradle、`app/compose_stability.conf`、`.gitignore`、`scripts/`、`CHANGELOG.md`、`PROJECT_STATE.md`、驗證與 Git 操作。
   - **AI Studio**：聚焦 `app/src/` 與 `docs/`（排除 `docs/archive/`），**嚴禁觸碰** `keystore.properties`、`app/build.gradle.kts`、`app/compose_stability.conf` 或建立任何 Web 檔案。
   - **AI Studio 中繼慣例**：預設開啟新視窗、Plan 規劃 → Max Mode 實作（預設 `4 Neon`，配額不足時切換備援模型）；明確技術題由本機 Agent 直接答覆，僅產品／設計歧義才經 `/grill-me` 提問；回流嚴守最新 commit 差異白名單（腳本與排錯細節見 `docs/PLAYBOOKS.md` SOP 4）。
   - 每個里程碑或版本收尾須同步更新 `PROJECT_STATE.md`、`CHANGELOG.md` 與受影響之 `docs/*.md`（詳見 `docs/PLAYBOOKS.md` SOP 5）。
   - 於無本機 ADB／Gradle 工具鏈之雲端 AI Studio 環境執行時，實機安裝、Gradle 實跑與 Google Drive 上傳自然豁免，統一由本地回流後執行總驗證。

---

## 6. Git、分支治理與發版規則

- **雙遠端嚴格邊界**：
  - `origin`（`https://github.com/Cool-Chi/total-check.git`）：主開發儲存庫，保有完整語意化版本與 Tag 歷史。
  - `aistudio`（`https://github.com/cool-chi/total-check-aistudio.git`）：AI Studio **唯讀拉取來源（嚴禁 `git push` 至 `aistudio`，嚴禁直接 `git merge`）**；所有中繼操作一律透過全域 `aistudio-plan-relay` Skill（`C:\Users\weiqi\.gemini\config\skills\aistudio-plan-relay\SKILL.md`）與根目錄 `.aistudio-relay.json` 執行白名單拉取。
- **分支策略（對齊 `git-workflow-and-versioning` Skill）**：
  - **Minor / Major（`vX.Y.0`）**：切 `feat/vX.Y-<topic>` 分支開發，驗收後以 `--no-ff` 合併回 `main`。
  - **小修（1–2 commits）**：可直接提交至 `main`。
  - **大規模修補或重構（`>= 3` commits）**：切 `fix/<topic>` 或 `refactor/<topic>` 分支，驗收後以 `--no-ff` 合併回 `main`。
- **Minor / Major 發版與 `CHANGELOG.md` 規則**：
  - 自 `v1.0.0` 起，推送 `vX.Y.0` Tag 至 `origin` 後由 **GitHub Actions（`.github/workflows/release.yml`）** 自動完成驗證、簽名建置與 GitHub Release 發佈（本機無須安裝 `gh` CLI，詳見 `docs/PLAYBOOKS.md` SOP 5）。
  - 本地 Agent 負責：四處版號同步、本地總驗證與簽名建置、完成 §5.4 雲端分發，以及執行 `origin` 的兩段式推送（先推 `main`、再推 `vX.Y.0` Tag）。
- **四處版號強制同步契約與推送紀律**：
  - 採 Conventional Commits 原子提交（顯式指定路徑，嚴禁混入 `.kotlin/`、`.bridge_tmp/` 或暫存檔）。
  - 打任何 Annotated Tag `vX.Y.Z` 前，**必須同步更新以下四處**：
    1. `app/build.gradle.kts`（`versionName` 與遞增 `versionCode`）
    2. `PROJECT_STATE.md`（頂部 Metadata 與里程碑表）
    3. `CHANGELOG.md`（對應 `## [X.Y.Z] - YYYY-MM-DD` 條目）
    4. Git Annotated Tag（`git tag -a vX.Y.Z`）
  - **推送紀律**：預設不主動 `git push`，待使用者明確指示再推送至 `origin`；獲得授權推送多個 Tag 時，採「先推分支、再單獨推 Tag」兩段式推送。
