<!-- tpl: PROJECT_STATE v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 專案狀態 (`PROJECT_STATE.md`)

> 本檔為本機專屬, AI Studio 嚴禁修改 (見 `AGENTS.md` §5.3); 收尾 Phase 之數據包由本機回流時統一寫入. 易變統計僅存於下表「現行實測基準」列, 他處以指標引用.

| 欄 | 值 |
| :--- | :--- |
| **專案名稱** | TotalCheck (繁中顯示: **隨身清點板**) |
| **Application ID** | `com.example.totalcheck` |
| **目前版本** | `v1.2.10` (`versionCode = 10210`) |
| **當前階段** | `v1.2.10` 正式封版完成 (HyperOS 超級島未展開小島與大島全面移除進度圓環, 小島統一採純 2D 圖示 `setSmallIsland`, 大島左側僅放純 2D 圖示避讓中央挖孔, 右側依情境顯示原生倒數計時 `setBigIslandCountdown` / 常駐清單 `checked/total` / 常駐單項目 `常駐`/`ON` / 反悔寬限 `復原`/`Undo`; Android 16 與 Legacy 降級路徑清單 `+30 分` 動作鈕對齊 DIY 臨期且非反悔閘控; `UI-52` 診斷面板移除早期實驗 C~G 保留核心診斷與測試 A/B 冒煙; 徹底清查並刪除 `v1.2.*` 零引用死碼 (`EmojiIconRenderer.kt`, 舊圓鈕色票與 ViewModel 死接線) 與 33 個孤立字串鍵, 同時保留舊備份相容讀取, 並完成 `docs/` 分冊與 `ADR-016` 對齊) |
| **工具鏈與建置** | AGP `9.0.1`, Kotlin Compose `2.3.20`, KSP `2.3.6`, Compose BOM `2026.03.01`, Room `2.8.5`, DataStore `1.3.0`, `hyperisland_kit` `0.4.5` (核准純離線套件), JVM 17, `minSdk 26` / `targetSdk 36` / `compileSdk 36`, Release R8 + ShrinkResources, `app/compose_stability.conf` |
| **現行實測基準** | `.kt` 222 支 (`main` 190 / `test` 31 / `androidTest` 1); 單元測試 29 suites / 278 tests (0 failures, 含真實 SQLite Room Migration `v1->v7`, `ChecklistDao`, file-backed DataStore, 統一 20 組圖示目錄與 `LiveIconSpec` 編解碼/2 字素簇截斷, Robolectric `@GraphicsMode(NATIVE)` 40 支 VectorDrawable 4% 向量內距與三層渲染器深淺面 `#FFFFFF`/`#1C1C1E` 像素著色驗證, `KIND_LIVE_UPDATE` 正交排程與 24hr 常駐/60m/240m 彈性時長契約, 超級島未展開純 2D 小島與左側圖示 + 右側原生倒數/狀態大島, 日/夜間原生 `RemoteViews` DIY 展開卡片, 單項目去握把 `84dp` 垂直置中與根點擊綁定, `34dp` 一體式低對比膠囊導覽條 (`22dp` 箭頭 + `8dp` 底部留白), `540x40` 加寬 7 格滑動視窗純定位條與 `miui.focus.*` extras 合併契約, Android 16 / Legacy 清單 `+30 分` 臨期閘控與常駐文案契約, 滾輪無鎖單手勢物理/非重組 Ref 同步, `UI-42` 三分頁單滾輪與 `UI-22d` 雙列時長倒數/共用圖示軌測試, 以及 `UI-16`/`UI-28` 動態波弧鈴鐺隔離契約); `assembleDebugAndroidTest`, `lintDebug` (0 Errors) 與 `assembleRelease` (R8) 全數通過; 靜態守門 7 項日常 + Guard 8 (`-Release`) 全綠 (含 Guard 1 `-CheckMergedManifest`, Guard 3 遞迴排除註解掃描, Guard 6 0 豁免 0 債務); Room `v7` `exportSchema = true` (`app/schemas/`); 三語系 566 鍵 (`563 <string> + 3 <string-array>`) 100% 對齊且非空/佔位符一致; 現役 UI 元件 57 項; 離線權限 8 項 (0 `INTERNET`); ADR 19 筆 |
| **最後更新** | 2026-12-29 |

---

## 1. 決策與規範指標

