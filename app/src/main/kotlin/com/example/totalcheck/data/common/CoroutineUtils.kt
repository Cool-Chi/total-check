package com.example.totalcheck.data.common

import kotlinx.coroutines.CancellationException

/**
 * 協程安全之錯誤捕捉輔助：
 * 與標準 [runCatching] 不同，遇 [CancellationException] 時立即重新拋出，
 * 確保結構化併發取消訊號永遠不被靜默吞沒。
 */
inline suspend fun <T> runSuspendCatching(block: suspend () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
