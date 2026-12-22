# TotalCheck — 實戰標準作業劇本（`docs/PLAYBOOKS.md`）

> 所有高頻開發、遷移、協作與發版流程統一依本文件清單逐項核對執行。

---

## SOP 1：新增／修改 UI 元件或互動動效

- [ ] **定位元件與不變量**:先查閱 `docs/COMPONENTS.md` 確認對應之正式元件名稱(`UI-01`～`UI-50`)與原始檔,並核對 `docs/DECISIONS.md` 確認不觸犯既有防回歸紅線(如 `ADR-005`～`ADR-009`).
- [ ] **套用設計系統與零重組管線**：
  - 所有色彩一律透過 `MaterialTheme.colorScheme` 語意 Token（參考 `docs/DESIGN_SYSTEM.md` §1），嚴禁硬編碼 `Color(0x<AARRGGBB>)`。
  - 互動按鈕統一使用 `ui/main/tactile/` 之 `SlideOutCancelModifier` / `Tactile*` 原語；若有自訂 `.drawBehind`/`.background`，務必將 `.slideOutCancelClickable` 置於繪製層之前。
  - 若涉及高頻手勢、捲動或進度動畫，先查 `docs/skills/README.md`，將動畫值讀取下沉至 `graphicsLayer` / `drawBehind` / `Layout` Placement，並實作 `LocalReducedMotion` 降級。
  - 若需加入觸覺或操作音效，僅呼叫 `ui/main/tactile/` 之既有 `TactileHaptics` / `TactileSounds` 語意方法，保持兩者開關完全解耦。
- [ ] **同步三語系字串（100% 對齊）**：
  - 新增或修改任何可見文案時，同步更新 `values/strings.xml`（英文）與 `values-zh/strings.xml`（台灣繁體中文慣用語）。
  - 若工具不支援含 `+` 號目錄，以 PowerShell 同步第三份資源：
    ```powershell
    Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force
    ```
- [ ] **更新基準文檔**：若新增或變更正式元件行為、卡片結構或 `testTag`，同步修訂 `docs/COMPONENTS.md`。
- [ ] **執行靜態守門與測試驗證**：
  ```powershell
  powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
  .\gradlew testDebugUnitTest
  ```
  - 若異動 `androidTest/` 或核心 `testTag`，加跑 `.\gradlew assembleDebugAndroidTest` 驗證儀器測試編譯。
