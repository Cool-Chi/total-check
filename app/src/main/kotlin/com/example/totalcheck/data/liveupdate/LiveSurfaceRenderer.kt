package com.example.totalcheck.data.liveupdate

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.reminder.ReminderReliabilityChecker

enum class LiveSurfaceBackend {
    HYPER_ISLAND,
    ANDROID_16_NATIVE,
    LEGACY_ONGOING,
}

/**
 * 軌道 A Live Session 策略渲染器介面。
 */
interface LiveSurfaceRenderer {
    val backend: LiveSurfaceBackend

    /**
     * 嘗試渲染即時動態通知；回傳 `true` 表示送出成功，`false` 時由路由器自動降級至下一層。
     */
    fun render(context: Context, snapshot: LiveSessionRenderSnapshot): Boolean

    fun cancel(context: Context, checklistId: Long, itemId: Long? = null) {
        val validItemId = itemId?.takeIf { it > 0L }
        if (validItemId == null && checklistId <= 0L) return
        runCatching {
            NotificationManagerCompat.from(context.applicationContext)
                .cancel(liveSessionNotificationId(checklistId = checklistId, itemId = validItemId))
        }
    }
}

/**
 * 三層策略路由器：
 * - AUTO：小米 / HyperOS 優先嘗試 HyperIslandLiveRenderer，異常退回 API 36 原生或標準進行中通知。
 * - ANDROID_NATIVE：API 36+ 優先使用 Android16LiveUpdateRenderer，低版或異常退回標準進行中通知。
 * - LEGACY：強制使用 LegacyOngoingLiveRenderer。
 */
class LiveSurfaceRendererRouter(
    private val hyperIslandRenderer: LiveSurfaceRenderer = HyperIslandLiveRenderer(),
    private val android16Renderer: LiveSurfaceRenderer = Android16LiveUpdateRenderer(),
    private val legacyRenderer: LiveSurfaceRenderer = LegacyOngoingLiveRenderer(),
    private val isXiaomiDevice: () -> Boolean = { ReminderReliabilityChecker.isXiaomiOrHyperOsDevice() },
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
) {

    fun resolveCandidateChain(mode: LiveUpdateChannelMode): List<LiveSurfaceRenderer> {
        val supportsApi36 = sdkIntProvider() >= API_LEVEL_ANDROID_16
        return when (mode) {
            LiveUpdateChannelMode.AUTO -> buildList {
                if (isXiaomiDevice()) {
                    add(hyperIslandRenderer)
                }
                if (supportsApi36) {
                    add(android16Renderer)
                }
                add(legacyRenderer)
            }

            LiveUpdateChannelMode.ANDROID_NATIVE -> buildList {
                if (supportsApi36) {
                    add(android16Renderer)
                }
                add(legacyRenderer)
            }

            LiveUpdateChannelMode.LEGACY -> listOf(legacyRenderer)
        }
    }

    fun render(
        context: Context,
        snapshot: LiveSessionRenderSnapshot,
        mode: LiveUpdateChannelMode,
    ): LiveSurfaceBackend? = renderWithChain(mode) { renderer ->
        renderer.render(context, snapshot)
    }

    internal fun renderWithChain(
        mode: LiveUpdateChannelMode,
        attempt: (LiveSurfaceRenderer) -> Boolean,
    ): LiveSurfaceBackend? {
        for (renderer in resolveCandidateChain(mode)) {
            val succeeded = runCatching {
                attempt(renderer)
            }.getOrDefault(false)
            if (succeeded) {
                return renderer.backend
            }
        }
        return null
    }

    fun cancel(context: Context, checklistId: Long, itemId: Long? = null) {
        legacyRenderer.cancel(context, checklistId, itemId)
    }
}
