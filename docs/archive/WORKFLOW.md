# TotalCheck — 開發環境與指令工作流 (`WORKFLOW.md`)

> **適用環境**：Windows 11 PowerShell + JDK 21 + Android SDK 36 + Pixel 7（GrapheneOS / Android 17 API 37）
> **硬性規範**：部署邊界與開發紅線請以 [AGENT.md](AGENT.md)（`[RULE-01..10]`）為準。

---

## 1. 常用建置與部署指令速查 (`[CMD-INDEX]`)

| 操作目的 | PowerShell 指令 | 備註 |
| :--- | :--- | :--- |
| **編譯並安裝 Debug APK** | `.\gradlew :app:installDebug` | 實機連線時之標準驗證步驟 1 |
| **啟動實機主畫面** | `adb shell am start -n com.example.totalcheck/.MainActivity` | 實機連線時之標準驗證步驟 2（執行後即結束任務） |
| **僅編譯 Debug APK** | `.\gradlew :app:assembleDebug` | 產物：`app/build/outputs/apk/debug/app-debug.apk` |
| **編譯已簽章 Release APK** | `.\gradlew :app:assembleRelease` | 產物：`app/build/outputs/apk/release/app-release.apk` |
| **僅檢查 Kotlin 編譯** | `.\gradlew :app:compileDebugKotlin` | 快速驗證語法與型別正確性 |
| **檢查已連線 ADB 裝置** | `adb devices -l` | 若無輸出代表實體機未連線 |

---

## 2. 標準功能開發循環 (`[DEV-LOOP]`)

```text
1. 閱讀 HANDOFF.md / docs/COMPONENTS.md / SPEC.md 定位目標檔案與不變量
        ↓
2. 實作或修改 Kotlin / Compose / Resource 程式碼（維持三語系 strings.xml 同步）
        ↓
3. 執行 .\gradlew :app:installDebug + adb shell am start（或未連機時依指示打包 Release APK）
        ↓
4. 由使用者於實機／鏡像畫面手動體驗並回饋（嚴禁 Agent 自行執行 UI 自動化點擊）
        ↓
5. 驗收通過後，若需升版則更新 app/build.gradle.kts + Milestone.md + 相關基準文件
        ↓
6. 依 git-workflow-and-versioning 執行原子化 git commit 並標記版本 git tag -a vX.Y.Z
```

---

## 3. Release 簽名設定 (`keystore.properties`)

`app/build.gradle.kts` 會自動讀取專案根目錄下的 `keystore.properties`（已被 `.gitignore` 排除，**嚴禁提交至 Git**）：

1. 複製範本檔 `keystore.properties.example` 為 `keystore.properties`。
2. 填入本機金鑰資訊：
   ```properties
   storeFile=C:/Users/weiqi/your-release-key.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=your-key-alias
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. 執行 `.\gradlew :app:assembleRelease` 即可產出已簽章之 `app-release.apk`。

---

## 4. Edge CDP + 雙 Remote（`origin` / `aistudio`）跨平台工作流 (`[AISTUDIO-BRIDGE]`)

當需要將特定 UI／動效或原型任務交由雲端 **Google AI Studio** 實作並安全回流至本地主分支（`origin/main`）時，採用「**Playwright CDP CLI 代操 + 雙 Remote 無關歷史白名單回流**」流程，以極低 Token 消耗（不擷取螢幕截圖、不傾印完整 DOM）完成跨平台協作：

### 4.1 前置環境準備
1. **雙 Remote 掛載**：
   - `origin`：本地主開發儲存庫（完整語意化版本與 Tag 歷史）。
   - `aistudio`：AI Studio 專案連結之獨立 GitHub Private Repo（遠端分支 `aistudio/main`，與 `origin/main` 為無關歷史紀錄）。
2. **啟動專用 Edge（開啟 CDP `9222` 埠）**：
   - 以 `--remote-debugging-port=9222` 啟動 Microsoft Edge 並停留在目標 AI Studio App 分頁（`https://aistudio.google.com/apps/...`）。

### 4.2 標準跨平台協作步驟（`aistudio-plan-relay` 四階段中繼模式 — Opt-in Only）
> **按需啟用**：僅在使用者明確呼叫 `aistudio-plan-relay` Skill 或要求透過 AI Studio 中繼規劃／實作時啟用（日常本地開發絕不自動觸發）。若本地 `app/` 曾手動修改過，開工前須先提醒使用者確認 `aistudio/main` 基底是否已與本地對齊。

1. **（首次或介面改版時）檢視並校準 AI Studio DOM Selectors**：
   ```powershell
   python scripts/aistudio_bridge.py --inspect
   ```
   - 僅印出頁面上可見之 `textarea`、`[contenteditable="true"]` 與 `button` 屬性及頂部常數區（輸入框、送出鈕、GitHub 同步鈕、`button.mode-selector-button` 模式選單）命中結果。
2. **Stage 1 & 2 — Plan 模式委派與中繼問答（`--mode plan --no-sync`）**：
   - 將需求結合 `HANDOFF.md` / `docs/COMPONENTS.md` 正式名稱寫入 `.bridge_tmp/prompt.md`（`.bridge_tmp/` 已列入 `.gitignore` 不入庫），切換至 `plan` 模式送出並將完整未截斷回覆落地至 `.bridge_tmp/last_reply.md`（終端機僅印出前後 200 字精簡預覽）：
     ```powershell
     python scripts/aistudio_bridge.py --mode plan --no-sync --prompt-file .bridge_tmp/prompt.md --output-file .bridge_tmp/last_reply.md
     ```
   - 讀取 `.bridge_tmp/last_reply.md` 將 AI Studio 的計畫與澄清問題呈現給使用者；使用者於聊天室回答或修正後寫入 `.bridge_tmp/reply.md`，再次以 `--mode plan --no-sync` 送出，循環直到使用者明確下達「同意計畫，開始實作」。
