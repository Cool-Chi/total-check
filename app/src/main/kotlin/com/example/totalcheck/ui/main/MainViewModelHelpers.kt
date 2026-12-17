package com.example.totalcheck.ui.main

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.totalcheck.data.liveupdate.AndroidLiveUpdateSyncPort
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.preferences.VoiceInputSettings
import com.example.totalcheck.data.repository.ChecklistRepository
import com.example.totalcheck.data.repository.DeletedChecklistDbSnapshot
import com.example.totalcheck.data.repository.LiveUpdateSyncPort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class DeletedChecklistUndoSnapshot(
    val dbSnapshot: DeletedChecklistDbSnapshot,
    val tagPool: List<TagDefinition>,
    val displayConfig: ChecklistDisplayConfig?,
)

internal fun <T> Flow<T>.stateInSubscribed(
    scope: CoroutineScope,
    initialValue: T,
): StateFlow<T> = stateIn(
    scope = scope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = initialValue,
)

internal fun buildThemeStateFlow(
    scope: CoroutineScope,
    themeConfig: StateFlow<ThemeConfig?>,
): StateFlow<MainThemeState> = themeConfig
    .map { cfg ->
        MainThemeState(
            themeConfig = cfg,
            isDarkMode = cfg?.isDarkMode ?: true,
            useDynamicColor = cfg?.useDynamicColor ?: false,
        )
    }
    .stateInSubscribed(scope, MainThemeState())

internal fun buildSettingsStateFlow(
    scope: CoroutineScope,
    initialLanguage: AppLanguage,
    appLanguage: StateFlow<AppLanguage>,
    hapticSettings: StateFlow<HapticSettings>,
    soundSettings: StateFlow<SoundSettings>,
    voiceInputSettings: StateFlow<VoiceInputSettings>,
    tagPool: StateFlow<List<TagDefinition>>,
    checklistTagPools: StateFlow<Map<Long, List<TagDefinition>>>,
    checklistDisplayConfigs: StateFlow<Map<Long, ChecklistDisplayConfig>>,
): StateFlow<MainSettingsState> = combine(
    combine(appLanguage, hapticSettings, soundSettings, voiceInputSettings) { lang, haptics, sounds, voice ->
        MainSettingsState(
            appLanguage = lang,
            hapticSettings = haptics,
            soundSettings = sounds,
            voiceInputSettings = voice,
        )
    },
    combine(tagPool, checklistTagPools, checklistDisplayConfigs) { globalTags, listTags, displayConfigs ->
        Triple(globalTags, listTags, displayConfigs)
    },
) { base, pools ->
    base.copy(
        tagPool = pools.first,
        checklistTagPools = pools.second,
        checklistDisplayConfigs = pools.third,
    )
}.stateInSubscribed(
    scope = scope,
    initialValue = MainSettingsState(
        appLanguage = initialLanguage,
        tagPool = TagCatalog.DEFAULT_SEED_TAGS,
    ),
)

internal fun resolveVisibleItemsForReorder(
    currentFullItems: List<CheckItemEntity>,
    activeFilter: ChecklistFilterState,
    showUncheckedOnly: Boolean,
): List<CheckItemEntity> = when {
    activeFilter.isActive -> currentFullItems.filter { activeFilter.matches(it) }
    showUncheckedOnly -> currentFullItems.filter { !it.isChecked }
    else -> currentFullItems
}

internal fun computeMovedByStepIds(
    orderedIds: List<Long>,
    targetId: Long,
    delta: Int,
): List<Long>? {
    val fromIdx = orderedIds.indexOf(targetId)
    if (fromIdx < 0) return null
    val toIdx = (fromIdx + delta).coerceIn(0, orderedIds.lastIndex)
    if (toIdx == fromIdx) return null
    return orderedIds.toMutableList().apply {
        val moved = removeAt(fromIdx)
        add(toIdx, moved)
    }
}

internal fun computeMovedToBottomIds(
    orderedIds: List<Long>,
    targetId: Long,
): List<Long>? {
    val fromIdx = orderedIds.indexOf(targetId)
    if (fromIdx < 0 || fromIdx == orderedIds.lastIndex) return null
    return orderedIds.toMutableList().apply {
        val moved = removeAt(fromIdx)
        add(moved)
    }
}

internal fun createMainViewModelFactory(
    application: Application,
    liveUpdateSyncPort: LiveUpdateSyncPort = AndroidLiveUpdateSyncPort(application.applicationContext),
    liveUpdatePort: MainLiveUpdatePort = AndroidMainLiveUpdatePort(application.applicationContext),
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val appContext = application.applicationContext
        val database = AppDatabase.getInstance(appContext)
        val checklistRepository = ChecklistRepository(
            context = appContext,
            dao = database.checklistDao(),
            reminderDao = database.reminderDao(),
            itemStatusLogDao = database.itemStatusLogDao(),
            database = database,
            liveUpdateSyncPort = liveUpdateSyncPort,
        )
        val preferencesRepository = UserPreferencesRepository(appContext)
        return MainViewModel(
            repository = AndroidMainRepositoryPort(checklistRepository),
            preferences = AndroidMainPreferencesPort(preferencesRepository),
            widgetPort = AndroidMainWidgetPort(appContext),
            notificationPort = AndroidMainNotificationPort(appContext),
            liveUpdatePort = liveUpdatePort,
            initialLanguage = AppLanguageManager.readCachedLanguage(appContext),
        ) as T
    }
}
