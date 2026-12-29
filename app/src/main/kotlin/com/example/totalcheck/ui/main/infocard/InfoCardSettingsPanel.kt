package com.example.totalcheck.ui.main.infocard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.totalcheck.R
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.model.TagCatalog
import com.example.totalcheck.data.model.TagDefinition
import com.example.totalcheck.data.model.TagScope
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.data.preferences.ChecklistDisplayConfig
import com.example.totalcheck.ui.main.ImmutableList
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.smoothstep
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private const val INFINITE_PAGER_COUNT = 32_000
private const val INFINITE_PAGER_BASE = 16_000 // 可被 5 整除，居中確保雙向皆能無限循環

@Immutable
private data class CenterFocusMetrics(
    val signedNorm: Float,
    val absDistance: Float,
    val easedDistance: Float,
    val focusWeight: Float
)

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
 * - 頂部精簡控制列（無文字標題）：5 顆動態液態圖示⇄圓點指示器置中、右上角關閉按鈕 (✕) 靠右，將最大空間留給卡片區。
 * - 下方採中心聚焦縮放（Center-focus Scaling）無限循環 HorizontalPager：依卡片中心與容器可見中心距離計算縮放與透明過渡。
 * - 展開時中間主卡先自容器內縮放浮現，接著後方兩側鄰卡由主卡後方橫向滑出微露；關閉時嚴格反向退出容器。
 */
