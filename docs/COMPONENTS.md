# TotalCheck — UI 元件正式命名與程式碼定位索引 (`docs/COMPONENTS.md`)

> **基準版本：`v0.33.0`（`versionCode = 29`）**
> **狀態：已核對定案（共 54 項現役正式名稱，`UI-01` ～ `UI-50` 扣除已退役 `UI-47`，含擴充子號 `UI-22b/c`、`UI-47b/c/d` 與獨立延後浮層 `UI-50`）**
> **唯一溝通基準**：所有需求討論、規劃書（`implementation_plan.md`）、程式碼註解與基準文件更新，提及任何 UI 元件時**一律使用本表「正式名稱」**。
> **AI 索引提示**：本表每一列均標註「**所在原始檔**」、「**Composable / 類別**」與「**`testTag` / 資源 ID**」，可用於直接定位程式碼。

---

## 1. 全頁容器與頂部標題列（`UI-01` ～ `UI-06`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-01` | **主畫面根容器** | `TotalCheckScreen.kt` / `ChecklistPageContent.kt` | `TotalCheckScreen` / `ChecklistPageContent` | — | 單頁根容器與單清單頁內容（整合圓形主題轉場、清單分頁、離線語音診斷、可靠度狀態監聽、全域設定面板與彈窗遮罩宿主） |
| `UI-02` | **啟動骨架屏** | `SkeletonShimmer.kt` | `TotalCheckSkeletonShimmer` | `skeleton_shimmer_root` | 冷啟動等待 DataStore / Room 首幀期間之微光掃描佔位畫面（最少 `700ms`） |
| `UI-03` | **頂部標題列** | `TopAppHeaderBar.kt` | `TopAppHeaderBar` | — | 畫面最上方品牌標題與設定／主題控制列（高 `56.dp`） |
| `UI-04` | **頂欄品牌標題** | `TopAppHeaderBar.kt` | `TopAppHeaderBar` | `header_brand_title` | 左上角「隨身清點板」品牌標題文字 |
| `UI-05` | **頂欄設定鈕** | `TopAppHeaderBar.kt` | `TopAppHeaderBar` | `global_settings_button` / `global_settings_attention_dot` | 頂部標題列右側齒輪按鈕（`40.dp`）；點擊旋轉 `0° ⇄ +120°` 並作為錨點展開**全域設定面板**；當通知、精準鬧鐘或電池優化權限任一異常時，於右上角顯示動態錯誤色警示點（`global_settings_attention_dot`） |
| `UI-06` | **頂欄主題鈕** | `TopAppHeaderBar.kt` | `TopAppHeaderBar` | `theme_toggle_button` | 頂部標題列最右側太陽／月亮按鈕（`40.dp`，與**頁籤新增鈕**同軸）；短按切換亮暗主題、長按切換動態取色 |

---

## 2. 頂部清單頁籤列（`UI-07` ～ `UI-10`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-07` | **清單頁籤列** | `ExpandingChecklistTabBar.kt` | `ExpandingChecklistTabBar` | `checklist_tab_bar` | 頂部標題列下方可橫向捲動之膠囊頁籤列（右側尾部 `32.dp` `DstIn` 漸層淡化） |
| `UI-08` | **清單頁籤** | `ExpandingChecklistTabBar.kt` | `ExpandingChecklistTag` | `checklist_tab_<id>` | 單一清單膠囊頁籤；選中放大 `1.08f` 推開鄰項、點擊觸發 `TabSwitch` 震動與音效並遠距預熱切換、長按懸浮拖曳排序、雙擊進入行內改名 |
| `UI-09` | **頁籤改名輸入框** | `ExpandingChecklistTabBar.kt` | `InlineEditingChecklistTag` | `checklist_tab_inline_input_<id>` | 雙擊已選中**清單頁籤**後原地展開之行內文字輸入框與確認鍵 |
| `UI-10` | **頁籤新增鈕** | `ExpandingChecklistTabBar.kt` | `ExpandingChecklistTabBar` | `add_checklist_button` | 固定釘選於**清單頁籤列**最右側的圓形「+」按鈕（`40.dp`），點擊開啟**新增清單彈窗** |

