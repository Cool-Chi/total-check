# TotalCheck — 設計系統、動效紀律與靜態守門（`docs/DESIGN_SYSTEM.md`）

> **視覺語言**：高對比觸感膠囊（`24.dp` 圓角）、三軌色彩系統、零重組物理動效

---

## 1. 三軌色彩系統與語意 Token

### 1.1 色彩套用優先序（`ui/theme/Theme.kt`）

1. **軌道 1 — Material 3 Dynamic Color**：`useDynamicColor == true` 且裝置為 Android 12+（API 31+）時，套用系統 Monet 動態取色色盤。
2. **軌道 2 — 自訂雙角色推導色盤（`UI-47d` / `data/theme/ThemeColorMath.kt` + `ui/theme/ThemeColorDerivation.kt`）**：當 `useDynamicColor == false` 且使用者設定 `customPrimaryArgb` 或 `customTertiaryArgb` 時啟用。套用自訂色彩會**自動關閉 `useDynamicColor`**，保留高對比表面基底，並自動計算符合 **WCAG 對比度 ≥ 4.2**（相對於 `surfaceContainerHigh`）之亮暗雙模式色票（含各 8 組預設色票）。
3. **軌道 3 — Curated 精選預設色盤（`data/theme/CorePaletteArgb.kt` + `ui/theme/Color.kt`）**：深色模式採 OLED 層次深色、淺色模式採戶外高可視暖白。

### 1.2 Curated 精選色盤精確對照表（對齊 `Color.kt` 實碼）

| 語意 Token | Curated Dark（OLED 深色） | Curated Light（高可視暖白） | 主要視覺用途與自訂推導規則 |
| :--- | :---: | :---: | :--- |
| `surface` / `background` | `#0E1116` | `#F8FAFC` | 畫面主背景（自訂色盤固定保留高對比基底） |
| `surfaceContainerLow` | `#12161C` | `#F1F5F9` | 已勾選**項目卡片**（搭配 `0.45f` 透明度與刪除線） |
| `surfaceContainer` | `#161B23` | `#EFF4F9` | **清單資訊卡**、**資訊卡設定面板**卡片、**全域設定面板** |
| `surfaceContainerHigh` | `#1C222B` | `#FFFFFF` | 未勾選**項目卡片**、彈窗容器、WCAG 4.2 對比度基準背景 |
| `surfaceContainerHighest` | `#252D38` | `#E2E8F0` | 狀態窗標籤面底色、滑桿底槽與高層級膠囊底色 |
| `primary` / `onPrimary` | `#38BDF8` / `#052433` | `#0284C7` / `#FFFFFF` | 主強調色：選中頁籤、自動復原藍框與圓點、清單提醒高亮（支援 `UI-47d` 主強調色自訂） |
| `primaryContainer` / `onPrimaryContainer` | `#0C4A6E` / `#E0F2FE` | `#E0F2FE` / `#0C4A6E` | 主強調容器底色與前景文字 |
| `tertiary` / `onTertiary` | `#F59E0B` / `#2B1800` | `#D97706` / `#FFFFFF` | 待備色（同步驅動 `secondary` 角色）：未勾選指示條、未完成進度條（支援 `UI-47d` 待備色自訂） |
| `tertiaryContainer` / `onTertiaryContainer` | `#452A00` / `#FEF3C7` | `#FEF3C7` / `#78350F` | 待備狀態膠囊底色與實心提醒鈴鐺前景色 |
| `onSurface` / `onSurfaceVariant` | `#F1F5F9` / `#94A3B8` | `#0F172A` / `#475569` | 主文字與次要資訊（如 `UI-27` 純視覺提醒時間、編輯鉛筆圖示） |
| `outline` / `outlineVariant` | `#475569` / `#2A323E` | `#94A3B8` / `#E2E8F0` | 焦點外框與膠囊細描邊 |

### 1.3 全端色彩一致性規則

- 儲存自訂色彩或切換主題後，必須同步驅動 `WidgetSyncManager` 更新 **`UI-48` 網格桌面小工具** 與 **`UI-49` 計數條桌面小工具**（經 `WidgetThemePalette` 呼叫純 ARGB `data/theme/CorePaletteArgb.kt` 與 `data/theme/ThemeColorMath.kt`）。
- 獨立透明浮層 **`UI-50` 通知延後刻度浮層**（`SnoozeOverlayActivity`）即時訂閱 `ThemeConfig`，自動套用一致之三軌色彩。
- 軌道 A Live Session 透過純離線 `LiveAccentColorResolver`（`data/liveupdate/LiveSurfaceModels.kt`）依序自 Android 12+ 動態取色（`system_accent1_200`）、`ThemeColorMath.deriveAccentPalette(customPrimaryArgb, darkTheme = true)` 或 `CorePaletteArgb.DARK_PRIMARY` 推導深色高對比強調色，確保超級島與通知膠囊對齊三軌主題色而不引入 Compose 依賴。

