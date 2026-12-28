package com.example.totalcheck.ui.main

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.totalcheck.data.liveupdate.LiveSessionCoordinator
import com.example.totalcheck.data.liveupdate.LiveSessionStartStatus
import com.example.totalcheck.data.liveupdate.QuickAddNotificationManager
import com.example.totalcheck.data.liveupdate.QuickAddSyncOutcome
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.FullChecklistTransferPayload
import com.example.totalcheck.data.parser.ParsedItemDraft
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppPreferencesSnapshot
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.LiveProgressBarStyle
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.data.preferences.QuickAddNotificationSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.preferences.VoiceInputMode
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.repository.AppBackupDbImportResult
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.FullChecklistImportOutcome
import com.example.totalcheck.data.repository.MigratedItemUndoSnapshot
import com.example.totalcheck.data.repository.ReminderLongPressResult
import com.example.totalcheck.data.repository.UpsertReminderResult
import com.example.totalcheck.data.widget.WidgetSyncManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

// ---- Fine-grained immutable domain state slices ----

@Immutable
data class MainThemeState(
    val themeConfig: ThemeConfig? = null,
    val isDarkMode: Boolean = true,
    val useDynamicColor: Boolean = false,
)

@Immutable
data class MainSettingsState(
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val hapticSettings: HapticSettings = HapticSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val voiceInputSettings: VoiceInputSettings = VoiceInputSettings(),
    val tagPool: List<TagDefinition> = emptyList(),
    val checklistTagPools: Map<Long, List<TagDefinition>> = emptyMap(),
    val checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig> = emptyMap(),
)

@Immutable
data class MainReminderState(
    val reminders: List<ReminderEntity> = emptyList(),
)

@Immutable
data class MainLiveUpdateState(
    val activeSessionsByChecklistId: Map<Long, ActiveLiveSessionRecord> = emptyMap(),
    val activeSessions: List<ActiveLiveSessionRecord> = emptyList(),
    val quickAddSettings: QuickAddNotificationSettings = QuickAddNotificationSettings(),
    val channelMode: LiveUpdateChannelMode = LiveUpdateChannelMode.AUTO,
    val checklistLiveProgressStyles: Map<Long, LiveProgressBarStyle> = emptyMap(),
    val checklistLiveIconEmojis: Map<Long, String> = emptyMap(),
)

sealed interface ManualLiveSessionStartOutcome {
    data object Started : ManualLiveSessionStartOutcome
    data object EmptyChecklist : ManualLiveSessionStartOutcome
    data object AlreadyCompleted : ManualLiveSessionStartOutcome
    data object Failed : ManualLiveSessionStartOutcome
}

// ---- Pure JVM injectable DI ports for MainViewModel ----

interface MainRepositoryPort {
    fun observeAllChecklists(): Flow<List<ChecklistEntity>>
    suspend fun getAllChecklists(): List<ChecklistEntity>
    fun observeAllItems(): Flow<List<CheckItemEntity>>
    suspend fun getAllItems(): List<CheckItemEntity>
    suspend fun getItemsByChecklist(checklistId: Long): List<CheckItemEntity>
    fun observeAllReminders(): Flow<List<ReminderEntity>>
    suspend fun getAllReminders(): List<ReminderEntity>

