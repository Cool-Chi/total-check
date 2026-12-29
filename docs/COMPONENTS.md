<!-- tpl: COMPONENTS v1.0 | snapshot: tpl-2026.12.4 -->
# TotalCheck 元件清冊 (`COMPONENTS.md`)

> 寫入者: AI Studio 於收尾 Phase 寫入 (AGENTS §5.3), 本機審. 所有需求, 規格與註解提及 UI 元件時一律使用本表「正式名稱」. 編號範圍: `UI-01~UI-52` (含已退役與子號; 詳見末節退役規則).

## 1. 全頁容器與頂部標題列 (UI-01~UI-06)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-01 | 主畫面根容器 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckScreen.kt` | 單頁根容器與清單頁協調層, 整合轉場, 分頁, 語音與彈窗宿主 | ADR-003 |
| UI-02 | 啟動骨架屏 | `app/src/main/kotlin/com/example/totalcheck/ui/main/SkeletonShimmer.kt` | 冷啟動等待 DataStore 與 Room 首幀期間之微光掃描佔位畫面 | 無 |
| UI-03 | 頂部標題列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TopAppHeaderBar.kt` | 畫面最上方品牌標題與設定/主題控制列 | 無 |
| UI-04 | 頂欄品牌標題 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TopAppHeaderBar.kt` | 左上角「隨身清點板」品牌標題文字, 依三語系同步切換 | ADR-015 |
| UI-05 | 頂欄設定鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TopAppHeaderBar.kt` | 短按旋轉展開全域設定面板, 長按開診斷面板, 權限異常亮警示點 | ADR-008 |
| UI-06 | 頂欄主題鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TopAppHeaderBar.kt` | 最右側太陽/月亮鈕, 短按切亮暗主題, 長按切動態取色 | 無 |

