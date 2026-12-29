<!-- tpl: PLAYBOOKS v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 標準作業劇本 (`docs/PLAYBOOKS.md`)

> 執行前先依 `AGENTS.md` §1 路由表讀權威文件. 寫入權限見 `AGENTS.md` §5.3; 版號字樣不入本檔.

## SOP 1: 新增 / 修改 UI 元件或互動動效

- [ ] **定位元件與紅線**: 查 `docs/COMPONENTS.md` 確認正式元件名與原始檔, 核對 `docs/DECISIONS.md` 防回歸紅線 (`ADR-005` 至 `ADR-009`).
- [ ] **設計系統與零重組**:
  - 色彩一律透過 `MaterialTheme.colorScheme` 語意 Token (`docs/DESIGN_SYSTEM.md` §1), 嚴禁硬編碼 `Color(0x<AARRGGBB>)` (Guard 3).
  - 互動按鈕統一用 `ui/main/tactile/` 原語; 有自訂 `.drawBehind`/`.background` 時務必將 `.slideOutCancelClickable` 置於繪製層前.
  - 高頻手勢/捲動/進度動畫先查 `docs/skills/README.md`, 動畫讀取下沉至 `graphicsLayer`/`drawBehind`/`Layout` Placement, 並實作 `LocalReducedMotion` 降級; 觸覺與音效僅呼叫 `TactileHaptics`/`TactileSounds` 且開關解耦.
- [ ] **三語系同步**: 同步更新 `values/strings.xml` 與 `values-zh/strings.xml` (台灣繁體), 並覆蓋含 `+` 路徑: `Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force`.
- [ ] **文件與驗證**: 元件異動同步修 `docs/COMPONENTS.md`; 跑 `LOCAL_VERIFY_CMD` (改 `androidTest/` 或核心 `testTag` 加跑 `.\gradlew assembleDebugAndroidTest`).
- [ ] **實機交接 (僅本機)**: 有實機執行 `.\gradlew :app:installDebug` 與 `adb shell am start -n com.example.totalcheck/.MainActivity` 後交使用者手動體驗 (嚴禁 Agent 執行任何 UI 自動化點擊); 無實機改建 Release APK 上傳 Drive 實測.

## SOP 2: 新增資料欄位或 Room Schema 遷移

- [ ] **無損遷移**: `data/local/*Entity.kt` 增修欄位或索引時, 遞增 `AppDatabase` `@Database(version = N)` 並掛明確 `MIGRATION_<N-1>_<N>`; **嚴禁使用 `fallbackToDestructiveMigration()`** (Guard 5). 新增 `UserPreferencesRepository.kt` 鍵時確認是否屬裝置相依 (如語音引擎須排除於全量備份).
- [ ] **維持查詢與備份契約**:
  - `ChecklistDao` 查詢均維持主列表 `ORDER BY sortOrder ASC, id DESC` 原位排序不沉底 (`ADR-001`).
  - 跨表多步驟寫入以 `database.withTransaction` 包覆, 所有外部副作用 (鬧鐘/通知/小工具刷新) 一律於交易提交後觸發.
  - 擴充 `AppBackupCodec` (與必要時 `ChecklistTransferCodec`), 確保舊版 JSON 缺省欄位平滑降級不拋例外.
- [ ] **分層與驗證**: 確認 `data/` 維持 0 筆 `ui.*`/`androidx.compose.*` 依賴 (穩定性登記 `app/compose_stability.conf`), `data/parser/` 維持 0 筆 `android.*` 依賴 (Guard 6). 補純 JVM 單測 (固定 `Clock`/`ZoneId`, 零 `Thread.sleep`), 更新 `docs/DATA_CONTRACTS.md`, 跑通 `LOCAL_VERIFY_CMD`.

## SOP 3: 新增 / 調整桌面小工具或提醒排程

