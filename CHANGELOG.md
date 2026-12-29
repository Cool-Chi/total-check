<!-- tpl: CHANGELOG v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 更新日誌 (`CHANGELOG.md`)

本檔為各版變更與測試規模唯一家 (同步規則見 `AGENTS.md` §6.2).
歷史版本 (`v0.10.0` ~ `v0.33.0`) 已歸檔至 `docs/archive/CHANGELOG_ARCHIVE.md`.

## [Unreleased]

## [v1.2.9] - 2026-12-29

> HyperOS 超級島展開態原生化視覺對齊與一體式導覽條升級: 單項目移除系統底部握把並以 `84dp` 垂直置中貼齊原生手電筒高度, 全面升級展開態主圖示份量, 毛玻璃半透明膠囊按鈕與字級層級, 並於清單底部改採 `34dp` 一體式低對比膠囊導覽條搭配 `22dp` 箭頭, `8dp` 握把避讓留白與 `540x40` 路線 A 加寬 7 格定位條.

### 介面與互動改善
- **單項目去系統底部握把與 `84dp` 垂直置中對齊**:
  - `HyperIslandLiveRenderer` 依 `snapshot.isItemSession` 分流 `Notification.contentIntent`: 清單態維持呼叫 `setContentIntent(openIntent)` 保留 HyperOS 系統底部下拉小窗握把; 單項目省略 `setContentIntent` 比照系統手電筒不繪製底部握把, 並於日/夜/展開三組 `RemoteViews` 將 `openIntent` 綁定至根容器 `live_island_card_root`, 確保點擊卡片本體仍可直開對應清單且不影響右側按鈕獨立點擊 (`ADR-016`).
  - `live_island_card_dark.xml` 與 `live_island_card_light.xml` 根容器統一新增 `minHeight="84dp"` 與 `gravity="center_vertical"` (內距水平 `16dp` / 垂直 `12dp`, 全版面零 `<View>` 標籤), 讓單項目展開卡片垂直軸心貼齊系統原生手電筒高度, 清單態不受影響.
- **展開態毛玻璃半透明按鈕, 主圖示份量與字級層級升級**:
  - `dimens.xml` 動作膠囊尺寸升級為 `68dp x 42dp`; 新增深淺色分離膠囊背景 `live_island_capsule_bg_dark.xml` (圓角 `999dp`, `#2BFFFFFF` 毛玻璃半透明白) 與 `live_island_capsule_bg_light.xml` (`#FF3E3E40` 確保淺底白字清晰對比), 並移除已零引用之舊 `live_island_capsule_bg.xml`.
  - 左側主圖示放大至 `42dp x 42dp`, `LiveIconBitmapRenderer` 將 2D 向量圖示留白內距 (`VECTOR_INSET_RATIO`) 由 `10%` 縮減至 `4%` 提升份量感 (1..2 字文字與 Emoji 維持安全內距防截斷); 主標題升至 `16sp` Bold, 副標升至 `13sp` (深色面改採 `#99FFFFFF` 60% 白拉開主副標層級), 動作鈕文字升至 `14sp` Bold (`paddingStart/End="6dp"`).
- **清單底部 `34dp` 一體式低對比膠囊導覽條與 `540x40` 加寬定位條**:
  - 清單待辦 `>= 2` 項時底部改採滿寬 `34dp` 高一體式低對比膠囊導覽條 (`live_island_nav_bar_bg_dark.xml` `#14FFFFFF` / `live_island_nav_bar_bg_light.xml` `#121C1C1E`), 加上 `layout_marginTop="12dp"` 與 `layout_marginBottom="8dp"` 與系統底部握把拉開清晰留白; 剩餘 `<= 1` 項或單項目態維持 `View.GONE` 收合.
  - 左右導覽箭頭調整為 `48dp x 34dp` 透明背景按鈕 (內距水平 `13dp` / 垂直 `6dp`, `scaleType="centerInside"`), 4 支箭頭向量固有尺寸同步升級至 `22dp x 22dp`, 淺色通知欄改用深灰箭頭 (`ic_live_island_chevron_left_light.xml` / `ic_live_island_chevron_right_light.xml`, `#FF1C1C1E`) 確保高對比辨識度.
  - `LiveLocatorBarRenderer` 預設畫布由 `360 x 36 px` 擴寬為 `540 x 40 px` (對應版面 `20dp` 高定位槽位), 並調整幾何比例 (`0.28f` / `7.2f` / `3.6f` / `0.03f`), 使 7 格滑動視窗於預設寬畫布舒展填滿 81.3%~84.6% 且全程 `scale = 1.0f` 不縮放, 維持深淺色票與兩端微點翻頁暗示規則不變.