---

## 3. 清單資訊卡與資訊卡設定面板（`UI-11` ～ `UI-22c`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-11` | **清單資訊卡** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `capsule_progress_module` | **清單頁籤列**下方主狀態卡；長按非按鈕區經 `80ms` 緩衝＋`420ms` 8 階漸進震動與藍框微沉蓄力後，以單軸彈簧 `spring(0.86f, 270f)` 無縫展開 `1x ⇄ 2x (+16.dp)` **資訊卡設定面板** |
| `UI-12` | **資訊卡進度摘要** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `progress_summary_text` | **清單資訊卡**左上角「尚缺 X / 共 Y 項」或「已備齊」狀態文字（支援由**設定面板設定區**自訂文案） |
| `UI-13` | **資訊卡進度條** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | — | **清單資訊卡**中段具備過衝回彈效果的水平進度條 |
| `UI-14` | **資訊卡重置鈕** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `reset_checklist_button` / `close_info_card_settings_button` | **清單資訊卡**右上角「重置」膠囊鈕（`88.dp × 40.dp`，固定於 `top = 14.dp, end = 18.dp`；具 `1.dp` `outlineVariant` 外框，停用態淡化為 `40%` 對齊**資訊卡刪除鈕**；`slideOutCancelClickable` 包覆繪製層外防按壓淺色外圈），與面板展開進度同步變形（`88×40dp ⇄ 30×30dp`）並平滑插值外框為關閉鈕 `✕` |
| `UI-15` | **資訊卡篩選鈕** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `filter_unchecked_button` | **清單資訊卡**左下 `40.dp` 圓鈕；短按切換「只看未帶」，長按開啟**標籤篩選彈窗**並動態替換為所選實心／空心標籤圖示 |
| `UI-16` | **資訊卡提醒鈕** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `checklist_reminder_button` | **清單資訊卡**右下 `40.dp` 圓鈕（左 1）；清單啟用提醒時藍色高亮，僅清單內有項目啟用提醒時維持中性底色並轉為實心鈴鐺 |
| `UI-17` | **資訊卡編輯鈕** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `rename_checklist_button` | **清單資訊卡**右下 `40.dp` 圓鈕（左 2，鉛筆）；短按開啟**清單改名彈窗（`UI-40`）**，長按 `350ms` 開啟**自訂應用程式色彩彈窗（`UI-47d`）**（原 `[HOOK-01]` 已實作） |
| `UI-18` | **資訊卡刪除鈕** | `CapsuleProgressModule.kt` | `CapsuleProgressModule` | `delete_checklist_button` | **清單資訊卡**右下 `40.dp` 圓鈕（最右，垃圾桶）；點擊開啟**清單刪除彈窗** |
| `UI-19` | **資訊卡設定面板** | `InfoCardSettingsPanel.kt` | `InfoCardSettingsPanelContent` | `info_card_settings_panel` / `info_settings_card_pager` | 長按**清單資訊卡**展開並 1:1 向下推移**項目堆疊列表**之內嵌 4 卡片無限循環 **Center-focus Scaling** 輪播面板（輪播起始於 `Y = 48.dp` 低於關閉鈕 `44.dp`；依容器可見中心映射 `X:0.90f / Y:0.86f` 縮放、`alpha 0.84f`、`pivotY = 0.90f`＋`4.dp` 微降與 Draw 階段漸層框線；視覺焦點與 `settledPage` 解耦，側卡點擊直接聚焦且無頂部副標小字） |
| `UI-20` | **設定面板頂部標題列** | `InfoCardSettingsPanel.kt` | `LiquidSettingsPageIndicator` | `info_settings_page_indicators` | **資訊卡設定面板**頂部三層零重組液態圖示⇄圓點指示條（`22.dp` 高，與關閉鈕垂直同軸齊平：底層 4 格極簡圖示含第 4 格 `TextFields` → 主色液態膠囊 → `clipPath` 揭示 `onPrimary` 圓點） |
| `UI-21` | **設定面板標籤管理區** | `InfoCardSettingsPanel.kt` / `LiquidFixedTagIconRow.kt` | `TagScopeSettingsCard` / `TagPoolEditorSection` / `LiquidFixedTagIconRow` | `settings_card_checklist_tags` / `settings_save_tag_button_checklist` / `settings_cancel_edit_tag_button_checklist` | 第 0 張卡片：清單專屬標籤（空心圖示）管理，含輸入列、固定 6 格非滑動液態圖示列（`LiquidFixedTagIconRow`＋第 6 格「⋯」氣泡浮窗 `MoreTagIconsPopup`）與可捲動標籤晶片池；**點擊既有標籤晶片**即帶入上方輸入列與圖示列進行原地再編輯（名稱／圖示、同池重名防呆、取消鈕），儲存後同步更新全清單套用項目與桌面小工具 |
| `UI-22` | **設定面板封存區** | `InfoCardSettingsPanel.kt` | `ArchivedItemsSettingsCard` | `settings_card_archived_items` | 第 1 張卡片：當前清單封存項目 `LazyColumn` 列表（已完成項顯示刪除線＋淡化字色，支援單項還原與永久刪除） |
| `UI-22b` | **設定面板匯入匯出區** | `InfoCardSettingsPanel.kt` | `ImportExportSettingsCard` | `settings_card_import_export` | 第 2 張卡片：單清單剪貼簿智慧匯入（純文字追加／`totalcheck.checklist.v1` JSON 新建）與複製文字、複製 JSON、儲存 JSON 檔 |
| `UI-22c` | **設定面板設定區** | `InfoCardSettingsPanel.kt` | `ChecklistGeneralSettingsCard` | `settings_card_general` | 第 3 張卡片（標題「顯示文字」、圖示 `Icons.Rounded.TextFields`）：單清單 `ChecklistDisplayConfig` 3 組等寬語意範本（清點／待辦／採買）、恢復預設鈕，以及分三區主畫面即時迷你元件示意（**項目狀態窗**、**資訊卡進度摘要**、**底部快速輸入列**）配對表單 |

