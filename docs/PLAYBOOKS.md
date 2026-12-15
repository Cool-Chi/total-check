# TotalCheck — 實戰標準作業劇本（`docs/PLAYBOOKS.md`）

> **基準版本**：`v0.33.0`（`versionCode = 29`）｜所有高頻開發、遷移、協作與發版流程統一依本文件清單逐項核對執行。

---

## SOP 1：新增／修改 UI 元件或互動動效

- [ ] **定位元件與不變量**：先查閱 `docs/COMPONENTS.md` 確認對應之正式元件名稱（`UI-01`～`UI-50`）與原始檔，並核對 `docs/DECISIONS.md` 確認不觸犯既有防回歸紅線（如 `ADR-05`～`ADR-09`）。
- [ ] **套用設計系統與零重組管線**：
  - 所有色彩一律透過 `MaterialTheme.colorScheme` 語意 Token（參考 `docs/DESIGN_SYSTEM.md` §1），嚴禁硬編碼 `Color(0x<AARRGGBB>)`。
  - 互動按鈕統一使用 `SlideOutCancelModifier` / `Tactile*` 原語；若有自訂 `.drawBehind`/`.background`，務必將 `.slideOutCancelClickable` 置於繪製層之前。
  - 若涉及高頻手勢、捲動或進度動畫，先查 `docs/skills/README.md`，將動畫值讀取下沉至 `graphicsLayer` / `drawBehind` / `Layout` Placement，並實作 `LocalReducedMotion` 降級。
  - 若需加入觸覺或操作音效，僅呼叫既有 `TactileHaptics` / `TactileSounds` 語意方法，保持兩者開關完全解耦。
- [ ] **同步三語系字串（100% 對齊）**：
  - 新增或修改任何可見文案時，同步更新 `values/strings.xml`（英文）與 `values-zh/strings.xml`（台灣繁體中文慣用語）。
  - 若工具不支援含 `+` 號目錄，以 PowerShell 同步第三份資源：
    ```powershell
    Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force
    ```
- [ ] **更新基準文檔**：若新增或變更正式元件行為、卡片結構或 `testTag`，同步修訂 `docs/COMPONENTS.md`。
- [ ] **執行靜態守門與單元測試**：
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
  .\gradlew testDebugUnitTest
  ```
- [ ] **實機部署交接（僅本地適用）**：執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity` 後即交由使用者手動體驗（嚴禁 Agent 執行任何 UI 自動化點擊）。

---

## SOP 2：新增資料欄位或 Room Schema 遷移

- [ ] **設計無損 Schema 變更**：
  - 於 `data/local/*Entity.kt` 新增欄位或索引時，遞增 `AppDatabase` `@Database(version = N)`，並撰寫明確之 `MIGRATION_<N-1>_<N>` 掛入 `addMigrations` 鏈；**嚴禁使用 `fallbackToDestructiveMigration()`**。
  - 若新增偏好鍵至 `UserPreferencesRepository.kt`，先確認該偏好是否屬裝置相依（如語音引擎元件須排除於全量備份）。
- [ ] **維持查詢與備份契約**：
  - 檢查 `ChecklistDao` 任何查詢均維持主列表 `ORDER BY sortOrder ASC, id DESC` 原位排序不沉底（`ADR-01`）。
  - 若跨表多步驟寫入，於 `ChecklistRepository` 以 `database.withTransaction` 包覆並補寫對應 `ItemStatusLogEntity` 與小工具刷新。
  - 同步擴充 `AppBackupCodec`（與必要時之 `ChecklistTransferCodec`），確保讀取舊版 JSON 缺省欄位可平滑降級且不拋出例外。
- [ ] **檢查分層邊界**：確認未在 `data/` 新增對 `ui.*` 或 `androidx.compose.*` 的反向依賴，且純編解碼器（`data/parser/`）維持零 `android.*` 依賴。
- [ ] **補齊單元測試與更新契約文檔**：
  - 於 `MainScreenViewModelTest.kt` 補上新欄位序列化、舊版 JSON 相容與核心領域邏輯測試。
  - 同步更新 `docs/DATA_CONTRACTS.md`（Room 表結構／遷移鏈／DataStore 鍵表／JSON 契約）。
