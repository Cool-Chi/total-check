package com.example.totalcheck.ui.main.reminder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.liveupdate.LiveSessionWindowMath
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.reminder.ReminderFormatter
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.modal.ModalActionRow
import com.example.totalcheck.ui.main.modal.ModalPanelContainer
import java.time.LocalDate
import java.time.LocalTime

/**
 * UI-42 單項目三分頁契約（Index 0: 清點提醒 / Index 1: 即時動態 / Index 2: 自動復原）。
 */
internal enum class ItemScheduleTab(
    val tabIndex: Int,
    val scheduleKind: String,
) {
    REMINDER(0, ReminderEntity.KIND_REMINDER),
    LIVE_UPDATE(1, ReminderEntity.KIND_LIVE_UPDATE),
    AUTO_RESTORE(2, ReminderEntity.KIND_AUTO_RESTORE);

    companion object {
        fun fromTabIndex(index: Int): ItemScheduleTab = when (index) {
            1 -> LIVE_UPDATE
            2 -> AUTO_RESTORE
            else -> REMINDER
        }

        fun fromScheduleKind(scheduleKind: String): ItemScheduleTab = when (scheduleKind) {
            ReminderEntity.KIND_LIVE_UPDATE -> LIVE_UPDATE
            ReminderEntity.KIND_AUTO_RESTORE -> AUTO_RESTORE
            else -> REMINDER
        }
    }
}

/**
 * 非 Compose State 之純 Kotlin 滾輪即時刻度參考容器（ADR-019）：
 * 承接清點提醒、即時動態結束時間（Tab 1 單一滾輪）與自動復原之滑動中即時刻度，寫入零 Recomposition，
 * 並於使用者未停穩前點擊確認、切分頁或開啟日期選擇器時即時提供最新時分。
 */
internal class ReminderLiveWheelTimeRef(
    remHour: Int,
    remMinute: Int,
    arHour: Int,
    arMinute: Int,
    windowEndHour: Int,
    windowEndMinute: Int,
) {
    var remHour: Int = Math.floorMod(remHour, 24)
        private set
    var remMinute: Int = Math.floorMod(remMinute, 60)
        private set
    var arHour: Int = Math.floorMod(arHour, 24)
        private set
    var arMinute: Int = Math.floorMod(arMinute, 60)
        private set
    var windowEndHour: Int = Math.floorMod(windowEndHour, 24)
        private set
    var windowEndMinute: Int = Math.floorMod(windowEndMinute, 60)
        private set

    fun updateStartHour(tab: ItemScheduleTab, hour: Int) {
        val normalized = Math.floorMod(hour, 24)
        when (tab) {
            ItemScheduleTab.REMINDER -> remHour = normalized
            ItemScheduleTab.LIVE_UPDATE -> windowEndHour = normalized
            ItemScheduleTab.AUTO_RESTORE -> arHour = normalized
        }
    }

    fun updateStartMinute(tab: ItemScheduleTab, minute: Int) {
        val normalized = Math.floorMod(minute, 60)
        when (tab) {
            ItemScheduleTab.REMINDER -> remMinute = normalized
            ItemScheduleTab.LIVE_UPDATE -> windowEndMinute = normalized
            ItemScheduleTab.AUTO_RESTORE -> arMinute = normalized
        }
    }

    fun syncStartTime(tab: ItemScheduleTab, hour: Int, minute: Int) {
        updateStartHour(tab, hour)
        updateStartMinute(tab, minute)
    }

    fun readStartTime(tab: ItemScheduleTab): Pair<Int, Int> = when (tab) {
        ItemScheduleTab.REMINDER -> remHour to remMinute
        ItemScheduleTab.LIVE_UPDATE -> windowEndHour to windowEndMinute
        ItemScheduleTab.AUTO_RESTORE -> arHour to arMinute
    }

    fun updateStartHour(isAutoRestoreMode: Boolean, hour: Int) {
        updateStartHour(
            tab = if (isAutoRestoreMode) ItemScheduleTab.AUTO_RESTORE else ItemScheduleTab.REMINDER,
            hour = hour,
        )
    }

    fun updateStartMinute(isAutoRestoreMode: Boolean, minute: Int) {
        updateStartMinute(
            tab = if (isAutoRestoreMode) ItemScheduleTab.AUTO_RESTORE else ItemScheduleTab.REMINDER,
            minute = minute,
        )
    }

    fun syncStartTime(isAutoRestoreMode: Boolean, hour: Int, minute: Int) {
        syncStartTime(
            tab = if (isAutoRestoreMode) ItemScheduleTab.AUTO_RESTORE else ItemScheduleTab.REMINDER,
            hour = hour,
            minute = minute,
        )
    }

    fun readStartTime(isAutoRestoreMode: Boolean): Pair<Int, Int> = readStartTime(
        tab = if (isAutoRestoreMode) ItemScheduleTab.AUTO_RESTORE else ItemScheduleTab.REMINDER,
    )

    fun updateWindowEndHour(hour: Int) {
        windowEndHour = Math.floorMod(hour, 24)
    }

    fun updateWindowEndMinute(minute: Int) {
        windowEndMinute = Math.floorMod(minute, 60)
    }

    fun syncWindowEndTime(hour: Int, minute: Int) {
        updateWindowEndHour(hour)
        updateWindowEndMinute(minute)
    }

    fun readWindowEndTime(): Pair<Int, Int> {
        return windowEndHour to windowEndMinute
    }
}