---

## 4. 項目堆疊列表與項目卡片（`UI-23` ～ `UI-34`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-23` | **項目堆疊列表** | `StackedCardScrollLayout.kt` | `BidirectionalStackedCardList` | `checklist_items_list` | 自訂零重組 `Layout` 捲動容器（頂底 3 層立體堆疊壓縮、行內編輯單次鎖定置中與首尾虛擬補齊、背景非編輯項 `0.92f`/`0.25f` 縮小淡化與點擊空白自動儲存復歸、跨項觸覺震動、手風琴過捲動、進度卡高度 1:1 推移） |
| `UI-24` | **項目卡片** | `CapsuleCheckItemRow.kt` | `CapsuleCheckItemRow` | `check_item_card_<id>` | 單一清點項目 `24.dp` 膠囊列；短按原地切換勾選（全部備齊觸發雙連震與大調和弦）、提醒出現／消失採彈簧展開與 `animateContentSize` 平滑過渡高度、行內編輯時抬升 `10.dp` 陰影、長按啟動**項目長按刪除環** |
| `UI-25` | **項目狀態指示條** | `CapsuleCheckItemRow.kt` | `CapsuleCheckItemRow` | — | **項目卡片**左側垂直色條（未勾選琥珀橘／已勾選灰隱；啟用自動復原時與卡片外框同步轉為 `primary` 藍色） |
| `UI-26` | **項目名稱** | `CapsuleCheckItemRow.kt` | `CapsuleCheckItemRow` | — | **項目卡片**中段主文字（已勾選時套用刪除線與 `0.45f` 透明度；行內編輯時切換為 `BasicTextField`） |
| `UI-27` | **項目提醒時間** | `CapsuleCheckItemSubComponents.kt` | `CapsuleItemReminderTimeBadge` | `item_reminder_badge_<id>` | 位於狀態窗左側之純視覺等寬提醒時間標記（**已移除獨立點擊事件以防誤觸**，色調對齊**項目編輯鈕** `onSurfaceVariant`）；指定日期提醒與週期提醒皆採置中上下雙行垂直排列（上行顯示精簡日期或週期摘要，`maxWidth = 88.dp`；下行顯示 `HH:mm`；週期單次略過時上行緊接「略過」前綴如「略過每日」，無空白與相隔符號並整體淡化至 `0.68f`）；純無日期單次維持單行 |
| `UI-28` | **項目狀態窗・提醒面** | `CapsuleCheckItemSubComponents.kt` | `CapsuleItemStatusFlipWindow` | `item_status_pill_<id>` | `64.dp` 狀態膠囊正面（「待備 / ✓ 已備」；啟用提醒時顯示與待備同色 `onTertiaryContainer` 之實心鈴鐺；支援短按設提醒、長按循環快設 15m／略過／取消，左右滑動 3D 翻轉） |
| `UI-29` | **項目狀態窗・標籤面** | `CapsuleCheckItemSubComponents.kt` | `CapsuleItemStatusFlipWindow` | `item_tag_face_<id>` | `64.dp` 狀態膠囊背面（中性底色 `surfaceContainerHighest`，純圖示顯示最多 2 個實心全域／空心清單標籤；短按開**項目標籤彈窗**、長按快切最近添加標籤） |
| `UI-30` | **項目編輯鈕** | `CapsuleCheckItemRow.kt` | `CapsuleCheckItemRow` | `edit_item_button_<id>` | **項目卡片**右側鉛筆按鈕（`34.dp`），點擊鎖定置中聚焦並進入行內編輯模式 |
| `UI-31` | **項目拖曳手把** | `CapsuleCheckItemRow.kt` | `CapsuleCheckItemRow` | `drag_handle_<id>` | **項目卡片**最右側六點手把（`34.dp`）；上下拖曳懸浮排序（含抓起、微滴答換位與落位回饋）、左滑超過 `56.dp` 移至清單底部 |
| `UI-32` | **項目編輯工具列** | `CapsuleCheckItemSubComponents.kt` | `CapsuleItemEditActionToolbar` | `archive_item_button_<id>` / `migrate_item_button_<id>` / `save_item_button_<id>` / `cancel_edit_item_button_<id>` | 行內編輯時於右側展開之四鈕工具列 `[封存][遷移][確認 ✓][取消 ✗]`（確認鍵對齊原**項目編輯鈕**座標） |
| `UI-33` | **項目長按刪除環** | `CapsuleCheckItemRow.kt` / `CapsuleCheckItemSubComponents.kt` | `CapsuleCheckItemRow` / `buildClockwisePerimeterPath` | — | 長按**項目卡片** `120ms` 後沿外框順時針填滿之 `errorContainer` 進度環（首刪 `800ms`，4 秒內連刪遞減至最低 `450ms`，並隨進度釋放 8 階漸進觸覺震動） |
| `UI-34` | **項目拖曳佔位槽** | `CapsuleCheckItemSubComponents.kt` | `DashedCapsuleEmptySlot` | — | 拖曳**項目卡片**排序時於原位顯示的虛線膠囊佔位框 |