- [ ] **實機部署交接（僅本地適用）**：有連線實機時執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity` 後交由使用者手動體驗（嚴禁 Agent 執行任何 UI 自動化點擊）；未連線實機時略過 `adb`，改建置 Release APK 上傳 Google Drive 實測。

---

## SOP 2：新增資料欄位或 Room Schema 遷移

- [ ] **設計無損 Schema 變更**：
  - 於 `data/local/*Entity.kt` 新增欄位或索引時，遞增 `AppDatabase` `@Database(version = N)`，並撰寫明確之 `MIGRATION_<N-1>_<N>` 掛入 `addMigrations` 鏈；**嚴禁使用 `fallbackToDestructiveMigration()`**。
  - 若新增偏好鍵至 `UserPreferencesRepository.kt`，先確認該偏好是否屬裝置相依（如語音引擎元件須排除於全量備份）。
- [ ] **維持查詢與備份契約**：
  - 檢查 `ChecklistDao` 任何查詢均維持主列表 `ORDER BY sortOrder ASC, id DESC` 原位排序不沉底(`ADR-001`).
  - 若跨表多步驟寫入，於 `ChecklistRepository`（或 `ChecklistBackupRepository` / `ReminderRepository`）以 `database.withTransaction` 包覆，所有外部副作用（鬧鐘／通知／小工具刷新）一律於交易提交後觸發。
  - 同步擴充 `AppBackupCodec`（與必要時之 `ChecklistTransferCodec`），確保讀取舊版 JSON 缺省欄位可平滑降級且不拋出例外。
- [ ] **檢查分層邊界**：確認 `data/` 維持 0 筆 `ui.*` / `androidx.compose.*` 依賴（純資料模型穩定性統一登記於 `app/compose_stability.conf`），且純編解碼器（`data/parser/`）維持 0 筆 `android.*` 依賴。
- [ ] **補齊純 JVM 單元測試與更新契約文檔**：
  - 於對應領域測試檔（如 `ParserAndCodecTest.kt`、`ChecklistRepositoryTest.kt`、`TagCatalogTest.kt`）補上新欄位序列化、舊版 JSON 相容與核心領域邏輯測試（強制注入固定 `Clock` / `ZoneId`，零 `Thread.sleep`）。
  - 同步更新 `docs/DATA_CONTRACTS.md`（Room 表結構／遷移鏈／DataStore 鍵表／JSON 契約）。
- [ ] **執行總驗證**：跑通 `verify-guards.ps1` 與 `.\gradlew testDebugUnitTest`。

---

## SOP 3：新增／調整桌面小工具或提醒排程

- [ ] **遵守原生小工具紅線(`ADR-002`)**:
  - 桌面小工具一律透過 `DirectWidgetRenderer` 原生 `RemoteViews` XML 與 `WidgetThemePalette` 渲染，**嚴禁導入 Jetpack Glance**。
  - 呼叫 `RemoteViews.setColorStateList` **必須包覆於 `if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)` 官方 API 閘控分支**，API 26–30 改以靜態 Drawable 與 `TotalCheckWidgetViewsService` 回退。
  - 確認所有小工具偏好鍵嚴格按 `appWidgetId` 隔離（`widget_selected_checklist_<id>` / `widget_show_unchecked_<id>`），`onDeleted` 以 `goAsync()` 清理偏好並搭配孤兒鍵清掃；`PendingIntent` `RequestCode` 統一由 `data/common/PendingIntentRequestCodes.kt` 採無重疊位元位移編碼（`((kind and 0xFF) shl 24) or (id and 0x00FFFFFF)`）。
  - 確認異動均透過 `WidgetSyncManager`（`WidgetSnapshotStore` 單通道序列化與失敗回滾、零小工具快速跳過、`45ms` 防抖、`260ms` 水波紋延遲）同步，且小工具勾選／重置均包入 `withTransaction` 並寫入 `ItemStatusLogEntity`。
- [ ] **遵守離線提醒與安全閉環紅線(`ADR-011`～`ADR-013`)**:
  - `KIND_REMINDER` 與延後維持 `setAlarmClock` 免疫 Doze，`KIND_AUTO_RESTORE` 維持 `setExactAndAllowWhileIdle` 靜默復原，嚴禁讓自動復原發送通知或點亮小工具鈴鐺。
  - `ReminderBroadcastReceiver` 與 `ReminderBootReceiver` 內所有非同步作業均須透過 `BroadcastWakeLock.kt`（`withBroadcastWakeLock`）受 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 保護，並於 `finally` 釋放喚醒鎖與呼叫 `pendingResult.finish()`。
  - 通知三鍵 Direct Actions 須維持短文案防截斷；啟動透明浮層（`UI-50`）**強制使用 `PendingIntent.getActivity`**，並確保唯有 `scheduleSnooze` 成功後方清除原通知。
- [ ] **同步契約與部署驗證**：
  - 若新增 Action / Extra / URI / `RequestCode`，立即登記於 `docs/DATA_CONTRACTS.md` §4。
  - 本地安裝更新後，若修改了小工具 XML 佈局，提醒使用者於桌面移除重拉或觸發一次清單勾選以刷新實例，並執行總驗證。

---

## SOP 4：AI Studio 雙遠端中繼協作 SOP

> 程式碼實作任務預設透過全域 `aistudio-plan-relay` Skill（`C:\Users\weiqi\.gemini\config\skills\aistudio-plan-relay\SKILL.md`）搭配根目錄 `.aistudio-relay.json` 派發至 AI Studio。**雙遠端嚴格邊界**：主遠端 `origin`（`https://github.com/Cool-Chi/total-check.git`）僅常駐 `main` 與 `v*` Tags；同步遠端 `aistudio`（`https://github.com/cool-chi/total-check-aistudio.git`）**僅作唯讀 `git fetch` 來源，嚴禁執行 `git push` 或 `git merge aistudio/main`**。

- [ ] **前置準備 — 檢查配置與建立系統暫存目錄**：
  - 確認根目錄 `.aistudio-relay.json`（已納入 `.gitignore` 之本機未追蹤設定檔）已填妥 TotalCheck 專屬 `appUrl`、`syncWhitelist`（`app/src/`、`docs/`）與 `excludePaths`（本機專屬檔雙重鎖，對齊 `AGENTS.md` §5.3）。
  - 所有 Prompt 與回覆暫存檔統一放置於 `$env:TEMP\totalcheck-relay\`（不汙染專案工作區）。
- [ ] **Stage 0 — Edge CDP 9222 連線與開啟新對話**：
  - 橋接腳本會透過跨行程鎖自動啟動 Edge（`--remote-debugging-port=9222 --user-data-dir="C:\edge-aistudio"`）並定位 `appUrl` 分頁；介面改版時可先執行 `--health-check`。
  - 每一新階段預設先開新視窗並停頓 5 秒再送出 Prompt（避免送出按鈕仍在載入中的競態）；若分頁已處於預設模型（`4 Neon`），省略冗餘 `--model` 參數以避免 tooltip 遮罩攔截點擊：
    ```powershell
    python C:\Users\weiqi\.gemini\config\skills\aistudio-plan-relay\scripts\aistudio_bridge.py --config .aistudio-relay.json --new-chat
    Start-Sleep -Seconds 5
    ```
- [ ] **Stage 1 & 2 — Plan 模式委派與澄清問答（`--mode plan --no-sync`）**：
  - 將需求寫入 `$env:TEMP\totalcheck-relay\prompt.md`（嚴禁 AI Studio 在 Plan 階段改碼），以 Plan 模式送出並擷取回覆至 `$env:TEMP\totalcheck-relay\reply.md`：
    ```powershell
    python C:\Users\weiqi\.gemini\config\skills\aistudio-plan-relay\scripts\aistudio_bridge.py --config .aistudio-relay.json --mode plan --no-sync --prompt-file $env:TEMP\totalcheck-relay\prompt.md --output-file $env:TEMP\totalcheck-relay\reply.md
    ```
  - 若遇到空殼回覆（僅短字元殼層但實際已掛載 QA 面板），以唯讀 CDP 重載該分頁並讀取 `ms-ask-question-curtain` / `.markdown-layout`（切勿點擊 Close 或 Proceed）。
  - **自主審核與 QA 分流原則（對齊 `AGENTS.md` §5.2）**：`<Plan Mode>` 產出之計畫書由本機 Agent 直接審核，若無重大缺失且符合規格與紅線即直接放行進入 `<Max Mode>`；明確的技術實作邊界由本機 Agent 直接答覆續跑，僅涉及規格未定案之重大 UI／互動取捨或產品偏好歧義時，才以 `<= 150` 字精簡摘要透過 `/grill-me`（`ask_question`）請使用者拍板；每次向使用者回報 AI Studio 狀態時必附執行時間（`Ran for ...` / `Worked for ...`）。
- [ ] **Stage 3 — Max Mode 實作與自動 GitHub Sync**：
  - 計畫確認無誤後，切換至 **Max Mode**（預設 `4 Neon`，若觸達每日配額則切換備援模型如 `4 Hydrogen` 續跑）送出核准指令檔（嚴禁直接點擊 Plan 卡片 `Proceed`）：
    ```powershell
    python C:\Users\weiqi\.gemini\config\skills\aistudio-plan-relay\scripts\aistudio_bridge.py --config .aistudio-relay.json --mode max --no-wait-push --prompt-file $env:TEMP\totalcheck-relay\exec.md --output-file $env:TEMP\totalcheck-relay\reply.md
    ```
  - 若回傳 Exit Code `10`（長任務逾時、Diff 尚在計算或配額中斷導致未自動存檔），先確認 AI Studio applet 已存檔並關閉殘留遮罩，再補跑 `--sync-only --no-wait-push` 確認 `currently in sync`。
- [ ] **Stage 4 — `aistudio/main` 差異白名單唯讀拉取與本地總驗證**：
  - 先執行 `git fetch aistudio` 並以 `git diff --name-status <前次基線>..aistudio/main` 逐檔核對本輪實際異動，**僅拉取本次白名單異動檔案**（嚴禁覆蓋未異動的本機專屬檔：`AGENTS.md`、`PROJECT_STATE.md`、`CHANGELOG.md`、`app/build.gradle.kts`、`app/compose_stability.conf`、`scripts/verify-guards.ps1`、`keystore.properties`、`.github/` 或帶入任何 Web 污染檔；收尾 Phase 改由本機依 AI Studio 回覆末段數據包統一更新 `PROJECT_STATE.md`）。
  - 確認 `git status -s` 與 `git diff --stat` 無越界改動後，執行總驗證指令（`verify-guards.ps1` + `.\gradlew testDebugUnitTest`，必要時加跑 `assembleDebugAndroidTest`；若含盤點或架構引用類 `.md` 報告，加跑 `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/check-audit-refs.ps1 -Path <報告路徑>` 驗證引用）與原子提交。

---

## SOP 5：里程碑收尾、打標與 Release APK 分發 SOP

> **自動化優先**：完成版號同步與 `CHANGELOG.md` 編修後，優先呼叫本機 `scripts/release.ps1`（預設 DryRun 預覽，確認無誤後加 `-Execute` 執行；推送前會互動要求輸入 `YES`，支援 `-SkipPush` / `-SkipDrive` 分段），以下為腳本封裝之標準檢查項：

- [ ] **四處版號同步（Guard 8 自動核對）**：
  - 更新 `app/build.gradle.kts` 之 `versionCode`（嚴格遞增）與 `versionName`（語意化版號 `X.Y.Z`）。
  - 更新 `PROJECT_STATE.md`（頂部版本與日期、里程碑總覽、最新 `.kt` 檔案索引異動與 Next Actions）。
  - 更新根目錄 `CHANGELOG.md`，將 `[Unreleased]` 條目定版為繁體中文條列。**格式強制要求：區段標題一律採帶 `v` 前綴之 `## [vX.Y.Z] - YYYY-MM-DD`（對齊全域 `git-workflow-and-versioning` Skill、Guard 8 與 `.github/workflows/release.yml` 擷取正則，嚴禁省略 `v`）**。
  - 建立對應之 Git Annotated Tag `vX.Y.Z`。
- [ ] **執行收尾總驗證（發版前強制重跑單元測試，避免快取掩蓋）**：
  ```powershell
  powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
  .\gradlew cleanTestDebugUnitTest testDebugUnitTest
  ```
- [ ] **分級分支合併、提交紀律與打標（依 `git-workflow-and-versioning` Skill）**：
  - **顯式路徑原子提交與敏感字掃描**：檢查 `git status` 確認無 `.kotlin/`、`.bridge_tmp/` 或未追蹤暫存檔，一律顯式指定路徑 `git add`（禁止 `git add .`），提交前執行 `scripts/test-sensitive-words.ps1` 敏感關鍵字掃描，嚴禁於派工單寫死 commit 訊息。
  - **分級分支治理預設**：
    - **Minor / Major（`vX.Y.0`）**：自最新 `main` 切出 `feat/vX.Y-<topic>`（或以版本層級為準之 `refactor/vX.Y-*`），驗收後一律以 `git merge --no-ff` 合併回 `main` 並打 `vX.Y.0` Tag；**封版後凍結並永久保留於本地**，嚴禁刪除或追加提交。
    - **大規模 Patch / 重構（`>= 3` 筆提交或觸及核心架構）**：自 `main` 切出 `fix/vX.Y-<topic>` 或 `refactor/vX.Y-<topic>`，驗收後以 `--no-ff` 合併回 `main` 並打 Tag；**合併確認無誤後立即刪除該本地分支**。
    - **一般小 Patch（1–2 筆原子提交）與文檔 / CI 更新**：直接在 `main` 線性提交，不另建分支。
  - 建立 Annotated Tag：`git tag -a vX.Y.Z -m "Release vX.Y.Z: <concise English summary>"`。
  - **推送紀律**：開發期原子提交後**預設不主動 `git push`**；待使用者明確指示發版或推送後，依「先推 `main`、再單獨推 `vX.Y.Z` Tag」兩段式推送至 `origin`（嚴禁推送至 `aistudio`）。
- [ ] **編譯簽章 Release APK（僅本地 Antigravity 適用）**：
  - Release 簽名僅由根目錄未追蹤之 `keystore.properties`（依 `keystore.properties.example` 設定）讀取；**嚴禁修改 `debug.keystore` 或提交任何金鑰與明文密碼**。
  - 執行 `.\gradlew :app:assembleRelease` 產出啟用 R8 與資源壓縮之 `app/build/outputs/apk/release/app-release.apk`。
- [ ] **GitHub Release（自動）與 Google Drive APK 分發（本地）**：
  - **GitHub Release（`v1.0.0` 起由 GitHub Actions 自動執行）**：無須於本機安裝 `gh` CLI；當兩段式推送將 `vX.Y.0` Tag 推至 `origin` 後，`.github/workflows/release.yml` 會自動執行 `verify-guards.ps1`、`testDebugUnitTest`、從 `CHANGELOG.md` 擷取該版本繁中說明、以 GitHub Secrets 還原簽章建置並發佈附帶 `TotalCheck-vX.Y.0.apk` 之 GitHub Release。
  - **Google Drive 分發（僅本地 Antigravity 適用）**：將本機產出之簽名 APK 更名為 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk` 並透過 `gdrive` 上傳至 **`Google Drive 根目錄/文件/`**（優先讀取本機未追蹤 `.aistudio-relay.json` 的 `gdriveApkFolderId` 欄位，避免同名資料夾誤判與公開個人 ID）；該目錄中所有符合 `TotalCheck-*.apk` 之檔案**僅保留最新 3 份**，較舊版本移至垃圾桶（Trash）。

---

## SOP 6：應用程式圖標替換與 README 頂部圖示更新

- [ ] **確認來源與底色基準**：
  - 準備 `2048x2048` 背景透明之 RGBA PNG 原圖。
  - 統一滿版不透明展示底色為 **`#0B0D10`**（Obsidian `--color-canvas`，`RGB(11, 13, 16)`，Alpha `255`）。
- [ ] **套用 Android 適應性圖示安全區（Safe Zone）並產出全密度資源**：
  - 先裁切原圖緊密非透明邊界以消除偏移；針對適應性前景與單色層（`108dp` 畫布，系統可見裁切區為中央 `72dp` / `66.7%`），將主體等比縮放至 `108dp` 畫布的 **50%**（`1024x1024` 置中於 `2048x2048` 透明畫布，即佔可見視窗 **75%**、四周保留約 `12.5%` 呼吸邊距），確保 Pixel Launcher 與 HyperOS 各種形狀裁切不截斷主體。
  - 依對應適應性前景密度（`108` / `162` / `216` / `324` / `432` px）同步覆蓋 `app/src/main/res/drawable-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png`。
  - 針對舊版啟動圖示（`48dp` 全畫布皆為可見區），將主體縮放至畫布 **75%** 並光學置中於 `#0B0D10` 滿版底色，依各密度輸出覆蓋 `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/`（`48` / `72` / `96` / `144` / `192` px）之 `ic_launcher.png` 與 `ic_launcher_round.png`。
- [ ] **同步背景層與 Android 13+ 主題單色層**：
  - 確認 `app/src/main/res/drawable/ic_launcher_background.xml`（或對應背景資源）與 `#0B0D10` 一致，並保留 `mipmap-anydpi-v26/ic_launcher*.xml` 適應性宣告。
  - 提取原圖 Alpha 通道生成純白剪影（`#FFFFFF` + 原 Alpha），覆蓋各密度 `drawable-*/ic_launcher_monochrome.png` 供 Android 13+ 主題圖標使用。
- [ ] **更新 README 頂部透明圖示與展示底圖**：
  - 於 `docs/images/` 同步輸出透明底縮放圖示（如 `docs/images/app-icon-transparent.png`）供 `README.md` 頂部引用，並依需要產出 `#0B0D10` 滿版不透明 RGB PNG 展示圖（如 `docs/images/app-icon-obsidian-1024.png`），確保深淺主題檢視器下皆清晰。