3. **Stage 3 — Default 模式實作與觸發 GitHub Push（`--mode default --no-wait-push`）**：
   - 切換至 `default` 實作模式送出核准指令（首幀競態防線確認生成啟動後，等待停止鈕消失且連續 `7.0` 秒無變化），並自動觸發 GitHub Sync 按鈕（非互動終端機或 `--no-wait-push` 下回傳 Exit Code `10` 不阻塞）：
     ```powershell
     python scripts/aistudio_bridge.py --mode default --no-wait-push --prompt-file .bridge_tmp/exec.md --output-file .bridge_tmp/last_reply.md
     ```
   - 若需單獨重觸發同步按鈕而不重送 Prompt，可執行：
     ```powershell
     python scripts/aistudio_bridge.py --sync-only --no-wait-push
     ```
4. **Stage 4 — 從 `aistudio/main` 執行無關歷史白名單安全回流與本地收斂**：
   - 使用者於 Edge 確認完成 Push 後，執行白名單回流（預設於本地髒工作區時拒絕執行以保護未提交修改，僅拉取 `app/src/`、`docs/`、`SPEC.md`、`Milestone.md`、`HANDOFF.md` 中狀態為 `A` 或 `M` 的檔案並透過 `git restore --source="aistudio/main" --worktree` 更新工作區，不自動 Stage、不自動刪除 `D` 狀態檔案）：
     ```powershell
     powershell -ExecutionPolicy Bypass -File scripts/sync_from_aistudio.ps1
     ```
   - 若該次任務明確包含 Gradle 依賴或設定變更，才額外加上 `-IncludeGradle`（開放 `app/build.gradle.kts` 與 `gradle/libs.versions.toml`；若需覆寫本地未提交變更才加 `-Force`；`keystore.properties`、`local.properties` 與 `.git/` 永遠硬性封鎖）：
     ```powershell
     powershell -ExecutionPolicy Bypass -File scripts/sync_from_aistudio.ps1 -IncludeGradle
     ```
   - 回流後檢視 `git status -s` 與 `git diff --stat`，於本地執行 `.\gradlew :app:installDebug` + `adb shell am start`（或 `:app:compileDebugKotlin`）驗收，通過後依 `/git-workflow-and-versioning` 進行原子 Commit 與 Tag。

---

## 5. 專案目錄結構概覽

```text
total-check/
├── app/
│   ├── build.gradle.kts               # 模組建置設定（versionCode = 15, versionName = "0.23.3"）
│   ├── proguard-rules.pro             # Release R8 混淆與保留規則
│   └── src/main/
│       ├── AndroidManifest.xml        # 純離線權限、MainActivity、2 個 Widget Receiver、2 個 Reminder Receiver
│       ├── kotlin/com/example/totalcheck/
│       │   ├── MainActivity.kt        # 啟動入口、語系包裹、Edge-to-Edge、圓形主題轉場宿主、Intent 導頁
│       │   ├── data/                  # local (Room v4), parser, preferences (DataStore), reminder, repository, widget
│       │   └── ui/                    # main (ViewModel, 主畫面, 面板, 自訂堆疊/頁籤 Layout, 彈窗), theme
│       └── res/                       # layout/drawable/xml (Widget RemoteViews), values / values-zh / values-b+zh+Hant
├── docs/
│   ├── COMPONENTS.md                  # UI 元件正式命名與原始檔定位索引
│   ├── AUDIT_TODO.md                  # 全面性能審查、潛在問題與結構優化待修復清單
│   ├── advanced-interaction-design/   # 通用高階互動設計原則參考
│   └── skills/                        # 18 份可跨專案複用之 Jetpack Compose 物理動效 SKILL.md
├── scripts/
│   ├── aistudio_bridge.py             # Playwright CDP (9222) 接管 Edge 極簡 AI Studio 代操腳本
│   └── sync_from_aistudio.ps1         # 雙 Remote (aistudio/main) 無關歷史白名單安全回流腳本
├── AGENT.md                           # AI 開發憲法與文件路由表
├── HANDOFF.md                         # AI 交接地圖、檔案符號索引與踩坑不變量
├── SPEC.md                            # 系統規格、Room/DataStore/IPC 註冊表與 11 大動效契約
├── Milestone.md                       # v0.0.1 ~ v0.23.3 版本演進與 M10 待辦路線圖
├── README.md                          # 專案入口總覽
└── WORKFLOW.md                        # 本文件
```

---

## 6. 常見問題排解 (`[TROUBLESHOOTING]`)

| 現象 | 原因與解法 |
| :--- | :--- |
| **`values-b+zh+Hant/strings.xml` 工具寫入失敗** | 部分 AI 編輯工具不支援含 `+` 號路徑；先編輯 `values-zh/strings.xml`，再用 PowerShell `Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force` 同步。 |
| **桌面 Widget 修改佈局後未更新** | 執行 `.\gradlew :app:installDebug` 後，於桌面移除該小工具重新拉出，或透過 App 內勾選任一項目觸發 `WidgetSyncManager.notifyDataChanged` 刷新。 |
| **Gradle 提示 SDK XML version 4 warning** | Android Studio Command-line tools 與 AGP 版本微小差異之無害警告，不影響編譯與打包。 |
| **`:app:testDebugUnitTest` 編譯失敗** | 既有 `MainScreenViewModelTest.kt` 引用舊版已移除之 `DataRepository`（詳見 [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md) `BUG-02`）。 |
