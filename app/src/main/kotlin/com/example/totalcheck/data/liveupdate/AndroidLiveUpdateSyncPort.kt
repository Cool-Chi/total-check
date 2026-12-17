package com.example.totalcheck.data.liveupdate

import android.content.Context
import com.example.totalcheck.data.common.runSuspendCatching
import com.example.totalcheck.data.repository.LiveUpdateSyncPort

/**
 * Android 正式環境之 LiveUpdateSyncPort 實作：
 * 同時協調刷新活躍 Live Session（軌道 A）與常駐快速新增通知計數（軌道 B）。
 */
class AndroidLiveUpdateSyncPort(
    context: Context,
) : LiveUpdateSyncPort {

    private val appContext = context.applicationContext

    override fun notifyDataChanged() {
        LiveSessionCoordinator.requestSyncDebounced(appContext)
        QuickAddNotificationManager.requestSyncDebounced(appContext)
    }

    override suspend fun notifyDataChangedNow() {
        runSuspendCatching { LiveSessionCoordinator.syncAllActiveSessionsNow(appContext) }
        runSuspendCatching { QuickAddNotificationManager.syncNow(appContext) }
    }
}