- [ ] **原生小工具紅線 (`ADR-002`)**:
  - 桌面小工具一律透過 `DirectWidgetRenderer` 原生 `RemoteViews` XML 與 `WidgetThemePalette` 渲染, **嚴禁導入 Jetpack Glance** (Guard 4).
  - 呼叫 `RemoteViews.setColorStateList` **必須包覆於 `if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)` 官方閘控分支**, API 26-30 以靜態 Drawable 與 `TotalCheckWidgetViewsService` 回退 (Guard 4).
  - 小工具偏好按 `appWidgetId` 隔離 (`widget_selected_checklist_<id>`/`widget_show_unchecked_<id>`), `onDeleted` 用 `goAsync()` 清理並清孤兒鍵; `PendingIntent` `RequestCode` 收斂於 `PendingIntentRequestCodes.kt` 位元編碼.
  - 異動經 `WidgetSyncManager` (`WidgetSnapshotStore` 單通道序列化與回滾, 零小工具跳過, `45ms` 防抖, `260ms` 水波紋延遲) 同步, 勾選/重置包入 `withTransaction` 並寫 `ItemStatusLogEntity`.
- [ ] **離線提醒紅線 (`ADR-011` 至 `ADR-013`)**:
  - `KIND_REMINDER` 與延後維持 `setAlarmClock` 免疫 Doze, `KIND_AUTO_RESTORE` 維持 `setExactAndAllowWhileIdle` 靜默復原, 嚴禁讓自動復原發通知或點亮小工具鈴鐺.
  - `ReminderBroadcastReceiver`/`ReminderBootReceiver` 非同步作業經 `BroadcastWakeLock.kt` (`withBroadcastWakeLock`) 受 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK` 保護, `finally` 釋放並呼叫 `pendingResult.finish()`.
  - 通知三鍵 Direct Actions 須維持短文案防截斷; 啟動透明浮層 (`UI-50`) **強制使用 `PendingIntent.getActivity`**, 且唯有 `scheduleSnooze` 成功後方清除原通知.
- [ ] **契約與驗證**: 新增 Action/Extra/URI/`RequestCode` 登記於 `docs/DATA_CONTRACTS.md` §4; 改小工具 XML 後提醒使用者重拉或勾選刷新, 跑通 `LOCAL_VERIFY_CMD`.

## SOP 4: 分支與提交

- [ ] **雙遠端邊界**: 主遠端 `origin` (`https://github.com/Cool-Chi/total-check.git`) 常駐 `main` 與 `v*` tags; 同步遠端 `aistudio` (`https://github.com/Cool-Chi/total-check-aistudio.git`) 僅供唯讀 `git fetch`, **嚴禁 `git push` 或 `git merge aistudio/main`**.
- [ ] **分級分支治理**:
  - Minor / Major (`vX.Y.0`): 自最新 `main` 切 `feat/vX.Y-<topic>` (或 `refactor/vX.Y-*`), 驗收後一律 `git merge --no-ff` 併回 `main` 並打標; **封版後凍結並永久保留於本地, 嚴禁刪除或追加提交**.
  - 大規模 Patch / 重構 (`>= 3` 筆提交或觸及核心): 切 `fix/vX.Y-<topic>` 或 `refactor/vX.Y-<topic>`, `--no-ff` 併回 `main` 後刪本地分支.
  - 一般小 Patch (`1~2` 筆) 與文件/CI 更新: 直接於 `main` 線性提交.
