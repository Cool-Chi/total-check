#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TotalCheck — Microsoft Edge CDP 橋接與 Google AI Studio 極簡代操腳本 (aistudio_bridge.py)

用途：
  透過 Playwright `connect_over_cdp("http://127.0.0.1:9222")` 接管本機已開啟之 Microsoft Edge，
  在不擷取螢幕截圖、不傾印完整 DOM 樹的前提下，以極低 Token 消耗完成：
    1. `--inspect`：列印當前 AI Studio 頁面上所有可見之 `textarea`、`[contenteditable="true"]` 與 `button`。
    2. `--prompt-file <path>`：讀取本地 Prompt 檔案注入對話框送出、輪詢等待生成完畢並印出最後回覆摘要、
       嘗試觸發 GitHub Sync / Push（若無法定位或需互動確認則切換為 `input(...)` 人工介入通道）。
"""

import argparse
import os
import sys
import time
from pathlib import Path
from typing import Optional

from playwright.sync_api import Browser, Page, sync_playwright

# 強制標準輸出使用 UTF-8，避免 Windows PowerShell 印出繁體中文或特殊符號時發生 cp950 編碼錯誤
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")

# ============================================================================
# 頂部常數區：AI Studio DOM Selectors（可依 `--inspect` 實際輸出校準）
# ============================================================================
CDP_DEFAULT_ENDPOINT = "http://127.0.0.1:9222"
TARGET_URL_SUBSTRING = "aistudio.google.com"

# 1. 對話輸入框候選 Selectors（已依 AI Studio Apps Assistant 實測校準，排除 Monaco Editor `.inputarea`）
PROMPT_INPUT_SELECTORS = [
    "textarea[placeholder*='Make changes' i]",
    "textarea[placeholder*='ask for anything' i]",
    "textarea.cdk-textarea-autosize:not(.inputarea)",
    "textarea[aria-label*='Prompt' i]:not(.inputarea)",
    "textarea[placeholder*='Ask' i]:not(.inputarea)",
    "textarea[placeholder*='Type' i]:not(.inputarea)",
    "textarea:not(.inputarea)",
    "[contenteditable='true'][role='textbox']",
]

# 2. 送出按鈕候選 Selectors（已依實測 `button.send-button[aria-label='Send']` 校準）
SEND_BUTTON_SELECTORS = [
    "button.send-button[aria-label='Send']",
    "button.send-button",
    "button[aria-label='Send']",
    "button[aria-label*='Run' i]",
    "button[aria-label*='Submit' i]",
    "ms-run-button button",
]

# 3. 停止生成／生成中狀態候選 Selectors
STOP_GENERATION_SELECTORS = [
    "button[aria-label*='Stop' i]",
    "button.stop-button",
    "button.send-button[aria-label*='Stop' i]",
    "button.send-button:has-text('stop')",
    "button[aria-label*='Cancel' i]",
    "ms-run-button button.stop",
]

# 4. 模型回覆訊息區塊候選 Selectors（用於擷取最後一段回覆摘要）
RESPONSE_TURN_SELECTORS = [
    "ms-chat-turn",
    "[data-turn-role='model']",
    ".model-prompt-container",
    ".chat-turn-container",
    "ms-cmark-node",
    "article",
]

# 5. GitHub Sync / Push 相關按鈕候選 Selectors（已依實測 `button.github-sync-button` 校準）
GITHUB_SYNC_BUTTON_SELECTORS = [
    "button.github-sync-button",
    "button[aria-label*='GitHub' i]",
    "button[aria-label*='Sync' i]",
    "button[aria-label*='Push' i]",
    "button[aria-label*='Commit' i]",
    "button:has-text('Push')",
    "button:has-text('Sync')",
    "button:has-text('Commit')",
]

# 生成穩定判定參數
POLL_INTERVAL_SEC = 1.0
STABLE_WINDOW_SEC = 7.0
GENERATION_START_TIMEOUT_SEC = 30.0
MAX_WAIT_GENERATION_SEC = 600.0
EXIT_CODE_MANUAL_PUSH_REQUIRED = 10


def find_aistudio_page(browser: Browser) -> Optional[Page]:
    """於已連線之 CDP Browser 中尋找 URL 包含 `aistudio.google.com` 的分頁。"""
    for context in browser.contexts:
        for page in context.pages:
            if TARGET_URL_SUBSTRING in (page.url or ""):
                return page
    return None


def inspect_page(page: Page) -> None:
    """列印目前 AI Studio 頁面中所有可見之 textarea、[contenteditable="true"] 與 button。"""
    print(f"[CDP] 已連線分頁: {page.title()} | URL: {page.url}")
    print("=" * 78)

    items = page.evaluate(
        """() => {
            const isVisible = (el) => {
                if (!el) return false;
                const style = window.getComputedStyle(el);
                if (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) === 0) {
                    return false;
                }
                const rect = el.getBoundingClientRect();
                return rect.width > 0 && rect.height > 0;
            };
            const clean = (s, maxLen = 90) =>
                (s || '').replace(/\\s+/g, ' ').trim().slice(0, maxLen);

            const results = [];
            const nodes = document.querySelectorAll('textarea, [contenteditable="true"], button');
            nodes.forEach((el, idx) => {
                if (!isVisible(el)) return;
                const rect = el.getBoundingClientRect();
                results.push({
                    index: idx,
                    tag: el.tagName.toLowerCase(),
                    role: el.getAttribute('role') || '',
                    ariaLabel: clean(el.getAttribute('aria-label')),
                    placeholder: clean(el.getAttribute('placeholder')),
                    title: clean(el.getAttribute('title')),
                    type: el.getAttribute('type') || '',
                    disabled: !!el.disabled || el.getAttribute('aria-disabled') === 'true',
                    className: clean(typeof el.className === 'string' ? el.className : '', 70),
                    text: clean(el.innerText || el.value || '', 90),
                    rect: `${Math.round(rect.left)},${Math.round(rect.top)} (${Math.round(rect.width)}x${Math.round(rect.height)})`
                });
            });
            return results;
        }"""
    )

    inputs = [i for i in items if i["tag"] != "button"]
    buttons = [i for i in items if i["tag"] == "button"]

    print(f"[輸入框元件 (textarea / contenteditable)] 共 {len(inputs)} 個可見元素：")
    for item in inputs:
        print(
            f"  - <{item['tag']}> rect={item['rect']} "
            f"role={item['role']!r} aria-label={item['ariaLabel']!r} "
            f"placeholder={item['placeholder']!r} class={item['className']!r} "
            f"text={item['text']!r}"
        )

    print("-" * 78)
    print(f"[按鈕元件 (button)] 共 {len(buttons)} 個可見元素：")
    for item in buttons:
        print(
            f"  - <button> rect={item['rect']} disabled={item['disabled']} "
            f"role={item['role']!r} aria-label={item['ariaLabel']!r} "
            f"title={item['title']!r} text={item['text']!r} class={item['className']!r}"
        )
    print("-" * 78)
    _, hit_input = locate_first_visible(page, PROMPT_INPUT_SELECTORS)
    _, hit_send = locate_first_visible(page, SEND_BUTTON_SELECTORS)
    _, hit_sync = locate_first_visible(page, GITHUB_SYNC_BUTTON_SELECTORS)
    print("[Selector 校準匹配驗證]")
    print(f"  - PROMPT_INPUT_SELECTORS 命中 : {hit_input!r}")
    print(f"  - SEND_BUTTON_SELECTORS  命中 : {hit_send!r}")
    print(f"  - GITHUB_SYNC_SELECTORS  命中 : {hit_sync!r}")
    print("=" * 78)


def locate_first_visible(page: Page, selectors: list[str]):
    """依序嘗試候選 Selector，回傳第一個可見之 Locator 與命中的 Selector 字串。"""
    for sel in selectors:
        try:
            loc = page.locator(sel)
            count = loc.count()
            for idx in range(count):
                candidate = loc.nth(idx)
                if candidate.is_visible():
                    return candidate, sel
        except Exception:
            continue
    return None, None


def is_stop_button_visible(page: Page) -> bool:
    """檢查畫面上是否存在可見的停止生成按鈕。"""
    loc, _ = locate_first_visible(page, STOP_GENERATION_SELECTORS)
    return loc is not None


def extract_latest_response_snapshot(page: Page) -> str:
    """擷取頁面上最後一段對話／模型回覆純文字（供穩定度比對與最終摘要輸出）。"""
    for sel in RESPONSE_TURN_SELECTORS:
        try:
            loc = page.locator(sel)
            count = loc.count()
            if count > 0:
                last_text = (loc.nth(count - 1).inner_text() or "").strip()
                if last_text:
                    return last_text
        except Exception:
            continue
    try:
        body_text = (page.locator("body").inner_text() or "").strip()
        return body_text[-2000:] if len(body_text) > 2000 else body_text
    except Exception:
        return ""


def send_prompt_and_wait(page: Page, prompt_text: str) -> None:
    """注入 Prompt 並送出，先確認生成啟動（消除送出首幀競態），再輪詢直到停止按鈕消失且畫面內容連續 7 秒無變化。"""
    pre_send_snapshot = extract_latest_response_snapshot(page)

    input_loc, matched_input_sel = locate_first_visible(page, PROMPT_INPUT_SELECTORS)
    if input_loc is None:
        raise RuntimeError(
            "無法定位 AI Studio 對話輸入框，請先執行 `--inspect` 檢查當前頁面 Selector。"
        )

    print(f"[Bridge] 命中對話輸入框 Selector: {matched_input_sel}")
    input_loc.click()
    try:
        input_loc.fill(prompt_text)
    except Exception:
        # 若為 contenteditable 區塊不支援 fill，退回全選＋insert_text
        page.keyboard.press("Control+A")
        page.keyboard.insert_text(prompt_text)

    time.sleep(0.3)

    send_loc, matched_send_sel = locate_first_visible(page, SEND_BUTTON_SELECTORS)
    if send_loc is not None and send_loc.is_enabled():
        print(f"[Bridge] 點擊送出按鈕 Selector: {matched_send_sel}")
        send_loc.click()
    else:
        print("[Bridge] 未找到可用之專屬送出按鈕，使用快捷鍵 Control+Enter 送出...")
        input_loc.press("Control+Enter")
        time.sleep(0.4)
        # 若輸入框文字仍在，嘗試單純 Enter
        try:
            remaining = (input_loc.input_value() or "").strip()
            if remaining:
                input_loc.press("Enter")
        except Exception:
            pass

    print("[Bridge] Prompt 已送出，等待生成啟動並輪詢生成狀態...")
    start_ts = time.time()
    generation_started = False
    last_snapshot = pre_send_snapshot
    stable_since = time.time()

    while True:
        elapsed = time.time() - start_ts
        if elapsed > MAX_WAIT_GENERATION_SEC:
            print("[Bridge] 警告：等待生成逾時 (超過 600 秒)，停止輪詢。")
            break

        stop_visible = is_stop_button_visible(page)
        current_snapshot = extract_latest_response_snapshot(page)

        if not generation_started:
            if stop_visible or current_snapshot != pre_send_snapshot:
                generation_started = True
                last_snapshot = current_snapshot
                stable_since = time.time()
                print(f"[Bridge] 已偵測到生成啟動（{elapsed:.1f}s），進入完成穩定度監測...")
            elif elapsed > GENERATION_START_TIMEOUT_SEC:
                print(
                    f"[Bridge] 警告：送出後超過 {GENERATION_START_TIMEOUT_SEC:.0f} 秒仍未偵測到停止按鈕或畫面變化，停止輪詢。"
                )
                break
        else:
            if stop_visible or current_snapshot != last_snapshot:
                last_snapshot = current_snapshot
                stable_since = time.time()
            elif (time.time() - stable_since) >= STABLE_WINDOW_SEC:
                print(
                    f"[Bridge] 生成完畢（耗時 {elapsed:.1f}s，停止鈕已消失且連續 {STABLE_WINDOW_SEC:.0f}s 無變化）。"
                )
                break

        time.sleep(POLL_INTERVAL_SEC)

    print("\n" + "=" * 78)
    print("[AI Studio 最後回覆純文字摘要]")
    print("-" * 78)
    summary = last_snapshot.strip()
    if len(summary) > 1200:
        print(summary[:600] + "\n...\n" + summary[-600:])
    else:
        print(summary or "(無可擷取之文字回覆)")
    print("=" * 78 + "\n")


def wait_for_manual_push_or_exit(no_wait_push: bool) -> int:
    """依據是否為互動式 TTY 與 `--no-wait-push` 決定呼叫 `input(...)` 或直接回傳 Exit Code 10。"""
    if no_wait_push or not sys.stdin.isatty():
        print(
            "[Bridge] 非互動模式（或已指定 --no-wait-push）：請於 Edge 手動完成 GitHub Push 後，再執行 sync_from_aistudio.ps1 同步（Exit Code: 10）。"
        )
        return EXIT_CODE_MANUAL_PUSH_REQUIRED
    input("請於 Edge 手動完成 Push 後按 Enter 繼續...")
    return 0


def trigger_github_sync_or_manual_fallback(page: Page, no_wait_push: bool = False) -> int:
    """嘗試自動定位並觸發 GitHub Sync / Push；若需人工確認則依終端機模式等待或回傳 Exit Code 10。"""
    sync_loc, matched_sel = locate_first_visible(page, GITHUB_SYNC_BUTTON_SELECTORS)
    if sync_loc is not None and sync_loc.is_enabled():
        print(f"[Bridge] 偵測到 GitHub Sync/Push 按鈕 ({matched_sel})，嘗試點擊觸發...")
        try:
            sync_loc.click(timeout=3000)
            time.sleep(1.5)
            # 檢查是否跳出需要填寫 Commit Message 或二次確認 Push 的彈窗按鈕
            confirm_loc, confirm_sel = locate_first_visible(
                page,
                [
                    "button:has-text('Push')",
                    "button:has-text('Commit')",
                    "button:has-text('Sync')",
                    "button[type='submit']",
                ],
            )
            if confirm_loc is not None and confirm_sel != matched_sel:
                print(f"[Bridge] 偵測到同步確認彈窗或下一步按鈕 ({confirm_sel})。")
            else:
                print("[Bridge] 已觸發同步按鈕。若畫面上仍有 GitHub 驗證或 Commit 視窗，請確認已完成推送。")
            return wait_for_manual_push_or_exit(no_wait_push)
        except Exception as exc:
            print(f"[Bridge] 自動點擊 GitHub 同步按鈕失敗 ({exc})，切換為人工介入模式。")

    print("[Bridge] 未能自動完成 GitHub Push（按鈕未顯示、位於折疊選單或需權限驗證）。")
    return wait_for_manual_push_or_exit(no_wait_push)


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Playwright CDP 接管本機 Edge (9222) 操作 Google AI Studio 工具腳本"
    )
    parser.add_argument(
        "--cdp-url",
        default=CDP_DEFAULT_ENDPOINT,
        help=f"Edge CDP 端點 URL (預設: {CDP_DEFAULT_ENDPOINT})",
    )
    parser.add_argument(
        "--inspect",
        action="store_true",
        help="列印當前 AI Studio 分頁上所有可見之 textarea、[contenteditable] 與 button 屬性",
    )
    parser.add_argument(
        "--prompt-file",
        type=str,
        default=None,
        help="讀取指定路徑之 Prompt 文字檔並送入 AI Studio 執行",
    )
    parser.add_argument(
        "--no-wait-push",
        action="store_true",
        help="點擊同步按鈕後不呼叫 input() 阻塞等待，直接提示並回傳 Exit Code 10（非互動終端機亦自動啟用）",
    )
    args = parser.parse_args()

    if not args.inspect and not args.prompt_file:
        parser.print_help()
        return 1

    with sync_playwright() as p:
        try:
            browser = p.chromium.connect_over_cdp(args.cdp_url)
        except Exception as exc:
            print(
                f"[錯誤] 無法連線至 Edge CDP ({args.cdp_url}): {exc}\n"
                "請確認已使用 `--remote-debugging-port=9222` 啟動 Microsoft Edge。",
                file=sys.stderr,
            )
            return 2

        page = find_aistudio_page(browser)
        if page is None:
            print(
                f"[錯誤] 於已連線之 Edge 實例中找不到 URL 包含 '{TARGET_URL_SUBSTRING}' 的分頁。",
                file=sys.stderr,
            )
            return 3

        if args.inspect:
            inspect_page(page)

        if args.prompt_file:
            prompt_path = Path(args.prompt_file)
            if not prompt_path.is_file():
                print(f"[錯誤] 找不到指定的 Prompt 檔案: {prompt_path}", file=sys.stderr)
                return 4
            prompt_text = prompt_path.read_text(encoding="utf-8").strip()
            if not prompt_text:
                print(f"[錯誤] Prompt 檔案內容為空: {prompt_path}", file=sys.stderr)
                return 5
            send_prompt_and_wait(page, prompt_text)
            return trigger_github_sync_or_manual_fallback(
                page,
                no_wait_push=args.no_wait_push,
            )

    return 0


if __name__ == "__main__":
    sys.exit(main())