internal data class InitialReminderLiveConfig(
    val liveUpdateEnabled: Boolean,
    val windowEndMinuteOfDay: Int,
    val hasCustomizedWindowEnd: Boolean,
    val liveIconEmoji: String?,
)

internal data class InitialItemLiveScheduleConfig(
    val hasExistingLiveUpdate: Boolean,
    val isFromLegacyReminder: Boolean,
    val isAlwaysOn: Boolean,
    val startHour: Int,
    val startMinute: Int,
    val repeatDaysBitmask: Int,
    val targetDateEpochDay: Long?,
    val windowEndMinuteOfDay: Int,
    val hasCustomizedWindowEnd: Boolean,
    val liveIconEmoji: String?,
)

/**
 * 向後相容解析函式：供既有純 JVM 測試與舊版附掛欄位比對使用。
 */
internal fun resolveInitialReminderLiveConfig(
    existingReminder: ReminderEntity?,
    initialStartHour: Int,
    initialStartMinute: Int,
    isItemScoped: Boolean,
): InitialReminderLiveConfig {
    val defaultEndMinute =
        (Math.floorMod(initialStartHour, 24) * 60 + Math.floorMod(initialStartMinute, 60) + 60) %
            LiveSessionWindowMath.MINUTES_PER_DAY
    val activeExisting = existingReminder?.takeIf {
        it.isEnabled && it.scheduleKind == ReminderEntity.KIND_REMINDER
    }
    if (activeExisting == null) {
        return InitialReminderLiveConfig(
            liveUpdateEnabled = false,
            windowEndMinuteOfDay = defaultEndMinute,
            hasCustomizedWindowEnd = false,
            liveIconEmoji = null,
        )
    }
    val validWindowEnd = activeExisting.windowEndMinuteOfDay
        ?.takeIf { LiveSessionWindowMath.isValidMinuteOfDay(it) }
    return InitialReminderLiveConfig(
        liveUpdateEnabled = activeExisting.liveUpdateEnabled,
        windowEndMinuteOfDay = validWindowEnd ?: defaultEndMinute,
        hasCustomizedWindowEnd = validWindowEnd != null,
        liveIconEmoji = if (isItemScoped) {
            EmojiIconRenderer.sanitizeSingleEmoji(activeExisting.liveIconEmoji)
        } else {
            null
        },
    )
}

/**
 * 解析單項目 UI-42「即時動態」分頁初始狀態：
 * - 時段模式之開始時間、重複週期與指定日期一律承接該項目的「清點提醒」設定（無啟用中之清點提醒時承接 [fallbackStartHour]/[fallbackStartMinute]）；
 * 1. 優先讀取啟用中之 KIND_LIVE_UPDATE 紀錄（windowEndMinuteOfDay == null 代表 24hr 常駐）；
 * 2. 若尚無 KIND_LIVE_UPDATE 但舊版 KIND_REMINDER 具啟用中之 liveUpdateEnabled == true，
 *    自動預填該舊版結束時間與 Emoji 並標記 [isFromLegacyReminder]，於儲存或關閉時清除舊旗標；
 * 3. 其餘情境回傳預設未啟用、關閉 24hr、以承接開始時間 + 60 分鐘為結束時間。
 */
