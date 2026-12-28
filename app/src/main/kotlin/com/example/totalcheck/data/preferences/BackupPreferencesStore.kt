package com.example.totalcheck.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.widget.WidgetSyncManager
import kotlinx.coroutines.flow.first

internal object UserPreferencesKeys {
    const val WIDGET_SELECTED_PREFIX = "widget_selected_checklist_"
    const val WIDGET_SHOW_UNCHECKED_PREFIX = "widget_show_unchecked_"

    val KEY_IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
    val KEY_USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
    val KEY_CUSTOM_PRIMARY_ARGB = intPreferencesKey("custom_primary_argb")
    val KEY_CUSTOM_TERTIARY_ARGB = intPreferencesKey("custom_tertiary_argb")
    val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
    val KEY_HAPTICS_MASTER_ENABLED = booleanPreferencesKey("haptics_master_enabled")
    val KEY_HAPTICS_UI_CLICKS_ENABLED = booleanPreferencesKey("haptics_ui_clicks_enabled")
    val KEY_HAPTICS_LIST_AND_DRAG_ENABLED = booleanPreferencesKey("haptics_list_and_drag_enabled")
    val KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED = booleanPreferencesKey("haptics_hold_and_wheel_enabled")
    val KEY_SOUNDS_MASTER_ENABLED = booleanPreferencesKey("sounds_master_enabled")
    val KEY_SOUNDS_UI_CLICKS_ENABLED = booleanPreferencesKey("sounds_ui_clicks_enabled")
    val KEY_SOUNDS_LIST_AND_DRAG_ENABLED = booleanPreferencesKey("sounds_list_and_drag_enabled")
    val KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED = booleanPreferencesKey("sounds_hold_and_wheel_enabled")
    val KEY_VOICE_INPUT_MODE = stringPreferencesKey("voice_input_mode")
    val KEY_VOICE_PREFERRED_SERVICE = stringPreferencesKey("voice_preferred_service")
    val KEY_TAG_POOL_JSON = stringPreferencesKey("tag_pool_json")
    val KEY_CHECKLIST_TAG_POOLS_JSON = stringPreferencesKey("checklist_tag_pools_json")
    val KEY_CHECKLIST_DISPLAY_CONFIGS_JSON = stringPreferencesKey("checklist_display_configs_json")
    val KEY_QUICK_ADD_NOTIF_ENABLED = booleanPreferencesKey("quick_add_notif_enabled")
    val KEY_QUICK_ADD_CHECKLIST_ID = longPreferencesKey("quick_add_checklist_id")
    val KEY_LIVE_UPDATE_CHANNEL_MODE = stringPreferencesKey("live_update_channel_mode")
    val KEY_ACTIVE_LIVE_SESSIONS_JSON = stringPreferencesKey("active_live_sessions_json")
    val KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON = stringPreferencesKey("checklist_live_progress_styles_json")
    val KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON = stringPreferencesKey("checklist_live_icon_emojis_json")

    fun keySelectedChecklist(appWidgetId: Int) =
        longPreferencesKey("$WIDGET_SELECTED_PREFIX$appWidgetId")

    fun keyShowUnchecked(appWidgetId: Int) =
        booleanPreferencesKey("$WIDGET_SHOW_UNCHECKED_PREFIX$appWidgetId")
}