---

## 5. 底部輸入與回饋元件（`UI-35` ～ `UI-36`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-35` | **底部快速輸入列** | `QuickInputBar.kt` / `OfflineSpeechController.kt` | `QuickInputBarHost` / `QuickInputBar` / `QuickInputVoiceButton` | `quick_input_text_field` / `quick_input_paste_button` / `quick_input_submit_button` / `quick_input_voice_button` / `quick_input_placeholder_edit_field` | 畫面底部常駐新增項目列（隨 IME 升降，於**資訊卡設定面板**僅編輯文字／鍵盤開啟時暫時隱藏並於鍵盤收合即平滑彈出且跨頁不互卡；輸入框內右側常駐一鍵貼上鈕；切換清單時提示文字以 `160ms+160ms` 方向性滑動淡化過渡；未聚焦態雙重防線阻斷系統文字選取工具欄，長按原地編輯提示文字）；最右側 `48.dp` 按鈕依文字是否空白在**送出鈕**與**純離線語音輸入鈕**間平滑形變（原地即時模式短按自動停頓／長按 `≥300ms` 放開即停、收音時呈現零重組 RMS 聲波光環；亦可於全域設定切換為系統語音彈窗模式） |
| `UI-36` | **底部提示條** | `TotalCheckSnackbarHost.kt` | `TotalCheckSnackbarHost` / `TotalCheckFeedbackCoordinator` | — | 畫面下方浮動回饋提示（提供刪除、重置、封存、遷移、刪標籤之「復原」操作，以及語音權限與錯誤提示） |

