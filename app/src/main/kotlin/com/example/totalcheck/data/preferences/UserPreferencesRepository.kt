package com.example.totalcheck.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.widget.WidgetSyncManager
import com.example.totalcheck.ui.main.TagCatalog
import com.example.totalcheck.ui.main.TagDefinition
import com.example.totalcheck.ui.main.TagScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences"
)

data class ThemeConfig(
    val isDarkMode: Boolean,
    val useDynamicColor: Boolean,
    val customPrimaryArgb: Int? = null,
    val customTertiaryArgb: Int? = null,
) {
    val hasCustomColors: Boolean
        get() = customPrimaryArgb != null || customTertiaryArgb != null
}

data class WidgetPreferences(
    val selectedChecklistId: Long? = null,
    val showUncheckedOnly: Boolean = false
)

@androidx.compose.runtime.Immutable
data class HapticSettings(
    val masterEnabled: Boolean = true,
    val uiClicksEnabled: Boolean = true,
    val listAndDragEnabled: Boolean = true,
    val holdAndWheelEnabled: Boolean = true
) {
    val effectiveUiClicks: Boolean get() = masterEnabled && uiClicksEnabled
    val effectiveListAndDrag: Boolean get() = masterEnabled && listAndDragEnabled
    val effectiveHoldAndWheel: Boolean get() = masterEnabled && holdAndWheelEnabled
}

@androidx.compose.runtime.Immutable
data class SoundSettings(
    val masterEnabled: Boolean = true,
    val uiClicksEnabled: Boolean = true,
    val listAndDragEnabled: Boolean = true,
    val holdAndWheelEnabled: Boolean = true
) {
    val effectiveUiClicks: Boolean get() = masterEnabled && uiClicksEnabled
    val effectiveListAndDrag: Boolean get() = masterEnabled && listAndDragEnabled
    val effectiveHoldAndWheel: Boolean get() = masterEnabled && holdAndWheelEnabled
}

enum class VoiceInputMode(val storageCode: String) {
    INLINE("inline"),
    SYSTEM_DIALOG("system_dialog");

    companion object {
        fun fromStorageCode(raw: String?): VoiceInputMode {
            val normalized = raw?.trim()?.lowercase()
            return entries.firstOrNull { it.storageCode == normalized } ?: INLINE
        }
    }
}

@androidx.compose.runtime.Immutable
data class VoiceInputSettings(
    val mode: VoiceInputMode = VoiceInputMode.INLINE,
    val preferredServiceComponent: String? = null
)

data class AppPreferencesSnapshot(
    val themeConfig: ThemeConfig,
    val appLanguage: AppLanguage,
    val hapticSettings: HapticSettings = HapticSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val globalTags: List<TagDefinition>,
    val checklistTagPools: Map<Long, List<TagDefinition>>,
    val checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>
)

class UserPreferencesRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.userPreferencesDataStore

    val themeConfig: Flow<ThemeConfig> = dataStore.data.map { prefs ->
        ThemeConfig(
            isDarkMode = prefs[KEY_IS_DARK_MODE] ?: true,
            useDynamicColor = prefs[KEY_USE_DYNAMIC_COLOR] ?: false,
            customPrimaryArgb = prefs[KEY_CUSTOM_PRIMARY_ARGB],
            customTertiaryArgb = prefs[KEY_CUSTOM_TERTIARY_ARGB],
        )
    }

    val isDarkMode: Flow<Boolean> = themeConfig.map { it.isDarkMode }

    val useDynamicColor: Flow<Boolean> = themeConfig.map { it.useDynamicColor }

    val appLanguage: Flow<AppLanguage> = dataStore.data.map { prefs ->
        val stored = prefs[KEY_APP_LANGUAGE]
        if (stored != null) {
            AppLanguage.fromStorageCode(stored)
        } else {
            AppLanguageManager.readCachedLanguage(appContext)
        }
    }

    /** 觸覺震動分組偏好（總開關＋介面點擊／列表與拖曳／長按蓄力與滾輪） */
    val hapticSettings: Flow<HapticSettings> = dataStore.data.map { prefs ->
        HapticSettings(
            masterEnabled = prefs[KEY_HAPTICS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[KEY_HAPTICS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[KEY_HAPTICS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
    }

    /** 操作音效分組偏好（預設開啟，完全跟隨系統音量且於系統靜音／震動模式自動靜音） */
    val soundSettings: Flow<SoundSettings> = dataStore.data.map { prefs ->
        SoundSettings(
            masterEnabled = prefs[KEY_SOUNDS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[KEY_SOUNDS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[KEY_SOUNDS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
    }

    /** 離線語音輸入偏好（原地即時／系統語音彈窗，以及手動指定之 RecognitionService 元件） */
    val voiceInputSettings: Flow<VoiceInputSettings> = dataStore.data.map { prefs ->
        VoiceInputSettings(
            mode = VoiceInputMode.fromStorageCode(prefs[KEY_VOICE_INPUT_MODE]),
            preferredServiceComponent = prefs[KEY_VOICE_PREFERRED_SERVICE]?.takeIf { it.isNotBlank() }
        )
    }

    /** 全域標籤池（跨清單共用，預設內建實心五角星「重要」標籤） */
    val tagPool: Flow<List<TagDefinition>> = dataStore.data.map { prefs ->
        TagCatalog.deserializeTagPool(
            rawJson = prefs[KEY_TAG_POOL_JSON],
            scope = TagScope.GLOBAL,
            useDefaultSeedWhenMissing = true
        )
    }

    /** 清單標籤池（依 checklistId 隔離，僅在該清單內生效） */
    val checklistTagPools: Flow<Map<Long, List<TagDefinition>>> = dataStore.data.map { prefs ->
        TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
    }

    /** 單一清單自訂顯示文字設定（狀態標籤、進度文案與底部輸入提示，依 checklistId 隔離） */
    val checklistDisplayConfigs: Flow<Map<Long, ChecklistDisplayConfig>> = dataStore.data.map { prefs ->
        ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
    }

    suspend fun addOrUpdateTag(tag: TagDefinition) {
        val cleanName = TagCatalog.sanitizeTagName(tag.name)
        if (cleanName.isEmpty()) return
        val normalized = tag.copy(
            name = cleanName,
            iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.GLOBAL
        )
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val existingIdx = current.indexOfFirst { it.name == cleanName }
            val updated = if (existingIdx >= 0) {
                current.toMutableList().apply { set(existingIdx, normalized) }
            } else {
                current + normalized
            }
            prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateTagInPool(
        originalName: String,
        updatedTag: TagDefinition
    ): Boolean {
        val cleanOriginal = TagCatalog.sanitizeTagName(originalName)
        val cleanNew = TagCatalog.sanitizeTagName(updatedTag.name)
        if (cleanOriginal.isEmpty() || cleanNew.isEmpty()) return false
        val normalized = updatedTag.copy(
            name = cleanNew,
            iconKey = updatedTag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.GLOBAL
        )
        var didUpdate = false
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val idx = current.indexOfFirst { it.name == cleanOriginal }
            if (idx < 0) return@edit
            if (cleanNew != cleanOriginal && current.any { it.name == cleanNew }) return@edit
            val updated = current.toMutableList().apply { set(idx, normalized) }
            prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
            didUpdate = true
        }
        if (didUpdate) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return didUpdate
    }

    suspend fun removeTag(tagName: String): Pair<TagDefinition?, Int> {
        val cleanName = TagCatalog.sanitizeTagName(tagName)
        if (cleanName.isEmpty()) return null to -1
        var removedDef: TagDefinition? = null
        var removedIndex = -1
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val idx = current.indexOfFirst { it.name == cleanName }
            if (idx >= 0) {
                removedDef = current[idx]
                removedIndex = idx
                val updated = current.toMutableList().apply { removeAt(idx) }
                prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
            }
        }
        return removedDef to removedIndex
    }

    suspend fun insertTagAt(tag: TagDefinition, index: Int) {
        val cleanName = TagCatalog.sanitizeTagName(tag.name)
        if (cleanName.isEmpty()) return
        val normalized = tag.copy(
            name = cleanName,
            iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.GLOBAL
        )
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
                .filterNot { it.name == cleanName }
                .toMutableList()
            val targetIdx = index.coerceIn(0, current.size)
            current.add(targetIdx, normalized)
            prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(current)
        }
    }

    suspend fun addOrUpdateChecklistTag(checklistId: Long, tag: TagDefinition) {
        if (checklistId <= 0L) return
        val cleanName = TagCatalog.sanitizeTagName(tag.name)
        if (cleanName.isEmpty()) return
        val normalized = tag.copy(
            name = cleanName,
            iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.CHECKLIST
        )
        dataStore.edit { prefs ->
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
            val existingIdx = current.indexOfFirst { it.name == cleanName }
            val updated = if (existingIdx >= 0) {
                current.toMutableList().apply { set(existingIdx, normalized) }
            } else {
                current + normalized
            }
            map[checklistId] = updated
            prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateChecklistTagInPool(
        checklistId: Long,
        originalName: String,
        updatedTag: TagDefinition
    ): Boolean {
        if (checklistId <= 0L) return false
        val cleanOriginal = TagCatalog.sanitizeTagName(originalName)
        val cleanNew = TagCatalog.sanitizeTagName(updatedTag.name)
        if (cleanOriginal.isEmpty() || cleanNew.isEmpty()) return false
        val normalized = updatedTag.copy(
            name = cleanNew,
            iconKey = updatedTag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.CHECKLIST
        )
        var didUpdate = false
        dataStore.edit { prefs ->
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
            val idx = current.indexOfFirst { it.name == cleanOriginal }
            if (idx < 0) return@edit
            if (cleanNew != cleanOriginal && current.any { it.name == cleanNew }) return@edit
            val updated = current.toMutableList().apply { set(idx, normalized) }
            map[checklistId] = updated
            prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
            didUpdate = true
        }
        if (didUpdate) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return didUpdate
    }

    suspend fun removeChecklistTag(checklistId: Long, tagName: String): Pair<TagDefinition?, Int> {
        if (checklistId <= 0L) return null to -1
        val cleanName = TagCatalog.sanitizeTagName(tagName)
        if (cleanName.isEmpty()) return null to -1
        var removedDef: TagDefinition? = null
        var removedIndex = -1
        dataStore.edit { prefs ->
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
            val idx = current.indexOfFirst { it.name == cleanName }
            if (idx >= 0) {
                removedDef = current[idx]
                removedIndex = idx
                val updated = current.toMutableList().apply { removeAt(idx) }
                if (updated.isEmpty()) {
                    map.remove(checklistId)
                } else {
                    map[checklistId] = updated
                }
                prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
            }
        }
        return removedDef to removedIndex
    }

    suspend fun insertChecklistTagAt(checklistId: Long, tag: TagDefinition, index: Int) {
        if (checklistId <= 0L) return
        val cleanName = TagCatalog.sanitizeTagName(tag.name)
        if (cleanName.isEmpty()) return
        val normalized = tag.copy(
            name = cleanName,
            iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
            scope = TagScope.CHECKLIST
        )
        dataStore.edit { prefs ->
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
                .filterNot { it.name == cleanName }
                .toMutableList()
            val targetIdx = index.coerceIn(0, current.size)
            current.add(targetIdx, normalized)
            map[checklistId] = current
            prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
        }
    }

    suspend fun setChecklistTagPool(checklistId: Long, tags: List<TagDefinition>) {
        if (checklistId <= 0L) return
        val normalized = tags.mapNotNull { tag ->
            val cleanName = TagCatalog.sanitizeTagName(tag.name)
            if (cleanName.isEmpty()) {
                null
            } else {
                tag.copy(
                    name = cleanName,
                    iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                    scope = TagScope.CHECKLIST
                )
            }
        }
        dataStore.edit { prefs ->
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            if (normalized.isEmpty()) {
                map.remove(checklistId)
            } else {
                map[checklistId] = normalized
            }
            prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
        }
    }

    suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>) {
        if (tags.isEmpty()) return
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            ).toMutableList()
            val existingNames = current.mapTo(HashSet()) { it.name }
            var changed = false
            for (tag in tags) {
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
                prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(current)
            }
        }
    }

    suspend fun readAllChecklistDisplayConfigs(): Map<Long, ChecklistDisplayConfig> {
        val prefs = dataStore.data.first()
        return ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
    }

    suspend fun setChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig) {
        if (checklistId <= 0L) return
        val clean = config.normalized()
        dataStore.edit { prefs ->
            val map = ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            if (clean.isDefault) {
                map.remove(checklistId)
            } else {
                map[checklistId] = clean
            }
            prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(map)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun updateChecklistQuickInputPlaceholder(checklistId: Long, placeholder: String) {
        if (checklistId <= 0L) return
        val cleanPlaceholder = ChecklistDisplayConfig.sanitizeField(
            raw = placeholder,
            maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN
        )
        dataStore.edit { prefs ->
            val map = ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            val current = map[checklistId] ?: ChecklistDisplayConfig()
            val updated = current.copy(quickInputPlaceholder = cleanPlaceholder).normalized()
            if (updated.isDefault) {
                map.remove(checklistId)
            } else {
                map[checklistId] = updated
            }
            prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(map)
        }
    }

    suspend fun removeChecklistDisplayConfig(checklistId: Long): ChecklistDisplayConfig? {
        if (checklistId <= 0L) return null
        var removed: ChecklistDisplayConfig? = null
        dataStore.edit { prefs ->
            val map = ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            removed = map.remove(checklistId)
            if (removed != null) {
                prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(map)
            }
        }
        if (removed != null) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return removed
    }

    suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_IS_DARK_MODE] = enabled
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_USE_DYNAMIC_COLOR] = enabled
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setCustomThemeColors(
        customPrimaryArgb: Int?,
        customTertiaryArgb: Int?,
        disableDynamicColor: Boolean = true,
    ) {
        dataStore.edit { prefs ->
            if (customPrimaryArgb != null) {
                prefs[KEY_CUSTOM_PRIMARY_ARGB] = customPrimaryArgb
            } else {
                prefs.remove(KEY_CUSTOM_PRIMARY_ARGB)
            }
            if (customTertiaryArgb != null) {
                prefs[KEY_CUSTOM_TERTIARY_ARGB] = customTertiaryArgb
            } else {
                prefs.remove(KEY_CUSTOM_TERTIARY_ARGB)
            }
            if (disableDynamicColor) {
                prefs[KEY_USE_DYNAMIC_COLOR] = false
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        AppLanguageManager.writeCachedLanguage(appContext, language)
        dataStore.edit { prefs ->
            prefs[KEY_APP_LANGUAGE] = language.storageCode
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setHapticsMasterEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAPTICS_MASTER_ENABLED] = enabled
        }
    }

    suspend fun setHapticsUiClicksEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAPTICS_UI_CLICKS_ENABLED] = enabled
        }
    }

    suspend fun setHapticsListAndDragEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAPTICS_LIST_AND_DRAG_ENABLED] = enabled
        }
    }

    suspend fun setHapticsHoldAndWheelEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] = enabled
        }
    }

    suspend fun setSoundsMasterEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUNDS_MASTER_ENABLED] = enabled
        }
    }

    suspend fun setSoundsUiClicksEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUNDS_UI_CLICKS_ENABLED] = enabled
        }
    }

    suspend fun setSoundsListAndDragEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUNDS_LIST_AND_DRAG_ENABLED] = enabled
        }
    }

    suspend fun setSoundsHoldAndWheelEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] = enabled
        }
    }

    suspend fun readAllPreferencesSnapshot(): AppPreferencesSnapshot {
        val prefs = dataStore.data.first()
        val theme = ThemeConfig(
            isDarkMode = prefs[KEY_IS_DARK_MODE] ?: true,
            useDynamicColor = prefs[KEY_USE_DYNAMIC_COLOR] ?: false,
            customPrimaryArgb = prefs[KEY_CUSTOM_PRIMARY_ARGB],
            customTertiaryArgb = prefs[KEY_CUSTOM_TERTIARY_ARGB],
        )
        val language = prefs[KEY_APP_LANGUAGE]?.let { AppLanguage.fromStorageCode(it) }
            ?: AppLanguageManager.readCachedLanguage(appContext)
        val haptics = HapticSettings(
            masterEnabled = prefs[KEY_HAPTICS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[KEY_HAPTICS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[KEY_HAPTICS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
        val sounds = SoundSettings(
            masterEnabled = prefs[KEY_SOUNDS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[KEY_SOUNDS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[KEY_SOUNDS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
        val globalTags = TagCatalog.deserializeTagPool(
            rawJson = prefs[KEY_TAG_POOL_JSON],
            scope = TagScope.GLOBAL,
            useDefaultSeedWhenMissing = true
        )
        val checklistTags = TagCatalog.deserializeChecklistTagsMap(prefs[KEY_CHECKLIST_TAG_POOLS_JSON])
        val displayConfigs = ChecklistDisplayConfig.deserializeMap(prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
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

    suspend fun replaceAllGlobalTags(tags: List<TagDefinition>) {
        val normalized = ArrayList<TagDefinition>(tags.size)
        val seen = HashSet<String>(tags.size)
        for (tag in tags) {
            val cleanName = TagCatalog.sanitizeTagName(tag.name)
            if (cleanName.isEmpty() || !seen.add(cleanName)) continue
            normalized.add(
                TagDefinition(
                    name = cleanName,
                    iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                    scope = TagScope.GLOBAL
                )
            )
        }
        dataStore.edit { prefs ->
            prefs[KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(normalized)
        }
    }

    suspend fun replaceAllChecklistTagPools(poolsByChecklist: Map<Long, List<TagDefinition>>) {
        val cleanMap = LinkedHashMap<Long, List<TagDefinition>>()
        for ((checklistId, tags) in poolsByChecklist) {
            if (checklistId <= 0L) continue
            val seen = HashSet<String>()
            val normalized = tags.mapNotNull { tag ->
                val cleanName = TagCatalog.sanitizeTagName(tag.name)
                if (cleanName.isEmpty() || !seen.add(cleanName)) {
                    null
                } else {
                    TagDefinition(
                        name = cleanName,
                        iconKey = tag.iconKey.ifBlank { TagCatalog.DEFAULT_ICON_KEY },
                        scope = TagScope.CHECKLIST
                    )
                }
            }
            if (normalized.isNotEmpty()) {
                cleanMap[checklistId] = normalized
            }
        }
        dataStore.edit { prefs ->
            prefs[KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(cleanMap)
        }
    }

    suspend fun replaceAllChecklistDisplayConfigs(configsByChecklist: Map<Long, ChecklistDisplayConfig>) {
        val cleanMap = LinkedHashMap<Long, ChecklistDisplayConfig>()
        for ((checklistId, config) in configsByChecklist) {
            if (checklistId <= 0L) continue
            val normalized = config.normalized()
            if (!normalized.isDefault) {
                cleanMap[checklistId] = normalized
            }
        }
        dataStore.edit { prefs ->
            prefs[KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(cleanMap)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun applyBackupPreferences(backupPrefs: AppBackupPreferences) {
        AppLanguageManager.writeCachedLanguage(appContext, backupPrefs.appLanguage)
        dataStore.edit { prefs ->
            prefs[KEY_IS_DARK_MODE] = backupPrefs.isDarkMode
            prefs[KEY_USE_DYNAMIC_COLOR] = backupPrefs.useDynamicColor
            if (backupPrefs.customPrimaryArgb != null) {
                prefs[KEY_CUSTOM_PRIMARY_ARGB] = backupPrefs.customPrimaryArgb
            } else {
                prefs.remove(KEY_CUSTOM_PRIMARY_ARGB)
            }
            if (backupPrefs.customTertiaryArgb != null) {
                prefs[KEY_CUSTOM_TERTIARY_ARGB] = backupPrefs.customTertiaryArgb
            } else {
                prefs.remove(KEY_CUSTOM_TERTIARY_ARGB)
            }
            prefs[KEY_APP_LANGUAGE] = backupPrefs.appLanguage.storageCode
            prefs[KEY_HAPTICS_MASTER_ENABLED] = backupPrefs.haptics.masterEnabled
            prefs[KEY_HAPTICS_UI_CLICKS_ENABLED] = backupPrefs.haptics.uiClicksEnabled
            prefs[KEY_HAPTICS_LIST_AND_DRAG_ENABLED] = backupPrefs.haptics.listAndDragEnabled
            prefs[KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] = backupPrefs.haptics.holdAndWheelEnabled
            prefs[KEY_SOUNDS_MASTER_ENABLED] = backupPrefs.sounds.masterEnabled
            prefs[KEY_SOUNDS_UI_CLICKS_ENABLED] = backupPrefs.sounds.uiClicksEnabled
            prefs[KEY_SOUNDS_LIST_AND_DRAG_ENABLED] = backupPrefs.sounds.listAndDragEnabled
            prefs[KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] = backupPrefs.sounds.holdAndWheelEnabled
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun readAllWidgetStates(appWidgetIds: IntArray): Map<Int, WidgetPreferences> {
        if (appWidgetIds.isEmpty()) return emptyMap()
        val prefs = dataStore.data.first()
        return appWidgetIds.associateWith { id ->
            WidgetPreferences(
                selectedChecklistId = prefs[keySelectedChecklist(id)]?.takeIf { it > 0L },
                showUncheckedOnly = prefs[keyShowUnchecked(id)] ?: false,
            )
        }
    }

    suspend fun setWidgetSelectedChecklistId(appWidgetId: Int, checklistId: Long?) {
        dataStore.edit { prefs ->
            val selectedKey = keySelectedChecklist(appWidgetId)
            if (checklistId != null && checklistId > 0L) {
                prefs[selectedKey] = checklistId
            } else {
                prefs.remove(selectedKey)
            }
        }
    }

    suspend fun setWidgetShowUncheckedOnly(appWidgetId: Int, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[keyShowUnchecked(appWidgetId)] = enabled
        }
    }

    suspend fun clearWidgetPreferences(appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        dataStore.edit { prefs ->
            for (id in appWidgetIds) {
                prefs.remove(keySelectedChecklist(id))
                prefs.remove(keyShowUnchecked(id))
            }
        }
    }

    suspend fun setVoiceInputMode(mode: VoiceInputMode) {
        dataStore.edit { prefs ->
            prefs[KEY_VOICE_INPUT_MODE] = mode.storageCode
        }
    }

    suspend fun setVoicePreferredService(componentFlattened: String?) {
        dataStore.edit { prefs ->
            val cleaned = componentFlattened?.trim().orEmpty()
            if (cleaned.isNotEmpty()) {
                prefs[KEY_VOICE_PREFERRED_SERVICE] = cleaned
            } else {
                prefs.remove(KEY_VOICE_PREFERRED_SERVICE)
            }
        }
    }

    private companion object {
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

        fun keySelectedChecklist(appWidgetId: Int) =
            longPreferencesKey("widget_selected_checklist_$appWidgetId")

        fun keyShowUnchecked(appWidgetId: Int) =
            booleanPreferencesKey("widget_show_unchecked_$appWidgetId")
    }
}
