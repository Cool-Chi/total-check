package com.example.totalcheck.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.parser.AppBackupPreferences
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real file-backed PreferencesDataStore tests for [UserPreferencesRepository], verifying
 * theme toggles, custom colors, tag pools, language, backup restore, and malformed-value tolerance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var storeScope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: UserPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val storeFile = File(tempFolder.newFolder("ds_${System.nanoTime()}"), "user_preferences.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(
            scope = storeScope,
            produceFile = { storeFile },
        )
        repository = UserPreferencesRepository(context = context, dataStore = dataStore)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
    }

    @Test
    fun setDarkMode_dynamicColor_andCustomThemeColors_persistInRealDataStore() = runBlocking {
        // Default values
        val initial = repository.themeConfig.first()
        assertTrue(initial.isDarkMode)
        assertFalse(initial.useDynamicColor)
        assertNull(initial.customPrimaryArgb)
        assertNull(initial.customTertiaryArgb)

        // Toggle dark mode off and back on
        repository.setDarkMode(false)
        assertFalse(repository.isDarkMode.first())
        assertFalse(repository.themeConfig.first().isDarkMode)

        repository.setDarkMode(true)
        assertTrue(repository.isDarkMode.first())

        // Enable dynamic color, then set custom theme colors -> disables dynamic color automatically
        repository.setUseDynamicColor(true)
        assertTrue(repository.useDynamicColor.first())

        val customPrimary = 0xFF10B981.toInt()
        val customTertiary = 0xFFF59E0B.toInt()
        repository.setCustomThemeColors(
            customPrimaryArgb = customPrimary,
            customTertiaryArgb = customTertiary,
            disableDynamicColor = true,
        )
        val updated = repository.themeConfig.first()
        assertFalse(updated.useDynamicColor)
        assertEquals(customPrimary, updated.customPrimaryArgb)
        assertEquals(customTertiary, updated.customTertiaryArgb)

        // Reset custom colors to null removes stored keys
        repository.setCustomThemeColors(null, null, disableDynamicColor = false)
        val cleared = repository.themeConfig.first()
        assertNull(cleared.customPrimaryArgb)
        assertNull(cleared.customTertiaryArgb)
    }

    @Test
    fun tagPools_globalAndChecklistScoped_supportCrudAndIgnoreInvalidInputs() = runBlocking {
        // Default global tag pool contains built-in seed
        val initialGlobal = repository.tagPool.first()
        assertTrue(initialGlobal.isNotEmpty())

        // Add, rename, and remove global tag
        repository.addOrUpdateTag(TagDefinition(name = "Urgent", iconKey = "bolt", scope = TagScope.GLOBAL))
        assertTrue(repository.tagPool.first().any { it.name == "Urgent" && it.iconKey == "bolt" })

        val renamed = repository.updateTagInPool(
            originalName = "Urgent",
            updatedTag = TagDefinition(name = "Critical", iconKey = "warning", scope = TagScope.GLOBAL),
        )
        assertTrue(renamed)
        assertTrue(repository.tagPool.first().any { it.name == "Critical" && it.iconKey == "warning" })
        assertFalse(repository.tagPool.first().any { it.name == "Urgent" })

        val (removed, removedIdx) = repository.removeTag("Critical")
        assertEquals("Critical", removed?.name)
        assertTrue(removedIdx >= 0)
        assertFalse(repository.tagPool.first().any { it.name == "Critical" })

        // Checklist-scoped tags isolate by checklistId and ignore non-positive ids / blank names
        repository.addOrUpdateChecklistTag(0L, TagDefinition(name = "Ignored", scope = TagScope.CHECKLIST))
        repository.addOrUpdateChecklistTag(10L, TagDefinition(name = "   ", scope = TagScope.CHECKLIST))
        repository.addOrUpdateChecklistTag(10L, TagDefinition(name = "Carry", iconKey = "luggage", scope = TagScope.CHECKLIST))
        val pools = repository.checklistTagPools.first()
        assertFalse(pools.containsKey(0L))
        assertEquals(listOf("Carry"), pools[10L]?.map { it.name })
    }

    @Test
    fun setAppLanguage_persistsToDataStoreAndSyncCache() = runBlocking {
        repository.setAppLanguage(AppLanguage.EN)
        assertEquals(AppLanguage.EN, repository.appLanguage.first())
        assertEquals(AppLanguage.EN, AppLanguageManager.readCachedLanguage(context))

        repository.setAppLanguage(AppLanguage.ZH_HANT)
        assertEquals(AppLanguage.ZH_HANT, repository.appLanguage.first())
        assertEquals(AppLanguage.ZH_HANT, AppLanguageManager.readCachedLanguage(context))
    }

    @Test
    fun fullBackupRestore_persistsPortablePrefsAtomicallyAndKeepsLocalOnlySettings() = runBlocking {
        // Set local-only preferences first
        repository.setQuickAddNotificationSettings(enabled = true, checklistId = 42L)
        repository.setLiveUpdateChannelMode(LiveUpdateChannelMode.ANDROID_NATIVE)

        val backupPrefs = AppBackupPreferences(
            isDarkMode = false,
            useDynamicColor = false,
            customPrimaryArgb = 0xFF6366F1.toInt(),
            customTertiaryArgb = 0xFFEC4899.toInt(),
            appLanguage = AppLanguage.EN,
            haptics = HapticSettings(masterEnabled = true, uiClicksEnabled = false, listAndDragEnabled = true, holdAndWheelEnabled = false),
            sounds = SoundSettings(masterEnabled = false, uiClicksEnabled = false, listAndDragEnabled = false, holdAndWheelEnabled = false),
        )
        val globalTags = listOf(TagDefinition(name = "BackupTag", iconKey = "star", scope = TagScope.GLOBAL))
        val checklistTags = mapOf(
            7L to listOf(TagDefinition(name = "Packing", iconKey = "bag", scope = TagScope.CHECKLIST))
        )
        val displayConfigs = mapOf(
            7L to ChecklistDisplayConfig(
                uncheckedLabel = "Todo",
                checkedLabel = "Done",
            )
        )

        repository.applyFullBackupPreferencesAtomically(
            backupPrefs = backupPrefs,
            globalTags = globalTags,
            checklistTagPools = checklistTags,
            checklistDisplayConfigs = displayConfigs,
        )

        val snapshot = repository.readAllPreferencesSnapshot()
        assertFalse(snapshot.themeConfig.isDarkMode)
        assertEquals(0xFF6366F1.toInt(), snapshot.themeConfig.customPrimaryArgb)
        assertEquals(0xFFEC4899.toInt(), snapshot.themeConfig.customTertiaryArgb)
        assertEquals(AppLanguage.EN, snapshot.appLanguage)
        assertFalse(snapshot.hapticSettings.uiClicksEnabled)
        assertFalse(snapshot.soundSettings.masterEnabled)
        assertEquals(listOf("BackupTag"), snapshot.globalTags.map { it.name })
        assertEquals(listOf("Packing"), snapshot.checklistTagPools[7L]?.map { it.name })
        assertEquals("Todo", snapshot.checklistDisplayConfigs[7L]?.uncheckedLabel)

        // Local-only settings must survive full backup overwrite
        assertEquals(QuickAddNotificationSettings(enabled = true, checklistId = 42L), repository.readQuickAddNotificationSettings())
        assertEquals(LiveUpdateChannelMode.ANDROID_NATIVE, repository.readLiveUpdateChannelMode())
    }

    @Test
    fun malformedStoredData_fallsBackSafelyWithoutCrashing() = runBlocking {
        dataStore.edit { prefs ->
            prefs[UserPreferencesKeys.KEY_TAG_POOL_JSON] = "{not-valid-json"
            prefs[UserPreferencesKeys.KEY_CHECKLIST_TAG_POOLS_JSON] = "[corrupt"
            prefs[UserPreferencesKeys.KEY_CHECKLIST_DISPLAY_CONFIGS_JSON] = "broken"
            prefs[UserPreferencesKeys.KEY_ACTIVE_LIVE_SESSIONS_JSON] = "<<<invalid>>>"
            prefs[UserPreferencesKeys.KEY_APP_LANGUAGE] = "xx-UNKNOWN"
            prefs[UserPreferencesKeys.KEY_VOICE_INPUT_MODE] = "BOGUS_MODE"
            prefs[UserPreferencesKeys.KEY_LIVE_UPDATE_CHANNEL_MODE] = "NO_SUCH_CHANNEL"
        }

        // All readers must tolerate corrupt values gracefully
        assertEquals(TagCatalog.DEFAULT_SEED_TAGS, repository.tagPool.first())
        assertTrue(repository.checklistTagPools.first().isEmpty())
        assertTrue(repository.checklistDisplayConfigs.first().isEmpty())
        assertTrue(repository.activeLiveSessions.first().isEmpty())
        assertEquals(AppLanguage.SYSTEM, repository.appLanguage.first())
        assertEquals(VoiceInputMode.INLINE, repository.voiceInputSettings.first().mode)
        assertEquals(LiveUpdateChannelMode.AUTO, repository.liveUpdateChannelMode.first())

        val snapshot = repository.readAllPreferencesSnapshot()
        assertEquals(AppLanguage.SYSTEM, snapshot.appLanguage)
        assertEquals(TagCatalog.DEFAULT_SEED_TAGS, snapshot.globalTags)
    }
}