## 2. 頂部清單頁籤列 (UI-07~UI-10)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-07 | 清單頁籤列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/tabbar/ExpandingChecklistTabBar.kt` | 頂欄下方可橫向捲動之膠囊頁籤列, 右尾具漸層淡化 | 無 |
| UI-08 | 清單頁籤 | `app/src/main/kotlin/com/example/totalcheck/ui/main/tabbar/ExpandingChecklistTabItem.kt` | 單一清單頁籤, 選中放大推開鄰項, 支援長按拖曳排序與雙擊改名 | ADR-014 |
| UI-09 | 頁籤改名輸入框 | `app/src/main/kotlin/com/example/totalcheck/ui/main/tabbar/ExpandingTabAuxSlots.kt` | 雙擊已選中清單頁籤後原地展開之行內輸入框與確認鍵 | ADR-005 |
| UI-10 | 頁籤新增鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/tabbar/ExpandingChecklistTabBar.kt` | 釘選於清單頁籤列最右側圓形新增鈕, 點擊開啟新增清單彈窗 | 無 |

## 3. 清單資訊卡與資訊卡設定面板 (UI-11~UI-22d)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-11 | 清單資訊卡 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/CapsuleProgressModule.kt` | 主狀態卡, 長按蓄力後以彈簧無縫展開資訊卡設定面板並下推列表 | ADR-005, ADR-006 |
| UI-12 | 資訊卡進度摘要 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 資訊卡左上角尚缺/已備齊狀態文字, 支援清單自訂文案 | 無 |
| UI-13 | 資訊卡進度條 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 資訊卡中段具過衝回彈動效之水平進度條 | 無 |
| UI-14 | 資訊卡重置鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/MorphingResetCloseButton.kt` | 右上角重置膠囊鈕, 隨面板展開同步變形為關閉鈕且按壓層置前 | ADR-009 |
| UI-15 | 資訊卡篩選鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 左下圓鈕, 短按切換只看未帶, 長按開標籤篩選並替換標籤圖示 | ADR-010 |
| UI-16 | 資訊卡提醒鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 清單提醒或清單獨立即時動態時藍亮, 僅項目提醒時維持中性底色; 略過優先顯示暫停鈴鐺, 啟用清單即時動態轉動態波弧實心鈴鐺 (與單項目即時動態嚴格隔離) | ADR-011 |
| UI-17 | 資訊卡編輯鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 短按開啟清單改名彈窗 (UI-40), 長按開啟自訂色彩彈窗 (UI-47d) | ADR-009 |
| UI-18 | 資訊卡刪除鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ProgressSummaryContent.kt` | 右下最右側垃圾桶圓鈕, 點擊開啟清單刪除彈窗 | 無 |
| UI-19 | 資訊卡設定面板 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/InfoCardSettingsPanel.kt` | 5 卡循環聚焦輪播面板, 視覺焦點與 settledPage 解耦且無副標 | ADR-006, ADR-007, ADR-008 |
| UI-20 | 設定面板頂部標題列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/LiquidSettingsPageIndicator.kt` | 頂部 5 段三層零重組液態圖示與圓點指示條, 與關閉鈕同軸齊平 | ADR-007 |
| UI-21 | 設定面板標籤管理區 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/TagScopeSettingsCard.kt` | 清單空心標籤管理與原地再編輯, 複用共用 6 格液態圖示軌 (`AppIconPickerRow`) 與向下展開 4x5 分組浮窗 (`AppIconLibraryPopup`), 儲存同步全清單項目與小工具 | ADR-010 |
| UI-22 | 設定面板封存區 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ArchivedItemsSettingsCard.kt` | 當前清單封存項目列表, 支援單項還原與永久刪除 | 無 |
| UI-22b | 設定面板匯入匯出區 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ImportExportSettingsCard.kt` | 單清單剪貼簿智慧匯入 (純文字/JSON) 與複製或儲存 JSON | 無 |
| UI-22c | 設定面板設定區 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ChecklistGeneralSettingsCard.kt` | 清單語意文案範本與三區即時迷你示意表單, 支援單鍵恢復預設 | ADR-008 |
| UI-22d | 設定面板即時通知區 | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ChecklistLiveUpdateSection.kt` | 對齊標籤卡雙列骨架 (零容器套容器): 上列左側待機為三段式液態時長選取器 (`1 時`/`4 時`/`常駐`), 進行態平滑切換為 `HH:MM:SS` 等寬即時倒數或常駐進行中, 右側對應啟動/結束鈕 (含通知權限請求); 下列複用共用 6 格液態圖示軌 (`AppIconPickerRow`, 預設鈴鐺 + 清單常用 4 圖示 + 第 6 格向下展開 4x5 分組捲動浮窗 `AppIconLibraryPopup`) | ADR-008, ADR-016, ADR-019 |

## 4. 項目堆疊列表與項目卡片 (UI-23~UI-34)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-23 | 項目堆疊列表 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/BidirectionalStackedCardList.kt` | 零重組 Layout 捲動容器, 支援頂底堆疊, 行內置中與 1:1 下推 | ADR-001, ADR-005, ADR-006 |
| UI-24 | 項目卡片 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 單一清點膠囊列, 短按原位勾選不沉底, 長按啟動長按刪除環 | ADR-001 |
| UI-25 | 項目狀態指示條 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 項目卡片左側垂直色條, 啟用自動復原時同步轉為 primary 藍色 | ADR-011 |
| UI-26 | 項目名稱 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 項目主文字, 已勾選淡化加刪除線, 行內編輯切為 BasicTextField | ADR-005 |
| UI-27 | 項目提醒時間 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemSubComponents.kt` | 狀態窗左側純視覺雙行等寬提醒標記, 停用獨立點擊以防誤觸 | ADR-011 |
| UI-28 | 項目狀態窗-提醒面 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleItemStatusFlipWindow.kt` | 狀態膠囊正面, 略過優先顯示暫停鈴鐺, 啟用單項目獨立即時動態或即時通知轉動態波弧實心鈴鐺; 短按設排程, 長按快設循環, 左右滑 3D 翻轉 | ADR-011 |
| UI-29 | 項目狀態窗-標籤面 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleItemStatusFlipWindow.kt` | 狀態膠囊背面顯示最多 2 標籤圖示, 短按開標籤窗, 長按快切 | ADR-010 |
| UI-30 | 項目編輯鈕 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 項目右側鉛筆鈕, 點擊鎖定置中聚焦並進入行內編輯模式 | ADR-005 |
| UI-31 | 項目拖曳手把 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 最右側六點手把, 支援上下懸浮拖曳排序與左滑移至清單底部 | ADR-014 |
| UI-32 | 項目編輯工具列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemSubComponents.kt` | 行內編輯右側展開四鈕工具列 (封存/遷移/確認/取消) | 無 |
| UI-33 | 項目長按刪除環 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemRow.kt` | 長按項目沿外框順時針填滿之刪除進度環, 連刪遞減並附漸進震動 | ADR-014 |
| UI-34 | 項目拖曳佔位槽 | `app/src/main/kotlin/com/example/totalcheck/ui/main/list/CapsuleCheckItemSubComponents.kt` | 拖曳項目卡片排序時於原位顯示之虛線膠囊佔位框 | 無 |

## 5. 底部輸入與回饋元件 (UI-35~UI-36)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-35 | 底部快速輸入列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/input/QuickInputBar.kt` | 隨 IME 升降之新增項目列, 含貼上鈕, 提示詞編輯與純離線語音 | ADR-004, Guard 1 |
| UI-36 | 底部提示條 | `app/src/main/kotlin/com/example/totalcheck/ui/main/TotalCheckSnackbarHost.kt` | 底部浮動回饋提示, 提供刪除/重置/封存/遷移復原與語音錯誤提示 | 無 |