    suspend fun seedInitialDataIfNeeded()
    suspend fun addChecklist(name: String): Long
    suspend fun createChecklistWithItems(name: String, items: List<ParsedItemDraft>): Long
    suspend fun appendItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>): List<Long>
    suspend fun deleteItemsByIds(itemIds: List<Long>)
    suspend fun renameChecklist(id: Long, newName: String)
    suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity): DeletedChecklistDbSnapshot
    suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot)
    suspend fun reorderChecklists(orderedIds: List<Long>, currentChecklists: List<ChecklistEntity>)

    suspend fun addItem(checklistId: Long, label: String): Long
    suspend fun updateItemLabel(itemId: Long, newLabel: String)
    suspend fun updateItemTags(itemId: Long, serializedTags: String)
    suspend fun stripTagFromAllItems(tagToken: String, checklistId: Long? = null): Map<Long, String>
    suspend fun renameTagAcrossItems(oldTagToken: String, newTagToken: String, checklistId: Long? = null): Int
    suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>)
    suspend fun restoreItem(item: CheckItemEntity)
    suspend fun archiveItem(item: CheckItemEntity)
    suspend fun unarchiveItem(item: CheckItemEntity)
    suspend fun deleteItem(item: CheckItemEntity)
    suspend fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>,
    ): MigratedItemUndoSnapshot?
    suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot)
    suspend fun setItemChecked(itemId: Long, isChecked: Boolean)
    suspend fun resetChecklistItems(checklistId: Long): List<Long>
    suspend fun restoreCheckedStates(itemIds: List<Long>)
    suspend fun reorderChecklistItems(fullOrderedIds: List<Long>, currentItems: List<CheckItemEntity>)

    suspend fun upsertReminder(
        checklistId: Long,
        itemId: Long?,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        onlyIfUnchecked: Boolean,
        scheduleKind: String = ReminderEntity.KIND_REMINDER,
        targetDateEpochDay: Long? = null,
        liveUpdateEnabled: Boolean = false,
        windowEndMinuteOfDay: Int? = null,
        liveIconEmoji: String? = null,
    ): UpsertReminderResult
    suspend fun handleReminderLongPress(checklistId: Long, itemId: Long?): ReminderLongPressResult
    suspend fun undoReminderLongPress(result: ReminderLongPressResult)
    suspend fun deleteReminder(reminderId: Long)
    suspend fun saveLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long? = null,
        isAlwaysOn: Boolean = false,
        hour: Int = 0,
        minute: Int = 0,
        repeatDaysBitmask: Int = 0,
        targetDateEpochDay: Long? = null,
        windowEndMinuteOfDay: Int? = null,
        liveIconEmoji: String? = null,
    ): UpsertReminderResult = upsertReminder(
        checklistId = checklistId,
        itemId = itemId,
        hour = if (isAlwaysOn) 0 else hour,
        minute = if (isAlwaysOn) 0 else minute,
        repeatDaysBitmask = if (isAlwaysOn) 0 else repeatDaysBitmask,
        onlyIfUnchecked = true,
        scheduleKind = ReminderEntity.KIND_LIVE_UPDATE,
        targetDateEpochDay = if (isAlwaysOn) null else targetDateEpochDay,
        liveUpdateEnabled = true,
        windowEndMinuteOfDay = if (isAlwaysOn) null else windowEndMinuteOfDay,
        liveIconEmoji = liveIconEmoji,
    )
    suspend fun disableLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long? = null,
    ): ReminderEntity? = null

    suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
    ): FullChecklistImportOutcome
    suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult
    suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ): AppBackupDbImportResult
}

interface MainPreferencesPort {
    val themeConfig: Flow<ThemeConfig>
    val appLanguage: Flow<AppLanguage>
    val hapticSettings: Flow<HapticSettings>
    val soundSettings: Flow<SoundSettings>
    val voiceInputSettings: Flow<VoiceInputSettings>
    val tagPool: Flow<List<TagDefinition>>
    val checklistTagPools: Flow<Map<Long, List<TagDefinition>>>
    val checklistDisplayConfigs: Flow<Map<Long, ChecklistDisplayConfig>>
    val activeLiveSessions: Flow<List<ActiveLiveSessionRecord>>
    val quickAddNotificationSettings: Flow<QuickAddNotificationSettings>
    val liveUpdateChannelMode: Flow<LiveUpdateChannelMode>
    val checklistLiveProgressStyles: Flow<Map<Long, LiveProgressBarStyle>>
        get() = flowOf(emptyMap())
    val checklistLiveIconEmojis: Flow<Map<Long, String>>
        get() = flowOf(emptyMap())