---

## 2. 字體、物理動效紀律與感官回饋原則

### 2.1 字體與數字對齊

- 統一使用 Material 3 字體階層（`ui/theme/Type.kt`）；所有時間讀數、進度計數、快捷定點時間（`00:00`/`06:00`/`12:00`/`18:00`）與延後浮層目標時間（`+XX 分鐘 → HH:mm`）必須啟用等寬數字（`fontFeatureSettings = "tnum"`），避免數值跳動引起版面水平抖動。

### 2.2 零重組物理動效紀律

- **18 項可複用物理動效技能庫**：完整數學模型、阻尼剛度與降級細節請按需查閱 `docs/skills/README.md` 與對應 `docs/skills/<skill>/SKILL.md`。
- **預設物理參數**：一般狀態轉場預設採用 `spring(dampingRatio = 0.8f, stiffness = 380f)`。
- **零重組管線強制規範**：高頻捲動、手勢拖曳、過捲動阻尼、進度條與刻度滑桿（含 `UI-50` 與 RMS 聲波光環）須將動畫狀態以 `() -> Float` 或 `Animatable` 傳入，**僅於 `graphicsLayer`、`drawBehind`、`drawWithContent` 或自訂 `Layout` Placement 階段讀取**，嚴禁於滑動每幀寫入 Composition 狀態。
- **無障礙動態降級**：所有動效皆須尊重 `LocalReducedMotion.current`，開啟減少動態效果時以 `snapTo`、純淡入淡出或略過波次呈現。

### 2.3 雙層感官回饋（觸覺與操作音效解耦）

- **短促段落感觸覺引擎（`TactileHaptics.kt` & `HapticWaveformCatalog.kt`）**：
  - 統一單一最佳標準波形庫（`HapticEffectBank`，啟動期預建零分配，**無**三檔強度切換）。
  - 根節點透過 `ProvideTactileHaptics` 以 `WeakReference<View>` 直通 OEM 系統手勢主動煞車通道（`FLAG_IGNORE_VIEW_SETTING`），並採三順位零拖尾回退（API 30+ 硬體原語 → API 29+ 預定義波形 → 4–8ms 尖峰脈衝），多段組合保留 `48–65ms` 靜音煞停空檔，`< 60ms` 連點先執行 `vibrator.cancel()` 搶佔防重疊。
- **純離線操作音效引擎（`TactileSounds.kt` & `SoundEffectCatalog.kt`）**：
  - 16 種語意音效由純 Kotlin 44.1 kHz PCM WAV 合成至 `cacheDir/tactile_sfx_v1/` 並預載於 `SoundPool`（`USAGE_ASSISTANCE_SONIFICATION`），支援 `[HOOK-06]` 以 `res/raw` 零侵入覆蓋（詳見 `docs/SOUND_EFFECTS_GUIDE.md`）。
  - **解耦與節制**：與觸覺分組開關完全獨立；音量完全跟隨系統且於系統靜音／震動模式自動靜音；連續列表捲動、邊界撞擊與蓄力脈衝刻意靜音以防聽覺疲勞。

---

## 3. UI 原語與靜態守門規則

### 3.1 專案核心 UI 原語清單

| 原語 / 元件 | 所在檔案 | 設計用途與關鍵紀律 |
| :--- | :--- | :--- |
| **`SlideOutCancelModifier` + `Tactile*` 按鈕家族** | `ui/main/tactile/SlideOutCancelModifier.kt`,`ui/main/tactile/TactileButtons.kt` | 提供 `Modifier.slideOutCancelClickable`,`TactileButton`,`TactileTextButton`,`TactileIconButton`(按下 `0.94f` 下沉,`44.dp` 滑出衰減取消,派發 `TactileClickFeedback`).**使用自訂 `.drawBehind`/`.background` 時,本修飾符必須置於繪製層之前**(見 `ADR-009`). |
| **`LiquidTabBar`** | `ui/main/modal/LiquidTabBar.kt` | 非對稱雙彈簧液態分段指示器（`UI-38`），用於 2–4 段模式與角色切換。 |
| **`ScopedModalHost` / `ModalPanelContainer`** | `ui/main/modal/ScopedModalOverlay.kt`、`ui/main/modal/ModalPanelContainer.kt` | 局部模態彈窗宿主（`UI-37`），記憶軟鍵盤高度首幀零跳動定錨並凍結背景 IME。 |
| **`LiquidFixedTagIconRow` / `TagPoolEditorSection`** | `ui/main/modal/LiquidFixedTagIconRow.kt`、`ui/main/modal/TagPoolEditorSection.kt`、`ui/main/modal/TagIconCatalog.kt` | 固定 6 格非滑動液態圖示選擇列＋「⋯」氣泡浮窗，以及全域／清單共用標籤池原地再編輯原語。 |
| **`ProvideTactileSounds` / `ProvideTactileHaptics`** | `ui/main/tactile/TactileSounds.kt`、`ui/main/tactile/SoundEffectCatalog.kt`、`ui/main/tactile/TactileHaptics.kt`、`ui/main/tactile/HapticWaveformCatalog.kt` | Activity 根節點感官引擎注入器，同時服務 `MainActivity` 與 `SnoozeOverlayActivity`。 |