---

## 6. 懸浮彈窗、全域設定與色彩自訂元件（`UI-37` ～ `UI-47d`）

| 編號 | 正式名稱 | 所在原始檔 | Composable / 元件 | `testTag` | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-37` | **彈窗遮罩宿主** | `ScopedModalOverlay.kt` | `ScopedModalHost` / `ModalPanelContainer` | `scoped_modal_overlay` / `modal_panel` | 記憶軟鍵盤高度之首幀零跳動局部模態彈窗容器與半透明遮罩（開啟期間凍結背景 IME，開合附帶柔和音效） |
| `UI-38` | **彈窗液態分頁列** | `LiquidTabBar.kt` | `LiquidTabBar` | — | 彈窗與設定卡片內之非對稱雙彈簧滑動膠囊分段控制器（雙層 `clipPath` 文字反色，切換觸發 `TabSwitch` 震動與音效） |
| `UI-39` | **新增清單彈窗** | `CreateChecklistModalContent.kt` | `CreateChecklistModalContent` (`ChecklistModalContent.CreateChecklist`) | — | 建立空白清單或透過 `ChecklistTextParser` + `DocumentUriReader`（剪貼簿／`.txt`/`.md`/`.csv`，`2 MB` 上限）解析匯入清單並即時預覽微調 |
| `UI-40` | **清單改名彈窗** | `ChecklistActionModals.kt` | `RenameChecklistModalContent` (`ChecklistModalContent.RenameChecklist`) | — | 點擊**資訊卡編輯鈕**開啟的清單改名對話框 |
| `UI-41` | **清單刪除彈窗** | `ChecklistActionModals.kt` | `DeleteChecklistConfirmContent` (`ChecklistModalContent.DeleteChecklistConfirm`) | — | 點擊**資訊卡刪除鈕**開啟、顯示項目數量的刪除二次確認對話框 |
| `UI-42` | **提醒排程彈窗** | `ReminderModalContent.kt` / `ReminderConfigContent.kt` / `ReminderReliabilityComponents.kt` | `ConfigureReminderModalContent` / `ReminderConfigBody` / `ReminderReliabilityInlineBanner` | `reminder_reliability_inline_banner` / `reminder_reliability_banner_action` | 清單級或單品級「清點提醒 / 自動復原」雙分頁排程設定視窗；當系統通知、精準鬧鐘或電池優化權限異常時，頂部自動顯示行內可靠度警示條與一鍵跳轉系統設定按鈕 |
| `UI-43` | **3D 時間滾輪** | `ReminderConfigContent.kt` | `TactileDrumWheel` / `SmartFourSlotTimeInput` | — | **提醒排程彈窗**內時／分 3D 圓柱滾輪（支援點擊切換 4 格直輸與 `950 dp/s` 5 倍速快滑，每格附帶刻度觸覺與極輕微低頻滴答聲） |
| `UI-44` | **時間快捷與週期列** | `ReminderConfigContent.kt` / `CapsuleDatePickerOverlay.kt` | `QuickTimeCapsuleChip` / `LiquidTabBar` / `StaggeredWeekdayCircle` / `CapsuleDatePickerOverlay` | `reminder_date_picker_overlay` / `auto_restore_quick_00` / `auto_restore_quick_06` / `auto_restore_quick_12` / `auto_restore_quick_18` | 清點提醒分頁提供 `+15分 / +1時 / +4時 / 現在` 相對加時間晶片；**自動復原分頁改為 `00:00 / 06:00 / 12:00 / 18:00` 四個定點快捷時間晶片**（等寬數字並高亮當前對應時間）；下方為 4 格**彈窗液態分頁列**（`平日 / 假日 / 每天 / 日期`；點擊「日期」開啟局部模態膠囊日曆彈窗 `[HOOK-05]`）與週一～週日循環按鈕群 |
| `UI-45` | **項目標籤彈窗** | `TagModalsContent.kt` | `ItemTagPickerModalContent` (`ChecklistModalContent.ItemTagPicker`) | — | 短按**項目狀態窗・標籤面**開啟的合併標籤選取彈窗（最多選 2 個，以實心／空心圖示區分全域／清單） |
| `UI-46` | **標籤篩選彈窗** | `TagModalsContent.kt` | `SelectFilterTagModalContent` (`ChecklistModalContent.SelectFilterTag`) | — | 長按**資訊卡篩選鈕**開啟的單一標籤篩選彈窗（含「全部項目」清除選項） |
| `UI-47` | **獨立封存彈窗（已退役）** | — | *(已於 `v0.23.3` 移除)* | — | 舊版獨立彈窗封存檢視器（已由 `UI-22` **設定面板封存區**完整取代並移除死碼） |
| `UI-47b` | **項目遷移彈窗** | `ChecklistActionModals.kt` | `MigrateItemModalContent` (`ChecklistModalContent.MigrateItem`) | — | 點擊**項目編輯工具列**遷移鈕開啟的跨清單搬移彈窗（自動剔除不相容清單標籤、保留提醒排程並支援復原） |
| `UI-47c` | **全域設定面板** | `GlobalSettingsModal.kt` / `ReminderReliabilityComponents.kt` / `OfflineSpeechSettingsCard.kt` / `LiquidFixedTagIconRow.kt` | `GlobalSettingsModalOverlay` / `HapticSettingsCard` / `SoundSettingsCard` / `NotificationReliabilitySettingsCard` / `OfflineSpeechSettingsCard` / `GlobalTagsSettingsCard` / `AppBackupSettingsCard` | `global_settings_modal_overlay` / `global_settings_modal_sheet` / `global_settings_haptics_card` / `global_settings_sounds_card` / `global_settings_reliability_card` (`_notif_row` / `_exact_alarm_row` / `_battery_row` / `_xiaomi_hint`) / `global_settings_offline_speech_card` (`_mode_bar` / `_engine_auto` / `_diagnostics_panel` / `_reprobe_button` / `_last_error_banner`) / `global_settings_save_tag_button` | 點擊**頂欄設定鈕**自按鈕座標錨點縮放展開、頂部保留 `62.dp` 間距以露出**頂欄設定鈕**之單頁設定面板（嚴守 `[INV-04]`，各卡片無右上角副標小字）；內含 7 張卡片：APP 語言切換、**觸覺回饋**（統一單一最佳標準波形組，總開關＋3 分組開關即時試震）、**操作音效**（溫潤清脆純離線 `SoundPool` 音效，完全跟隨系統音量並自動靜音，總開關＋3 分組開關即時試聽，預留 `[HOOK-06]`）、**通知與精準鬧鐘可靠度健檢卡**（含 Xiaomi/HyperOS 提示）、**離線語音輸入**（原地／系統彈窗切換、引擎清單、Android 13+ 離線語系檢測、系統委派模型下載與錯誤碼診斷）、**全域實心標籤管理**（支援點擊晶片原地再編輯）與全量 JSON 備份／還原（涵蓋自訂色彩、觸覺與操作音效，向下相容舊版備份） |
| `UI-47d` | **自訂應用程式色彩彈窗** | `ThemeColorPickerModal.kt` / `ThemeColorDerivation.kt` | `CustomizeThemeColorsModalBody` (`ChecklistModalContent.CustomizeThemeColors`) / `MiniAppColorPreviewWindow` / `HsvSaturationValuePad` / `HueSpectrumSlider` / `HexColorInputRow` | `color_picker_live_preview` / `color_picker_preview_mode_toggle` / `color_picker_reset_button` / `color_picker_dynamic_notice` / `color_picker_role_tabs` / `color_picker_presets_row` (`_preset_<idx>`) / `color_picker_sv_pad` / `color_picker_hue_slider` / `color_picker_apply_button` | 長按**資訊卡編輯鈕（`UI-17`）**開啟之雙角色應用程式配色自訂視窗；內含迷你主畫面即時預覽窗（支援切換亮／暗預覽）、動態取色自動停用提示、主強調色（Primary）／待備色（Tertiary）角色切換、8 組預設色票、二維飽和明度方塊、具刻度觸覺與輕滴答之色相滑桿與 6 碼 Hex 輸入／貼上；套用後自動以 `ThemeColorDerivation` 推導 WCAG ≥ 4.2 亮暗色盤、關閉動態取色、同步桌面小工具並納入全量 JSON 備份 |

---

## 7. 桌面小工具與獨立透明通知浮層（`UI-48` ～ `UI-50`）

| 編號 | 正式名稱 | 所在原始檔 | 類別 / Composable / XML 資源 | `testTag` / 尺寸規格 | 畫面位置與功能簡述 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `UI-48` | **網格桌面小工具** | `TotalCheckWidgetReceiver.kt` / `DirectWidgetRenderer.kt` / `WidgetThemePalette.kt` | `TotalCheckWidgetReceiver` / `widget_info_checklist_grid.xml` | `2x2` 以上 (`>=140×110dp`) | 自適應 1/2/3 欄原生 `<ListView>` 桌面清點小工具（同步 `ChecklistDisplayConfig` 文案與 **`UI-47d` 自訂雙角色色盤**、單欄專屬項目狀態短標；自動復原項目呈現 `primary` 主色細邊框＋未勾選主色圓點；右側固定微符號區顯示提醒鈴鐺與實心全域／空心清單標籤圖示，長名稱自動省略不遮蔽；具 `260ms` 水波紋延遲、篩選、兩段式重置、異動紀錄寫入與 `+ 新增` 自動聚焦） |
| `UI-49` | **計數條桌面小工具** | `TotalCheckCounterWidgetReceiver.kt` / `DirectWidgetRenderer.kt` / `WidgetThemePalette.kt` | `TotalCheckCounterWidgetReceiver` / `widget_info_counter_bar.xml` | `2x1` ～ `4x1` (`>=140×40dp`) | 單列高密度計數與進度條小工具（雙槽位 `<ViewFlipper>` 切換清單，同步套用該清單自訂全完成／尚缺前綴文案與 **`UI-47d` 自訂雙角色色盤**；`3x1+` 寬度 `>=220dp` 自動展開兩段式重置鈕） |
| `UI-50` | **通知延後刻度浮層** | `SnoozeOverlayActivity.kt` / `themes.xml` | `SnoozeOverlayActivity` / `SnoozeOverlayContent` / `Theme.TotalCheck.TranslucentOverlay` | `snooze_overlay_scrim` / `snooze_overlay_card` / `snooze_slider_track` | 由通知欄「調時間 / Snooze…」透過 `PendingIntent.getActivity` 直接啟動之獨立透明浮層 Activity（隔離任務棧、不拉起 `MainActivity`、不留存多工紀錄，同步 App 主題／語言／觸覺／音效）；底部浮出 `24.dp` 膠囊卡提供 8 段非線性等距刻度（`5, 10, 15, 20, 30, 40, 50, 60` 分，預設 `15` 分不自動觸發）零重組滑桿與即時目標時間讀數（`+XX 分鐘 → HH:mm`），跨刻度觸發震動與輕滴答、放手即吸附排程並清除原通知；垂直拉離軌道 `>64.dp` 放開、點擊遮罩或按返回鍵均安全取消並保留原通知 |
