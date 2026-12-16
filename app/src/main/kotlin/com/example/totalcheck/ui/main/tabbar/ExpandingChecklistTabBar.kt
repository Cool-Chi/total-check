package com.example.totalcheck.ui.main.tabbar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.ImmutableMap
import com.example.totalcheck.ui.main.tactile.SLIDE_OUT_CANCEL_DISTANCE
import com.example.totalcheck.ui.main.tactile.TactileIconButton
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics

@Composable
internal fun ExpandingChecklistTabBar(
    checklists: ImmutableList<ChecklistEntity>,
    itemsByChecklist: ImmutableMap<Long, List<CheckItemEntity>>,
    pagerState: PagerState,
    distantTabTransitionProvider: () -> DistantTabTransition?,
    activeChecklistIdProvider: () -> Long?,
    onSelectPage: (Int) -> Unit,
    onReorderChecklists: (List<Long>) -> Unit,
    onRenameChecklist: (Long, String) -> Unit = { _, _ -> },
    onInlineRenameActiveChanged: (Boolean) -> Unit = {},
    onMoveChecklistLeft: ((Long) -> Unit)? = null,
    onMoveChecklistRight: ((Long) -> Unit)? = null,
    onAddChecklist: () -> Unit,
    addButtonFocusRequester: FocusRequester = remember { FocusRequester() },
    modifier: Modifier = Modifier
) {
    val rawChecklists = checklists.items
    val rawItemsByChecklist = itemsByChecklist.map
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val viewConfig = LocalViewConfiguration.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalReducedMotion.current
    val currentDistantProvider by rememberUpdatedState(distantTabTransitionProvider)
    val currentActiveChecklistIdProvider by rememberUpdatedState(activeChecklistIdProvider)
    val currentOnSelectPageState = rememberUpdatedState(onSelectPage)
    val currentOnReorderChecklistsState = rememberUpdatedState(onReorderChecklists)
    val currentOnRenameChecklist by rememberUpdatedState(onRenameChecklist)
    val currentOnInlineRenameActiveChanged by rememberUpdatedState(onInlineRenameActiveChanged)
    val currentOnMoveChecklistLeftState = rememberUpdatedState(onMoveChecklistLeft)
    val currentOnMoveChecklistRightState = rememberUpdatedState(onMoveChecklistRight)
    val currentFocusManagerState = rememberUpdatedState(focusManager)
    val currentKeyboardControllerState = rememberUpdatedState(keyboardController)

    var editingChecklistId by remember { mutableStateOf<Long?>(null) }
    var editingTextFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    val currentEditingChecklistIdState = rememberUpdatedState(editingChecklistId)
    val currentEditingTextValueState = rememberUpdatedState(editingTextFieldValue)

    LaunchedEffect(editingChecklistId) {
        currentOnInlineRenameActiveChanged(editingChecklistId != null)
    }

    val scrollState = rememberScrollState()
    val boundsHolder = remember { TagRowBoundsHolder() }
    val focusRequesters = remember { HashMap<Long, FocusRequester>() }
    val metricsHoldersById = remember { HashMap<Long, ExpandingTagMetricsHolder>() }
    val tabPressStates = remember { HashMap<Long, TabPressState>() }
    DisposableEffect(Unit) {
        onDispose {
            currentOnInlineRenameActiveChanged(false)
            tabPressStates.values.forEach { it.animJob?.cancel() }
            tabPressStates.clear()
        }
    }

    val startRowSpacerPx = with(density) { 12.dp.toPx() }
    val baseGapPx = with(density) { 8.dp.toPx() }
    val extraNeighborMarginPx = with(density) { 4.dp.toPx() }
    val rowHorizontalEdgePadPx = with(density) { 4.dp.toPx() }
    val verticalScalePadPx = with(density) { 4.dp.roundToPx() }
    val overlayHorizontalPadPx = with(density) { 4.dp.toPx() }
    val cancelRadiusPx = with(density) { SLIDE_OUT_CANCEL_DISTANCE.toPx() }

    val currentChecklistsState = rememberUpdatedState(rawChecklists)
    val currentIsReducedMotionState = rememberUpdatedState(isReducedMotion)

    // 先建立一個參照容器讓 dragController 與 displayedChecklists 共用最新顯示清單
    val displayedChecklistsRef = remember { mutableStateOf(rawChecklists) }
    val dragController = rememberTabBarDragController(
        scope = scope,
        scrollState = scrollState,
        boundsHolder = boundsHolder,
        tactileHaptics = tactileHaptics,
        startRowSpacerPx = startRowSpacerPx,
        overlayHorizontalPadPx = overlayHorizontalPadPx,
        rawChecklists = rawChecklists,
        currentChecklistsState = currentChecklistsState,
        currentDisplayedChecklistsState = displayedChecklistsRef,
        currentIsReducedMotionState = currentIsReducedMotionState,
        currentOnReorderChecklistsState = currentOnReorderChecklistsState
    )

    val displayedChecklists = remember(
        rawChecklists,
        dragController.draggedChecklistId,
        dragController.workingChecklists,
        dragController.committedOrderIds
    ) {
        when {
            dragController.draggedChecklistId != null && dragController.workingChecklists.isNotEmpty() -> {
                dragController.workingChecklists
            }
            dragController.committedOrderIds != null -> {
                val order = dragController.committedOrderIds!!
                val byId = rawChecklists.associateBy { it.id }
                val ordered = order.mapNotNull { byId[it] }
                val orderSet = order.toSet()
                val extras = rawChecklists.filter { it.id !in orderSet }
                ordered + extras
            }
            else -> rawChecklists
        }
    }
    val currentDisplayedChecklistsState = rememberUpdatedState(displayedChecklists)
    SideEffect {
        displayedChecklistsRef.value = displayedChecklists
    }

    LaunchedEffect(boundsHolder) {
        boundsHolder.reflowSignal.collect {
            while (boundsHolder.hasActiveReflow()) {
                withFrameNanos { frameNanos ->
                    boundsHolder.stepReflowAnimations(frameNanos)
                    boundsHolder.reflowFrameNanos.longValue = frameNanos
                }
            }
        }
    }

    val resolvedActiveChecklistIdProvider: () -> Long? = remember(pagerState) {
        {
            currentActiveChecklistIdProvider() ?: run {
                val list = currentChecklistsState.value
                val fallbackIdx = (currentDistantProvider()?.toPage ?: pagerState.targetPage)
                    .coerceIn(0, (list.size - 1).coerceAtLeast(0))
                list.getOrNull(fallbackIdx)?.id
            }
        }
    }

    val commitTabInlineRename: () -> Unit = remember {
        {
            val targetId = currentEditingChecklistIdState.value
            if (targetId != null) {
                val trimmed = currentEditingTextValueState.value.text.trim()
                if (trimmed.isNotEmpty()) {
                    currentOnRenameChecklist(targetId, trimmed)
                }
                editingChecklistId = null
                currentKeyboardControllerState.value?.hide()
                currentFocusManagerState.value.clearFocus()
            }
        }
    }

    val startTabInlineRename: (Long) -> Unit = remember(tactileHaptics) {
        { targetId ->
            val currentTarget = currentChecklistsState.value.firstOrNull { it.id == targetId }
            if (currentTarget != null) {
                val prevId = currentEditingChecklistIdState.value
                if (prevId != null && prevId != targetId) {
                    val prevTrimmed = currentEditingTextValueState.value.text.trim()
                    if (prevTrimmed.isNotEmpty()) {
                        currentOnRenameChecklist(prevId, prevTrimmed)
                    }
                }
                editingTextFieldValue = TextFieldValue(
                    text = currentTarget.name,
                    selection = TextRange(0, currentTarget.name.length)
                )
                editingChecklistId = targetId
                tactileHaptics.performUiToggle()
            }
        }
    }

    val onInlineEditValueChange: (TextFieldValue) -> Unit = remember {
        { nextVal ->
            if (nextVal.text.length <= 40) {
                editingTextFieldValue = nextVal
            }
        }
    }

    BackHandler(enabled = editingChecklistId != null) {
        commitTabInlineRename()
    }

    // 透過 snapshotFlow 訂閱 pagerState.isScrollInProgress，避免於 Composition 階段讀取捲動旗標觸發整列重組
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                if (inProgress && currentEditingChecklistIdState.value != null) {
                    commitTabInlineRename()
                }
            }
    }

    val isOrderFrozenState = remember(pagerState, dragController) {
        derivedStateOf {
            if (
                dragController.draggedChecklistId != null ||
                dragController.isSettlingDrop ||
                dragController.committedOrderIds != null
            ) {
                true
            } else {
                val list = currentChecklistsState.value
                val activeId = resolvedActiveChecklistIdProvider()
                val expectedIdx = list.indexOfFirst { it.id == activeId }
                val synced = expectedIdx < 0 ||
                    expectedIdx == pagerState.currentPage ||
                    expectedIdx == pagerState.targetPage ||
                    currentDistantProvider() != null
                !synced
            }
        }
    }

    val selectionFractionFor: (Int, Long) -> Float = remember(pagerState, isOrderFrozenState) {
        { index, checklistId ->
            if (isOrderFrozenState.value) {
                if (checklistId == resolvedActiveChecklistIdProvider()) 1f else 0f
            } else {
                val distant = currentDistantProvider()
                if (distant != null) {
                    val p = distant.progress.value.coerceIn(0f, 1f)
                    when (index) {
                        distant.toPage -> p
                        distant.fromPage -> 1f - p
                        else -> 0f
                    }
                } else {
                    val pagePos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    (1f - abs(pagePos - index)).coerceIn(0f, 1f)
                }
            }
        }
    }

    LaunchedEffect(isReducedMotion, dragController) {
        snapshotFlow {
            if (dragController.draggedChecklistId != null || dragController.isSettlingDrop) {
                null
            } else {
                resolvedActiveChecklistIdProvider()
            }
        }
            .distinctUntilChanged()
            .collectLatest { targetId ->
                if (targetId == null) return@collectLatest

                withFrameNanos { }
                if (dragController.draggedChecklistId != null || dragController.isSettlingDrop) {
                    return@collectLatest
                }
                val targetIdx = currentDisplayedChecklistsState.value.indexOfFirst { it.id == targetId }
                val viewportWidthPx = dragController.viewportWidthPx
                if (viewportWidthPx <= 0 || targetIdx !in 0 until boundsHolder.count) return@collectLatest
                val edgePaddingPx = with(density) { 28.dp.toPx() }
                val currentWidth = (boundsHolder.visualRights[targetIdx] - boundsHolder.visualLefts[targetIdx])
                    .coerceAtLeast(1f)
                val targetScale = if (isReducedMotion) 1f else ACTIVE_TAG_SCALE
                val exactExpandedW = boundsHolder.expandedWidthsBuffer.getOrElse(targetIdx) { currentWidth } * targetScale
                val estimatedMaxRight = boundsHolder.visualLefts[targetIdx] + maxOf(currentWidth, exactExpandedW)
                val desiredLeft = (startRowSpacerPx + boundsHolder.visualLefts[targetIdx] - edgePaddingPx)
                    .coerceAtLeast(0f)
                val desiredRight = startRowSpacerPx + maxOf(boundsHolder.visualRights[targetIdx], estimatedMaxRight) + edgePaddingPx
                val currentStart = scrollState.value.toFloat()
                val currentEnd = currentStart + viewportWidthPx
                val targetScroll = when {
                    desiredLeft < currentStart -> desiredLeft.roundToInt()
                    desiredRight > currentEnd -> (desiredRight - viewportWidthPx).roundToInt()
                    else -> null
                }?.coerceIn(0, scrollState.maxValue)

                if (targetScroll != null && targetScroll != scrollState.value) {
                    if (isReducedMotion) {
                        scrollState.scrollTo(targetScroll)
                    } else {
                        scrollState.animateScrollTo(
                            value = targetScroll,
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f)
                        )
                    }
                }
            }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .tabBarViewportDragGesture(dragController)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        if (scrollState.value < scrollState.maxValue) {
                            val fadeWidthPx = 32.dp.toPx().coerceAtMost(size.width)
                            if (fadeWidthPx > 0f) {
                                val fadeStartX = size.width - fadeWidthPx
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.Black, Color.Transparent),
                                        startX = fadeStartX,
                                        endX = size.width
                                    ),
                                    topLeft = Offset(fadeStartX, 0f),
                                    size = Size(fadeWidthPx, size.height),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                        }
                    }
                    .horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.width(12.dp))

                Layout(
                    modifier = Modifier.tabBarRowPressGesture(
                        isReducedMotion = isReducedMotion,
                        cancelRadiusPx = cancelRadiusPx,
                        viewConfig = viewConfig,
                        scope = scope,
                        tactileHaptics = tactileHaptics,
                        boundsHolder = boundsHolder,
                        tabPressStates = tabPressStates,
                        dragController = dragController,
                        currentChecklistsState = currentChecklistsState,
                        currentEditingChecklistIdState = currentEditingChecklistIdState,
                        resolvedActiveChecklistIdProvider = resolvedActiveChecklistIdProvider,
                        commitTabInlineRename = commitTabInlineRename,
                        startTabInlineRename = startTabInlineRename,
                        currentOnSelectPageState = currentOnSelectPageState
                    ),
                    content = {
                        displayedChecklists.forEachIndexed { index, checklist ->
                            key(checklist.id) {
                                ExpandingChecklistTabSlot(
                                    index = index,
                                    totalTabsCount = displayedChecklists.size,
                                    checklist = checklist,
                                    items = rawItemsByChecklist[checklist.id].orEmpty(),
                                    dragController = dragController,
                                    editingChecklistId = editingChecklistId,
                                    editingTextFieldValue = editingTextFieldValue,
                                    onInlineEditValueChange = onInlineEditValueChange,
                                    commitTabInlineRename = commitTabInlineRename,
                                    startTabInlineRename = startTabInlineRename,
                                    focusRequesters = focusRequesters,
                                    metricsHoldersById = metricsHoldersById,
                                    tabPressStates = tabPressStates,
                                    selectionFractionFor = selectionFractionFor,
                                    resolvedActiveChecklistIdProvider = resolvedActiveChecklistIdProvider,
                                    currentChecklistsState = currentChecklistsState,
                                    currentDisplayedChecklistsState = currentDisplayedChecklistsState,
                                    currentOnSelectPageState = currentOnSelectPageState,
                                    hasMoveLeft = onMoveChecklistLeft != null,
                                    hasMoveRight = onMoveChecklistRight != null,
                                    currentOnMoveChecklistLeftState = currentOnMoveChecklistLeftState,
                                    currentOnMoveChecklistRightState = currentOnMoveChecklistRightState,
                                    tactileHaptics = tactileHaptics,
                                    isReducedMotion = isReducedMotion
                                )
                            }
                        }
                    }
                ) { measurables, _ ->
                    val count = measurables.size
                    if (count == 0) {
                        boundsHolder.count = 0
                        boundsHolder.maxTagHeightPx = 0
                        return@Layout layout(0, 0) {}
                    }

                    boundsHolder.ensureCapacity(count)
                    val placeables = boundsHolder.placeablesBuffer
                    val ids = boundsHolder.idsBuffer
                    val baseWidths = boundsHolder.baseWidthsBuffer
                    val expandedWidths = boundsHolder.expandedWidthsBuffer
                    val fractions = boundsHolder.fractionsBuffer
                    val scales = boundsHolder.scalesBuffer
                    val unscaledLefts = boundsHolder.unscaledLeftsBuffer
                    val unboundedConstraints = Constraints()
                    val draggedId = dragController.draggedChecklistId

                    var maxTagHeight = 0
                    var baseSumWidth = 0f
                    var maxExpandExtra = 0f
                    val maxScaleForTotal = if (isReducedMotion) 1f else ACTIVE_TAG_SCALE

                    for (i in 0 until count) {
                        val p = measurables[i].measure(unboundedConstraints)
                        placeables[i] = p
                        val item = displayedChecklists.getOrNull(i)
                        val id = item?.id ?: -1L
                        ids[i] = id
                        if (p.height > maxTagHeight) {
                            maxTagHeight = p.height
                        }
                        val isSlot = id == draggedId
                        val m = if (isSlot) null else metricsHoldersById[id]
                        val baseW = m?.baseWidthPx?.takeIf { it > 0f } ?: p.width.toFloat()
                        val expW = m?.expandedWidthPx?.takeIf { it > 0f } ?: p.width.toFloat()
                        baseWidths[i] = baseW
                        expandedWidths[i] = expW
                        baseSumWidth += baseW
                        val extra = if (isSlot) {
                            0f
                        } else {
                            (expW * maxScaleForTotal - baseW) + extraNeighborMarginPx * 2f
                        }
                        if (extra > maxExpandExtra) {
                            maxExpandExtra = extra
                        }
                    }
                    boundsHolder.maxTagHeightPx = maxTagHeight
                    val trackedCount = minOf(count, boundsHolder.visualLefts.size)
                    boundsHolder.count = trackedCount

                    // 靜態測量總寬：不讀取 selectionFractionFor，故滑動/320ms 遠距過渡期間父層與子標籤均為 0 Measure
                    val staticTotalWidthFloat = rowHorizontalEdgePadPx * 2f +
                        baseSumWidth +
                        maxExpandExtra +
                        baseGapPx * (count - 1).coerceAtLeast(0)
                    val totalWidth = staticTotalWidthFloat.roundToInt().coerceAtLeast(0)
                    val totalHeight = (maxTagHeight + verticalScalePadPx * 2).coerceAtLeast(0)

                    layout(totalWidth, totalHeight) {
                        boundsHolder.reflowFrameNanos.longValue
                        var xCursor = rowHorizontalEdgePadPx

                        for (i in 0 until count) {
                            val p = placeables[i] ?: continue
                            val id = ids[i]
                            val t = selectionFractionFor(i, id).coerceIn(0f, 1f)
                            fractions[i] = t
                            val isSlot = id == draggedId
                            val scale = when {
                                isSlot || isReducedMotion -> 1f
                                else -> lerp(1f, ACTIVE_TAG_SCALE, t)
                            }
                            scales[i] = scale

                            val currentPillW = if (isSlot) {
                                p.width.toFloat()
                            } else {
                                lerp(baseWidths[i], expandedWidths[i], t)
                            }
                            val visualW = currentPillW * scale
                            val extraMargin = extraNeighborMarginPx * t

                            val visualLeft = xCursor + extraMargin
                            val visualRight = visualLeft + visualW
                            if (i < trackedCount) {
                                boundsHolder.visualLefts[i] = visualLeft
                                boundsHolder.visualRights[i] = visualRight
                                boundsHolder.visualHeights[i] = p.height * scale
                                boundsHolder.unscaledHeights[i] = p.height.toFloat()
                            }

                            val placeLeft = visualLeft + (visualW - currentPillW) * 0.5f
                            unscaledLefts[i] = placeLeft
                            if (i < trackedCount) {
                                boundsHolder.layoutUnscaledLefts[i] = placeLeft
                            }

                            xCursor = visualRight + extraMargin
                            if (i < count - 1) {
                                xCursor += baseGapPx
                            }
                        }

                        boundsHolder.syncReflowOnMeasure(
                            ids = ids,
                            naturalLefts = unscaledLefts,
                            itemCount = count,
                            draggedId = draggedId,
                            isReducedMotion = isReducedMotion
                        )

                        for (i in 0 until count) {
                            val p = placeables[i] ?: continue
                            val id = ids[i]
                            val scale = scales[i]
                            val t = fractions[i]
                            val isSlot = id == draggedId
                            val currentPillW = if (isSlot) {
                                p.width.toFloat()
                            } else {
                                lerp(baseWidths[i], expandedWidths[i], t)
                            }
                            val pw = p.width.toFloat().coerceAtLeast(1f)
                            val pivotX = ((currentPillW * 0.5f) / pw).coerceIn(0f, 1f)
                            val reflowOffsetX = boundsHolder.getReflowOffset(id)
                            val yPos = verticalScalePadPx + (maxTagHeight - p.height) / 2
                            p.placeRelativeWithLayer(
                                x = (unscaledLefts[i] + reflowOffsetX).roundToInt(),
                                y = yPos,
                                zIndex = if (isSlot) 0f else 1f + t
                            ) {
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(pivotX, 0.5f)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))
            }

            FloatingChecklistTabOverlayHost(
                dragController = dragController,
                displayedChecklists = displayedChecklists,
                rawItemsByChecklist = rawItemsByChecklist,
                resolvedActiveChecklistIdProvider = resolvedActiveChecklistIdProvider,
                isReducedMotion = isReducedMotion
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        TactileIconButton(
            onClick = onAddChecklist,
            modifier = Modifier
                .padding(end = 12.dp)
                .size(40.dp)
                .focusRequester(addButtonFocusRequester)
                .testTag("add_checklist_button"),
            shape = RoundedCornerShape(50),
            containerColor = colorScheme.surfaceContainerHigh,
            contentColor = colorScheme.primary,
            border = BorderStroke(1.dp, colorScheme.outlineVariant)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_add_checklist),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
