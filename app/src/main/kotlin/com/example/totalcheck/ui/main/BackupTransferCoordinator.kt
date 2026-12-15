package com.example.totalcheck.ui.main

import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupCodec
import com.example.totalcheck.data.parser.AppBackupPayload
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.parser.ChecklistTransferCodec
import com.example.totalcheck.data.parser.ClipboardImportPayload
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.ThemeConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ClipboardImportOutcome {
    data object EmptyClipboard : ClipboardImportOutcome
    data class InvalidJson(val reason: String) : ClipboardImportOutcome
    data class AppendedItems(
        val checklistId: Long,
        val insertedItemIds: List<Long>,
        val count: Int,
    ) : ClipboardImportOutcome

    data class CreatedChecklistFromJson(
        val checklistId: Long,
        val checklistName: String,
        val activeItemCount: Int,
        val archivedItemCount: Int,
        val reminderCount: Int,
    ) : ClipboardImportOutcome
}

data class AppBackupImportOutcome(
    val checklistCount: Int,
    val activeItemCount: Int,
    val archivedItemCount: Int,
    val reminderCount: Int,
    val globalTagCount: Int,
    val isOverwrite: Boolean,
)

/**
 * Coordinates single-checklist Markdown/JSON export & clipboard import, plus full-app
 * JSON backup export and atomic overwrite/merge restore flows.
 */
