package com.example.totalcheck.data.common

/**
 * 全應用程式統一之 [android.app.PendingIntent] 請求碼（RequestCode）位元位移編碼器。
 *
 * 高 8 位（bit 24..31）存放不重疊之功能號段 `kind`，低 24 位（bit 0..23）存放實體 ID（如
 * `appWidgetId`、`reminderId`、`notificationId`），徹底杜絕跨子系統（小工具／鬧鐘排程／通知動作）
 * 請求碼碰撞覆蓋問題。
 */
object PendingIntentRequestCodes {
    // ---- 小工具子系統（0x01..0x09） ----
    const val WIDGET_LIST_TEMPLATE = 0x01
    const val WIDGET_TOGGLE_FILTER = 0x02
    const val WIDGET_RESET_STAGE = 0x03
    const val WIDGET_PREV_CHECKLIST = 0x04
    const val WIDGET_NEXT_CHECKLIST = 0x05
    const val WIDGET_FORCE_RESET = 0x06
    const val WIDGET_SHOW_ALL = 0x07
    const val WIDGET_OPEN_APP = 0x08
    const val WIDGET_OPEN_APP_ADD = 0x09

    // ---- 提醒與延後鬧鐘子系統（0x10..0x16） ----
    const val REMINDER_FIRE = 0x10
    const val REMINDER_SHOW_ALARM = 0x11
    const val REMINDER_SNOOZE = 0x12
    const val KIND_LIVE_SESSION_END_ALARM = 0x13
    const val KIND_LIVE_ITEM_SESSION_END_ALARM = 0x14
    const val KIND_LIVE_EXPIRING_WARN = 0x15
    const val KIND_LIVE_ITEM_EXPIRING_WARN = 0x16

    // ---- 通知欄動作子系統（0x20..0x2E, 0x30..0x32，0x2F 保留給 PoC 測試） ----
    const val NOTIF_CONTENT = 0x20
    const val NOTIF_SNOOZE_ACTION = 0x21
    const val NOTIF_MARK_ALL_ACTION = 0x22
    const val NOTIF_MARK_ITEM_ACTION = 0x23
    const val NOTIF_SNOOZE_OVERLAY_ACTION = 0x24
    const val KIND_QUICK_ADD_REPLY = 0x25
    const val KIND_QUICK_ADD_OPEN = 0x26
    const val KIND_LIVE_SESSION_DISMISS = 0x27
    const val KIND_LIVE_SESSION_OPEN = 0x28
    const val KIND_LIVE_MARK_ITEM_DONE = 0x29
    const val KIND_LIVE_UNDO_ITEM_DONE = 0x2A
    const val KIND_LIVE_ITEM_SESSION_DISMISS = 0x2B
    const val KIND_LIVE_ITEM_SESSION_OPEN = 0x2C
    const val KIND_LIVE_CHECKLIST_MARK_ITEM = 0x2D
    const val KIND_LIVE_PREVIEW_PREV = 0x2E
    const val NOTIF_LIVE_UPDATE_POC = 0x2F
    const val KIND_LIVE_PREVIEW_NEXT = 0x30
    const val KIND_LIVE_EXTEND_30M = 0x31
    const val KIND_LIVE_ITEM_EXTEND_30M = 0x32

    fun encode(kind: Int, id: Int): Int =
        ((kind and 0xFF) shl 24) or (id and 0x00FFFFFF)

    fun encode(kind: Int, id: Long): Int =
        encode(kind = kind, id = id.toInt())

    fun encodeLiveSessionEnd(checklistId: Long, itemId: Long? = null): Int =
        if (itemId != null && itemId > 0L) {
            encode(KIND_LIVE_ITEM_SESSION_END_ALARM, itemId)
        } else {
            encode(KIND_LIVE_SESSION_END_ALARM, checklistId)
        }

    fun encodeLiveSessionExpiringWarn(checklistId: Long, itemId: Long? = null): Int =
        if (itemId != null && itemId > 0L) {
            encode(KIND_LIVE_ITEM_EXPIRING_WARN, itemId)
        } else {
            encode(KIND_LIVE_EXPIRING_WARN, checklistId)
        }

    fun encodeLiveSessionDismiss(checklistId: Long, itemId: Long? = null): Int =
        if (itemId != null && itemId > 0L) {
            encode(KIND_LIVE_ITEM_SESSION_DISMISS, itemId)
        } else {
            encode(KIND_LIVE_SESSION_DISMISS, checklistId)
        }

    fun encodeLiveSessionOpen(checklistId: Long, itemId: Long? = null): Int =
        if (itemId != null && itemId > 0L) {
            encode(KIND_LIVE_ITEM_SESSION_OPEN, itemId)
        } else {
            encode(KIND_LIVE_SESSION_OPEN, checklistId)
        }

    fun encodeLiveSessionExtend30m(checklistId: Long, itemId: Long? = null): Int =
        if (itemId != null && itemId > 0L) {
            encode(KIND_LIVE_ITEM_EXTEND_30M, itemId)
        } else {
            encode(KIND_LIVE_EXTEND_30M, checklistId)
        }
}
