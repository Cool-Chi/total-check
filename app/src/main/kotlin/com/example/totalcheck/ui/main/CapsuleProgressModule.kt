package com.example.totalcheck.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.ui.theme.LocalReducedMotion
import com.example.totalcheck.ui.theme.LocalThemeTransitioning
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class SettingsPanelPhase {
    COLLAPSED,
    EXPANDING,
    OPEN,
    COLLAPSING
}

/**
 * UI-11 清單資訊卡（含 UI-12 資訊卡進度摘要、UI-13 資訊卡進度條、UI-14 資訊卡重置鈕、
 * UI-15 資訊卡篩選鈕、UI-16 資訊卡提醒鈕、UI-17 資訊卡編輯鈕、UI-18 資訊卡刪除鈕，
 * 以及長按 8 階蓄力展開之 UI-19 資訊卡設定面板）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapsuleProgressModule(
    checklistId: Long,
    uncheckedCount: Int,
    totalCount: Int,
    progressProvider: () -> Float,
    filterState: ChecklistFilterState,
    globalTagPool: List<TagDefinition> = emptyList(),
    checklistTagPool: List<TagDefinition> = emptyList(),
    onToggleFilter: () -> Unit,
    onLongClickFilter: () -> Unit = {},
    onReset: () -> Unit,
    canDeleteChecklist: Boolean,
    archivedCount: Int = 0,
    archivedItems: List<CheckItemEntity> = emptyList(),
    onUnarchiveItem: (CheckItemEntity) -> Unit = {},
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit = {},
    onCreateTagInPool: (name: String, iconKey: String, scope: TagScope) -> Unit = { _, _, _ -> },
    onUpdateTagInPool: (originalTag: TagDefinition, newName: String, newIconKey: String) -> Unit = { _, _, _ -> },
    onDeleteTagFromPool: (TagDefinition) -> Unit = {},
    onImportFromClipboard: (onCreatedNewChecklist: () -> Unit) -> Unit = {},
    onExportTextToClipboard: () -> Unit = {},
    onExportJsonToClipboard: () -> Unit = {},
    onExportJsonToFile: () -> Unit = {},
    displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig(),
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit = {},
    onResetDisplayConfig: () -> Unit = {},
    onRenameChecklist: () -> Unit,
    onLongClickRenameChecklist: () -> Unit = {},
    onDeleteChecklist: () -> Unit,
    onSettingsPanelOpenChanged: (Boolean) -> Unit = {},
    onSettingsTextInputFocusChanged: (Boolean) -> Unit = {},
    activeChecklistReminder: ReminderEntity? = null,
    hasAnyActiveItemReminder: Boolean = false,
    onOpenChecklistReminder: () -> Unit = {},
    onQuickChecklistReminder15m: () -> Unit = {},
    reminderButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    renameButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    deleteButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val freezeColorTransition = LocalThemeTransitioning.current || isReducedMotion
    val colorSpec: AnimationSpec<Color> = if (freezeColorTransition) {
        snap()
    } else {
        spring(dampingRatio = 0.8f, stiffness = 380f)
    }

    val targetAccentColor = if (uncheckedCount == 0 && totalCount > 0) colorScheme.primary else colorScheme.tertiary
    val animatedAccentColor by animateColorAsState(
        targetValue = targetAccentColor,
        animationSpec = colorSpec,
        label = "progressAccent"
    )
    val accentColor = if (freezeColorTransition) targetAccentColor else animatedAccentColor

    val completedCount = (totalCount - uncheckedCount).coerceAtLeast(0)
    var previousCompletedCount by remember { mutableIntStateOf(completedCount) }
    val badgePulse = remember { Animatable(1f) }
    LaunchedEffect(completedCount, totalCount, isReducedMotion) {
        val prev = previousCompletedCount
        previousCompletedCount = completedCount
        if (isReducedMotion || totalCount <= 0) {
            badgePulse.snapTo(1f)
        } else {
            if (completedCount != prev) {
                badgePulse.snapTo(if (completedCount > prev) 1.18f else 0.90f)
            }
            if (badgePulse.value != 1f || badgePulse.targetValue != 1f) {
                badgePulse.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.4f, stiffness = 420f)
                )
            }
        }
    }

    var settingsPhase by remember { mutableStateOf(SettingsPanelPhase.COLLAPSED) }
    var isSettingsContentMounted by remember { mutableStateOf(false) }
    var lastSettingsCardIndex by remember { mutableIntStateOf(0) }
    var openedFromHoldCharge by remember { mutableStateOf(false) }
    val baseCardHeightPxHolder = remember {
        IntArray(1) { with(density) { 126.dp.roundToPx() } }
    }
    val extraExpandedHeightPx = with(density) { 16.dp.roundToPx() }
    var isChildActionButtonPressed by remember { mutableStateOf(false) }

    val transitionProgressAnim = remember { Animatable(0f) }
    val holdChargeAnim = remember { Animatable(0f) }

    val isSettingsPanelActive = settingsPhase != SettingsPanelPhase.COLLAPSED
    val isSettingsInteractionOpen = settingsPhase == SettingsPanelPhase.EXPANDING || settingsPhase == SettingsPanelPhase.OPEN
    val currentIsChildActionButtonPressed by rememberUpdatedState(isChildActionButtonPressed)
    val currentIsSettingsPanelActive by rememberUpdatedState(isSettingsPanelActive)
    val currentOnSettingsPanelOpenChanged by rememberUpdatedState(onSettingsPanelOpenChanged)

    val openExpandSpring = remember {
        spring<Float>(
            dampingRatio = 0.86f,
            stiffness = 270f,
            visibilityThreshold = 0.0005f
        )
    }
    val closeCollapseSpring = remember {
        spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 310f,
            visibilityThreshold = 0.0005f
        )
    }
    val holdReleaseSpring = remember {
        spring<Float>(
            dampingRatio = 0.72f,
            stiffness = 420f,
            visibilityThreshold = 0.001f
        )
    }

    LaunchedEffect(isSettingsPanelActive) {
        currentOnSettingsPanelOpenChanged(isSettingsPanelActive)
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnSettingsPanelOpenChanged(false)
        }
    }

    LaunchedEffect(settingsPhase, isReducedMotion) {
        when (settingsPhase) {
            SettingsPanelPhase.COLLAPSED -> {
                isSettingsContentMounted = false
                openedFromHoldCharge = false
                transitionProgressAnim.snapTo(0f)
            }

            SettingsPanelPhase.EXPANDING -> {
                isSettingsContentMounted = true
                if (isReducedMotion) {
                    holdChargeAnim.snapTo(0f)
                    transitionProgressAnim.snapTo(1f)
                    settingsPhase = SettingsPanelPhase.OPEN
                } else {
                    coroutineScope {
                        launch {
                            if (holdChargeAnim.value > 0.001f) {
                                holdChargeAnim.animateTo(0f, animationSpec = holdReleaseSpring)
                            } else {
                                holdChargeAnim.snapTo(0f)
                            }
                        }
                        transitionProgressAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = openExpandSpring
                        )
                    }
                    settingsPhase = SettingsPanelPhase.OPEN
                }
            }

            SettingsPanelPhase.OPEN -> {
                isSettingsContentMounted = true
                holdChargeAnim.snapTo(0f)
                transitionProgressAnim.snapTo(1f)
            }

            SettingsPanelPhase.COLLAPSING -> {
                openedFromHoldCharge = false
                holdChargeAnim.snapTo(0f)
                if (isReducedMotion) {
                    transitionProgressAnim.snapTo(0f)
                    isSettingsContentMounted = false
                    settingsPhase = SettingsPanelPhase.COLLAPSED
                } else {
                    // 關閉時不需持續震動，單一連續軸直接鏡像平滑收合（外框、關閉鈕與卡片同步收回，無凍結延遲）
                    transitionProgressAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = closeCollapseSpring
                    )
                    transitionProgressAnim.snapTo(0f)
                    isSettingsContentMounted = false
                    settingsPhase = SettingsPanelPhase.COLLAPSED
                }
            }
        }
    }

    val openSettingsPanel: (Boolean) -> Unit = { fromHold ->
        if (settingsPhase == SettingsPanelPhase.COLLAPSED || settingsPhase == SettingsPanelPhase.COLLAPSING) {
            openedFromHoldCharge = fromHold
            settingsPhase = SettingsPanelPhase.EXPANDING
        }
    }

    val closeSettingsPanel: () -> Unit = {
        keyboardController?.hide()
        focusManager.clearFocus()
        openedFromHoldCharge = false
        if (settingsPhase == SettingsPanelPhase.EXPANDING || settingsPhase == SettingsPanelPhase.OPEN) {
            settingsPhase = SettingsPanelPhase.COLLAPSING
        }
    }

    BackHandler(enabled = isSettingsInteractionOpen) {
        closeSettingsPanel()
    }

    val openSettingsLongClickLabel = stringResource(R.string.a11y_open_info_card_settings)
    val cardShape = remember { RoundedCornerShape(24.dp) }
    val normalBorderColor = colorScheme.outlineVariant
    val expandedBorderColor = colorScheme.primary.copy(alpha = 0.72f)
    val cardCornerRadiusPx = with(density) { 24.dp.toPx() }
    val minNaturalCardHeightPx = with(density) { 96.dp.roundToPx() }
    val normalExitShiftPx = with(density) { 8.dp.toPx() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .graphicsLayer {
                val charge = if (isReducedMotion) 0f else holdChargeAnim.value.coerceIn(0f, 1f)
                val s = lerp(1f, 0.985f, charge)
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            }
            // 零重組外層高度插值：僅於 Layout 階段讀取 transitionProgressAnim，同步 1:1 推動下方項目堆疊列表
            .layout { measurable, constraints ->
                val p = transitionProgressAnim.value.coerceAtLeast(0f)
                if (!currentIsSettingsPanelActive && p <= 0.0005f) {
                    val placeable = measurable.measure(constraints)
                    if (placeable.height >= minNaturalCardHeightPx) {
                        baseCardHeightPxHolder[0] = placeable.height
                    }
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                } else {
                    val baseHeight = baseCardHeightPxHolder[0].coerceAtLeast(minNaturalCardHeightPx)
                    val targetHeight = (baseHeight + (baseHeight + extraExpandedHeightPx) * p)
                        .roundToInt()
                        .coerceAtLeast(1)
                    val clampedHeight = targetHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
                    val placeable = measurable.measure(
                        constraints.copy(minHeight = clampedHeight, maxHeight = clampedHeight)
                    )
                    layout(placeable.width, clampedHeight) {
                        placeable.placeRelative(0, 0)
                    }
                }
            }
            .clip(cardShape)
            .clipToBounds()
            // 零重組外框線漸變：於 Draw 階段讀取蓄力與展開進度，蓄力至開啟無縫銜接藍色邊框
            .drawWithContent {
                drawContent()
                val expandP = transitionProgressAnim.value.coerceIn(0f, 1f)
                val chargeP = holdChargeAnim.value.coerceIn(0f, 1f)
                val borderBlue = when (settingsPhase) {
                    SettingsPanelPhase.OPEN -> 1f
                    SettingsPanelPhase.EXPANDING -> if (openedFromHoldCharge) 1f else expandP
                    SettingsPanelPhase.COLLAPSING -> expandP
                    SettingsPanelPhase.COLLAPSED -> chargeP
                }
                val strokePx = lerp(1f, 1.6f, borderBlue).dp.toPx()
                val halfStroke = strokePx * 0.5f
                val insetRadius = (cardCornerRadiusPx - halfStroke).coerceAtLeast(0f)
                drawRoundRect(
                    color = lerpColor(normalBorderColor, expandedBorderColor, borderBlue),
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(
                        width = (size.width - strokePx).coerceAtLeast(0f),
                        height = (size.height - strokePx).coerceAtLeast(0f)
                    ),
                    cornerRadius = CornerRadius(insetRadius, insetRadius),
                    style = Stroke(width = strokePx)
                )
            }
            .semantics {
                if (!isSettingsPanelActive) {
                    customActions = listOf(
                        CustomAccessibilityAction(openSettingsLongClickLabel) {
                            openSettingsPanel(false)
                            true
                        }
                    )
                }
            }
            .pointerInput(isSettingsPanelActive, isReducedMotion) {
                if (isSettingsPanelActive) return@pointerInput
                val touchSlop = viewConfig.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var cancelled = false
                    var fired = false
                    var rewindStarted = false
                    var holdJob: Job? = null

                    fun cancelHoldAndRewind() {
                        if (fired || cancelled) return
                        cancelled = true
                        holdJob?.cancel()
                        if (!rewindStarted) {
                            rewindStarted = true
                            scope.launch {
                                if (holdChargeAnim.value > 0.001f) {
                                    holdChargeAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                    )
                                } else {
                                    holdChargeAnim.snapTo(0f)
                                }
                            }
                        }
                    }

                    holdJob = scope.launch {
                        delay(80L)
                        if (cancelled || currentIsChildActionButtonPressed || currentIsSettingsPanelActive) {
                            return@launch
                        }
                        if (isReducedMotion) {
                            delay(300L)
                            if (!cancelled && !currentIsChildActionButtonPressed && !currentIsSettingsPanelActive) {
                                fired = true
                                tactileHaptics.performHoldChargeComplete()
                                openSettingsPanel(true)
                            }
                            return@launch
                        }
                        coroutineScope {
                            val hapticJob = launch {
                                while (isActive && !cancelled && !fired) {
                                    val p = holdChargeAnim.value.coerceIn(0f, 1f)
                                    tactileHaptics.performHoldChargePulse(p)
                                    val intervalMs = lerp(72f, 34f, p).toLong().coerceAtLeast(30L)
                                    delay(intervalMs)
                                }
                            }
                            holdChargeAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 420, easing = LinearEasing)
                            )
                            hapticJob.cancel()
                        }
                        if (!cancelled && !currentIsChildActionButtonPressed && !currentIsSettingsPanelActive) {
                            fired = true
                            tactileHaptics.performHoldChargeComplete()
                            openSettingsPanel(true)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed || currentIsChildActionButtonPressed) {
                                cancelHoldAndRewind()
                                break
                            }
                            if (fired) {
                                change.consume()
                            }
                            val dist = hypot(
                                change.position.x - down.position.x,
                                change.position.y - down.position.y
                            )
                            if (dist > touchSlop) {
                                cancelHoldAndRewind()
                                break
                            }
                            if (!change.pressed) {
                                cancelHoldAndRewind()
                                break
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        if (!fired) {
                            cancelHoldAndRewind()
                        }
                    }
                }
            }
            .testTag("capsule_progress_module"),
        shape = cardShape,
        color = colorScheme.surfaceContainerHigh,
        border = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clipToBounds()
        ) {
            // 僅於完全展開靜止（OPEN）時卸載原精簡層，展開與收合過程全程交疊溶轉、零空白斷層
            if (settingsPhase != SettingsPanelPhase.OPEN) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            val p = transitionProgressAnim.value.coerceIn(0f, 1f)
                            val a = 1f - smoothstep(0.00f, 0.36f, p)
                            alpha = a
                            val s = lerp(0.96f, 1f, a)
                            scaleX = s
                            scaleY = s
                            translationY = lerp(-normalExitShiftPx, 0f, a)
                        }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            val defaultAllSetLabel = stringResource(R.string.progress_all_set)
                            val customRemainingPrefix = displayConfig.remainingPrefix.trim()
                            val summaryText = if (uncheckedCount == 0 && totalCount > 0) {
                                displayConfig.resolveAllDoneLabel(defaultAllSetLabel)
                            } else if (customRemainingPrefix.isNotEmpty()) {
                                "$customRemainingPrefix $uncheckedCount"
                            } else {
                                stringResource(R.string.progress_left_count, uncheckedCount)
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .graphicsLayer {
                                        scaleX = badgePulse.value
                                        scaleY = badgePulse.value
                                        transformOrigin = TransformOrigin(0f, 0.7f)
                                    }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.progress_total_count, totalCount),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        // 右上角佔位（88dp x 40dp），確保與頂層雙向縮放重置／關閉鈕精準對齊不遮擋左側文字
                        Spacer(modifier = Modifier.size(width = 88.dp, height = 40.dp))
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val trackColor = colorScheme.surfaceContainerHighest
                    val dividerColor = colorScheme.surfaceContainerHigh
                    val trackPath = remember { Path() }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .graphicsLayer {
                                val currentProgress = progressProvider()
                                val over = (currentProgress - 1f).coerceAtLeast(0f)
                                scaleX = 1f + over * 0.08f
                                scaleY = 1f + over * 0.45f
                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                            }
                    ) {
                        val currentProgress = progressProvider()
                        val radius = size.height / 2f
                        val corner = CornerRadius(radius, radius)
                        trackPath.reset()
                        trackPath.addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                cornerRadius = corner
                            )
                        )
                        drawRoundRect(
                            color = trackColor,
                            cornerRadius = corner
                        )
                        val clampedProgress = currentProgress.coerceIn(0f, 1f)
                        if (clampedProgress > 0.002f) {
                            val fillWidth = (size.width * clampedProgress).coerceIn(0f, size.width)
                            clipPath(trackPath) {
                                drawRoundRect(
                                    color = accentColor,
                                    topLeft = Offset(fillWidth - size.width, 0f),
                                    size = Size(size.width, size.height),
                                    cornerRadius = corner
                                )
                            }
                        }
                        if (totalCount in 2..20) {
                            val dividerWidth = 2.5.dp.toPx()
                            for (i in 1 until totalCount) {
                                val x = size.width * (i.toFloat() / totalCount) - dividerWidth / 2f
                                drawRect(
                                    color = dividerColor,
                                    topLeft = Offset(x, 0f),
                                    size = Size(dividerWidth, size.height)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val availableTagsForFilter = remember(globalTagPool, checklistTagPool) {
                            globalTagPool + checklistTagPool
                        }
                        val activeFilterTagToken = filterState
                            .effectiveSelectedTagsForChecklist(checklistId)
                            .firstOrNull()
                        val activeFilterTagDef = remember(activeFilterTagToken, availableTagsForFilter) {
                            activeFilterTagToken?.let { token ->
                                TagCatalog.resolveSingleTagDefinition(token, availableTagsForFilter)
                            }
                        }
                        val isFilterActive = filterState.isActiveForChecklist(checklistId)
                        val filterIcon = if (activeFilterTagDef != null) {
                            TagIconCatalog.resolveTagIcon(
                                iconKey = activeFilterTagDef.iconKey,
                                scope = activeFilterTagDef.scope
                            )
                        } else {
                            Icons.Rounded.FilterList
                        }
                        val filterLongClickLabel = stringResource(R.string.a11y_filter_by_tag)
                        val filterContentDesc = if (activeFilterTagDef != null) {
                            stringResource(R.string.cd_filter_items_with_tag, activeFilterTagDef.name)
                        } else {
                            stringResource(R.string.cd_filter_items)
                        }
                        TactileIconButton(
                            onClick = onToggleFilter,
                            onLongClick = onLongClickFilter,
                            onLongClickLabel = filterLongClickLabel,
                            longPressTimeoutMs = 350L,
                            clickHaptic = TactileClickFeedback.ToggleConfirm,
                            onPressChanged = { pressed -> isChildActionButtonPressed = pressed },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("filter_checklist_button"),
                            shape = RoundedCornerShape(50),
                            containerColor = if (isFilterActive) {
                                colorScheme.tertiaryContainer
                            } else {
                                colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isFilterActive) {
                                colorScheme.onTertiaryContainer
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isFilterActive) {
                                    colorScheme.tertiary.copy(alpha = 0.5f)
                                } else {
                                    colorScheme.outlineVariant
                                }
                            )
                        ) {
                            Icon(
                                imageVector = filterIcon,
                                contentDescription = filterContentDesc,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            val isReminderActive = activeChecklistReminder != null && activeChecklistReminder.isEnabled
                            val isChecklistReminderSkipped = isReminderActive &&
                                ReminderScheduler.isPeriodicReminderSkipped(activeChecklistReminder)
                            TactileIconButton(
                                onClick = onOpenChecklistReminder,
                                onLongClick = onQuickChecklistReminder15m,
                                onLongClickLabel = stringResource(
                                    if (isReminderActive) {
                                        R.string.a11y_cancel_or_skip_reminder
                                    } else {
                                        R.string.a11y_quick_reminder_15m
                                    }
                                ),
                                longPressTimeoutMs = 350L,
                                sinkScale = 0.92f,
                                onPressChanged = { pressed -> isChildActionButtonPressed = pressed },
                                modifier = Modifier
                                    .size(40.dp)
                                    .focusRequester(reminderButtonFocusRequester)
                                    .testTag("checklist_reminder_button"),
                                shape = RoundedCornerShape(50),
                                containerColor = if (isReminderActive) {
                                    colorScheme.primaryContainer
                                } else {
                                    colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (isReminderActive) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    colorScheme.onSurfaceVariant
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isReminderActive) {
                                        colorScheme.primary.copy(alpha = 0.5f)
                                    } else {
                                        colorScheme.outlineVariant
                                    }
                                )
                            ) {
                                Icon(
                                    imageVector = when {
                                        isChecklistReminderSkipped -> Icons.Rounded.NotificationsPaused
                                        isReminderActive -> Icons.Rounded.Notifications
                                        hasAnyActiveItemReminder -> Icons.Rounded.Notifications
                                        else -> Icons.Rounded.NotificationsNone
                                    },
                                    contentDescription = stringResource(R.string.cd_checklist_reminder),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            TactileIconButton(
                                onClick = onRenameChecklist,
                                onLongClick = onLongClickRenameChecklist,
                                onLongClickLabel = stringResource(R.string.a11y_customize_app_colors),
                                longPressTimeoutMs = 350L,
                                onPressChanged = { pressed -> isChildActionButtonPressed = pressed },
                                modifier = Modifier
                                    .size(40.dp)
                                    .focusRequester(renameButtonFocusRequester)
                                    .testTag("rename_checklist_button"),
                                shape = RoundedCornerShape(50),
                                containerColor = colorScheme.surfaceContainerHighest,
                                contentColor = colorScheme.onSurfaceVariant,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.cd_rename_checklist),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            TactileIconButton(
                                onClick = onDeleteChecklist,
                                enabled = canDeleteChecklist,
                                onPressChanged = { pressed -> isChildActionButtonPressed = pressed },
                                modifier = Modifier
                                    .size(40.dp)
                                    .focusRequester(deleteButtonFocusRequester)
                                    .testTag("delete_checklist_button"),
                                shape = RoundedCornerShape(50),
                                containerColor = colorScheme.errorContainer.copy(alpha = 0.72f),
                                contentColor = colorScheme.onErrorContainer,
                                disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                                disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (canDeleteChecklist) {
                                        colorScheme.error.copy(alpha = 0.35f)
                                    } else {
                                        colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    }
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(
                                        if (canDeleteChecklist) {
                                            R.string.cd_delete_checklist
                                        } else {
                                            R.string.cd_delete_checklist_disabled
                                        }
                                    ),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isSettingsContentMounted) {
                InfoCardSettingsPanelContent(
                    checklistId = checklistId,
                    initialCardIndex = lastSettingsCardIndex.coerceIn(0, 3),
                    onActiveCardIndexChanged = { idx -> lastSettingsCardIndex = idx.coerceIn(0, 3) },
                    checklistTagPool = checklistTagPool,
                    onCreateTagInPool = onCreateTagInPool,
                    onUpdateTagInPool = onUpdateTagInPool,
                    onDeleteTagFromPool = onDeleteTagFromPool,
                    totalItemCount = totalCount,
                    archivedCount = archivedCount,
                    archivedItems = archivedItems,
                    onUnarchiveItem = onUnarchiveItem,
                    onDeleteArchivedItemForever = onDeleteArchivedItemForever,
                    onImportFromClipboard = {
                        onImportFromClipboard {
                            closeSettingsPanel()
                        }
                    },
                    onExportTextToClipboard = onExportTextToClipboard,
                    onExportJsonToClipboard = onExportJsonToClipboard,
                    onExportJsonToFile = onExportJsonToFile,
                    displayConfig = displayConfig,
                    onUpdateDisplayConfig = onUpdateDisplayConfig,
                    onResetDisplayConfig = onResetDisplayConfig,
                    onSettingsTextInputFocusChanged = onSettingsTextInputFocusChanged,
                    headerRevealProvider = { smoothstep(0.22f, 0.72f, transitionProgressAnim.value) },
                    activeCardRevealProvider = { smoothstep(0.24f, 0.82f, transitionProgressAnim.value) },
                    neighborCardsRevealProvider = { smoothstep(0.46f, 1.00f, transitionProgressAnim.value) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        // 鎖定於 2x + 16dp 目標高度，避免展開彈簧或高度變化期間反覆重測內部輪播造成卡頓，同時保留完整卡片捲動高度
                        .layout { measurable, constraints ->
                            val fixedHeight = (
                                baseCardHeightPxHolder[0].coerceAtLeast(minNaturalCardHeightPx) * 2 +
                                    extraExpandedHeightPx
                                ).coerceAtLeast(1)
                            val placeable = measurable.measure(
                                constraints.copy(minHeight = fixedHeight, maxHeight = fixedHeight)
                            )
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                )
            }

            // 右上角單一變形膠囊按鈕：以原「資訊卡重置鈕」右上角為固定錨點，開關時同步水平 (88dp⇄30dp) 與垂直 (40dp⇄30dp) 平滑縮放切換
            val hasCheckedItems = totalCount > uncheckedCount
            val isCloseRole = isSettingsInteractionOpen
            val morphButtonEnabled = isCloseRole || hasCheckedItems
            val morphButtonLabel = stringResource(
                if (isCloseRole) R.string.action_close else R.string.action_reset_all
            )
            val resetBtnWidthPx = with(density) { 88.dp.toPx() }
            val resetBtnHeightPx = with(density) { 40.dp.toPx() }
            val closeBtnSizePx = with(density) { 30.dp.toPx() }
            val resetBgColor = if (hasCheckedItems) {
                colorScheme.surfaceContainerHighest
            } else {
                colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
            }
            val resetBorderColor = if (hasCheckedItems) {
                colorScheme.outlineVariant
            } else {
                colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
            val closeBgColor = colorScheme.surfaceContainerHighest
            val closeBorderColor = colorScheme.outlineVariant
            val morphStrokeWidthPx = with(density) { 1.dp.toPx() }
            val morphShape = remember { RoundedCornerShape(50) }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 18.dp)
                    .layout { measurable, _ ->
                        val m = smoothstep(0.05f, 0.85f, transitionProgressAnim.value.coerceIn(0f, 1f))
                        val wPx = lerp(resetBtnWidthPx, closeBtnSizePx, m).roundToInt().coerceAtLeast(1)
                        val hPx = lerp(resetBtnHeightPx, closeBtnSizePx, m).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(wPx, hPx) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                    // [INV-05] 須先套用 slideOutCancelClickable（內含縮放 graphicsLayer 與按壓暗化），再繪製背景與邊框，避免按壓縮小時外層 1x 背景露出一圈淺色邊
                    .slideOutCancelClickable(
                        enabled = morphButtonEnabled,
                        shape = morphShape,
                        role = Role.Button,
                        clickHaptic = if (isCloseRole) {
                            TactileClickFeedback.LightClick
                        } else {
                            TactileClickFeedback.ToggleConfirm
                        },
                        onPressChanged = { pressed ->
                            if (!currentIsSettingsPanelActive) {
                                isChildActionButtonPressed = pressed
                            }
                        },
                        onClick = {
                            if (isCloseRole) {
                                closeSettingsPanel()
                            } else {
                                onReset()
                            }
                        }
                    )
                    .clip(morphShape)
                    .drawBehind {
                        val m = smoothstep(0.05f, 0.85f, transitionProgressAnim.value.coerceIn(0f, 1f))
                        val bgColor = lerpColor(resetBgColor, closeBgColor, m)
                        val borderColor = lerpColor(resetBorderColor, closeBorderColor, m)
                        val corner = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                        drawRoundRect(color = bgColor, cornerRadius = corner)
                        val half = morphStrokeWidthPx * 0.5f
                        val insetRadius = (size.height * 0.5f - half).coerceAtLeast(0f)
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(half, half),
                            size = Size(
                                width = (size.width - morphStrokeWidthPx).coerceAtLeast(0f),
                                height = (size.height - morphStrokeWidthPx).coerceAtLeast(0f)
                            ),
                            cornerRadius = CornerRadius(insetRadius, insetRadius),
                            style = Stroke(width = morphStrokeWidthPx)
                        )
                    }
                    .semantics {
                        contentDescription = morphButtonLabel
                    }
                    .testTag(if (isCloseRole) "close_info_card_settings_button" else "reset_checklist_button"),
                contentAlignment = Alignment.Center
            ) {
                val resetContentColor = if (hasCheckedItems) {
                    colorScheme.onSurface
                } else {
                    colorScheme.onSurface.copy(alpha = 0.38f)
                }
                Row(
                    modifier = Modifier
                        .requiredSize(width = 88.dp, height = 40.dp)
                        .clearAndSetSemantics { }
                        .graphicsLayer {
                            val m = smoothstep(0.05f, 0.85f, transitionProgressAnim.value.coerceIn(0f, 1f))
                            val fade = (1f - m / 0.48f).coerceIn(0f, 1f)
                            alpha = fade
                            val s = lerp(0.82f, 1f, fade)
                            scaleX = s
                            scaleY = s
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = resetContentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_reset_all),
                        style = MaterialTheme.typography.labelLarge,
                        color = resetContentColor,
                        maxLines = 1
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .clearAndSetSemantics { }
                        .graphicsLayer {
                            val m = smoothstep(0.05f, 0.85f, transitionProgressAnim.value.coerceIn(0f, 1f))
                            val fade = ((m - 0.42f) / 0.53f).coerceIn(0f, 1f)
                            alpha = fade
                            val s = lerp(0.60f, 1f, fade)
                            scaleX = s
                            scaleY = s
                            rotationZ = lerp(-90f, 0f, fade)
                        }
                )
            }
        }
    }
}