- [ ] **執行總驗證**：跑通 `verify-guards.ps1` 與 `.\gradlew testDebugUnitTest`。

---

## SOP 3：新增／調整桌面小工具或提醒排程

- [ ] **遵守原生小工具紅線（`ADR-02`）**：
  - 桌面小工具一律透過 `DirectWidgetRenderer` 原生 `RemoteViews` XML 與 `WidgetThemePalette` 渲染，**嚴禁導入 Jetpack Glance**。
  - 呼叫 `RemoteViews.setColorStateList` **必須包覆於 `if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)` 官方 API 閘控分支**，API 26–30 改以靜態 Drawable 與 `TotalCheckWidgetViewsService` 回退。
  - 確認所有小工具偏好鍵嚴格按 `appWidgetId` 隔離（`widget_selected_checklist_<id>` / `widget_show_unchecked_<id>`），`RequestCode` 歸入 `10_000`～`90_000` 區段不碰撞。
  - 確認異動均透過 `WidgetSyncManager`（零小工具快速跳過、`45ms` 防抖、`260ms` 水波紋延遲）同步，且小工具勾選／重置皆寫入 `ItemStatusLogEntity`。
- [ ] **遵守離線提醒與安全閉環紅線（`ADR-11`～`ADR-13`）**：
  - `KIND_REMINDER` 與延後維持 `setAlarmClock` 免疫 Doze，`KIND_AUTO_RESTORE` 維持 `setExactAndAllowWhileIdle` 靜默復原，嚴禁讓自動復原發送通知或點亮小工具鈴鐺。
  - `ReminderBroadcastReceiver` 與 `ReminderBootReceiver` 內所有非同步作業均須受 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 保護，並於 `finally` 釋放喚醒鎖與呼叫 `pendingResult.finish()`。
  - 通知三鍵 Direct Actions 須維持短文案防截斷；啟動透明浮層（`UI-50`）**強制使用 `PendingIntent.getActivity`**，並確保唯有 `scheduleSnooze` 成功後方清除原通知。
- [ ] **同步契約與部署驗證**：
  - 若新增 Action / Extra / URI / `RequestCode`，立即登記於 `docs/DATA_CONTRACTS.md` §4。
  - 本地安裝更新後，若修改了小工具 XML 佈局，提醒使用者於桌面移除重拉或觸發一次清單勾選以刷新實例，並執行總驗證。

---

## SOP 4：AI Studio 雙遠端中繼協作 SOP（Opt-in Only）

> 僅在使用者明確啟動 AI Studio 跨平台委派時使用；日常本地開發不自動觸發。開工前先確認 `aistudio/main` 基底已與本地對齊。

- [ ] **Stage 0 — 啟動 Edge CDP 與校準 Selector（首次或頁面改版時）**：
  - 以 `--remote-debugging-port=9222` 開啟專屬 Microsoft Edge 並停留在目標 AI Studio App 分頁（`AISTUDIO_EDGE_USER_DATA_DIR` 可依環境設定，不硬編碼個人路徑）。
  - 執行 Selector 校準確認輸入框、送出鈕、模式選單與 GitHub 同步鈕命中：
    ```powershell
    python scripts/aistudio_bridge.py --inspect
    ```
- [ ] **Stage 1 & 2 — Plan 模式委派與澄清問答（`--mode plan --no-sync`）**：
  - 將任務需求（引用 `docs/COMPONENTS.md` 正式名稱與 `AGENTS.md` 約束）寫入 `.bridge_tmp/prompt.md`（已列入 `.gitignore`），送出規劃並將完整回覆落地至 `.bridge_tmp/last_reply.md`：
    ```powershell
    python scripts/aistudio_bridge.py --mode plan --no-sync --prompt-file .bridge_tmp/prompt.md --output-file .bridge_tmp/last_reply.md
    ```
  - 彙整 AI Studio 的計畫與問題向使用者確認，必要時將答覆寫入 `.bridge_tmp/reply.md` 再次以 `--mode plan --no-sync` 往返，直到使用者明確核准實作。
