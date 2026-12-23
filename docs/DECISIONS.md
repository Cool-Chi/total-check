<!-- tpl: DECISIONS v1.1 | snapshot: tpl-2026.12.4 -->
# TotalCheck 決策索引 (DECISIONS.md)

> 冷啟動只讀本檔. 任務觸及某 ADR 所涵蓋之區域時, 才讀 docs/decisions/ADR-NNN.md 全文 (檔名見索引「全文位置」). 新增 ADR 須同次提交寫入索引列與葉節點; 葉節點含檔頭表 (ID, 標題, 狀態, 日期, 取代關係) 與四節 (決策內容, 為何如此設計 (Why), 嚴禁改回事項, 對應程式碼位置). 索引結論為摘要, 與全文衝突時以全文為準.

## 1. 核心約束

- 行內編輯僅以 imeAnimationTarget 單次鎖定置中; 一般結束禁呼 beginExitAnchorLock; 改名或開設定禁收合資訊卡 (ADR-005)
- 全域設定面板須保留頂部 62.dp 留白免覆蓋頂部標題列; 全域與資訊卡設定卡片標題右上角嚴禁加回副標小字 (ADR-008)
- .slideOutCancelClickable 嚴禁置於 .clip/.drawBehind/.background 之後; 存自訂色須關動態取色並刷小工具 (ADR-009)
- 項目提醒時間 (UI-27) 嚴禁恢復獨立點擊; AUTO_RESTORE 屬靜默復原, 禁發提醒通知, 點亮小工具鈴鐺或疊加徽章 (ADR-011)
- 延後浮層 (UI-50) 嚴禁用 Broadcast 轉發啟 Activity, 禁拉起主畫面或留多工, 僅排程成功才清原通知 (ADR-013)
- 即時動態嚴禁繞過三層策略降級鏈與 runCatching 強呼單一通道; 嚴禁將 PoC 頻道混用於正式排程 (ADR-016)
- 雙軌通知頻道與 ID 嚴禁合併; 僅 0x25 允 FLAG_MUTABLE (須顯式 Receiver/URI 與 finally 重發防轉圈); 本機鍵禁跨機覆寫 (ADR-017)

## 2. ADR 索引

| ID | 標題 | 一句話結論 | 全文位置 |
| :--- | :--- | :--- | :--- |
| **ADR-001** | 主列表原位勾選排序 | 勾選項目必須原位保留不沉底不跳動, 嚴禁依 isChecked 排序, 查詢一律固定 ORDER BY sortOrder ASC, id DESC | ADR-001.md |
| **ADR-002** | 桌面小工具原生引擎 | 小工具一律以原生 RemoteViews 直出, 嚴禁引入 Glance; setColorStateList 僅限 API 31+ 官方閘控, 禁用反射 | ADR-002.md |
| **ADR-003** | 單模組與套件分層隔離 | 必須維持單一 :app 模組並以 Package 隔離, 嚴禁拆多模組, 嚴禁 data/ 反向依賴 ui/ 或 Compose | ADR-003.md |
| **ADR-004** | 純離線權限與語音備份 | 嚴禁宣告 INTERNET 權限或網路套件; 離線語音偏好 (voice_input_mode/preferred_service) 嚴禁寫入備份覆蓋他機 | ADR-004.md |
| **ADR-005** | 行內編輯置中與收合凍結 | 編輯期間嚴禁隨鍵盤動畫重算置中致上下跳動; 一般結束禁呼 beginExitAnchorLock; 改名或開設定不得收合資訊卡 | ADR-005.md |
| **ADR-006** | 資訊卡展開推移列表動效 | 資訊卡設定展開必須以 Layout Placement 零重組下推列表, 嚴禁改用 Spacer/padding 動畫或底部彈窗遮擋 | ADR-006.md |
| **ADR-007** | 資訊卡設定輪播幾何解耦 | 設定輪播嚴禁上移重疊頂部關閉鈕與指示條; HorizontalPager 滑動每幀嚴禁回寫業務狀態, 必須走 settledPage | ADR-007.md |
| **ADR-008** | 全域設定頂部留白與卡片 | 全域設定面板必須留頂部 62.dp 嚴禁覆蓋頂部標題列; 全域與資訊卡設定卡片右上角嚴禁加回副標小字 | ADR-008.md |
| **ADR-009** | 按鈕按壓順序與自訂色彩 | .slideOutCancelClickable 嚴禁置於 clip/drawBehind/background 後防縮放露底; 存自訂色必須關動態取色並刷小工具 | ADR-009.md |
| **ADR-010** | 雙層標籤作用域與改名同步 | 嚴禁混用全域實心與清單空心標籤圖示或取消 #list: 前綴; 原地改名標籤必須同步全部既有項目與小工具 | ADR-010.md |
| **ADR-011** | 提醒排版與自動復原分離 | 項目提醒時間 (UI-27) 嚴禁恢復點擊防誤觸; AUTO_RESTORE 屬靜默復原, 嚴禁發通知, 亮小工具鈴鐺或疊徽章 | ADR-011.md |
| **ADR-012** | 精準鬧鐘喚醒鎖與補發 | KIND_REMINDER 必須採 setAlarmClock 防休眠漏響並留 12 小時補發; 嚴禁移除 Receiver 之 goAsync 與 10 秒喚醒鎖 | ADR-012.md |
| **ADR-013** | 延後提醒浮層與安全取消 | 延後浮層 (UI-50) 嚴禁 Broadcast 轉發啟頁, 拉起主畫面或留多工; 必須排程成功才清原通知, 取消不得誤刪 | ADR-013.md |
| **ADR-014** | 觸覺波形與操作音效解耦 | 嚴禁恢復三檔震動強度或將音效綁死於觸覺與加音量滑桿; 音效必須隨系統音量並相容忽略舊備份 haptics.intensity | ADR-014.md |
| **ADR-015** | 三語系同步與台灣繁中標準 | 嚴禁於 UI 硬編碼字串, 引入簡體或大陸用語; 修改 strings.xml 必須三語系鍵集合 100% 同步零差集 | ADR-015.md |
| **ADR-016** | 超級島與即時動態降級鏈 | 即時動態嚴禁宣告 INTERNET 或繞過三層降級鏈與 runCatching 強呼單一通道防閃退; 嚴禁將 PoC 頻道混入正式排程 | ADR-016.md |
| **ADR-017** | 雙軌通知隔離與防轉圈安全 | 雙軌通知頻道與 ID 嚴禁合併; 僅 0x25 允 FLAG_MUTABLE 且須顯式 Receiver 與 finally 重發防轉圈; 本機鍵禁跨機備份覆寫 | ADR-017.md |
| **ADR-018** | SAF 匯入上限與協程取消安全 | SAF 匯入一律經 DocumentUriReader 施 2 MB 雙上限防 OOM; 協程容錯必須用 runSuspendCatching, 嚴禁吞 CancellationException | ADR-018.md |
| **ADR-019** | 零重組動效, 等寬數字與無障礙 | 高頻動效一律下沉繪製或排版層禁每幀重組並須尊 LocalReducedMotion; 時間計數必須啟用 tnum; 互動目標須維持 48.dp, 補齊語意與非手勢替代路徑 | ADR-019.md |
