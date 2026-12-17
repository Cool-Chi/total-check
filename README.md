<a id="top"></a>

<div align="center">
  <img src="docs/images/app-icon-transparent.png" width="128" alt="TotalCheck Logo" />

  <h1>TotalCheck（隨身清點板）</h1>

  <p>
    <strong>100% 純離線、單頁極速清點與觸感導向之原生 Android 隨身檢查板</strong><br />
    <em>100% Offline, Single-Page Native Android Checklist with Tactile Physics &amp; Native Widgets</em>
  </p>

  <p>
    <a href="#zh-tw">繁體中文</a> &nbsp;|&nbsp; <a href="#en">English</a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Version-v1.1.0-0284C7?style=flat-square" alt="Version v1.1.0" />
    <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+ (API 26–36)" />
    <img src="https://img.shields.io/badge/Kotlin-2.3.20-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Jetpack%20Compose-M3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose M3" />
    <img src="https://img.shields.io/badge/Room-v5-0F766E?style=flat-square" alt="Room v5" />
    <img src="https://img.shields.io/badge/Network-100%25%20Offline-16A34A?style=flat-square" alt="100% Offline" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-F59E0B?style=flat-square" alt="MIT License" /></a>
  </p>
</div>

---

<a id="zh-tw"></a>
## 繁體中文

<details>
<summary>快速目錄</summary>

