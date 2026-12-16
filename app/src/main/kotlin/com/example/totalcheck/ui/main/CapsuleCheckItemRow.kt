package com.example.totalcheck.ui.main

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ReminderEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlin.math.abs

private class CheckedStateTracker(var value: Boolean)
private class EditSizeTransitionTracker(var lastIsEditing: Boolean)
private class ReminderRenderCache(
    var reminder: ReminderEntity? = null,
    var skippedOnce: Boolean = false
)

/**
 * UI-24 項目卡片（含 UI-25 項目狀態指示條、UI-26 項目名稱、UI-30 項目編輯鈕、UI-31 項目拖曳手把，
 * 並組合 HoldToDeleteGestureState、CapsuleItemInlineEditor、CapsuleItemStatusFlipWindow 與
 * CapsuleCheckItemSubComponents）。
 */
@Composable
fun CapsuleCheckItemRow(
    item: CheckItemEntity,
    onToggle: () -> Unit,
    isEditing: Boolean = false,
    isDimmedByOtherEdit: Boolean = false,
    editFocusProgressProvider: () -> Float = { 0f },
    isFloatingDragged: Boolean = false,
    hasAutoRestore: Boolean = false,
    displayConfig: ChecklistDisplayConfig = ChecklistDisplayConfig(),
    tagPool: ImmutableList<TagDefinition> = ImmutableList(emptyList()),
    activeItemReminder: ReminderEntity? = null,
    onOpenItemReminder: () -> Unit = {},
    onQuickItemReminder15m: () -> Unit = {},
    holdDeleteFillDurationMsProvider: () -> Int = { 800 },
    stackDepthProvider: () -> Float = { 0f },
    isCompressedProvider: () -> Boolean = { false },
    onCompressedClick: (() -> Unit)? = null,
    resetWaveKey: Int = 0,
    resetDelayMs: Int? = null,
    resetTriggeredAtMillis: Long = 0L,
    onStartEdit: () -> Unit = {},
    onEditTags: () -> Unit = {},
    onEditDraftChanged: ((String) -> Unit)? = null,
    onConfirmEdit: (String) -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onLongClickItemTags: () -> Unit = {},
    onArchive: () -> Unit = {},
    onMigrate: (String) -> Unit = {},
    onDelete: () -> Unit = {},
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val density = LocalDensity.current
    val keyboardFocusController = LocalKeyboardFocusVisible.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalReducedMotion.current
    val currentOnToggle by rememberUpdatedState(onToggle)
    val currentOnQuickItemReminder15m by rememberUpdatedState(onQuickItemReminder15m)
    val currentHoldDeleteFillDurationMsProvider by rememberUpdatedState(holdDeleteFillDurationMsProvider)
    val currentIsCompressedProvider by rememberUpdatedState(isCompressedProvider)
    val currentOnCompressedClick by rememberUpdatedState(onCompressedClick)
    val currentOnDelete by rememberUpdatedState(onDelete)

    // Staggered Bulk Selection (一鍵重置錯峰波浪)
    val isInActiveWave = !isReducedMotion &&
        resetWaveKey > 0 &&
        resetDelayMs != null &&
        resetTriggeredAtMillis > 0L &&
        (SystemClock.uptimeMillis() - resetTriggeredAtMillis) < (resetDelayMs + 450L)

    var visualChecked by remember(item.id) {
        mutableStateOf(if (isInActiveWave) true else item.isChecked)
    }
    var lastConsumedWaveKey by remember(item.id) { mutableIntStateOf(0) }
    var isWaveWaitingOrAnimating by remember(item.id) { mutableStateOf(false) }
    val previousCheckedTracker = remember(item.id) { CheckedStateTracker(item.isChecked) }
    val wavePulseScale = remember(item.id) { Animatable(1f) }
    val checkedProgress = remember(item.id) {
        Animatable(if (visualChecked && !isEditing) 1f else 0f)
    }

    val resolvedTags = remember(item.tags, tagPool) {
        TagCatalog.resolveItemTagDefinitions(item.tags, tagPool.items)
    }
    var isShowingTagsFace by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(isEditing) {
        if (isEditing && isShowingTagsFace) {
            isShowingTagsFace = false
        }
    }

    if (resetWaveKey > 0) {
        LaunchedEffect(resetWaveKey) {
            val delayMs = resetDelayMs
            if (resetWaveKey != lastConsumedWaveKey) {
                if (delayMs != null && !isReducedMotion) {
                    val elapsed = (SystemClock.uptimeMillis() - resetTriggeredAtMillis).coerceAtLeast(0L)
                    if (elapsed < delayMs + 450L) {
                        lastConsumedWaveKey = resetWaveKey
                        isWaveWaitingOrAnimating = true
                        visualChecked = true
                        wavePulseScale.snapTo(1f)
                        val remainingDelay = (delayMs.toLong() - elapsed).coerceAtLeast(0L)
                        if (remainingDelay > 0L) {
                            delay(remainingDelay)
                        }
                        if (!isWaveWaitingOrAnimating) return@LaunchedEffect
                        visualChecked = false
                        isWaveWaitingOrAnimating = false
                        wavePulseScale.animateTo(
                            targetValue = 1.045f,
                            animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f)
                        )
                        wavePulseScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f)
                        )
                    } else {
                        lastConsumedWaveKey = resetWaveKey
                    }
                } else {
                    lastConsumedWaveKey = resetWaveKey
                }
            }
        }
    }

    if (item.isChecked != previousCheckedTracker.value || isWaveWaitingOrAnimating || isInActiveWave) {
        LaunchedEffect(item.isChecked) {
            val wasChecked = previousCheckedTracker.value
            previousCheckedTracker.value = item.isChecked
            if (item.isChecked) {
                if (!wasChecked || !isWaveWaitingOrAnimating) {
                    isWaveWaitingOrAnimating = false
                    visualChecked = true
                    wavePulseScale.snapTo(1f)
                }
            } else {
                val elapsedSinceReset = if (resetTriggeredAtMillis > 0L) {
                    (SystemClock.uptimeMillis() - resetTriggeredAtMillis).coerceAtLeast(0L)
                } else {
                    Long.MAX_VALUE
                }
                val expectingWave = !isReducedMotion &&
                    resetWaveKey > 0 &&
                    resetDelayMs != null &&
                    elapsedSinceReset < (resetDelayMs + 450L) &&
                    (resetWaveKey != lastConsumedWaveKey || isWaveWaitingOrAnimating)
                if (!expectingWave) {
                    isWaveWaitingOrAnimating = false
                    visualChecked = false
                }
            }
        }
    }

    // 嚴禁於 Composition 階段讀取 checkedProgress.value，於 LaunchedEffect 內部判斷差值避免勾選動畫逐幀重組
    val targetCheckedProgress = if (visualChecked && !isEditing) 1f else 0f
    LaunchedEffect(targetCheckedProgress, isReducedMotion) {
        val needsSync = abs(checkedProgress.targetValue - targetCheckedProgress) > 0.0001f ||
            abs(checkedProgress.value - targetCheckedProgress) > 0.0005f
        if (!needsSync) return@LaunchedEffect
        if (isReducedMotion) {
            checkedProgress.snapTo(targetCheckedProgress)
        } else if (targetCheckedProgress > checkedProgress.value) {
            checkedProgress.animateTo(
                targetValue = targetCheckedProgress,
                animationSpec = spring(
                    dampingRatio = 0.68f,
                    stiffness = 460f,
                    visibilityThreshold = 0.001f
                )
            )
        } else {
            checkedProgress.animateTo(
                targetValue = targetCheckedProgress,
                animationSpec = spring(
                    dampingRatio = 0.88f,
                    stiffness = 480f,
                    visibilityThreshold = 0.001f
                )
            )
        }
    }

    val holdGestureState = rememberHoldToDeleteGestureState(item.id)
    var isCardFocused by remember(item.id) { mutableStateOf(false) }
    val cornerRadiusPx = with(density) { 24.dp.toPx() }
    val ringStrokePx = with(density) { 2.5.dp.toPx() }

    val currentVisualChecked by rememberUpdatedState(visualChecked)
    val currentItemChecked by rememberUpdatedState(item.isChecked)
    val currentIsEditing by rememberUpdatedState(isEditing)

    LaunchedEffect(item.isChecked, visualChecked, isEditing) {
        holdGestureState.cancelHoldAndRewind(scope)
    }

    val triggerToggleOptimistic = remember(item.id, holdGestureState, scope) {
        {
            holdGestureState.cancelHoldAndRewind(scope)
            isWaveWaitingOrAnimating = false
            visualChecked = !currentVisualChecked
            currentOnToggle()
        }
    }

    val pressScale = animateFloatAsState(
        targetValue = when {
            isFloatingDragged -> 1.03f
            holdGestureState.isPressed && !isEditing && !holdGestureState.isDeleting -> 0.97f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "capsulePressScale"
    )
    val uncheckedContainerColor = colorScheme.surfaceContainerHigh
    val checkedContainerColor = colorScheme.surfaceContainerLow
    val uncheckedBorderColor = when {
        isFloatingDragged || isEditing -> colorScheme.primary
        hasAutoRestore -> colorScheme.primary.copy(alpha = 0.72f)
        else -> colorScheme.tertiary.copy(alpha = 0.55f)
    }
    val checkedBorderColor = when {
        isFloatingDragged || isEditing -> colorScheme.primary
        hasAutoRestore -> colorScheme.primary.copy(alpha = 0.45f)
        else -> colorScheme.outlineVariant.copy(alpha = 0.4f)
    }
    val ringTrackBorderColor = colorScheme.outlineVariant.copy(alpha = 0.45f)
    val ringFillColor = colorScheme.errorContainer.copy(alpha = 0.72f)
    val uncheckedIndicatorColor = if (isEditing || hasAutoRestore) colorScheme.primary else colorScheme.tertiary
    val checkedIndicatorColor = if (isEditing || hasAutoRestore) colorScheme.primary else colorScheme.outline
    val uncheckedBadgeBgColor = colorScheme.tertiaryContainer
    val checkedBadgeBgColor = colorScheme.surfaceContainerHighest

    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val statusCheckedLabel = displayConfig.resolveCheckedLabel(stringResource(R.string.status_checked))
    val statusUncheckedLabel = displayConfig.resolveUncheckedLabel(stringResource(R.string.status_unchecked))
    val markUncheckedActionLabel = stringResource(R.string.a11y_mark_unchecked)
    val markCheckedActionLabel = stringResource(R.string.a11y_mark_checked)
    val dragReorderDescription = stringResource(R.string.cd_drag_reorder_item, item.label)
    val moveUpActionLabel = stringResource(R.string.a11y_move_up)
    val moveDownActionLabel = stringResource(R.string.a11y_move_down)
    val quickReminder15mLabel = stringResource(R.string.a11y_quick_reminder_15m)
    val cancelOrSkipReminderLabel = stringResource(R.string.a11y_cancel_or_skip_reminder)
    val itemReminderActionLabel = stringResource(R.string.cd_item_reminder, item.label)
    val toggleTagsFaceActionLabel = stringResource(
        if (isShowingTagsFace) R.string.a11y_hide_item_tags else R.string.a11y_show_item_tags
    )
    val hasActiveReminder = activeItemReminder != null && activeItemReminder.isEnabled
    val isSkippedOnce = hasActiveReminder &&
        ReminderScheduler.isPeriodicReminderSkipped(activeItemReminder)
    val reminderRenderCache = remember(item.id) { ReminderRenderCache() }
    SideEffect {
        if (hasActiveReminder && activeItemReminder != null) {
            reminderRenderCache.reminder = activeItemReminder
            reminderRenderCache.skippedOnce = isSkippedOnce
        }
    }
    val reminderEnterTransition = remember(isReducedMotion) {
        if (isReducedMotion) {
            EnterTransition.None
        } else {
            expandHorizontally(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                expandFrom = Alignment.End
            ) + fadeIn(animationSpec = tween(durationMillis = 180))
        }
    }
    val reminderExitTransition = remember(isReducedMotion) {
        if (isReducedMotion) {
            ExitTransition.None
        } else {
            shrinkHorizontally(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f),
                shrinkTowards = Alignment.End
            ) + fadeOut(animationSpec = tween(durationMillis = 140))
        }
    }

    var localOptimisticLabel by remember(item.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.label) {
        if (localOptimisticLabel != null && item.label == localOptimisticLabel) {
            localOptimisticLabel = null
        }
    }
    val displayedLabel = localOptimisticLabel?.takeIf { it != item.label } ?: item.label

    val cardShape = remember { RoundedCornerShape(24.dp) }
    val checkedProgressProvider = remember(checkedProgress) { { checkedProgress.value } }
    val wavePulseScaleProvider = remember(wavePulseScale) { { wavePulseScale.value } }
    val setChildButtonPressed = remember(holdGestureState) {
        { pressed: Boolean -> holdGestureState.isChildButtonPressed = pressed }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("check_item_card_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val exit = holdGestureState.deleteExitProgress.value
                    val totalScale = pressScale.value * wavePulseScale.value * lerp(1f, 0.88f, exit)
                    scaleX = totalScale
                    scaleY = totalScale
                    alpha = lerp(1f, 0f, exit)
                    val focusP = if (isReducedMotion) 0f else editFocusProgressProvider().coerceIn(0f, 1f)
                    val focusLiftPx = if (focusP > 0.001f) lerp(0f, 10.dp.toPx(), focusP) else 0f
                    val targetElevation = if (isFloatingDragged) 14.dp.toPx() else focusLiftPx
                    shadowElevation = targetElevation
                    if (targetElevation > 0.5f) {
                        shape = cardShape
                        clip = false
                    }
                }
                .then(
                    if (isFloatingDragged) {
                        Modifier.shadow(elevation = 10.dp, shape = cardShape, clip = false)
                    } else {
                        Modifier
                    }
                )
                .drawBehind {
                    val t = checkedProgress.value.coerceIn(0f, 1f)
                    val ringProgress = holdGestureState.holdRingProgress.value.coerceIn(0f, 1f)
                    val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                    drawRoundRect(
                        color = lerpColor(uncheckedContainerColor, checkedContainerColor, t),
                        cornerRadius = corner
                    )
                    // 貼合外框之平常未填充進度環（底環）與長按填滿進度弧（頂環）
                    val baseBorderStrokePx = if (isFloatingDragged) {
                        2.dp.toPx()
                    } else {
                        lerp(1.5f, 1f, t).dp.toPx()
                    }
                    val showCardFocusRing = isCardFocused &&
                        keyboardFocusController.isKeyboardFocusVisible &&
                        !isEditing &&
                        ringProgress <= 0.001f
                    val baseBorderColor = when {
                        ringProgress > 0.001f -> ringTrackBorderColor
                        showCardFocusRing -> colorScheme.primary
                        else -> lerpColor(uncheckedBorderColor, checkedBorderColor, t)
                    }
                    val effectiveBorderStrokePx = if (showCardFocusRing) 2.dp.toPx() else baseBorderStrokePx
                    drawRoundRect(
                        color = baseBorderColor,
                        cornerRadius = corner,
                        style = Stroke(width = effectiveBorderStrokePx)
                    )
                    holdGestureState.drawHoldDeleteRing(
                        drawScope = this,
                        ringProgress = ringProgress,
                        cornerRadiusPx = cornerRadiusPx,
                        ringStrokePx = ringStrokePx,
                        ringFillColor = ringFillColor
                    )
                }
                .onFocusChanged { isCardFocused = it.isFocused }
                .focusable(enabled = !isEditing && !holdGestureState.isDeleting && !isDimmedByOtherEdit)
                .onKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                        event.nativeKeyEvent.repeatCount == 0 &&
                        !isEditing &&
                        !holdGestureState.isDeleting &&
                        !isDimmedByOtherEdit
                    ) {
                        when (event.key) {
                            Key.Spacebar, Key.Enter, Key.NumPadEnter -> {
                                if (currentIsCompressedProvider()) {
                                    currentOnCompressedClick?.invoke()
                                } else {
                                    triggerToggleOptimistic()
                                }
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
                .semantics {
                    stateDescription = if (visualChecked) statusCheckedLabel else statusUncheckedLabel
                    if (!isEditing && !holdGestureState.isDeleting && !isDimmedByOtherEdit) {
                        onClick(label = if (visualChecked) markUncheckedActionLabel else markCheckedActionLabel) {
                            if (currentIsCompressedProvider()) {
                                currentOnCompressedClick?.invoke()
                            } else {
                                triggerToggleOptimistic()
                            }
                            true
                        }
                        if (!currentIsCompressedProvider()) {
                            customActions = buildList {
                                add(
                                    CustomAccessibilityAction(itemReminderActionLabel) {
                                        onOpenItemReminder()
                                        true
                                    }
                                )
                                add(
                                    CustomAccessibilityAction(
                                        if (hasActiveReminder) cancelOrSkipReminderLabel else quickReminder15mLabel
                                    ) {
                                        currentOnQuickItemReminder15m()
                                        true
                                    }
                                )
                                add(
                                    CustomAccessibilityAction(toggleTagsFaceActionLabel) {
                                        isShowingTagsFace = !isShowingTagsFace
                                        true
                                    }
                                )
                            }
                        }
                    }
                }
                .holdToDeleteCardGesture(
                    itemId = item.id,
                    state = holdGestureState,
                    scope = scope,
                    tactileHaptics = tactileHaptics,
                    isEditing = isEditing,
                    isDimmedByOtherEdit = isDimmedByOtherEdit,
                    isReducedMotion = isReducedMotion,
                    isEditingProvider = { currentIsEditing },
                    itemCheckedProvider = { currentItemChecked },
                    visualCheckedProvider = { currentVisualChecked },
                    isCompressedProvider = { currentIsCompressedProvider() },
                    onCompressedClickProvider = { currentOnCompressedClick },
                    holdDeleteFillDurationMsProvider = { currentHoldDeleteFillDurationMsProvider() },
                    onToggleOptimistic = triggerToggleOptimistic,
                    onDelete = { currentOnDelete() }
                )
        ) {
            val editSizeTracker = remember(item.id) { EditSizeTransitionTracker(isEditing) }
            val isEditSizeTransition = isEditing || editSizeTracker.lastIsEditing != isEditing
            SideEffect {
                editSizeTracker.lastIsEditing = isEditing
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (isReducedMotion || isEditSizeTransition) {
                            snap()
                        } else {
                            spring(dampingRatio = 0.82f, stiffness = 420f)
                        },
                        alignment = Alignment.Center
                    )
                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                    .graphicsLayer {
                        alpha = lerp(1f, 0.45f, checkedProgress.value.coerceIn(0f, 1f))
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // UI-25 項目狀態指示條
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(24.dp)
                        .graphicsLayer {
                            val extra = (wavePulseScale.value - 1f) * 2.2f
                            scaleX = 1f + extra * 0.5f
                            scaleY = 1f + extra
                        }
                        .drawBehind {
                            val r = size.width / 2f
                            drawRoundRect(
                                color = lerpColor(
                                    uncheckedIndicatorColor,
                                    checkedIndicatorColor,
                                    checkedProgress.value.coerceIn(0f, 1f)
                                ),
                                cornerRadius = CornerRadius(r, r)
                            )
                        }
                )
                Spacer(modifier = Modifier.width(8.dp))

                if (isEditing) {
                    CapsuleItemInlineEditor(
                        itemId = item.id,
                        initialLabel = displayedLabel,
                        fallbackLabel = item.label,
                        onEditDraftChanged = onEditDraftChanged,
                        onOptimisticLabelSet = { localOptimisticLabel = it },
                        onConfirmEdit = onConfirmEdit,
                        onCancelEdit = onCancelEdit,
                        onArchive = onArchive,
                        onMigrate = onMigrate,
                        onChildButtonPressedChange = setChildButtonPressed
                    )
                } else {
                    // UI-26 項目名稱
                    Text(
                        text = displayedLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (visualChecked) FontWeight.Normal else FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        textDecoration = if (visualChecked) TextDecoration.LineThrough else TextDecoration.None,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    AnimatedVisibility(
                        visible = hasActiveReminder,
                        enter = reminderEnterTransition,
                        exit = reminderExitTransition
                    ) {
                        val badgeReminder = if (hasActiveReminder) activeItemReminder else reminderRenderCache.reminder
                        val badgeSkippedOnce = if (hasActiveReminder) isSkippedOnce else reminderRenderCache.skippedOnce
                        if (badgeReminder != null) {
                            CapsuleItemReminderTimeBadge(
                                itemId = item.id,
                                activeItemReminder = badgeReminder,
                                isSkippedOnce = badgeSkippedOnce
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    CapsuleItemStatusFlipWindow(
                        itemId = item.id,
                        displayedLabel = displayedLabel,
                        isEditing = isEditing,
                        isDeleting = holdGestureState.isDeleting,
                        visualChecked = visualChecked,
                        isReducedMotion = isReducedMotion,
                        isShowingTagsFace = isShowingTagsFace,
                        onShowingTagsFaceChange = { isShowingTagsFace = it },
                        statusUncheckedLabel = statusUncheckedLabel,
                        statusCheckedLabel = statusCheckedLabel,
                        hasActiveReminder = hasActiveReminder,
                        isSkippedOnce = isSkippedOnce,
                        resolvedTags = resolvedTags,
                        toggleTagsFaceActionLabel = toggleTagsFaceActionLabel,
                        uncheckedBadgeBgColor = uncheckedBadgeBgColor,
                        checkedBadgeBgColor = checkedBadgeBgColor,
                        checkedProgressProvider = checkedProgressProvider,
                        wavePulseScaleProvider = wavePulseScaleProvider,
                        isCompressedProvider = currentIsCompressedProvider,
                        onCompressedClick = currentOnCompressedClick,
                        onChildButtonPressedChange = setChildButtonPressed,
                        onOpenItemReminder = onOpenItemReminder,
                        onQuickItemReminder15m = currentOnQuickItemReminder15m,
                        onEditTags = onEditTags,
                        onLongClickItemTags = onLongClickItemTags,
                        onTriggerToggleOptimistic = triggerToggleOptimistic
                    )
                    // UI-30 項目編輯鈕
                    TactileIconButton(
                        onClick = {
                            if (currentIsCompressedProvider()) {
                                currentOnCompressedClick?.invoke()
                            } else {
                                onStartEdit()
                            }
                        },
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("edit_item_button_${item.id}"),
                        contentColor = colorScheme.onSurfaceVariant,
                        onPressChanged = setChildButtonPressed
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.cd_edit_item_name),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // UI-31 六點拖曳手把（位於最右側 34.dp 槽位，支援即時觸控拖曳、鍵盤上下移動及無障礙自訂操作）
                    var isHandleFocused by remember(item.id) { mutableStateOf(false) }
                    val focusRingColor = colorScheme.primary
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("drag_handle_${item.id}")
                            .drawBehind {
                                if (isHandleFocused && keyboardFocusController.isKeyboardFocusVisible) {
                                    val r = 10.dp.toPx()
                                    drawRoundRect(
                                        color = focusRingColor,
                                        cornerRadius = CornerRadius(r, r),
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                }
                            }
                            .onFocusChanged { isHandleFocused = it.isFocused }
                            .focusable(enabled = !isDimmedByOtherEdit)
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && !isDimmedByOtherEdit && !currentIsCompressedProvider()) {
                                    when (event.key) {
                                        Key.DirectionUp -> {
                                            if (canMoveUp && onMoveUp != null) {
                                                onMoveUp()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        Key.DirectionDown -> {
                                            if (canMoveDown && onMoveDown != null) {
                                                onMoveDown()
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                        else -> false
                                    }
                                } else {
                                    false
                                }
                            }
                            .semantics {
                                contentDescription = dragReorderDescription
                                val actions = buildList {
                                    if (canMoveUp && onMoveUp != null) {
                                        add(CustomAccessibilityAction(moveUpActionLabel) { onMoveUp(); true })
                                    }
                                    if (canMoveDown && onMoveDown != null) {
                                        add(CustomAccessibilityAction(moveDownActionLabel) { onMoveDown(); true })
                                    }
                                }
                                if (actions.isNotEmpty()) {
                                    customActions = actions
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DragIndicator,
                            contentDescription = null,
                            tint = if (isFloatingDragged) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!isFloatingDragged) {
                Spacer(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val depth = stackDepthProvider().coerceIn(0f, 4f)
                            val maxDim = if (isDarkSurface) 0.42f else 0.22f
                            val stepDim = if (isDarkSurface) 0.11f else 0.055f
                            alpha = if (depth > 0.005f) (depth * stepDim).coerceIn(0f, maxDim) else 0f
                        }
                        .drawBehind {
                            val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                            drawRoundRect(
                                color = Color.Black,
                                cornerRadius = corner
                            )
                        }
                )
            }
        }
    }
}
