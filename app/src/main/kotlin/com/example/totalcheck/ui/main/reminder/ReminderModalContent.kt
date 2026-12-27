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
import java.time.LocalDate
import java.time.LocalTime
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.modal.ModalActionRow
import com.example.totalcheck.ui.main.modal.ModalPanelContainer

/**
 * 非 Compose State 之純 Kotlin 滾輪即時刻度參考容器（ADR-019）：
 * 承接提醒、自動復原與即時動態結束時間共 4 顆滾輪之滑動中即時刻度，寫入零 Recomposition，
 * 並於使用者未停穩前點擊確認、切分頁、收合或開啟日期選擇器時即時提供最新時分。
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

    fun updateStartHour(isAutoRestoreMode: Boolean, hour: Int) {
        val normalized = Math.floorMod(hour, 24)
        if (isAutoRestoreMode) {
            arHour = normalized
        } else {
            remHour = normalized
        }
    }

    fun updateStartMinute(isAutoRestoreMode: Boolean, minute: Int) {
        val normalized = Math.floorMod(minute, 60)
        if (isAutoRestoreMode) {
            arMinute = normalized
        } else {
            remMinute = normalized
        }
    }

    fun syncStartTime(isAutoRestoreMode: Boolean, hour: Int, minute: Int) {
        updateStartHour(isAutoRestoreMode, hour)
        updateStartMinute(isAutoRestoreMode, minute)
    }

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

    fun readStartTime(isAutoRestoreMode: Boolean): Pair<Int, Int> {
        return if (isAutoRestoreMode) {
            arHour to arMinute
        } else {
            remHour to remMinute
        }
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

/**
 * 解析提醒設定彈窗 (UI-42) 開窗時的即時通知初始狀態:
 * 僅當既有排程為啟用中 (isEnabled == true) 之 KIND_REMINDER 才沿用 liveUpdateEnabled、
 * windowEndMinuteOfDay 與單項目 Emoji; 已停用舊排程一律重置為關閉並回退預設 +60 分鐘結束時間.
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
 * UI-42 提醒排程彈窗包裝（銜接 ReminderConfigContent 的 UI-43 3D 時間滾輪與 UI-44 時間快捷與週期列）。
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

    var activeTabIndex by remember(sessionKey) {
        mutableIntStateOf(
            if (targetItem != null && modalContent.initialScheduleKind == ReminderEntity.KIND_AUTO_RESTORE) {
                1
            } else {
                0
            }
        )
    }
    val isAutoRestoreMode = targetItem != null && activeTabIndex == 1
    val activeScheduleKind = if (isAutoRestoreMode) {
        ReminderEntity.KIND_AUTO_RESTORE
    } else {
        ReminderEntity.KIND_REMINDER
    }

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

    var remHour by remember(sessionKey) { mutableIntStateOf(initialRemTime.first) }
    var remMinute by remember(sessionKey) { mutableIntStateOf(initialRemTime.second) }
    var remMask by remember(sessionKey) {
        mutableIntStateOf(existingReminder?.repeatDaysBitmask ?: 0)
    }
    var remTargetDateEpochDay by remember(sessionKey) {
        val todayEpoch = LocalDate.now().toEpochDay()
        val initialDate = existingReminder
            ?.takeIf {
                it.isEnabled &&
                    (it.repeatDaysBitmask and ReminderFormatter.DAILY_MASK) == 0 &&
                    (it.targetDateEpochDay ?: Long.MIN_VALUE) >= todayEpoch
            }
            ?.targetDateEpochDay
        mutableStateOf(initialDate)
    }
    var onlyIfUnchecked by remember(sessionKey) {
        mutableStateOf(existingReminder?.onlyIfUnchecked ?: true)
    }

    var arHour by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.first) }
    var arMinute by remember(sessionKey) { mutableIntStateOf(initialAutoRestoreTime.second) }
    var arMask by remember(sessionKey) {
        mutableIntStateOf(existingAutoRestore?.repeatDaysBitmask ?: 0)
    }
    var arTargetDateEpochDay by remember(sessionKey) {
        val todayEpoch = LocalDate.now().toEpochDay()
        val initialDate = existingAutoRestore
            ?.takeIf {
                it.isEnabled &&
                    (it.repeatDaysBitmask and ReminderFormatter.DAILY_MASK) == 0 &&
                    (it.targetDateEpochDay ?: Long.MIN_VALUE) >= todayEpoch
            }
            ?.targetDateEpochDay
        mutableStateOf(initialDate)
    }

    val selectedHour = if (isAutoRestoreMode) arHour else remHour
    val selectedMinute = if (isAutoRestoreMode) arMinute else remMinute
    val repeatMask = if (isAutoRestoreMode) arMask else remMask
    val selectedTargetDateEpochDay = if (isAutoRestoreMode) {
        arTargetDateEpochDay
    } else {
        remTargetDateEpochDay
    }

    val isLiveUpdateEligible = !isAutoRestoreMode
    val showLiveEmojiPicker = targetItem != null && !isAutoRestoreMode
    val initialLiveConfig = remember(sessionKey) {
        resolveInitialReminderLiveConfig(
            existingReminder = existingReminder,
            initialStartHour = initialRemTime.first,
            initialStartMinute = initialRemTime.second,
            isItemScoped = targetItem != null,
        )
    }
    var liveUpdateEnabled by remember(sessionKey) {
        mutableStateOf(initialLiveConfig.liveUpdateEnabled)
    }
    var liveIconEmoji by remember(sessionKey) {
        mutableStateOf(initialLiveConfig.liveIconEmoji)
    }
    var isEmojiInputFocused by remember(sessionKey) { mutableStateOf(false) }
    val initialWindowEndMinute = initialLiveConfig.windowEndMinuteOfDay
    var windowEndHour by remember(sessionKey) { mutableIntStateOf(initialWindowEndMinute / 60) }
    var windowEndMinute by remember(sessionKey) { mutableIntStateOf(initialWindowEndMinute % 60) }
    var hasCustomizedWindowEnd by remember(sessionKey) {
        mutableStateOf(initialLiveConfig.hasCustomizedWindowEnd)
    }
    var isEndTimeExpanded by remember(sessionKey) { mutableStateOf(false) }
    val liveWheelTimeRef = remember(sessionKey) {
        ReminderLiveWheelTimeRef(
            remHour = initialRemTime.first,
            remMinute = initialRemTime.second,
            arHour = initialAutoRestoreTime.first,
            arMinute = initialAutoRestoreTime.second,
            windowEndHour = initialWindowEndMinute / 60,
            windowEndMinute = initialWindowEndMinute % 60,
        )
    }

    var isDirectInputMode by remember(sessionKey) { mutableStateOf(false) }
    var smartTimeState by remember(sessionKey) { mutableStateOf(SmartTimeInputState()) }
    var invalidShakeSignal by remember(sessionKey) { mutableIntStateOf(0) }
    var isEndDirectInputMode by remember(sessionKey) { mutableStateOf(false) }
    var endSmartTimeState by remember(sessionKey) { mutableStateOf(SmartTimeInputState()) }
    var endInvalidShakeSignal by remember(sessionKey) { mutableIntStateOf(0) }

    LaunchedEffect(activeCancelSignal, systemImeHideSignal) {
        if ((activeCancelSignal > 0 || systemImeHideSignal > 0) && isEmojiInputFocused) {
            isEmojiInputFocused = false
            focusManager.clearFocus()
        }
    }

    val activeWindowEndMinuteOfDay = LiveSessionWindowMath.minuteOfDay(windowEndHour, windowEndMinute)
    val isLiveWindowValid = !isLiveUpdateEligible ||
        !liveUpdateEnabled ||
        LiveSessionWindowMath.isValidWindow(
            startHour = remHour,
            startMinute = remMinute,
            windowEndMinuteOfDay = activeWindowEndMinuteOfDay,
        )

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

    val modalTitle = when {
        targetItem == null -> stringResource(R.string.dialog_reminder_checklist_title)
        isAutoRestoreMode -> stringResource(R.string.dialog_auto_restore_item_title)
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

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = isDirectInputMode || isEndDirectInputMode || isEmojiInputFocused,
        confirmEnabled = isLiveWindowValid,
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
                        stringResource(R.string.item_modal_tab_auto_restore)
                    ),
                    selectedIndex = activeTabIndex,
                    onSelect = { newTab ->
                        if (newTab != activeTabIndex) {
                            if (isDirectInputMode) {
                                val resolved = resolveSmartTime(smartTimeState)
                                if (resolved != null) {
                                    liveWheelTimeRef.syncStartTime(
                                        isAutoRestoreMode = isAutoRestoreMode,
                                        hour = resolved.first,
                                        minute = resolved.second,
                                    )
                                    if (isAutoRestoreMode) {
                                        arHour = resolved.first
                                        arMinute = resolved.second
                                    } else {
                                        remHour = resolved.first
                                        remMinute = resolved.second
                                    }
                                }
                                smartTimeState = SmartTimeInputState()
                                isDirectInputMode = false
                                onExpectImeChange(false)
                                onPrimaryInputFocusedChange(false)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            } else {
                                val (liveH, liveM) = liveWheelTimeRef.readStartTime(isAutoRestoreMode)
                                if (isAutoRestoreMode) {
                                    arHour = liveH
                                    arMinute = liveM
                                } else {
                                    remHour = liveH
                                    remMinute = liveM
                                }
                            }
                            if (isEndDirectInputMode) {
                                resolveSmartTime(endSmartTimeState)?.let { (eh, em) ->
                                    liveWheelTimeRef.syncWindowEndTime(eh, em)
                                    windowEndHour = eh
                                    windowEndMinute = em
                                    hasCustomizedWindowEnd = true
                                }
                                endSmartTimeState = SmartTimeInputState()
                                isEndDirectInputMode = false
                                onExpectImeChange(false)
                                onPrimaryInputFocusedChange(false)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            } else if (!isAutoRestoreMode) {
                                val (liveEndH, liveEndM) = liveWheelTimeRef.readWindowEndTime()
                                if (liveEndH != windowEndHour || liveEndM != windowEndMinute) {
                                    windowEndHour = liveEndH
                                    windowEndMinute = liveEndM
                                    hasCustomizedWindowEnd = true
                                }
                            }
                            if (isEmojiInputFocused) {
                                isEmojiInputFocused = false
                                onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                                onExpectImeChange(false)
                                onPrimaryInputFocusedChange(false)
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                            activeTabIndex = newTab
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("item_schedule_mode_tabs")
                )
            }
            if (reliabilityStatus.hasIssueForMode(isAutoRestoreMode)) {
                Spacer(modifier = Modifier.height(10.dp))
            }
            ReminderReliabilityInlineBanner(
                status = reliabilityStatus,
                isAutoRestoreMode = isAutoRestoreMode
            )
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(16.dp))
            ModalActionRow(
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                confirmLabel = stringResource(
                    if (isAutoRestoreMode) {
                        R.string.action_save_auto_restore
                    } else {
                        R.string.action_save_reminder
                    }
                ),
                confirmEnabled = isLiveWindowValid,
                isDestructive = false,
                onFocusIndexChanged = onFocusIndexChanged,
                onCancel = { if (isOpen) onRequestClose(true) },
                onConfirm = {
                    if (isOpen) {
                        val (liveStartHour, liveStartMinute) = liveWheelTimeRef.readStartTime(isAutoRestoreMode)
                        val (liveEndHour, liveEndMinute) = liveWheelTimeRef.readWindowEndTime()
                        var saveHour = liveStartHour
                        var saveMinute = liveStartMinute
                        var saveEndHour = liveEndHour
                        var saveEndMinute = liveEndMinute
                        if (isDirectInputMode) {
                            if (smartTimeState.hasAnyDigit) {
                                val resolved = resolveSmartTime(smartTimeState)
                                if (resolved != null) {
                                    saveHour = resolved.first
                                    saveMinute = resolved.second
                                    liveWheelTimeRef.syncStartTime(
                                        isAutoRestoreMode = isAutoRestoreMode,
                                        hour = resolved.first,
                                        minute = resolved.second,
                                    )
                                    if (isAutoRestoreMode) {
                                        arHour = resolved.first
                                        arMinute = resolved.second
                                    } else {
                                        remHour = resolved.first
                                        remMinute = resolved.second
                                    }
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
                        if (isEndDirectInputMode) {
                            if (endSmartTimeState.hasAnyDigit) {
                                val resolvedEnd = resolveSmartTime(endSmartTimeState)
                                if (resolvedEnd != null) {
                                    saveEndHour = resolvedEnd.first
                                    saveEndMinute = resolvedEnd.second
                                    liveWheelTimeRef.syncWindowEndTime(resolvedEnd.first, resolvedEnd.second)
                                    windowEndHour = resolvedEnd.first
                                    windowEndMinute = resolvedEnd.second
                                    hasCustomizedWindowEnd = true
                                } else {
                                    endInvalidShakeSignal++
                                    return@ModalActionRow
                                }
                            }
                            endSmartTimeState = SmartTimeInputState()
                            isEndDirectInputMode = false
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
                        val saveLiveUpdateEnabled = isLiveUpdateEligible && liveUpdateEnabled
                        val saveWindowEndMinute = if (saveLiveUpdateEnabled) {
                            LiveSessionWindowMath.minuteOfDay(saveEndHour, saveEndMinute)
                        } else {
                            null
                        }
                        val saveLiveIconEmoji = if (targetItem != null && saveLiveUpdateEnabled) {
                            EmojiIconRenderer.sanitizeSingleEmoji(liveIconEmoji)
                        } else {
                            null
                        }
                        if (saveLiveUpdateEnabled && !LiveSessionWindowMath.isValidWindow(saveHour, saveMinute, saveWindowEndMinute)) {
                            remHour = saveHour
                            remMinute = saveMinute
                            windowEndHour = saveEndHour
                            windowEndMinute = saveEndMinute
                            return@ModalActionRow
                        }
                        if (isAutoRestoreMode) {
                            onSaveReminder(
                                targetChecklist.id,
                                targetItem.id,
                                saveHour,
                                saveMinute,
                                arMask,
                                false,
                                ReminderEntity.KIND_AUTO_RESTORE,
                                if ((arMask and ReminderFormatter.DAILY_MASK) == 0) arTargetDateEpochDay else null,
                                false,
                                null,
                                null,
                            )
                        } else {
                            withNotificationPermission(true) {
                                onSaveReminder(
                                    targetChecklist.id,
                                    targetItem?.id,
                                    saveHour,
                                    saveMinute,
                                    remMask,
                                    onlyIfUnchecked,
                                    ReminderEntity.KIND_REMINDER,
                                    if ((remMask and ReminderFormatter.DAILY_MASK) == 0) remTargetDateEpochDay else null,
                                    saveLiveUpdateEnabled,
                                    saveWindowEndMinute,
                                    saveLiveIconEmoji,
                                )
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
            hasExistingReminder = if (isAutoRestoreMode) {
                existingAutoRestore != null
            } else {
                existingReminder != null
            },
            onlyIfUncheckedTitle = onlyIfUncheckedTitle,
            isDirectInputMode = isDirectInputMode,
            smartTimeState = smartTimeState,
            invalidShakeSignal = invalidShakeSignal,
            primaryFocus = primaryFocus,
            activeCancelSignal = activeCancelSignal,
            systemImeHideSignal = systemImeHideSignal,
            onHourChange = { h ->
                liveWheelTimeRef.updateStartHour(isAutoRestoreMode, h)
                if (isAutoRestoreMode) arHour = h else remHour = h
            },
            onMinuteChange = { m ->
                liveWheelTimeRef.updateStartMinute(isAutoRestoreMode, m)
                if (isAutoRestoreMode) arMinute = m else remMinute = m
            },
            onSmartTimeStateChange = { smartTimeState = it },
            onRepeatMaskChange = { mask ->
                if (isAutoRestoreMode) arMask = mask else remMask = mask
            },
            onOnlyIfUncheckedChange = { onlyIfUnchecked = it },
            onEnterDirectInput = {
                if (isEndDirectInputMode) {
                    resolveSmartTime(endSmartTimeState)?.let { (eh, em) ->
                        liveWheelTimeRef.syncWindowEndTime(eh, em)
                        windowEndHour = eh
                        windowEndMinute = em
                        hasCustomizedWindowEnd = true
                    }
                    endSmartTimeState = SmartTimeInputState()
                    isEndDirectInputMode = false
                }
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
                val targetId = if (isAutoRestoreMode) {
                    existingAutoRestore?.id
                } else {
                    existingReminder?.id
                } ?: return@ReminderConfigBody
                if (isOpen) onDeleteReminder(targetId, activeScheduleKind)
            },
            isAutoRestoreMode = isAutoRestoreMode,
            selectedTargetDateEpochDay = selectedTargetDateEpochDay,
            onTargetDateEpochDayChange = { epochDay ->
                if (isAutoRestoreMode) {
                    arTargetDateEpochDay = epochDay
                } else {
                    remTargetDateEpochDay = epochDay
                }
            },
            onOpenDatePicker = {
                val captureAutoRestore = isAutoRestoreMode
                onOpenDatePicker(selectedTargetDateEpochDay) { chosenEpochDay ->
                    val (curHour, curMinute) = liveWheelTimeRef.readStartTime(captureAutoRestore)
                    val resolved = ReminderScheduler.resolveScheduledDateAndTrigger(
                        hour = curHour,
                        minute = curMinute,
                        repeatDaysBitmask = 0,
                        targetDateEpochDay = chosenEpochDay
                    )
                    val effectiveEpochDay = resolved.targetDateEpochDay ?: chosenEpochDay
                    if (captureAutoRestore) {
                        arMask = 0
                        arTargetDateEpochDay = effectiveEpochDay
                    } else {
                        remMask = 0
                        remTargetDateEpochDay = effectiveEpochDay
                    }
                }
            },
            showLiveUpdateSection = isLiveUpdateEligible,
            liveUpdateEnabled = liveUpdateEnabled,
            windowEndHour = windowEndHour,
            windowEndMinute = windowEndMinute,
            isEndTimeExpanded = isEndTimeExpanded,
            isEndDirectInputMode = isEndDirectInputMode,
            endSmartTimeState = endSmartTimeState,
            endInvalidShakeSignal = endInvalidShakeSignal,
            onToggleLiveUpdate = { enabled ->
                liveUpdateEnabled = enabled
                if (enabled) {
                    if (!hasCustomizedWindowEnd) {
                        val (curRemH, curRemM) = liveWheelTimeRef.readStartTime(isAutoRestoreMode = false)
                        val defaultEnd = (curRemH * 60 + curRemM + 60) % LiveSessionWindowMath.MINUTES_PER_DAY
                        val nextEndH = defaultEnd / 60
                        val nextEndM = defaultEnd % 60
                        windowEndHour = nextEndH
                        windowEndMinute = nextEndM
                        liveWheelTimeRef.syncWindowEndTime(nextEndH, nextEndM)
                    }
                } else {
                    isEndTimeExpanded = false
                    if (isEndDirectInputMode || isEmojiInputFocused) {
                        endSmartTimeState = SmartTimeInputState()
                        isEndDirectInputMode = false
                        isEmojiInputFocused = false
                        onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                        onExpectImeChange(false)
                        onPrimaryInputFocusedChange(false)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                }
            },
            onToggleEndTimeExpanded = {
                if (isEndTimeExpanded && isEndDirectInputMode) {
                    resolveSmartTime(endSmartTimeState)?.let { (eh, em) ->
                        liveWheelTimeRef.syncWindowEndTime(eh, em)
                        windowEndHour = eh
                        windowEndMinute = em
                        hasCustomizedWindowEnd = true
                    }
                    endSmartTimeState = SmartTimeInputState()
                    isEndDirectInputMode = false
                    onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                    onExpectImeChange(false)
                    onPrimaryInputFocusedChange(false)
                    keyboardController?.hide()
                    focusManager.clearFocus()
                } else if (isEndTimeExpanded) {
                    val (liveEndH, liveEndM) = liveWheelTimeRef.readWindowEndTime()
                    if (liveEndH != windowEndHour || liveEndM != windowEndMinute) {
                        windowEndHour = liveEndH
                        windowEndMinute = liveEndM
                        hasCustomizedWindowEnd = true
                    }
                }
                if (isEmojiInputFocused) {
                    isEmojiInputFocused = false
                    onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                    onExpectImeChange(false)
                    onPrimaryInputFocusedChange(false)
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
                isEndTimeExpanded = !isEndTimeExpanded
            },
            onWindowEndHourChange = { h ->
                liveWheelTimeRef.updateWindowEndHour(h)
                windowEndHour = h
                hasCustomizedWindowEnd = true
            },
            onWindowEndMinuteChange = { m ->
                liveWheelTimeRef.updateWindowEndMinute(m)
                windowEndMinute = m
                hasCustomizedWindowEnd = true
            },
            onEndSmartTimeStateChange = { endSmartTimeState = it },
            onEnterEndDirectInput = {
                if (isDirectInputMode) {
                    resolveSmartTime(smartTimeState)?.let { (sh, sm) ->
                        liveWheelTimeRef.syncStartTime(isAutoRestoreMode = false, hour = sh, minute = sm)
                        remHour = sh
                        remMinute = sm
                    }
                    smartTimeState = SmartTimeInputState()
                    isDirectInputMode = false
                }
                isEmojiInputFocused = false
                isEndDirectInputMode = true
                onExpectImeChange(true)
                onPrimaryInputFocusedChange(true)
                runCatching {
                    primaryFocus.requestFocus()
                    keyboardController?.show()
                }
            },
            onExitEndDirectInput = { imeAlreadyDismissed ->
                isEndDirectInputMode = false
                if (!imeAlreadyDismissed) {
                    onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                    onExpectImeChange(false)
                    onPrimaryInputFocusedChange(false)
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
            },
            onEndDirectInputFocusChanged = { focused ->
                onPrimaryInputFocusedChange(focused)
                if (focused && isEndDirectInputMode) {
                    onExpectImeChange(true)
                    keyboardController?.show()
                }
            },
            showLiveEmojiPicker = showLiveEmojiPicker,
            liveIconEmoji = liveIconEmoji,
            onLiveIconEmojiChange = { normalized ->
                liveIconEmoji = normalized
            },
            onEmojiInputFocusChanged = { focused ->
                if (focused) {
                    if (isDirectInputMode) {
                        resolveSmartTime(smartTimeState)?.let { (sh, sm) ->
                            liveWheelTimeRef.syncStartTime(isAutoRestoreMode = false, hour = sh, minute = sm)
                            remHour = sh
                            remMinute = sm
                        }
                        smartTimeState = SmartTimeInputState()
                        isDirectInputMode = false
                    }
                    if (isEndDirectInputMode) {
                        resolveSmartTime(endSmartTimeState)?.let { (eh, em) ->
                            liveWheelTimeRef.syncWindowEndTime(eh, em)
                            windowEndHour = eh
                            windowEndMinute = em
                            hasCustomizedWindowEnd = true
                        }
                        endSmartTimeState = SmartTimeInputState()
                        isEndDirectInputMode = false
                    }
                    isEmojiInputFocused = true
                    onExpectImeChange(true)
                    onPrimaryInputFocusedChange(true)
                    keyboardController?.show()
                } else if (isEmojiInputFocused) {
                    isEmojiInputFocused = false
                    if (!isDirectInputMode && !isEndDirectInputMode) {
                        onLastImeHiddenUptimeChange(SystemClock.uptimeMillis())
                        onExpectImeChange(false)
                        onPrimaryInputFocusedChange(false)
                    }
                }
            },
            onLiveHourTick = { h ->
                liveWheelTimeRef.updateStartHour(isAutoRestoreMode, h)
            },
            onLiveMinuteTick = { m ->
                liveWheelTimeRef.updateStartMinute(isAutoRestoreMode, m)
            },
            onLiveWindowEndHourTick = { h ->
                liveWheelTimeRef.updateWindowEndHour(h)
            },
            onLiveWindowEndMinuteTick = { m ->
                liveWheelTimeRef.updateWindowEndMinute(m)
            },
        )
    }
}
