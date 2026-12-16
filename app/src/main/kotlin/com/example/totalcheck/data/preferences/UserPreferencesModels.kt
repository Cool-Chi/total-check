package com.example.totalcheck.data.preferences

import com.example.totalcheck.data.model.TagDefinition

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