    suspend fun setDarkMode(enabled: Boolean)
    suspend fun setUseDynamicColor(enabled: Boolean)
    suspend fun setCustomThemeColors(
        customPrimaryArgb: Int?,
        customTertiaryArgb: Int?,
        disableDynamicColor: Boolean,
    )
    suspend fun setAppLanguage(language: AppLanguage)
    suspend fun setHapticsMasterEnabled(enabled: Boolean)
    suspend fun setHapticsUiClicksEnabled(enabled: Boolean)
    suspend fun setHapticsListAndDragEnabled(enabled: Boolean)
    suspend fun setHapticsHoldAndWheelEnabled(enabled: Boolean)
    suspend fun setSoundsMasterEnabled(enabled: Boolean)
    suspend fun setSoundsUiClicksEnabled(enabled: Boolean)
    suspend fun setSoundsListAndDragEnabled(enabled: Boolean)
    suspend fun setSoundsHoldAndWheelEnabled(enabled: Boolean)
    suspend fun setVoiceInputMode(mode: VoiceInputMode)
    suspend fun setVoicePreferredService(componentFlattened: String?)
    suspend fun setQuickAddNotificationSettings(enabled: Boolean, checklistId: Long)
    suspend fun setLiveUpdateChannelMode(mode: LiveUpdateChannelMode)
    suspend fun setChecklistLiveProgressStyle(checklistId: Long, style: LiveProgressBarStyle) = Unit
    suspend fun setChecklistLiveIconEmoji(checklistId: Long, emoji: String?) = Unit

    suspend fun removeChecklistPreferencesAndReturn(
        checklistId: Long,
    ): Pair<List<TagDefinition>, ChecklistDisplayConfig?>
    suspend fun restoreChecklistPreferences(
        checklistId: Long,
        tagPool: List<TagDefinition>,
        displayConfig: ChecklistDisplayConfig?,
    )
    suspend fun setChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig)
    suspend fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String)

    suspend fun addOrUpdateTag(tag: TagDefinition)
    suspend fun addOrUpdateChecklistTag(checklistId: Long, tag: TagDefinition)
    suspend fun updateTagInPool(originalName: String, updatedTag: TagDefinition): Boolean
    suspend fun updateChecklistTagInPool(
        checklistId: Long,
        originalName: String,
        updatedTag: TagDefinition,
    ): Boolean
    suspend fun removeTag(tagName: String): Pair<TagDefinition?, Int>
    suspend fun removeChecklistTag(checklistId: Long, tagName: String): Pair<TagDefinition?, Int>
    suspend fun insertTagAt(tag: TagDefinition, index: Int)
    suspend fun insertChecklistTagAt(checklistId: Long, tag: TagDefinition, index: Int)
    suspend fun setChecklistTagPool(checklistId: Long, tags: List<TagDefinition>)
    suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>)

    suspend fun readAllPreferencesSnapshot(): AppPreferencesSnapshot
    suspend fun applyFullBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTags: List<TagDefinition>,
        checklistTagPools: Map<Long, List<TagDefinition>>,
        checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    )
    suspend fun applyMergedBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTagsToEnsure: List<TagDefinition>,
        addedChecklistTagPools: Map<Long, List<TagDefinition>>,
        addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    )
}

interface MainWidgetPort {
    fun onThemeChanged(newThemeConfig: ThemeConfig)
    fun notifyDataChanged()
}

interface MainNotificationPort {
    suspend fun sendTestReminderNotification(previewEntity: ReminderEntity): Boolean
}

interface MainLiveUpdatePort {
    suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long = LiveSessionCoordinator.DEFAULT_MANUAL_DURATION_MINUTES,
        iconEmoji: String? = null,
    ): LiveSessionStartStatus

    suspend fun stopSession(
        checklistId: Long,
        itemId: Long? = null,
    ): Boolean

    suspend fun evaluateAndStartIfInWindow(reminder: ReminderEntity): LiveSessionStartStatus

    suspend fun updateChecklistLiveIconEmoji(
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean = false

    suspend fun syncActiveSessionsNow()

    suspend fun syncActiveSessionsSilent() {
        syncActiveSessionsNow()
    }

    suspend fun syncQuickAddNotificationNow(): QuickAddSyncOutcome
}

