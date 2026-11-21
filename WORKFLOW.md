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

## 4. 專案目錄結構概覽

```text
total-check/
├── app/
│   ├── build.gradle.kts               # 模組建置設定（versionCode = 12, versionName = "0.23.0"）
│   └── src/main/
│       ├── AndroidManifest.xml        # 純離線權限、MainActivity、2 個 Widget Receiver、2 個 Reminder Receiver
│       ├── kotlin/com/example/totalcheck/
│       │   ├── MainActivity.kt        # 啟動入口、語系包裹、Edge-to-Edge、圓形主題轉場宿主、Intent 導頁
│       │   ├── data/                  # local (Room v4), parser, preferences (DataStore), reminder, repository, widget
│       │   └── ui/                    # main (ViewModel, 主畫面, 面板, 自訂堆疊/頁籤 Layout, 彈窗), theme
│       └── res/                       # layout/drawable/xml (Widget RemoteViews), values / values-zh / values-b+zh+Hant
├── docs/
│   ├── COMPONENTS.md                  # 52 項 UI 元件正式命名與原始檔定位索引
│   ├── AUDIT_TODO.md                  # 全面性能審查、潛在問題與結構優化待修復清單
│   ├── advanced-interaction-design/   # 通用高階互動設計原則參考
│   └── skills/                        # 18 份可跨專案複用之 Jetpack Compose 物理動效 SKILL.md
├── AGENT.md                           # AI 開發憲法與文件路由表
├── HANDOFF.md                         # AI 交接地圖、47 支檔案符號索引與踩坑不變量
├── SPEC.md                            # 系統規格、Room/DataStore/IPC 註冊表與 11 大動效契約
├── Milestone.md                       # v0.0.1 ~ v0.23.0 版本演進與 M10 Part 3+ 待辦路線圖
├── README.md                          # 專案入口總覽
└── WORKFLOW.md                        # 本文件
```

---

## 5. 常見問題排解 (`[TROUBLESHOOTING]`)

| 現象 | 原因與解法 |
| :--- | :--- |
| **`values-b+zh+Hant/strings.xml` 工具寫入失敗** | 部分 AI 編輯工具不支援含 `+` 號路徑；先編輯 `values-zh/strings.xml`，再用 PowerShell `Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force` 同步。 |
| **桌面 Widget 修改佈局後未更新** | 執行 `.\gradlew :app:installDebug` 後，於桌面移除該小工具重新拉出，或透過 App 內勾選任一項目觸發 `WidgetSyncManager.notifyDataChanged` 刷新。 |
| **Gradle 提示 SDK XML version 4 warning** | Android Studio Command-line tools 與 AGP 版本微小差異之無害警告，不影響編譯與打包。 |
| **`:app:testDebugUnitTest` 編譯失敗** | 既有 `MainScreenViewModelTest.kt` 引用舊版已移除之 `DataRepository`（詳見 [docs/AUDIT_TODO.md](docs/AUDIT_TODO.md) `BUG-02`）。 |