- [ ] **執行驗證與獨立提交**：
  - 執行靜態守門與單元測試：
    ```powershell
    powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
    .\gradlew testDebugUnitTest
    ```
  - 連線實機時執行 `.\gradlew :app:installDebug` 並手動檢查桌面形狀裁切與主題圖標效果（未連機時執行 `.\gradlew :app:compileDebugKotlin` 驗證資源編譯）。
  - 確認無誤後以獨立原子 Commit 提交（`chore(icon): ...`，顯式指定異動路徑）。

---

## SOP 7：`/goal` 連續執行、手動推進與雙軌熔斷規範

> 本 SOP 適用於所有透過 `.local-plans/` 進度檔推進之多 Phase 任務；單次 `/goal` 連續執行與分次手動推進共用同一份進度檔與同一組本機腳本（`goal-snapshot.ps1`、`phase-closeout.ps1`、`goal-assert.ps1`）。

### 7.1 工具與腳本邊界（嚴禁臨時自動化腳本）
- **嚴禁臨時自動化腳本**：執行 AI Studio 派工、橋接重試、回流或驗證時，**只能使用 `aistudio_bridge.py` 既有旗標**（含 `--clear-overlay`、`--new-chat`、`--health-check`、`--sync-only`）與本機既有腳本（`scripts/*.ps1`）；嚴禁臨時撰寫一次性的 Playwright / CDP / Selenium / PowerShell / Python 自動化點擊或繞過腳本。
- **Agent PowerShell 呼叫慣例**：一律以 `powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File ...` 執行；所有可能超過 60 秒之腳本須內建逾時機制。
- **`aistudio_bridge.py` 結束碼判讀**：`0` 成功、`6` `--new-chat` 失敗、`10` 需補 `--sync-only` 或手動推送、`11` 空回、`12` 模型中止（`Canceled` / `Precondition check failed`）、`13` 等待逾時。

