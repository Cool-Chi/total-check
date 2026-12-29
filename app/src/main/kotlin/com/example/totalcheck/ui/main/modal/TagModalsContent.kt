package com.example.totalcheck.ui.main.modal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable

/**
 * UI-45 項目標籤彈窗內容（合併列表、依 ADR-010 區分全域實心／清單空心圖示）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ItemTagPickerModalBody(
    modalContent: ChecklistModalContent.ItemTagPicker,
    sessionKey: Int,
    isOpen: Boolean,
    globalTagPool: List<TagDefinition>,
    checklistTagPools: Map<Long, List<TagDefinition>>,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onSaveItemTags: (
        checklistId: Long,
        itemId: Long,
        previousTags: List<String>,
        tags: List<String>,
    ) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetItem = modalContent.item
    val checklistId = modalContent.checklistId
    val initialTags = remember(sessionKey) {
        TagCatalog.parseItemTags(targetItem.tags)
    }
    var selectedTags by remember(sessionKey) {
        mutableStateOf(initialTags)
    }
    val mergedTags = remember(globalTagPool, checklistTagPools, checklistId) {
        globalTagPool + checklistTagPools[checklistId].orEmpty()
    }

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = true,
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = stringResource(R.string.dialog_item_tags_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = targetItem.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = stringResource(
                            R.string.item_tags_limit_counter,
                            selectedTags.size,
                            TagCatalog.MAX_TAGS_PER_ITEM
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedTags.size >= TagCatalog.MAX_TAGS_PER_ITEM) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(16.dp))
            ModalActionRow(
                cancelFocus = cancelFocus,
                confirmFocus = confirmFocus,
                confirmLabel = stringResource(R.string.action_save),
                confirmEnabled = true,
                isDestructive = false,
                onFocusIndexChanged = { btnIdx -> onFocusIndexChanged(btnIdx) },
                onCancel = { if (isOpen) onRequestClose(true) },
                onConfirm = {
                    if (isOpen) {
                        onSaveItemTags(
                            checklistId,
                            targetItem.id,
                            initialTags,
                            selectedTags
                        )
                    }
                }
            )
        }
    ) { _ ->
        Text(
            text = stringResource(R.string.item_tags_pool_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (mergedTags.isEmpty()) {
            Text(
                text = stringResource(R.string.item_tags_pool_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                mergedTags.forEach { tagDef ->
                    val token = tagDef.storageToken
                    val isSelected = token in selectedTags
                    val canToggle = isSelected || selectedTags.size < TagCatalog.MAX_TAGS_PER_ITEM
                    TactileButton(
                        onClick = {
                            if (isSelected) {
                                selectedTags = selectedTags - token
                            } else if (canToggle) {
                                selectedTags = selectedTags + token
                            }
                        },
                        enabled = canToggle,
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        shape = RoundedCornerShape(50),
                        containerColor = if (isSelected) {
                            colorScheme.primaryContainer
                        } else {
                            colorScheme.surfaceContainerHighest
                        },
                        contentColor = if (isSelected) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSurface
                        },
                        disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                        disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) {
                                colorScheme.primary
                            } else {
                                colorScheme.outlineVariant
                            }
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                        modifier = Modifier.testTag(
                            "tag_pool_chip_${tagDef.scope.name.lowercase()}_${tagDef.name}"
                        )
                    ) {
                        Icon(
                            painter = painterResource(
                                TagIconCatalog.resolveTagIconRes(tagDef.iconKey, tagDef.scope)
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tagDef.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * UI-46 標籤篩選彈窗內容。
 */
@Composable
internal fun SelectFilterTagModalBody(
    modalContent: ChecklistModalContent.SelectFilterTag,
    isOpen: Boolean,
    globalTagPool: List<TagDefinition>,
    checklistTagPools: Map<Long, List<TagDefinition>>,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    onSelectFilterTag: (tagToken: String?, checklistId: Long) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeTagToken = modalContent.activeTagToken
    val checklistId = modalContent.checklistId
    val mergedTags = remember(globalTagPool, checklistTagPools, checklistId) {
        globalTagPool + checklistTagPools[checklistId].orEmpty()
    }
    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = true,
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Text(
                text = stringResource(R.string.dialog_filter_tag_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.dialog_filter_tag_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TactileButton(
                    onClick = { if (isOpen) onRequestClose(true) },
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                        .testTag("filter_tag_modal_close_button")
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterTagOptionRow(
                label = stringResource(R.string.filter_tag_all_items),
                iconVector = Icons.Rounded.FilterList,
                iconDrawableRes = null,
                isSelected = activeTagToken == null,
                testTag = "filter_tag_option_all",
                onClick = {
                    if (isOpen) onSelectFilterTag(null, checklistId)
                }
            )
            mergedTags.forEach { tagDef ->
                FilterTagOptionRow(
                    label = tagDef.name,
                    iconVector = null,
                    iconDrawableRes = TagIconCatalog.resolveTagIconRes(tagDef.iconKey, tagDef.scope),
                    isSelected = activeTagToken == tagDef.storageToken,
                    testTag = "filter_tag_option_${tagDef.scope.name.lowercase()}_${tagDef.name}",
                    onClick = {
                        if (isOpen) onSelectFilterTag(tagDef.storageToken, checklistId)
                    }
                )
            }
        }
    }
}

@Composable
private fun FilterTagOptionRow(
    label: String,
    iconVector: ImageVector?,
    @DrawableRes iconDrawableRes: Int?,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .slideOutCancelClickable(
                shape = RoundedCornerShape(16.dp),
                role = Role.RadioButton,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) colorScheme.tertiaryContainer else colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) colorScheme.tertiary else colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val iconTint = if (isSelected) colorScheme.onTertiaryContainer else colorScheme.onSurfaceVariant
            if (iconDrawableRes != null) {
                Icon(
                    painter = painterResource(iconDrawableRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            } else if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) colorScheme.onTertiaryContainer else colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
