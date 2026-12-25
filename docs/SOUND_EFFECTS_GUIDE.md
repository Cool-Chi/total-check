# TotalCheck: 操作音效系統與替換指南 (`docs/SOUND_EFFECTS_GUIDE.md`)

本文件說明 TotalCheck 純離線操作音效系統的架構、語意對照表，以及日後替換自訂音效檔（`res/raw`）或微調音量、音高與合成配方的方法。

---

## 1. 架構總覽

- **集中式規格目錄**：`app/src/main/kotlin/com/example/totalcheck/ui/main/tactile/SoundEffectCatalog.kt`
  - 定義 `SoundEffectGroup`（3 分組）、`SoundEffectId`（16 種操作語意）、`SoundEffectSpec`（含 `rawResId`、`defaultVolume`、`defaultRate`、`cooldownMs`、`priority` 與內建溫潤清脆 `SynthRecipe`）。
- **低延遲播放引擎**：`app/src/main/kotlin/com/example/totalcheck/ui/main/tactile/TactileSounds.kt`
  - 使用 `SoundPool`（`maxStreams = 6`、`AudioAttributes.USAGE_ASSISTANCE_SONIFICATION` / `CONTENT_TYPE_SONIFICATION`）。
  - 透過 `ProvideTactileSounds` 掛載於 `MainActivity` 與透明延後浮層 `SnoozeOverlayActivity`（`UI-50`）根層，並於 `ProvideTactileHaptics` 橋接至 `TactileHaptics`。
  - **開關完全解耦**：音效與觸覺回饋各有獨立偏好（`SoundSettings` 與 `HapticSettings`）；關閉觸覺震動不會靜音音效，關閉音效亦不影響震動。
  - **系統靜音／震動自動靜音**：播放前即時檢查 `AudioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL`，處於靜音或震動模式時自動不發聲。
  - **完全跟隨系統音量**：不提供 App 內音量檔位，音量完全依系統設定縮放。
  - **防抖節流與不氾濫原則**：連續清單捲動（`performListScrollDetent`）、邊界撞擊（`performListBoundaryThud`）與長按蓄力 8 階脈衝（`performHoldChargePulse`）刻意不播放音效；拖曳換位、3D 時間滾輪與通知延後浮層刻度僅發極輕微低頻滴答並具毫秒級節流冷卻。

---

## 2. 16 種語意音效對照表

| `SoundEffectId` | 所屬分組 | 預設相對音量 | 節流冷卻 | 觸發互動情境 |
| :--- | :--- | :---: | :---: | :--- |
| `UI_CLICK` | `UI_CLICKS` | `0.42` | `18 ms` | 一般按鈕、圖示鈕、輸入框短按聚焦 |
| `TAB_SWITCH` | `UI_CLICKS` / `LIST_AND_DRAG` | `0.40` | `30 ms` | 清單頁籤點擊、分頁列切換、清單水平滑頁 |
| `UI_TOGGLE` | `UI_CLICKS` | `0.46` | `25 ms` | 項目勾選、開關切換、儲存確認、復原操作、**通知延後刻度浮層（`UI-50`）**放手確認排程 |
| `MODAL_OPEN` | `UI_CLICKS` | `0.34` | `60 ms` | **全域設定面板**與各局部彈窗（**彈窗遮罩宿主**）開啟 |
| `MODAL_CLOSE` | `UI_CLICKS` | `0.30` | `60 ms` | **全域設定面板**與各局部彈窗關閉（確認新增／刪除後 180ms 內自動避讓） |
| `DESTRUCTIVE_CONFIRM` | `UI_CLICKS` | `0.48` | `60 ms` | 刪除確認、覆蓋備份二次武裝等警示操作 |
| `ERROR_ALERT` | `UI_CLICKS` | `0.48` | `100 ms` | 驗證失敗、剪貼簿空白、權限遭拒或語音辨識錯誤 |
| `VOICE_START` | `UI_CLICKS` | `0.46` | `80 ms` | **底部快速輸入列**開始離線語音收音或開啟系統語音彈窗 |
| `VOICE_STOP` | `UI_CLICKS` | `0.42` | `80 ms` | 停止或取消離線語音收音 |
| `ITEM_ADD` | `LIST_AND_DRAG` | `0.48` | `35 ms` | **底部快速輸入列**送出新項目、新增或匯入清單確認 |
| `ALL_COMPLETED` | `LIST_AND_DRAG` | `0.56` | `260 ms` | 清單全部項目完成時播放溫潤大調和弦琶音 |
| `DRAG_PICKUP` | `LIST_AND_DRAG` | `0.38` | `40 ms` | 長按抓起項目卡片或清單頁籤準備拖曳 |
| `DRAG_SWAP_TICK` | `LIST_AND_DRAG` | `0.22` | `45 ms` | 拖曳排序換位時的極輕微低頻木質滴答 |
| `DRAG_DROP` | `LIST_AND_DRAG` | `0.40` | `40 ms` | 放開拖曳落位完成 |
| `HOLD_CHARGE_COMPLETE` | `HOLD_AND_WHEEL` | `0.46` | `80 ms` | 長按資訊卡蓄力展開、長按刪除環達標、長按轉按住收音 |
| `WHEEL_TICK` | `HOLD_AND_WHEEL` | `0.18` | `36 ms` | **3D 時間滾輪**每格刻度、自訂色彩色相滑桿刻度、**通知延後刻度浮層（`UI-50`）**8 段刻度滑動與取消安全閥邊界回饋 |