### 7.2 雙軌失敗熔斷與卡住偵測
- **基礎設施失敗（橋接異常、UI 遮擋、`Canceled`、空回、`Precondition check failed`、Google Drive 403 限流）**：
  - 每個派工步驟最多重試 **3 次**，單次 `/goal` 累計最多重試 **6 次**，且重試只能使用 `aistudio_bridge.py` 既有旗標（Drive 限流依 `20/60/120` 秒退避）。
  - 每次派工重試前，必須先執行 `git fetch aistudio` 並比對派工前記錄的 `aistudio/main` 雜湊；**若雜湊已變動，立即停止並回報**（不可盲目重送）。
- **內容失敗（實作不符規格、守門失敗或單元測試失敗）**：同一 Phase 連續失敗達 **2 次**即停止回報。
- **卡住偵測**：背景命令超過預期 **2 倍時間**（Plan 約 **7 分鐘**、Max 約 **20 分鐘**、本機驗證約 **5 分鐘**）時，必須先檢查背景狀態／日誌，確認無進展才終止該任務；因卡住而終止計為 **1 次基礎設施失敗**。
- **停止回報必備 5 項**：觸發任一熔斷停止時，回報須包含：(1) 當前 Phase、(2) 已完成提交（雜湊與摘要）、(3) 目前工作區狀態（`git status --short`）、(4) 失敗類別（基礎設施或內容失敗）、(5) 關鍵證據片段。