## 6. 懸浮彈窗, 全域設定與色彩自訂元件 (UI-37~UI-47d)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-37 | 彈窗遮罩宿主 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/ScopedModalOverlay.kt` | 記憶軟鍵盤高度之首幀零跳動局部模態容器, 開啟期間凍結背景 IME | ADR-005 |
| UI-38 | 彈窗液態分頁列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/LiquidTabBar.kt` | 非對稱雙彈簧滑動膠囊分段控制器, 雙層 clipPath 反色附觸覺音效 | ADR-014 |
| UI-39 | 新增清單彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/CreateChecklistModalContent.kt` | 建立空白清單或經 SAF/剪貼簿解析匯入清單並即時預覽微調 | ADR-018 |
| UI-40 | 清單改名彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/ChecklistActionModals.kt` | 短按資訊卡編輯鈕開啟之清單改名對話框 | 無 |
| UI-41 | 清單刪除彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/ChecklistActionModals.kt` | 點擊資訊卡刪除鈕開啟並顯示項目數之刪除二次確認框 | 無 |
| UI-42 | 提醒排程彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/reminder/ReminderModalContent.kt` | 單項目為清點提醒/即時動態/自動復原三分頁垂直對齊排程窗 (即時動態頁採單一結束時間滾輪, 時段模式承接清點提醒開始時間與重複週期/日期, 含 24hr 常駐開關, 共用 6 格液態圖示軌 `AppIconPickerRow` + 向下展開 4x5 分組捲動浮窗 `AppIconLibraryPopup` 及單行 1..2 字素簇文字/Emoji 自訂輸入框與一鍵清除鈕), 清單為純清點提醒單頁窗並含可靠度警示 | ADR-011, ADR-012, ADR-016 |
| UI-43 | 3D 時間滾輪 | `app/src/main/kotlin/com/example/totalcheck/ui/main/reminder/TactileDrumWheel.kt` | 時/分 3D 圓柱滾輪, 支援點擊切四格直輸與快滑刻度觸覺音效 | ADR-014 |
| UI-44 | 時間快捷與週期列 | `app/src/main/kotlin/com/example/totalcheck/ui/main/reminder/ReminderConfigContent.kt` | 相對/定點快捷時間晶片 (預設隱藏保留參數擴充), 4 格分頁列 (含膠囊日曆) 與星期循環鈕 | 無 |
| UI-45 | 項目標籤彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/TagModalsContent.kt` | 短按項目狀態窗標籤面開啟之合併標籤選取窗, 區分實心全域與空心清單 | ADR-010 |
| UI-46 | 標籤篩選彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/TagModalsContent.kt` | 長按資訊卡篩選鈕開啟之單一標籤篩選彈窗, 含全部項目清除項 | ADR-010 |
| UI-47 | 獨立封存彈窗(已退役) | `app/src/main/kotlin/com/example/totalcheck/ui/main/infocard/ArchivedItemsSettingsCard.kt` | 已退役, 由 UI-22 設定面板封存區取代 | 無 |
| UI-47b | 項目遷移彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/ChecklistActionModals.kt` | 跨清單搬移自動剔除不相容清單標籤, 保留提醒排程並支援復原 | ADR-010 |
| UI-47c | 全域設定面板 | `app/src/main/kotlin/com/example/totalcheck/ui/main/settings/global/GlobalSettingsModal.kt` | 頂部保留 62.dp 露設定鈕, 8 卡單頁面板且各卡無右上角副標; 全域實心標籤管理複用共用 6 格液態圖示軌 (`AppIconPickerRow`) 與向下展開 4x5 分組浮窗 (`AppIconLibraryPopup`) | ADR-008, ADR-010, ADR-014, ADR-017 |
| UI-47d | 自訂應用程式色彩彈窗 | `app/src/main/kotlin/com/example/totalcheck/ui/main/colorpicker/ThemeColorPickerModal.kt` | 雙角色色盤預覽與推導, 套用後關動態取色並同步小工具與備份 | ADR-009, Guard 3 |

