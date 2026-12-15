package com.example.totalcheck.data.reminder

/**
 * 通知延後刻度浮層（UI-50）啟動契約：
 * 集中定義相對類別名稱與 Intent Extra 鍵值，解除資料層通知建構器對 UI 層 Activity 的編譯期反向依賴。
 */
object SnoozeOverlayContract {
    const val ACTIVITY_CLASS_NAME = ".ui.main.SnoozeOverlayActivity"

    const val EXTRA_NOTIFICATION_ID = "extra_snooze_notification_id"
    const val EXTRA_REMINDER_ID = "extra_snooze_reminder_id"
    const val EXTRA_CHECKLIST_ID = "extra_snooze_checklist_id"
    const val EXTRA_ITEM_ID = "extra_snooze_item_id"
    const val EXTRA_ONLY_IF_UNCHECKED = "extra_snooze_only_if_unchecked"
    const val EXTRA_TITLE = "extra_snooze_title"
}
