<!-- tpl: DESIGN_SYSTEM v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 設計系統 (`docs/DESIGN_SYSTEM.md`)

> 寫入者: AI Studio 於收尾 Phase 寫入 (AGENTS §5.3), 本機審. 視覺語言: 高對比觸感膠囊, 三軌色彩系統, 零重組物理動效. 色碼與物理常數以實碼為準, 本檔僅存實碼指標 (`路徑#符號`); UI 原語紅線之家為 §3.

## 1. 語意 Token

| 語意角色 | 程式碼路徑#符號 |
| :--- | :--- |
| 三軌主題入口 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Theme.kt#TotalCheckTheme` |
| 深色精選色盤 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Theme.kt#CuratedDarkColorScheme` |
| 淺色精選色盤 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Theme.kt#CuratedLightColorScheme` |
| 主強調與容器 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Color.kt#DarkPrimary` |
| 待備色與容器 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Color.kt#DarkTertiary` |
| 文字與描邊 | `app/src/main/kotlin/com/example/totalcheck/ui/theme/Color.kt#DarkOnSurface` |
| 對比推導 | `app/src/main/kotlin/com/example/totalcheck/data/theme/ThemeColorMath.kt#ThemeColorMath` |

三軌: Dynamic Color (API 31+) -> 自訂 (關 useDynamicColor, 保留高對比 surface 基底, WCAG >= 4.2, ADR-009) -> Curated. 存自訂色或切主題必須同步 WidgetSyncManager 更新 UI-48/UI-49; UI-50 與 LiveAccentColorResolver 同軌.

### 1.1 統一圖示系統與深淺通知表面著色

- **20 組 (4 組 x 5 欄) 成對 XML 向量圖示庫**: 由 `data/model/AppIconCatalog.kt#AppIconCatalog` 定義 4 語意分組 (`MARK` 標記 / `CARRY` 隨身 / `LIFE` 生活 / `WORK` 事務) x 5 欄共 20 組標準鍵 (相容映射舊標籤鍵 `bolt`->`star`, `flight`->`luggage`, `build`->`folder`, 未知鍵回退 `offer`), 經 `data/common/AppIconDrawableRegistry.kt#AppIconDrawableRegistry` 對應至 40 支純白 2D XML VectorDrawable (`ic_app_*_solid` 與 `ic_app_*_outlined`), 全域標籤與即時動態採實心 (`outlined = false`), 清單標籤採空心 (`outlined = true`), 嚴禁混用 (ADR-010)
- **深淺通知表面自動著色與 1..2 字素簇繪製**: 由 `data/liveupdate/LiveIconBitmapRenderer.kt#LiveIconBitmapRenderer` 依通知背景深淺自動套色: 深色表面 (超級島小島/未展開大島/展開態, 夜間焦點卡片與系統夜間模式大圖示) 著純白 (`DARK_SURFACE_TINT_ARGB`), 淺色表面 (日間焦點卡片與系統日間模式大圖示) 著深灰 (`LIGHT_SURFACE_TINT_ARGB`); 向量圖示留 4% 內距防裁切; 自訂 1..2 字素簇文字依字數自動縮放粗體居中並隨表面著色, 彩色 Emoji 不套用 `ColorFilter` 以保留原色 (ADR-016)

### 1.2 超級島未展開態, 展開態 DIY `RemoteViews` 與降級路徑規格

