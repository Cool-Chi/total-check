package com.example.totalcheck.ui.main.modal

import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity

@Immutable
internal sealed interface ChecklistModalContent {
    data object CreateChecklist : ChecklistModalContent
    data class RenameChecklist(val checklist: ChecklistEntity) : ChecklistModalContent
    data class DeleteChecklistConfirm(
        val checklist: ChecklistEntity,
        val itemCount: Int
    ) : ChecklistModalContent
    data class ConfigureReminder(
        val checklist: ChecklistEntity,
        val item: CheckItemEntity? = null,
        val existingReminder: ReminderEntity? = null,
        val existingAutoRestore: ReminderEntity? = null,
        val existingLiveUpdate: ReminderEntity? = null,
        val initialScheduleKind: String = ReminderEntity.KIND_REMINDER,
    ) : ChecklistModalContent
    data class SelectChecklistLiveEmoji(
        val checklistId: Long,
        val checklistName: String,
        val currentEmoji: String?,
    ) : ChecklistModalContent
    data class ItemTagPicker(
        val item: CheckItemEntity,
        val checklistId: Long,
    ) : ChecklistModalContent
    data class SelectFilterTag(
        val activeTagToken: String?,
        val checklistId: Long,
    ) : ChecklistModalContent
    data class MigrateItem(
        val item: CheckItemEntity,
        val pendingLabel: String,
        val sourceChecklistId: Long,
    ) : ChecklistModalContent
    data class CustomizeThemeColors(
        val isDarkMode: Boolean,
        val useDynamicColor: Boolean,
        val initialPrimaryArgb: Int?,
        val initialTertiaryArgb: Int?,
    ) : ChecklistModalContent
    data object LiveUpdateDiagnostics : ChecklistModalContent
}