- [ ] **提交與版號規範**: Commit 採英文 Conventional Commits 1.0.0; 版號採 SemVer 2.0.0 (禁前導零); Tag 採英文 Annotated Tag (`git tag -a vX.Y.Z -m "..."`).
- [ ] **實作與發版提交分離**: 實作變更與發版準備 commit 嚴格分離; 單次發版僅允許 1 筆 `chore(release): prepare release vX.Y.Z` (僅異動 `app/build.gradle.kts`, `PROJECT_STATE.md`, `CHANGELOG.md`, 嚴禁夾帶程式碼或無關文件), Annotated Tag `vX.Y.Z` 必須指向該筆發版提交.
- [ ] **原子提交與敏感字掃描**: 確認工作區無 `.kotlin/`/`.bridge_tmp/` 等未追蹤檔, 一律顯式路徑 `git add -- <路徑>` (**禁止 `git add .`**), 提交前跑 `SENSITIVE_SCAN_SCRIPT`, **嚴禁於派工單寫死 commit 訊息**.
- [ ] **版號同步清單**: `app/build.gradle.kts`, `PROJECT_STATE.md`, `CHANGELOG.md` (`## [vX.Y.Z] - YYYY-MM-DD`), Git Tag (嚴禁於其他 `docs/*.md` 複製版號標頭).
- [ ] **盤點引用驗證**: 盤點報告回流後跑 `AUDIT_REF_SCRIPT` (`-Path <報告路徑>`) 驗證 `file:line`/`ADR-NNN`/`Guard`, 失敗須為 `0` (獨立工具, 不併入 `GUARD_CMD`).

## SOP 5: 發版與分發

- [ ] **自動化優先 (本機維護者專用)**: 四處版號同步與 `CHANGELOG.md` 定版後, 本機維護者可優先執行 `RELEASE_SCRIPT` (`scripts/release.ps1`, local-only, gitignored; 外部貢獻者略過, 改走 `.github/workflows/release.yml`). 預設 DryRun; 確認無誤加 `-Execute`, 推送前互動輸入 `YES`, 支援 `-SkipPush`/`-SkipDrive`, 絕不自動 `git push`.
- [ ] **四處版號同步與發版說明 (Guard 8)**: 更新 `app/build.gradle.kts` (`versionCode` 嚴格遞增, `versionName`), `PROJECT_STATE.md` 與 `CHANGELOG.md` (`[Unreleased]` 定版為繁中條列; **區段標題一律採 `## [vX.Y.Z] - YYYY-MM-DD`, 嚴禁省略 `v`**), 建 Annotated Tag `vX.Y.Z`; 發版說明取自當前 tag 區段, 歷史缺口不回補. `CHANGELOG.md` 撰寫須面向使用者與維護者精煉敘述 (保留 `>` 版本前言, 階層式子條列, 半形標點與底部 Compare 連結), 不摻入實際代碼, 內部類別/方法/常數名, XML 檔名, 色碼或像素數值.
- [ ] **收尾總驗證與發版提交分離**: 發版前強制重跑 `scripts/verify-guards.ps1` 與 `.\gradlew cleanTestDebugUnitTest testDebugUnitTest`, 跑 `SENSITIVE_SCAN_SCRIPT`. 實作變更須先獨立提交, 發版準備僅允許 1 筆 `chore(release): prepare release vX.Y.Z` (僅含 `app/build.gradle.kts`, `PROJECT_STATE.md`, `CHANGELOG.md`), 依 SOP 4 合併並讓 Annotated Tag `vX.Y.Z` 指向該筆發版提交.
- [ ] **兩段式推送**: 開發期預設不主動 `git push`; 僅於使用者明確指示發版時, 依「先推 `main`, 再單獨推 `vX.Y.Z` tag」兩段式推送至 `origin` (**嚴禁推送至 `aistudio`**).
- [ ] **簽章建置, GitHub Draft Release 與 Drive 分發**:
  - Release 簽名僅讀未追蹤 `keystore.properties` (依 `keystore.properties.example`), **嚴禁修改 `debug.keystore` 或提交金鑰與明文密碼**; `.\gradlew :app:assembleRelease` 後驗 `apksigner verify`, `aapt2 dump badging`, 簽章 SHA-256 指紋與本機 MD5.
  - 所有 `vX.Y.Z` (含 Patch 版, 即 `v*.*.*`) 一律走正式發版流程; 推送 tag 觸發 `.github/workflows/release.yml` (workflow 須設定 `concurrency` 且 `cancel-in-progress: false` 序列化防競態) 自動驗守門, 單測, 擷取 `CHANGELOG.md` 繁中說明並以 `gh release create --draft` 建立附 `TotalCheck-vX.Y.Z.apk` 之 GitHub Draft Release, 經人工核對後再發布.
  - 本機將 APK 更名 `TotalCheck-v<versionName>-<MMDD-HHmm>.apk`, 經 `gdrive` 上傳至 `Google Drive 根目錄/文件/` (優先讀 `.aistudio-relay.json` 之 `gdriveApkFolderId`; 403 退避 `20/60/120` 秒), 下載校驗 MD5 通過後輪替**僅保留最新 3 份**, 較舊者移垃圾桶.