- [核心功能](#zh-features)
- [技術規格與架構細節](#zh-specs)
- [系統與裝置相容性](#zh-compat)
- [快速開始與開發指令](#zh-quickstart)
- [架構與文件索引](#zh-docs)
- [不在範圍內的功能](#zh-out-of-scope)
- [Switch to English](#en)

</details>

> [!TIP]
> **快速認識 TotalCheck**：出門前想確認鑰匙、錢包、證件有沒有帶齊，最需要打開就能一眼看清的清單。TotalCheck 專為單手快速核對設計，勾選過的項目會留在原地不亂跳，搭配長按刪除、拖曳排序、離線語音快速新增，以及不開主程式就能直接延後提醒的透明小浮層和桌面小工具，讓你照著固定順序輕鬆對完每一項；所有資料與提醒都在手機本機處理，不需連網也不用登入帳號。

---

<a id="zh-features"></a>
### 核心功能

- **單頁多清單與原地清點**：頂部頁籤列支援橫向切換、拖曳排序與雙擊改名；項目卡片勾選後留在原位不沉底，方便依固定動線逐一核對，「只看未帶」與標籤篩選可隨時切換視角。
- **高觸感手勢與防誤觸操作**：長按項目邊框填滿刪除環即可刪除，4 秒內連續刪除會加速；按住右側拖曳手把可上下換位排序，雙清單與全量編輯皆附帶底部提示條復原鍵，避免誤刪。
- **離線精準鬧鐘與單手延後浮層（`UI-50`）**：支援清單級與單品級「清點提醒」及「定時自動復原」，涵蓋單次、指定日期、週期與略過一次；通知欄直接提供「延後／已帶／關閉」三鍵，點擊延後會開啟透明單手刻度浮層，滑動選定 5～60 分鐘放手即完成排程，不必拉起主畫面。
- **純離線語音快速新增**：底部輸入列右側按鈕可在「送出」與「語音輸入」間切換，支援短按自動停頓與長按放開即停兩種手勢，搭配即時草稿串流與聲波光環，無須連網即可口述新增項目。
- **智慧文本與檔案匯入**：新建清單時可直接貼上純文字、Markdown 核取清單、表格、CSV/TSV 或 JSON，或選取本機檔案自動解析為清點項目並即時預覽微調。
- **雙層標籤與雙設定面板**：區分全域實心標籤與清單專屬空心標籤（每項最多 2 個），可於項目狀態窗翻轉快切或原地再編輯；長按清單資訊卡可展開 4 卡輪播設定區（標籤管理、封存區、匯入匯出、自訂顯示文字），頂部齒輪按鈕則提供語言切換、觸覺與操作音效開關、權限健檢、離線語音管理與全量 JSON 備份還原。
- **雙形態原生桌面小工具**：提供自適應 1/2/3 欄「網格桌面小工具（`UI-48`）」與單列「計數條桌面小工具（`UI-49`）」，每個小工具實例各自記憶所選清單與篩選狀態，支援桌面直接勾選、兩段式重置與三軌色彩同步。
- **三軌色彩與雙感官回饋**：可選用系統動態取色、精選亮暗色盤（OLED 深色／高可視暖白）或雙角色自訂配色；短促段落感觸覺與 16 語意純離線操作音效分開控制，音量跟隨系統並於靜音／震動模式自動靜音。

<a id="zh-specs"></a>
<details>
<summary><strong>展開檢視技術規格與架構細節</strong></summary>

| 領域模組 | 關鍵設計與規格細節 |
|---|---|
| **單模組分層與套件治理（Phase 1・3・8）** | `data/` 與 UI 嚴格分離（Guard 6 零豁免、零債務），啟用 `app/compose_stability.conf`；`ui/main/` 收斂為根目錄 17 檔與 10 個功能子套件，切斷全部 5 組雙向循環依賴，並將大型檔案模組化瘦身至 650 行以內 |
| **單頁觸感膠囊與 Compose 效能（Phase 4・5・7）** | `24.dp` 高對比膠囊列（`CapsuleCheckItemRow`）、`ORDER BY sortOrder ASC, id DESC` 原位排序不沉底；保留 `ImmutableList` / `ImmutableMap` 透傳至 `UI-11`、`UI-24`、`UI-35`、`UI-37`，消除進度條、勾選、色彩與 3D 翻轉逐幀重組熱點；行內編輯採 `imeAnimationTarget` 單次鎖定置中 |
| **智慧文本／檔案雙模式解析** | 純 Kotlin `ChecklistTextParser` 支援單行分隔、Markdown、表格、CSV/TSV 與 `totalcheck.checklist.v1` JSON（`data/parser/` 零 `android.*` 依賴）；`DocumentUriReader` 強制 `2 MB` SAF 串流讀取上限防 OOM |
| **雙層標籤與自訂堆疊列表** | `StackedCardScrollLayout`（`UI-23`）於自訂 `Layout` Placement 完成頂底 3 層立體堆疊壓縮、鄰項波紋與手風琴過捲動；`TagCatalog` 編解碼實心全域／空心清單標籤，支援原地再編輯與批次同步 |
| **離線鬧鐘、併發安全與延後浮層（Phase 2・7）** | `KIND_REMINDER` 與延後採 `setAlarmClock` 免疫 Doze，`KIND_AUTO_RESTORE` 採 `setExactAndAllowWhileIdle` 靜默重置；背景接收器補齊 `CoroutineExceptionHandler` 與 `goAsync()` + 10 秒 `PARTIAL_WAKE_LOCK`，`runSuspendCatching` 防吞 `CancellationException` 並鉗制延後下界（至少 1 分鐘）；`SnoozeOverlayActivity`（`UI-50`）以隔離任務棧提供 8 段非線性等距刻度滑桿 |
| **純離線語音快速輸入** | `OfflineSpeechController` 與 `OfflineSpeechDiagnostics` 支援顯式 `RecognitionService` 綁定、多引擎級聯重試與重試防競態、Android 13+ 離線語系模型檢測與 `triggerModelDownload` 系統委派下載、`drawBehind` 零重組 RMS 聲波光環 |
| **雙形態原生桌面小工具** | 嚴格使用原生 `RemoteViews` XML 直出引擎（`DirectWidgetRenderer`，無 Jetpack Glance）；`UI-48`（`2x2+`）與 `UI-49`（`2x1~4x1`）依 `appWidgetId` 隔離狀態，採 `WidgetSyncManager` 單通道序列化管線、失敗回滾、孤兒鍵清理、`45ms` 防抖合併與 `260ms` 水波紋延遲 |
| **三軌色彩與雙感官引擎** | `Theme.kt` 依「Dynamic Color > `UI-47d` 自訂雙角色推導（WCAG ≥ 4.2）> Curated 預設」套用並快取漸層 `Brush` 確保零卡頓拖曳；`TactileHaptics` 採 View 手勢直通與單一標準波形組，`TactileSounds` 以純 Kotlin 44.1 kHz PCM WAV 合成 16 語意音效（`@Synchronized`、`.tmp` 原子寫入與 R8 安全 `fileKey`） |
| **持久化、原子交易與三語系資源** | Room `v5`（4 表、4 支無損遷移，禁用破壞性遷移）+ DataStore（18 靜態鍵＋2 組動態鍵）+ `totalcheck.app_backup.v1` 單次原子備份還原（覆寫成功後於主執行緒重置 UI 狀態），`toggleItemChecked` 收斂為單一 `withTransaction`；`values` / `values-zh` / `values-b+zh+Hant` 各 **423 鍵**（`420 <string> + 3 <string-array>`）100% 對齊 |
| **測試覆蓋與靜態守門（Phase 6–9）** | 全專案共 **179 支 `.kt`**、**96 項**純 JVM 單元測試全數通過（含共用 `TestFakes`、樂觀覆蓋層、備份協作與 2 MB 串流上限）、儀器冒煙測試通過編譯；`scripts/verify-guards.ps1` 執行 8 項靜態守門（含 Guard 3 遞迴掃描 `ui/main/**`）並於架構文檔建立 12 功能域單跳路由表 |

</details>

---

<a id="zh-compat"></a>
### 系統與裝置相容性

| 系統版本 / OEM 環境 | 精準鬧鐘與背景排程 | 動態取色（Dynamic Color） | 桌面小工具圓角與著色 | 純離線語音輸入 |
|---|---|---|---|---|
| **Android 13–17 (API 33–37)** | `setAlarmClock` 精準觸發；支援通知權限即時申請與健檢 | 完整支援系統 Monet 取色與三軌切換 | API 31+ 官方 `setColorStateList` 與動態圓角 | 支援 `RecognitionSupport` 離線語系檢測與委派下載模型 |
| **Android 12 / 12L (API 31–32)** | 支援精準鬧鐘與 `SCHEDULE_EXACT_ALARM` 授權跳轉 | 完整支援系統 Monet 取色與三軌切換 | API 31+ 官方 `setColorStateList` 與動態圓角 | 採 `RecognitionService` 顯式綁定與兩段式降級檢測 |
| **Android 8.0–11 (API 26–30)** | 支援精準鬧鐘排程與 12 小時過期補發 | 自動切換至自訂雙角色或 Curated 精選色盤 | 自動回退靜態 Drawable 與 `<ListView>` Service Adapter | 支援系統離線引擎或切換系統語音彈窗模式 |
| **Xiaomi HyperOS / 第三方 OEM 系統** | 權限健檢卡片自動辨識並引導開啟自啟動／無限制省電 | 依底層 Android API 版本自動對應 | 完整保留小工具雙向同步與兩段式重置防誤觸 | 內建多引擎顯式綁定級聯重試，相容系統自帶語音服務 |

---

<a id="zh-quickstart"></a>
### 快速開始與開發指令

1. **取得專案原始碼**
   ```powershell
   git clone https://github.com/Cool-Chi/total-check.git
   cd total-check
   ```
2. **設定 Release 簽名金鑰（僅建置 Release APK 時需要）**
   ```powershell
   Copy-Item keystore.properties.example keystore.properties
   # 編輯 keystore.properties，填入本機 *.jks 路徑、密碼與 keyAlias（此檔已列入 .gitignore，嚴禁提交）
   ```
3. **執行靜態守門與單元測試（每次修改必跑）**
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
   .\gradlew testDebugUnitTest
   ```
4. **安裝 Debug 版本至連接裝置**
   ```powershell
   .\gradlew :app:installDebug
   ```
5. **建置啟用 R8 與資源壓縮之 Release APK**
   ```powershell
   .\gradlew :app:assembleRelease
   # 產出路徑：app/build/outputs/apk/release/app-release.apk
   ```

---

<a id="zh-docs"></a>
### 架構與文件索引

| 文件 | 說明 |
|---|---|
| [AGENTS.md](AGENTS.md) | 專案治理憲法、按需讀取路由表、架構鐵律與雙遠端發版規範 |
| [PROJECT_STATE.md](PROJECT_STATE.md) | `v1.1.0` 現況快照、M0～`v1.1.0`（Phase 1–9）里程碑、179 支 `.kt` 索引與 `[HOOK-01..06]` 掛鉤狀態 |
| [CHANGELOG.md](CHANGELOG.md) | 繁體中文版本更新歷史與 Keep a Changelog 發版紀錄 |
| [LICENSE](LICENSE) | 本專案採用之 MIT 開放原始碼授權條款 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 單模組 Package 分層隔離矩陣、12 功能域 AI 單跳路由表、UDF 資料流與背景安全邊界 |
| [docs/DATA_CONTRACTS.md](docs/DATA_CONTRACTS.md) | Room `v5` 綱要、DataStore 鍵表、備份 JSON 格式、位元位移 IPC 與權限註冊表 |
| [docs/COMPONENTS.md](docs/COMPONENTS.md) | 54 項現役 UI 元件正式命名、`testTag` 與子套件定位總表 |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | 三軌色彩系統、零重組物理動效、感官回饋與靜態守門規則 |
| [docs/DECISIONS.md](docs/DECISIONS.md) | 核心架構決策紀錄（ADR）與防回歸不變量 |
| [docs/PLAYBOOKS.md](docs/PLAYBOOKS.md) | UI、資料庫、桌面小工具、AI Studio 中繼與發版收尾標準作業劇本 |
| [docs/SOUND_EFFECTS_GUIDE.md](docs/SOUND_EFFECTS_GUIDE.md) | 16 語意純離線操作音效設計與 `[HOOK-06]` `res/raw` 客製替換指南 |

---

<a id="zh-out-of-scope"></a>
### 不在範圍內的功能（Out of Scope）

> [!NOTE]
> 為維持純離線隨身清點板的定位與系統穩定性，以下項目不在支援範圍內：
> - **雲端帳號與網路同步**：全機純離線運作，不宣告 `INTERNET` 權限，不提供帳號登入或雲端同步服務。
> - **使用行為遙測**：不嵌入任何分析、追蹤或錯誤回報 SDK。
> - **Jetpack Glance 桌面小工具**：桌面小工具堅持採用原生 `RemoteViews` XML 直出引擎，確保跨版本視覺、動畫與狀態同步可控性。

<p align="right"><a href="#top">↑ 回到頂部</a></p>

---

<a id="en"></a>
## English

<details>
<summary>Table of Contents</summary>

- [Core Features](#en-features)
- [Technical Specs & Architecture](#en-specs)
- [System & Device Compatibility](#en-compat)
- [Quick Start & Development Commands](#en-quickstart)
- [Architecture & Documentation Index](#en-docs)
- [Out of Scope](#en-out-of-scope)
- [Switch to 繁體中文](#zh-tw)

</details>

> [!TIP]
> **At a Glance**: Checking off keys, wallet, and essentials before heading out should be fast and effortless. TotalCheck is built for one-handed speed: checked items stay right where you left them, paired with hold-to-delete, drag-to-reorder, offline voice entry, home screen widgets, and a quick snooze overlay right from your notifications. Everything runs locally on your phone with no internet connection or account required.

---

<a id="en-features"></a>
### Core Features

- **Single-Page Multi-Checklist & In-Place Checking**: Switch checklists via the scrollable top tab bar with drag-to-reorder and double-tap inline renaming. Checked items stay in place instead of sinking to the bottom, preserving spatial memory, while "Unchecked Only" and tag filters let you focus in one tap.
- **Tactile Gestures & Mistake-Proof Controls**: Long-press any item card to fill the clockwise perimeter delete ring (consecutive deletes within 4 seconds accelerate); drag the right handle to reorder with magnetic feedback, and recover accidental deletes, resets, archives, or migrations via the snackbar undo action.
- **Offline Exact Alarms & One-Handed Snooze Overlay (`UI-50`)**: Configure list-level or item-level reminders and scheduled auto-restore (once, specific date, recurring weekdays, or skip-next). Notifications offer three direct actions ("Snooze / Adjust", "Done", "Dismiss"), and tapping snooze launches a transparent, isolated-task scale overlay (5–60 minutes) without opening the main app.
- **100% Offline Voice Input**: The quick input bar button morphs between Send and Voice Input, supporting tap-to-auto-pause or press-and-hold-to-stop with real-time streaming drafts and a zero-recomposition RMS audio halo.
- **Smart Text & File Import**: Paste plain lists, Markdown checklists/tables, CSV/TSV, or JSON—or pick a local text file—to preview and edit parsed items before creating a checklist.
- **Two-Tier Tags & Dual Settings Panels**: Organize items with solid global tags and hollow per-list tags (up to 2 per item), flip the item status pill in 3D for quick toggling, long-press the checklist info card for a 4-card carousel settings panel (tags, archive, import/export, custom display wording), or open global settings for language switching, decoupled haptics & sound effects, reliability diagnostics, offline speech management, and full JSON backup/restore.
- **Dual Native Home Screen Widgets**: Choose between an adaptive 1/2/3-column Checklist Grid Widget (`UI-48`) and a compact Counter Bar Widget (`UI-49`). Each widget instance isolates its own checklist selection and filter state, supporting direct check-off, two-step reset, and custom theme synchronization.
- **Three-Track Color Engine & Decoupled Sensory Feedback**: Switch between Android 12+ Dynamic Color, curated OLED Dark / Warm Daylight palettes, or dual-role custom theme colors (`UI-47d`). Short, crisp tactile haptics and 16 offline synthesized sound effects are independently configurable and automatically respect system silent/vibrate modes.

<a id="en-specs"></a>
<details>
<summary><strong>Expand Technical Specifications & Architecture Details</strong></summary>

| Subsystem | Design & Specification Highlights |
|---|---|
| **Single-Module Layering & Package Governance (Phases 1, 3, 8)** | Strict `data/` vs. UI separation (zero Guard 6 exemptions or debt) backed by `app/compose_stability.conf`; `ui/main/` reorganized into 17 root coordinators and 10 functional sub-packages, breaking all 5 bidirectional dependency cycles and slimming large files to `<= 650` lines |
| **In-Place Capsule List & Compose Performance (Phases 4, 5, 7)** | `24.dp` tactile capsules (`CapsuleCheckItemRow`) ordered strictly by `ORDER BY sortOrder ASC, id DESC`; preserves `ImmutableList`/`ImmutableMap` passthrough to `UI-11`, `UI-24`, `UI-35`, and `UI-37`, eliminating per-frame recomposition hotspots across progress bars, check states, theme transitions, and 3D flips; inline editing locks centering once via `imeAnimationTarget` |
| **Dual-Mode Parser & Safe File I/O** | Pure Kotlin `ChecklistTextParser` handles single-line, Markdown, tables, CSV/TSV, and `totalcheck.checklist.v1` JSON (`data/parser/` has zero `android.*` dependencies); `DocumentUriReader` enforces a strict `2 MB` SAF stream read cap against OOM |
| **Two-Tier Tags & Stacked List Layout** | `StackedCardScrollLayout` (`UI-23`) performs 3-layer top/bottom perspective stacking, neighbor ripple waves, and accordion overscroll inside custom `Layout` placement; `TagCatalog` encodes solid global and hollow checklist-scoped tags with inline re-editing and batch sync |
| **Offline Scheduling, Concurrency & `UI-50` Overlay (Phases 2, 7)** | `KIND_REMINDER` and snoozes use `setAlarmClock` to bypass Doze, while `KIND_AUTO_RESTORE` resets silently via `setExactAndAllowWhileIdle`; background receivers add `CoroutineExceptionHandler` with `goAsync()` + 10s `PARTIAL_WAKE_LOCK`, `runSuspendCatching` preserves `CancellationException`, and `scheduleSnooze` clamps `delayMinutes >= 1`; `SnoozeOverlayActivity` runs in an isolated task with an 8-step non-linear equidistant slider |
| **Offline Speech Pipeline** | `OfflineSpeechController` and `OfflineSpeechDiagnostics` perform explicit `RecognitionService` discovery with multi-engine fallback and retry race guards, Android 13+ `RecognitionSupport` checks, `triggerModelDownload` delegation, and `drawBehind` RMS halo rendering |
| **Native `RemoteViews` Widgets** | Built strictly on native `RemoteViews` XML (`DirectWidgetRenderer`, zero Jetpack Glance); `UI-48` (`2x2+`) and `UI-49` (`2x1~4x1`) isolate preferences by `appWidgetId` via `WidgetSyncManager`'s single-channel serialized pipeline with rollback, orphan key cleanup, `45ms` debounce, and `260ms` ripple delay |
| **Three-Track Theme & Dual Sensory Engine** | `Theme.kt` resolves `Dynamic Color > Custom Dual-Role Derivation (WCAG >= 4.2) > Curated Palette` with cached gradient `Brush`es for jank-free dragging; `TactileHaptics` uses View-system gesture channels with a unified waveform bank, while `TactileSounds` synthesizes 16 44.1 kHz PCM WAV cues in pure Kotlin for `SoundPool` (`@Synchronized`, `.tmp` atomic writes, R8-safe `fileKey`) |
| **Persistence, Atomic Transactions & Tri-Locale Parity** | Room `v5` (4 tables, 4 lossless migrations, destructive migration banned) + Preferences DataStore (18 static keys + 2 dynamic widget key templates) + single-transaction `totalcheck.app_backup.v1` JSON backup/restore (resetting UI state on the main thread only after overwrite succeeds) and single-transaction `toggleItemChecked`; `values`, `values-zh`, and `values-b+zh+Hant` stay 100% aligned at **423 keys** (`420 <string> + 3 <string-array>`) |
| **Test Coverage & Static Guards (Phases 6–9)** | **179 `.kt` files** total with **96** pure-JVM unit tests passing (shared `TestFakes`, optimistic overlay, backup coordinator, 2 MB stream cap) and `assembleDebugAndroidTest` verified; `scripts/verify-guards.ps1` enforces 8 static guards (including recursive Guard 3 across `ui/main/**`) alongside a 12-domain single-hop doc routing table |

</details>

---

<a id="en-compat"></a>
### System & Device Compatibility

| Platform / OEM Environment | Exact Alarms & Background | Dynamic Color | Widget Corners & Tinting | Offline Voice Input |
|---|---|---|---|---|
| **Android 13–17 (API 33–37)** | `setAlarmClock` exact delivery; runtime notification permission & diagnostics | Full system Monet extraction & three-track switching | API 31+ `setColorStateList` & system rounded corners | `RecognitionSupport` checks & system-delegated offline model download |
| **Android 12 / 12L (API 31–32)** | Exact alarm scheduling & `SCHEDULE_EXACT_ALARM` settings deep link | Full system Monet extraction & three-track switching | API 31+ `setColorStateList` & system rounded corners | Explicit `RecognitionService` binding with two-stage fallback |
| **Android 8.0–11 (API 26–30)** | Exact alarm delivery & 12-hour missed-alarm recovery | Falls back to custom dual-role or Curated palettes | Static drawable fallback & `<ListView>` Service Adapter | System offline engine or system speech dialog fallback |
| **Xiaomi HyperOS / OEM Skins** | Built-in reliability check detects and guides users to autostart & battery settings | Follows underlying Android API level | Full bidirectional sync & two-step reset guard | Multi-engine explicit `ComponentName` cascade for OEM speech services |

---

<a id="en-quickstart"></a>
### Quick Start & Development Commands

1. **Clone the repository**
   ```powershell
   git clone https://github.com/Cool-Chi/total-check.git
   cd total-check
   ```
2. **Configure Release Signing (only required for Release builds)**
   ```powershell
   Copy-Item keystore.properties.example keystore.properties
   # Fill in your local *.jks path, passwords, and keyAlias (gitignored; never commit secrets)
   ```
3. **Run Static Guards & Unit Tests (mandatory verification)**
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
   .\gradlew testDebugUnitTest
   ```
4. **Install Debug Build to a Connected Device**
   ```powershell
   .\gradlew :app:installDebug
   ```
5. **Build Minified Release APK (R8 + Resource Shrinking)**
   ```powershell
   .\gradlew :app:assembleRelease
   # Output: app/build/outputs/apk/release/app-release.apk
   ```

---

<a id="en-docs"></a>
### Architecture & Documentation Index

| Document | Purpose |
|---|---|
| [AGENTS.md](AGENTS.md) | Governance constitution, context routing table, architectural invariants, and release workflow |
| [PROJECT_STATE.md](PROJECT_STATE.md) | `v1.1.0` snapshot, M0–`v1.1.0` (Phases 1–9) roadmap, 179 Kotlin file index, and `[HOOK-01..06]` status |
| [CHANGELOG.md](CHANGELOG.md) | Keep a Changelog release history (Traditional Chinese) |
| [LICENSE](LICENSE) | MIT License text |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Single-module package dependency matrix, 12-domain single-hop routing table, UDF data flow, and background boundaries |
| [docs/DATA_CONTRACTS.md](docs/DATA_CONTRACTS.md) | Room `v5` schema, DataStore keys, JSON codecs, bit-shifted IPC, and permission registry |
| [docs/COMPONENTS.md](docs/COMPONENTS.md) | Registry of 54 active UI components (`UI-01`–`UI-50`), `testTag`s, and sub-package locations |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | Three-track color tokens, zero-recomposition motion rules, sensory engines, and static guards |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Architecture Decision Records (ADRs) and anti-regression invariants |
| [docs/PLAYBOOKS.md](docs/PLAYBOOKS.md) | Standard Operating Procedures for UI, Room migrations, widgets, AI Studio relay, and releases |
| [docs/SOUND_EFFECTS_GUIDE.md](docs/SOUND_EFFECTS_GUIDE.md) | 16-cue offline sound synthesis guide and `[HOOK-06]` `res/raw` override instructions |

---

<a id="en-out-of-scope"></a>
### Out of Scope

> [!NOTE]
> To keep TotalCheck strictly offline, lightweight, and deterministic, the following are out of scope:
> - **Cloud Accounts & Network Sync**: 100% offline by design with zero `INTERNET` permission and no account or cloud sync backend.
> - **Usage Telemetry**: No analytics, tracking, or crash reporting SDKs.
> - **Jetpack Glance Widgets**: Home screen widgets exclusively use native `RemoteViews` XML rendering for deterministic cross-API styling, animations, and state isolation.

<p align="right"><a href="#top">↑ Back to Top</a></p>
