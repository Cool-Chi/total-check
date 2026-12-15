# TotalCheck（隨身清點板）

100% 純離線、單頁極速清點且具備高觸感物理動效的原生 Android 隨身檢查板（`com.example.totalcheck`）。

## 1. 專案快照
- **當前版本**：`v0.33.0`（`versionCode = 29`）
- **純離線權限**：僅宣告 7 項純離線權限（`0 INTERNET`、`0` 雲端帳號或遙測）
- **核心體驗**：單頁觸感膠囊卡片、原地勾選不沉底、雙層標籤、離線語音快速新增、精準鬧鐘與免開主程式單手刻度延後浮層（`SnoozeOverlayActivity`）、短促段落感觸覺與純離線 16 語意操作音效
- **技術棧**：Kotlin + Jetpack Compose（Material 3 三軌色彩系統、自訂零重組 `Layout` 與物理彈簧動效）
- **資料持久化**：Room Database（`version = 5`，無損遷移 `MIGRATION_1_2`～`4_5`）+ Preferences DataStore + 全量 JSON 備份還原
- **桌面小工具**：原生 `DirectWidgetRenderer`（`RemoteViews`）雙形態桌面小工具（**網格桌面小工具** `2x2+` 與 **計數條桌面小工具** `2x1~4x1`，依 `appWidgetId` 隔離狀態並即時雙向同步）
- **目標平台**：Android 8.0 ～ Android 17（`minSdk = 26` / `targetSdk = 36` / `compileSdk = 36`，JVM 17）

## 2. 簽名金鑰設定
Release 金鑰（`*.jks`）與 `keystore.properties` **不納入版本控制**。本地建置 Release APK 前，請複製 `keystore.properties.example` 為 `keystore.properties` 並填入本機金鑰路徑與密碼。

## 3. 專案文件索引

| 文件路徑 | 角色定位 | 適用查詢場景 |
| :--- | :--- | :--- |
| [AGENTS.md](AGENTS.md) | **專案治理憲法與路由表** | 查閱按需讀取路由、架構鐵律、防回歸紅線與開發工作流 |
| [PROJECT_STATE.md](PROJECT_STATE.md) | **專案現況、里程碑與檔案索引** | 查閱 `v0.33.0` 現況、M0～M12 里程碑、72 支 `.kt` 索引與預留掛鉤 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | **系統架構與分層邊界** | 查閱單模組 Package 依賴矩陣、UDF 資料流與背景安全邊界 |
| [docs/DATA_CONTRACTS.md](docs/DATA_CONTRACTS.md) | **資料契約與系統邊界** | 查閱 Room `v5` 綱要、DataStore 鍵值、Broadcast / Intent 與 7 項權限清單 |
| [docs/DECISIONS.md](docs/DECISIONS.md) | **架構決策紀錄（ADR）** | 查閱核心技術選型背景與已定案決策（`ADR-01`～`ADR-12`） |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | **設計系統、感官回饋與靜態守門** | 查閱三軌色彩、雙層感官引擎、三語系規範與 `verify-guards.ps1` 規則 |
| [docs/COMPONENTS.md](docs/COMPONENTS.md) | **54 項現役 UI 元件正式命名表** | 對照 `UI-01`～`UI-50`（扣除已退役 `UI-47`）正式名稱、原始檔與 `testTag` |
| [docs/PLAYBOOKS.md](docs/PLAYBOOKS.md) | **標準作業程序（SOP）** | 查閱多語系同步、資料庫遷移、Widget 變更、AI Studio 中繼與發版收尾 |
| [docs/skills/README.md](docs/skills/README.md) | **Compose 物理動效技能庫** | 查閱可跨專案複用之零重組物理動效 `SKILL.md` |
| [docs/SOUND_EFFECTS_GUIDE.md](docs/SOUND_EFFECTS_GUIDE.md) | **操作音效客製指南** | 查閱 `[HOOK-06]` 16 語意合成音效與 `res/raw` 覆蓋方式 |