- **未展開小島與大島 (零圓環 + 防挖孔遮擋)**: 全面移除小島與大島進度圓環 (`setSmallIslandCircularProgress` / `setBigIslandProgressCircle`); 小島統一採純 2D 圖示 `setSmallIsland`; 大島左側全狀態僅放純 2D 圖示避讓中央挖孔, 右側依狀態分流: 定時進行中走 `setBigIslandCountdown` 顯示原生即時倒數, 24hr 常駐清單走 `setBigIslandInfo` 顯示 `checked/total`, 24hr 常駐單項目顯示精簡常駐標記 (`常駐` / `ON`), 反悔寬限態顯示復原標記 (`復原` / `Undo`) (ADR-016)
- **展開態根容器與握把分流**: `live_island_card_dark.xml` / `live_island_card_light.xml` 根容器採 `minHeight="84dp"`, `gravity="center_vertical"`, 內距水平 `16dp` / 垂直 `12dp`, 全版面零 `<View>` 標籤 (`HyperIslandLiveRenderer`). 單項目態省略 `Notification.contentIntent` 消除系統底部握把 (高度貼齊原生手電筒卡片並於根容器綁定點擊開啟 App), 清單態維持 `contentIntent` 保留系統握把 (ADR-016)
- **展開態上半部主資訊與毛玻璃膠囊按鈕**: 左側主圖示 `42dp` (向量內距 `4%`); 標題 `16sp` Bold, 副標 `13sp` (深色面 60% 白 `#99FFFFFF` / 淺色面 `#FF636366`); 右側動作鈕採 `68dp x 42dp` 毛玻璃半透明膠囊 (`#2BFFFFFF` 深色 / `#FF3E3E40` 淺色), 臨期按需顯示 `+30 分` 與主動作鈕 (`已備` / `復原`)
- **展開態清單底部一體式膠囊導覽條**: 僅於清單未勾選項目 `>= 2` 項時顯示 `34dp` 高一體式低對比膠囊導覽條 (`#14FFFFFF` 深色 / `#121C1C1E` 淺色, `layout_marginTop="12dp"`, `layout_marginBottom="8dp"` 與系統握把保留留白), 內含左右 `48dp x 34dp` 透明背景箭頭鈕 (內距水平 `13dp` / 垂直 `6dp`, 呈現 `22dp` 向量箭頭, 淺色面採深灰箭頭) 與 `LiveLocatorBarRenderer` 繪製之 `540x40` 路線 A 加寬 7 格滑動視窗純定位條 (ADR-016)
- **Android 16 與 Legacy 降級路徑對齊**: `Android16LiveUpdateRenderer` 與 `LegacyOngoingLiveRenderer` 清單態 `+30 分` 動作鈕閘控與 DIY 卡片一致 (`!isAlwaysOn && isExpiringSoon && !isPendingCloseUndo`), 且 24hr 常駐態一律關閉 `showWhen` / `usesChronometer` 並顯示常駐文案 (ADR-016)

## 2. 字體與動效紀律

- 統一採用 Material 3 字體階層 (`ui/theme/Type.kt`), 時間讀數, 進度計數, 快捷定點時間與延後浮層目標時間必須啟用等寬數字 (`tnum`) (ADR-019)
- 物理動效模型與預設彈簧參數以實碼及 `docs/skills/README.md` 為準, 不於文件硬寫物理數值 (ADR-019)
- 高頻捲動, 手勢, 進度條與滑桿動效僅於 `graphicsLayer`/`drawBehind`/`drawWithContent`/`Layout` Placement 讀取, 嚴禁每幀寫入 Composition (ADR-006, ADR-007, ADR-019)
- 所有動效皆須尊重 `LocalReducedMotion.current` 無障礙動態降級, 開啟減少動態時以 `snapTo` 或淡入淡出呈現 (ADR-019)
- 觸覺統一單一標準波形庫 `HapticEffectBank` (無三檔強度), 多段保留靜音煞停空檔並於連點搶佔防重疊 (ADR-014)
- 純離線操作音效與觸覺開關解耦, 音量隨系統靜音且連續捲動刻意靜音, 詳見 `docs/SOUND_EFFECTS_GUIDE.md` (ADR-014)

## 3. UI 原語與靜態守門

### 3.1 UI 原語

| 原語 | 所在檔案 (`ui/main/`) | 核心紀律 |
| :--- | :--- | :--- |
| `SlideOutCancelModifier` + `Tactile*` | `tactile/SlideOutCancelModifier.kt`, `TactileButtons.kt` | 按壓下沉與滑出取消; 自訂 `.drawBehind`/`.background` 時必須置於繪製層之前 (`ADR-009`) |
| `LiquidTabBar` | `modal/LiquidTabBar.kt` | 非對稱雙彈簧液態分段指示器 (`UI-38`), 用於 2~4 段切換 |
| `ScopedModalHost` / `ModalPanelContainer` | `modal/ScopedModalOverlay.kt`, `ModalPanelContainer.kt` | 局部彈窗宿主 (`UI-37`), 記憶鍵盤高度首幀定錨並凍結背景 IME |
| `AppIconPickerRow` / `AppIconLibraryPopup` | `modal/AppIconPickerRow.kt`, `modal/AppIconLibraryPopup.kt` | 全 App 共用固定 6 格非滑動雙彈簧液態圖示軌 (`PURE_ICONS` 常用 5 鍵 / `WITH_DEFAULT_BELL` 預設鈴鐺 + 常用 4 鍵, 第 6 格支援非常用圖示或 1..2 字素簇預覽, 彩色 Emoji 避開反色重疊) 與向下展開優先 4x5 語意分組捲動浮窗 (預設向下展開, 僅視口底部不足時安全位移或改向上展開, 高度上限 `240.dp`, 展開彈簧/收合線性並於 `graphicsLayer` 零重組驅動且遵守 `LocalReducedMotion`, 取代已移除之 `LiquidFixedTagIconRow` / `MoreTagIconsPopup`) |
| `TagPoolEditorSection` | `modal/TagPoolEditorSection.kt` | 全域實心與清單空心標籤池共用輸入列, 晶片流與原地再編輯原語 (內嵌 `AppIconPickerRow`) |
| `ProvideTactileSounds` / `ProvideTactileHaptics` | `tactile/TactileSounds.kt`, `TactileHaptics.kt` | Activity 根節點感官引擎注入器 (`MainActivity` 與 `SnoozeOverlayActivity`) |

