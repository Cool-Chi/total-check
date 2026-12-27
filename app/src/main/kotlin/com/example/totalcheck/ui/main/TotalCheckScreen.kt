package com.example.totalcheck.ui.main

import android.annotation.SuppressLint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.ui.main.input.TotalCheckQuickInputWiring
import com.example.totalcheck.ui.main.list.ChecklistPageSlotHost
import com.example.totalcheck.ui.main.list.ChecklistPageViewModelHolder
import com.example.totalcheck.ui.main.modal.ChecklistModalContent
import com.example.totalcheck.ui.main.modal.TotalCheckScopedModalWiring
import com.example.totalcheck.ui.main.reminder.rememberReminderReliabilityStatus
import com.example.totalcheck.ui.main.settings.global.TotalCheckGlobalSettingsWiring
import com.example.totalcheck.ui.main.speech.rememberOfflineSpeechAvailability
import com.example.totalcheck.ui.main.speech.rememberOfflineSpeechDiagnosticsController
import com.example.totalcheck.ui.main.tabbar.DistantTabTransition
import com.example.totalcheck.ui.main.tabbar.ExpandingTabBarHost
import com.example.totalcheck.ui.main.list.TabScrollJobHolder
import com.example.totalcheck.ui.main.tactile.LocalKeyboardFocusVisible
import com.example.totalcheck.ui.main.tactile.TactileHaptics
import com.example.totalcheck.ui.main.tactile.TactileSounds
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.rememberTactileSounds
import com.example.totalcheck.ui.main.tactile.trackKeyboardFocusVisibility
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TotalCheckScreen(
    viewModel: MainViewModel,
    onToggleTheme: (originInRoot: Offset) -> Unit,
    onToggleDynamicColor: (originInRoot: Offset) -> Unit,
    onPreCaptureTheme: () -> Unit,
    onCancelPreCaptureTheme: () -> Unit,
    isThemeTransitioning: Boolean,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val tactileHaptics = rememberTactileHaptics()
    val tactileSounds = rememberTactileSounds()
    val scope = rememberCoroutineScope()
    val isReducedMotionGlobal = LocalReducedMotion.current

    // 根容器僅訂閱最小必要切片；項目、提醒、標籤與設定切片已全數下沉至各自子宿主，解除單根扇出重組
    val themeState by viewModel.themeState.collectAsStateWithLifecycle()
    val checklists by viewModel.checklists.collectAsStateWithLifecycle()
    val selectedChecklistId by viewModel.selectedChecklistId.collectAsStateWithLifecycle()
    val pendingScrollToChecklistId by viewModel.pendingScrollToChecklistId.collectAsStateWithLifecycle()
    val pendingAutoFocusInput by viewModel.pendingAutoFocusInput.collectAsStateWithLifecycle()
    val isStartupLoading by viewModel.isStartupLoading.collectAsStateWithLifecycle()

    val activeChecklistIdForQuickBar = selectedChecklistId ?: checklists.firstOrNull()?.id
    val activeChecklistIndexForQuickBar = remember(checklists, activeChecklistIdForQuickBar) {
        if (activeChecklistIdForQuickBar == null) {
            -1
        } else {
            checklists.indexOfFirst { it.id == activeChecklistIdForQuickBar }
        }
    }

    val coordinator = rememberTotalCheckUiCoordinatorState(
        viewModel = viewModel,
        activeChecklistId = activeChecklistIdForQuickBar,
        tactileHaptics = tactileHaptics
    )

    val reliabilityStatus = rememberReminderReliabilityStatus()
    val offlineSpeechAvailability = rememberOfflineSpeechAvailability()
    val offlineSpeechDiagnostics = rememberOfflineSpeechDiagnosticsController(offlineSpeechAvailability)

    CompositionLocalProvider(LocalKeyboardFocusVisible provides coordinator.keyboardFocusController) {
        Box(modifier = modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .trackKeyboardFocusVisibility(coordinator.keyboardFocusController),
                containerColor = colorScheme.surface,
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                )
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    TopAppHeaderBar(
                        isDarkTheme = themeState.isDarkMode,
                        useDynamicColor = themeState.useDynamicColor,
                        isThemeTransitioning = isThemeTransitioning,
                        settingsRotationProgressProvider = coordinator.settingsRotationProgressProvider,
                        onSettingsAnchorPositioned = { center -> coordinator.globalSettingsAnchorInRoot = center },
                        onOpenGlobalSettings = coordinator.onOpenGlobalSettingsStable,
                        onOpenLiveUpdateDiagnostics = coordinator.onOpenLiveUpdateDiagnosticsStable,
                        onToggleTheme = onToggleTheme,
                        onToggleDynamicColor = onToggleDynamicColor,
                        onPreCaptureTheme = onPreCaptureTheme,
                        onCancelPreCaptureTheme = onCancelPreCaptureTheme,
                        hasReliabilityWarning = reliabilityStatus.hasAnyIssue
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        val isReadyForInput = !isStartupLoading && checklists.isNotEmpty()
                        val startupRevealAnim = remember { Animatable(if (isReadyForInput) 1f else 0f) }
                        var showSkeletonOverlay by remember { mutableStateOf(!isReadyForInput) }
                        LaunchedEffect(isReadyForInput, isReducedMotionGlobal) {
                            if (isReadyForInput) {
                                if (isReducedMotionGlobal) {
                                    startupRevealAnim.snapTo(1f)
                                } else if (startupRevealAnim.value < 0.999f) {
                                    startupRevealAnim.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = 250,
                                            easing = FastOutSlowInEasing
                                        )
                                    )
                                }
                                showSkeletonOverlay = false
                            } else {
                                showSkeletonOverlay = true
                                startupRevealAnim.snapTo(0f)
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            if (checklists.isNotEmpty()) {
                                ChecklistWorkspacePagerHost(
                                    checklists = checklists,
                                    pendingScrollToChecklistId = pendingScrollToChecklistId,
                                    pendingAutoFocusInput = pendingAutoFocusInput,
                                    isReadyForInput = isReadyForInput,
                                    startupRevealAnim = startupRevealAnim,
                                    viewModel = viewModel,
                                    coordinator = coordinator,
                                    tactileHaptics = tactileHaptics,
                                    tactileSounds = tactileSounds,
                                    scope = scope
                                )
                            }

                            if (showSkeletonOverlay) {
                                TotalCheckSkeletonHost(
                                    viewModel = viewModel,
                                    coordinator = coordinator,
                                    checklists = checklists,
                                    isDarkMode = themeState.isDarkMode,
                                    pendingScrollToChecklistId = pendingScrollToChecklistId,
                                    isReadyForInput = isReadyForInput,
                                    startupRevealAnim = startupRevealAnim,
                                    isReducedMotionGlobal = isReducedMotionGlobal
                                )
                            }
                        }

                        TotalCheckQuickInputWiring(
                            viewModel = viewModel,
                            coordinator = coordinator,
                            activeChecklistId = activeChecklistIdForQuickBar,
                            activeChecklistIndex = activeChecklistIndexForQuickBar,
                            isReadyForInput = isReadyForInput,
                            offlineSpeechAvailability = offlineSpeechAvailability,
                            offlineSpeechDiagnostics = offlineSpeechDiagnostics,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(30f)
                        )

                        TotalCheckScopedModalWiring(
                            viewModel = viewModel,
                            coordinator = coordinator,
                            tactileSounds = tactileSounds
                        )
                    }
                }
            }

            TotalCheckGlobalSettingsWiring(
                viewModel = viewModel,
                coordinator = coordinator,
                reliabilityStatus = reliabilityStatus,
                offlineSpeechAvailability = offlineSpeechAvailability,
                offlineSpeechDiagnostics = offlineSpeechDiagnostics
            )
        }
    }
}