object NoOpMainLiveUpdatePort : MainLiveUpdatePort {
    override suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long,
        iconEmoji: String?,
    ): LiveSessionStartStatus = LiveSessionStartStatus.STARTED

    override suspend fun stopSession(
        checklistId: Long,
        itemId: Long?,
    ): Boolean = false

    override suspend fun evaluateAndStartIfInWindow(
        reminder: ReminderEntity,
    ): LiveSessionStartStatus = LiveSessionStartStatus.INVALID_WINDOW

    override suspend fun updateChecklistLiveIconEmoji(
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean = false

    override suspend fun syncActiveSessionsNow() = Unit

    override suspend fun syncQuickAddNotificationNow(): QuickAddSyncOutcome = QuickAddSyncOutcome(
        isActive = false,
        boundChecklistId = null,
        didFallbackChecklist = false,
        didAutoDisable = false,
    )
}

// ---- Production Android Adapters ----

internal class AndroidMainRepositoryPort(
    private val delegate: ChecklistRepository,
) : MainRepositoryPort {
    override fun observeAllChecklists() = delegate.observeAllChecklists()
    override suspend fun getAllChecklists() = delegate.getAllChecklists()
    override fun observeAllItems() = delegate.observeAllItems()
    override suspend fun getAllItems() = delegate.getAllItems()
    override suspend fun getItemsByChecklist(checklistId: Long) = delegate.getItemsByChecklist(checklistId)
    override fun observeAllReminders() = delegate.observeAllReminders()
    override suspend fun getAllReminders() = delegate.getAllReminders()
    override suspend fun seedInitialDataIfNeeded() = delegate.seedInitialDataIfNeeded()
    override suspend fun addChecklist(name: String) = delegate.addChecklist(name)
    override suspend fun createChecklistWithItems(name: String, items: List<ParsedItemDraft>) =
        delegate.createChecklistWithItems(name, items)
    override suspend fun appendItemsToChecklist(checklistId: Long, items: List<ParsedItemDraft>) =
        delegate.appendItemsToChecklist(checklistId, items)
    override suspend fun deleteItemsByIds(itemIds: List<Long>) = delegate.deleteItemsByIds(itemIds)
    override suspend fun renameChecklist(id: Long, newName: String) = delegate.renameChecklist(id, newName)
    override suspend fun deleteChecklistWithSnapshot(checklist: ChecklistEntity) =
        delegate.deleteChecklistWithSnapshot(checklist)
    override suspend fun restoreChecklistWithSnapshot(snapshot: DeletedChecklistDbSnapshot) =
        delegate.restoreChecklistWithSnapshot(snapshot)
    override suspend fun reorderChecklists(orderedIds: List<Long>, currentChecklists: List<ChecklistEntity>) =
        delegate.reorderChecklists(orderedIds, currentChecklists)
    override suspend fun addItem(checklistId: Long, label: String) = delegate.addItem(checklistId, label)
    override suspend fun updateItemLabel(itemId: Long, newLabel: String) = delegate.updateItemLabel(itemId, newLabel)
    override suspend fun updateItemTags(itemId: Long, serializedTags: String) =
        delegate.updateItemTags(itemId, serializedTags)
    override suspend fun stripTagFromAllItems(tagToken: String, checklistId: Long?) =
        delegate.stripTagFromAllItems(tagToken, checklistId)
    override suspend fun renameTagAcrossItems(oldTagToken: String, newTagToken: String, checklistId: Long?) =
        delegate.renameTagAcrossItems(oldTagToken, newTagToken, checklistId)
    override suspend fun restoreItemTagsSnapshot(previousTagsByItemId: Map<Long, String>) =
        delegate.restoreItemTagsSnapshot(previousTagsByItemId)
    override suspend fun restoreItem(item: CheckItemEntity) = delegate.restoreItem(item)
    override suspend fun archiveItem(item: CheckItemEntity) = delegate.archiveItem(item)
    override suspend fun unarchiveItem(item: CheckItemEntity) = delegate.unarchiveItem(item)
    override suspend fun deleteItem(item: CheckItemEntity) = delegate.deleteItem(item)
    override suspend fun migrateItem(
        item: CheckItemEntity,
        targetChecklistId: Long,
        updatedLabel: String,
        allowedTargetTagTokens: Set<String>,
    ) = delegate.migrateItem(item, targetChecklistId, updatedLabel, allowedTargetTagTokens)
    override suspend fun undoMigrateItem(snapshot: MigratedItemUndoSnapshot) = delegate.undoMigrateItem(snapshot)
    override suspend fun setItemChecked(itemId: Long, isChecked: Boolean) = delegate.setItemChecked(itemId, isChecked)
    override suspend fun resetChecklistItems(checklistId: Long) = delegate.resetChecklistItems(checklistId)
    override suspend fun restoreCheckedStates(itemIds: List<Long>) = delegate.restoreCheckedStates(itemIds)
    override suspend fun reorderChecklistItems(fullOrderedIds: List<Long>, currentItems: List<CheckItemEntity>) =
        delegate.reorderChecklistItems(fullOrderedIds, currentItems)
    override suspend fun upsertReminder(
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
    ) = delegate.upsertReminder(
        checklistId = checklistId,
        itemId = itemId,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        onlyIfUnchecked = onlyIfUnchecked,
        scheduleKind = scheduleKind,
        targetDateEpochDay = targetDateEpochDay,
        liveUpdateEnabled = liveUpdateEnabled,
        windowEndMinuteOfDay = windowEndMinuteOfDay,
        liveIconEmoji = liveIconEmoji,
    )
    override suspend fun handleReminderLongPress(checklistId: Long, itemId: Long?) =
        delegate.handleReminderLongPress(checklistId, itemId)
    override suspend fun undoReminderLongPress(result: ReminderLongPressResult) =
        delegate.undoReminderLongPress(result)
    override suspend fun deleteReminder(reminderId: Long) = delegate.deleteReminder(reminderId)
    override suspend fun saveLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long?,
        isAlwaysOn: Boolean,
        hour: Int,
        minute: Int,
        repeatDaysBitmask: Int,
        targetDateEpochDay: Long?,
        windowEndMinuteOfDay: Int?,
        liveIconEmoji: String?,
    ) = delegate.saveLiveUpdateSchedule(
        checklistId = checklistId,
        itemId = itemId,
        isAlwaysOn = isAlwaysOn,
        hour = hour,
        minute = minute,
        repeatDaysBitmask = repeatDaysBitmask,
        targetDateEpochDay = targetDateEpochDay,
        windowEndMinuteOfDay = windowEndMinuteOfDay,
        liveIconEmoji = liveIconEmoji,
    )
    override suspend fun disableLiveUpdateSchedule(
        checklistId: Long,
        itemId: Long?,
    ) = delegate.disableLiveUpdateSchedule(
        checklistId = checklistId,
        itemId = itemId,
    )
    override suspend fun importFullChecklist(
        payload: FullChecklistTransferPayload,
        fallbackChecklistName: String,
    ) = delegate.importFullChecklist(payload, fallbackChecklistName)
    override suspend fun importAppBackupMerge(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ) = delegate.importAppBackupMerge(payload, fallbackChecklistName)
    override suspend fun importAppBackupOverwrite(
        payload: AppBackupPayload,
        fallbackChecklistName: String,
    ) = delegate.importAppBackupOverwrite(payload, fallbackChecklistName)
}