- [ ] **Stage 3 — Default 模式實作與觸發 GitHub Sync（`--mode default --no-wait-push`）**：
  - 切回 `default` 模式送出核准執行檔，完成後自動點擊 GitHub 同步鈕（回傳 Exit Code `10` 不阻塞終端機）：
    ```powershell
    python scripts/aistudio_bridge.py --mode default --no-wait-push --prompt-file .bridge_tmp/exec.md --output-file .bridge_tmp/last_reply.md
    ```
  - 如需單獨重觸發同步按鈕而不重送 Prompt，執行 `python scripts/aistudio_bridge.py --sync-only --no-wait-push`。
- [ ] **Stage 4 — `aistudio/main` 無關歷史白名單安全回流與本地驗收**：
  - 確認使用者已於 Edge 完成 Push 且本地工作區乾淨後，執行白名單回流（**嚴禁直接 `git merge`**；目標白名單為 `app/src/`、`docs/`、`AGENTS.md`、`PROJECT_STATE.md`，並硬性封鎖 `keystore.properties`、`local.properties`、`.git/` 與金鑰檔）：
    ```powershell
    powershell -ExecutionPolicy Bypass -File scripts/sync_from_aistudio.ps1
    ```
  - 僅在該次任務明確核准 Gradle 變更時才加 `-IncludeGradle`；需覆寫本地未提交內容才加 `-Force`。
  - 檢視 `git status -s` 與 `git diff --stat`，確認無 Web 污染檔或非預期刪除，接著執行總驗證指令（`verify-guards.ps1` + `.\gradlew testDebugUnitTest`）與實機 `installDebug` 驗收。

---

## SOP 5：里程碑收尾、打標與 Release APK 分發 SOP

- [ ] **版號與基準文檔同步**：
  - 更新 `app/build.gradle.kts` 之 `versionCode`（嚴格遞增）與 `versionName`（語意化版號 `X.Y.Z`）。
  - 更新 `PROJECT_STATE.md`（頂部版本與日期、里程碑總覽、72+ 檔案索引異動與 Next Actions）以及該次異動觸及之 `docs/*.md`（`COMPONENTS.md`、`DATA_CONTRACTS.md`、`ARCHITECTURE.md`、`DECISIONS.md`）。
- [ ] **執行收尾總驗證**：
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
  .\gradlew testDebugUnitTest
  ```
- [ ] **分支合併與打標（依 `git-workflow-and-versioning` Skill）**：
  - 檢查 `git status` 確認無 `.kotlin/`、`.bridge_tmp/` 或未追蹤暫存檔。
  - 若為 Minor/Major（`feat/vX.Y-<topic>`）或大規模修補重構（`fix/<topic>`、`refactor/<topic>`，`>= 3` commits），以 `git merge --no-ff` 合併回 `main`；小修（1–2 commits）採原子 Conventional Commit 直提 `main`。
  - 建立 Annotated Tag：`git tag -a vX.Y.Z -m "Release vX.Y.Z: <摘要>"`。
  - **預設不主動 `git push`**，待使用者明確指示後再推送分支與標籤至 `origin`。
- [ ] **編譯簽章 Release APK（僅本地適用）**：
  - 確認根目錄未追蹤之 `keystore.properties` 已依 `keystore.properties.example` 設定（如 `storeFile=C:/Users/<USER>/<your-release-key>.jks`，嚴禁提交金鑰或明文密碼）。
  - 執行 `.\gradlew :app:assembleRelease` 產出啟用 R8 與資源壓縮之 `app/build/outputs/apk/release/app-release.apk`。
- [ ] **Google Drive APK 分發與數量控管（僅本地 Antigravity 適用）**：
  - 將產出檔更名為 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk` 並透過 `gdrive` 上傳至 Google Drive 根目錄。
  - 檢視根目錄所有符合 `TotalCheck-*.apk` 之檔案，**僅保留最新 3 份**，較舊版本移至垃圾桶（Trash）。