@Composable
private fun ChecklistWorkspacePagerHost(
    checklists: List<ChecklistEntity>,
    pendingScrollToChecklistId: Long?,
    pendingAutoFocusInput: Boolean,
    isReadyForInput: Boolean,
    startupRevealAnim: Animatable<Float, AnimationVector1D>,
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    tactileHaptics: TactileHaptics,
    tactileSounds: TactileSounds,
    scope: CoroutineScope
) {
    val isReducedMotion = LocalReducedMotion.current
    // One-shot initial page seed for rememberPagerState; intentionally unsubscribed so tab swipes never recompose the Pager host.
    @SuppressLint("StateFlowValueCalledInComposition")
    val requestedInitialId = remember(pendingScrollToChecklistId, viewModel) {
        pendingScrollToChecklistId ?: viewModel.selectedChecklistId.value
    }
    val initialPageIndex = requestedInitialId
        ?.let { id -> checklists.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
        ?: 0
    val pagerState = rememberPagerState(
        initialPage = initialPageIndex,
        pageCount = { checklists.size }
    )
    val distantTabTransitionState = remember { mutableStateOf<DistantTabTransition?>(null) }
    val activeTabScrollJobHolder = remember { TabScrollJobHolder() }
    val activeChecklistIdState = remember {
        mutableStateOf(checklists.getOrNull(initialPageIndex)?.id)
    }
    val currentChecklistsInPager by rememberUpdatedState(checklists)
    val pageViewModelHolder = remember(viewModel) { ChecklistPageViewModelHolder(viewModel) }
    val suppressNextPagerSettleHapticHolder = remember(pagerState) {
        object {
            var value: Boolean = false
        }
    }

    // 使用者手動拖曳 Pager 時立即取消遠距導航接管與編輯鎖定，保持 1:1 跟手控制
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                suppressNextPagerSettleHapticHolder.value = false
                coordinator.commitActiveInlineEdit()
                activeTabScrollJobHolder.job?.cancel()
                activeTabScrollJobHolder.job = null
                distantTabTransitionState.value = null
            }
        }
    }

    // 水平手勢滑動切換至不同清單並停靠時觸發列表滑頁段落震動（與點頁籤去重）
    LaunchedEffect(pagerState) {
        var lastSettledPage = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }
            .collect { settled ->
                if (settled != lastSettledPage) {
                    lastSettledPage = settled
                    if (suppressNextPagerSettleHapticHolder.value) {
                        suppressNextPagerSettleHapticHolder.value = false
                    } else {
                        tactileHaptics.performTabSwitch(fromListSwipe = true)
                    }
                }
            }
    }

    val navigateToPage: (Int) -> Unit = remember(pagerState, scope, isReducedMotion, viewModel, coordinator) {
        { rawIndex ->
            val listNow = currentChecklistsInPager
            val targetIndex = rawIndex.coerceIn(0, (listNow.size - 1).coerceAtLeast(0))
            val targetId = listNow.getOrNull(targetIndex)?.id
            activeChecklistIdState.value = targetId
            if (targetId != null) {
                viewModel.selectChecklist(targetId)
            }
            coordinator.commitActiveInlineEdit()
            activeTabScrollJobHolder.job?.cancel()
            val job = scope.launch {
                try {
                    val currentPage = pagerState.currentPage
                    if (targetIndex == currentPage && abs(pagerState.currentPageOffsetFraction) < 0.01f) {
                        distantTabTransitionState.value = null
                        return@launch
                    }
                    if (targetIndex != pagerState.settledPage) {
                        suppressNextPagerSettleHapticHolder.value = true
                    }
                    if (isReducedMotion) {
                        distantTabTransitionState.value = null
                        pagerState.scrollToPage(targetIndex)
                        return@launch
                    }
                    val pageDistance = abs(targetIndex - currentPage)
                    val spec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
                    val preloadedRadius = (listNow.size - 1).coerceIn(1, 5)
                    if (pageDistance <= 1) {
                        distantTabTransitionState.value = null
                        pagerState.animateScrollToPage(page = targetIndex, animationSpec = spec)
                    } else if (pageDistance <= preloadedRadius) {
                        val transition = DistantTabTransition(fromPage = currentPage, toPage = targetIndex)
                        distantTabTransitionState.value = transition
                        val tabAnimJob = launch {
                            transition.progress.animateTo(targetValue = 1f, animationSpec = spec)
                        }
                        pagerState.animateScrollToPage(page = targetIndex, animationSpec = spec)
                        tabAnimJob.join()
                    } else {
                        // 超出常駐預載池之遠距頁籤：先於跳板頁錯峰預熱 Composition & Layout，避免首幀掉幀
                        val stagingPage = if (targetIndex > currentPage) targetIndex - 1 else targetIndex + 1
                        val transition = DistantTabTransition(
                            fromPage = currentPage,
                            toPage = targetIndex,
                            isPreparing = mutableStateOf(true)
                        )
                        distantTabTransitionState.value = transition
                        withFrameNanos { }
                        pagerState.scrollToPage(stagingPage)
                        withFrameNanos { }
                        transition.isPreparing.value = false
                        val tabAnimJob = launch {
                            transition.progress.animateTo(targetValue = 1f, animationSpec = spec)
                        }
                        pagerState.animateScrollToPage(page = targetIndex, animationSpec = spec)
                        tabAnimJob.join()
                    }
                } finally {
                    if (activeTabScrollJobHolder.job == coroutineContext[Job]) {
                        distantTabTransitionState.value = null
                        activeTabScrollJobHolder.job = null
                    }
                }
            }
            activeTabScrollJobHolder.job = job
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow {
            val overrideTarget = distantTabTransitionState.value?.toPage
            val target = overrideTarget ?: pagerState.targetPage
            Triple(target, pagerState.isScrollInProgress, distantTabTransitionState.value != null)
        }
            .collect { (targetIndex, inProgress, hasDistant) ->
                val listNow = currentChecklistsInPager
                val clamped = targetIndex.coerceIn(0, (listNow.size - 1).coerceAtLeast(0))
                if (clamped in listNow.indices && (inProgress || hasDistant || activeChecklistIdState.value == null)) {
                    val id = listNow[clamped].id
                    if (activeChecklistIdState.value != id) {
                        activeChecklistIdState.value = id
                        viewModel.selectChecklist(id)
                    }
                }
            }
    }

    val checklistIdsKey = remember(checklists) { checklists.map { it.id } }
    LaunchedEffect(checklistIdsKey) {
        coordinator.pruneRemovedChecklistSettings(checklistIdsKey.toHashSet())
        val currentActiveId = activeChecklistIdState.value
        if (currentActiveId == null) {
            val firstId = checklistIdsKey.firstOrNull()
            activeChecklistIdState.value = firstId
            if (firstId != null) {
                viewModel.selectChecklist(firstId)
            }
            return@LaunchedEffect
        }
        val newIdx = checklistIdsKey.indexOf(currentActiveId)
        if (newIdx >= 0) {
            if (newIdx != pagerState.currentPage && pendingScrollToChecklistId == null) {
                suppressNextPagerSettleHapticHolder.value = true
                pagerState.scrollToPage(newIdx)
            }
        } else {
            val fallbackIdx = pagerState.currentPage.coerceIn(0, (checklistIdsKey.size - 1).coerceAtLeast(0))
            val fallbackId = checklistIdsKey.getOrNull(fallbackIdx)
            activeChecklistIdState.value = fallbackId
            if (fallbackId != null) {
                viewModel.selectChecklist(fallbackId)
            }
        }
    }

    LaunchedEffect(checklists, pendingScrollToChecklistId) {
        val targetId = pendingScrollToChecklistId ?: return@LaunchedEffect
        val targetIndex = checklists.indexOfFirst { it.id == targetId }
        if (targetIndex >= 0) {
            viewModel.clearPendingScroll()
            navigateToPage(targetIndex)
        }
    }

    LaunchedEffect(
        pendingAutoFocusInput,
        isReadyForInput,
        pendingScrollToChecklistId,
        coordinator.isModalPresent
    ) {
        if (!pendingAutoFocusInput) return@LaunchedEffect
        if (!isReadyForInput || pendingScrollToChecklistId != null || coordinator.isModalPresent) {
            return@LaunchedEffect
        }
        coordinator.focusQuickInputForAutoAdd()
        viewModel.consumeAutoFocusInput()
    }

    val submitNewItem: () -> Unit = remember(pagerState, viewModel, coordinator, tactileHaptics, tactileSounds) {
        {
            val trimmed = coordinator.inputTextState.value.trim()
            val listNow = currentChecklistsInPager
            if (trimmed.isNotEmpty() && pagerState.currentPage in listNow.indices) {
                val currentChecklistId = listNow[pagerState.currentPage].id
                viewModel.addItem(currentChecklistId, trimmed)
                coordinator.inputTextState.value = ""
                tactileHaptics.performUiToggle(playSound = false)
                tactileSounds.playItemAdd()
            }
        }
    }
    coordinator.submitHolder.onSubmit = submitNewItem

    val stableChecklists = remember(checklists) { ImmutableList(checklists) }
    val distantTabTransitionProvider = remember(distantTabTransitionState) {
        { distantTabTransitionState.value }
    }
    val activeChecklistIdProvider = remember(activeChecklistIdState) {
        { activeChecklistIdState.value }
    }
    val onReorderChecklistsStable = remember(viewModel) {
        { orderedIds: List<Long> -> viewModel.reorderChecklists(orderedIds) }
    }
    val onMoveChecklistLeftStable = remember(viewModel) {
        { id: Long -> viewModel.moveChecklistByStep(id, -1) }
    }
    val onMoveChecklistRightStable = remember(viewModel) {
        { id: Long -> viewModel.moveChecklistByStep(id, 1) }
    }
    val onAddChecklistStable = remember(coordinator) {
        {
            coordinator.openModal(
                ChecklistModalContent.CreateChecklist,
                coordinator.addChecklistFocusRequester
            )
        }
    }
    val onRenameChecklistInlineStable = remember(viewModel) {
        { id: Long, newName: String -> viewModel.renameChecklist(id, newName) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = startupRevealAnim.value.coerceIn(0f, 1f)
                alpha = p
                val revealScale = if (isReducedMotion) 1f else lerp(0.988f, 1f, p)
                scaleX = revealScale
                scaleY = revealScale
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ExpandingTabBarHost(
                viewModel = viewModel,
                stableChecklists = stableChecklists,
                pagerState = pagerState,
                distantTabTransitionProvider = distantTabTransitionProvider,
                activeChecklistIdProvider = activeChecklistIdProvider,
                onSelectPage = navigateToPage,
                onReorderChecklists = onReorderChecklistsStable,
                onRenameChecklist = onRenameChecklistInlineStable,
                onInlineRenameActiveChanged = coordinator.onInlineRenameActiveChangedStable,
                onMoveChecklistLeft = onMoveChecklistLeftStable,
                onMoveChecklistRight = onMoveChecklistRightStable,
                onAddChecklist = onAddChecklistStable,
                addButtonFocusRequester = coordinator.addChecklistFocusRequester
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
                val canDeleteChecklist = checklists.size > 1
                HorizontalPager(
                    state = pagerState,
                    key = { page -> checklists.getOrNull(page)?.id ?: page },
                    userScrollEnabled = coordinator.editingItemId == null,
                    beyondViewportPageCount = (checklists.size - 1).coerceIn(1, 5),
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val checklist = checklists.getOrNull(pageIndex) ?: return@HorizontalPager
                    ChecklistPageSlotHost(
                        checklist = checklist,
                        pageIndex = pageIndex,
                        canDeleteChecklist = canDeleteChecklist,
                        pagerState = pagerState,
                        distantTabTransitionState = distantTabTransitionState,
                        viewModel = viewModel,
                        pageViewModelHolder = pageViewModelHolder,
                        coordinator = coordinator,
                        isReducedMotion = isReducedMotion
                    )
                }

                TotalCheckSnackbarHost(
                    hostState = coordinator.snackbarHostState,
                    bottomOverlayInsetPxProvider = coordinator.bottomOverlayInsetPxProvider,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun TotalCheckSkeletonHost(
    viewModel: MainViewModel,
    coordinator: TotalCheckUiCoordinatorState,
    checklists: List<ChecklistEntity>,
    isDarkMode: Boolean,
    pendingScrollToChecklistId: Long?,
    isReadyForInput: Boolean,
    startupRevealAnim: Animatable<Float, AnimationVector1D>,
    isReducedMotionGlobal: Boolean
) {
    val density = LocalDensity.current
    val navBarInsets = WindowInsets.navigationBars
    val itemsByChecklist by viewModel.itemsByChecklist.collectAsStateWithLifecycle()
    val filterStatesByChecklist by viewModel.filterStatesByChecklist.collectAsStateWithLifecycle()
    val selectedChecklistId by viewModel.selectedChecklistId.collectAsStateWithLifecycle()
    val activeSkeletonChecklistId = pendingScrollToChecklistId ?: selectedChecklistId
    val resolvedSkeletonChecklistId = activeSkeletonChecklistId ?: checklists.firstOrNull()?.id
    val showUncheckedOnly = resolvedSkeletonChecklistId
        ?.let { filterStatesByChecklist[it]?.showUncheckedOnly }
        ?: false

    val skeletonBottomPadDp = with(density) {
        (navBarInsets.getBottom(density).toFloat() + coordinator.quickBarBodyHeightHolder.value).toDp()
    }
    TotalCheckSkeletonShimmer(
        isDarkTheme = isDarkMode,
        checklists = checklists,
        itemsByChecklist = itemsByChecklist,
        showUncheckedOnly = showUncheckedOnly,
        activeChecklistId = activeSkeletonChecklistId,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .graphicsLayer {
                val p = startupRevealAnim.value.coerceIn(0f, 1f)
                alpha = 1f - p
                val exitScale = if (isReducedMotionGlobal) 1f else lerp(1f, 1.012f, p)
                scaleX = exitScale
                scaleY = exitScale
            }
            .then(
                if (!isReadyForInput) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(bottom = skeletonBottomPadDp)
    )
}