internal class AndroidMainPreferencesPort(
    private val delegate: UserPreferencesRepository,
) : MainPreferencesPort {
    override val themeConfig get() = delegate.themeConfig
    override val appLanguage get() = delegate.appLanguage
    override val hapticSettings get() = delegate.hapticSettings
    override val soundSettings get() = delegate.soundSettings
    override val voiceInputSettings get() = delegate.voiceInputSettings
    override val tagPool get() = delegate.tagPool
    override val checklistTagPools get() = delegate.checklistTagPools
    override val checklistDisplayConfigs get() = delegate.checklistDisplayConfigs
    override val activeLiveSessions get() = delegate.activeLiveSessions
    override val quickAddNotificationSettings get() = delegate.quickAddNotificationSettings
    override val liveUpdateChannelMode get() = delegate.liveUpdateChannelMode
    override val checklistLiveProgressStyles get() = delegate.checklistLiveProgressStyles
    override val checklistLiveIconEmojis get() = delegate.checklistLiveIconEmojis

    override suspend fun setDarkMode(enabled: Boolean) = delegate.setDarkMode(enabled)
    override suspend fun setUseDynamicColor(enabled: Boolean) = delegate.setUseDynamicColor(enabled)
    override suspend fun setCustomThemeColors(
        customPrimaryArgb: Int?,
        customTertiaryArgb: Int?,
        disableDynamicColor: Boolean,
    ) = delegate.setCustomThemeColors(customPrimaryArgb, customTertiaryArgb, disableDynamicColor)
    override suspend fun setAppLanguage(language: AppLanguage) = delegate.setAppLanguage(language)
    override suspend fun setHapticsMasterEnabled(enabled: Boolean) = delegate.setHapticsMasterEnabled(enabled)
    override suspend fun setHapticsUiClicksEnabled(enabled: Boolean) = delegate.setHapticsUiClicksEnabled(enabled)
    override suspend fun setHapticsListAndDragEnabled(enabled: Boolean) = delegate.setHapticsListAndDragEnabled(enabled)
    override suspend fun setHapticsHoldAndWheelEnabled(enabled: Boolean) = delegate.setHapticsHoldAndWheelEnabled(enabled)
    override suspend fun setSoundsMasterEnabled(enabled: Boolean) = delegate.setSoundsMasterEnabled(enabled)
    override suspend fun setSoundsUiClicksEnabled(enabled: Boolean) = delegate.setSoundsUiClicksEnabled(enabled)
    override suspend fun setSoundsListAndDragEnabled(enabled: Boolean) = delegate.setSoundsListAndDragEnabled(enabled)
    override suspend fun setSoundsHoldAndWheelEnabled(enabled: Boolean) = delegate.setSoundsHoldAndWheelEnabled(enabled)
    override suspend fun setVoiceInputMode(mode: VoiceInputMode) = delegate.setVoiceInputMode(mode)
    override suspend fun setVoicePreferredService(componentFlattened: String?) =
        delegate.setVoicePreferredService(componentFlattened)
    override suspend fun setQuickAddNotificationSettings(enabled: Boolean, checklistId: Long) =
        delegate.setQuickAddNotificationSettings(enabled, checklistId)
    override suspend fun setLiveUpdateChannelMode(mode: LiveUpdateChannelMode) =
        delegate.setLiveUpdateChannelMode(mode)
    override suspend fun setChecklistLiveProgressStyle(checklistId: Long, style: LiveProgressBarStyle) =
        delegate.setChecklistLiveProgressStyle(checklistId, style)
    override suspend fun setChecklistLiveIconEmoji(checklistId: Long, emoji: String?) =
        delegate.setChecklistLiveIconEmoji(checklistId, emoji)
    override suspend fun removeChecklistPreferencesAndReturn(checklistId: Long) =
        delegate.removeChecklistPreferencesAndReturn(checklistId)
    override suspend fun restoreChecklistPreferences(
        checklistId: Long,
        tagPool: List<TagDefinition>,
        displayConfig: ChecklistDisplayConfig?,
    ) = delegate.restoreChecklistPreferences(checklistId, tagPool, displayConfig)
    override suspend fun setChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig) =
        delegate.setChecklistDisplayConfig(checklistId, config)
    override suspend fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String) =
        delegate.updateChecklistQuickInputPlaceholder(checklistId, placeholder)
    override suspend fun addOrUpdateTag(tag: TagDefinition) = delegate.addOrUpdateTag(tag)
    override suspend fun addOrUpdateChecklistTag(checklistId: Long, tag: TagDefinition) =
        delegate.addOrUpdateChecklistTag(checklistId, tag)
    override suspend fun updateTagInPool(originalName: String, updatedTag: TagDefinition) =
        delegate.updateTagInPool(originalName, updatedTag)
    override suspend fun updateChecklistTagInPool(
        checklistId: Long,
        originalName: String,
        updatedTag: TagDefinition,
    ) = delegate.updateChecklistTagInPool(checklistId, originalName, updatedTag)
    override suspend fun removeTag(tagName: String) = delegate.removeTag(tagName)
    override suspend fun removeChecklistTag(checklistId: Long, tagName: String) =
        delegate.removeChecklistTag(checklistId, tagName)
    override suspend fun insertTagAt(tag: TagDefinition, index: Int) = delegate.insertTagAt(tag, index)
    override suspend fun insertChecklistTagAt(checklistId: Long, tag: TagDefinition, index: Int) =
        delegate.insertChecklistTagAt(checklistId, tag, index)
    override suspend fun setChecklistTagPool(checklistId: Long, tags: List<TagDefinition>) =
        delegate.setChecklistTagPool(checklistId, tags)
    override suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>) = delegate.ensureGlobalTagsExist(tags)
    override suspend fun readAllPreferencesSnapshot() = delegate.readAllPreferencesSnapshot()
    override suspend fun applyFullBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTags: List<TagDefinition>,
        checklistTagPools: Map<Long, List<TagDefinition>>,
        checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) = delegate.applyFullBackupPreferencesAtomically(
        backupPrefs = backupPrefs,
        globalTags = globalTags,
        checklistTagPools = checklistTagPools,
        checklistDisplayConfigs = checklistDisplayConfigs,
    )
    override suspend fun applyMergedBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTagsToEnsure: List<TagDefinition>,
        addedChecklistTagPools: Map<Long, List<TagDefinition>>,
        addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) = delegate.applyMergedBackupPreferencesAtomically(
        backupPrefs = backupPrefs,
        globalTagsToEnsure = globalTagsToEnsure,
        addedChecklistTagPools = addedChecklistTagPools,
        addedChecklistDisplayConfigs = addedChecklistDisplayConfigs,
    )
}