### 文件與工程品質
- **治理文件同步與測試補強**: 同步更新 `docs/DESIGN_SYSTEM.md`, `docs/COMPONENTS.md` 與 `docs/ARCHITECTURE.md` 反映現行超級島展開態 DIY `RemoteViews` 視覺規格; 擴充 `HyperIslandCustomCardExtrasTest`, `LiveLocatorBarRendererTest` 與 `LiveIconBitmapRendererTest` (全採規格字面值斷言) 驗證單項目 `contentIntent == null` 與根點擊綁定, `84dp` 垂直置中與零 `<View>` 檢查, `34dp` 一體式導覽條與 `22dp` 箭頭向量, `4%` 向量內距防裁切以及 `540x40` 寬畫布像素繪製 (累計 29 suites / 279 tests 全過, `assembleDebugAndroidTest` 與 `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.8] - 2026-12-29

> 全 App 統一純白 2D 圖示庫與 `UI-22d` / `UI-42` 體驗升級: 建立 20 組實心/空心成對 XML VectorDrawable 圖示系統與免升 Room `v7` 之 `LiveIconSpec` 編解碼協定, 三層即時動態渲染器全面接入深淺表面自動著色與 1..2 字素簇繪製, 抽出共用 6 格液態圖示軌與向下展開 4x5 分組浮窗, 並重構 `UI-22d` 對齊標籤設定卡雙列骨架與即時倒數互動.

### 新增與核心架構
- **全 App 統一 20 組純白 2D 圖示庫與免遷移 `LiveIconSpec` 協定**:
  - 新增純 Kotlin `AppIconCatalog` (4 大語意分組 `MARK`/`CARRY`/`LIFE`/`WORK` x 每組 5 鍵共 20 組, 內建分場景常用清單與舊鍵 `"bolt"`/`"flight"`/`"build"` 相容映射), 40 支標準 `24dp` 實心/空心成對 XML VectorDrawable (`ic_app_<key>_solid/outlined.xml`), 以及 `AppIconDrawableRegistry` 資源映射表.
  - 新增免升 Room `v8` 之 `LiveIconSpec` Token 協定 (`null` 預設鈴鐺 / `icon:<key>` 圖示庫 / `text:<1..2字素簇>` 自訂文字或 Emoji), 舊資料庫與舊備份殘留之裸 Emoji 自動回退為預設鈴鐺; 同步更新 `ChecklistTransferCodec` / `AppBackupCodec` 與 `ReminderRepository` 完整保留 `icon:` 與 `text:` Token.
- **三層即時動態渲染器接入深淺面自動著色與清單彈性時長後端**:
  - 新增 `LiveIconBitmapRenderer` 離線繪製 `96x96 ARGB_8888` 透明底 Bitmap (深色表面著純白 `#FFFFFF`, 淺色通知表面著深灰 `#1C1C1E`, 彩色 Emoji 保留原色; 支援 1 字居中與 2 字縮放粗體置中).
  - `LiveSessionCoordinator` 全路徑接入 `LiveIconSpec` 規範化, 新增 `DURATION_1_HOUR_MINUTES` (`60L`) / `DURATION_4_HOURS_MINUTES` (`240L`) 常數與 `stopSession(..., disableAlwaysOnSchedule = true)` 常駐單鍵安全收尾契約; `HyperIslandLiveRenderer`, `Android16LiveUpdateRenderer` 與 `LegacyOngoingLiveRenderer` 全面改用 `LiveIconBitmapRenderer` 並完整保留 HyperOS 3 DIY Mode 與 7 格定位條契約.

### 介面與互動改善
- **全 App 共用圖示選取原語 (`AppIconPickerRow` & `AppIconLibraryPopup`) 與標籤系統統一**:
  - 將標籤圖示來源 (`TagIconCatalog`) 全面切換至統一 20 組 VectorDrawable (全域實心 / 清單空心), 抽出共用 6 格非滑動雙彈簧液態軌道 `AppIconPickerRow` (支援純圖示模式與含預設鈴鐺模式, 第 6 格支援非常用圖示或 1..2 字預覽高亮) 與向下展開優先 4x5 分組捲動浮窗 `AppIconLibraryPopup`, 並移除舊 `LiquidFixedTagIconRow.kt` 與 `MoreTagIconsPopup.kt`.
- **重構 `UI-22d` 清單即時通知設定卡對齊標籤卡骨架**:
  - 採上列左側三段式時長選取器 (`1 時` / `4 時` / `常駐`) 與進行中單行等寬數字 (`tnum`) `HH:MM:SS` 即時倒數 / `常駐進行中` 狀態顯示, 上列右側配置「啟動 / 結束」操作鈕, 下列直接掛載共用 6 格液態圖示軌 (預設鈴鐺 + 清單常用 4 鍵 + 更多浮窗), 切換圖示即時刷新超級島.
- **整合 `UI-42` 單項目即時動態共用圖示軌與 2 字自訂輸入框**:
  - 移除舊 16 顆橫向捲動 Emoji 膠囊列, 改為掛載共用 `AppIconPickerRow` (預設鈴鐺 + 單項目常用 4 鍵 + 更多浮窗) 並於下方保留單行 1..2 字素簇自訂文字/Emoji 輸入框與清除鈕, 維持 `UI-42` 三分頁頂部滾輪垂直對齊不位移.

### 文件與工程品質
- **三語系, 治理文件同步與測試補強**: 三語系同步更新為 598 鍵 (`595 <string> + 3 <string-array>`, 0 差集); 同步更新 `docs/ARCHITECTURE.md`, `docs/DATA_CONTRACTS.md`, `docs/COMPONENTS.md`, `docs/DESIGN_SYSTEM.md`, `docs/decisions/ADR-010.md` 與 `ADR-016.md`; 新增 5 支測試檔 (`AppIconCatalogTest`, `LiveIconSpecTest`, `LiveIconBitmapRendererTest`, `StandardLiveRenderersIconTest`, `AppIconPickerAndTagCatalogTest`) 搭配 Robolectric `@GraphicsMode(NATIVE)` 真實像素驗證 (累計 29 suites / 276 tests 全過, `assembleDebugAndroidTest` 與 `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.7] - 2026-12-28

> 獨立即時動態核心 (`KIND_LIVE_UPDATE`) 與設定體驗重構: 免升 Room `v8` 實現清點提醒/即時動態/自動復原三者完全獨立正交, 支援單項目與清單 24hr 不間斷常駐即時動態與覆蓋一般通知互斥保護, 單項目 `UI-42` 升級為三頁垂直對齊單滾輪設計, 隱藏 `UI-44` 快速偏移列並將清單即時動態收斂至 `UI-22d` 行內圖示與 2 小時/24hr 控制介面.

### 新增與核心架構
- **獨立即時動態排程類型 (`ReminderEntity.KIND_LIVE_UPDATE`, 免升 Room `v8`)**:
  - 於 `ReminderEntity` 新增 `KIND_LIVE_UPDATE = "LIVE_UPDATE"`, 使清點提醒 (`KIND_REMINDER`), 即時動態 (`KIND_LIVE_UPDATE`) 與自動復原 (`KIND_AUTO_RESTORE`) 三者完全獨立正交, 儲存或關閉任一設定皆互不覆蓋干擾, 同時完整向後相容升級前既有之 `KIND_REMINDER` 時段即時動態資料.
  - 支援單項目與清單 **24hr 不間斷常駐即時動態** (`windowEndMinuteOfDay == null`): 單項目於勾選已備並度過 4 秒反悔寬限期收島後仍維持資料庫常駐設定, 待手動取消勾選, 自動復原或裝置重開機後自動重新上島; 超級島與通知欄副標改顯示精簡 `常駐中` / `Always on` 且固定字色不觸發臨期 `+30 分` 延長鈕.
- **即時動態覆蓋一般提醒通知互斥保護**:
  - 當 `KIND_REMINDER` 鬧鐘觸發時, 若同目標 (單項目或清單) 已啟用 24hr 常駐, 正處於即時動態有效時段視窗內或已有活躍 Session, 改由即時動態直接覆蓋並刷新上島, 跳過發送一般提醒通知以徹底避免同時彈出雙條通知, 同時維持週期提醒下次鬧鐘正常重排不中斷.

### 介面與互動改善
- **單項目 `UI-42` 三頁垂直對齊與單滾輪即時動態分頁**:
  - 預設隱藏 `UI-44` 快速偏移按鈕列 (保留原元件以參數控制供未來可選化, 不動 `TactileDrumWheel` 物理核心).
  - 單項目 `UI-42` 改為「清點提醒 / 即時動態 / 自動復原」三頁垂直對齊分頁 (`LiquidTabBar`), 切換分頁時滾輪垂直位置零跳動; 中間「即時動態」分頁比照自動復原採右下角儲存與底部關閉按鈕操作, 並簡化為單一「結束時間」滾輪 (開始時間自動承接並跟隨清點提醒時間, 顯示跟隨標示並保留同起訖防呆), 同時內建 24hr 不間斷常駐開關與自訂 Emoji 選擇器; 清單版 `UI-42` 回歸純清點提醒設定.
- **改版 `UI-22d` 資訊卡「即時通知」設定卡與行內圖示選取**:
  - 將清單即時動態操作收斂於 `UI-22d`, 提供預設 **2 小時 (`120` 分鐘)** 手動啟用/結束按鈕, 24hr 常駐開關, 以及參考標籤設定卡互動風格之**行內常用圖示列 + 更多 (`...`) 輕量選單** (徹底移除嵌套彈窗), 選取自訂 Emoji 後即時持久化並重繪進行中之超級島.
- **同步 `UI-16` / `UI-28` 波弧鈴鐺判定與嚴格隔離**:
  - 清單級 `UI-16` 與單項目級 `UI-28` 鈴鐺同步支援 `KIND_LIVE_UPDATE` (並向後相容舊版提醒即時動態) 顯示 `Icons.Rounded.NotificationsActive`, 同時嚴格維持 `UI-16` 不受單項目即時動態影響之隔離契約與 `ADR-011` 優先序.

### 文件與工程品質
- **三語系, 元件清冊與純 JVM 測試補強**: 三語系同步補齊並精簡鍵值 (各 566 鍵 0 差集), 同步更新 `docs/COMPONENTS.md`; 補齊 `KIND_LIVE_UPDATE` 正交讀寫, 24hr 常駐單項目/清單生命週期, 通知覆蓋互斥, `UI-42` 三分頁單滾輪, `UI-22d` 行內圖示選取與 `UI-16`/`UI-28` 鈴鐺隔離單元測試 (累計 24 suites / 255 tests 全過, `assembleDebugAndroidTest` 與 `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.6] - 2026-12-28

> 超級島展開態與通知欄焦點卡片原生 `RemoteViews` DIY 重構, 統一單項目與清單等寬中性灰膠囊互動規格, 導入 7 格滑動視窗純定位條並簡化 `UI-22d` 即時通知設定卡.

### 新增與體驗改善
- **超級島展開態與通知欄焦點卡片升級為原生 `RemoteViews` DIY 模式**:
  - 新增深/淺雙色靜態卡片版面 (`live_island_card_dark.xml` / `live_island_card_light.xml`) 與向量圖示資源, 透過 `setCustomRemoteView`, `setCustomNightRemoteView`, `setCustomIslandExpandRemoteView` 與 `buildCustomExtras()` 完整合併 `miui.focus.*` 參數與圖片資源, 依日/夜間卡片自動適配高對比文字顏色, 同時完整保留既有小島, 未展開大島與 Android 16 / 傳統通知降級鏈 (`ADR-016`).
  - 單項目與清單上半部結構與文字規格 100% 對齊: 副標統一精簡為 `<精簡清單名> · 至 HH:mm` (全狀態固定柔和字色不做臨期變色), 徹底移除清單字元進度條並根治佇列超過 5 項時省略時間或圖示的問題.
  - 全面移除舊正圓圖示鈕, 改採 `64dp×34dp` 等寬中性深灰 (`#3E3E40`) 純文字膠囊與亮白字體 (中英文皆單行置中不折行), 右側固定 `已備` (單項目點完 4 秒切換為 `復原`), 臨期剩餘 <= 30 分鐘時於 `已備` 左側按需浮現 `+30 分` 膠囊 (兩鈕留 `8dp` 間距, 右側主鈕位置固定不動).
- **清單下半部 7 格滑動視窗純定位條與圓角 Chevron 切換鈕**:
  - 新增 `LiveLocatorBarRenderer` 以透明高解析 `Bitmap` 自繪無文字純定位條 (僅對應剩餘待辦佇列, 當前預覽項採純白加寬高亮膠囊, 超過 7 項自動啟用 7 格滑動視窗並於邊緣縮點提示方向), 兩側搭配與上半部等寬 (`64dp×34dp`) 之圓角平滑向左/向右 Chevron 膠囊切換鈕, 當剩餘待辦 <= 1 項或單項目態時整排自動 `View.GONE` 收合.
- **簡化 `UI-22d` 即時通知設定卡並保留向後相容**:
  - 移除 `UI-22d` 中不再使用之「連續進度條 / 分段定位條」樣式切換 UI 與 3 筆對應三語系字串 (各語系收斂為 548 鍵 0 差集), 同時完整保留 `UserPreferencesRepository` DataStore 鍵與 JSON 備份欄位以維持舊備份檔讀取與還原向後相容.

### 文件與工程品質
- **治理文件同步與測試補強**: 同步更新 `docs/COMPONENTS.md`, `docs/ARCHITECTURE.md`, `docs/DATA_CONTRACTS.md` 與 `docs/decisions/ADR-016.md`; 新增 `LiveLocatorBarRendererTest` 與 Robolectric `HyperIslandCustomCardExtrasTest` 驗證 7 格滑動視窗數學, 四顆等寬 `64dp×34dp` 膠囊規格與 `miui.focus.*` extras 合併契約 (累計 24 suites / 227 tests 全過, `assembleDebugAndroidTest` 與 `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.5] - 2026-12-27

> 實機體驗與發版管線收尾: 根治 3D 時間滾輪連滑驟停與離手即停並以非重組 Ref 鎖定未停穩確認讀值, 優化超級島單項目臨期左側中性灰膠囊加時鈕與 `✓`/`↶` 深色玻璃邊框圓鈕, 修復清單鈴鐺波弧狀態誤判, 並強化 CI Release 排隊與草稿發版流程.

### 修復與體驗改善
- **根治 3D 時間滾輪 (`UI-43`) 手勢狀態機, 慣性物理與未停按確認回退**:
  - 移除 `Animatable` / `MutatorMutex` 搶鎖掛起與事件迴圈空窗, 改採單一 `awaitEachGesture` 手勢迴圈搭配同步 `mutableFloatStateOf` 與 `AnimationState` 慣性衰減物理 (`friction` `1.2f` / `0.9f`, 最低慣性門檻 `0.9f` ticks/s, 完整納入 `addPointerInputChange` 高更新率歷史樣本), 阻斷外層 `verticalScroll` 搶手勢並徹底消除連滑驟停與離手即停 (`ADR-014`, `ADR-019`).
  - 維持拖曳與慣性期間 100% 零 Recomposition, 新增非重組即時刻度回呼 `onLiveTickChanged` 並於 `ReminderModalContent` 以純 Kotlin `ReminderLiveWheelTimeRef` 承接開始與即時動態結束時間共 4 顆滾輪讀值, 確保滑動未完全停穩時直接點擊確定儲存仍精準鎖定當下整數刻度.
- **單項目臨期左側中性灰膠囊加時鈕與 `✓`/`↶` 圓形邊框背景**:
  - 確認 HyperOS 3 頂層 `actions` 由左至右排列, 於單項目臨期展開態依序配置左側純文字無圖示 `HyperAction` (`type = 2`, 沿用 `+30 分` / `+30m` 多語系字串, 不透明純中性系統灰 `#3E3E40` 配亮白文字 `#FFFFFF`) 與右側主勾選 (`✓`) 圓鈕, 呈現緊湊並排之 `[+30 分] [✓]` 版面並清理無用舊圓形加時繪製碼 (`ADR-016`, `ADR-017`).
  - 為 `✓` (已備, 含清單與單項目) 與 `↶` (復原反悔) 圓鈕改採透明系統圓底 (`#00000000`) 搭配 `96x96` Bitmap 自繪深色毛玻璃半透明填色與 `0x59FFFFFF` 抗鋸齒細圓形邊框, 提升深色超級島展開態層次與辨識度.
- **修復清單通知按鈕 (`UI-16`) 波弧圖示誤顯與殘留欄位清理**:
  - 收斂清單級 `UI-16` 僅依清單自身啟用中提醒之 `liveUpdateEnabled` 判定是否顯示 `Icons.Rounded.NotificationsActive` (不再受單項目即時動態聯動影響), 新增 `selectChecklistLevelReminder` 優先挑選啟用中 `KIND_REMINDER` 避免停用歷史列干擾 (`ADR-011`).
  - 補齊 `ReminderRepository.handleReminderLongPress` 長按停用清單提醒與 `ReminderModalContent` 關閉提醒儲存時同步清除 `liveUpdateEnabled = false` 與 `liveIconEmoji = ""`, 防止舊殘留旗標再次觸發誤判.

### 工程品質與發版流程
- **CI Release 草稿與併發排隊強化**: 於 `.github/workflows/release.yml` 頂層新增 `concurrency` (`group: release-pipeline`, `cancel-in-progress: false`) 防止多 Tag 同時推送造成發布順序競態, 並將 `gh release create` 改為 `--draft` 草稿模式待人工核對後發布.
- **純 JVM 單元測試補強**: 擴充 `TactileDrumWheelMathTest`, `HyperIslandLayoutAndIconMathTest`, `LiveSessionCoordinatorTest`, `InfoCardSettingsAndBellResolverTest`, `ReminderBellResolverTest`, `ReminderLiveEmojiInputTest` 與 `ChecklistRepositoryTest` 覆蓋無鎖滾輪物理, 非重組 Ref 同步, `[+30m][✓]` 動作順序與玻璃邊框幾何參數, 以及 `UI-16` 鈴鐺隔離與殘留欄位清理契約 (累計 22 suites / 219 tests 全過, `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.4] - 2026-12-27

> 體驗修復與互動強化 Part 3: 修正超級島清單展開態文字截斷與垂直偏移, 並將單項目臨期加時按鈕縮小為精緻次要小圓鈕以突出主要勾選操作.

### 修復與體驗改善
- **清單即時動態展開態標題全寬與垂直置中 (#1)**:
  - 移除清單展開態 `setBaseInfo` 同行擠壓寬度且抬高盒高的 `specialTitle` 膠囊參數, 讓當前預覽項目名稱獨佔完整水平寬度並與左側圖示及右側勾選圓鈕垂直居中對齊.
  - 精簡內文副標格式與繁中步進提示 (`live_checklist_step_indicator` 精簡為 `%1$d/%2$d`), 自然整合受限長度之清單名稱 (超過 8 字元自動以省略號截斷) 與精簡進度/結束時間, 並同步維持 Android 16 與傳統進行中通知降級渲染語意一致 (`ADR-016`).
  - 修正左側 Emoji 圖示渲染改採 `Paint.getTextBounds` 實際字形邊界計算垂直居中基線 (空邊界安全回退 `fontMetrics`), 消除非對稱 Emoji 上下偏移.
- **縮小單項目臨期加時 (`+30m`) 按鈕視覺層級 (#3)**:
  - 臨期加時動作改採透明系統圓底 (`#00000000`), 並於 `96x96` 畫布內自繪半徑 `0.34f` 之柔和半透明小圓底與等比縮小時鐘加號圖示, 在維持完整觸控熱區下呈現精緻次要臨時鈕, 不與右側主要勾選圓鈕搶焦 (`ADR-017`).

### 測試與工程品質
- **純 JVM 單元測試補強**: 新增 `HyperIslandLayoutAndIconMathTest` (9 項) 並更新 `LiveSessionCoordinatorTest`, 驗證展開態無 `specialTitle`, 精簡清單名稱與進度副標, Emoji 垂直居中基線數學, 臨期加時透明系統圓底色與內縮幾何收斂 (累計 22 suites / 202 tests 全過, `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.3] - 2026-12-27

> 體驗修復與互動強化 Part 2: 資訊卡設定面板獨立第 5 張「即時通知」卡片, 並將啟用即時通知之清單與單項目鈴鐺升級為動態波弧實心鈴鐺以強化視覺辨識.

### 新增與體驗改善
- **資訊卡設定面板獨立第 5 張「即時通知」設定卡片 (`UI-22d`, #2)**:
  - 將設定面板輪播由 4 張擴充為 5 張 (`SETTINGS_CARD_COUNT = 5`), 保留既有 0~3 索引不變並新增 `clampSettingsCardIndex` 確保第 5 張卡片可正確記憶與還原頁碼.
  - 自顯示文字卡 (`UI-22c`) 拆出即時通知區塊為獨立卡片 (`settings_card_live_update`, 遵守 `ADR-008` 無右上副標), 完整承接活躍倒數 (`tnum`), 60 分鐘手動啟停按鈕 (含通知權限請求) 與進度條樣式選擇; 同步擴充頂部指示條 (`UI-20`) 為 5 顆圖示並調整寬度至 `188.dp` 維持與關閉鈕安全距 (`ADR-006`, `ADR-007`), 三語系補齊 `info_settings_card_live_update_title` (551 鍵 0 差集).
- **啟用即時通知之鈴鐺改為動態波弧實心圖示 (`UI-16`, `UI-28`, #4)**:
  - 清單級 `UI-16` 透傳 `hasAnyLiveItemReminder` 與清單提醒 `liveUpdateEnabled`, 單項目級 `UI-28` 透傳 `hasLiveUpdate`; 維持暫停略過態 (`NotificationsPaused`) 最高優先, 啟用即時通知顯示 `NotificationsActive`, 一般提醒維持 `Notifications`, 未設定維持 `NotificationsNone`, 嚴守 `ADR-011` 絕不計入自動復原 (`KIND_AUTO_RESTORE`) 與 Guard 3 全語意 Token 著色.

### 文件與工程品質
- **元件清冊與純 JVM 單元測試補強**: 更新 `docs/COMPONENTS.md` 補錄 `UI-22d` 正式編號 (現役元件 57 項) 並對齊 `UI-16`, `UI-19`, `UI-20`, `UI-22c`, `UI-28` 契約描述; 新增 `InfoCardSettingsAndBellResolverTest` 與 `ReminderBellResolverTest` 驗證 5 卡頁碼夾限, 鈴鐺狀態優先序與 `ADR-011` 隔離規則 (累計 21 suites / 193 tests 全過, `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.2] - 2026-12-27

> 體驗修復與互動強化 Part 1: 根治 3D 時間滾輪偶發驟停與回彈競態, 單項目已備狀態複用時間徽章顯示下次自動復原時間, 並將各清單篩選狀態改為依清單獨立記憶.

### 修復
- **根治 3D 時間滾輪 (`UI-43`) 偶發驟停與回彈競態 (#5)**:
  - 以世代令牌 (`activeAnimGen`) 隔離協程清理, 防止被取消的舊停靠動畫覆寫進行中拖曳鎖; 中斷慣性捲動後即時同步錨點與整點落位, 徹底消除點擊或外層狀態變動時的回彈跳變.
  - 將「清點提醒」與「自動復原」分頁納入滾輪 `sessionKey` 與 `pointerInput` 鍵隔離跨分頁狀態; 延遲手勢 `consume()` 至跨越 `touchSlop` 後執行, 並以同模值去重取代非同步抑制旗標, 保留 5x/1x 分級觸覺與零重組動效路徑 (`ADR-014`, `ADR-019`).

### 新增與體驗改善
- **單項目已備後顯示下次自動復原時間 (#6)**:
  - 嚴守 `ADR-011` 零疊加徽章與零點擊攔截契約, 複用既有單一時間徽章 (`UI-27`) 槽位, 採「提醒優先於自動復原」規則: 當項目已勾選, 無啟用中提醒且已設定自動復原時, 顯示下次自動復原時間與復原圖示 (採等寬數字 `tnum` 與主題語意色, 於已備淡化態維持清晰對比, 絕不點亮鈴鐺或發送通知); 同步對齊拖曳懸浮影分身與退場過渡緩存.
- **各清單篩選按鈕狀態獨立記憶 (#7)**:
  - 將篩選協調器由全域單例改為依 `checklistId` 隔離之同次開啟純記憶體 Map, 預設空狀態自動修剪並以分頁級 `distinctUntilChanged` 訂閱, 確保單一清單切換「僅顯示未備」或標籤篩選時不污染他頁亦不觸發跨頁重組.
  - 全域標籤改名, 刪除與復原完整同步與精準回滾所有受影響清單之篩選狀態, 刪除清單時自動清除孤兒鍵, 並維持各清單篩選態拖曳排序之全量映射 (`ADR-001`, `ADR-010`).

### 測試與工程品質
- **純 JVM 單元測試擴充**: 新增 `TactileDrumWheelMathTest` 與 `ItemTimeBadgeResolverTest`, 並擴充 `MainViewModelAndStateTest` 與 `BackupTransferCoordinatorTest` 涵蓋多清單切頁篩選獨立, 全域標籤跨清單同步與回滾, 孤兒鍵清理與篩選態重排 (累計 19 suites / 176 tests 全過, `:app:lintDebug` 0 Errors, 靜態守門 8/8 全綠).

## [v1.2.1] - 2026-12-26

> 單項目即時動態, 清單三段式展開互動與臨期 30 分鐘延長里程碑: 完成 Room `v7` 無損遷移, 自訂 Emoji 圖示, 單項目右側偏白圓鈕與 4 秒反悔機制, 清單上下項快速預覽與靜默預警重繪, 並同步加固測試, Lint 與靜態守門基準.

### 新增
- **單項目即時動態與自訂 Emoji 圖示**:
  - 於提醒設定彈窗 (`UI-42`) 開放單項目即時動態設定, 提供「預設 + 16 常用 Emoji」膠囊捷徑與自訂輸入框; 儲存提醒 (清單級與單項目皆適用) 時若當前時間落於設定區間內, 自動即時上島.
  - 超級島膠囊態採純 Emoji 單圖示精簡寬度; 展開態右側配置偏白正圓形 `✓` (已備) 按鈕, 點擊免開 App 直接勾選並切入 4 秒 `↶` (復原) 反悔緩衝態, 逾時自動收島.
- **清單展開態三段式互動與預覽**:
  - 展開態上段同行顯示清單膠囊標籤與當前預覽項目, 右側配置偏白 `✓` 圓鈕直接勾選預覽項, 底部配置「上一項 / +30 分 / 下一項」三顆膠囊按鈕 (僅剩 1 項時自動收斂為單顆 `+30 分`).
  - 於資訊卡一般設定 (`UI-22c`) 新增「即時動態進度樣式」本機切換, 支援「連續進度條」與「分段定位條」兩種字元視覺條.
- **臨期 30 分鐘靜默預警與一鍵延長**:
  - 單項目與清單皆支援免開 App 延長 30 分鐘並重排鬧鐘; 剩餘時間進入最後 30 分鐘時, 單項目進度環自動轉為柔和琥珀橘並於右側浮現時鐘加時圓鈕 (左側延長, 右側已備), 全程採靜默重繪不重複彈出橫幅.
- **診斷面板擴充 (`UI-52`)**: 活躍清單同步顯示單項目即時動態, 並補齊超級島進階排版實驗通道.

### 變更與資料契約
- **Room `v6 -> v7` 無損遷移與資料契約**: `ReminderEntity` 新增 `liveIconEmoji` (`MIGRATION_6_7` + 匯出 `7.json`), `AppBackupCodec` 與 `ChecklistTransferCodec` 維持雙向相容; DataStore 新增本機專屬清單進度樣式鍵 (`checklist_live_progress_styles_json`, 排除跨機備份覆寫) 與預覽游標 (`previewItemId`).
- **獨立通知空間與離線圖示繪製**: 單項目配置獨立通知 ID 空間 (`0x22000000`) 允許多項目與清單並存; 新增純離線 `EmojiIconRenderer` 與深色毛玻璃色盤正規化 (`#F2F4F7` 統一符號筆畫), 所有新增背景廣播皆維持 `FLAG_IMMUTABLE`.

### 測試與工程品質
- **靜態守門與防回歸自檢升級**: 升級 `scripts/verify-guards.ps1` (Guard 1 支援 `-CheckMergedManifest` 最新合併權限檢核; Guard 2 加檢非空值與格式化佔位符一致; Guard 3~6 排除註解誤報, 擴大色票與 `data/parser/` 全名 `android.` 檢查並清除舊債務死碼; 修復 `SkeletonShimmer.kt` 硬編碼色票改用語意 Token; Guard 7 精簡為 8 份治理文件存在性檢查; Guard 8 拆至 `-Release` 模式並核對 `versionCode`), 同步補齊本機維護腳本單行檔退化與私鑰掃描修復.
- **真實 SQLite / Room 與 DataStore 邊界測試補強**: 啟用 Room `exportSchema = true` (`app/schemas/`), 導入純測試期 `testImplementation` 依賴 (`robolectric`, `room-testing`, `androidx.test:core-ktx`, 0 進入正式 APK), 補齊 Room `v1 -> v7` 真實 SQLite 無損遷移, `ChecklistDao` 原位排序, `UserPreferencesRepository` 真實 DataStore 與單項目／清單即時動態狀態機邊界測試 (累計 17 suites / 164 tests 全過), 並修正 `ThemeColorMathTest` WCAG 斷言改以規格字面值 `4.2` 檢核.
- **Lint 清零與 CI / Release 管線加固**: 清零 `:app:lintDebug` 20 項既有 Error (修補 `NewApi` 版本閘控, `MissingPermission` 顯式 `SecurityException` 處理, `LocalResources.current` 資源讀取與 `StateFlow` 訂閱邊界); 強化 `.github/workflows/ci.yml` 納入合併權限檢核, `assembleDebugAndroidTest`, `lintDebug` 與未簽章 `assembleRelease` R8 驗證, 並將 `.github/workflows/release.yml` 擴充至 `'v*.*.*'` 與 `verify-guards.ps1 -Release`; 同步完成 `docs/` 分冊收尾.

## [v1.2.0] - 2026-12-24

> 建立可長期擴充的雙軌即時動態通知 (Live Updates) 與通知列常駐快速新增基礎設施, 完成 Room `v6` 無損升級與三層策略降級渲染器, 並同步完成跨專案治理基準文件重構與自動化發版管線對齊.

### 新增
- **雙軌即時動態與三層策略渲染**: 新增獨立頻道 `totalcheck_live_session_channel` 與 `data/liveupdate/` 模組, 依裝置環境自動降級選擇 `HyperIslandLiveRenderer` (接入核准純離線套件 `hyperisland_kit:0.4.5`, 支援 HyperOS 焦點通知與進度環), `Android16LiveUpdateRenderer` (API 36 `NotificationCompat.ProgressStyle` 與 `POST_PROMOTED_NOTIFICATIONS`) 或 `LegacyOngoingLiveRenderer` (API 26~35 標準進行中進度條), 並以 `LiveSessionCoordinator` 單通道序列化與 45ms 防抖確保 App, 桌面小工具與即時動態三端同步.
- **清單時段視窗與手動上島 (`UI-42`, `UI-22c`)**: 提醒設定彈窗 (`UI-42`) 為清單級提醒新增「啟用即時動態」開關與自訂結束時間點 (支援跨午夜「隔日 HH:mm」計算與起訖防呆); 資訊卡一般設定 (`UI-22c`) 新增「啟動即時動態 (60 分鐘) / 結束即時動態」手動臨時上島入口; 全勾完自動收島, 到點自動結束, 手動滑掉後本輪不再重複彈出, 點擊通知本體直接跳轉對應清單.
- **通知列常駐快速新增 (`UI-51`)**: 新增獨立常駐頻道 `totalcheck_quick_add_channel`, 於全域設定面板加入「通知列常駐快速新增」設定卡 (`UI-51`), 選定目標清單常駐通知列並透過 `RemoteInput` 免開主程式單筆或多筆快速新增 (採 `prependItemsToChecklist` 批次置頂寫入, 與既有批次匯入尾端附加語意分離); 刪除目標清單時自動安全回退或關閉.
- **即時動態診斷面板與可靠度健檢 (`UI-52`)**: 長按頂部設定鈕開啟隱藏即時動態診斷面板 (`UI-52`), 支援環境檢視, 測試 A/B 通道, 三段式渲染模式覆寫 (`AUTO` / `ANDROID_NATIVE` / `LEGACY`) 與活躍 Session 狀態檢視; 全域通知可靠度健檢補齊 API 36 `canPostPromotedNotifications()` 狀態檢測與安全跳轉.

### 變更與資料契約
- **Room `v6` 無損升級與 DataStore 擴充**: `AppDatabase` 升級至 `v6` (`MIGRATION_5_6` 無損遷移), `ReminderEntity` 新增 `liveUpdateEnabled` 與 `windowEndMinuteOfDay` 欄位並維持 `AppBackupCodec` 雙向相容舊備份; Preferences DataStore 新增 4 組本機專屬鍵 (排除跨機備份覆寫).
- **IPC 安全邊界與 R8 規則補強**: `PendingIntentRequestCodes` 擴充即時動態與快速新增專用編碼, 嚴格將 `FLAG_MUTABLE` 限縮於顯式綁定 `LiveNotificationActionReceiver` 之 `RemoteInput` 唯一例外, 全程包覆喚醒鎖並補齊 `app/proguard-rules.pro` `-keep` 保護.

### 測試與工程品質
- **基準文件重構**: 基準文件依跨專案模板重構: DECISIONS 轉為核心約束加索引加逐筆 ADR 葉節點 (ADR-001 至 ADR-019), ARCHITECTURE, DATA_CONTRACTS, COMPONENTS, DESIGN_SYSTEM, PLAYBOOKS 精簡至預算內, 易變統計獨立至本機專屬 PROJECT_STATE (歷史更新日誌留存於 `docs/archive/CHANGELOG_ARCHIVE.md`, 其餘舊規格與快照歸檔轉為僅留本機), AGENTS 補專案設定表, 文件與程式碼註解之 ADR 引用統一為三位補零.
- **測試與守門基準**: 補齊跨午夜時段計算, 三層渲染策略, `MIGRATION_5_6`, 批次置頂寫入與常駐通知回退等純 JVM 單元測試 (累計 14 suites / 120 tests 全過), 8 項靜態守門全綠, 三語系 517 鍵 100% 對齊, 確認 Release Merged Manifest 維持 0 `INTERNET` 權限.

## [v1.1.0] - 2026-12-17

> 本次為零新增功能 (Zero Feature Creep) 之全面架構翻新與品質強化版本 (涵蓋 Phase 1 至 Phase 9), 專注於模組解耦, 併發與排程穩定性, 介面渲染流暢度, 程式碼可維護性與自動化測試覆蓋率, 所有既有使用者操作體驗維持完全相容.

### 架構與效能優化
- **單模組嚴格分層隔離與零債務守門**: 抽離純領域模型, 色盤推導引擎, 延後浮層契約與 SAF 串流讀取器至 `data/`, 啟用 `app/compose_stability.conf` 穩定性設定, 達成 `data/` 零 UI 與 Compose 依賴 (Guard 6 零豁免, 零債務)
- **`ui/main/` 子套件重整與零循環依賴**: 將主畫面層收斂為根目錄 17 支協調入口檔與 10 個功能子套件 (`tabbar`, `list`, `infocard`, `input`, `speech`, `reminder`, `colorpicker`, `tactile`, `modal`, `settings/global`), 全面切斷 5 組跨檔雙向循環依賴, 並將 13 組大型檔案模組化瘦身至 650 行以內
- **Compose 重組效能強化**: 消除進度條, 勾選狀態, 主題色過渡, 3D 翻轉與堆疊列表排版之逐幀重組熱點; 保留 `ImmutableList` 與 `ImmutableMap` 穩定包裝透傳至資訊卡 (`UI-11`), 項目卡片 (`UI-24`), 底部快速輸入列 (`UI-35`) 與彈窗宿主 (`UI-37`), 穩定化事件回呼並移除未消費之 `workspaceState` 組合流, 同時快取自訂色彩彈窗漸層畫筆以確保零卡頓拖曳
- **死碼, 孤兒資源與重複樣板清理**: 移除未使用的舊版修飾符, 元件, 淘汰偏好方法, 4 支孤兒 XML/Drawable 資源與 2 組保留字串 (三語系同步對齊 423 鍵), 並整併廣播喚醒鎖, 活動根容器與 32 位元位移 `PendingIntent` 編碼工具

### 修復
- **併發安全與協程取消防吞**: 抽出 `runSuspendCatching` 工具確保不吞掉 `CancellationException`, 為 3 支背景 `BroadcastReceiver` 補齊 `CoroutineExceptionHandler`, 並將全量備份覆寫後之 UI 狀態重置移至寫入成功後於主執行緒執行, 消除跨執行緒競態與失敗破窗
- **資料庫交易與排程邊界加固**: 將 `toggleItemChecked` 讀取與翻轉收斂至單一 `withTransaction` 消除 TOCTOU 競態, 確保跨表寫入與備份還原具單次原子性; 強化提醒排程之過去日期防呆, 時區與負值延後下界鉗制 (至少 1 分鐘), 並修復透明單手延後浮層重入與離線語音重試競態
- **桌面小工具與音效執行緒安全**: 建立小工具單通道序列化同步管線, 失敗回滾與孤兒偏好鍵清理機制, 移除提醒廣播內之重複小工具刷新呼叫; 為純離線音效引擎補上 `@Synchronized`, `.tmp` 原子寫入與 R8 安全 `fileKey`

### 測試與工程品質
- **純 JVM 單元測試與儀器測試強化**: 抽出共用 `TestFakes` 測試夾具, 新增樂觀覆蓋層, 備份協作, SAF 2 MB 串流上限與彈窗互斥狀態機測試, 純 JVM 單元測試擴充至 96 項全數通過; 重寫儀器冒煙測試並補齊 `UI-12` 與 `UI-23` 正式 `testTag`
- **靜態守門升級與治理文件零偏差對齊**: 將 Guard 3 色票監控升級為遞迴掃描 `ui/main/**`, 同步更新 6 份核心架構/契約/設計/決策文件並新增 12 功能域單跳路由表, 同時將已結案之 `R1_SPEC.md` 與 `R2_SPEC.md` 移入歸檔 (現僅留本機)

## [v1.0.1] - 2026-12-15

### 修復
- **修正啟動圖標安全區留白過小問題**: 裁切原圖緊密邊界光學置中, 將 Android 適應性前景與單色層縮放至 `108dp` 畫布 `50%` (佔 `72dp` 可見視窗 `75%`, 四周保留約 `12.5%` 邊距), 消除桌面圓角方形裁切觸邊現象, 並同步舊版圖示與展示圖比例至 `75%`

## [v1.0.0] - 2026-12-15

### 新增
- **首個正式穩定版封板**: 整合純離線單頁清點, 原地勾選, 雙層標籤, 離線精準鬧鐘, 單手刻度延後浮層, 離線語音快速輸入, 雙形態原生桌面小工具, 三軌色彩引擎與雙感官回饋等完整核心功能
- **開源專案基礎設施**: 新增 MIT 開放原始碼授權條款, 繁體中文與英文雙語專案說明文件, 版本更新日誌, 以及自動化靜態檢查與單元測試 CI 流程

### 變更
- **全新應用程式啟動圖標**: 全面換新各解析度啟動圖標與 `#0B0D10` 深色底圖, 套用 68% 安全區留白以相容主流桌面形狀裁切, 並同步支援 Android 13+ 主題單色圖標
- **停用系統雲端自動備份**: 關閉系統預設自動備份, 避免跨裝置還原時帶入無效的本機離線語音設定, 統一由應用程式內建之全量 JSON 備份還原管理資料

### 修復
- **Release 混淆規則補強**: 為獨立透明單手延後浮層補齊正式版混淆保留規則, 確保發佈版本通知延後操作穩定運作

[Unreleased]: https://github.com/Cool-Chi/total-check/compare/v1.2.9...HEAD
[v1.2.9]: https://github.com/Cool-Chi/total-check/compare/v1.2.8...v1.2.9
[v1.2.8]: https://github.com/Cool-Chi/total-check/compare/v1.2.7...v1.2.8
[v1.2.7]: https://github.com/Cool-Chi/total-check/compare/v1.2.6...v1.2.7
[v1.2.6]: https://github.com/Cool-Chi/total-check/compare/v1.2.5...v1.2.6
[v1.2.5]: https://github.com/Cool-Chi/total-check/compare/v1.2.4...v1.2.5
[v1.2.4]: https://github.com/Cool-Chi/total-check/compare/v1.2.3...v1.2.4
[v1.2.3]: https://github.com/Cool-Chi/total-check/compare/v1.2.2...v1.2.3
[v1.2.2]: https://github.com/Cool-Chi/total-check/compare/v1.2.1...v1.2.2
[v1.2.1]: https://github.com/Cool-Chi/total-check/compare/v1.2.0...v1.2.1
[v1.2.0]: https://github.com/Cool-Chi/total-check/compare/v1.1.0...v1.2.0
[v1.1.0]: https://github.com/Cool-Chi/total-check/compare/v1.0.1...v1.1.0
[v1.0.1]: https://github.com/Cool-Chi/total-check/compare/v1.0.0...v1.0.1
[v1.0.0]: https://github.com/Cool-Chi/total-check/compare/v0.33.0...v1.0.0
