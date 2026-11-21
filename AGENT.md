# TotalCheck — AI Agent 開發憲法與路由索引 (`AGENT.md`)

> **當前基準版本**：`v0.23.0`（`versionCode = 12`，Room `v4`，52 項正式 UI 元件，18 項動效 Skills）

## 1. AI 文件路由表 (`[DOC-ROUTER]`)

AI Agent 接手任務時，請依任務類型精準調閱對應基準文檔（避免全量盲讀）：

| 任務類型 | 必讀文檔與錨點 | 核心內容 |
| :--- | :--- | :--- |
| **新對話啟動 / 全景定位** | [HANDOFF.md](HANDOFF.md) | 專案快照、UI 階層樹、47 支 `.kt` 檔案符號索引、`[INV-01..08]` 踩坑不變量 |
| **UI 元件定位 / 命名對齊** | [docs/COMPONENTS.md](docs/COMPONENTS.md) | `UI-01`～`UI-49`（共 **52 項**）正式名稱 → 所在 `.kt` 檔、Composable 與 `testTag` |
| **資料結構 / IPC / 動效規格** | [SPEC.md](SPEC.md) | Room `v4` Schema、DataStore 鍵值表、Broadcast/Intent 註冊表、`[SPEC-MOTION-01..11]` |
| **可複用物理動效實作** | [docs/skills/README.md](docs/skills/README.md) | `#1`～`#18` Jetpack Compose 零重組物理動效 `SKILL.md` 與數學參數 |
| **待修復問題 / 效能優化** | [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md) | `PERF-01..05`、`BUG-01..06`、`DUP-01..04`、`CLEAN-01..04` 審查清單 |
| **版本歷史 / 待辦路線圖** | [Milestone.md](Milestone.md) | `v0.0.1`～`v0.23.0`（M0～M10 Part 2）里程碑摘要與 M10 Part 3+ 待辦 |
| **環境指令 / 建置排錯** | [WORKFLOW.md](WORKFLOW.md) | Windows 11 PowerShell / Gradle / ADB / Keystore 設定與常見問題排解 |

---

## 2. 硬性開發紅線 (`[RULE-01]` ~ `[RULE-10]`)

| 編號 | 規範名稱 | 強制約束內容 |
| :--- | :--- | :--- |
| `RULE-01` | **100% 純離線架構** | `AndroidManifest.xml` **嚴禁**宣告 `android.permission.INTERNET` 或引入網路套件。僅允許宣告 `POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`VIBRATE`。 |
| `RULE-02` | **實機部署與驗證邊界** | Windows 11 PowerShell 下所有 Gradle 指令須使用 `.\gradlew`。修改程式碼後僅執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity`；**嚴禁**自行呼叫 `android screen`、`android layout` 或任何 UI 自動化點擊測試，統一交由使用者手動驗證。 |
| `RULE-03` | **雲端硬碟 APK 分發**<br>*(僅 Antigravity 適用)* | 需提供正式測試版時，執行 `.\gradlew :app:assembleRelease` 產出 `app/build/outputs/apk/release/app-release.apk`，更名為 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk` 並以 `gdrive` 上傳至 Google Drive 根目錄；檢查根目錄符合 `TotalCheck-*.apk` 之檔案，**僅保留最新 3 份**，較舊版本移至垃圾桶（Trash）。 |
| `RULE-04` | **金鑰與機密隔離** | Release 簽名統一由根目錄未追蹤之 `keystore.properties` 讀取；**嚴禁**修改 `debug.keystore` 或於任何 Git 追蹤檔案中寫入明文密碼／金鑰路徑。 |
| `RULE-05` | **Room 無損遷移與單例** | `AppDatabase`（目前 `version = 4`）須維持 Double-Checked Locking Singleton；任何 Schema 變更必須撰寫明確 `Migration`（如 `MIGRATION_4_5`），**嚴禁**使用 `fallbackToDestructiveMigration()`。 |
| `RULE-06` | **Widget 原生直出引擎** | `data/widget/` 統一由 `DirectWidgetRenderer`（原生 `RemoteViews` XML）與 `WidgetThemePalette` 渲染；**嚴禁**引入 Jetpack Glance 或呼叫 `setColorStateList` 反射方法。 |
| `RULE-07` | **零重組物理動效管線** | 預設採用 `spring(dampingRatio = 0.8f, stiffness = 380f)` 並遵守 `LocalReducedMotion`；高頻捲動、手勢與進度動畫須下沉至 `graphicsLayer`、`drawBehind` / `drawWithContent` 或自訂 `Layout` Placement 階段，禁止於滑動每幀寫入 Composition 狀態。 |
| `RULE-08` | **三語系台灣繁中同步** | 所有可見字串須定義於 `res/values/strings.xml`、`values-zh/strings.xml`、`values-b+zh+Hant/strings.xml`（鍵值集合 100% 同步，中文統一採用台灣繁體中文慣用語，嚴禁硬編碼或簡體字）。 |
| `RULE-09` | **正式 UI 命名唯一標準** | 與使用者溝通、撰寫規劃或註解時，一律使用 [docs/COMPONENTS.md](docs/COMPONENTS.md) 定義之 **52 項正式名稱**。 |
| `RULE-10` | **原子 Commit 與版號同步** | 依 `git-workflow-and-versioning` 執行原子化提交（不可混入 `.kotlin/` 等暫存檔）；打新版本 Tag `vX.Y.Z` 前，**必須同步更新 `app/build.gradle.kts` 之 `versionName`、`versionCode` 與 `Milestone.md`**。 |
