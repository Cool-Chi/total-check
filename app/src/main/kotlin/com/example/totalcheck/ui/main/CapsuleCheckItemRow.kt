package com.example.totalcheck.ui.main

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private class CheckedStateTracker(var value: Boolean)

/**
 * UI-24 項目卡片（含 UI-25 項目狀態指示條、UI-26 項目名稱、UI-30 項目編輯鈕、UI-31 項目拖曳手把與
 * UI-33 項目長按刪除環，並整合 CapsuleCheckItemSubComponents 中之提醒時間、狀態翻轉窗與編輯工具列）。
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
    tagPool: List<TagDefinition> = emptyList(),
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
        TagCatalog.resolveItemTagDefinitions(item.tags, tagPool)
    }
    var isShowingTagsFace by remember(item.id) { mutableStateOf(false) }
    if (isEditing && isShowingTagsFace) {
        isShowingTagsFace = false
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

    val targetCheckedProgress = if (visualChecked && !isEditing) 1f else 0f
    val needsCheckedProgressSync = abs(checkedProgress.targetValue - targetCheckedProgress) > 0.0001f ||
        abs(checkedProgress.value - targetCheckedProgress) > 0.0005f
    if (needsCheckedProgressSync) {
        LaunchedEffect(targetCheckedProgress, isReducedMotion) {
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
    }

    // Hold-to-Delete Perimeter Ring (按住 120ms 後外圈 24dp 進度環線性填滿刪除，中途放開/移出/取消於 300ms 內退回)
    var isPressed by remember(item.id) { mutableStateOf(false) }
    var isDeleting by remember(item.id) { mutableStateOf(false) }
    var isCardFocused by remember(item.id) { mutableStateOf(false) }
    var isChildButtonPressed by remember(item.id) { mutableStateOf(false) }
    val holdRingProgress = remember(item.id) { Animatable(0f) }
    val deleteExitProgress = remember(item.id) { Animatable(0f) }
    var holdAnimJob by remember(item.id) { mutableStateOf<Job?>(null) }

    DisposableEffect(item.id) {
        onDispose {
            holdAnimJob?.cancel()
            holdAnimJob = null
        }
    }

    val cornerRadiusPx = with(density) { 24.dp.toPx() }
    val ringStrokePx = with(density) { 2.5.dp.toPx() }
    val perimeterPath = remember(item.id) { Path() }
    val progressSegmentPath = remember(item.id) { Path() }
    val pathMeasure = remember(item.id) { PathMeasure() }
    var cachedRingSize by remember(item.id) { mutableStateOf(Size.Zero) }

    val triggerHoldDelete: () -> Unit = {
        if (!isDeleting) {
            isDeleting = true
            isPressed = false
            tactileHaptics.performHoldChargeComplete()
            if (isReducedMotion) {
                currentOnDelete()
            } else {
                scope.launch {
                    deleteExitProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 160, easing = LinearEasing)
                    )
                    currentOnDelete()
                }
            }
        }
    }

    val startRewindRing: () -> Unit = {
        holdAnimJob?.cancel()
        holdAnimJob = scope.launch {
            val current = holdRingProgress.value
            if (current > 0f) {
                val rewindDuration = (300f * current).roundToInt().coerceIn(80, 300)
                holdRingProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = rewindDuration, easing = LinearEasing)
                )
            }
        }
    }

    val currentVisualChecked by rememberUpdatedState(visualChecked)
    val currentItemChecked by rememberUpdatedState(item.isChecked)
    val currentIsEditing by rememberUpdatedState(isEditing)
    val currentIsChildButtonPressed by rememberUpdatedState(isChildButtonPressed)

    val cancelHoldAndRewind: () -> Unit = {
        if (isPressed || holdRingProgress.value > 0.001f || holdAnimJob?.isActive == true) {
            isPressed = false
            startRewindRing()
        }
    }

    LaunchedEffect(item.isChecked, visualChecked, isEditing) {
        cancelHoldAndRewind()
    }

    val triggerToggleOptimistic: () -> Unit = {
        cancelHoldAndRewind()
        isWaveWaitingOrAnimating = false
        visualChecked = !visualChecked
        currentOnToggle()
    }

    val pressScale = animateFloatAsState(
        targetValue = when {
            isFloatingDragged -> 1.03f
            isPressed && !isEditing && !isDeleting -> 0.97f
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
    var lastRenderedReminder by remember(item.id) { mutableStateOf<ReminderEntity?>(null) }
    var lastRenderedSkippedOnce by remember(item.id) { mutableStateOf(false) }
    if (hasActiveReminder && activeItemReminder != null) {
        lastRenderedReminder = activeItemReminder
        lastRenderedSkippedOnce = isSkippedOnce
    }
    val reminderEnterTransition = remember(isReducedMotion) {
        if (isReducedMotion) {
            EnterTransition.None
        } else {
            expandHorizontally(
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 420f
                ),
                expandFrom = Alignment.End
            ) + fadeIn(animationSpec = tween(durationMillis = 180))
        }
    }
    val reminderExitTransition = remember(isReducedMotion) {
        if (isReducedMotion) {
            ExitTransition.None
        } else {
            shrinkHorizontally(
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = 460f
                ),
                shrinkTowards = Alignment.End
            ) + fadeOut(animationSpec = tween(durationMillis = 140))
        }
    }

    val cardShape = remember { RoundedCornerShape(24.dp) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("check_item_card_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val exit = deleteExitProgress.value
                    val totalScale = pressScale.value * wavePulseScale.value * lerp(1f, 0.88f, exit)
                    scaleX = totalScale
                    scaleY = totalScale
                    alpha = lerp(1f, 0f, exit)
                    val focusP = if (isReducedMotion) 0f else editFocusProgressProvider().coerceIn(0f, 1f)
                    val focusLiftPx = if (focusP > 0.001f) {
                        lerp(0f, 10.dp.toPx(), focusP)
                    } else {
                        0f
                    }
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
                    val ringProgress = holdRingProgress.value.coerceIn(0f, 1f)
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
                    val effectiveBorderStrokePx = if (showCardFocusRing) {
                        2.dp.toPx()
                    } else {
                        baseBorderStrokePx
                    }
                    drawRoundRect(
                        color = baseBorderColor,
                        cornerRadius = corner,
                        style = Stroke(width = effectiveBorderStrokePx)
                    )
                    if (ringProgress > 0.001f && size.width > 0f && size.height > 0f) {
                        if (cachedRingSize != size) {
                            cachedRingSize = size
                            buildClockwisePerimeterPath(
                                width = size.width,
                                height = size.height,
                                cornerRadius = cornerRadiusPx,
                                strokeWidth = ringStrokePx,
                                outPath = perimeterPath
                            )
                            pathMeasure.setPath(perimeterPath, false)
                        }
                        val totalLen = pathMeasure.length
                        if (totalLen > 0f) {
                            progressSegmentPath.reset()
                            pathMeasure.getSegment(
                                startDistance = 0f,
                                stopDistance = totalLen * ringProgress,
                                destination = progressSegmentPath,
                                startWithMoveTo = true
                            )
                            drawPath(
                                path = progressSegmentPath,
                                color = ringFillColor,
                                style = Stroke(
                                    width = ringStrokePx,
                                    cap = StrokeCap.Round
                                )
                            )
                        }
                    }
                }
                .onFocusChanged { isCardFocused = it.isFocused }
                .focusable(enabled = !isEditing && !isDeleting && !isDimmedByOtherEdit)
                .onKeyEvent { event ->
                    if (
                        event.type == KeyEventType.KeyDown &&
                        event.nativeKeyEvent.repeatCount == 0 &&
                        !isEditing &&
                        !isDeleting &&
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
                    if (!isEditing && !isDeleting && !isDimmedByOtherEdit) {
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
                .pointerInput(item.id, isEditing, isDeleting, isDimmedByOtherEdit, isReducedMotion) {
                    if (isEditing || isDeleting || isDimmedByOtherEdit) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        if (isChildButtonPressed) return@awaitEachGesture
                        if (currentIsCompressedProvider()) {
                            val touchSlop = viewConfiguration.touchSlop
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed) break
                                if (!change.pressed) {
                                    val movedDist = hypot(
                                        change.position.x - down.position.x,
                                        change.position.y - down.position.y
                                    )
                                    if (movedDist <= touchSlop) {
                                        currentOnCompressedClick?.invoke()
                                    }
                                    break
                                }
                            }
                            return@awaitEachGesture
                        }
                        val downItemChecked = currentItemChecked
                        val downVisualChecked = currentVisualChecked
                        isPressed = true
                        var holdEngaged = false
                        var cancelledOrLeft = false
                        val touchSlop = viewConfiguration.touchSlop

                        holdAnimJob?.cancel()
                        val currentHoldJob = scope.launch {
                            delay(120L)
                            if (
                                cancelledOrLeft ||
                                isDeleting ||
                                currentIsEditing ||
                                currentIsChildButtonPressed ||
                                currentItemChecked != downItemChecked ||
                                currentVisualChecked != downVisualChecked
                            ) {
                                return@launch
                            }
                            holdEngaged = true
                            val startVal = holdRingProgress.value.coerceIn(0f, 1f)
                            val baseFillMs = currentHoldDeleteFillDurationMsProvider().coerceIn(450, 1200)
                            val fillDurationMs = ((1f - startVal) * baseFillMs.toFloat())
                                .roundToInt()
                                .coerceAtLeast(1)
                            if (isReducedMotion) {
                                tactileHaptics.performHoldChargePulse(0.45f)
                                holdRingProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = fillDurationMs, easing = LinearEasing)
                                )
                            } else {
                                coroutineScope {
                                    val pulseJob = launch {
                                        while (isActive && !cancelledOrLeft && !isDeleting) {
                                            val p = holdRingProgress.value.coerceIn(0f, 1f)
                                            tactileHaptics.performHoldChargePulse(p)
                                            val intervalMs = lerp(78f, 36f, p).toLong().coerceAtLeast(32L)
                                            delay(intervalMs)
                                        }
                                    }
                                    holdRingProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = fillDurationMs, easing = LinearEasing)
                                    )
                                    pulseJob.cancel()
                                }
                            }
                            if (
                                !cancelledOrLeft &&
                                !isDeleting &&
                                !currentIsEditing &&
                                !currentIsChildButtonPressed &&
                                currentItemChecked == downItemChecked &&
                                currentVisualChecked == downVisualChecked &&
                                holdRingProgress.value >= 0.999f
                            ) {
                                triggerHoldDelete()
                            }
                        }
                        holdAnimJob = currentHoldJob

                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Final)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (
                                change == null ||
                                change.isConsumed ||
                                currentIsEditing ||
                                currentIsChildButtonPressed ||
                                currentItemChecked != downItemChecked ||
                                currentVisualChecked != downVisualChecked
                            ) {
                                cancelledOrLeft = true
                                isPressed = false
                                startRewindRing()
                                break
                            }

                            val pos = change.position
                            val isInsideBounds = pos.x in 0f..size.width.toFloat() &&
                                pos.y in 0f..size.height.toFloat()

                            if (!isInsideBounds) {
                                cancelledOrLeft = true
                                isPressed = false
                                startRewindRing()
                                break
                            }

                            if (!change.pressed) {
                                isPressed = false
                                if (holdEngaged) {
                                    if (!isDeleting) {
                                        cancelledOrLeft = true
                                        startRewindRing()
                                    }
                                } else {
                                    currentHoldJob.cancel()
                                    val movedDist = hypot(pos.x - down.position.x, pos.y - down.position.y)
                                    if (movedDist <= touchSlop) {
                                        triggerToggleOptimistic()
                                    }
                                }
                                break
                            }
                        }
                    }
                }
        ) {
            var lastEditStateForSize by remember(item.id) { mutableStateOf(isEditing) }
            val isEditSizeTransition = isEditing || lastEditStateForSize != isEditing
            SideEffect {
                lastEditStateForSize = isEditing
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = if (isReducedMotion || isEditSizeTransition) {
                            snap()
                        } else {
                            spring(
                                dampingRatio = 0.82f,
                                stiffness = 420f
                            )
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
                                color = lerpColor(uncheckedIndicatorColor, checkedIndicatorColor, checkedProgress.value.coerceIn(0f, 1f)),
                                cornerRadius = CornerRadius(r, r)
                            )
                        }
                )
                Spacer(modifier = Modifier.width(8.dp))

                var localOptimisticLabel by remember(item.id) { mutableStateOf<String?>(null) }
                if (localOptimisticLabel != null && item.label == localOptimisticLabel) {
                    localOptimisticLabel = null
                }
                val displayedLabel = localOptimisticLabel ?: item.label

                if (isEditing) {
                    val keyboardController = LocalSoftwareKeyboardController.current
                    var editValue by remember(item.id, isEditing) {
                        mutableStateOf(
                            TextFieldValue(
                                text = displayedLabel,
                                selection = TextRange(displayedLabel.length)
                            )
                        )
                    }
                    val focusRequester = remember { FocusRequester() }
                    LaunchedEffect(isEditing) {
                        runCatching {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    }

                    BasicTextField(
                        value = editValue,
                        onValueChange = {
                            editValue = it
                            onEditDraftChanged?.invoke(it.text)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { event ->
                                if (
                                    event.type == KeyEventType.KeyDown &&
                                    event.key == Key.Escape
                                ) {
                                    keyboardController?.hide()
                                    val trimmed = editValue.text.trim()
                                    if (trimmed.isNotEmpty()) {
                                        localOptimisticLabel = trimmed
                                        onConfirmEdit(trimmed)
                                    } else {
                                        onCancelEdit()
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                            .padding(vertical = 4.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                val trimmed = editValue.text.trim()
                                if (trimmed.isNotEmpty()) {
                                    localOptimisticLabel = trimmed
                                    onConfirmEdit(trimmed)
                                } else {
                                    onCancelEdit()
                                }
                            }
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CapsuleItemEditActionToolbar(
                        itemId = item.id,
                        isConfirmEnabled = editValue.text.isNotBlank(),
                        onPressChanged = { pressed -> isChildButtonPressed = pressed },
                        onArchive = onArchive,
                        onMigrate = {
                            val draftLabel = editValue.text.trim().ifEmpty { item.label }
                            onMigrate(draftLabel)
                        },
                        onConfirm = {
                            val trimmed = editValue.text.trim()
                            if (trimmed.isNotEmpty()) {
                                localOptimisticLabel = trimmed
                                onConfirmEdit(trimmed)
                            }
                        },
                        onCancel = onCancelEdit
                    )
                } else {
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
                        val badgeReminder = if (hasActiveReminder) activeItemReminder else lastRenderedReminder
                        val badgeSkippedOnce = if (hasActiveReminder) isSkippedOnce else lastRenderedSkippedOnce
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
                        isDeleting = isDeleting,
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
                        checkedProgressProvider = { checkedProgress.value },
                        wavePulseScaleProvider = { wavePulseScale.value },
                        isCompressedProvider = currentIsCompressedProvider,
                        onCompressedClick = currentOnCompressedClick,
                        onChildButtonPressedChange = { pressed -> isChildButtonPressed = pressed },
                        onOpenItemReminder = onOpenItemReminder,
                        onQuickItemReminder15m = currentOnQuickItemReminder15m,
                        onEditTags = onEditTags,
                        onLongClickItemTags = onLongClickItemTags,
                        onTriggerToggleOptimistic = triggerToggleOptimistic
                    )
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
                        onPressChanged = { pressed -> isChildButtonPressed = pressed }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.cd_edit_item_name),
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    // 六點拖曳手把（位於最右側 34.dp 槽位，支援即時觸控拖曳、鍵盤上下移動及無障礙自訂操作）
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
