package com.example.totalcheck.ui.main.modal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.LiveSessionSource
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private const val MILLIS_PER_MINUTE = 60_000L

internal data class DiagnosticActiveSessionRow(
    val checklistId: Long,
    val checklistName: String?,
    val endAtMillis: Long,
    val remainingMinutes: Long,
    val endTimeLabel: String,
    val source: LiveSessionSource,
    val itemId: Long? = null,
    val itemLabel: String? = null,
    val iconEmoji: String? = null,
)

internal fun buildDiagnosticActiveSessionRows(
    activeSessionsByChecklistId: Map<Long, ActiveLiveSessionRecord>,
    checklists: List<ChecklistEntity>,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<DiagnosticActiveSessionRow> {
    return buildDiagnosticActiveSessionRows(
        activeSessions = activeSessionsByChecklistId.values.toList(),
        checklists = checklists,
        itemsByChecklist = emptyMap(),
        nowMillis = nowMillis,
        zoneId = zoneId,
    )
}

internal fun buildDiagnosticActiveSessionRows(
    activeSessions: List<ActiveLiveSessionRecord>,
    checklists: List<ChecklistEntity>,
    itemsByChecklist: Map<Long, List<CheckItemEntity>> = emptyMap(),
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<DiagnosticActiveSessionRow> {
    if (activeSessions.isEmpty()) return emptyList()
    val nameById = checklists.associate { it.id to it.name }
    val itemLabelById = buildMap<Long, String> {
        itemsByChecklist.values.forEach { items ->
            items.forEach { item ->
                put(item.id, item.label)
            }
        }
    }
    return activeSessions
        .asSequence()
        .filter { !it.dismissed && it.endAtMillis > nowMillis }
        .sortedBy { it.endAtMillis }
        .map { record ->
            val localTime = Instant.ofEpochMilli(record.endAtMillis).atZone(zoneId).toLocalTime()
            val endTimeLabel = String.format(Locale.US, "%02d:%02d", localTime.hour, localTime.minute)
            val remainingMs = (record.endAtMillis - nowMillis).coerceAtLeast(0L)
            val remainingMinutes = ((remainingMs + MILLIS_PER_MINUTE - 1L) / MILLIS_PER_MINUTE).coerceAtLeast(1L)
            val validItemId = record.itemId?.takeIf { it > 0L }
            DiagnosticActiveSessionRow(
                checklistId = record.checklistId,
                checklistName = nameById[record.checklistId],
                endAtMillis = record.endAtMillis,
                remainingMinutes = remainingMinutes,
                endTimeLabel = endTimeLabel,
                source = record.source,
                itemId = validItemId,
                itemLabel = validItemId?.let { itemLabelById[it] },
                iconEmoji = record.iconEmoji?.takeIf { it.isNotBlank() },
            )
        }
        .toList()
}

@Composable
internal fun LiveUpdateChannelOverrideCard(
    selectedMode: LiveUpdateChannelMode,
    onSelectMode: (LiveUpdateChannelMode, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val autoLabel = stringResource(R.string.live_diag_channel_mode_auto)
    val nativeLabel = stringResource(R.string.live_diag_channel_mode_native)
    val legacyLabel = stringResource(R.string.live_diag_channel_mode_legacy)

    val options = remember(autoLabel, nativeLabel, legacyLabel) {
        listOf(
            LiveUpdateChannelMode.AUTO to autoLabel,
            LiveUpdateChannelMode.ANDROID_NATIVE to nativeLabel,
            LiveUpdateChannelMode.LEGACY to legacyLabel,
        )
    }
    val optionLabels = remember(options) { options.map { it.second } }
    val selectedIndex = options.indexOfFirst { it.first == selectedMode }.coerceAtLeast(0)

    val modeDesc = when (selectedMode) {
        LiveUpdateChannelMode.AUTO -> stringResource(R.string.live_diag_channel_mode_desc_auto)
        LiveUpdateChannelMode.ANDROID_NATIVE -> stringResource(R.string.live_diag_channel_mode_desc_native)
        LiveUpdateChannelMode.LEGACY -> stringResource(R.string.live_diag_channel_mode_desc_legacy)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_diag_channel_override_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.live_diag_channel_mode_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LiquidTabBar(
                labels = optionLabels,
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    val target = options.getOrNull(idx) ?: return@LiquidTabBar
                    if (target.first != selectedMode) {
                        onSelectMode(target.first, target.second)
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
                itemContentPadding = PaddingValues(horizontal = 6.dp, vertical = 7.dp),
                textStyle = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_diag_channel_mode_bar")
            )

            Text(
                text = modeDesc,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun ActiveLiveSessionsSummaryCard(
    activeSessions: List<ActiveLiveSessionRecord>,
    checklists: List<ChecklistEntity>,
    itemsByChecklist: Map<Long, List<CheckItemEntity>> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    var nowMillis by remember(activeSessions) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(activeSessions) {
        if (activeSessions.isEmpty()) return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            nowMillis = current
            val nextEnd = activeSessions
                .asSequence()
                .filter { !it.dismissed && it.endAtMillis > current }
                .minOfOrNull { it.endAtMillis }
                ?: break
            val remaining = nextEnd - current
            val delayMs = (remaining % MILLIS_PER_MINUTE).let { mod ->
                if (mod in 1L..15_000L) mod + 50L else 15_000L
            }
            delay(delayMs)
        }
    }

    val rows = remember(activeSessions, checklists, itemsByChecklist, nowMillis) {
        buildDiagnosticActiveSessionRows(
            activeSessions = activeSessions,
            checklists = checklists,
            itemsByChecklist = itemsByChecklist,
            nowMillis = nowMillis,
        )
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_diag_active_sessions_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.live_diag_active_sessions_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (rows.isNotEmpty()) {
                        colorScheme.primaryContainer
                    } else {
                        colorScheme.surfaceContainerHighest
                    }
                ) {
                    Text(
                        text = rows.size.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (rows.isNotEmpty()) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.live_diag_active_sessions_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("live_diag_active_sessions_empty")
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rows.forEachIndexed { index, row ->
                        if (index > 0) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                        }
                        val baseTitle = if (row.itemId != null) {
                            row.itemLabel ?: stringResource(
                                R.string.live_diag_active_session_item_fallback_title,
                                row.itemId
                            )
                        } else {
                            row.checklistName ?: stringResource(
                                R.string.live_diag_active_session_fallback_title,
                                row.checklistId
                            )
                        }
                        val title = row.iconEmoji?.let { "$it $baseTitle" } ?: baseTitle
                        val rowTestTag = if (row.itemId != null) {
                            "live_diag_active_session_item_row_${row.itemId}"
                        } else {
                            "live_diag_active_session_row_${row.checklistId}"
                        }
                        val sourceLabel = stringResource(
                            when (row.source) {
                                LiveSessionSource.SCHEDULED -> R.string.live_diag_active_session_source_scheduled
                                LiveSessionSource.MANUAL -> R.string.live_diag_active_session_source_manual
                            }
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(rowTestTag),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colorScheme.surfaceContainerHighest
                                ) {
                                    Text(
                                        text = sourceLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = stringResource(
                                    R.string.live_diag_active_session_until,
                                    row.endTimeLabel,
                                    row.remainingMinutes
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HyperIslandAdvancedExperimentsButtons(
    onRunProgressThreeButtons: () -> Unit,
    onRunStepProgressTimer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TactileButton(
            onClick = onRunProgressThreeButtons,
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_progress_3btn_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_diag_action_test_progress_3btn),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        TactileButton(
            onClick = onRunStepProgressTimer,
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_step_timer_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_diag_action_test_step_timer),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