internal class AndroidMainWidgetPort(
    context: Context,
) : MainWidgetPort {
    private val appContext = context.applicationContext

    override fun onThemeChanged(newThemeConfig: ThemeConfig) {
        WidgetSyncManager.onThemeChanged(appContext, newThemeConfig)
    }

    override fun notifyDataChanged() {
        WidgetSyncManager.notifyDataChanged(appContext)
    }
}

internal class AndroidMainNotificationPort(
    context: Context,
) : MainNotificationPort {
    private val appContext = context.applicationContext

    override suspend fun sendTestReminderNotification(previewEntity: ReminderEntity): Boolean {
        return NotificationHelper.evaluateAndNotifyIfNeeded(
            context = appContext,
            reminder = previewEntity,
            isTestNotification = true,
        )
    }
}

internal class AndroidMainLiveUpdatePort(
    context: Context,
) : MainLiveUpdatePort {
    private val appContext = context.applicationContext

    override suspend fun startManualSession(
        checklistId: Long,
        durationMinutes: Long,
        iconEmoji: String?,
    ): LiveSessionStartStatus = LiveSessionCoordinator.startManualSession(
        context = appContext,
        checklistId = checklistId,
        durationMinutes = durationMinutes,
        iconEmoji = iconEmoji,
    )

    override suspend fun stopSession(
        checklistId: Long,
        itemId: Long?,
    ): Boolean = LiveSessionCoordinator.stopSession(
        context = appContext,
        checklistId = checklistId,
        itemId = itemId,
    )

    override suspend fun evaluateAndStartIfInWindow(
        reminder: ReminderEntity,
    ): LiveSessionStartStatus = LiveSessionCoordinator.evaluateAndStartIfInWindow(
        context = appContext,
        reminder = reminder,
    )

    override suspend fun updateChecklistLiveIconEmoji(
        checklistId: Long,
        iconEmoji: String?,
    ): Boolean = LiveSessionCoordinator.updateChecklistLiveIconEmoji(
        context = appContext,
        checklistId = checklistId,
        iconEmoji = iconEmoji,
    )

    override suspend fun syncActiveSessionsNow() {
        LiveSessionCoordinator.syncAllActiveSessionsNow(appContext)
    }

    override suspend fun syncActiveSessionsSilent() {
        LiveSessionCoordinator.syncAllActiveSessionsNow(appContext, silent = true)
    }

    override suspend fun syncQuickAddNotificationNow(): QuickAddSyncOutcome =
        QuickAddNotificationManager.syncNow(appContext)
}
