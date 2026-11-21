package com.example.totalcheck.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.min

private const val SETTINGS_CARD_COUNT = 4
private const val INFINITE_PAGER_COUNT = 32_000
private const val INFINITE_PAGER_BASE = 16_000 // 可被 4 整除，居中確保雙向皆能無限循環

private fun logicalCardIndex(virtualPage: Int): Int {
    return ((virtualPage % SETTINGS_CARD_COUNT) + SETTINGS_CARD_COUNT) % SETTINGS_CARD_COUNT
}

@Immutable
private data class CenterFocusMetrics(
    val signedNorm: Float,
    val absDistance: Float,
    val easedDistance: Float,
    val focusWeight: Float
)

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * 依據 `docs/skills/center-focus-scaling/SKILL.md` 以捲動容器真實可見中心計算中心聚焦度量：
 * - 僅在 Draw / GraphicsLayer 階段讀取 `pagerState.layoutInfo`，避免每一幀觸發 Recomposition。
 * - 距離正規化後以 smoothstep 平滑映射為 [0, 1] 聚焦權重，視覺焦點與業務選中狀態完全解耦。
 */
private fun computeCenterFocusMetrics(
    virtualPage: Int,
    pagerState: PagerState,
    fallbackViewportWidthPx: Int
): CenterFocusMetrics {
    val layoutInfo = pagerState.layoutInfo
    val pageSizePx = layoutInfo.pageSize
    val viewportWidthPx = if (layoutInfo.viewportSize.width > 0) {
        layoutInfo.viewportSize.width
    } else {
        fallbackViewportWidthPx
    }

    val rawSignedNorm = if (pageSizePx > 0 && viewportWidthPx > 0) {
        val pageStepPx = (pageSizePx + layoutInfo.pageSpacing).coerceAtLeast(1).toFloat()
        val containerCenterPx = viewportWidthPx * 0.5f
        val visiblePage = layoutInfo.visiblePagesInfo.firstOrNull { it.index == virtualPage }
        val pageOffsetPx = when {
            visiblePage != null -> visiblePage.offset.toFloat()
            layoutInfo.visiblePagesInfo.isNotEmpty() -> {
                val anchor = layoutInfo.visiblePagesInfo.first()
                anchor.offset.toFloat() + (virtualPage - anchor.index) * pageStepPx
            }
            else -> ((virtualPage - pagerState.currentPage) - pagerState.currentPageOffsetFraction) * pageStepPx
        }
        val pageCenterPx = layoutInfo.beforeContentPadding + pageOffsetPx + pageSizePx * 0.5f
        ((pageCenterPx - containerCenterPx) / pageStepPx).coerceIn(-1f, 1f)
    } else {
        ((virtualPage - pagerState.currentPage) - pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
    }

    val absDistance = rawSignedNorm.absoluteValue.coerceIn(0f, 1f)
    val easedDistance = smoothstep(0f, 1f, absDistance)
    val focusWeight = 1f - easedDistance
    return CenterFocusMetrics(
        signedNorm = rawSignedNorm,
        absDistance = absDistance,
        easedDistance = easedDistance,
        focusWeight = focusWeight
    )
}

/**
 * 資訊卡設定面板（卡片式無限循環架構）：
 * - 頂部精簡控制列（無文字標題）：4 顆動態液態圖示⇄圓點指示器置中、右上角關閉按鈕 (✕) 靠右，將最大空間留給卡片區。
 * - 下方採中心聚焦縮放（Center-focus Scaling）無限循環 HorizontalPager：依卡片中心與容器可見中心距離計算縮放與透明過渡。
 * - 展開時中間主卡先自容器內縮放浮現，接著後方兩側鄰卡由主卡後方橫向滑出微露；關閉時嚴格反向退出容器。
 */
@Composable
internal fun InfoCardSettingsPanelContent(
    checklistId: Long,
    initialCardIndex: Int,
    onActiveCardIndexChanged: (Int) -> Unit,
    checklistTagPool: List<TagDefinition>,
    onCreateTagInPool: (name: String, iconKey: String, scope: TagScope) -> Unit,
    onDeleteTagFromPool: (TagDefinition) -> Unit,
    totalItemCount: Int,
    archivedCount: Int,
    archivedItems: List<CheckItemEntity>,
    onUnarchiveItem: (CheckItemEntity) -> Unit,
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit,
    onImportFromClipboard: () -> Unit,
    onExportTextToClipboard: () -> Unit,
    onExportJsonToClipboard: () -> Unit,
    onExportJsonToFile: () -> Unit,
    displayConfig: ChecklistDisplayConfig,
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit,
    onResetDisplayConfig: () -> Unit,
    headerRevealProvider: () -> Float,
    activeCardRevealProvider: () -> Float,
    neighborCardsRevealProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    val enterShiftPx = with(density) { 10.dp.toPx() }
    val headerShiftPx = with(density) { 6.dp.toPx() }
    val neighborSlideXPx = with(density) { 40.dp.toPx() }
    val sideDropPx = with(density) { 4.dp.toPx() }

    val startVirtualPage = remember(initialCardIndex) {
        INFINITE_PAGER_BASE + initialCardIndex.coerceIn(0, SETTINGS_CARD_COUNT - 1)
    }
    val pagerState = rememberPagerState(
        initialPage = startVirtualPage,
        pageCount = { INFINITE_PAGER_COUNT }
    )
    var pagerViewportWidthPx by remember { mutableIntStateOf(0) }
    val currentLogicalIndex by remember {
        derivedStateOf { logicalCardIndex(pagerState.currentPage) }
    }
    val settledLogicalIndex by remember {
        derivedStateOf { logicalCardIndex(pagerState.settledPage) }
    }

    // 業務選擇與視覺焦點分離：僅於卡片真正穩定停靠（settledPage）後同步激活索引、收合鍵盤與觸發段位震動
    var hasTrackedInitialPage by remember { mutableStateOf(false) }
    LaunchedEffect(settledLogicalIndex) {
        onActiveCardIndexChanged(settledLogicalIndex)
        if (hasTrackedInitialPage) {
            keyboardController?.hide()
            focusManager.clearFocus()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else {
            hasTrackedInitialPage = true
        }
    }

    // 保存清單標籤卡片的輸入草稿與圖示選擇，左右循環切換時不遺失草稿
    var checklistNewTagName by remember { mutableStateOf("") }
    var checklistSelectedIconKey by remember { mutableStateOf(TagCatalog.DEFAULT_ICON_KEY) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 18.dp, bottom = 8.dp)
            .testTag("info_card_settings_panel")
    ) {
        // 頂部精簡液態分段指示條（Y = 18..40dp，與右上角 30dp 關閉鈕 Y = 14..44dp 垂直居中對齊）：
        // 未選中呈現極簡圖示，主色液態膠囊滑過覆蓋後以 clipPath 無極揭示極簡圓點
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .padding(horizontal = 56.dp)
                .graphicsLayer {
                    val reveal = headerRevealProvider().coerceIn(0f, 1f)
                    alpha = reveal
                    translationY = (1f - reveal) * headerShiftPx
                    val s = lerp(0.92f, 1f, reveal)
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center
        ) {
            LiquidSettingsPageIndicator(
                selectedIndex = currentLogicalIndex,
                currentVirtualPageProvider = { pagerState.currentPage },
                settledVirtualPageProvider = { pagerState.settledPage },
                dragOffsetFractionProvider = { pagerState.currentPageOffsetFraction },
                isDraggingProvider = { pagerState.isScrollInProgress },
                onSelectIndex = { targetLogical ->
                    if (targetLogical != currentLogicalIndex) {
                        val forward = (targetLogical - currentLogicalIndex + SETTINGS_CARD_COUNT) % SETTINGS_CARD_COUNT
                        val backward = forward - SETTINGS_CARD_COUNT
                        val delta = if (forward <= -backward) forward else backward
                        val destination = pagerState.currentPage + delta
                        scope.launch {
                            if (isReducedMotion) {
                                pagerState.scrollToPage(destination)
                            } else {
                                pagerState.animateScrollToPage(destination)
                            }
                        }
                    }
                },
                modifier = Modifier.testTag("info_settings_page_indicators")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 無限循環中心聚焦縮放輪播：起點固定於 Y = 48dp（嚴格低於關閉鈕下緣 Y = 44dp），
        // 依卡片中心與滾動容器可見中心距離映射縮放（X: 0.90 / Y: 0.86）與淡化（0.84），兩側點擊直接滾動聚焦
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 56.dp),
            pageSpacing = 8.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    pagerViewportWidthPx = size.width
                }
                .testTag("info_settings_card_pager")
        ) { virtualPage ->
            val cardIndex = logicalCardIndex(virtualPage)
            val isCenterMost by remember(virtualPage) {
                derivedStateOf { virtualPage == pagerState.currentPage }
            }
            val cardCornerPx = with(density) { 18.dp.toPx() }
            val borderStrokeWidthPx = with(density) { 1.dp.toPx() }
            val cardFocusedBorderColor = colorScheme.outlineVariant
            val cardUnfocusedBorderColor = colorScheme.outlineVariant.copy(alpha = 0.65f)
            val dimScrimColor = colorScheme.surfaceContainerLow

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isCenterMost) 2f else 1f)
                    .graphicsLayer {
                        val metrics = computeCenterFocusMetrics(
                            virtualPage = virtualPage,
                            pagerState = pagerState,
                            fallbackViewportWidthPx = pagerViewportWidthPx
                        )
                        val easedDist = metrics.easedDistance
                        val carouselScaleX = lerp(1f, 0.90f, easedDist)
                        val carouselScaleY = lerp(1f, 0.86f, easedDist)
                        val carouselAlpha = lerp(1f, 0.84f, easedDist)

                        val activeReveal = activeCardRevealProvider().coerceIn(0f, 1f)
                        val neighborReveal = neighborCardsRevealProvider().coerceIn(0f, 1f)
                        val effectiveReveal = lerp(activeReveal, neighborReveal, easedDist)

                        // 中間主卡由容器內縮放浮現；後方兩側相鄰卡片由主卡後方橫向滑出微露
                        val centerScaleFactor = lerp(0.88f, 1f, activeReveal)
                        val neighborScaleFactor = lerp(0.86f, 1f, neighborReveal)
                        val revealScale = lerp(centerScaleFactor, neighborScaleFactor, easedDist)

                        val centerSlideY = lerp(enterShiftPx, 0f, activeReveal)
                        val neighborSlideY = lerp(enterShiftPx * 0.45f, 0f, neighborReveal)
                        val sideDropY = lerp(0f, sideDropPx, easedDist)
                        val revealTranslationY = lerp(centerSlideY, neighborSlideY, easedDist) + sideDropY

                        val sideSign = when {
                            metrics.signedNorm < -0.001f -> 1f  // 左側鄰卡：初始收於主卡後方（右移），展開時向左滑出
                            metrics.signedNorm > 0.001f -> -1f  // 右側鄰卡：初始收於主卡後方（左移），展開時向右滑出
                            else -> 0f
                        }
                        val sideRevealTranslationX = sideSign * easedDist * lerp(neighborSlideXPx, 0f, neighborReveal)

                        // 垂直軸心貼近底緣 (0.90f)，使兩側卡片與切頁縮放時頂端高度明顯下移、底緣整齊收斂
                        val pivotX = (0.5f - metrics.signedNorm * 0.45f).coerceIn(0.05f, 0.95f)
                        transformOrigin = TransformOrigin(pivotX, 0.90f)

                        alpha = (effectiveReveal * carouselAlpha).coerceIn(0f, 1f)
                        translationX = sideRevealTranslationX
                        translationY = revealTranslationY
                        scaleX = carouselScaleX * revealScale
                        scaleY = carouselScaleY * revealScale
                    }
                    .drawWithContent {
                        drawContent()
                        val metrics = computeCenterFocusMetrics(
                            virtualPage = virtualPage,
                            pagerState = pagerState,
                            fallbackViewportWidthPx = pagerViewportWidthPx
                        )
                        val sideFadeWeight = metrics.easedDistance
                        if (sideFadeWeight > 0.01f) {
                            drawRoundRect(
                                color = dimScrimColor.copy(alpha = 0.14f * sideFadeWeight),
                                cornerRadius = CornerRadius(cardCornerPx, cardCornerPx)
                            )
                        }
                        val borderColor = lerpColor(
                            cardUnfocusedBorderColor,
                            cardFocusedBorderColor,
                            metrics.focusWeight
                        )
                        val halfStroke = borderStrokeWidthPx * 0.5f
                        val corner = (cardCornerPx - halfStroke).coerceAtLeast(0f)
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(halfStroke, halfStroke),
                            size = Size(
                                width = (size.width - borderStrokeWidthPx).coerceAtLeast(0f),
                                height = (size.height - borderStrokeWidthPx).coerceAtLeast(0f)
                            ),
                            cornerRadius = CornerRadius(corner, corner),
                            style = Stroke(width = borderStrokeWidthPx)
                        )
                    }
            ) {
                when (cardIndex) {
                    0 -> TagScopeSettingsCard(
                        scope = TagScope.CHECKLIST,
                        title = stringResource(R.string.info_settings_card_checklist_title),
                        headerIcon = Icons.Outlined.LocalOffer,
                        tags = checklistTagPool,
                        newTagName = checklistNewTagName,
                        onNewTagNameChange = { checklistNewTagName = it },
                        selectedIconKey = checklistSelectedIconKey,
                        onSelectIconKey = { checklistSelectedIconKey = it },
                        onCreateTag = { cleanName, iconKey ->
                            onCreateTagInPool(cleanName, iconKey, TagScope.CHECKLIST)
                            checklistNewTagName = ""
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDeleteTag = onDeleteTagFromPool,
                        cardTestTag = "settings_card_checklist_tags"
                    )

                    1 -> ArchivedItemsSettingsCard(
                        archivedCount = archivedCount,
                        archivedItems = archivedItems,
                        onUnarchiveItem = onUnarchiveItem,
                        onDeleteArchivedItemForever = onDeleteArchivedItemForever,
                        cardTestTag = "settings_card_archived_items"
                    )

                    2 -> ImportExportSettingsCard(
                        totalCombinedCount = totalItemCount + archivedCount,
                        onImportFromClipboard = onImportFromClipboard,
                        onExportTextToClipboard = onExportTextToClipboard,
                        onExportJsonToClipboard = onExportJsonToClipboard,
                        onExportJsonToFile = onExportJsonToFile,
                        cardTestTag = "settings_card_import_export"
                    )

                    else -> ChecklistGeneralSettingsCard(
                        checklistId = checklistId,
                        displayConfig = displayConfig,
                        onUpdateDisplayConfig = onUpdateDisplayConfig,
                        onResetDisplayConfig = onResetDisplayConfig,
                        cardTestTag = "settings_card_general"
                    )
                }

                // 側卡點擊聚焦攔截層：避免誤觸鄰卡內部控件，點擊即平滑聚焦至中心
                if (!isCenterMost) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    scope.launch {
                                        if (isReducedMotion) {
                                            pagerState.scrollToPage(virtualPage)
                                        } else {
                                            pagerState.animateScrollToPage(virtualPage)
                                        }
                                    }
                                }
                            )
                    )
                }
            }
        }
    }
}

