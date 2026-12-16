package com.example.totalcheck.ui.main.input

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/**
 * 原生剪貼簿讀寫工具：取代 Compose 已標記過時的 `LocalClipboardManager`，保持同步、零警告的純文字讀寫體驗。
 */
internal object ClipboardHelper {
    fun getText(context: Context): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return ""
        val clip = clipboard.primaryClip ?: return ""
        if (clip.itemCount <= 0) return ""
        return clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    fun setText(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("TotalCheck", text))
    }
}