internal class BackupTransferCoordinator(
    private val scope: CoroutineScope,
    private val overlayStore: OptimisticOverlayStore,
    private val repository: MainRepositoryPort,
    private val preferences: MainPreferencesPort,
    private val widgetPort: MainWidgetPort,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val checklists: StateFlow<List<ChecklistEntity>>,
    private val itemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>>,
    private val archivedItemsByChecklist: StateFlow<Map<Long, List<CheckItemEntity>>>,
    private val tagPool: StateFlow<List<TagDefinition>>,
    private val checklistTagPools: StateFlow<Map<Long, List<TagDefinition>>>,
    private val reminders: StateFlow<List<ReminderEntity>>,
    private val checklistDisplayConfigs: StateFlow<Map<Long, ChecklistDisplayConfig>>,
    private val onOverwriteResetState: () -> Unit,
    private val onThemeRestored: (ThemeConfig) -> Unit,
    private val onSelectAndScrollChecklist: (Long) -> Unit,
) {
    fun buildChecklistTextExport(checklistId: Long): String? {
        val checklist = checklists.value.firstOrNull { it.id == checklistId } ?: return null
        val activeItems = itemsByChecklist.value[checklistId].orEmpty()
        return ChecklistTransferCodec.buildItemsMarkdownText(
            checklistName = checklist.name,
            activeItems = activeItems,
        )
    }

    fun buildChecklistFullJsonExport(checklistId: Long): Pair<String, String>? {
        val checklist = checklists.value.firstOrNull { it.id == checklistId } ?: return null
        val activeItems = itemsByChecklist.value[checklistId].orEmpty()
        val archivedItems = archivedItemsByChecklist.value[checklistId].orEmpty()
        val checklistTags = checklistTagPools.value[checklistId].orEmpty()
        val globalTags = tagPool.value
        val checklistReminders = reminders.value.filter { it.checklistId == checklistId }
        val displayConfig = checklistDisplayConfigs.value[checklistId] ?: ChecklistDisplayConfig()
        val json = ChecklistTransferCodec.buildFullChecklistJson(
            checklist = checklist,
            allItems = activeItems + archivedItems,
            checklistTags = checklistTags,
            globalTagPool = globalTags,
            reminders = checklistReminders,
            displayConfig = displayConfig,
        )
        val fileName = ChecklistTransferCodec.suggestExportFileName(checklist.name)
        return fileName to json
    }

    fun importFromClipboardText(
        targetChecklistId: Long,
        rawText: String,
        fallbackChecklistName: String,
        onCompleted: (ClipboardImportOutcome) -> Unit,
    ) {
        scope.launch {
            when (val parsed = ChecklistTransferCodec.parseClipboardPayload(rawText)) {
                is ClipboardImportPayload.Empty -> {
                    onCompleted(ClipboardImportOutcome.EmptyClipboard)
                }

                is ClipboardImportPayload.InvalidJson -> {
                    onCompleted(ClipboardImportOutcome.InvalidJson(parsed.reason))
                }

                is ClipboardImportPayload.PlainTextItems -> {
                    val insertedIds = repository.appendItemsToChecklist(
                        checklistId = targetChecklistId,
                        items = parsed.items,
                    )
                    if (insertedIds.isEmpty()) {
                        onCompleted(ClipboardImportOutcome.EmptyClipboard)
                    } else {
                        onCompleted(
                            ClipboardImportOutcome.AppendedItems(
                                checklistId = targetChecklistId,
                                insertedItemIds = insertedIds,
                                count = insertedIds.size,
                            )
                        )
                    }
                }

                is ClipboardImportPayload.FullChecklistJson -> {
                    val payload = parsed.payload
                    val result = repository.importFullChecklist(
                        payload = payload,
                        fallbackChecklistName = fallbackChecklistName,
                    )
                    if (payload.checklistTags.isNotEmpty()) {
                        preferences.setChecklistTagPool(
                            checklistId = result.checklistId,
                            tags = payload.checklistTags.map { spec ->
                                TagDefinition(
                                    name = spec.name,
                                    iconKey = spec.iconKey,
                                    scope = TagScope.CHECKLIST,
                                )
                            },
                        )
                    }
                    if (payload.referencedGlobalTags.isNotEmpty()) {
                        preferences.ensureGlobalTagsExist(
                            payload.referencedGlobalTags.map { spec ->
                                TagDefinition(
                                    name = spec.name,
                                    iconKey = spec.iconKey,
                                    scope = TagScope.GLOBAL,
                                )
                            }
                        )
                    }
                    if (!payload.displayConfig.isDefault) {
                        preferences.setChecklistDisplayConfig(
                            checklistId = result.checklistId,
                            config = payload.displayConfig,
                        )
                        widgetPort.notifyDataChanged()
                    }
                    onSelectAndScrollChecklist(result.checklistId)
                    onCompleted(
                        ClipboardImportOutcome.CreatedChecklistFromJson(
                            checklistId = result.checklistId,
                            checklistName = result.checklistName,
                            activeItemCount = result.activeItemCount,
                            archivedItemCount = result.archivedItemCount,
                            reminderCount = result.reminderCount,
                        )
                    )
                }
            }
        }
    }

    fun undoBulkImportedItems(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        scope.launch {
            repository.deleteItemsByIds(itemIds)
        }
    }

    fun buildFullAppBackupExport(
        onBuilt: (fileName: String, json: String) -> Unit,
    ) {
        scope.launch {
            val (fileName, json) = withContext(ioDispatcher) {
                val allChecklists = repository.getAllChecklists()
                val allItems = repository.getAllItems()
                val allReminders = repository.getAllReminders()
                val snapshot = preferences.readAllPreferencesSnapshot()
                val builtJson = AppBackupCodec.buildAppBackupJson(
                    preferences = AppBackupPreferences(
                        isDarkMode = snapshot.themeConfig.isDarkMode,
                        useDynamicColor = snapshot.themeConfig.useDynamicColor,
                        appLanguage = snapshot.appLanguage,
                        haptics = snapshot.hapticSettings,
                        sounds = snapshot.soundSettings,
                        customPrimaryArgb = snapshot.themeConfig.customPrimaryArgb,
                        customTertiaryArgb = snapshot.themeConfig.customTertiaryArgb,
                    ),
                    globalTags = snapshot.globalTags,
                    checklists = allChecklists,
                    allItems = allItems,
                    allReminders = allReminders,
                    checklistTagPools = snapshot.checklistTagPools,
                    checklistDisplayConfigs = snapshot.checklistDisplayConfigs,
                )
                AppBackupCodec.suggestBackupFileName() to builtJson
            }
            onBuilt(fileName, json)
        }
    }

    fun applyAppBackup(
        payload: AppBackupPayload,
        overwriteExisting: Boolean,
        applyPreferences: Boolean,
        fallbackChecklistName: String,
        onCompleted: (Result<AppBackupImportOutcome>) -> Unit,
    ) {
        overlayStore.enqueueMutation {
            val result = runCatching {
                withContext(ioDispatcher) {
                    val globalTagDefs = payload.globalTags.map { spec ->
                        TagDefinition(
                            name = spec.name,
                            iconKey = spec.iconKey,
                            scope = TagScope.GLOBAL,
                        )
                    }
                    if (overwriteExisting) {
                        onOverwriteResetState()

                        val dbResult = repository.importAppBackupOverwrite(
                            payload = payload,
                            fallbackChecklistName = fallbackChecklistName,
                        )

                        val checklistTagPoolMap = LinkedHashMap<Long, List<TagDefinition>>()
                        val checklistDisplayConfigMap = LinkedHashMap<Long, ChecklistDisplayConfig>()
                        for (imported in dbResult.importedChecklists) {
                            if (imported.entry.checklistTags.isNotEmpty()) {
                                checklistTagPoolMap[imported.checklistId] = imported.entry.checklistTags.map { spec ->
                                    TagDefinition(
                                        name = spec.name,
                                        iconKey = spec.iconKey,
                                        scope = TagScope.CHECKLIST,
                                    )
                                }
                            }
                            val cleanDisplay = imported.entry.displayConfig.normalized()
                            if (!cleanDisplay.isDefault) {
                                checklistDisplayConfigMap[imported.checklistId] = cleanDisplay
                            }
                        }
                        preferences.applyFullBackupPreferencesAtomically(
                            backupPrefs = payload.preferences,
                            globalTags = globalTagDefs,
                            checklistTagPools = checklistTagPoolMap,
                            checklistDisplayConfigs = checklistDisplayConfigMap,
                        )

                        payload.preferences?.let { backupPrefs ->
                            val nextTheme = ThemeConfig(
                                isDarkMode = backupPrefs.isDarkMode,
                                useDynamicColor = backupPrefs.useDynamicColor,
                                customPrimaryArgb = backupPrefs.customPrimaryArgb,
                                customTertiaryArgb = backupPrefs.customTertiaryArgb,
                            )
                            onThemeRestored(nextTheme)
                            widgetPort.onThemeChanged(nextTheme)
                        }
                        widgetPort.notifyDataChanged()

                        val targetChecklistId = dbResult.importedChecklists.firstOrNull()?.checklistId
                            ?: repository.getAllChecklists().firstOrNull()?.id
                        if (targetChecklistId != null) {
                            onSelectAndScrollChecklist(targetChecklistId)
                        }

                        AppBackupImportOutcome(
                            checklistCount = dbResult.importedChecklists.size,
                            activeItemCount = dbResult.activeItemCount,
                            archivedItemCount = dbResult.archivedItemCount,
                            reminderCount = dbResult.reminderCount,
                            globalTagCount = globalTagDefs.size,
                            isOverwrite = true,
                        )
                    } else {
                        val dbResult = repository.importAppBackupMerge(
                            payload = payload,
                            fallbackChecklistName = fallbackChecklistName,
                        )
                        val addedTagPoolMap = LinkedHashMap<Long, List<TagDefinition>>()
                        val addedDisplayConfigMap = LinkedHashMap<Long, ChecklistDisplayConfig>()
                        for (imported in dbResult.importedChecklists) {
                            if (imported.entry.checklistTags.isNotEmpty()) {
                                addedTagPoolMap[imported.checklistId] = imported.entry.checklistTags.map { spec ->
                                    TagDefinition(
                                        name = spec.name,
                                        iconKey = spec.iconKey,
                                        scope = TagScope.CHECKLIST,
                                    )
                                }
                            }
                            val cleanDisplay = imported.entry.displayConfig.normalized()
                            if (!cleanDisplay.isDefault) {
                                addedDisplayConfigMap[imported.checklistId] = cleanDisplay
                            }
                        }
                        preferences.applyMergedBackupPreferencesAtomically(
                            backupPrefs = if (applyPreferences) payload.preferences else null,
                            globalTagsToEnsure = globalTagDefs,
                            addedChecklistTagPools = addedTagPoolMap,
                            addedChecklistDisplayConfigs = addedDisplayConfigMap,
                        )
                        if (applyPreferences) {
                            payload.preferences?.let { backupPrefs ->
                                val nextTheme = ThemeConfig(
                                    isDarkMode = backupPrefs.isDarkMode,
                                    useDynamicColor = backupPrefs.useDynamicColor,
                                    customPrimaryArgb = backupPrefs.customPrimaryArgb,
                                    customTertiaryArgb = backupPrefs.customTertiaryArgb,
                                )
                                onThemeRestored(nextTheme)
                                widgetPort.onThemeChanged(nextTheme)
                            }
                        }
                        widgetPort.notifyDataChanged()
                        val firstImportedId = dbResult.importedChecklists.firstOrNull()?.checklistId
                        if (firstImportedId != null) {
                            onSelectAndScrollChecklist(firstImportedId)
                        }

                        AppBackupImportOutcome(
                            checklistCount = dbResult.importedChecklists.size,
                            activeItemCount = dbResult.activeItemCount,
                            archivedItemCount = dbResult.archivedItemCount,
                            reminderCount = dbResult.reminderCount,
                            globalTagCount = globalTagDefs.size,
                            isOverwrite = false,
                        )
                    }
                }
            }
            if (result.exceptionOrNull() is CancellationException) {
                throw result.exceptionOrNull()!!
            }
            onCompleted(result)
        }
    }
}