@Immutable
private data class LiquidIndicatorBounds(
    val left: Float,
    val right: Float
)

private class LiquidDragStretchHolder {
    var stretchPx: Float = 0f
}

/**
 * 依據 `docs/skills/liquid-tab-indicator/SKILL.md` 建構之設定面板頂部液態指示條：
 * - 底層：4 個極簡純線條圖示（標籤 / 封存 / 匯入匯出 / 設定），各自獨立可點擊切換。
 * - 中層：非對稱前後緣快慢彈簧驅動之實心 `primary` 液態膠囊，並於手指左右拖曳卡片時朝方向跟手預拉伸。
 * - 頂層：以 `clipPath(indicatorPath)` 像素級裁切之 `onPrimary` 極簡圓點；膠囊滑過圖示時無極轉換為圓點。
 */
@Composable
private fun LiquidSettingsPageIndicator(
    selectedIndex: Int,
    currentVirtualPageProvider: () -> Int,
    settledVirtualPageProvider: () -> Int,
    dragOffsetFractionProvider: () -> Float,
    isDraggingProvider: () -> Boolean,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val icons = remember {
        listOf(
            Icons.Outlined.LocalOffer,
            Icons.Outlined.Archive,
            Icons.Rounded.SwapVert,
            Icons.Rounded.Tune
        )
    }

    val safeIndex = selectedIndex.coerceIn(0, icons.lastIndex)
    val segmentBounds = remember { mutableStateMapOf<Int, LiquidIndicatorBounds>() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val leadingEdge = remember { Animatable(0f) }
    val trailingEdge = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var lastSelectedIndex by remember { mutableIntStateOf(safeIndex) }
    val dragStretchHolder = remember { LiquidDragStretchHolder() }

    val targetBounds = segmentBounds[safeIndex]

    LaunchedEffect(safeIndex, targetBounds, isReducedMotion) {
        val bounds = targetBounds ?: return@LaunchedEffect
        if (!hasInitialized || isReducedMotion) {
            dragStretchHolder.stretchPx = 0f
            leadingEdge.snapTo(bounds.left)
            trailingEdge.snapTo(bounds.right)
            hasInitialized = true
            lastSelectedIndex = safeIndex
            return@LaunchedEffect
        }

        if (safeIndex == lastSelectedIndex) {
            dragStretchHolder.stretchPx = 0f
            leadingEdge.snapTo(bounds.left)
            trailingEdge.snapTo(bounds.right)
            return@LaunchedEffect
        }

        // 若滑動換頁前處於跟手預拉伸狀態，將已繪製的偏移無縫吸收回對應邊緣，消除換頁瞬間 1 幀跳動
        val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else Float.MAX_VALUE
        val absorbedStretch = dragStretchHolder.stretchPx
        dragStretchHolder.stretchPx = 0f
        if (absorbedStretch > 0.5f) {
            trailingEdge.snapTo((trailingEdge.value + absorbedStretch).coerceIn(0f, maxW))
        } else if (absorbedStretch < -0.5f) {
            leadingEdge.snapTo((leadingEdge.value + absorbedStretch).coerceIn(0f, maxW))
        }

        val currentCenter = (leadingEdge.value + trailingEdge.value) * 0.5f
        val targetCenter = (bounds.left + bounds.right) * 0.5f
        val movingRight = targetCenter >= currentCenter
        lastSelectedIndex = safeIndex

        val fastSpring = spring<Float>(
            dampingRatio = 0.82f,
            stiffness = 550f,
            visibilityThreshold = 0.5f
        )
        val slowSpring = spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 380f,
            visibilityThreshold = 0.5f
        )

        coroutineScope {
            launch {
                leadingEdge.animateTo(
                    targetValue = bounds.left,
                    animationSpec = if (movingRight) slowSpring else fastSpring
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = bounds.right,
                    animationSpec = if (movingRight) fastSpring else slowSpring
                )
            }
        }
    }

    val indicatorPath = remember { Path() }

    fun computeLiquidRange(trackW: Float): Pair<Float, Float> {
        var rawLeft = min(leadingEdge.value, trailingEdge.value)
        var rawRight = max(leadingEdge.value, trailingEdge.value)
        if (!isReducedMotion && isDraggingProvider() && trackW > 0f) {
            val currentPage = currentVirtualPageProvider()
            val settledPage = settledVirtualPageProvider()
            val stretchPx = if (currentPage == settledPage) {
                val segW = trackW / SETTINGS_CARD_COUNT.toFloat()
                val frac = dragOffsetFractionProvider().coerceIn(-0.5f, 0.5f)
                (frac * segW * 0.44f).also { dragStretchHolder.stretchPx = it }
            } else {
                // 跨頁切換剎那維持既有預拉伸量，直到 LaunchedEffect 吸收接續
                dragStretchHolder.stretchPx
            }
            if (stretchPx > 0f) {
                rawRight += stretchPx
            } else if (stretchPx < 0f) {
                rawLeft += stretchPx
            }
        } else if (!isDraggingProvider()) {
            dragStretchHolder.stretchPx = 0f
        }
        val left = rawLeft.coerceIn(0f, trackW)
        val right = rawRight.coerceIn(left, trackW)
        return left to right
    }

    Box(
        modifier = modifier
            .width(156.dp)
            .height(22.dp)
            .selectableGroup()
            .clip(RoundedCornerShape(50))
            .background(colorScheme.surfaceContainerHighest.copy(alpha = 0.82f))
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50))
                .clipToBounds()
                .onSizeChanged { trackWidthPx = it.width }
        ) {
            // Layer 1（底層可互動）：4 格極簡小圖示
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icons.forEachIndexed { index, icon ->
                    val isSelected = index == safeIndex
                    val desc = stringResource(
                        R.string.info_settings_card_page_indicator_cd,
                        index + 1,
                        SETTINGS_CARD_COUNT
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                val left = coords.positionInParent().x
                                val right = left + coords.size.width.toFloat()
                                val next = LiquidIndicatorBounds(left, right)
                                if (segmentBounds[index] != next) {
                                    segmentBounds[index] = next
                                }
                            }
                            .semantics {
                                selected = isSelected
                                contentDescription = desc
                            }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Tab,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                onClick = { onSelectIndex(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            // Layer 2（中層液態膠囊）：僅於 Draw 階段讀取雙邊緣與預拉伸量，不透明 primary 遮蔽覆蓋到的底層圖示
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        if (!hasInitialized || size.width <= 0f || size.height <= 0f) return@drawBehind
                        val (left, right) = computeLiquidRange(size.width)
                        val width = right - left
                        if (width <= 0.5f) return@drawBehind
                        val radius = size.height * 0.5f
                        drawRoundRect(
                            color = colorScheme.primary,
                            topLeft = Offset(left, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(radius, radius)
                        )
                    }
            )

            // Layer 3（頂層裁切圓點）：嚴格裁切在液態膠囊範圍內，呈現極簡無極圓點切換
            Row(
                modifier = Modifier
                    .matchParentSize()
                    .clearAndSetSemantics { }
                    .drawWithContent {
                        if (!hasInitialized || size.width <= 0f || size.height <= 0f) return@drawWithContent
                        val (left, right) = computeLiquidRange(size.width)
                        if (right - left <= 0.5f) return@drawWithContent
                        val radius = size.height * 0.5f
                        indicatorPath.reset()
                        indicatorPath.addRoundRect(
                            RoundRect(
                                left = left,
                                top = 0f,
                                right = right,
                                bottom = size.height,
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        )
                        clipPath(indicatorPath) {
                            this@drawWithContent.drawContent()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(SETTINGS_CARD_COUNT) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colorScheme.onPrimary)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCardHeader(
    icon: ImageVector,
    title: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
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
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagScopeSettingsCard(
    scope: TagScope,
    title: String,
    headerIcon: ImageVector,
    tags: List<TagDefinition>,
    newTagName: String,
    onNewTagNameChange: (String) -> Unit,
    selectedIconKey: String,
    onSelectIconKey: (String) -> Unit,
    onCreateTag: (cleanName: String, iconKey: String) -> Unit,
    onDeleteTag: (TagDefinition) -> Unit,
    cardTestTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val sanitizedName = TagCatalog.sanitizeTagName(newTagName)
    val canCreate = sanitizedName.isNotEmpty()

    val submit: () -> Unit = {
        if (canCreate) {
            onCreateTag(sanitizedName, selectedIconKey)
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            SettingsCardHeader(
                icon = headerIcon,
                title = title,
                count = tags.size
            )

            // 精簡新增標籤輸入列（輸入框 + 建立鈕）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (newTagName.isEmpty()) {
                            Text(
                                text = stringResource(
                                    if (scope == TagScope.GLOBAL) {
                                        R.string.item_tags_new_global_placeholder
                                    } else {
                                        R.string.item_tags_new_checklist_placeholder
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = newTagName,
                            onValueChange = onNewTagNameChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_new_tag_name_input_${scope.name.lowercase()}")
                        )
                    }
                }

                TactileButton(
                    onClick = submit,
                    enabled = canCreate,
                    shape = RoundedCornerShape(12.dp),
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
                    disabledContentColor = colorScheme.onSurface.copy(alpha = 0.38f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .testTag("settings_create_tag_button_${scope.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = stringResource(R.string.action_create),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 固定 6 格非滑動液態圖示選擇列（5 個系統固定常用圖示＋第 6 格「⋯」氣泡浮窗格選取更多圖示）
            LiquidFixedTagIconRow(
                scope = scope,
                selectedKey = selectedIconKey,
                onSelectKey = { key ->
                    onSelectIconKey(key)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                modifier = Modifier.fillMaxWidth()
            )

            // 標籤晶片池（卡內支援垂直捲動瀏覽）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (tags.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(
                                if (scope == TagScope.GLOBAL) {
                                    R.string.settings_global_tags_empty_hint
                                } else {
                                    R.string.settings_checklist_tags_empty_hint
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tags.forEach { tagDef ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                    modifier = Modifier.testTag("settings_pool_tag_${tagDef.storageToken}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 8.dp,
                                            end = 4.dp,
                                            top = 3.dp,
                                            bottom = 3.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = TagCatalog.resolveTagIcon(
                                                iconKey = tagDef.iconKey,
                                                scope = tagDef.scope
                                            ),
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = tagDef.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        TactileIconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDeleteTag(tagDef)
                                            },
                                            modifier = Modifier
                                                .size(20.dp)
                                                .testTag("delete_pool_tag_${tagDef.storageToken}"),
                                            shape = CircleShape,
                                            containerColor = colorScheme.errorContainer.copy(alpha = 0.65f),
                                            contentColor = colorScheme.onErrorContainer
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(
                                                    R.string.cd_delete_tag_from_pool,
                                                    tagDef.name
                                                ),
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivedItemsSettingsCard(
    archivedCount: Int,
    archivedItems: List<CheckItemEntity>,
    onUnarchiveItem: (CheckItemEntity) -> Unit,
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit,
    cardTestTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SettingsCardHeader(
                icon = Icons.Rounded.Archive,
                title = stringResource(R.string.info_settings_card_archived_title),
                count = archivedCount
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (archivedItems.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.archived_items_empty_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.archived_items_empty_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        archivedItems.forEach { archivedItem ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("inline_archived_item_${archivedItem.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = archivedItem.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (archivedItem.isChecked) FontWeight.Normal else FontWeight.Medium,
                                        color = if (archivedItem.isChecked) {
                                            colorScheme.onSurface.copy(alpha = 0.45f)
                                        } else {
                                            colorScheme.onSurface
                                        },
                                        textDecoration = if (archivedItem.isChecked) {
                                            TextDecoration.LineThrough
                                        } else {
                                            TextDecoration.None
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        TactileIconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUnarchiveItem(archivedItem)
                                            },
                                            modifier = Modifier
                                                .size(28.dp)
                                                .testTag("inline_unarchive_${archivedItem.id}"),
                                            shape = CircleShape,
                                            containerColor = colorScheme.primaryContainer,
                                            contentColor = colorScheme.onPrimaryContainer
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Unarchive,
                                                contentDescription = stringResource(
                                                    R.string.cd_unarchive_item,
                                                    archivedItem.label
                                                ),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        TactileIconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onDeleteArchivedItemForever(archivedItem)
                                            },
                                            modifier = Modifier
                                                .size(28.dp)
                                                .testTag("inline_delete_archived_${archivedItem.id}"),
                                            shape = CircleShape,
                                            containerColor = colorScheme.errorContainer.copy(alpha = 0.72f),
                                            contentColor = colorScheme.onErrorContainer
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(
                                                    R.string.cd_delete_archived_item_forever,
                                                    archivedItem.label
                                                ),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportExportSettingsCard(
    totalCombinedCount: Int,
    onImportFromClipboard: () -> Unit,
    onExportTextToClipboard: () -> Unit,
    onExportJsonToClipboard: () -> Unit,
    onExportJsonToFile: () -> Unit,
    cardTestTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SettingsCardHeader(
                icon = Icons.Rounded.ImportExport,
                title = stringResource(R.string.info_settings_card_transfer_title),
                count = totalCombinedCount
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TactileButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onImportFromClipboard()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_import_from_clipboard_button"),
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPasteGo,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.transfer_import_from_clipboard),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = stringResource(R.string.transfer_import_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )

                Spacer(modifier = Modifier.weight(1f, fill = false))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransferExportActionButton(
                        icon = Icons.Rounded.ContentCopy,
                        label = stringResource(R.string.transfer_export_text_clipboard),
                        testTag = "settings_export_text_clipboard_button",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExportTextToClipboard()
                        }
                    )
                    TransferExportActionButton(
                        icon = Icons.Rounded.DataObject,
                        label = stringResource(R.string.transfer_export_json_clipboard),
                        testTag = "settings_export_json_clipboard_button",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExportJsonToClipboard()
                        }
                    )
                    TransferExportActionButton(
                        icon = Icons.Rounded.FileDownload,
                        label = stringResource(R.string.transfer_export_json_file),
                        testTag = "settings_export_json_file_button",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExportJsonToFile()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferExportActionButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    TactileButton(
        onClick = onClick,
        modifier = modifier.testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        containerColor = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 7.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class DisplayPresetOption(
    val key: String,
    val title: String,
    val config: ChecklistDisplayConfig
)

@Composable
private fun ChecklistGeneralSettingsCard(
    checklistId: Long,
    displayConfig: ChecklistDisplayConfig,
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit,
    onResetDisplayConfig: () -> Unit,
    cardTestTag: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val defaultUnchecked = stringResource(R.string.status_unchecked)
    val defaultChecked = stringResource(R.string.status_checked)
    val defaultRemainingPrefix = stringResource(R.string.progress_left_prefix)
    val defaultAllDone = stringResource(R.string.progress_all_set)
    val defaultQuickPlaceholder = stringResource(R.string.quick_add_placeholder)

    val presetChecklistTitle = stringResource(R.string.settings_preset_checklist)
    val presetTodoTitle = stringResource(R.string.settings_preset_todo)
    val presetShoppingTitle = stringResource(R.string.settings_preset_shopping)
    val presetWatchlistTitle = stringResource(R.string.settings_preset_watchlist)

    val todoUnchecked = stringResource(R.string.settings_preset_todo_unchecked)
    val todoChecked = stringResource(R.string.settings_preset_todo_checked)
    val todoRemaining = stringResource(R.string.settings_preset_todo_remaining)
    val todoAllDone = stringResource(R.string.settings_preset_todo_all_done)
    val todoPlaceholder = stringResource(R.string.settings_preset_todo_placeholder)

    val shoppingUnchecked = stringResource(R.string.settings_preset_shopping_unchecked)
    val shoppingChecked = stringResource(R.string.settings_preset_shopping_checked)
    val shoppingRemaining = stringResource(R.string.settings_preset_shopping_remaining)
    val shoppingAllDone = stringResource(R.string.settings_preset_shopping_all_done)
    val shoppingPlaceholder = stringResource(R.string.settings_preset_shopping_placeholder)

    val watchlistUnchecked = stringResource(R.string.settings_preset_watchlist_unchecked)
    val watchlistChecked = stringResource(R.string.settings_preset_watchlist_checked)
    val watchlistRemaining = stringResource(R.string.settings_preset_watchlist_remaining)
    val watchlistAllDone = stringResource(R.string.settings_preset_watchlist_all_done)
    val watchlistPlaceholder = stringResource(R.string.settings_preset_watchlist_placeholder)

    val presets = remember(
        presetChecklistTitle,
        presetTodoTitle,
        presetShoppingTitle,
        presetWatchlistTitle,
        todoUnchecked,
        todoChecked,
        todoRemaining,
        todoAllDone,
        todoPlaceholder,
        shoppingUnchecked,
        shoppingChecked,
        shoppingRemaining,
        shoppingAllDone,
        shoppingPlaceholder,
        watchlistUnchecked,
        watchlistChecked,
        watchlistRemaining,
        watchlistAllDone,
        watchlistPlaceholder
    ) {
        listOf(
            DisplayPresetOption(
                key = "checklist",
                title = presetChecklistTitle,
                config = ChecklistDisplayConfig()
            ),
            DisplayPresetOption(
                key = "todo",
                title = presetTodoTitle,
                config = ChecklistDisplayConfig(
                    uncheckedLabel = todoUnchecked,
                    checkedLabel = todoChecked,
                    remainingPrefix = todoRemaining,
                    allDoneLabel = todoAllDone,
                    quickInputPlaceholder = todoPlaceholder
                )
            ),
            DisplayPresetOption(
                key = "shopping",
                title = presetShoppingTitle,
                config = ChecklistDisplayConfig(
                    uncheckedLabel = shoppingUnchecked,
                    checkedLabel = shoppingChecked,
                    remainingPrefix = shoppingRemaining,
                    allDoneLabel = shoppingAllDone,
                    quickInputPlaceholder = shoppingPlaceholder
                )
            ),
            DisplayPresetOption(
                key = "watchlist",
                title = presetWatchlistTitle,
                config = ChecklistDisplayConfig(
                    uncheckedLabel = watchlistUnchecked,
                    checkedLabel = watchlistChecked,
                    remainingPrefix = watchlistRemaining,
                    allDoneLabel = watchlistAllDone,
                    quickInputPlaceholder = watchlistPlaceholder
                )
            )
        )
    }

    val normalizedConfig = remember(displayConfig) { displayConfig.normalized() }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag(cardTestTag),
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.info_settings_card_general_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                val canReset = !normalizedConfig.isDefault
                TactileButton(
                    onClick = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResetDisplayConfig()
                    },
                    enabled = canReset,
                    modifier = Modifier
                        .height(26.dp)
                        .testTag("settings_reset_display_config_button"),
                    shape = RoundedCornerShape(50),
                    containerColor = colorScheme.surfaceContainerHighest,
                    contentColor = colorScheme.onSurface,
                    disabledContainerColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.42f),
                    disabledContentColor = colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = stringResource(R.string.cd_reset_display_config),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = stringResource(R.string.action_reset_defaults),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEach { preset ->
                        val isSelectedPreset = normalizedConfig == preset.config.normalized()
                        val chipBg by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.primaryContainer
                            } else {
                                colorScheme.surfaceContainerHigh
                            },
                            label = "settingsPresetBg_${preset.key}"
                        )
                        val chipContent by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.onPrimaryContainer
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            label = "settingsPresetContent_${preset.key}"
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = if (isSelectedPreset) {
                                colorScheme.primary.copy(alpha = 0.72f)
                            } else {
                                colorScheme.outlineVariant.copy(alpha = 0.65f)
                            },
                            label = "settingsPresetBorder_${preset.key}"
                        )
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                                .semantics { selected = isSelectedPreset }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.RadioButton,
                                    onClick = {
                                        keyboardController?.hide()
                                        focusManager.clearFocus()
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateDisplayConfig(preset.config)
                                    }
                                )
                                .testTag("settings_preset_${preset.key}"),
                            shape = RoundedCornerShape(50),
                            color = chipBg,
                            border = BorderStroke(1.dp, chipBorder)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelectedPreset) FontWeight.Bold else FontWeight.Medium,
                                    color = chipContent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactSettingsTextField(
                        syncKey = checklistId,
                        label = stringResource(R.string.settings_field_unchecked),
                        value = displayConfig.uncheckedLabel,
                        placeholder = defaultUnchecked,
                        maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                        onValueChange = { next ->
                            onUpdateDisplayConfig(displayConfig.copy(uncheckedLabel = next))
                        },
                        fieldTestTag = "settings_input_unchecked_label",
                        modifier = Modifier.weight(1f)
                    )
                    CompactSettingsTextField(
                        syncKey = checklistId,
                        label = stringResource(R.string.settings_field_checked),
                        value = displayConfig.checkedLabel,
                        placeholder = defaultChecked,
                        maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                        onValueChange = { next ->
                            onUpdateDisplayConfig(displayConfig.copy(checkedLabel = next))
                        },
                        fieldTestTag = "settings_input_checked_label",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactSettingsTextField(
                        syncKey = checklistId,
                        label = stringResource(R.string.settings_field_remaining_prefix),
                        value = displayConfig.remainingPrefix,
                        placeholder = defaultRemainingPrefix,
                        maxLength = ChecklistDisplayConfig.MAX_SHORT_STATUS_LEN,
                        onValueChange = { next ->
                            onUpdateDisplayConfig(displayConfig.copy(remainingPrefix = next))
                        },
                        fieldTestTag = "settings_input_remaining_prefix",
                        modifier = Modifier.weight(1f)
                    )
                    CompactSettingsTextField(
                        syncKey = checklistId,
                        label = stringResource(R.string.settings_field_all_done),
                        value = displayConfig.allDoneLabel,
                        placeholder = defaultAllDone,
                        maxLength = ChecklistDisplayConfig.MAX_ALL_DONE_LEN,
                        onValueChange = { next ->
                            onUpdateDisplayConfig(displayConfig.copy(allDoneLabel = next))
                        },
                        fieldTestTag = "settings_input_all_done_label",
                        modifier = Modifier.weight(1f)
                    )
                }

                CompactSettingsTextField(
                    syncKey = checklistId,
                    label = stringResource(R.string.settings_field_quick_input_placeholder),
                    value = displayConfig.quickInputPlaceholder,
                    placeholder = defaultQuickPlaceholder,
                    maxLength = ChecklistDisplayConfig.MAX_PLACEHOLDER_LEN,
                    onValueChange = { next ->
                        onUpdateDisplayConfig(displayConfig.copy(quickInputPlaceholder = next))
                    },
                    fieldTestTag = "settings_input_quick_placeholder",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CompactSettingsTextField(
    syncKey: Long,
    label: String,
    value: String,
    placeholder: String,
    maxLength: Int,
    onValueChange: (String) -> Unit,
    fieldTestTag: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var localText by remember(syncKey) { mutableStateOf(value) }
    var isFocused by remember(syncKey) { mutableStateOf(false) }

    LaunchedEffect(value, isFocused) {
        if (!isFocused && localText != value) {
            localText = value
        } else if (isFocused && localText.trim() != value.trim()) {
            // 當使用者點擊語意範本或恢復預設等外部變更時立即同步
            localText = value
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) {
            colorScheme.primary
        } else {
            colorScheme.outlineVariant.copy(alpha = 0.72f)
        },
        label = "compactFieldBorder_$fieldTestTag"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(if (isFocused) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isFocused) colorScheme.primary else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (localText.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = localText,
                        onValueChange = { raw ->
                            val clean = ChecklistDisplayConfig.sanitizeSingleLineInput(raw, maxLength)
                            localText = clean
                            onValueChange(clean)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                isFocused = focusState.isFocused
                                if (!focusState.isFocused) {
                                    val trimmed = localText.trim()
                                    if (trimmed != localText) {
                                        localText = trimmed
                                        onValueChange(trimmed)
                                    }
                                }
                            }
                            .testTag(fieldTestTag)
                    )
                }
                if (localText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    localText = ""
                                    onValueChange("")
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_clear_text),
                            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }
}

private const val PRIMARY_TAG_ICON_COUNT = 5

/**
 * 固定 6 格非滑動液態圖示選擇列（共用於資訊卡清單標籤與全域設定面板全域標籤）：
 * - 前 5 格為系統固定常用圖示；第 6 格為三圓點「⋯」更多圖示按鈕。
 * - 點擊「⋯」後於鄰近上方展開氣泡浮窗格，選用非預設圖示時，第 6 格直接顯示該圖示並套用液態高亮膠囊，再點可重新展開切換。
 */
@Composable
internal fun LiquidFixedTagIconRow(
    scope: TagScope,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current

    val primaryOptions = remember { TagCatalog.PRESET_ICONS.take(PRIMARY_TAG_ICON_COUNT) }
    val extraOptions = remember { TagCatalog.PRESET_ICONS.drop(PRIMARY_TAG_ICON_COUNT) }

    val primaryIndex = primaryOptions.indexOfFirst { it.key == selectedKey }
    val isExtraSelected = primaryIndex < 0
    val selectedSlotIndex = if (isExtraSelected) PRIMARY_TAG_ICON_COUNT else primaryIndex
    val trailingIcon = remember(selectedKey, isExtraSelected, scope) {
        if (isExtraSelected) {
            TagCatalog.resolveTagIcon(selectedKey, scope)
        } else {
            Icons.Rounded.MoreHoriz
        }
    }

    var isMorePopupOpen by remember { mutableStateOf(false) }

    val slotCount = PRIMARY_TAG_ICON_COUNT + 1
    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val leadingEdge = remember { Animatable(0f) }
    val trailingEdge = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var lastSelectedSlot by remember { mutableIntStateOf(selectedSlotIndex) }

    val targetBounds = itemBounds[selectedSlotIndex]

    LaunchedEffect(selectedSlotIndex, targetBounds, isReducedMotion) {
        val (targetLeft, targetRight) = targetBounds ?: return@LaunchedEffect

        if (!hasInitialized || isReducedMotion || selectedSlotIndex == lastSelectedSlot) {
            leadingEdge.snapTo(targetLeft)
            trailingEdge.snapTo(targetRight)
            hasInitialized = true
            lastSelectedSlot = selectedSlotIndex
            return@LaunchedEffect
        }

        val currentCenter = (leadingEdge.value + trailingEdge.value) * 0.5f
        val targetCenter = (targetLeft + targetRight) * 0.5f
        val movingRight = targetCenter >= currentCenter
        lastSelectedSlot = selectedSlotIndex

        val fastSpring = spring<Float>(
            dampingRatio = 0.82f,
            stiffness = 550f,
            visibilityThreshold = 0.5f
        )
        val slowSpring = spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 380f,
            visibilityThreshold = 0.5f
        )

        coroutineScope {
            launch {
                leadingEdge.animateTo(
                    targetValue = targetLeft,
                    animationSpec = if (movingRight) slowSpring else fastSpring
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = targetRight,
                    animationSpec = if (movingRight) fastSpring else slowSpring
                )
            }
        }
    }

    val trackColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.36f)
    val indicatorColor = colorScheme.primaryContainer
    val selectedIconColor = colorScheme.onPrimaryContainer
    val unselectedIconColor = colorScheme.onSurfaceVariant
    val indicatorPath = remember { Path() }

    Box(
        modifier = modifier
            .selectableGroup()
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { trackWidthPx = it.width }
                .drawBehind {
                    if (!hasInitialized || size.width <= 0f || size.height <= 0f) {
                        return@drawBehind
                    }
                    val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else size.width
                    val left = min(leadingEdge.value, trailingEdge.value).coerceIn(0f, maxW)
                    val right = max(leadingEdge.value, trailingEdge.value).coerceIn(left, maxW)
                    val width = right - left
                    if (width <= 0.5f) return@drawBehind
                    val radius = size.height * 0.5f
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                }
        ) {
            LiquidFixedIconTrackRow(
                scope = scope,
                primaryOptions = primaryOptions,
                slotCount = slotCount,
                trailingIcon = trailingIcon,
                selectedSlotIndex = selectedSlotIndex,
                iconTint = unselectedIconColor,
                interactive = true,
                isMorePopupOpen = isMorePopupOpen,
                extraOptions = extraOptions,
                selectedKey = selectedKey,
                onSelectPrimary = { key ->
                    isMorePopupOpen = false
                    onSelectKey(key)
                },
                onToggleMorePopup = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isMorePopupOpen = !isMorePopupOpen
                },
                onSelectMoreIcon = { key ->
                    onSelectKey(key)
                    isMorePopupOpen = false
                },
                onDismissMorePopup = { isMorePopupOpen = false },
                onBoundsMeasured = { index, left, right ->
                    val next = left to right
                    if (itemBounds[index] != next) {
                        itemBounds[index] = next
                    }
                }
            )

            LiquidFixedIconTrackRow(
                scope = scope,
                primaryOptions = primaryOptions,
                slotCount = slotCount,
                trailingIcon = trailingIcon,
                selectedSlotIndex = selectedSlotIndex,
                iconTint = selectedIconColor,
                interactive = false,
                isMorePopupOpen = false,
                extraOptions = emptyList(),
                selectedKey = selectedKey,
                onSelectPrimary = {},
                onToggleMorePopup = {},
                onSelectMoreIcon = {},
                onDismissMorePopup = {},
                onBoundsMeasured = { _, _, _ -> },
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .drawWithContent {
                        if (!hasInitialized || size.width <= 0f || size.height <= 0f) {
                            return@drawWithContent
                        }
                        val maxW = if (trackWidthPx > 0) trackWidthPx.toFloat() else size.width
                        val left = min(leadingEdge.value, trailingEdge.value).coerceIn(0f, maxW)
                        val right = max(leadingEdge.value, trailingEdge.value).coerceIn(left, maxW)
                        if (right - left <= 0.5f) return@drawWithContent
                        val radius = size.height * 0.5f
                        indicatorPath.reset()
                        indicatorPath.addRoundRect(
                            RoundRect(
                                left = left,
                                top = 0f,
                                right = right,
                                bottom = size.height,
                                cornerRadius = CornerRadius(radius, radius)
                            )
                        )
                        clipPath(indicatorPath) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )
        }
    }
}

@Composable
private fun LiquidFixedIconTrackRow(
    scope: TagScope,
    primaryOptions: List<TagIconOption>,
    slotCount: Int,
    trailingIcon: ImageVector,
    selectedSlotIndex: Int,
    iconTint: Color,
    interactive: Boolean,
    isMorePopupOpen: Boolean,
    extraOptions: List<TagIconOption>,
    selectedKey: String,
    onSelectPrimary: (String) -> Unit,
    onToggleMorePopup: () -> Unit,
    onSelectMoreIcon: (String) -> Unit,
    onDismissMorePopup: () -> Unit,
    onBoundsMeasured: (index: Int, left: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val moreIconsDesc = stringResource(R.string.cd_more_tag_icons)
    val scopeKey = scope.name.lowercase()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        primaryOptions.forEachIndexed { index, option ->
            val isSelected = index == selectedSlotIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .then(
                        if (interactive) {
                            Modifier
                                .onGloballyPositioned { coords ->
                                    val left = coords.positionInParent().x
                                    val right = left + coords.size.width.toFloat()
                                    onBoundsMeasured(index, left, right)
                                }
                                .semantics { selected = isSelected }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.Tab,
                                    sinkScale = 1f,
                                    sinkTranslationY = 0.dp,
                                    maxDeepenAlpha = 0.08f,
                                    onClick = { onSelectPrimary(option.key) }
                                )
                                .testTag("settings_tag_icon_${scopeKey}_${option.key}")
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = option.iconFor(scope),
                    contentDescription = if (interactive) option.key else null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val trailingIndex = slotCount - 1
        val isTrailingSelected = selectedSlotIndex == trailingIndex
        Box(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .then(
                    if (interactive) {
                        Modifier
                            .onGloballyPositioned { coords ->
                                val left = coords.positionInParent().x
                                val right = left + coords.size.width.toFloat()
                                onBoundsMeasured(trailingIndex, left, right)
                            }
                            .semantics { selected = isTrailingSelected }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Button,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                onClick = onToggleMorePopup
                            )
                            .testTag("settings_tag_more_icons_button_$scopeKey")
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = if (interactive) moreIconsDesc else null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )

            if (interactive && isMorePopupOpen && extraOptions.isNotEmpty()) {
                MoreTagIconsPopup(
                    scope = scope,
                    extraOptions = extraOptions,
                    selectedKey = selectedKey,
                    onSelectKey = onSelectMoreIcon,
                    onDismiss = onDismissMorePopup
                )
            }
        }
    }
}

@Composable
private fun MoreTagIconsPopup(
    scope: TagScope,
    extraOptions: List<TagIconOption>,
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }
    val scopeKey = scope.name.lowercase()

    val positionProvider = remember(gapPx, edgeMarginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val x = (anchorBounds.right - popupContentSize.width).coerceIn(edgeMarginPx, maxX)
                val aboveY = anchorBounds.top - gapPx - popupContentSize.height
                val belowY = anchorBounds.bottom + gapPx
                val maxY = (windowSize.height - popupContentSize.height - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val y = if (aboveY >= edgeMarginPx) aboveY else belowY.coerceIn(edgeMarginPx, maxY)
                return IntOffset(x = x, y = y)
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainerHigh,
            shadowElevation = 10.dp,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier.testTag("settings_tag_more_icons_popup_$scopeKey")
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                extraOptions.chunked(4).forEach { rowOptions ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowOptions.forEach { option ->
                            val isSelected = option.key == selectedKey
                            Surface(
                                modifier = Modifier
                                    .size(width = 38.dp, height = 34.dp)
                                    .semantics { selected = isSelected }
                                    .slideOutCancelClickable(
                                        shape = RoundedCornerShape(10.dp),
                                        role = Role.RadioButton,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectKey(option.key)
                                        }
                                    )
                                    .testTag("settings_tag_more_icon_${scopeKey}_${option.key}"),
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) {
                                    colorScheme.primaryContainer
                                } else {
                                    colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) {
                                        colorScheme.primary.copy(alpha = 0.72f)
                                    } else {
                                        colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    }
                                )
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = option.iconFor(scope),
                                        contentDescription = option.key,
                                        tint = if (isSelected) {
                                            colorScheme.onPrimaryContainer
                                        } else {
                                            colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


