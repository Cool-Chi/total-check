# TotalCheck — AI Agent 開發規範 (AGENT.md)

## 1. 專案身份與真相來源 (Source of Truth)
- **專案名稱**：TotalCheck（純本地離線工具清點板 Android App）
- **套件名稱**：`com.example.totalcheck`
- **必讀基準**：每次開啟新對話或執行任務前，必須優先閱讀 `HANDOFF.md`（專案交接地圖與開發紅線），並對齊 `docs/COMPONENTS.md`（已核對定案之 49 項 UI 元件正式命名，後續溝通與規格敘述一律以該表正式名稱為唯一標準）、`SPEC.md`（功能與動效規格）、`Milestone.md`（當前進度與 M10+ 待辦目標）與 `WORKFLOW.md`（環境與工具鏈）。若存在互動動效需求，必須查閱 `docs/advanced-interaction-design/SKILL.md` 或使用者提供的動效規範。
- **模型協作原則**：日常 UI 元件、CRUD 邏輯、系統廣播排程與編譯驗證由主力模型快速推進；涉及複雜手勢軌跡、自訂 `clipPath` 遮罩或跨進程同步時，需嚴格遵守物理數學邊界，不允許使用簡陋的固定時間線性動畫敷衍。

## 2. 開發環境與部署驗證邊界 (Windows 11 + Pixel 7)
- **終端機環境**：Windows 11 PowerShell，所有 Gradle 指令必須使用 `.\gradlew` 格式。
- **最高優先級約束 — 部署與驗證邊界**：每次修改程式碼後，Agent 僅執行以下兩項指令將應用部署至實機並結束任務，**嚴禁自行呼叫 `android screen`、`android layout` 或任何 UI 自動化點擊/輸入測試**，統一交由使用者在側邊欄鏡像螢幕手動驗證：
  1. `.\gradlew :app:installDebug` 編譯並安裝至實機。
  2. `adb shell am start -n com.example.totalcheck/.MainActivity` 啟動應用。
- **雲端硬碟 APK 分發與保留策略（僅 Antigravity 開發適用）**：需要提供使用者可安裝測試之正式發行版時，編譯已簽章 Release APK（`.\gradlew :app:assembleRelease`，產物位於 `app/build/outputs/apk/release/app-release.apk`），更名為 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk` 並透過 `gdrive` 上傳至使用者 Google Drive 根目錄；每次上傳後檢查根目錄中符合 `TotalCheck-*.apk` 的檔案，僅保留最新 **3** 份，其餘較舊版本移至垃圾桶（Trash）。

## 3. 技術棧與開發紅線 (Hard Constraints)
1. **純離線架構**：`AndroidManifest.xml` **嚴禁**宣告 `android.permission.INTERNET` 或引入任何網路請求套件。M9 智慧提醒系統僅允許宣告本地排程與通知所需之系統權限（`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`VIBRATE`）。
2. **原生 Material 3 + Direct RemoteViews 雙引擎**：主程式介面全部使用 `androidx.compose.material3` 與自訂 `Layout` 實作，不等待外部 Figma 設計稿；桌面小工具（`data/widget/`）統一使用原生 `DirectWidgetRenderer`（`RemoteViews` XML）直出渲染，嚴禁混入 Jetpack Glance 套件或呼叫 `setColorStateList` 反射方法。
3. **API 36/37 全螢幕與系統權限適配**：`minSdk = 26`、`targetSdk = 36`，實機測試為 Android 17 (API 37)。`MainActivity` 必須啟用 `enableEdgeToEdge()`，並正確處理 `WindowInsets`（狀態列、導覽列與 `WindowInsets.ime` 升降/遮罩）；同時須妥善處理 Android 13+ `POST_NOTIFICATIONS` 動態權限請求，以及 Android 12+ `AlarmManager.canScheduleExactAlarms()` 精準鬧鐘檢查與平滑降級。
4. **雙軌色彩引擎**：主程式與桌面小工具必須同時支援「預設精調亮/暗色盤（適配 HyperOS）」與「原生 Material 3 Dynamic Color 切換開關」，禁止寫死單一顏色值（如 `Color.Black` / `Color.White`）。
5. **物理動效與零重組管線基準**：優先使用 `spring(dampingRatio = 0.8f, stiffness = 380f)` 物理彈簧模型，並尊重系統無障礙動畫縮放設定（`rememberReducedMotion()`）；高頻率捲動與手勢動畫應下沉至 `graphicsLayer`、`drawBehind` / `drawWithContent` 或自訂 `Layout`（如 `StackedCardScrollLayout`、`ExpandingChecklistTabBar`），避免於滑動幀觸發 Composition 重組。
6. **資料庫防鎖死與無損升級**：`AppDatabase` 必須實作 Singleton 模式，並透過單一 `ChecklistRepository` 存取（確保主程式、桌面 Widget 與通知 `BroadcastReceiver` 跨進程讀寫不發生 Lock 衝突）；目前資料庫為 `version = 4`（含 `MIGRATION_1_2`～`MIGRATION_3_4`），後續升級資料庫版本時，必須提供無損遷移（`AutoMigration` 或明確的 `Migration` SQL），嚴禁使用 `fallbackToDestructiveMigration()` 清空使用者既有清單資料。
7. **多語系資源管理**：所有介面文案、通知頻道與動作名稱、種子資料及無障礙描述統一透過 `res/values/strings.xml`、`res/values-b+zh+Hant/strings.xml` 與 `res/values-zh/strings.xml` 管理，嚴禁於 Composable 或通知建構器中硬編碼顯示字串。

## 4. 安全與版本控制規範
- **金鑰隔離**：`app/build.gradle.kts` 必須從根目錄的 `keystore.properties` 讀取 Release 簽名設定，**嚴禁**在任何追蹤檔案中寫入明文密碼或金鑰路徑。
- **Git 版控紀律**：每次完成任務修改並通過編譯安裝後，Agent 應直接呼叫本地 `git-workflow-and-versioning` Skill（`C:\Users\weiqi\.gemini\config\skills\git-workflow-and-versioning\SKILL.md`）執行原子化提交（Atomic Commit）並打上對應版本 Tag。
- **版本號同步規則**：每次執行 Git Commit 與標記新版本 Tag（如 `vX.Y.Z`）之前，**必須先同步更新 `app/build.gradle.kts` 中的 `versionName = "X.Y.Z"` 並遞增 `versionCode`**，將 `build.gradle.kts` 納入同一次 Commit 中，確保安裝至手機的 APK 版本號與 Git Tag 永遠一致。
