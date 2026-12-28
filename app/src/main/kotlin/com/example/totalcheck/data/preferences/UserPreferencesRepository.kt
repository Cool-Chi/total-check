package com.example.totalcheck.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupPreferences
import com.example.totalcheck.data.widget.WidgetSyncManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences"
)

class UserPreferencesRepository internal constructor(
    context: Context,
    private val dataStore: DataStore<Preferences>,
) {
    private val appContext = context.applicationContext
    private val backupStore = BackupPreferencesStore(appContext, dataStore)

    constructor(context: Context) : this(
        context = context,
        dataStore = context.applicationContext.userPreferencesDataStore,
    )

    val themeConfig: Flow<ThemeConfig> = dataStore.data.map { prefs ->
        ThemeConfig(
            isDarkMode = prefs[UserPreferencesKeys.KEY_IS_DARK_MODE] ?: true,
            useDynamicColor = prefs[UserPreferencesKeys.KEY_USE_DYNAMIC_COLOR] ?: false,
            customPrimaryArgb = prefs[UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB],
            customTertiaryArgb = prefs[UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB],
        )
    }

    val isDarkMode: Flow<Boolean> = themeConfig.map { it.isDarkMode }

    val useDynamicColor: Flow<Boolean> = themeConfig.map { it.useDynamicColor }

    val appLanguage: Flow<AppLanguage> = dataStore.data.map { prefs ->
        val stored = prefs[UserPreferencesKeys.KEY_APP_LANGUAGE]
        if (stored != null) {
            AppLanguage.fromStorageCode(stored)
        } else {
            AppLanguageManager.readCachedLanguage(appContext)
        }
    }

    /** 觸覺震動分組偏好（總開關＋介面點擊／列表與拖曳／長按蓄力與滾輪） */
    val hapticSettings: Flow<HapticSettings> = dataStore.data.map { prefs ->
        HapticSettings(
            masterEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[UserPreferencesKeys.KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
    }

    /** 操作音效分組偏好（預設開啟，完全跟隨系統音量且於系統靜音／震動模式自動靜音） */
    val soundSettings: Flow<SoundSettings> = dataStore.data.map { prefs ->
        SoundSettings(
            masterEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_MASTER_ENABLED] ?: true,
            uiClicksEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_UI_CLICKS_ENABLED] ?: true,
            listAndDragEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_LIST_AND_DRAG_ENABLED] ?: true,
            holdAndWheelEnabled = prefs[UserPreferencesKeys.KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] ?: true
        )
    }

    /** 離線語音輸入偏好（原地即時／系統語音彈窗，以及手動指定之 RecognitionService 元件） */
    val voiceInputSettings: Flow<VoiceInputSettings> = dataStore.data.map { prefs ->
        VoiceInputSettings(
            mode = VoiceInputMode.fromStorageCode(prefs[UserPreferencesKeys.KEY_VOICE_INPUT_MODE]),
            preferredServiceComponent = prefs[UserPreferencesKeys.KEY_VOICE_PREFERRED_SERVICE]
                ?.takeIf { it.isNotBlank() }
        )
    }

    /** 全域標籤池（跨清單共用，預設內建實心五角星「重要」標籤） */
    val tagPool: Flow<List<TagDefinition>> = dataStore.data.map { prefs ->
        TagCatalog.deserializeTagPool(
            rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
            scope = TagScope.GLOBAL,
            useDefaultSeedWhenMissing = true
        )
    }

    /** 清單標籤池（依 checklistId 隔離，僅在該清單內生效） */
    val checklistTagPools: Flow<Map<Long, List<TagDefinition>>> = dataStore.data.map { prefs ->
        TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
    }

    /** 單一清單自訂顯示文字設定（狀態標籤、進度文案與底部輸入提示，依 checklistId 隔離） */
    val checklistDisplayConfigs: Flow<Map<Long, ChecklistDisplayConfig>> = dataStore.data.map { prefs ->
        ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
    }

    /** 本機限定：常駐快速新增通知開關與綁定清單 ID（不納入跨機備份覆寫） */
    val quickAddNotificationSettings: Flow<QuickAddNotificationSettings> = dataStore.data.map { prefs ->
        QuickAddNotificationSettings(
            enabled = prefs[UserPreferencesKeys.KEY_QUICK_ADD_NOTIF_ENABLED] ?: false,
            checklistId = prefs[UserPreferencesKeys.KEY_QUICK_ADD_CHECKLIST_ID] ?: -1L,
        )
    }

    /** 本機限定：Live Update 渲染通道模式（AUTO / ANDROID_NATIVE / LEGACY，不納入跨機備份覆寫） */
    val liveUpdateChannelMode: Flow<LiveUpdateChannelMode> = dataStore.data.map { prefs ->
        LiveUpdateChannelMode.fromStorageCode(prefs[UserPreferencesKeys.KEY_LIVE_UPDATE_CHANNEL_MODE])
    }

    /** 本機限定：活躍時段視窗紀錄清單（容錯 JSON 編解碼，不納入跨機備份覆寫） */
    val activeLiveSessions: Flow<List<ActiveLiveSessionRecord>> = dataStore.data.map { prefs ->
        ActiveLiveSessionRecord.deserializeList(prefs[UserPreferencesKeys.KEY_ACTIVE_LIVE_SESSIONS_JSON])
    }

    /** 本機限定：各清單即時動態進度樣式映射（預設 CONTINUOUS，不納入跨機備份覆寫） */
    val checklistLiveProgressStyles: Flow<Map<Long, LiveProgressBarStyle>> = dataStore.data.map { prefs ->
        LiveProgressBarStyle.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON])
    }

    /** 本機限定：各清單即時動態自訂圖示 Emoji 映射（2 小時手動與 24hr 常駐共用，不納入跨機備份覆寫） */
    val checklistLiveIconEmojis: Flow<Map<Long, String>> = dataStore.data.map { prefs ->
        ChecklistLiveIconEmojiCodec.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON])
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
                rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val existingIdx = current.indexOfFirst { it.name == cleanName }
            val updated = if (existingIdx >= 0) {
                current.toMutableList().apply { set(existingIdx, normalized) }
            } else {
                current + normalized
            }
            prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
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
                rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val idx = current.indexOfFirst { it.name == cleanOriginal }
            if (idx < 0) return@edit
            if (cleanNew != cleanOriginal && current.any { it.name == cleanNew }) return@edit
            val updated = current.toMutableList().apply { set(idx, normalized) }
            prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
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
                rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
            val idx = current.indexOfFirst { it.name == cleanName }
            if (idx >= 0) {
                removedDef = current[idx]
                removedIndex = idx
                val updated = current.toMutableList().apply { removeAt(idx) }
                prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(updated)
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
                rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
                scope = TagScope.GLOBAL,
                useDefaultSeedWhenMissing = true
            )
                .filterNot { it.name == cleanName }
                .toMutableList()
            val targetIdx = index.coerceIn(0, current.size)
            current.add(targetIdx, normalized)
            prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(current)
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
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
            val existingIdx = current.indexOfFirst { it.name == cleanName }
            val updated = if (existingIdx >= 0) {
                current.toMutableList().apply { set(existingIdx, normalized) }
            } else {
                current + normalized
            }
            map[checklistId] = updated
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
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
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
            val idx = current.indexOfFirst { it.name == cleanOriginal }
            if (idx < 0) return@edit
            if (cleanNew != cleanOriginal && current.any { it.name == cleanNew }) return@edit
            val updated = current.toMutableList().apply { set(idx, normalized) }
            map[checklistId] = updated
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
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
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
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
                prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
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
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            val current = map[checklistId].orEmpty()
                .filterNot { it.name == cleanName }
                .toMutableList()
            val targetIdx = index.coerceIn(0, current.size)
            current.add(targetIdx, normalized)
            map[checklistId] = current
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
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
            val map = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            if (normalized.isEmpty()) {
                map.remove(checklistId)
            } else {
                map[checklistId] = normalized
            }
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(map)
        }
    }

    suspend fun ensureGlobalTagsExist(tags: List<TagDefinition>) {
        if (tags.isEmpty()) return
        dataStore.edit { prefs ->
            val current = TagCatalog.deserializeTagPool(
                rawJson = prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON],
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
                prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = TagCatalog.serializeTagPool(current)
            }
        }
    }

    suspend fun readAllChecklistDisplayConfigs(): Map<Long, ChecklistDisplayConfig> {
        val prefs = dataStore.data.first()
        return ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
    }

    suspend fun setChecklistDisplayConfig(checklistId: Long, config: ChecklistDisplayConfig) {
        if (checklistId <= 0L) return
        val clean = config.normalized()
        dataStore.edit { prefs ->
            val map = ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            if (clean.isDefault) {
                map.remove(checklistId)
            } else {
                map[checklistId] = clean
            }
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(map)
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
            val map = ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            val current = map[checklistId] ?: ChecklistDisplayConfig()
            val updated = current.copy(quickInputPlaceholder = cleanPlaceholder).normalized()
            if (updated.isDefault) {
                map.remove(checklistId)
            } else {
                map[checklistId] = updated
            }
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(map)
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_IS_DARK_MODE] = enabled
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_USE_DYNAMIC_COLOR] = enabled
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
                prefs[UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB] = customPrimaryArgb
            } else {
                prefs.remove(UserPreferencesKeys.KEY_CUSTOM_PRIMARY_ARGB)
            }
            if (customTertiaryArgb != null) {
                prefs[UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB] = customTertiaryArgb
            } else {
                prefs.remove(UserPreferencesKeys.KEY_CUSTOM_TERTIARY_ARGB)
            }
            if (disableDynamicColor) {
                prefs[UserPreferencesKeys.KEY_USE_DYNAMIC_COLOR] = false
            }
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        AppLanguageManager.writeCachedLanguage(appContext, language)
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_APP_LANGUAGE] = language.storageCode
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    suspend fun setHapticsMasterEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_HAPTICS_MASTER_ENABLED] = enabled }
    }

    suspend fun setHapticsUiClicksEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_HAPTICS_UI_CLICKS_ENABLED] = enabled }
    }

    suspend fun setHapticsListAndDragEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_HAPTICS_LIST_AND_DRAG_ENABLED] = enabled }
    }

    suspend fun setHapticsHoldAndWheelEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_HAPTICS_HOLD_AND_WHEEL_ENABLED] = enabled }
    }

    suspend fun setSoundsMasterEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_SOUNDS_MASTER_ENABLED] = enabled }
    }

    suspend fun setSoundsUiClicksEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_SOUNDS_UI_CLICKS_ENABLED] = enabled }
    }

    suspend fun setSoundsListAndDragEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_SOUNDS_LIST_AND_DRAG_ENABLED] = enabled }
    }

    suspend fun setSoundsHoldAndWheelEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[UserPreferencesKeys.KEY_SOUNDS_HOLD_AND_WHEEL_ENABLED] = enabled }
    }

    suspend fun removeChecklistPreferencesAndReturn(
        checklistId: Long
    ): Pair<List<TagDefinition>, ChecklistDisplayConfig?> {
        if (checklistId <= 0L) return emptyList<TagDefinition>() to null
        var removedTagPool: List<TagDefinition> = emptyList()
        var removedDisplayConfig: ChecklistDisplayConfig? = null
        dataStore.edit { prefs ->
            val tagMap = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            removedTagPool = tagMap.remove(checklistId).orEmpty()
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(tagMap)

            val displayMap = ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            removedDisplayConfig = displayMap.remove(checklistId)
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(displayMap)

            val liveEmojiMap = ChecklistLiveIconEmojiCodec.deserializeMap(
                prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON]
            ).toMutableMap()
            if (liveEmojiMap.remove(checklistId) != null) {
                if (liveEmojiMap.isEmpty()) {
                    prefs.remove(UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON)
                } else {
                    prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON] =
                        ChecklistLiveIconEmojiCodec.serializeMap(liveEmojiMap)
                }
            }
        }
        if (removedTagPool.isNotEmpty() || removedDisplayConfig != null) {
            WidgetSyncManager.notifyDataChanged(appContext)
        }
        return removedTagPool to removedDisplayConfig
    }

    suspend fun restoreChecklistPreferences(
        checklistId: Long,
        tagPool: List<TagDefinition>,
        displayConfig: ChecklistDisplayConfig?
    ) {
        if (checklistId <= 0L) return
        val normalizedTags = tagPool.mapNotNull { tag ->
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
        val normalizedConfig = displayConfig?.normalized()?.takeUnless { it.isDefault }
        dataStore.edit { prefs ->
            val tagMap = TagCatalog.deserializeChecklistTagsMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON])
                .toMutableMap()
            if (normalizedTags.isEmpty()) {
                tagMap.remove(checklistId)
            } else {
                tagMap[checklistId] = normalizedTags
            }
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = TagCatalog.serializeChecklistTagsMap(tagMap)

            val displayMap = ChecklistDisplayConfig.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON])
                .toMutableMap()
            if (normalizedConfig == null) {
                displayMap.remove(checklistId)
            } else {
                displayMap[checklistId] = normalizedConfig
            }
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = ChecklistDisplayConfig.serializeMap(displayMap)
        }
        WidgetSyncManager.notifyDataChanged(appContext)
    }

    // ---- Backup preferences delegation ----

    suspend fun readAllPreferencesSnapshot(): AppPreferencesSnapshot =
        backupStore.readAllPreferencesSnapshot()

    suspend fun applyFullBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTags: List<TagDefinition>,
        checklistTagPools: Map<Long, List<TagDefinition>>,
        checklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) = backupStore.applyFullBackupPreferencesAtomically(
        backupPrefs = backupPrefs,
        globalTags = globalTags,
        checklistTagPools = checklistTagPools,
        checklistDisplayConfigs = checklistDisplayConfigs,
    )

    suspend fun applyMergedBackupPreferencesAtomically(
        backupPrefs: AppBackupPreferences?,
        globalTagsToEnsure: List<TagDefinition>,
        addedChecklistTagPools: Map<Long, List<TagDefinition>>,
        addedChecklistDisplayConfigs: Map<Long, ChecklistDisplayConfig>,
    ) = backupStore.applyMergedBackupPreferencesAtomically(
        backupPrefs = backupPrefs,
        globalTagsToEnsure = globalTagsToEnsure,
        addedChecklistTagPools = addedChecklistTagPools,
        addedChecklistDisplayConfigs = addedChecklistDisplayConfigs,
    )

    // ---- Widget & Voice preferences ----

    suspend fun readAllWidgetStates(appWidgetIds: IntArray): Map<Int, WidgetPreferences> {
        if (appWidgetIds.isEmpty()) return emptyMap()
        val prefs = dataStore.data.first()
        return appWidgetIds.associateWith { id ->
            WidgetPreferences(
                selectedChecklistId = prefs[UserPreferencesKeys.keySelectedChecklist(id)]?.takeIf { it > 0L },
                showUncheckedOnly = prefs[UserPreferencesKeys.keyShowUnchecked(id)] ?: false,
            )
        }
    }

    suspend fun setWidgetSelectedChecklistId(appWidgetId: Int, checklistId: Long?) {
        dataStore.edit { prefs ->
            val selectedKey = UserPreferencesKeys.keySelectedChecklist(appWidgetId)
            if (checklistId != null && checklistId > 0L) {
                prefs[selectedKey] = checklistId
            } else {
                prefs.remove(selectedKey)
            }
        }
    }

    suspend fun setWidgetShowUncheckedOnly(appWidgetId: Int, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.keyShowUnchecked(appWidgetId)] = enabled
        }
    }

    suspend fun clearWidgetPreferences(appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        dataStore.edit { prefs ->
            for (id in appWidgetIds) {
                prefs.remove(UserPreferencesKeys.keySelectedChecklist(id))
                prefs.remove(UserPreferencesKeys.keyShowUnchecked(id))
            }
        }
    }

    suspend fun pruneOrphanWidgetPreferences(activeWidgetIds: Set<Int>) {
        dataStore.edit { prefs ->
            val orphanKeys = prefs.asMap().keys.filter { key ->
                val name = key.name
                val widgetId = when {
                    name.startsWith(UserPreferencesKeys.WIDGET_SELECTED_PREFIX) ->
                        name.removePrefix(UserPreferencesKeys.WIDGET_SELECTED_PREFIX).toIntOrNull()
                    name.startsWith(UserPreferencesKeys.WIDGET_SHOW_UNCHECKED_PREFIX) ->
                        name.removePrefix(UserPreferencesKeys.WIDGET_SHOW_UNCHECKED_PREFIX).toIntOrNull()
                    else -> null
                }
                widgetId != null && widgetId !in activeWidgetIds
            }
            for (key in orphanKeys) {
                prefs.remove(key)
            }
        }
    }

    suspend fun setVoiceInputMode(mode: VoiceInputMode) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_VOICE_INPUT_MODE] = mode.storageCode
        }
    }

    suspend fun setVoicePreferredService(componentFlattened: String?) {
        dataStore.edit { prefs ->
            val cleaned = componentFlattened?.trim().orEmpty()
            if (cleaned.isNotEmpty()) {
                prefs[UserPreferencesKeys.KEY_VOICE_PREFERRED_SERVICE] = cleaned
            } else {
                prefs.remove(UserPreferencesKeys.KEY_VOICE_PREFERRED_SERVICE)
            }
        }
    }

    // ---- Local-only Quick-Add & Live Session preferences (excluded from backup) ----

    suspend fun readQuickAddNotificationSettings(): QuickAddNotificationSettings {
        val prefs = dataStore.data.first()
        return QuickAddNotificationSettings(
            enabled = prefs[UserPreferencesKeys.KEY_QUICK_ADD_NOTIF_ENABLED] ?: false,
            checklistId = prefs[UserPreferencesKeys.KEY_QUICK_ADD_CHECKLIST_ID] ?: -1L,
        )
    }

    suspend fun setQuickAddNotificationSettings(enabled: Boolean, checklistId: Long) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_QUICK_ADD_NOTIF_ENABLED] = enabled
            prefs[UserPreferencesKeys.KEY_QUICK_ADD_CHECKLIST_ID] = if (checklistId > 0L) checklistId else -1L
        }
    }

    suspend fun readLiveUpdateChannelMode(): LiveUpdateChannelMode {
        val prefs = dataStore.data.first()
        return LiveUpdateChannelMode.fromStorageCode(prefs[UserPreferencesKeys.KEY_LIVE_UPDATE_CHANNEL_MODE])
    }

    suspend fun setLiveUpdateChannelMode(mode: LiveUpdateChannelMode) {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_LIVE_UPDATE_CHANNEL_MODE] = mode.storageCode
        }
    }

    suspend fun readActiveLiveSessions(): List<ActiveLiveSessionRecord> {
        val prefs = dataStore.data.first()
        return ActiveLiveSessionRecord.deserializeList(prefs[UserPreferencesKeys.KEY_ACTIVE_LIVE_SESSIONS_JSON])
    }

    suspend fun setActiveLiveSessions(records: List<ActiveLiveSessionRecord>) {
        val encoded = ActiveLiveSessionRecord.serializeList(records)
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_ACTIVE_LIVE_SESSIONS_JSON] = encoded
        }
    }

    suspend fun readChecklistLiveProgressStyles(): Map<Long, LiveProgressBarStyle> {
        val prefs = dataStore.data.first()
        return LiveProgressBarStyle.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON])
    }

    suspend fun readChecklistLiveProgressStyle(checklistId: Long): LiveProgressBarStyle {
        if (checklistId <= 0L) return LiveProgressBarStyle.CONTINUOUS
        return readChecklistLiveProgressStyles()[checklistId] ?: LiveProgressBarStyle.CONTINUOUS
    }

    suspend fun setChecklistLiveProgressStyle(
        checklistId: Long,
        style: LiveProgressBarStyle,
    ) {
        if (checklistId <= 0L) return
        dataStore.edit { prefs ->
            val current = LiveProgressBarStyle.deserializeMap(
                prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON]
            ).toMutableMap()
            if (style == LiveProgressBarStyle.CONTINUOUS) {
                current.remove(checklistId)
            } else {
                current[checklistId] = style
            }
            if (current.isEmpty()) {
                prefs.remove(UserPreferencesKeys.KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON)
            } else {
                prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_PROGRESS_STYLES_JSON] =
                    LiveProgressBarStyle.serializeMap(current)
            }
        }
    }

    suspend fun readChecklistLiveIconEmojis(): Map<Long, String> {
        val prefs = dataStore.data.first()
        return ChecklistLiveIconEmojiCodec.deserializeMap(prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON])
    }

    suspend fun readChecklistLiveIconEmoji(checklistId: Long): String? {
        if (checklistId <= 0L) return null
        return readChecklistLiveIconEmojis()[checklistId]
    }

    suspend fun setChecklistLiveIconEmoji(
        checklistId: Long,
        emoji: String?,
    ) {
        if (checklistId <= 0L) return
        val normalized = ChecklistLiveIconEmojiCodec.normalizeStoredValue(emoji)
        dataStore.edit { prefs ->
            val current = ChecklistLiveIconEmojiCodec.deserializeMap(
                prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON]
            ).toMutableMap()
            if (normalized == null) {
                current.remove(checklistId)
            } else {
                current[checklistId] = normalized
            }
            if (current.isEmpty()) {
                prefs.remove(UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON)
            } else {
                prefs[UserPreferencesKeys.KEY_CHECKLIST_LIVE_ICON_EMOJIS_JSON] =
                    ChecklistLiveIconEmojiCodec.serializeMap(current)
            }
        }
    }
}