| 主題 | 權威來源 |
| :--- | :--- |
| 決策與 Why (純離線, 單模組隔離, 原生小工具, 動效感官解耦, 即時動態等) | `docs/DECISIONS.md` (索引與 `ADR-001`~`ADR-019` 葉節點) |
| 分層與邊界 | `docs/ARCHITECTURE.md`; 鐵律見 `AGENTS.md` §3 |
| 持久層, 偏好鍵, 備份與權限契約 | `docs/DATA_CONTRACTS.md` |
| 視覺規範, UI 原語紅線與靜態守門 | `docs/DESIGN_SYSTEM.md`; `AGENTS.md` §4; `GUARD_CMD` |
| 元件正式命名與編號清冊 | `docs/COMPONENTS.md` |
| 分支, 提交, 發版 | `docs/PLAYBOOKS.md` SOP 4 / SOP 5 |
| `/goal` 連續執行與熔斷 | `docs/PLAYBOOKS.md` SOP 7 |
| 各版變更與測試規模 | `CHANGELOG.md` (歷史見 `docs/archive/CHANGELOG_ARCHIVE.md`) |
| 寫入邊界與本機專屬檔 | `AGENTS.md` §5.3 |
| 版號宣告與四處同步 | `VERSION_FILE_1`; `AGENTS.md` §6.2 |

## 2. 路線圖與里程碑

