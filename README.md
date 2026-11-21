# TotalCheck（隨身清點板）

純本地離線、極速清點且具備高觸感物理動效的單頁工具檢查板 Android App（`com.example.totalcheck`）。

## 1. 專案快照
- **當前版本**：`v0.23.0`（`versionCode = 12`）
- **技術棧**：Kotlin + Jetpack Compose（Material 3 雙軌色彩引擎、自訂零重組 `Layout` 與物理彈簧動效）
- **資料持久化**：Room Database（`version = 4`，無損遷移 `MIGRATION_1_2`～`3_4`）+ Preferences DataStore
- **桌面小工具**：原生 `DirectWidgetRenderer` 雙形態桌面小工具（**網格桌面小工具** `2x2+` 與 **計數條桌面小工具** `2x1~4x1`，依 `appWidgetId` 隔離狀態並即時雙向同步）
- **目標平台**：Android 8.0 ～ Android 17（`minSdk = 26` / `targetSdk = 36` / `compileSdk = 36`，JDK 21 / JVM 17）

## 2. 簽名金鑰設定
Release 金鑰（`*.jks`）與 `keystore.properties` **不納入版本控制**。本地建置 Release APK 前，請複製 `keystore.properties.example` 為 `keystore.properties` 並填入本機金鑰路徑與密碼。

## 3. 基準文件導覽（AI 索引架構）

| 文件路徑 | 角色定位 | 適用查詢場景 |
| :--- | :--- | :--- |
| [AGENT.md](AGENT.md) | **AI 開發憲法與路由表** | 查閱 10 條硬性開發紅線（`[RULE-01..10]`）與任務文件路由 |
| [HANDOFF.md](HANDOFF.md) | **專案交接地圖與程式碼索引** | 查閱 47 支 `.kt` 檔案符號職責、UI 階層樹與 8 條踩坑不變量（`[INV-01..08]`） |
| [docs/COMPONENTS.md](docs/COMPONENTS.md) | **52 項 UI 元件正式命名表** | 對照 `UI-01`～`UI-49` 正式名稱、所在原始檔、Composable 與 `testTag` |
| [SPEC.md](SPEC.md) | **系統規格、Schema 與動效契約** | 查閱 Room `v4` 綱要、DataStore 鍵值、Broadcast/Intent 註冊表與 11 大動效契約 |
| [docs/skills/README.md](docs/skills/README.md) | **18 項 Compose 物理動效技能庫** | 查閱可跨專案複用之零重組物理動效 `SKILL.md`（`#1`～`#18`） |
| [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md) | **性能與潛在問題待修復清單** | 查閱 `v0.23.0` 全面審查之 `PERF` / `BUG` / `DUP` / `CLEAN` 待辦項目 |
| [Milestone.md](Milestone.md) | **版本里程碑與路線圖** | 查閱 `v0.0.1`～`v0.23.0` 演進紀錄與 M10 - Part 3+ 擴充規劃 |
| [WORKFLOW.md](WORKFLOW.md) | **環境與指令工作流手冊** | 查閱 Gradle / ADB 指令、打包流程與常見問題排解 |