@Composable
internal fun InfoCardSettingsPanelContent(
    checklistId: Long,
    initialCardIndex: Int,
    onActiveCardIndexChanged: (Int) -> Unit,
    checklistTagPool: ImmutableList<TagDefinition>,
    onCreateTagInPool: (name: String, iconKey: String, scope: TagScope) -> Unit,
    onUpdateTagInPool: (originalTag: TagDefinition, newName: String, newIconKey: String) -> Unit = { _, _, _ -> },
    onDeleteTagFromPool: (TagDefinition) -> Unit,
    totalItemCount: Int,
    archivedCount: Int,
    archivedItems: ImmutableList<CheckItemEntity>,
    onUnarchiveItem: (CheckItemEntity) -> Unit,
    onDeleteArchivedItemForever: (CheckItemEntity) -> Unit,
    onImportFromClipboard: () -> Unit,
    onExportTextToClipboard: () -> Unit,
    onExportJsonToClipboard: () -> Unit,
    onExportJsonToFile: () -> Unit,
    displayConfig: ChecklistDisplayConfig,
    onUpdateDisplayConfig: (ChecklistDisplayConfig) -> Unit,
    onResetDisplayConfig: () -> Unit,
    onSettingsTextInputFocusChanged: (Boolean) -> Unit = {},
    activeLiveSession: ActiveLiveSessionRecord? = null,
    liveSessionActions: ChecklistLiveSessionActions = ChecklistLiveSessionActions(),
    headerRevealProvider: () -> Float,
    activeCardRevealProvider: () -> Float,
    neighborCardsRevealProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val tactileHaptics = rememberTactileHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isReducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()

    val enterShiftPx = with(density) { 10.dp.toPx() }
    val headerShiftPx = with(density) { 6.dp.toPx() }
    val neighborSlideXPx = with(density) { 40.dp.toPx() }
    val sideDropPx = with(density) { 4.dp.toPx() }

    val startVirtualPage = remember(initialCardIndex) {
        INFINITE_PAGER_BASE + clampSettingsCardIndex(initialCardIndex)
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
    var suppressNextSettleHaptic by remember { mutableStateOf(false) }
    LaunchedEffect(settledLogicalIndex) {
        onActiveCardIndexChanged(settledLogicalIndex)
        if (hasTrackedInitialPage) {
            keyboardController?.hide()
            focusManager.clearFocus()
            if (suppressNextSettleHaptic) {
                suppressNextSettleHaptic = false
            } else {
                tactileHaptics.performTabSwitch(fromListSwipe = true)
            }
        } else {
            hasTrackedInitialPage = true
        }
    }

    // 保存清單標籤卡片的輸入草稿、編輯目標與圖示選擇，左右循環切換時不遺失草稿
    var checklistNewTagName by remember(checklistId) { mutableStateOf("") }
    var checklistSelectedIconKey by remember(checklistId) { mutableStateOf(TagCatalog.DEFAULT_ICON_KEY) }
    var editingChecklistTag by remember(checklistId) { mutableStateOf<TagDefinition?>(null) }

    LaunchedEffect(checklistTagPool, editingChecklistTag) {
        val currentEdit = editingChecklistTag
        if (currentEdit != null && checklistTagPool.items.none { it.name == currentEdit.name }) {
            editingChecklistTag = null
            checklistNewTagName = ""
            checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
        }
    }
    LaunchedEffect(settledLogicalIndex) {
        if (settledLogicalIndex != 0 && editingChecklistTag != null) {
            editingChecklistTag = null
            checklistNewTagName = ""
            checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
        }
    }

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
                        suppressNextSettleHaptic = true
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
                        tags = checklistTagPool.items,
                        newTagName = checklistNewTagName,
                        onNewTagNameChange = { checklistNewTagName = it },
                        selectedIconKey = checklistSelectedIconKey,
                        onSelectIconKey = { checklistSelectedIconKey = it },
                        editingTag = editingChecklistTag,
                        onSelectTagToEdit = { tagDef ->
                            if (editingChecklistTag?.name == tagDef.name && editingChecklistTag?.scope == tagDef.scope) {
                                editingChecklistTag = null
                                checklistNewTagName = ""
                                checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            } else {
                                editingChecklistTag = tagDef
                                checklistNewTagName = tagDef.name
                                checklistSelectedIconKey = tagDef.iconKey
                            }
                        },
                        onCancelEditTag = {
                            editingChecklistTag = null
                            checklistNewTagName = ""
                            checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        },
                        onUpdateTag = { original, cleanName, iconKey ->
                            onUpdateTagInPool(original, cleanName, iconKey)
                            editingChecklistTag = null
                            checklistNewTagName = ""
                            checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            tactileHaptics.performUiToggle()
                        },
                        onCreateTag = { cleanName, iconKey ->
                            onCreateTagInPool(cleanName, iconKey, TagScope.CHECKLIST)
                            checklistNewTagName = ""
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            tactileHaptics.performUiToggle()
                        },
                        onDeleteTag = { tagDef ->
                            if (editingChecklistTag?.name == tagDef.name && editingChecklistTag?.scope == tagDef.scope) {
                                editingChecklistTag = null
                                checklistNewTagName = ""
                                checklistSelectedIconKey = TagCatalog.DEFAULT_ICON_KEY
                            }
                            onDeleteTagFromPool(tagDef)
                        },
                        onTextInputFocusChanged = onSettingsTextInputFocusChanged,
                        cardTestTag = "settings_card_checklist_tags"
                    )

                    1 -> ArchivedItemsSettingsCard(
                        archivedCount = archivedCount,
                        archivedItems = archivedItems.items,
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

                    3 -> ChecklistGeneralSettingsCard(
                        checklistId = checklistId,
                        displayConfig = displayConfig,
                        onUpdateDisplayConfig = onUpdateDisplayConfig,
                        onResetDisplayConfig = onResetDisplayConfig,
                        onTextInputFocusChanged = onSettingsTextInputFocusChanged,
                        cardTestTag = "settings_card_general"
                    )

                    else -> ChecklistLiveUpdateSettingsCard(
                        checklistId = checklistId,
                        activeLiveSession = activeLiveSession,
                        actions = liveSessionActions,
                        cardTestTag = "settings_card_live_update"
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
                                    suppressNextSettleHaptic = true
                                    tactileHaptics.performTabSwitch()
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