## SOP 6: 應用程式圖標替換與 README 頂部圖示更新

- [ ] **來源與底色**: 準備 `2048x2048` 透明 RGBA PNG 原圖; 展示底色統一 `#0B0D10` (`RGB(11, 13, 16)`, Alpha `255`).
- [ ] **安全區與全密度資源**:
  - 裁切非透明邊界消除偏移; 適應性前景與單色層 (`108dp` 畫布, 可見區 `72dp`/`66.7%`) 主體等比縮放至 `108dp` 之 **50%** (`1024x1024` 置中於 `2048x2048`, 佔可見區 **75%**, 四周保留約 `12.5%` 呼吸邊距), 覆蓋 `drawable-{mdpi..xxxhdpi}/ic_launcher_foreground.png` (`108/162/216/324/432` px).
  - 舊版啟動圖示 (`48dp`) 主體縮放 **75%** 置中於 `#0B0D10` 底色, 覆蓋 `mipmap-{mdpi..xxxhdpi}/ic_launcher.png` 與 `ic_launcher_round.png` (`48/72/96/144/192` px).
- [ ] **背景, 單色層與 README 圖示**: 確認 `ic_launcher_background.xml` 與 `#0B0D10` 一致並保留 `mipmap-anydpi-v26/ic_launcher*.xml` 適應性宣告; 提取 Alpha 生成純白剪影覆蓋 `drawable-*/ic_launcher_monochrome.png`; 同步更新 `docs/images/` 透明圖示與展示底圖供 `README.md` 引用.
- [ ] **驗證與提交**: 跑通 `LOCAL_VERIFY_CMD`, 有實機 `.\gradlew :app:installDebug` 檢查裁切與主題圖標 (無實機跑 `.\gradlew :app:compileDebugKotlin`), 以 `chore(icon): ...` 顯式路徑提交.

<!-- tpl: SOP7 v1.1 | snapshot: tpl-2026.12.4 -->
## SOP 7: `/goal` 連續執行與熔斷

> 適用透過 `.local-plans/` 進度檔推進之多 Phase 任務 (本機維護者專用工具, 均已 gitignored; 外部貢獻者略過). 連續 `/goal` 與手動推進共用進度檔與腳本 (`goal-snapshot`, `phase-closeout`, `goal-assert`). 通則見 `AGENTS.md` §5.1 (PowerShell 呼叫慣例), §5.2 (派工審核), §5.3 (寫入邊界與 `.local-plans/`).

### 7.1 工具與腳本邊界
- **嚴禁臨時自動化腳本**: 派工, 橋接重試, 回流或驗證時, **只能使用 `aistudio_bridge.py` 既有旗標** (`--clear-overlay`, `--new-chat`, `--health-check`, `--sync-only`) 與本機既有 `scripts/*`; 嚴禁臨時撰寫一次性 Playwright / CDP / Selenium / PowerShell / Python 自動化點擊或繞過腳本.
- **`aistudio_bridge.py` 結束碼 (唯一定義處)**:

| 碼 | 意義 | 分類 |
| :--- | :--- | :--- |
| `0` | 成功 | 繼續 |
| `6` | `--new-chat` 失敗 | 基礎設施失敗 |
| `10` | 需補 `--sync-only` 或手動推送 | 補救後繼續 (無效視基礎設施失敗) |
| `11` | 空回 | 基礎設施失敗 |
| `12` | 模型中止 (`Canceled` / `Precondition check failed`) | 基礎設施失敗 |
| `13` | 等待逾時 | 基礎設施失敗 (先依 7.2 檢查) |