internal class BackupPreferencesStore(
    private val appContext: Context,
    private val dataStore: DataStore<Preferences>,
) {
    suspend fun readAllPreferencesSnapshot(): AppPreferencesSnapshot {
        val prefs = dataStore.data.first()
        val theme = ThemeConfig(
            isDarkMode = prefs[UserPreferencesKeys.KEY_IS_DARK_MODE] ?: true,
            useDynamicColor = prefs[UserPreferencesKeys.KEY_USE_DYNAMIC_COLOR] ?: false,
            customPrimaryArgb = prefs[UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB],
            customTertiaryArgb = prefs[UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB],
        )
        val language = prefs[UserPreferencesKeys.KEY_APP_LANGUAGE]?.let { AppLanguage.fromStorageCode(it) }
            ?: AppLanguageManager.readCachedLanguage(appContext)
        val haptics = HapticSettings(
            masterEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
        val sounds = SoundSettings(
            masterEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
        val globalTags = TagCatalog.deserializeTagPool(
            rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
            scope = TagScope.GLOBAL,
            useDefaultSeedWhenMissing = true
        )
        val checklistTags = TagCatalog.deserializeChecklistTagsMap(
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON]
        )
        val displayConfigs = ChecklistDisplayConfig.deserializeMap(
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON]
        )
        return AppPreferencesSnapshot(
            themeConfig = theme,
            appLanguage = language,
            hapticSettings = haptics,
            soundSettings = sounds,
            globalTags = globalTags,
            checklistTagPools = checklistTags,
            checklistDisplayConfigs = displayConfigs
        )
    }

    suspend fun applyFullBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTags: List<TagDefinition>,
        checklistTagPools: Map<Long, List<TagDefinition>>,
        checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) {
        val normalizedGlobalTags = normalizeTagPool(globalTags, TagScope.GLOBAL)

        val cleanChecklistPools = LinkedHashMap<Long, List<TagDefinition>>()
        for ((checklistId, tags) in checklistTagPools) {
            if (checklistId <= 0L) continue
            val normalized = normalizeTagPool(tags, TagScope.CHECKLIST)
            if (normalized.isNotEmpty()) {
                cleanChecklistPools[checklistId] = normalized
            }
        }

        val cleanDisplayConfigs = LinkedHashMap<Long, ChecklistDisplayConfig>()
        for ((checklistId, config) in checklistDisplayConfigs) {
            if (checklistId <= 0L) continue
            val normalized = config.normalized()
            if (!normalized.isDefault) {
                cleanDisplayConfigs[checklistId] = normalized
            }
        }

        if (backupPrefs != null) {
            AppLanguageManager.writeCachedLanguage(appContext, backupPrefs.appLanguage)
        }
        dataStore.edit { prefs ->
            if (backupPrefs != null) {
                writeBackupPreferencesToPrefs(prefs, backupPrefs)
            }
            prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(normalizedGlobalTags)
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] =
                TagCatalog.serializeChecklistTagsMap(cleanChecklistPools)
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] =
                ChecklistDisplayConfig.serializeMap(cleanDisplayConfigs)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun applyMergedBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTagsToEnsure: List<TagDefinition>,
        addedChecklistTagPools: Map<Long, List<TagDefinition>>,
        addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) {
        if (backupPrefs != null) {
            AppLanguageManager.writeCachedLanguage(appContext, backupPrefs.appLanguage)
        }
        dataStore.edit { prefs ->
            if (globalTagsToEnsure.isNotEmpty()) {
                val current = TagCatalog.deserializeTagPool(
                    rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
                    scope = TagScope.GLOBAL,
                    useDefaultSeedWhenMissing = true
                ).toMutableList()
                val existingNames = current.mapTo(HashSet()) { it.name }
                var changed = false
                for (tag in globalTagsToEnsure) {
                    val cleanName = TagCatalog.sanitizeTagName(tag.name)
                    if (cleanName.isEmpty() || !existingNames.add(cleanName)) continue
                    current.add(
                        TagDefinition(
                            name = cleanName,
                            iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                            scope = TagScope.GLOBAL
                        )
                    )
                    changed = true
                }
                if (changed) {
                    prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(current)
                }
            }

            if (addedChecklistTagPools.isNotEmpty()) {
                val poolMap = TagCatalog.deserializeChecklistTagsMap(
                    prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON]
                ).toMutableMap()
                for ((checklistId, tags) in addedChecklistTagPools) {
                    if (checklistId <= 0L) continue
                    val normalized = normalizeTagPool(tags, TagScope.CHECKLIST)
                    if (normalized.isNotEmpty()) {
                        poolMap[checklistId] = normalized
                    }
                }
                prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] =
                    TagCatalog.serializeChecklistTagsMap(poolMap)
            }

            if (addedChecklistDisplayConfigs.isNotEmpty()) {
                val displayMap = ChecklistDisplayConfig.deserializeMap(
                    prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON]
                ).toMutableMap()
                for ((checklistId, config) in addedChecklistDisplayConfigs) {
                    if (checklistId <= 0L) continue
                    val normalized = config.normalized()
                    if (!normalized.isDefault) {
                        displayMap[checklistId] = normalized
                    }
                }
                prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] =
                    ChecklistDisplayConfig.serializeMap(displayMap)
            }

            if (backupPrefs != null) {
                writeBackupPreferencesToPrefs(prefs, backupPrefs)
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    private fun normalizeTagPool(tags: List<TagDefinition>, scope: TagScope): List<TagDefinition> {
        val normalized = ArrayList<TagDefinition>(tags.size)
        val seen = HashSet<String>(tags.size)
        for (tag in tags) {
            val cleanName = TagCatalog.sanitizeTagName(tag.name)
            if (cleanName.isEmpty() || !seen.add(cleanName)) continue
            normalized.add(
                TagDefinition(
                    name = cleanName,
                    iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                    scope = scope
                )
            )
        }
        return normalized
    }

    private fun writeBackupPreferencesToPrefs(
        prefs: MutablePreferences,
        backupPrefs: AppBackupPreferences
    ) {
        prefs[UserPreferencesKeys.KEY_IS_DARK_MODE] = backupPrefs.isDarkMode
        prefs[UserPreferencesKeys.KEY_USE_DYNAMIC_COLOR] = backupPrefs.useDynamicColor
        if (backupPrefs.customPrimaryArgb != null) {
            prefs[UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB] = backupPrefs.customPrimaryArgb
        } else {
            prefs.remove(UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB)
        }
        if (backupPrefs.customTertiaryArgb != null) {
            prefs[UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB] = backupPrefs.customTertiaryArgb
        } else {
            prefs.remove(UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB)
        }
        prefs[UserPreferencesKeys.KEY_APP_LANGUAGE] = backupPrefs.appLanguage.storageCode
        prefs[UserPreferencesKeys.KEY_HAPTICS_MASTER_ENABLED] = backupPrefs.haptics.masterEnabled
        prefs[UserPreferencesKeys.KEY_HAPTICS_UI_CLICKS_ENABLED] = backupPrefs.haptics.uiClicksEnabled
        prefs[UserPreferencesKeys.KEY_HAPTICS_LIST_AND_DRAG_ENABLED] = backupPrefs.haptics.listAndDragEnabled
        prefs[UserPreferencesKeys.KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] = backupPrefs.haptics.holdAndWheelEnabled
        prefs[UserPreferencesKeys.KEY_SOUNDS_MASTER_ENABLED] = backupPrefs.sounds.masterEnabled
        prefs[UserPreferencesKeys.KEY_SOUNDS_UI_CLICKS_ENABLED] = backupPrefs.sounds.uiClicksEnabled
        prefs[UserPreferencesKeys.KEY_SOUNDS_LIST_AND_DRAG_ENABLED] = backupPrefs.sounds.listAndDragEnabled
        prefs[UserPreferencesKeys.KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] = backupPrefs.sounds.holdAndWheelEnabled
    }
}