---

## 3. 日後如何替換為自訂音效檔（`res/raw`）

本系統預留了零侵入式替換接口（`[HOOK-06]`），無須修改任何 UI 元件或播放邏輯：

1. 準備短音效檔（建議格式：**OGG Vorbis** 或 **16-bit PCM WAV**、單聲道 `44.1 kHz`、長度 `< 0.4 秒`，避免 `SoundPool` 緩衝上限）。
2. 將檔案放入 `app/src/main/res/raw/`，檔名全小寫加底線，例如：
   - `app/src/main/res/raw/sfx_ui_click.ogg`
   - `app/src/main/res/raw/sfx_all_completed.wav`
3. 開啟 `app/src/main/kotlin/com/example/totalcheck/ui/main/tactile/SoundEffectCatalog.kt`，在 `SoundEffectCatalog.specs` 找到對應的 `SoundEffectId`，將 `rawResId = null` 改為資源 ID（並匯入 `com.example.totalcheck.R`）：
   ```kotlin
   SoundEffectId.UI_CLICK to SoundEffectSpec(
       id = SoundEffectId.UI_CLICK,
       group = SoundEffectGroup.UI_CLICKS,
       rawResId = R.raw.sfx_ui_click,
       defaultVolume = 0.45f,
       defaultRate = 1.0f,
       cooldownMs = 18L,
       priority = 1,
       synthRecipe = ...
   )
   ```
4. 當 `rawResId != null` 時，`TactileSounds` 啟動預載會直接透過 `soundPool.load(context, rawResId, priority)` 載入該資源，自動跳過程式合成。

---

## 4. 如何微調音量、音高或合成音色

- **微調單一音效相對音量**：修改 `SoundEffectSpec.defaultVolume`（範圍 `0.02f..1.0f`）。
- **微調單一音效音高／播放速度**：修改 `SoundEffectSpec.defaultRate`（範圍 `0.5f..2.0f`，例如 `1.08f` 略微清亮、`0.92f` 略微低沉）。
- **調整高頻防抖間隔**：修改 `SoundEffectSpec.cooldownMs`（例如調整 `WHEEL_TICK` 或 `DRAG_SWAP_TICK` 節流毫秒數）。
- **調整內建溫潤清脆合成器配方**：修改對應的 `SynthRecipe`（`startFreqHz`、`endFreqHz`、`durationMs`、`harmonic2`、`decayRate`）。快取 WAV 檔名內含 `cacheSignature()` 雜湊值，修改配方後下次啟動即自動生成新檔，無須手動清快取。
