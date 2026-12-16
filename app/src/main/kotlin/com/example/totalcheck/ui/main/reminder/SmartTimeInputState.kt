package com.example.totalcheck.ui.main.reminder

import androidx.compose.runtime.Immutable

/**
 * 4 格時間直輸狀態機（零 Android 框架依賴，支援純 JVM 單元測試，並以 @Immutable 保障 Compose 可跳過性）。
 */
@Immutable
internal data class TimeSlotState(
    val digit: Char? = null,
    val isAutoZero: Boolean = false,
    val entrySeq: Int = 0
)

@Immutable
internal data class SmartTimeInputState(
    val slots: List<TimeSlotState> = List(4) { TimeSlotState() },
    val activeSlotIndex: Int = 0,
    val nextEntrySeq: Int = 1
) {
    val isComplete: Boolean
        get() = activeSlotIndex >= 4 && slots.all { it.digit != null }

    val hasAnyDigit: Boolean
        get() = slots.any { it.digit != null }
}

internal fun applySmartDigit(
    state: SmartTimeInputState,
    ch: Char
): Pair<SmartTimeInputState, Boolean> {
    if (ch !in '0'..'9' || state.activeSlotIndex >= 4) return state to false
    val seq = state.nextEntrySeq
    val nextSlots = state.slots.toMutableList()
    return when (state.activeSlotIndex) {
        0 -> {
            if (ch in '0'..'2') {
                nextSlots[0] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq)
                state.copy(slots = nextSlots, activeSlotIndex = 1, nextEntrySeq = seq + 1) to false
            } else {
                nextSlots[0] = TimeSlotState(digit = '0', isAutoZero = true, entrySeq = seq)
                nextSlots[1] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq + 1)
                state.copy(slots = nextSlots, activeSlotIndex = 2, nextEntrySeq = seq + 2) to false
            }
        }
        1 -> {
            val h1 = state.slots[0].digit
            if (h1 == '2' && ch !in '0'..'3') {
                state to true
            } else {
                nextSlots[1] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq)
                state.copy(slots = nextSlots, activeSlotIndex = 2, nextEntrySeq = seq + 1) to false
            }
        }
        2 -> {
            if (ch in '0'..'5') {
                nextSlots[2] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq)
                state.copy(slots = nextSlots, activeSlotIndex = 3, nextEntrySeq = seq + 1) to false
            } else {
                nextSlots[2] = TimeSlotState(digit = '0', isAutoZero = true, entrySeq = seq)
                nextSlots[3] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq + 1)
                state.copy(slots = nextSlots, activeSlotIndex = 4, nextEntrySeq = seq + 2) to false
            }
        }
        3 -> {
            nextSlots[3] = TimeSlotState(digit = ch, isAutoZero = false, entrySeq = seq)
            state.copy(slots = nextSlots, activeSlotIndex = 4, nextEntrySeq = seq + 1) to false
        }
        else -> state to false
    }
}

internal fun applySmartBackspace(state: SmartTimeInputState): SmartTimeInputState {
    val nextSlots = state.slots.toMutableList()
    return when (state.activeSlotIndex) {
        4 -> {
            if (nextSlots[2].isAutoZero) {
                nextSlots[2] = TimeSlotState()
                nextSlots[3] = TimeSlotState()
                state.copy(slots = nextSlots, activeSlotIndex = 2)
            } else {
                nextSlots[3] = TimeSlotState()
                state.copy(slots = nextSlots, activeSlotIndex = 3)
            }
        }
        3 -> {
            nextSlots[2] = TimeSlotState()
            state.copy(slots = nextSlots, activeSlotIndex = 2)
        }
        2 -> {
            if (nextSlots[0].isAutoZero) {
                nextSlots[0] = TimeSlotState()
                nextSlots[1] = TimeSlotState()
                state.copy(slots = nextSlots, activeSlotIndex = 0)
            } else {
                nextSlots[1] = TimeSlotState()
                state.copy(slots = nextSlots, activeSlotIndex = 1)
            }
        }
        1 -> {
            nextSlots[0] = TimeSlotState()
            state.copy(slots = nextSlots, activeSlotIndex = 0)
        }
        else -> state
    }
}

internal fun resolveSmartTime(state: SmartTimeInputState): Pair<Int, Int>? {
    if (!state.hasAnyDigit) return null
    val h1 = state.slots[0].digit
    val h2 = state.slots[1].digit
    val m1 = state.slots[2].digit
    val m2 = state.slots[3].digit
    val hour = when {
        h1 != null && h2 != null -> h1.digitToInt() * 10 + h2.digitToInt()
        h1 != null -> h1.digitToInt()
        else -> 0
    }
    val minute = when {
        m1 != null && m2 != null -> m1.digitToInt() * 10 + m2.digitToInt()
        m1 != null -> m1.digitToInt() * 10
        else -> 0
    }
    return if (hour in 0..23 && minute in 0..59) hour to minute else null
}
