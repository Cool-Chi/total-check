package com.example.totalcheck.ui.main.settings.global

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.ui.main.modal.LiquidTabBar
import com.example.totalcheck.ui.main.modal.TagPoolEditorSection
import com.example.totalcheck.ui.theme.LocalReducedMotion

@Composable
internal fun GlobalSettingsSectionHeader(
    icon: ImageVector,
    title: String,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (badgeText != null) {
            Surface(
                shape = RoundedCornerShape(50),
                color = colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun AppLanguageSettingsCard(
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val systemLabel = stringResource(R.string.global_settings_lang_system)
    val zhHantLabel = stringResource(R.string.global_settings_lang_zh_hant)
    val englishLabel = stringResource(R.string.global_settings_lang_en)

    val options = remember(systemLabel, zhHantLabel, englishLabel) {
        listOf(
            AppLanguage.SYSTEM to systemLabel,
            AppLanguage.ZH_HANT to zhHantLabel,
            AppLanguage.EN to englishLabel
        )
    }
    val optionLabels = remember(options) { options.map { it.second } }
    val selectedIndex = options.indexOfFirst { it.first == selectedLanguage }.coerceAtLeast(0)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_language_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.Language,
                title = stringResource(R.string.global_settings_language_title)
            )

            LiquidTabBar(
                labels = optionLabels,
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    val target = options.getOrNull(idx)?.first ?: return@LiquidTabBar
                    if (target != selectedLanguage) {
                        onSelectLanguage(target)
                    }
                },
                equalWidth = true,
                scrollable = false,
                containerColor = colorScheme.surfaceContainerHighest,
                indicatorColor = colorScheme.primaryContainer,
                selectedContentColor = colorScheme.onPrimaryContainer,
                unselectedContentColor = colorScheme.onSurfaceVariant,
                containerPadding = 3.dp,
                itemSpacing = 3.dp,
                itemContentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                textStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_settings_language_bar")
            )
        }
    }
}

@Composable
internal fun HapticSettingsCard(
    settings: HapticSettings,
    onMasterChange: (Boolean) -> Unit,
    onUiClicksChange: (Boolean) -> Unit,
    onListAndDragChange: (Boolean) -> Unit,
    onHoldAndWheelChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val groupsAlpha by animateFloatAsState(
        targetValue = if (settings.masterEnabled) 1f else 0.45f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "hapticsSubgroupsAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_haptics_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 標題列內建總開關，維持 ADR-008 潔淨卡片標頭規範（不置放右上角說明副標）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Switch,
                        onClick = { onMasterChange(!settings.masterEnabled) }
                    )
                    .testTag("global_settings_haptics_master_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_haptics_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = settings.masterEnabled,
                    onCheckedChange = onMasterChange,
                    modifier = Modifier.testTag("global_settings_haptics_master_switch")
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(groupsAlpha),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_ui_clicks_title),
                    description = stringResource(R.string.global_settings_haptics_ui_clicks_desc),
                    checked = settings.uiClicksEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_ui_clicks_row",
                    switchTestTag = "global_settings_haptics_ui_clicks_switch",
                    onCheckedChange = onUiClicksChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_list_drag_title),
                    description = stringResource(R.string.global_settings_haptics_list_drag_desc),
                    checked = settings.listAndDragEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_list_drag_row",
                    switchTestTag = "global_settings_haptics_list_drag_switch",
                    onCheckedChange = onListAndDragChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_haptics_hold_wheel_title),
                    description = stringResource(R.string.global_settings_haptics_hold_wheel_desc),
                    checked = settings.holdAndWheelEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_haptics_hold_wheel_row",
                    switchTestTag = "global_settings_haptics_hold_wheel_switch",
                    onCheckedChange = onHoldAndWheelChange
                )
            }
        }
    }
}

@Composable
internal fun SoundSettingsCard(
    settings: SoundSettings,
    onMasterChange: (Boolean) -> Unit,
    onUiClicksChange: (Boolean) -> Unit,
    onListAndDragChange: (Boolean) -> Unit,
    onHoldAndWheelChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val groupsAlpha by animateFloatAsState(
        targetValue = if (settings.masterEnabled) 1f else 0.45f,
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "soundsSubgroupsAlpha"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_sounds_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 標題列內建總開關，維持 ADR-008 潔淨卡片標頭規範（不置放右上角說明副標）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Switch,
                        onClick = { onMasterChange(!settings.masterEnabled) }
                    )
                    .testTag("global_settings_sounds_master_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.global_settings_sounds_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = settings.masterEnabled,
                    onCheckedChange = onMasterChange,
                    modifier = Modifier.testTag("global_settings_sounds_master_switch")
                )
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(groupsAlpha),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.global_settings_sounds_system_volume_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_ui_clicks_title),
                    description = stringResource(R.string.global_settings_sounds_ui_clicks_desc),
                    checked = settings.uiClicksEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_ui_clicks_row",
                    switchTestTag = "global_settings_sounds_ui_clicks_switch",
                    onCheckedChange = onUiClicksChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_list_drag_title),
                    description = stringResource(R.string.global_settings_sounds_list_drag_desc),
                    checked = settings.listAndDragEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_list_drag_row",
                    switchTestTag = "global_settings_sounds_list_drag_switch",
                    onCheckedChange = onListAndDragChange
                )
                SettingsGroupToggleRow(
                    title = stringResource(R.string.global_settings_sounds_hold_wheel_title),
                    description = stringResource(R.string.global_settings_sounds_hold_wheel_desc),
                    checked = settings.holdAndWheelEnabled,
                    enabled = settings.masterEnabled,
                    rowTestTag = "global_settings_sounds_hold_wheel_row",
                    switchTestTag = "global_settings_sounds_hold_wheel_switch",
                    onCheckedChange = onHoldAndWheelChange
                )
            }
        }
    }
}

@Composable
internal fun SettingsGroupToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    rowTestTag: String,
    switchTestTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .testTag(rowTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(switchTestTag)
        )
    }
}

@Composable
internal fun GlobalTagsSettingsCard(
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    editingTag: TagDefinition?,
    onSelectTagToEdit: (TagDefinition) -> Unit,
    onCancelEditTag: () -> Unit,
    onUpdateTag: (originalTag: TagDefinition, cleanName: String, iconKey: String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("global_settings_tags_card"),
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.72f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlobalSettingsSectionHeader(
                icon = Icons.Rounded.LocalOffer,
                title = stringResource(R.string.info_settings_card_global_title),
                badgeText = tags.size.toString()
            )

            TagPoolEditorSection(
                scope = TagScope.GLOBAL,
                compact = false,
                tags = tags,
                newTagName = newTagName,
                onNewTagNameChange = onNewTagNameChange,
                selectedIconKey = selectedIconKey,
                onSelectIconKey = onSelectIconKey,
                onCreateTag = onCreateTag,
                onDeleteTag = onDeleteTag,
                editingTag = editingTag,
                onSelectTagToEdit = onSelectTagToEdit,
                onCancelEditTag = onCancelEditTag,
                onUpdateTag = onUpdateTag
            )
        }
    }
}