### 7.3 分段上限與標準啟動模板
- **分段執行上限**：單次 `/goal` 最多連續推進 **3 個 Phase**；超過 3 個 Phase 須拆批執行，降低上下文膨脹與中途狀態漂移風險。
- **模板一（單次連續 `/goal`）**：
  ```text
  /goal 依 SOP「/goal 連續執行」與進度檔 <路徑> 自主推進 <Phase 範圍>。開工先執行 goal-snapshot，每 Phase 以 phase-closeout 收尾，結束前以 goal-assert 全過才宣告完成。<本次特別禁令>
  ```
- **模板二（手動單 Phase 推進）**：
  ```text
  依進度檔推進 <Phase X>：只讀該 Phase 錨點，派工、審核、回流，以 phase-closeout 收尾，回報精簡格式後停止。
  ```

### 7.4 本機配套腳本規格清單（`scripts/` 與 `.local-plans/`）
1. **`.local-plans/`（已納入 `.gitignore` 與 `.aistudio-relay.json` `excludePaths`）**：
   - 僅含本機進度劇本、臨時草稿與 `.local-plans/tools/goal_transcript_audit.py`（單次輸出回合數、工具呼叫統計、AI Studio 派工次數與耗時、每回合上下文大小、讀檔範圍與重複次數、前 5 大輸出與狀態變更點數量）；版本更新大綱仍置於 `docs/*_SPEC.md` 並於結案後歸檔至 `docs/archive/`。