### 3.2 靜態守門總檢規則表（單一機檢入口）

所有靜態防回歸規則統一由單一總檢腳本執行，不在文檔內重複維護長段腳本程式碼：

```powershell
powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -File scripts/verify-guards.ps1
```

| 守門編號 | 檢核面向 | 掃描範圍 | 規則判定標準 | 核准白名單 / 閘控豁免 |
| :--- | :--- | :--- | :--- | :--- |
| **`Guard 1`** | **純離線權限守門（Offline Permissions）** | `app/src/main/AndroidManifest.xml` | 僅允許核准之 **8 項純離線權限**（含 `POST_PROMOTED_NOTIFICATIONS`），嚴禁出現 `android.permission.INTERNET` | 無豁免 |
| **`Guard 2`** | **三語系鍵值對齊（i18n Key Parity）** | `app/src/main/res/values*/strings.xml` | `values`、`values-zh`、`values-b+zh+Hant` 之 `<string>` 與 `<string-array>` 鍵集合須 100% 相同（0 差集，現行鍵數基準見 `PROJECT_STATE.md`） | 無豁免 |
| **`Guard 3`** | **硬編碼色票守門（No Hardcoded Colors）** | `app/src/main/kotlin/com/example/totalcheck/ui/main/**`（含全部子套件遞迴掃描 `-Recurse`） | 禁止使用 `Color(0x<AARRGGBB>)` 直接寫死色碼，一律使用 `MaterialTheme.colorScheme`（Live Session / UI-51 / UI-52 均不得新增白名單例外） | 僅豁免 `ui/main/colorpicker/ThemeColorPickerModal.kt`（色相光譜常數與亮色塊勾號對比色） |
| **`Guard 4`** | **桌面小工具原生直出守門（Native Widget Engine）** | `app/src/main/kotlin/`、`data/widget/` | 嚴禁引入 `androidx.glance`；`setColorStateList` 僅限 `DirectWidgetRenderer.kt` 且必須包覆於 `Build.VERSION_CODES.S`（API 31+）閘控分支 | 允許 `DirectWidgetRenderer.kt` 於 API 31+ 閘控分支呼叫官方 API `RemoteViews.setColorStateList` |
| **`Guard 5`** | **Room 無損遷移守門（Room Lossless Migration）** | `app/src/main/kotlin/com/example/totalcheck/data/local/` | 嚴禁呼叫 `fallbackToDestructiveMigration` | 無豁免 |
| **`Guard 6`** | **Package 分層隔離守門（Layer Isolation）** | `app/src/main/kotlin/com/example/totalcheck/data/` | 嚴禁 `data/`（含 `data/liveupdate`）出現對 `com.example.totalcheck.ui.` / `androidx.compose.` 之依賴，以及 `data/parser/` 出現對 `android.` 之依賴 | **0 豁免、0 違規**（含原 8 支 `data/` 檔與 `DocumentUriReader.kt` 全數清零；任何違規立即 `[FAIL]`） |
| **`Guard 7`** | **治理文檔防殘留守門（Governance Docs Hygiene）** | 8 份核心治理文檔（`AGENTS.md`、`PROJECT_STATE.md`、`docs/` 6 份專冊） | 確認 8 份核心文檔齊備且不得出現跨專案名稱殘留字眼（詳見 `scripts/verify-guards.ps1` 規則） | 無豁免 |
| **`Guard 8`** | **版本號與 CHANGELOG 一致性守門（Version & CHANGELOG Parity）** | `app/build.gradle.kts`、`PROJECT_STATE.md`、`CHANGELOG.md` | `app/build.gradle.kts` 之 `versionName = "X.Y.Z"` 須與 `PROJECT_STATE.md` 標頭版本一致，且 `CHANGELOG.md` 須存在對應 `## [vX.Y.Z]` 區段 | 無豁免 |

