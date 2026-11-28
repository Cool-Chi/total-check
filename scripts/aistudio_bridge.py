#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
TotalCheck — Microsoft Edge CDP 橋接與 Google AI Studio 極簡代操腳本 (aistudio_bridge.py)

用途：
  透過 Playwright `connect_over_cdp("http://127.0.0.1:9222")` 接管本機已開啟之 Microsoft Edge，
  在不擷取螢幕截圖、不傾印完整 DOM 樹的前提下，以極低 Token 消耗完成：
    1. `--inspect`：列印當前 AI Studio 頁面上所有可見之 `textarea`、`[contenteditable="true"]` 與 `button`，並驗證 Selector 校準狀態。
    2. `--mode <plan|default>`：送出 Prompt 前自動檢查並切換 AI Studio 對話模式（具備 `aria-checked` / 文字雙重防反切保護）。
    3. `--prompt-file <path>`：讀取本地 Prompt 檔案注入對話框送出、消除首幀競態並輪詢等待生成完畢。
    4. `--output-file <path>`：將完整未截斷之模型回覆以 UTF-8 寫入指定檔案，終端機僅印出精簡摘要與前後各 200 字預覽。
    5. `--no-sync` / `--sync-only` / `--no-wait-push`：支援純問答不觸發同步、獨立觸發 GitHub Sync，以及非互動終端機零阻塞退出（Exit Code 10）。