2. **`scripts/goal-snapshot.ps1` 與 `scripts/goal-assert.ps1`**：
   - 開工快照目前分支、所有 `refs/remotes/origin`、Tag 清單與版號宣告檔（`app/build.gradle.kts`、`PROJECT_STATE.md`、`CHANGELOG.md`）SHA-256 雜湊至 `.local-plans/goal-snapshot.json`；`/goal` 結束前與每次 `phase-closeout` 必須執行 `goal-assert.ps1`，不符即非 `0` 結束。
3. **`scripts/phase-closeout.ps1`（參數：`-Phase`、`-CommitMessage`、可選 `-StagePaths` / 專案旗標）**：
   - 依序執行：`goal-assert` -> 無 `-Force` 白名單回流並列出遠端 `D` 檔案 -> 靜態守門與單元測試（依「自上次綠燈提交後 `app/src/` 無差異」機械判斷是否沿用快取，輸出明標「實跑」或「沿用快取」並彙總測試數與失敗數）-> `scripts/test-sensitive-words.ps1` 敏感字掃描 -> 顯式路徑 `git add` 與 pathspec `git commit` -> 全部成功才回寫進度檔 `[x]` -> 輸出 `<= 10` 行精簡摘要。
4. **`scripts/test-sensitive-words.ps1`（搭配 `scripts/sensitive-scan-whitelist.txt`）**：
   - 專案唯一敏感字正則定義處，最多印出 20 行未白名單命中並以非 `0` 結束。
5. **`scripts/check-audit-refs.ps1`**：
   - `-Path` 為 `Mandatory`，缺少時直接報錯，並內建逾時保護。
6. **`scripts/release.ps1`**：
   - 預設 DryRun 絕不自動 `git push`；納入專案專屬發版檢核（`apksigner verify` + `aapt2 dump badging` + 簽章 SHA-256 指紋 + 本機 MD5 + Drive 403 退避查詢與下載 MD5 校驗通過才輪替）。