### 3.2 靜態守門對照

單一機檢入口: `scripts/verify-guards.ps1` (不在文件重複維護腳本程式碼).

| 守門編號 | 檢核面向 | 掃描範圍 | 規則判定標準 | 核准白名單 |
| :--- | :--- | :--- | :--- | :--- |
| `Guard 1` | 純離線權限 | `AndroidManifest.xml` (+ `-CheckMergedManifest`) | 原始 Manifest 嚴格限 8 項離線權限 (0 `INTERNET`, `ADR-004`); `-CheckMergedManifest` 須驗證最新合併產物 (禁讀過期檔, 僅額外允許 AndroidX 內部簽章權限) | 無豁免 (合併檔僅允 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`) |
| `Guard 2` | 三語系對齊 | `res/values*/strings.xml` | 三語系鍵集合 100% 相同 (0 差集), 禁空字串/空陣列且格式化佔位符一致 (`ADR-015`) | 無豁免 |
| `Guard 3` | 硬編碼色票 | `ui/main/**` | 排除單行/區塊註解後禁止 `Color(0x...)`, `Color(數字...)`, `Color(red/color=...)` 與命名色 `Color.Red` 等; 合法語意值為 `Color.Transparent`, `Color.Unspecified` (保留遮罩/HSV `Color.Black`/`Color.White`) | 僅 `ThemeColorPickerModal.kt` |
| `Guard 4` | 原生小工具 | `app/src/main/kotlin`, `app/build.gradle.kts`, `gradle/libs.versions.toml` | 排除註解後嚴禁 `androidx.glance` 與 Glance 依賴; `setColorStateList` 僅限 `DirectWidgetRenderer.kt` 且須 API 31+ 閘控 (`ADR-002`) | `DirectWidgetRenderer.kt` API 31+ |
| `Guard 5` | 無損遷移 | `data/local/` | 排除註解後嚴禁呼叫 `fallbackToDestructiveMigration` | 無豁免 |
| `Guard 6` | 分層隔離 | `data/` | 排除註解後嚴禁 `data/` 依賴 `ui.`/`androidx.compose.` 及 `data/parser/` 任何 `android.` 引用 (`ADR-003`) | 0 豁免 0 債務 |
| `Guard 7` | 治理文件 | 8 份核心治理文件 | 8 份核心治理文件齊備且非空 | 無豁免 |
| `Guard 8` | 版本一致 | `build.gradle.kts`, PS, CL | 僅 `-Release` 模式執行: 驗證 `versionName`, `versionCode`, `PROJECT_STATE.md` 與 `CHANGELOG.md` 區段一致 | 無豁免 |

- `data/` 層新增資料類別嚴禁加 `@Immutable`/`@Stable`, 一律不可變 `val` 並透過 `app/compose_stability.conf` 維護穩定性 (Guard 6, ADR-003)
- 可互動按鈕, 圖示與列表觸控熱區原則上維持至少 `48.dp x 48.dp` (ADR-019)
- 純圖示按鈕與狀態切換須提供三語系 `contentDescription` 或 `Modifier.semantics`; 純裝飾圖示明確設 `contentDescription = null` (ADR-019)
- 自訂色彩推導嚴格滿足 WCAG >= 4.2, 高頻動效支援 `LocalReducedMotion` 降級, 手勢操作須提供非手勢替代路徑 (ADR-009, ADR-019)

## 4. 多語系與術語對照

- 所有使用者可見文字一律定義於 `values`, `values-zh`, `values-b+zh+Hant` 三支 `strings.xml`, 鍵值集合維持 100% 一致 (0 差集) (Guard 2, ADR-015)
- 繁體中文文案採台灣慣用語標準, 嚴禁簡體字或非台灣慣用語 (ADR-015)

含 `+` 路徑同步: 先編 `app/src/main/res/values-zh/strings.xml`, 再執行 `Copy-Item "app/src/main/res/values-zh/strings.xml" "app/src/main/res/values-b+zh+Hant/strings.xml" -Force`.

| 英文術語 | 台灣繁體中文標準術語 |
| :--- | :--- |
| Default | 預設 |
| Settings | 設定 |
| Clipboard | 剪貼簿 |
| Import / Export | 匯入 / 匯出 |
| Screen / Window | 螢幕 / 視窗 |
| Info / Status | 資訊 / 狀態 |
| Archive | 封存 |
| Undo | 復原 |
| Pending / Ready | 待備 / 已備 (預設清點語意, 可於 `UI-22c` 自訂) |