### 7.2 雙軌失敗熔斷與卡住偵測
- **基礎設施失敗** (橋接異常, UI 遮擋, 結束碼 `6`/`11`/`12`/`13`, Drive 403 限流):
  - 每派工步驟最多重試 **3 次**, 單次 `/goal` 累計最多 **6 次**, 且重試只能使用 7.1 既有旗標.
  - 每次重試前必須先執行 `git fetch aistudio` 並比對派工前記錄之 `aistudio/main` 雜湊; **雜湊已變動則立即停止並回報**, 不可盲目重送.
  - Google Drive 403 限流依 `20/60/120` 秒退避.
- **內容失敗** (不符規格, 守門或單測失敗): 同 Phase 連續失敗 **2 次**即停止回報.
- **卡住偵測**: 背景命令超過門檻 (約正常耗時 2 倍) 時, 必須先查背景狀態與日誌, 確認無進展才終止; 因卡住終止計為 **1 次基礎設施失敗**.

| 背景命令 | 卡住門檻 |
| :--- | :--- |
| AI Studio Plan | 約 7 分鐘 |
| AI Studio Max 實作 | 約 20 分鐘 |
| 本機驗證 | 約 5 分鐘 |

- **停止回報必備 5 項**: (1) 當前 Phase, (2) 已完成提交 (雜湊與摘要), (3) 工作區狀態 (`git status --short`), (4) 失敗類別 (基礎設施或內容), (5) 關鍵證據片段.

### 7.3 分段上限與啟動方式
- **分段上限 (唯一定義處)**: 單次 `/goal` 最多連續推進 **3 個 Phase**; 超過須拆批執行.
- **啟動指令**: 連續 `/goal` 與單 Phase 啟動模板由架構師依 `PROMPT_TEMPLATE.md` 模板 D 提供, 啟動句須引用 `docs/PLAYBOOKS.md` SOP 7; 手動單 Phase 只讀該 Phase 錨點.

### 7.4 本機配套腳本規格清單 (鍵名見 `AGENTS.md` §0; 以下皆為 local-only, gitignored, 外部貢獻者略過)
1. **`.local-plans/`** (`AGENTS.md` §5.3): 放進度檔 (僅 `PHASE_CLOSEOUT_SCRIPT` 成功後回寫 `[x]`) 與 `.local-plans/tools/goal_transcript_audit.py`.
2. **`scripts/goal-snapshot.ps1` / `scripts/goal-assert.ps1`**: 快照分支, `refs/remotes/origin`, Tag 與版號檔 (`VERSION_FILE_1`, `PROJECT_STATE.md`, `CHANGELOG.md`) SHA-256 至 `.local-plans/goal-snapshot.json`; `/goal` 結束前與每次 `phase-closeout` 必須執行 `goal-assert.ps1`, 不符非 `0` 結束.
3. **`PHASE_CLOSEOUT_SCRIPT`** (`-Phase`, `-CommitMessage`, 可選 `-StagePaths`): 依序 `goal-assert` -> 無 `-Force` 白名單回流並列遠端 `D` 檔 -> 守門與單測 (依 `CODE_DIRS` 差異機械判「實跑」或「沿用快取」並彙總) -> `SENSITIVE_SCAN_SCRIPT` -> 顯式 `git add`/pathspec `git commit` -> 全過回寫 `[x]` -> `<= 10` 行摘要.
4. **`SENSITIVE_SCAN_SCRIPT`**: 唯一敏感字正則定義處, 最多印 20 行未白名單命中並以非 `0` 結束.
5. **`AUDIT_REF_SCRIPT`**: `-Path` 為 `Mandatory`, 缺即報錯並內建逾時保護.
6. **`RELEASE_SCRIPT`**: 預設 DryRun 絕不自動 `git push`; 納入 Android 驗簽, `aapt2`, SHA-256 指紋, MD5 與 Drive 403 退避及下載 MD5 校驗通過才輪替.