## 7. 桌面小工具, 通知浮層與即時動態元件 (UI-48~UI-52)

| UI 編號 | 正式名稱 | 程式碼路徑 | 一句話行為契約 | 相關 ADR 或 Guard |
| :--- | :--- | :--- | :--- | :--- |
| UI-48 | 網格桌面小工具 | `app/src/main/kotlin/com/example/totalcheck/data/widget/TotalCheckWidgetReceiver.kt` | 自適應多欄原生 RemoteViews 網格小工具, 同步自訂文案與色盤 | ADR-002, Guard 4 |
| UI-49 | 計數條桌面小工具 | `app/src/main/kotlin/com/example/totalcheck/data/widget/TotalCheckCounterWidgetReceiver.kt` | 單列計數與進度條小工具, 支援清單切換, 色盤同步與寬版重置 | ADR-002, Guard 4 |
| UI-50 | 通知延後刻度浮層 | `app/src/main/kotlin/com/example/totalcheck/ui/main/SnoozeOverlayActivity.kt` | 獨立透明延後滑桿浮層, 排程成功才清原通知, 取消保留原通知 | ADR-013 |
| UI-51 | 通知列常駐快速新增設定卡 | `app/src/main/kotlin/com/example/totalcheck/ui/main/settings/global/QuickAddNotificationSettingsCard.kt` | 軌道 B 常駐快速新增總開關與目標清單卡, 無副標 | ADR-008, ADR-017 |
| UI-52 | 即時動態診斷面板 | `app/src/main/kotlin/com/example/totalcheck/ui/main/modal/LiveUpdateDiagnosticsModal.kt` | 長按頂欄設定鈕開啟, 提供環境狀態, 通道切換, 雙通道/超級島實驗 C~G PoC 與活躍清單/單項目工作階段摘要 (正式超級島展開態採原生 RemoteViews DIY 焦點卡片: 單項目去握把 84dp 垂直置中, 清單保留握把, 42dp 主圖示含 4% 向量內距, 68dp x 42dp 毛玻璃膠囊鈕, 16sp Bold 標題 / 13sp 60% 白副標, 清單底部 34dp 一體式低對比膠囊導覽條含 22dp 箭頭, 540x40 路線 A 加寬 7 格定位條與 8dp 底部握把避讓間距) | ADR-016 |

## 8. UI 原語

基礎 UI 原語清單 (含共用圖示選取軌道 `AppIconPickerRow` 與向下展開 4x5 分組捲動浮窗 `AppIconLibraryPopup`, 取代已移除之 `LiquidFixedTagIconRow` 與 `MoreTagIconsPopup`) 與硬性紅線 (含 `SlideOutCancelModifier` 須置於自訂繪製修飾符之前) 統一維護於 `docs/DESIGN_SYSTEM.md` §3.1, 本檔不重複列舉.

## 編號與退役規則

- 編號格式為 `UI-NN` (2 至 3 位數字, 必要時加單一小寫英文字尾子號, 例 `UI-22b`, `UI-47c`); 嚴禁大寫字尾或單碼數字 (`UI-5`).
- 排序鍵為 `(數字, 字尾)`: 例 `UI-22 < UI-22b < UI-22c < UI-23`, 全表唯一遞增, 不得重用已退役編號.
- 元件移除時保留原列並於正式名稱註記 `(已退役)`, 程式碼路徑欄填占位或替代檔路徑, 行為契約說明取代元件與原因; 不直接刪除編號列.
- 檔首 `UI-01~UI-NN` 為全專案唯一範圍宣告源; 他處僅引用單一 `UI-NN`, 不重複宣告範圍 (SPEC §B).