### 3.3 Compose 編譯器穩定性設定（`app/compose_stability.conf`）

為在不引入任何 `androidx.compose.runtime.Immutable` 依賴至 `data/` 層的前提下，讓 Compose 編譯器將純資料模型視為穩定（Stable）以啟用可跳過重組（Skippable Recomposition），本機建置透過 `app/compose_stability.conf`（由 `app/build.gradle.kts` 的 `composeCompiler.stabilityConfigurationFiles` 掛載）宣告跨層純資料套件與型別之穩定性，現行全部 **6 條規則**如下：

- `com.example.totalcheck.data.preferences.*`（如 `ChecklistDisplayConfig`、`HapticSettings`、`SoundSettings`、`VoiceInputSettings`、`ThemeConfig`）
- `com.example.totalcheck.data.model.*`（如 `TagDefinition`）
- `com.example.totalcheck.data.local.*`（Room Entity 資料類別）
- `com.example.totalcheck.data.theme.*`（純 ARGB 色票與衍生色彩模型）
- `com.example.totalcheck.data.reminder.ReminderReliabilityStatus`（離線提醒權限與電池健檢狀態快照）
- `com.example.totalcheck.data.parser.*`（清單解析草稿與備份／傳輸結構化 Payload）
- **開發紀律**：`data/` 層新增資料類別嚴禁回頭加上 `@Immutable` 或 `@Stable` 註解，一律遵守不可變 `val` 屬性設計並透過 `app/compose_stability.conf` 維護穩定性契約，確保 `Guard 6` 持續維持 **0 豁免、0 違規**。

### 3.4 無障礙與觸控目標檢核（Accessibility & Touch Targets）

- **最小觸控目標**：所有可互動按鈕、圖示與列表觸控熱區原則上維持至少 `48.dp × 48.dp`（緊湊型視覺元件須透過外擴點擊熱區或適當內距補足可點範圍）。
- **語意與內容描述**：所有純圖示按鈕與互動狀態切換須提供三語系 `contentDescription` 或 `Modifier.semantics` 狀態描述；純裝飾性圖示明確標記 `contentDescription = null`。
- **對比度與動態降級**：自訂色彩推導須嚴格滿足 WCAG ≥ 4.2 對比度（由 `ThemeColorMath` 守門）；所有高頻物理動效均須支援 `LocalReducedMotion` 降級，手勢型操作須提供明確之點擊／非手勢替代路徑。

---

## 4. 多語系（i18n）與台灣繁體中文術語對照

### 4.1 三語系同步規範

- 所有使用者可見文字一律定義於下列三支檔案，鍵值集合須維持 **100% 一致（0 差集；現行總鍵數基準見 `PROJECT_STATE.md`）**：
  - `app/src/main/res/values/strings.xml`（英文預設）
  - `app/src/main/res/values-zh/strings.xml`（台灣繁體中文）
  - `app/src/main/res/values-b+zh+Hant/strings.xml`（繁體中文精確語系標籤）
- **含 `+` 號路徑同步指令**：部分編輯工具無法直接寫入含 `+` 之目錄，請先編輯 `values-zh/strings.xml`，再於 PowerShell 執行：
  ```powershell
  Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force
  ```

### 4.2 台灣繁體中文慣用語標準（嚴禁簡體字或非台灣慣用語）

| 建議統一用語（台灣繁體中文） | 嚴禁混用用語 | 適用介面情境 |
| :--- | :--- | :--- |
| **預設** | 默認 | 主題、色盤、語音引擎、顯示文案 |
| **設定** | 設置 | 全域設定面板、資訊卡設定面板 |
| **剪貼簿** | 剪貼板 | 快速輸入列貼上、單清單匯入匯出 |
| **匯入 / 匯出** | 導入 / 導出 | 單清單傳輸、全量 JSON 備份還原 |
| **螢幕 / 視窗** | 屏幕 / 窗口 | 權限引導、系統彈窗、延後浮層 |
| **資訊 / 狀態** | 信息 | 清單資訊卡、狀態提示 |
| **封存** | 歸檔 | 項目封存與封存管理區 |
| **復原** | 撤銷 / 撤回 | 底部提示條 Undo 操作 |
| **待備 / 已備** | 待辦 / 已勾選（僅預設清點語意） | 預設清點範本狀態短標（使用者可於 `UI-22c` 自訂） |