| 里程碑 | 版本 | 核心交付摘要 | 狀態 | 歸檔規格書 |
| :--- | :--- | :--- | :--- | :--- |
| **M0~M4** | `v0.0.1`~`v0.9.0` | 純離線單頁膠囊卡片, Room 與 DataStore, 三軌主題與圓形擴散, 多清單分頁, 啟動骨架屏與進度過衝動效 | 已完成 | `SPEC.md`, `Milestone.md` (僅本機歸檔) |
| **M5~M8** | `v0.10.0`~`v0.16.0` | 零重組項目堆疊與拖曳排序, 頁籤拖曳, 雙模式文字匯入解析器, 原生 `RemoteViews` 網格與計數條小工具 | 已完成 | 無 |
| **M9~M12** | `v0.17.0`~`v0.33.0` | Room `v5`, 精準鬧鐘與自動復原, 雙層標籤, 全域設定與 JSON 備份, 離線語音, 16 語意音效與單手延後浮層 (`UI-50`) | 已完成 | 無 |
| **v1.0.0** | `v1.0.0` | 正式穩定版封板: 適應性啟動圖標, MIT 授權, GitHub Actions CI 與 8 項靜態守門, 停用系統自動備份與 R8 規則 | 已完成 | 無 |
| **v1.0.1** | `v1.0.1` | 修正啟動圖標安全區留白 (適應性前景 `50%` / 可見區 `75%` 光學置中), 同步修正 `docs/PLAYBOOKS.md` 圖標替換規格 | 已完成 | 無 |
| **v1.1.0** | `v1.1.0` | 零新增功能全面架構翻新 (Phase 1~9): 單模組分層隔離與 Guard 6 清零, 併發排程加固, Compose 效能優化與 `ui/main/` 10 子套件重整 | 已完成 | `R1_SPEC.md`, `R2_SPEC.md` (僅本機歸檔) |
| **v1.2.0** | `v1.2.0` | 雙軌即時動態通知與常駐快速新增 (Phase 0~4): Room `v6`, 三層策略降級渲染器, 清單時段視窗 (`UI-42`), 60 分鐘手動上島 (`UI-22c`), `UI-51` 與 `UI-52` | 已完成 | `V1_2_SPEC.md` (僅本機歸檔) |
| **v1.2.1** | `v1.2.1` | 單項目即時動態, 清單三段式互動與臨期延長 30 分鐘 (Phase 1~4.5): Room `v7` (`liveIconEmoji`), 自訂 Emoji 與離線圖示繪製, 單項目右側圓鈕與 4 秒反悔態, 清單預覽游標與三鍵互動, `UI-22c` 進度樣式切換, 臨期靜默預警與守門/邊界測試加固 | 已完成 | 無 |
| **v1.2.2** | `v1.2.2` | 體驗修復與互動強化 Part 1 (#5/#6/#7): 3D 時間滾輪 (`UI-43`) 世代令牌與同模值觸覺防誤震根治驟停與回彈, 單項目已備複用 `UI-27` 顯示自動復原時間, 各清單篩選狀態依 `checklistId` 純記憶體獨立隔離 | 已完成 | 無 |
| **v1.2.3** | `v1.2.3` | 體驗修復與互動強化 Part 2 (#2/#4): 資訊卡設定面板獨立第 5 張「即時通知」設定卡 (`UI-22d`) 與 5 段頂部指示條 (`UI-20`), 清單 (`UI-16`) 與單項目 (`UI-28`) 啟用即時通知改顯示動態波弧實心鈴鐺 | 已完成 | 無 |
| **v1.2.4** | `v1.2.4` | 體驗修復與互動強化 Part 3 (#1/#3): 超級島清單展開態移除 `specialTitle` 釋放標題全寬並修正 Emoji 垂直居中, 單項目臨期 `+30m` 按鈕改採透明系統圓底與內縮柔和自繪小圓鈕 | 已完成 | 無 |
| **v1.2.5** | `v1.2.5` | 實機體驗與發版管線收尾: 3D 時間滾輪 (`UI-43`) 改寫無鎖單手勢狀態機與自然慣性衰減物理, 並以非重組純 Kotlin Ref 即時鎖定未停穩確認讀值; 單項目臨期改採左側中性系統灰純文字膠囊 (`#3E3E40`) 與右側 `✓`/`↶` 深色玻璃細邊框圓鈕; 修復清單鈴鐺 (`UI-16`) 誤顯波弧並清理關閉提醒後之殘留欄位; 強化 `.github/workflows/release.yml` 併發排隊與草稿發版流程 | 已完成 | 無 |
| **v1.2.6** | `v1.2.6` | 超級島展開態原生 `RemoteViews` DIY 重構與 `UI-22d` 簡化: 建立日/夜間焦點卡片版面 (`live_island_card_dark/light.xml`) 與 `64dp×34dp` 等寬中性深灰純文字膠囊, 單項目與清單上半部副標全面對齊且臨期 `+30 分` 固定浮現於 `已備` 左側, 清單下半部改採等寬圓角 Chevron 切換鈕與 7 格滑動視窗純定位條並於剩餘 <= 1 項自動收合, 自 `UI-22d` 移除進度樣式切換 UI (保留 DataStore 與 JSON 備份向後相容) 並同步治理文件 | 已完成 | 無 |
| **v1.2.7** | `v1.2.7` | 獨立即時動態核心 (`KIND_LIVE_UPDATE`) 與互動體驗重構: 免升 Room `v8` 實現清點提醒/即時動態/自動復原三者完全獨立正交, 支援單項目與清單 24hr 不間斷常駐即時動態與勾選已備 4 秒反悔收島後保留設定自動回島, 隱藏 `UI-44` 快速偏移列, 單項目 `UI-42` 重構為三頁垂直對齊分頁並將中間「即時動態」改為單一結束時間滾輪承接清點提醒開始時間, 新增即時動態覆蓋一般提醒通知互斥保護, 清單即時動態收斂至 `UI-22d` (2 小時啟用鈕, 24hr 常駐開關與行內常用圖示列加更多選單) 並同步 `UI-16`/`UI-28` 波弧鈴鐺判定 | 已完成 | 無 |
| **v1.2.8** | `v1.2.8` | 全 App 統一純白 2D 圖示庫與 `UI-22d` / `UI-42` 體驗升級: 建立 20 組 (4x5 語意分組, 40 支實心/空心 XML VectorDrawable) 統一圖示庫與免升 Room `v7` 之 `LiveIconSpec` (`icon:`/`text:` 1..2 字素簇, 舊裸 Emoji 自動回退預設鈴鐺), 三層即時動態渲染器接入 `LiveIconBitmapRenderer` 深淺面自動著色與 60m/240m/常駐收尾契約, 抽出共用 `AppIconPickerRow` 與向下展開 4x5 `AppIconLibraryPopup`, 重構 `UI-22d` 對齊標籤卡雙列骨架 (`1 時`/`4 時`/`常駐` 與 `HH:MM:SS` 即時倒數) 並整合 `UI-42` 共用圖示軌與 2 字自訂輸入框 | 已完成 | 無 |
| **v1.2.9** | `v1.2.9` | HyperOS 超級島展開態原生化視覺對齊與一體式導覽條升級: 單項目省略 `Notification.contentIntent` 移除系統底部下拉握把並以 `minHeight="84dp"` 垂直置中貼齊原生手電筒高度 (改於卡片根容器綁定點擊直開 App, 清單態保留握把); 主圖示放大至 `42dp` (向量內距縮減至 `4%`), 標題升至 `16sp` Bold / `13sp` 低對比副標, 動作膠囊升級為 `68dp x 42dp` 深色毛玻璃半透明材質 (`#2BFFFFFF`) 與淺色深灰底 (`#FF3E3E40`); 清單底部改採 `34dp` 一體式低對比膠囊導覽條搭配 `22dp` 左右箭頭 (`#FF1C1C1E` 淺色專用深灰箭頭), `8dp` 底部握把留白與 `540x40` 路線 A 加寬 7 格滑動視窗純定位條 | 已完成 | 無 |
| **v1.2.10** | `v1.2.10` | 未展開超級島去圓環改倒數/狀態, 降級路徑對齊, `UI-52` 收斂與 `v1.2.*` 死碼總清查: 未展開小島與大島徹底移除進度圓環, 小島改純 2D 圖示, 大島左側僅放純 2D 圖示避讓中央挖孔, 右側依情境顯示原生倒數 (`setBigIslandCountdown`) / 常駐清單 `checked/total` / 常駐單項目 `常駐`/`ON` / 反悔 `復原`/`Undo`; Android 16 與 Legacy 降級路徑清單 `+30 分` 閘控對齊 DIY 臨期與非反悔條件; `UI-52` 診斷面板移除實驗 C~G 並升級測試 B 冒煙; 刪除 `EmojiIconRenderer.kt`, 舊圓鈕色票與 ViewModel 死接線及 33 個孤立字串鍵 (維持舊備份相容讀取) | 已完成 | 無 |

> 已完成里程碑 (`v1.1.0` Phase 1~9, `v1.2.0` Phase 0~4) 之詳細 Checklist 與檔案快照僅留本機歸檔 (`docs/archive/PROJECT_STATE_ARCHIVE.md`, 未入版控); 各版變更與測試規模見 `CHANGELOG.md` (歷史見 `docs/archive/CHANGELOG_ARCHIVE.md`).

### 2.1 HOOK 表

| 編號 | 狀態 | 位置 | 用途說明 |
| :--- | :--- | :--- | :--- |
| `HOOK-01` | 已實作 | `infocard/ProgressSummaryContent.kt` / `infocard/CapsuleProgressModule.kt` -> `colorpicker/ThemeColorPickerModal.kt` (`UI-47d`) | 長按資訊卡編輯鈕 (`350ms`) 開啟自訂應用程式色彩彈窗, 同步小工具與備份 |
| `HOOK-02` | 預留中 | `list/ItemMoveToBottomTransition.kt` (`ItemMoveToBottomTransitionSpec`) | 項目拖曳手把左滑超過 `56.dp` 置底之專屬滑出 / 落底物理動畫 |
| `HOOK-03` | 預留中 | `CheckItemEntity` (`category`/`priority`/`note`/`quantity`) + `ChecklistFilterState` | 多維度分類, 優先級, 數量, 備註展示與複合篩選列 |
| `HOOK-04` | 預留中 | `ItemStatusLogEntity` / `ItemStatusLogDao` (`item_status_logs`) | 清點歷程統計視圖與歷史異動趨勢分析 |
| `HOOK-05` | 預留中 | `reminder/CapsuleDatePickerOverlay.kt` (`CapsuleDatePickerBody`) | 以自訂物理滾動膠囊日曆替換內嵌 Material 3 `DatePicker` |
| `HOOK-06` | 已預留 | `tactile/SoundEffectCatalog.kt` (`SoundEffectSpec.rawResId`) | 填入 `res/raw` 資源 ID 即可零侵入覆蓋內建 16 語意合成音效 (見 `docs/SOUND_EFFECTS_GUIDE.md`) |

## 3. 檔案結構索引

| 路徑 | 職責 |
| :--- | :--- |
| `app/src/main/kotlin/com/example/totalcheck/MainActivity.kt` | 啟動入口, 冷啟動主題防閃爍, `MainViewModel.Factory` 注入與 Intent 導頁 |
| `app/src/main/kotlin/com/example/totalcheck/ui/theme/` | 三軌色彩系統, `LocalReducedMotion`, 色盤推導與降採樣圓形主題擴散轉場 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/` | `MainViewModel` 狀態切片, 樂觀佇列, 標籤 / 備份 / 即時動態協作, 主畫面根容器 (`UI-01`), 標題列 (`UI-03`~`UI-06`), 骨架屏 (`UI-02`) 與延後浮層 Activity (`UI-50`) |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/tabbar/` | 頁籤列 (`UI-07`~`UI-10`), 拖曳排序與動態擴容 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/list/` | 雙向堆疊零重組列表 (`UI-23`), 項目膠囊卡片, 行內編輯置中, 拖曳排序與長按刪除 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/` | 進度資訊卡 (`UI-11`~`UI-18`), 1:1 推移設定面板 (`UI-19`~`UI-22d`) 與 `UI-22d` 雙列即時通知設定卡 (時長分段選取, `HH:MM:SS` 即時倒數與共用圖示軌) |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/input/` | 底部快速輸入列 (`UI-35`), 語音輸入按鈕與剪貼簿匯入接線 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/speech/` | 純離線語音辨識控制器, 語系比對與 Android 13+ 模型診斷 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/reminder/` | 提醒設定彈窗 (`UI-42`), 3D 時間滾輪 (`UI-43`), 即時動態時段視窗, 可靠度健檢與延後介面 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/colorpicker/` | 雙角色自訂色彩彈窗 (`UI-47d`, Guard 3 唯一色盤白名單) 與即時預覽 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/tactile/` | 滑出取消按壓修飾符 (`ADR-009`), 段落感觸覺波形引擎與純離線 16 語意操作音效 |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/` | 記憶鍵盤高度彈窗宿主 (`UI-37`), 清單 / 標籤 / 新增彈窗, 全 App 共用圖示選取原語 (`AppIconPickerRow`, `AppIconLibraryPopup`), 標籤圖示門面 (`TagIconCatalog`) 與隱藏即時動態診斷面板 (`UI-52`) |
| `app/src/main/kotlin/com/example/totalcheck/ui/main/settings/global/` | 全域設定面板 (`UI-47c`), 常駐快速新增設定卡 (`UI-51`) 與全量備份還原介面 |
| `app/src/main/kotlin/com/example/totalcheck/data/common/` | `runSuspendCatching` 防吞取消工具, 32 位元位移 `PendingIntent` 編碼與全 App 20 組實心/空心 VectorDrawable 映射表 (`AppIconDrawableRegistry`) |
| `app/src/main/kotlin/com/example/totalcheck/data/io/` | SAF 串流讀取與 `2 MB` 上限防 OOM 工具 |
| `app/src/main/kotlin/com/example/totalcheck/data/liveupdate/` | 跨午夜時段計算, 三層策略降級渲染器, 深淺通知表面與 1..2 字素簇離線圖示繪製器 (`LiveIconBitmapRenderer`), 7 格滑動視窗純定位條繪製器 (`LiveLocatorBarRenderer`), `LiveSessionCoordinator`, `LiveUpdatePocTester` (A/B 冒煙), 常駐快速新增與廣播接收器 |
| `app/src/main/kotlin/com/example/totalcheck/data/local/` | Room `v7` 資料庫單例, 實體, DAO 與無損遷移鏈 |
| `app/src/main/kotlin/com/example/totalcheck/data/model/` | 純 Kotlin 雙層標籤模型 (`#list:` Token 與 JSON 編解碼), 全 App 統一圖示目錄 (`AppIconCatalog`) 與即時動態免遷移圖示協定 (`LiveIconSpec`) |
| `app/src/main/kotlin/com/example/totalcheck/data/parser/` | 零 `android.*` 依賴之雙模式文字解析器與清單 / 全量備份編解碼器 |
| `app/src/main/kotlin/com/example/totalcheck/data/preferences/` | Preferences DataStore, 備份偏好分流與同步冷啟動語系快取 |
| `app/src/main/kotlin/com/example/totalcheck/data/reminder/` | 精準鬧鐘排程, 格式化, 可靠度健檢, 喚醒鎖與背景廣播接收器 |
| `app/src/main/kotlin/com/example/totalcheck/data/repository/` | 清單, 提醒, 備份儲存庫, 單交易原子變更與外部同步埠 |
| `app/src/main/kotlin/com/example/totalcheck/data/theme/` | 純 Kotlin WCAG >= 4.2 色盤推導引擎 |
| `app/src/main/kotlin/com/example/totalcheck/data/widget/` | 原生 `RemoteViews` 網格 / 計數條渲染器, 單通道序列化同步與點擊處理管線 |
| `app/src/test/` & `app/src/androidTest/` | 純 JVM 領域單元測試, 共用 `TestFakes` 夾具與儀器冒煙測試 (統計見標頭表) |
| `docs/`, `scripts/`, `.github/` | 核心治理文件, 按需技能葉節點 (`docs/skills/README.md`), 靜態守門腳本與 CI / Release 工作流 |

> 完整單檔與測試套件明細快照僅留本機歸檔 (`docs/archive/PROJECT_STATE_ARCHIVE.md`, 未入版控), 歷史版本可由 Git 紀錄查閱.

## 4. 下一步

1. 依實機日常使用回饋追蹤 `v1.2.1` 單項目與清單即時動態 (`UI-22c`, `UI-42`, `UI-51`, `UI-52`), 臨期延長與預警重繪, 桌面小工具同步與單手延後浮層 (`UI-50`) 穩定度.
2. 依實際使用需求評估 `HOOK-02`~`HOOK-05` 規劃優先序 (項目左滑置底專屬動畫, 多維度分類篩選, 清點歷程統計視圖, 自訂膠囊日曆).
3. 補齊 `README.md` 實機操作截圖與深淺主題展示圖.