> 文件格式檢核: 專案備有模板庫之 docs-lint 工具時, 於回流驗證前執行 (不含任何路徑, 不新增 `AGENTS.md` §0 鍵).

### 7.6 模板版號管理
- **兩層版號**: 模板庫三份模板各自獨立 (`vMAJOR.MINOR`); 實例標記置於 `AGENTS.md` 首行與本 SOP 開頭 (`<!-- tpl: <名稱> v<版號> | snapshot: <快照 tag> -->`), 記錄實例化當下所依據之模板版本.
- **升版規則**: MAJOR = 章節重排, `AGENTS.md` §0 鍵/佔位符增刪改名或須重新實例化之契約變更; MINOR = 向下相容規則增修; 不影響語意之勘誤不升版號.
- **配套快照**: 三份模板內不得寫入他模板版號; 同步發布組合以模板庫 Git tag `tpl-YYYY.MM` (同月加 `.N`) 記於 `snapshot:`.
- **漂移檢查**: 接手或升版後以 `rg "tpl:" --glob "!docs/archive/**"` 比對模板庫; ADAPTIVE 區可自由偏離, FIXED 區偏離須於 `docs/DECISIONS.md` 記 ADR 並於標記尾加 `| adr: ADR-NNN`.
- **升版流程**: 專案端升版僅由使用者明確指示啟動, Agent 不得自行覆寫; 依變更紀錄判 MAJOR/MINOR, 套用後更新標記並以單一 `docs:` 提交.

## SOP 8: AI Studio 雙遠端中繼協作

> 透過全域 `aistudio-plan-relay` Skill 與未追蹤 `.aistudio-relay.json` 派發; 雙遠端見 SOP 4, 自主審核與 QA 分流見 `AGENTS.md` §5.2, 寫入邊界見 §5.3, 結束碼與熔斷見 SOP 7.

- [ ] **前置**: 確認 `.aistudio-relay.json` 設妥 `appUrl`, `syncWhitelist` (`app/src/`, `docs/`) 與 `excludePaths` (`AGENTS.md` §5.3); Prompt/回覆暫存檔放 `$env:TEMP\totalcheck-relay\`.
- [ ] **Stage 0 (開新對話)**: 橋接自動啟 Edge CDP 9222 (`--health-check` 驗介面); 每新階段跑 `aistudio_bridge.py --config .aistudio-relay.json --new-chat` 停頓 5 秒再送; 已處預設模型 (`4 Neon`) 時略過冗餘 `--model`.
- [ ] **Stage 1 & 2 (Plan 模式 `--mode plan --no-sync`)**: 需求寫暫存檔 (**嚴禁 AI Studio 在 Plan 階段改碼**), 送出並擷取回覆; 遇空殼回覆 (已掛 QA 面板) 以唯讀 CDP 重載分頁讀 `ms-ask-question-curtain`/`.markdown-layout` (**切勿點擊 Close 或 Proceed**).
- [ ] **Stage 3 (Max Mode 實作與 Sync)**: 核准後切 Max Mode (`--mode max --no-wait-push`, 配額不足改備援如 `4 Hydrogen`) 送核准檔 (**嚴禁直接點擊 Plan 卡片 `Proceed`**); 結束碼 `10` 時確認已存檔並關遮罩後補跑 `--sync-only --no-wait-push`.
- [ ] **Stage 4 (白名單回流與驗證)**: 執行 `git fetch aistudio` 與 `git diff --name-status <基線>..aistudio/main` 逐檔核對, **僅拉取白名單異動檔** (**嚴禁覆蓋本機專屬檔或帶入 Web 污染檔**; 收尾 Phase 由本機依數據包更新 `PROJECT_STATE.md`), 確認 `git status -s` 後跑 `LOCAL_VERIFY_CMD` (含引用報告加跑 `AUDIT_REF_SCRIPT`) 與原子提交.
