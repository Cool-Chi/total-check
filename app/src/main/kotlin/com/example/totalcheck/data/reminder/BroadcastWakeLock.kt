package com.example.totalcheck.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val REMINDER_WAKE_LOCK_TAG = "totalcheck:reminder_wake"
private const val REMINDER_WAKE_LOCK_TIMEOUT_MS = 10_000L

/**
 * 背景 [BroadcastReceiver] 共用安全執行骨架（嚴守 ADR-012）：
 * 統一以 [BroadcastReceiver.goAsync] 延長廣播存活時間並取得 10 秒 [PowerManager.PARTIAL_WAKE_LOCK]，
 * 於協程結束或異常退出之 `finally` 區塊內保證釋放喚醒鎖並呼叫 `pendingResult.finish()`。
 */
internal fun BroadcastReceiver.withBroadcastWakeLock(
    context: Context,
    scope: CoroutineScope,
    tag: String = REMINDER_WAKE_LOCK_TAG,
    timeoutMs: Long = REMINDER_WAKE_LOCK_TIMEOUT_MS,
    block: suspend () -> Unit,
) {
    val appContext = context.applicationContext
    val pendingResult = goAsync()
    val wakeLock = runCatching {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)?.apply {
            setReferenceCounted(false)
            acquire(timeoutMs)
        }
    }.getOrNull()

    scope.launch {
        try {
            block()
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            }
            pendingResult.finish()
        }
    }
}