"""

import argparse
import os
import subprocess
import sys
import time
from pathlib import Path
from typing import Optional
from urllib.parse import urlparse

from playwright.sync_api import Browser, Page, sync_playwright

# 強制標準輸出使用 UTF-8，避免 Windows PowerShell 印出繁體中文或特殊符號時發生 cp950 編碼錯誤
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8", errors="replace")

# ============================================================================
# 頂部常數區：AI Studio DOM Selectors（已依 AI Studio Apps Assistant 實測校準）
# ============================================================================
CDP_DEFAULT_ENDPOINT = "http://127.0.0.1:9222"
TARGET_URL_SUBSTRING = "aistudio.google.com"
EDGE_EXECUTABLE_CANDIDATES = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
]
EDGE_DEFAULT_USER_DATA_DIR = os.environ.get("AISTUDIO_EDGE_USER_DATA_DIR", r"C:\edge-aistudio")
DEFAULT_AISTUDIO_APP_URL = os.environ.get(
    "AISTUDIO_APP_URL",
    "https://aistudio.google.com/apps/1611a800-a96c-48d5-9953-cb5d51be8dfb?showAssistant=true&showPreview=true",
)

# 1. 對話輸入框候選 Selectors（排除 Monaco Editor `.inputarea`）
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

# 2. 送出按鈕候選 Selectors（實測為 `button.send-button[aria-label='Send']`）
SEND_BUTTON_SELECTORS = [
    "button.send-button[aria-label='Send']",
    "button.send-button",
    "button[aria-label='Send']",
    "button[aria-label*='Run' i]",
    "button[aria-label*='Submit' i]",
    "ms-run-button button",
]

# 3. 停止生成／生成中狀態候選 Selectors（實測生成期間 `New chat` 按鈕為 disabled=True，且 `send-button` 不含 `arrow_upward_alt`）
STOP_GENERATION_SELECTORS = [
    "button[aria-label='New chat'][disabled]",
    "button.send-button:not(.disabled):not(:has-text('arrow_upward_alt'))",
    "button[aria-label*='Stop' i]",
    "button.stop-button",
    "button[aria-label*='Cancel' i]",
    "ms-run-button button.stop",
]

# 4. 模型回覆訊息區塊候選 Selectors（避免使用 `ms-cmark-node` 導致僅抓到單一 code 標籤）
RESPONSE_TURN_SELECTORS = [
    ".ms-plan-comment-host",
    ".turn-container",
    "ms-autoscroll-container",
    "[data-turn-role='model']",
    ".model-prompt-container",
    ".chat-turn-container",
    "article",
]

# 5. GitHub Sync / Push 相關按鈕與面板內確認元件 Selectors（實測為 `button.github-sync-button` 與 `ms-github-sync-panel`）
GITHUB_SYNC_BUTTON_SELECTORS = [
    "button.github-sync-button",
    "button[aria-label*='GitHub' i]",
    "button[aria-label*='Sync' i]",
    "button[aria-label*='Push' i]",
    "button[aria-label*='Commit' i]",
]

GITHUB_SYNC_PANEL_SELECTOR = "ms-github-sync-panel"

GITHUB_COMMIT_COLLAPSIBLE_SELECTOR = (
    "ms-github-sync-panel button.collapsible-header:has-text('Commit message')"
)

GITHUB_COMMIT_INPUT_SELECTORS = [
    "ms-github-sync-panel textarea",
    "ms-github-sync-panel input[type='text']",
    "ms-github-sync-panel input:not([type='hidden']):not([type='checkbox'])",
    "textarea[placeholder*='commit' i]",
    "input[placeholder*='commit' i]",
    "textarea[aria-label*='commit' i]",
    "input[aria-label*='commit' i]",
]

GITHUB_CONFIRM_PUSH_SELECTORS = [
    "ms-github-sync-panel button[aria-label='Push changes to GitHub']",
    "ms-github-sync-panel .bottom-actions button.action-button",
    "ms-github-sync-panel button.action-button",
    "ms-github-sync-panel button.ms-button-primary:not(.disconnect-button)",
    "ms-github-sync-panel button:has-text('Push')",
    "ms-github-sync-panel button:has-text('Sync')",
]

GITHUB_CLOSE_PANEL_SELECTORS = [
    "button[aria-label='Close panel']",
    "button[aria-label*='Close panel' i]",
]

DEFAULT_GITHUB_COMMIT_MESSAGE = "chore: sync implementation from AI Studio"

# Plan 卡片審核直接執行按鈕 Selector（當 Plan 卡片顯示時取代底部 textarea）
PLAN_APPROVE_BUTTON_SELECTORS = [
    "button.plan-action-btn.approve-button",
    "button.approve-button:has-text('Proceed')",
]

# 6. Plan / Default 模式切換觸發鈕與選單項目 Selectors（實測為 `button.mode-selector-button` + `button.mode-menu-item[role='menuitemradio']`）
MODE_SELECTOR_TRIGGER_SELECTORS = [
    "button.mode-selector-button",
    "button.mat-mdc-menu-trigger:has-text('Default')",
    "button.mat-mdc-menu-trigger:has-text('Plan')",
]

MODE_MENU_ITEM_SELECTORS = {
    "plan": [
        "button.mode-menu-item[role='menuitemradio']:has-text('Plan mode')",
        "[role='menuitemradio']:has-text('Plan mode')",
        ".mat-mdc-menu-item:has-text('Plan mode')",
        "button.mode-menu-item:has-text('Plan')",
    ],
    "default": [
        "button.mode-menu-item[role='menuitemradio']:has-text('Default mode')",
        "[role='menuitemradio']:has-text('Default mode')",
        ".mat-mdc-menu-item:has-text('Default mode')",
        "button.mode-menu-item:has-text('Default')",
    ],
}

# 生成穩定判定參數
POLL_INTERVAL_SEC = 1.0
STABLE_WINDOW_SEC = 7.0
GENERATION_START_TIMEOUT_SEC = 30.0
MAX_WAIT_GENERATION_SEC = 600.0
EXIT_CODE_MANUAL_PUSH_REQUIRED = 10


def _resolve_cdp_port(cdp_url: str) -> int:
    parsed = urlparse(cdp_url)
    return parsed.port or 9222


def _find_edge_executable() -> Optional[str]:
    for candidate in EDGE_EXECUTABLE_CANDIDATES:
        if Path(candidate).is_file():
            return candidate
    return None


def launch_edge_for_cdp(cdp_url: str, user_data_dir: str, app_url: str) -> None:
    """當 Edge CDP 尚未開啟時，於背景啟動獨立調試設定檔之 Microsoft Edge 並開啟目標 App URL。"""
    edge_exe = _find_edge_executable()
    if edge_exe is None:
        raise FileNotFoundError(
            "找不到 Microsoft Edge 執行檔，請確認已安裝於預設路徑。"
        )
    port = _resolve_cdp_port(cdp_url)
    Path(user_data_dir).mkdir(parents=True, exist_ok=True)
    cmd = [
        edge_exe,
        f"--remote-debugging-port={port}",
        f"--user-data-dir={user_data_dir}",
        app_url,
    ]
    print(f"[Bridge] 未偵測到 Edge CDP (port {port})，正在啟動 Microsoft Edge 並開啟 AI Studio...")
    creationflags = 0
    if sys.platform == "win32":
        creationflags = (
            getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0)
            | getattr(subprocess, "DETACHED_PROCESS", 0)
        )
    subprocess.Popen(
        cmd,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        stdin=subprocess.DEVNULL,
        creationflags=creationflags,
    )


def connect_or_launch_edge(
    playwright,
    cdp_url: str,
    user_data_dir: str,
    app_url: str,
) -> Browser:
    """優先連線現有 Edge CDP；若未開啟則自動啟動並輪詢等待最多 20 秒。"""
    try:
        return playwright.chromium.connect_over_cdp(cdp_url)
    except Exception:
        launch_edge_for_cdp(cdp_url, user_data_dir, app_url)

    deadline = time.time() + 20.0
    last_exc: Optional[Exception] = None
    while time.time() < deadline:
        time.sleep(0.8)
        try:
            browser = playwright.chromium.connect_over_cdp(cdp_url)
            print("[Bridge] 已成功連線至新啟動的 Edge CDP 實例。")
            return browser
        except Exception as exc:
            last_exc = exc
    raise RuntimeError(f"啟動 Edge 後等待 CDP ({cdp_url}) 逾時: {last_exc}")


def find_aistudio_page(browser: Browser) -> Optional[Page]:
    """於已連線之 CDP Browser 中尋找 URL 包含 `aistudio.google.com` 的分頁。"""
    for context in browser.contexts:
        for page in context.pages:
            if TARGET_URL_SUBSTRING in (page.url or ""):
                return page
    return None


def _extract_app_path_key(app_url: str) -> str:
    path = (urlparse(app_url).path or "").rstrip("/")
    return path if path else TARGET_URL_SUBSTRING


def _is_aistudio_ui_ready(page: Page) -> bool:
    input_loc, _ = locate_first_visible(page, PROMPT_INPUT_SELECTORS)
    if input_loc is not None:
        return True
    approve_loc, _ = locate_first_visible(page, PLAN_APPROVE_BUTTON_SELECTORS)
    if approve_loc is not None:
        return True
    try:
        curtain = page.locator("ms-ask-question-curtain, ms-input-curtain")
        if curtain.count() > 0 and curtain.first.is_visible():
            return True
    except Exception:
        pass
    return False


def find_or_open_aistudio_page(browser: Browser, app_url: str) -> Optional[Page]:
    """
    優先切換至符合目標 App ID 的現有分頁；若未開啟則於新分頁（或空白分頁）導航至 `app_url`，
    並等待對話 UI 就緒（最長 30 秒）。若重導至 Google 登入頁則回傳 None 提示登入。
    """
    target_key = _extract_app_path_key(app_url)
    target_page: Optional[Page] = None

    for context in browser.contexts:
        for page in context.pages:
            url = page.url or ""
            if target_key in url:
                target_page = page
                break
        if target_page is not None:
            break

    if target_page is not None:
        print(f"[Bridge] 已選中目標 AI Studio App 視窗: {target_page.url}")
        try:
            target_page.bring_to_front()
        except Exception:
            pass
    else:
        blank_page: Optional[Page] = None
        for context in browser.contexts:
            for page in context.pages:
                url = (page.url or "").strip()
                if url in ("about:blank", "edge://newtab/", ""):
                    blank_page = page
                    break
            if blank_page is not None:
                break

        if blank_page is not None:
            target_page = blank_page
        elif browser.contexts:
            target_page = browser.contexts[0].new_page()
        else:
            target_page = browser.new_context().new_page()

        print(f"[Bridge] 未找到目標 App 分頁，正在開啟: {app_url}")
        target_page.goto(app_url, wait_until="domcontentloaded", timeout=30000)
        try:
            target_page.bring_to_front()
        except Exception:
            pass

    deadline = time.time() + 30.0
    while time.time() < deadline:
        current_url = target_page.url or ""
        if "accounts.google.com" in current_url:
            print(
                "[錯誤] 目前頁面導向 Google 登入頁，請於開啟的 Microsoft Edge 視窗完成登入後再重試。",
                file=sys.stderr,
            )
            return None
        if _is_aistudio_ui_ready(target_page):
            return target_page
        time.sleep(0.8)

    if TARGET_URL_SUBSTRING in (target_page.url or ""):
        print("[Bridge] 警告：頁面載入時間較長，將嘗試繼續操作當前分頁。")
        return target_page
    return None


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


def detect_trigger_mode_label(trigger_loc) -> Optional[str]:
    """從 `button.mode-selector-button` 的文字解析當前模式 ('plan' | 'default' | None)。"""
    try:
        raw_text = (trigger_loc.inner_text() or "").strip().lower()
    except Exception:
        return None
    first_token = raw_text.split()[0] if raw_text else ""
    if first_token == "plan" or ("plan" in raw_text and "default" not in raw_text):
        return "plan"
    if first_token == "default" or ("default" in raw_text and "plan" not in raw_text):
        return "default"
    return None


def ensure_chat_mode(page: Page, target_mode: str) -> None:
    """
    在送出 Prompt 前檢查並切換至目標模式 ('plan' 或 'default')。
    具備防反切保護：
      1. 先讀取 `button.mode-selector-button` 當前顯示文字，若已處於目標模式則直接返回不點擊。
      2. 點開下拉選單後再檢查目標 `menuitemradio` 的 `aria-checked` 與 `selected` class，
         若已為選中狀態則按 Escape 關閉選單，絕不重複點擊導致反切。
    """
    normalized_target = target_mode.strip().lower()
    if normalized_target not in ("plan", "default"):
        print(f"[Bridge] 警告：未知的目標模式 {target_mode!r}，略過模式切換。")
        return

    trigger_loc, matched_trigger_sel = locate_first_visible(
        page, MODE_SELECTOR_TRIGGER_SELECTORS
    )
    if trigger_loc is None:
        print(
            f"[Bridge] 警告：找不到模式切換按鈕 (MODE_SELECTOR_TRIGGER_SELECTORS)，維持當前模式繼續執行。"
        )
        return

    current_mode = detect_trigger_mode_label(trigger_loc)
    if current_mode == normalized_target:
        print(
            f"[Bridge] 當前已處於 '{normalized_target}' 模式 ({matched_trigger_sel})，無須切換。"
        )
        return

    print(
        f"[Bridge] 準備將模式由 {current_mode or '未知'!r} 切換至 {normalized_target!r}..."
    )
    try:
        trigger_loc.click(timeout=3000)
        page.wait_for_timeout(350)

        item_selectors = MODE_MENU_ITEM_SELECTORS[normalized_target]
        menu_item_loc, matched_item_sel = locate_first_visible(page, item_selectors)
        if menu_item_loc is None:
            print(
                f"[Bridge] 警告：下拉選單展開後找不到 '{normalized_target}' 選項，按 Escape 關閉選單並繼續執行。"
            )
            page.keyboard.press("Escape")
            return

        aria_checked = (menu_item_loc.get_attribute("aria-checked") or "").lower()
        class_attr = (menu_item_loc.get_attribute("class") or "").lower()
        if aria_checked == "true" or "selected" in class_attr.split():
            print(
                f"[Bridge] 選單項目 ({matched_item_sel}) aria-checked 已為 true，按 Escape 關閉選單避免反切。"
            )
            page.keyboard.press("Escape")
            page.wait_for_timeout(200)
            return

        menu_item_loc.click(timeout=3000, force=True)
        page.wait_for_timeout(300)
        after_mode = detect_trigger_mode_label(trigger_loc)
        print(
            f"[Bridge] 已點擊切換至 '{normalized_target}' 模式 ({matched_item_sel})，按鈕目前顯示狀態: {after_mode!r}。"
        )
    except Exception as exc:
        print(f"[Bridge] 警告：切換模式時發生例外 ({exc})，嘗試關閉選單並繼續執行。")
        try:
            page.keyboard.press("Escape")
        except Exception:
            pass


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
    mode_loc, hit_mode = locate_first_visible(page, MODE_SELECTOR_TRIGGER_SELECTORS)
    current_mode = detect_trigger_mode_label(mode_loc) if mode_loc is not None else None
    print("[Selector 校準匹配驗證]")
    print(f"  - PROMPT_INPUT_SELECTORS          命中 : {hit_input!r}")
    print(f"  - SEND_BUTTON_SELECTORS           命中 : {hit_send!r}")
    print(f"  - GITHUB_SYNC_SELECTORS           命中 : {hit_sync!r}")
    print(f"  - MODE_SELECTOR_TRIGGER_SELECTORS 命中 : {hit_mode!r} (當前模式: {current_mode!r})")
    print("=" * 78)


def is_stop_button_visible(page: Page) -> bool:
    """檢查畫面上是否存在可見的停止生成按鈕。"""
    loc, _ = locate_first_visible(page, STOP_GENERATION_SELECTORS)
    return loc is not None


def extract_latest_response_snapshot(page: Page) -> str:
    """
    擷取頁面上最後一則使用者訊息（user turn）之後的所有可見回覆區塊、Plan 卡片，
    以及輸入框上方之互動問答視窗（`ms-ask-question-curtain` / `ms-input-curtain`）。
    若偵測到未作答之互動問答容器，於輸出最頂部標註 `[DETECTED_INTERACTIVE_QA = True]`。
    """
    try:
        data = page.evaluate(
            """() => {
                const isVisible = (el) => {
                    if (!el) return false;
                    const st = window.getComputedStyle(el);
                    if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity) === 0) {
                        return false;
                    }
                    const r = el.getBoundingClientRect();
                    return r.width > 0 && r.height > 0;
                };
                const clean = (s) => (s || '').replace(/\\s+/g, ' ').trim();

                // 1. 掃描互動問答視窗 (ms-ask-question-curtain / ms-input-curtain)
                let hasInteractiveQa = false;
                const qaLines = [];
                const curtain = document.querySelector('ms-ask-question-curtain, ms-input-curtain');
                if (curtain && isVisible(curtain)) {
                    const slides = curtain.querySelectorAll('.carousel-slide');
                    if (slides.length > 0) {
                        hasInteractiveQa = true;
                        slides.forEach((slide, idx) => {
                            const rg = slide.querySelector('[role="radiogroup"][aria-label], [role="group"][aria-label], [aria-label]');
                            let qTitle = rg ? clean(rg.getAttribute('aria-label')) : '';
                            if (!qTitle) {
                                const headerEl = curtain.querySelector('.input-curtain-label .header, .input-curtain-heading-text');
                                qTitle = headerEl ? clean(headerEl.innerText) : `問題 ${idx + 1}`;
                            }
                            const optEls = slide.querySelectorAll('.option-text');
                            const opts = [];
                            if (optEls.length > 0) {
                                optEls.forEach((o, oIdx) => {
                                    const t = clean(o.innerText);
                                    if (t) opts.push(`${oIdx + 1}. ${t}`);
                                });
                            } else {
                                slide.querySelectorAll('mat-radio-button, mat-checkbox').forEach((o) => {
                                    const t = clean(o.innerText);
                                    if (t) opts.push(`- ${t}`);
                                });
                            }
                            qaLines.push(`Q${idx + 1}: ${qTitle}`);
                            opts.forEach((opt) => qaLines.push(`  ${opt}`));
                        });
                    } else {
                        const rawQa = (curtain.innerText || '').trim();
                        if (rawQa) {
                            hasInteractiveQa = true;
                            qaLines.push(rawQa);
                        }
                    }
                }

                // 2. 掃描最後一則 user turn 之後的所有助手回覆區塊
                const postUserBlocks = [];
                const tc = document.querySelector('.turn-container') || document.querySelector('ms-autoscroll-container');
                if (tc) {
                    const turns = Array.from(tc.querySelectorAll('.turn'));
                    let lastUserIdx = -1;
                    turns.forEach((t, i) => {
                        if (t.classList.contains('input')) lastUserIdx = i;
                    });
                    if (lastUserIdx >= 0 && lastUserIdx < turns.length - 1) {
                        for (let i = lastUserIdx + 1; i < turns.length; i++) {
                            const txt = (turns[i].innerText || '').trim();
                            if (txt) postUserBlocks.push(txt);
                        }
                    } else {
                        const fullTc = (tc.innerText || '').trim();
                        if (fullTc) postUserBlocks.push(fullTc);
                    }
                }

                // 3. 掃描是否有展開中的 Plan Artifact (.ms-plan-comment-host)
                const planHosts = document.querySelectorAll('.ms-plan-comment-host');
                if (planHosts.length > 0) {
                    const lastPlan = planHosts[planHosts.length - 1];
                    if (isVisible(lastPlan)) {
                        const planTxt = (lastPlan.innerText || '').trim();
                        if (planTxt) {
                            postUserBlocks.push('[PLAN_ARTIFACT]\\n' + planTxt);
                        }
                    }
                }

                return {
                    hasInteractiveQa,
                    qaText: qaLines.join('\\n'),
                    replyText: postUserBlocks.join('\\n\\n')
                };
            }"""
        )
        if data:
            sections = []
            if data.get("hasInteractiveQa"):
                sections.append("[DETECTED_INTERACTIVE_QA = True]")
                sections.append("=== [AI Studio 互動問答視窗 (ms-ask-question-curtain)] ===")
                sections.append(data.get("qaText") or "")
                sections.append("==========================================================")
            reply_txt = (data.get("replyText") or "").strip()
            if reply_txt:
                sections.append(reply_txt)
            combined = "\n\n".join(s for s in sections if s).strip()
            if combined:
                return combined
    except Exception:
        pass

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


def send_prompt_and_wait(
    page: Page,
    prompt_text: str,
    output_file: Optional[str] = None,
) -> str:
    """
    注入 Prompt 並送出，先確認生成啟動（消除送出首幀競態），
    再輪詢直到停止按鈕消失且畫面內容連續 7 秒無變化。
    若有指定 `output_file`，將完整未截斷之 `last_snapshot` 以 UTF-8 寫入檔案，終端機僅印出精簡預覽。
    """
    pre_send_snapshot = extract_latest_response_snapshot(page)

    input_loc, matched_input_sel = locate_first_visible(page, PROMPT_INPUT_SELECTORS)
    if input_loc is None:
        # 若互動問答視窗 (ms-ask-question-curtain) 正覆蓋輸入框，先點擊其 Close 按鈕以顯露 textarea
        qa_close_loc, _ = locate_first_visible(
            page,
            [
                "ms-ask-question-curtain button.close-button[aria-label='Close' i]",
                "ms-input-curtain button.close-button",
            ],
        )
        if qa_close_loc is not None:
            print("[Bridge] 偵測到互動問答視窗覆蓋輸入框，先關閉問答視窗以填入使用者回覆...")
            qa_close_loc.click(force=True)
            time.sleep(0.35)
            input_loc, matched_input_sel = locate_first_visible(
                page, PROMPT_INPUT_SELECTORS
            )

    if input_loc is None:
        approve_loc, matched_approve_sel = locate_first_visible(
            page, PLAN_APPROVE_BUTTON_SELECTORS
        )
        if approve_loc is not None:
            print(
                f"[Bridge] 對話輸入框目前由 Plan 審核卡片取代，自動點擊核准按鈕 ({matched_approve_sel}) 開始實作..."
            )
            approve_loc.click(force=True)
        else:
            raise RuntimeError(
                "無法定位 AI Studio 對話輸入框，請先執行 `--inspect` 檢查當前頁面 Selector。"
            )
    else:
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
    total_elapsed = 0.0

    while True:
        elapsed = time.time() - start_ts
        total_elapsed = elapsed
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
            qa_curtain_stable = "[DETECTED_INTERACTIVE_QA = True]" in current_snapshot
            new_chat_ready = False
            try:
                nc_loc = page.locator("button[aria-label='New chat']").first
                if nc_loc.count() > 0:
                    new_chat_ready = not nc_loc.is_disabled()
            except Exception:
                pass

            if current_snapshot != last_snapshot:
                last_snapshot = current_snapshot
                stable_since = time.time()
            elif stop_visible and not (qa_curtain_stable and new_chat_ready):
                stable_since = time.time()
            elif (time.time() - stable_since) >= (3.0 if qa_curtain_stable else STABLE_WINDOW_SEC):
                reason = "偵測到互動問答／計畫視窗且已穩定" if qa_curtain_stable else f"停止鈕已消失且連續 {STABLE_WINDOW_SEC:.0f}s 無變化"
                print(
                    f"[Bridge] 生成完畢（耗時 {elapsed:.1f}s，{reason}）。"
                )
                break

        time.sleep(POLL_INTERVAL_SEC)

    full_reply = last_snapshot.strip()

    if output_file:
        out_path = Path(output_file)
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(full_reply, encoding="utf-8")
        char_count = len(full_reply)
        print("\n" + "=" * 78)
        print(
            f"[AI Studio 回覆已完整落地] 耗時: {total_elapsed:.1f}s | 總字數: {char_count} 字 | 路徑: {out_path}"
        )
        print("-" * 78)
        if char_count > 400:
            preview = full_reply[:200] + "\n...\n" + full_reply[-200:]
        else:
            preview = full_reply or "(無可擷取之文字回覆)"
        print(preview)
        print("=" * 78 + "\n")
    else:
        print("\n" + "=" * 78)
        print("[AI Studio 最後回覆純文字摘要]")
        print("-" * 78)
        if len(full_reply) > 1200:
            print(full_reply[:600] + "\n...\n" + full_reply[-600:])
        else:
            print(full_reply or "(無可擷取之文字回覆)")
        print("=" * 78 + "\n")

    return full_reply


def wait_for_manual_push_or_exit(no_wait_push: bool) -> int:
    """依據是否為互動式 TTY 與 `--no-wait-push` 決定呼叫 `input(...)` 或直接回傳 Exit Code 10。"""
    if no_wait_push or not sys.stdin.isatty():
        print(
            "[Bridge] 非互動模式（或已指定 --no-wait-push）：請於 Edge 手動完成 GitHub Push 後，再執行 sync_from_aistudio.ps1 同步（Exit Code: 10）。"
        )
        return EXIT_CODE_MANUAL_PUSH_REQUIRED
    input("請於 Edge 手動完成 Push 後按 Enter 繼續...")
    return 0


def is_github_in_sync(page: Page) -> bool:
    """檢查 `ms-github-sync-panel` 或頂欄 `button.github-sync-button` 是否已處於完全同步狀態。"""
    try:
        success_card = page.locator("ms-github-sync-panel .status-card.success")
        if success_card.count() > 0 and success_card.first.is_visible():
            return True
    except Exception:
        pass
    try:
        sync_btn = page.locator("button.github-sync-button")
        if sync_btn.count() > 0:
            aria = (sync_btn.first.get_attribute("aria-label") or "").lower()
            if "currently in sync" in aria:
                return True
    except Exception:
        pass
    return False


def close_github_sync_panel(page: Page) -> None:
    """關閉 `ms-github-sync-panel` 同步面板並驗證底部對話輸入框恢復可見。"""
    try:
        panel_loc = page.locator(GITHUB_SYNC_PANEL_SELECTOR)
        if panel_loc.count() > 0 and panel_loc.first.is_visible():
            close_loc, close_sel = locate_first_visible(
                page, GITHUB_CLOSE_PANEL_SELECTORS
            )
            if close_loc is not None:
                print(f"[Bridge] 點擊面板關閉按鈕 ({close_sel}) 關閉同步面板...")
                close_loc.click(timeout=2000, force=True)
            else:
                print("[Bridge] 找不到面板關閉按鈕，發送 Escape 關閉同步面板...")
                page.keyboard.press("Escape")
            time.sleep(0.5)
            if panel_loc.count() > 0 and panel_loc.first.is_visible():
                page.keyboard.press("Escape")
                time.sleep(0.3)
    except Exception as exc:
        print(f"[Bridge] 警告：關閉同步面板時發生例外 ({exc})，嘗試發送 Escape...")
        try:
            page.keyboard.press("Escape")
            time.sleep(0.5)
        except Exception:
            pass

    input_loc, matched_input_sel = locate_first_visible(page, PROMPT_INPUT_SELECTORS)
    if input_loc is not None:
        print(f"[Bridge] 同步面板已關閉，對話輸入框 ({matched_input_sel}) 已恢復可見。")


def trigger_github_sync_or_manual_fallback(page: Page, no_wait_push: bool = False) -> int:
    """
    無人值守全自動觸發 GitHub Sync / Push 並自動關閉同步面板：
      1. 先檢查 `ms-github-sync-panel` 或 `Push changes to GitHub` 按鈕是否已可見；若未開啟才點擊頂欄 `button.github-sync-button`。
      2. 等待 Commit 訊息輸入框（或折疊區）與 `Push changes to GitHub` 按鈕就緒；若輸入框為空則填入預設 Commit 訊息。
      3. 最長等待 12 秒直到 `Push changes to GitHub` 按鈕啟用（`is_enabled() == True` 且 `aria-disabled != 'true'`），隨後點擊推送。
      4. 輪詢等待雲端推送完成（狀態卡轉為 `.status-card.success` 或按鈕變回 `'Check sync status'`）。
      5. 自動點擊 `button[aria-label='Close panel']` 關閉同步面板並驗證對話輸入框恢復可見，回傳 ExitCode 0。
    """
    try:
        panel_loc = page.locator(GITHUB_SYNC_PANEL_SELECTOR)
        confirm_loc, confirm_sel = locate_first_visible(
            page, GITHUB_CONFIRM_PUSH_SELECTORS
        )
        panel_open = (
            panel_loc.count() > 0 and panel_loc.first.is_visible()
        ) or confirm_loc is not None

        if not panel_open:
            sync_loc, matched_sel = locate_first_visible(
                page, GITHUB_SYNC_BUTTON_SELECTORS
            )
            if sync_loc is None or not sync_loc.is_enabled():
                print("[Bridge] 找不到可用的頂欄 GitHub Sync 按鈕，退回人工介入模式。")
                return wait_for_manual_push_or_exit(no_wait_push)

            print(f"[Bridge] 點擊頂欄 GitHub Sync 按鈕 ({matched_sel}) 開啟同步面板...")
            sync_loc.click(timeout=3000)
            time.sleep(1.5)
        else:
            print("[Bridge] 偵測到 GitHub 同步面板已處於開啟狀態，直接進行檢查與推送...")

        # 等待確認按鈕出現（最長 8 秒）
        wait_deadline = time.time() + 8.0
        while time.time() < wait_deadline:
            confirm_loc, confirm_sel = locate_first_visible(
                page, GITHUB_CONFIRM_PUSH_SELECTORS
            )
            if confirm_loc is not None:
                break
            time.sleep(0.4)

        if confirm_loc is None:
            if is_github_in_sync(page):
                print("[Bridge] GitHub 與 AI Studio 目前已處於同步狀態（Exit Code: 0）。")
                close_github_sync_panel(page)
                return 0
            print("[Bridge] 同步面板內找不到 Push/Sync 確認按鈕，退回人工介入模式。")
            return wait_for_manual_push_or_exit(no_wait_push)

        btn_text = (confirm_loc.inner_text() or "").strip()
        if is_github_in_sync(page) and "check sync status" in btn_text.lower():
            print(
                f"[Bridge] 面板狀態已為 'currently in sync' (按鈕: {btn_text!r})，無須重複推送。"
            )
            close_github_sync_panel(page)
            return 0

        # 輪詢等待按鈕啟用（最長 12 秒，期間若發現空白 Commit 輸入框或按鈕持續 disabled 則展開並填入預設訊息）
        tried_expand_commit = False
        enable_deadline = time.time() + 12.0
        enable_start = time.time()
        while time.time() < enable_deadline:
            confirm_loc, confirm_sel = locate_first_visible(
                page, GITHUB_CONFIRM_PUSH_SELECTORS
            )
            if confirm_loc is not None:
                aria_disabled = (confirm_loc.get_attribute("aria-disabled") or "").lower()
                if confirm_loc.is_enabled() and aria_disabled != "true":
                    break

            # 檢查是否有可見的 Commit 輸入框
            commit_input_loc, commit_input_sel = locate_first_visible(
                page, GITHUB_COMMIT_INPUT_SELECTORS
            )
            if commit_input_loc is None and not tried_expand_commit and (time.time() - enable_start) > 2.5:
                tried_expand_commit = True
                collapsible_loc, _ = locate_first_visible(
                    page, [GITHUB_COMMIT_COLLAPSIBLE_SELECTOR]
                )
                if collapsible_loc is not None:
                    print("[Bridge] 展開 'Commit message' 折疊區塊以檢查輸入框...")
                    collapsible_loc.click(timeout=2000)
                    time.sleep(0.4)
                    commit_input_loc, commit_input_sel = locate_first_visible(
                        page, GITHUB_COMMIT_INPUT_SELECTORS
                    )

            if commit_input_loc is not None:
                try:
                    current_val = (commit_input_loc.input_value() or "").strip()
                except Exception:
                    current_val = ""
                if not current_val:
                    print(
                        f"[Bridge] 偵測到空白 Commit 訊息輸入框 ({commit_input_sel})，自動填入: {DEFAULT_GITHUB_COMMIT_MESSAGE!r}"
                    )
                    commit_input_loc.click()
                    commit_input_loc.fill(DEFAULT_GITHUB_COMMIT_MESSAGE)
                    time.sleep(0.5)

            time.sleep(0.4)

        if confirm_loc is None:
            print("[Bridge] 確認按鈕消失，退回人工介入模式。")
            return wait_for_manual_push_or_exit(no_wait_push)

        aria_disabled = (confirm_loc.get_attribute("aria-disabled") or "").lower()
        btn_text = (confirm_loc.inner_text() or "").replace("\n", " ").strip()
        if not confirm_loc.is_enabled() or aria_disabled == "true":
            print(
                f"[Bridge] 確認按鈕 ({confirm_sel}, text={btn_text!r}) 等待逾時仍處於停用狀態，退回人工介入模式。"
            )
            return wait_for_manual_push_or_exit(no_wait_push)

        print(f"[Bridge] 自動點擊同步面板確認按鈕 ({confirm_sel}, text={btn_text!r})...")
        confirm_loc.click(timeout=3000)

        # 等待雲端執行 GitHub 推送（最長 20 秒）
        time.sleep(2.5)
        push_deadline = time.time() + 20.0
        pushed_ok = False
        while time.time() < push_deadline:
            if is_github_in_sync(page):
                print("[Bridge] GitHub 自動推送完成，狀態已更新為 'currently in sync'。")
                pushed_ok = True
                break

            curr_btn, _ = locate_first_visible(page, GITHUB_CONFIRM_PUSH_SELECTORS)
            if curr_btn is not None:
                curr_text = (curr_btn.inner_text() or "").strip().lower()
                curr_aria_dis = (curr_btn.get_attribute("aria-disabled") or "").lower()
                if "check sync status" in curr_text and curr_btn.is_enabled() and curr_aria_dis != "true":
                    print("[Bridge] GitHub 自動推送完成（按鈕已轉為 'Check sync status'）。")
                    pushed_ok = True
                    break

            time.sleep(0.8)

        if not pushed_ok:
            print("[Bridge] 警告：等待 GitHub 推送完成超時，退回人工介入模式確認。")
            return wait_for_manual_push_or_exit(no_wait_push)

        close_github_sync_panel(page)
        return 0

    except Exception as exc:
        print(f"[Bridge] 自動執行 GitHub Push 時發生例外 ({exc})，退回人工介入模式。")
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
        "--mode",
        choices=["plan", "default"],
        default=None,
        help="於送出 Prompt 前自動檢查並切換 AI Studio 對話模式 (plan 或 default，具防反切保護)",
    )
    parser.add_argument(
        "--prompt-file",
        type=str,
        default=None,
        help="讀取指定路徑之 Prompt 文字檔並送入 AI Studio 執行",
    )
    parser.add_argument(
        "--output-file",
        type=str,
        default=None,
        help="將最後擷取到的完整未截斷模型回覆以 UTF-8 寫入指定檔案（自動建立父目錄）",
    )
    parser.add_argument(
        "--no-sync",
        action="store_true",
        help="純對話／Plan 模式專用：送出 Prompt 並等待生成完畢後跳過 GitHub Sync，直接以 Exit Code 0 結束",
    )
    parser.add_argument(
        "--sync-only",
        action="store_true",
        help="不送出 Prompt，直接連線至 AI Studio 分頁觸發 GitHub Sync / Push",
    )
    parser.add_argument(
        "--no-wait-push",
        action="store_true",
        help="點擊同步按鈕後不呼叫 input() 阻塞等待，直接提示並回傳 Exit Code 10（非互動終端機亦自動啟用）",
    )
    parser.add_argument(
        "--app-url",
        type=str,
        default=DEFAULT_AISTUDIO_APP_URL,
        help=f"指定目標 AI Studio App URL (預設: {DEFAULT_AISTUDIO_APP_URL})",
    )
    parser.add_argument(
        "--user-data-dir",
        type=str,
        default=EDGE_DEFAULT_USER_DATA_DIR,
        help=f"自動啟動 Edge 時使用的 --user-data-dir (預設: {EDGE_DEFAULT_USER_DATA_DIR})",
    )
    args = parser.parse_args()

    if not args.inspect and not args.prompt_file and not args.sync_only and not args.mode:
        parser.print_help()
        return 1

    with sync_playwright() as p:
        try:
            browser = connect_or_launch_edge(
                p,
                cdp_url=args.cdp_url,
                user_data_dir=args.user_data_dir,
                app_url=args.app_url,
            )
        except Exception as exc:
            print(
                f"[錯誤] 無法連線或啟動 Edge CDP ({args.cdp_url}): {exc}",
                file=sys.stderr,
            )
            return 2

        page = find_or_open_aistudio_page(browser, args.app_url)
        if page is None:
            print(
                f"[錯誤] 無法定位或載入目標 AI Studio App 視窗 ({args.app_url})。",
                file=sys.stderr,
            )
            return 3

        if args.inspect:
            inspect_page(page)

        if args.mode:
            ensure_chat_mode(page, args.mode)

        if args.prompt_file:
            prompt_path = Path(args.prompt_file)
            if not prompt_path.is_file():
                print(f"[錯誤] 找不到指定的 Prompt 檔案: {prompt_path}", file=sys.stderr)
                return 4
            prompt_text = prompt_path.read_text(encoding="utf-8").strip()
            if not prompt_text:
                print(f"[錯誤] Prompt 檔案內容為空: {prompt_path}", file=sys.stderr)
                return 5
            send_prompt_and_wait(
                page,
                prompt_text,
                output_file=args.output_file,
            )
            if args.no_sync:
                print("[Bridge] 已指定 --no-sync，跳過 GitHub Sync 觸發（Exit Code: 0）。")
                return 0
            return trigger_github_sync_or_manual_fallback(
                page,
                no_wait_push=args.no_wait_push,
            )

        if args.sync_only:
            return trigger_github_sync_or_manual_fallback(
                page,
                no_wait_push=args.no_wait_push,
            )

    return 0


if __name__ == "__main__":
    sys.exit(main())