internal fun resolveInitialItemLiveScheduleConfig(
    existingLiveUpdate: ReminderEntity?,
    existingReminder: ReminderEntity?,
    fallbackStartHour: Int,
    fallbackStartMinute: Int,
    todayEpochDay: Long,
): InitialItemLiveScheduleConfig {
    val normFallbackHour = Math.floorMod(fallbackStartHour, 24)
    val normFallbackMinute = Math.floorMod(fallbackStartMinute, 60)
    val activeReminder = existingReminder?.takeIf {
        it.isEnabled && it.scheduleKind == ReminderEntity.KIND_REMINDER
    }
    val inheritedStartHour = activeReminder?.let { Math.floorMod(it.hour, 24) } ?: normFallbackHour
    val inheritedStartMinute = activeReminder?.let { Math.floorMod(it.minute, 60) } ?: normFallbackMinute
    val inheritedRepeatMask = activeReminder?.repeatDaysBitmask ?: 0
    val inheritedTargetDate = if (
        activeReminder != null &&
        (inheritedRepeatMask and ReminderFormatter.DAILY_MASK) == 0 &&
        (activeReminder.targetDateEpochDay ?: Long.MIN_VALUE) >= todayEpochDay
    ) {
        activeReminder.targetDateEpochDay
    } else {
        null
    }
    val defaultEndForInherited =
        (inheritedStartHour * 60 + inheritedStartMinute + 60) % LiveSessionWindowMath.MINUTES_PER_DAY

    val activeLive = existingLiveUpdate?.takeIf {
        it.isEnabled && it.scheduleKind == ReminderEntity.KIND_LIVE_UPDATE
    }
    if (activeLive != null) {
        val isAlwaysOn = LiveSessionWindowMath.isAlwaysOnLiveReminder(activeLive)
        val validWindowEnd = activeLive.windowEndMinuteOfDay
            ?.takeIf { LiveSessionWindowMath.isValidMinuteOfDay(it) }
        return InitialItemLiveScheduleConfig(
            hasExistingLiveUpdate = true,
            isFromLegacyReminder = false,
            isAlwaysOn = isAlwaysOn,
            startHour = inheritedStartHour,
            startMinute = inheritedStartMinute,
            repeatDaysBitmask = if (isAlwaysOn) 0 else inheritedRepeatMask,
            targetDateEpochDay = if (isAlwaysOn) null else inheritedTargetDate,
            windowEndMinuteOfDay = validWindowEnd ?: defaultEndForInherited,
            hasCustomizedWindowEnd = validWindowEnd != null,
            liveIconEmoji = EmojiIconRenderer.sanitizeSingleEmoji(activeLive.liveIconEmoji),
        )
    }

    val legacyLiveReminder = activeReminder?.takeIf { it.liveUpdateEnabled }
    if (legacyLiveReminder != null) {
        val validWindowEnd = legacyLiveReminder.windowEndMinuteOfDay
            ?.takeIf { LiveSessionWindowMath.isValidMinuteOfDay(it) }
        return InitialItemLiveScheduleConfig(
            hasExistingLiveUpdate = true,
            isFromLegacyReminder = true,
            isAlwaysOn = false,
            startHour = inheritedStartHour,
            startMinute = inheritedStartMinute,
            repeatDaysBitmask = inheritedRepeatMask,
            targetDateEpochDay = inheritedTargetDate,
            windowEndMinuteOfDay = validWindowEnd ?: defaultEndForInherited,
            hasCustomizedWindowEnd = validWindowEnd != null,
            liveIconEmoji = EmojiIconRenderer.sanitizeSingleEmoji(legacyLiveReminder.liveIconEmoji),
        )
    }

    return InitialItemLiveScheduleConfig(
        hasExistingLiveUpdate = false,
        isFromLegacyReminder = false,
        isAlwaysOn = false,
        startHour = inheritedStartHour,
        startMinute = inheritedStartMinute,
        repeatDaysBitmask = inheritedRepeatMask,
        targetDateEpochDay = inheritedTargetDate,
        windowEndMinuteOfDay = defaultEndForInherited,
        hasCustomizedWindowEnd = false,
        liveIconEmoji = null,
    )
}

/**
 * 單項目「即時動態」分頁儲存合法性純判定：
 * - 24hr 不間斷常駐開啟時一律允許儲存（不檢核起訖時間）；
 * - 關閉 24hr 時保留同起訖時間防呆。
 */
internal fun canSaveItemLiveSchedule(
    isAlwaysOn: Boolean,
    startHour: Int,
    startMinute: Int,
    windowEndHour: Int,
    windowEndMinute: Int,
): Boolean {
    if (isAlwaysOn) return true
    val endMinuteOfDay = LiveSessionWindowMath.minuteOfDay(windowEndHour, windowEndMinute)
    return LiveSessionWindowMath.isValidWindow(
        startHour = startHour,
        startMinute = startMinute,
        windowEndMinuteOfDay = endMinuteOfDay,
    )
}

/**
 * UI-42 提醒排程彈窗包裝：
 * - 單項目模式（targetItem != null）：3 分頁對齊（0: 清點提醒 / 1: 即時動態 / 2: 自動復原）。
 * - 清單模式（targetItem == null）：單頁純清點提醒，無分頁亦無即時動態區塊。
 * - 預設隱藏 UI-44 快速偏移列，且三頁頂部時鐘滾輪垂直位置完全對齊。
 */
@Composable
internal fun ConfigureReminderModalBody(
    modalContent: ChecklistModalContent.ConfigureReminder,
    sessionKey: Int,
    isOpen: Boolean,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    activeCancelSignal: Int,
    systemImeHideSignal: Int,
    onExpectImeChange: (Boolean) -> Unit,
    onPrimaryInputFocusedChange: (Boolean) -> Unit,
    onLastImeHiddenUptimeChange: (Long) -> Unit,
    onOpenDatePicker: (initialEpochDay: Long?, onConfirm: (Long) -> Unit) -> Unit,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onSaveReminder: (
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String,
        targetDateEpochDay: Long?,
        liveUpdateEnabled: Boolean,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
    ) -> Unit,
    onDeleteReminder: (reminderId: Long, scheduleKind: String) -> Unit,
    onSaveLiveUpdateSchedule: (
        checklistId: Long,
        itemId: Long?,
        isAlwaysOn: Boolean,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long?,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
        legacyReminderToClearLiveFlag: ReminderEntity?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onDisableLiveUpdateSchedule: (
        checklistId: Long,
        itemId: Long?,
        legacyReminderToClearLiveFlag: ReminderEntity?,
    ) -> Unit = { _, _, _ -> },
    onNotificationPermissionDenied: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val reliabilityStatus = rememberReminderReliabilityStatus()

    val targetChecklist = modalContent.checklist
    val targetItem = modalContent.item
    val existingReminder = modalContent.existingReminder
    val existingAutoRestore = modalContent.existingAutoRestore
    val existingLiveUpdate = modalContent.existingLiveUpdate

    var activeTab by remember(sessionKey) {
        mutableStateOf(
            if (targetItem != null) {
                ItemScheduleTab.fromScheduleKind(modalContent.initialScheduleKind)
            } else {
                ItemScheduleTab.REMINDER
            }
        )
    }
    val effectiveTab = if (targetItem != null) activeTab else ItemScheduleTab.REMINDER
    val isAutoRestoreMode = effectiveTab == ItemScheduleTab.AUTO_RESTORE
    val isLiveUpdateTab = effectiveTab == ItemScheduleTab.LIVE_UPDATE

    val todayEpochDay = remember(sessionKey) { LocalDate.now().toEpochDay() }
    val initialRemTime = remember(sessionKey) {
        if (existingReminder != null) {
            existingReminder.hour to existingReminder.minute
        } else {
            val now = LocalTime.now()
            now.hour to now.minute
        }
    }
    val initialAutoRestoreTime = remember(sessionKey) {
        if (existingAutoRestore != null) {
            existingAutoRestore.hour to existingAutoRestore.minute
        } else {
            val now = LocalTime.now()
            now.hour to now.minute
        }
    }
    val initialLiveConfig = remember(sessionKey) {
        resolveInitialItemLiveScheduleConfig(
            existingLiveUpdate = existingLiveUpdate,
            existingReminder = existingReminder,
            fallbackStartHour = initialRemTime.first,
            fallbackStartMinute = initialRemTime.second,
            todayEpochDay = todayEpochDay,
        )
    }

    // Tab 0: 清點提醒狀態（亦為 Tab 1 時段模式即時動態之開始時間、週期與日期唯一來源）
    var remHour by remember(sessionKey) { mutableIntStateOf(initialRemTime.first) }
    var remMinute by remember(sessionKey) { mutableIntStateOf(initialRemTime.second) }
    var remMask by remember(sessionKey) {
        mutableIntStateOf(existingReminder?.repeatDaysBitmask ?: 0)
    }
    var remTargetDateEpochDay by remember(sessionKey) {
        val initialDate = existingReminder
            ?.takeIf {
                it.isEnabled &&
                    (it.repeatDaysBitmask and ReminderFormatter.DAILY_MASK) == 0 &&
                    (it.targetDateEpochDay ?: Long.MIN_VALUE) >= todayEpochDay
            }
            ?.targetDateEpochDay
        mutableStateOf(initialDate)
    }
    var onlyIfUnchecked by remember(sessionKey) {
        mutableStateOf(existingReminder?.onlyIfUnchecked ?: true)
    }

    // Tab 1: 單項目即時動態狀態（單一滾輪專責結束時間，開始時間／週期／日期承接 Tab 0）
    var liveAlwaysOn by remember(sessionKey) { mutableStateOf(initialLiveConfig.isAlwaysOn) }
    var liveIconEmoji by remember(sessionKey) { mutableStateOf(initialLiveConfig.liveIconEmoji) }
    var isEmojiInputFocused by remember(sessionKey) { mutableStateOf(false) }
    var windowEndHour by remember(sessionKey) { mutableIntStateOf(initialLiveConfig.windowEndMinuteOfDay / 60) }
    var windowEndMinute by remember(sessionKey) { mutableIntStateOf(initialLiveConfig.windowEndMinuteOfDay % 60) }
    var hasCustomizedWindowEnd by remember(sessionKey) {
        mutableStateOf(initialLiveConfig.hasCustomizedWindowEnd)
    }

    // Tab 2: 自動復原狀態
    var arHour by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.first) }
    var arMinute by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.second) }
    var arMask by remember(sessionKey) {
        mutableIntStateOf(existingAutoRestore?.repeatDaysBitmask ?: 0)
    }
    var arTargetDateEpochDay by remember(sessionKey) {
        val initialDate = existingAutoRestore
            ?.takeIf {
                it.isEnabled &&
                    (it.repeatDaysBitmask and ReminderFormatter.DAILY_MASK) == 0 &&
                    (it.targetDateEpochDay ?: Long.MIN_VALUE) >= todayEpochDay
            }
            ?.targetDateEpochDay
        mutableStateOf(initialDate)
    }

    val selectedHour = when (effectiveTab) {
        ItemScheduleTab.REMINDER -> remHour
        ItemScheduleTab.LIVE_UPDATE -> windowEndHour
        ItemScheduleTab.AUTO_RESTORE -> arHour
    }
    val selectedMinute = when (effectiveTab) {
        ItemScheduleTab.REMINDER -> remMinute
        ItemScheduleTab.LIVE_UPDATE -> windowEndMinute
        ItemScheduleTab.AUTO_RESTORE -> arMinute
    }
    val repeatMask = when (effectiveTab) {
        ItemScheduleTab.REMINDER -> remMask
        ItemScheduleTab.LIVE_UPDATE -> remMask
        ItemScheduleTab.AUTO_RESTORE -> arMask
    }
    val selectedTargetDateEpochDay = when (effectiveTab) {
        ItemScheduleTab.REMINDER -> remTargetDateEpochDay
        ItemScheduleTab.LIVE_UPDATE -> remTargetDateEpochDay
        ItemScheduleTab.AUTO_RESTORE -> arTargetDateEpochDay
    }

    val liveWheelTimeRef = remember(sessionKey) {
        ReminderLiveWheelTimeRef(
            remHour = initialRemTime.first,
            remMinute = initialRemTime.second,
            arHour = initialAutoRestoreTime.first,
            arMinute = initialAutoRestoreTime.second,
            windowEndHour = initialLiveConfig.windowEndMinuteOfDay / 60,
            windowEndMinute = initialLiveConfig.windowEndMinuteOfDay % 60,
        )
    }

    var isDirectInputMode by remember(sessionKey) { mutableStateOf(false) }
    var smartTimeState by remember(sessionKey) { mutableStateOf(SmartTimeInputState()) }
    var invalidShakeSignal by remember(sessionKey) { mutableIntStateOf(0) }

    LaunchedEffect(activeCancelSignal, systemImeHideSignal) {
        if ((activeCancelSignal > 0 || systemImeHideSignal > 0) && isEmojiInputFocused) {
            isEmojiInputFocused = false
            focusManager.clearFocus()
        }
    }

    val isConfirmEnabled = if (isLiveUpdateTab) {
        canSaveItemLiveSchedule(
            isAlwaysOn = liveAlwaysOn,
            startHour = remHour,
            startMinute = remMinute,
            windowEndHour = windowEndHour,
            windowEndMinute = windowEndMinute,
        )
    } else {
        true
    }

    var pendingPermissionAction by remember(sessionKey) {
        mutableStateOf<Pair<Boolean, () -> Unit>?>(null)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingPermissionAction
        pendingPermissionAction = null
        if (granted) {
            pending?.second?.invoke()
        } else {
            if (pending?.first == true) {
                pending.second.invoke()
            }
            onNotificationPermissionDenied()
        }
    }
    val withNotificationPermission: (runOnDeny: Boolean, action: () -> Unit) -> Unit = { runOnDeny, action ->
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPermissionAction = runOnDeny to action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    fun applyWheelTimeToState(tab: ItemScheduleTab, hour: Int, minute: Int, markCustomEnd: Boolean = false) {
        when (tab) {
            ItemScheduleTab.REMINDER -> {
                remHour = hour
                remMinute = minute
            }
            ItemScheduleTab.LIVE_UPDATE -> {
                if (markCustomEnd || hour != windowEndHour || minute != windowEndMinute) {
                    hasCustomizedWindowEnd = true
                }
                windowEndHour = hour
                windowEndMinute = minute
            }
            ItemScheduleTab.AUTO_RESTORE -> {
                arHour = hour
                arMinute = minute
            }
        }
    }

    val modalTitle = when {
        targetItem == null -> stringResource(R.string.dialog_reminder_checklist_title)
        effectiveTab == ItemScheduleTab.LIVE_UPDATE -> stringResource(R.string.dialog_live_update_item_title)
        effectiveTab == ItemScheduleTab.AUTO_RESTORE -> stringResource(R.string.dialog_auto_restore_item_title)
        else -> stringResource(R.string.dialog_reminder_item_title)
    }
    val targetLabel = if (targetItem == null) {
        stringResource(R.string.reminder_target_checklist, targetChecklist.name)
    } else {
        stringResource(
            R.string.reminder_target_item,
            targetItem.label,
            targetChecklist.name
        )
    }
    val onlyIfUncheckedTitle = stringResource(
        if (targetItem == null) {
            R.string.reminder_only_if_unchecked_checklist_title
        } else {
            R.string.reminder_only_if_unchecked_item_title
        }
    )

    val legacyReminderForMigration = if (initialLiveConfig.isFromLegacyReminder) existingReminder else null

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = isDirectInputMode || isEmojiInputFocused,
        confirmEnabled = isConfirmEnabled,
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = modalTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.primaryContainer.copy(alpha = 0.72f)
            ) {
                Text(
                    text = targetLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            if (targetItem != null) {
                Spacer(modifier = Modifier.height(12.dp))
                LiquidTabBar(
                    labels = listOf(
                        stringResource(R.string.item_modal_tab_reminder),
                        stringResource(R.string.item_modal_tab_live_update),
                        stringResource(R.string.item_modal_tab_auto_restore),
                    ),
                    selectedIndex = effectiveTab.tabIndex,
                    onSelect = { newTabIndex ->
                        val nextTab = ItemScheduleTab.fromTabIndex(newTabIndex)
                        if (nextTab != effectiveTab) {
                            if (isDirectInputMode) {
                                val resolved = resolveSmartTime(smartTimeState)
                                if (resolved != null) {
                                    liveWheelTimeRef.syncStartTime(effectiveTab, resolved.first, resolved.second)
                                    applyWheelTimeToState(
                                        tab = effectiveTab,
                                        hour = resolved.first,
                                        minute = resolved.second,
                                        markCustomEnd = effectiveTab == ItemScheduleTab.LIVE_UPDATE,
                                    )
                                }
                                smartTimeState = SmartTimeInputState()
                                isDirectInputMode = false
                                onExpectImeChange(false)
                                onPrimaryInputFocusedChange(false)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            } else {
                                val (wheelH, wheelM) = liveWheelTimeRef.readStartTime(effectiveTab)
                                applyWheelTimeToState(effectiveTab, wheelH, wheelM)
                            }
                            if (effectiveTab == ItemScheduleTab.REMINDER && !hasCustomizedWindowEnd) {
                                val (latestRemH, latestRemM) = liveWheelTimeRef.readStartTime(ItemScheduleTab.REMINDER)
                                val defaultEnd = (latestRemH * 60 + latestRemM + 60) % LiveSessionWindowMath.MINUTES_PER_DAY
                                val nextEndH = defaultEnd / 60
                                val nextEndM = defaultEnd % 60
                                windowEndHour = nextEndH
                                windowEndMinute = nextEndM
                                liveWheelTimeRef.syncWindowEndTime(nextEndH, nextEndM)
                            }
                            if (isEmojiInputFocused) {
                                isEmojiInputFocused = false
                                onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                                onExpectImeChange(false)
                                onPrimaryInputFocusedChange(false)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                            activeTab = nextTab
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("item_schedule_mode_tabs")
                )
            }
            // 三頁固定高度標頭結尾間距，確保時鐘滾輪於切換分頁時垂直位置完全對齊不跳動
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(16.dp))
            ModalActionRow(
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                confirmLabel = stringResource(
                    when (effectiveTab) {
                        ItemScheduleTab.AUTO_RESTORE -> R.string.action_save_auto_restore
                        ItemScheduleTab.LIVE_UPDATE -> R.string.action_save_live_update
                        ItemScheduleTab.REMINDER -> R.string.action_save_reminder
                    }
                ),
                confirmEnabled = isConfirmEnabled,
                isDestructive = false,
                onFocusIndexChanged = onFocusIndexChanged,
                onCancel = { if (isOpen) onRequestClose(true) },
                onConfirm = {
                    if (isOpen) {
                        val (wheelHour, wheelMinute) = liveWheelTimeRef.readStartTime(effectiveTab)
                        var saveWheelHour = wheelHour
                        var saveWheelMinute = wheelMinute
                        if (isDirectInputMode && !(isLiveUpdateTab && liveAlwaysOn)) {
                            if (smartTimeState.hasAnyDigit) {
                                val resolved = resolveSmartTime(smartTimeState)
                                if (resolved != null) {
                                    saveWheelHour = resolved.first
                                    saveWheelMinute = resolved.second
                                    liveWheelTimeRef.syncStartTime(effectiveTab, resolved.first, resolved.second)
                                    applyWheelTimeToState(
                                        tab = effectiveTab,
                                        hour = resolved.first,
                                        minute = resolved.second,
                                        markCustomEnd = isLiveUpdateTab,
                                    )
                                } else {
                                    invalidShakeSignal++
                                    return@ModalActionRow
                                }
                            }
                            smartTimeState = SmartTimeInputState()
                            isDirectInputMode = false
                            onExpectImeChange(false)
                            onPrimaryInputFocusedChange(false)
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                        if (isEmojiInputFocused) {
                            isEmojiInputFocused = false
                            onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                            onExpectImeChange(false)
                            onPrimaryInputFocusedChange(false)
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }

                        when (effectiveTab) {
                            ItemScheduleTab.AUTO_RESTORE -> {
                                val itemId = targetItem?.id ?: return@ModalActionRow
                                onSaveReminder(
                                    targetChecklist.id,
                                    itemId,
                                    saveWheelHour,
                                    saveWheelMinute,
                                    arMask,
                                    false,
                                    ReminderEntity.KIND_AUTO_RESTORE,
                                    if ((arMask and ReminderFormatter.DAILY_MASK) == 0) arTargetDateEpochDay else null,
                                    false,
                                    null,
                                    null,
                                )
                            }

                            ItemScheduleTab.LIVE_UPDATE -> {
                                val itemId = targetItem?.id ?: return@ModalActionRow
                                val inheritedStartHour = remHour
                                val inheritedStartMinute = remMinute
                                val saveEndHour = saveWheelHour
                                val saveEndMinute = saveWheelMinute
                                val isValid = canSaveItemLiveSchedule(
                                    isAlwaysOn = liveAlwaysOn,
                                    startHour = inheritedStartHour,
                                    startMinute = inheritedStartMinute,
                                    windowEndHour = saveEndHour,
                                    windowEndMinute = saveEndMinute,
                                )
                                if (!isValid) {
                                    windowEndHour = saveEndHour
                                    windowEndMinute = saveEndMinute
                                    return@ModalActionRow
                                }
                                val saveWindowEndMinute = if (liveAlwaysOn) {
                                    null
                                } else {
                                    LiveSessionWindowMath.minuteOfDay(saveEndHour, saveEndMinute)
                                }
                                val saveEmoji = EmojiIconRenderer.sanitizeSingleEmoji(liveIconEmoji)
                                val saveRepeatMask = if (liveAlwaysOn) 0 else remMask
                                val saveTargetDate = if (!liveAlwaysOn && (remMask and ReminderFormatter.DAILY_MASK) == 0) {
                                    remTargetDateEpochDay
                                } else {
                                    null
                                }
                                withNotificationPermission(true) {
                                    onSaveLiveUpdateSchedule(
                                        targetChecklist.id,
                                        itemId,
                                        liveAlwaysOn,
                                        if (liveAlwaysOn) 0 else inheritedStartHour,
                                        if (liveAlwaysOn) 0 else inheritedStartMinute,
                                        saveRepeatMask,
                                        saveTargetDate,
                                        saveWindowEndMinute,
                                        saveEmoji,
                                        legacyReminderForMigration,
                                    )
                                }
                            }

                            ItemScheduleTab.REMINDER -> {
                                // 清點提醒分頁回歸純清點提醒（不附掛即時動態）
                                withNotificationPermission(true) {
                                    onSaveReminder(
                                        targetChecklist.id,
                                        targetItem?.id,
                                        saveWheelHour,
                                        saveWheelMinute,
                                        remMask,
                                        onlyIfUnchecked,
                                        ReminderEntity.KIND_REMINDER,
                                        if ((remMask and ReminderFormatter.DAILY_MASK) == 0) remTargetDateEpochDay else null,
                                        false,
                                        null,
                                        null,
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { _ ->
        ReminderConfigBody(
            sessionKey = sessionKey,
            selectedHour = selectedHour,
            selectedMinute = selectedMinute,
            repeatMask = repeatMask,
            onlyIfUnchecked = onlyIfUnchecked,
            hasExistingReminder = when (effectiveTab) {
                ItemScheduleTab.AUTO_RESTORE -> existingAutoRestore != null
                ItemScheduleTab.LIVE_UPDATE -> initialLiveConfig.hasExistingLiveUpdate
                ItemScheduleTab.REMINDER -> existingReminder != null
            },
            onlyIfUncheckedTitle = onlyIfUncheckedTitle,
            isDirectInputMode = isDirectInputMode,
            smartTimeState = smartTimeState,
            invalidShakeSignal = invalidShakeSignal,
            primaryFocus = primaryFocus,
            activeCancelSignal = activeCancelSignal,
            systemImeHideSignal = systemImeHideSignal,
            onHourChange = { h ->
                liveWheelTimeRef.updateStartHour(effectiveTab, h)
                when (effectiveTab) {
                    ItemScheduleTab.REMINDER -> remHour = h
                    ItemScheduleTab.LIVE_UPDATE -> {
                        windowEndHour = h
                        hasCustomizedWindowEnd = true
                    }
                    ItemScheduleTab.AUTO_RESTORE -> arHour = h
                }
            },
            onMinuteChange = { m ->
                liveWheelTimeRef.updateStartMinute(effectiveTab, m)
                when (effectiveTab) {
                    ItemScheduleTab.REMINDER -> remMinute = m
                    ItemScheduleTab.LIVE_UPDATE -> {
                        windowEndMinute = m
                        hasCustomizedWindowEnd = true
                    }
                    ItemScheduleTab.AUTO_RESTORE -> arMinute = m
                }
            },
            onSmartTimeStateChange = { smartTimeState = it },
            onRepeatMaskChange = { mask ->
                when (effectiveTab) {
                    ItemScheduleTab.REMINDER -> remMask = mask
                    ItemScheduleTab.LIVE_UPDATE -> Unit
                    ItemScheduleTab.AUTO_RESTORE -> arMask = mask
                }
            },
            onOnlyIfUncheckedChange = { onlyIfUnchecked = it },
            onEnterDirectInput = {
                isEmojiInputFocused = false
                isDirectInputMode = true
                onExpectImeChange(true)
                onPrimaryInputFocusedChange(true)
                runCatching {
                    primaryFocus.requestFocus()
                    keyboardController?.show()
                }
            },
            onExitDirectInput = { imeAlreadyDismissed ->
                isDirectInputMode = false
                if (!imeAlreadyDismissed) {
                    onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                    onExpectImeChange(false)
                    onPrimaryInputFocusedChange(false)
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
            },
            onDirectInputFocusChanged = { focused ->
                onPrimaryInputFocusedChange(focused)
                if (focused && isDirectInputMode) {
                    onExpectImeChange(true)
                    keyboardController?.show()
                }
            },
            onDeleteExisting = {
                if (!isOpen) return@ReminderConfigBody
                when (effectiveTab) {
                    ItemScheduleTab.AUTO_RESTORE -> {
                        val targetId = existingAutoRestore?.id ?: return@ReminderConfigBody
                        onDeleteReminder(targetId, ReminderEntity.KIND_AUTO_RESTORE)
                    }
                    ItemScheduleTab.LIVE_UPDATE -> {
                        val itemId = targetItem?.id ?: return@ReminderConfigBody
                        onDisableLiveUpdateSchedule(
                            targetChecklist.id,
                            itemId,
                            legacyReminderForMigration,
                        )
                    }
                    ItemScheduleTab.REMINDER -> {
                        val targetId = existingReminder?.id ?: return@ReminderConfigBody
                        onDeleteReminder(targetId, ReminderEntity.KIND_REMINDER)
                    }
                }
            },
            scheduleTab = effectiveTab,
            showQuickTimeOffsets = false,
            selectedTargetDateEpochDay = selectedTargetDateEpochDay,
            onTargetDateEpochDayChange = { epochDay ->
                when (effectiveTab) {
                    ItemScheduleTab.REMINDER -> remTargetDateEpochDay = epochDay
                    ItemScheduleTab.LIVE_UPDATE -> Unit
                    ItemScheduleTab.AUTO_RESTORE -> arTargetDateEpochDay = epochDay
                }
            },
            onOpenDatePicker = {
                val captureTab = effectiveTab
                onOpenDatePicker(selectedTargetDateEpochDay) { chosenEpochDay ->
                    val (curHour, curMinute) = liveWheelTimeRef.readStartTime(captureTab)
                    val resolved = ReminderScheduler.resolveScheduledDateAndTrigger(
                        hour = curHour,
                        minute = curMinute,
                        repeatDaysBitmask = 0,
                        targetDateEpochDay = chosenEpochDay
                    )
                    val effectiveEpochDay = resolved.targetDateEpochDay ?: chosenEpochDay
                    when (captureTab) {
                        ItemScheduleTab.REMINDER -> {
                            remMask = 0
                            remTargetDateEpochDay = effectiveEpochDay
                        }
                        ItemScheduleTab.LIVE_UPDATE -> Unit
                        ItemScheduleTab.AUTO_RESTORE -> {
                            arMask = 0
                            arTargetDateEpochDay = effectiveEpochDay
                        }
                    }
                }
            },
            liveAlwaysOn = liveAlwaysOn,
            inheritedStartHour = remHour,
            inheritedStartMinute = remMinute,
            onToggleLiveAlwaysOn = { enabled ->
                liveAlwaysOn = enabled
                if (enabled) {
                    if (isDirectInputMode) {
                        smartTimeState = SmartTimeInputState()
                        isDirectInputMode = false
                        onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                        onExpectImeChange(false)
                        onPrimaryInputFocusedChange(false)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                } else if (!hasCustomizedWindowEnd) {
                    val defaultEnd = (remHour * 60 + remMinute + 60) % LiveSessionWindowMath.MINUTES_PER_DAY
                    val nextEndH = defaultEnd / 60
                    val nextEndM = defaultEnd % 60
                    windowEndHour = nextEndH
                    windowEndMinute = nextEndM
                    liveWheelTimeRef.syncWindowEndTime(nextEndH, nextEndM)
                }
            },
            liveIconEmoji = liveIconEmoji,
            onLiveIconEmojiChange = { normalized ->
                liveIconEmoji = normalized
            },
            onEmojiInputFocusChanged = { focused ->
                if (focused) {
                    if (isDirectInputMode) {
                        resolveSmartTime(smartTimeState)?.let { (eh, em) ->
                            liveWheelTimeRef.syncWindowEndTime(eh, em)
                            windowEndHour = eh
                            windowEndMinute = em
                            hasCustomizedWindowEnd = true
                        }
                        smartTimeState = SmartTimeInputState()
                        isDirectInputMode = false
                    }
                    isEmojiInputFocused = true
                    onExpectImeChange(true)
                    onPrimaryInputFocusedChange(true)
                    keyboardController?.show()
                } else if (isEmojiInputFocused) {
                    isEmojiInputFocused = false
                    if (!isDirectInputMode) {
                        onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                        onExpectImeChange(false)
                        onPrimaryInputFocusedChange(false)
                    }
                }
            },
            onLiveHourTick = { h ->
                liveWheelTimeRef.updateStartHour(effectiveTab, h)
                if (effectiveTab == ItemScheduleTab.LIVE_UPDATE) {
                    hasCustomizedWindowEnd = true
                }
            },
            onLiveMinuteTick = { m ->
                liveWheelTimeRef.updateStartMinute(effectiveTab, m)
                if (effectiveTab == ItemScheduleTab.LIVE_UPDATE) {
                    hasCustomizedWindowEnd = true
                }
            },
            reliabilityContent = {
                if (reliabilityStatus.hasIssueForMode(isAutoRestoreMode)) {
                    Spacer(modifier = Modifier.height(12.dp))
                }
                ReminderReliabilityInlineBanner(
                    status = reliabilityStatus,
                    isAutoRestoreMode = isAutoRestoreMode
                )
            },
        )
    }
}

