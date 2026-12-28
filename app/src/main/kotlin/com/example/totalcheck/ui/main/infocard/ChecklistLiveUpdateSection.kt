package com.example.totalcheck.ui.main.infocard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.EmojiIconRenderer
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * UI-22d 設定面板即時通知區 (第 5 張獨立卡片):
 * 外框與標題列對齊既有 4 張設定卡並遵守 ADR-008 (標題右上角無副標小字),
 * 緊湊配置 3 項核心互動: 2 小時啟用 / 結束按鈕, 24hr 常駐開關, 以及行內 6 格液態 Emoji 圖示選取列 + 更多氣泡浮窗.
 */
@Composable
internal fun ChecklistLiveUpdateSettingsCard(
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    cardTestTag: String,
) {
    val colorScheme = MaterialTheme.colorScheme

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
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(R.string.info_settings_card_live_update_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                ChecklistLiveUpdateSection(
                    activeLiveSession = activeLiveSession,
                    actions = actions,
                )
            }
        }
    }
}

/**
 * UI-22d 即時動態操作區:
 * 1. 狀態列 + 啟用 (預設 2 小時 = 120 分鐘) / 結束按鈕 (若 24hr 常駐進行中清楚標示狀態, 結束同步關閉常駐);
 * 2. 24hr 常駐開關 (Android 13+ 開啟前請求 POST_NOTIFICATIONS 權限);
 * 3. 行內固定 6 格液態圖示選擇列 (預設鈴鐺 + 4 常用 Emoji + 更多氣泡浮窗 12 預設 Emoji, 無嵌套彈窗與鍵盤).
 */
@Composable
internal fun ChecklistLiveUpdateSection(
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val tactileHaptics = rememberTactileHaptics()

    var nowMillis by remember(activeLiveSession?.endAtMillis, activeLiveSession?.isAlwaysOn) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(
        activeLiveSession?.checklistId,
        activeLiveSession?.endAtMillis,
        activeLiveSession?.dismissed,
        activeLiveSession?.isAlwaysOn,
    ) {
        val session = activeLiveSession ?: return@LaunchedEffect
        if (session.dismissed || session.isAlwaysOn) return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            nowMillis = current
            val remaining = session.endAtMillis - current
            if (remaining <= 0L) break
            val delayMs = (remaining % 60_000L).let { mod ->
                if (mod in 1L..15_000L) mod + 50L else 15_000L
            }
            delay(delayMs)
        }
    }

    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPermissionAction
        pendingPermissionAction = null
        if (granted) {
            action?.invoke()
        } else {
            actions.onNotificationPermissionDenied()
        }
    }

    val runWithNotificationPermission: (() -> Unit) -> Unit = { action ->
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPermissionAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    val isSessionActive = isLiveSessionCurrentlyActive(
        session = activeLiveSession,
        nowMillis = nowMillis,
    )
    val isHighlighted = isSessionActive || actions.isAlwaysOnEnabled

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_live_update_section"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // 控制項 1: 進行狀態 + 2 小時啟用 / 結束按鈕
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = if (isHighlighted) {
                colorScheme.primaryContainer.copy(alpha = 0.42f)
            } else {
                colorScheme.surfaceContainerHigh
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (isHighlighted) {
                    colorScheme.primary.copy(alpha = 0.35f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.45f)
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                color = if (isHighlighted) colorScheme.primary else colorScheme.outline,
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = stringResource(R.string.settings_live_update_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    when {
                        isSessionActive && activeLiveSession != null && activeLiveSession.isAlwaysOn -> {
                            Text(
                                text = stringResource(R.string.settings_live_update_always_on_active_status),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("settings_live_update_active_status")
                            )
                        }

                        isSessionActive && activeLiveSession != null -> {
                            val endTimeLabel = formatLiveSessionEndTime(activeLiveSession.endAtMillis)
                            val remainingMinutes = computeRemainingLiveSessionMinutes(
                                endAtMillis = activeLiveSession.endAtMillis,
                                nowMillis = nowMillis,
                            )
                            Text(
                                text = stringResource(
                                    R.string.settings_live_update_active_status,
                                    endTimeLabel,
                                    remainingMinutes
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("settings_live_update_active_status")
                            )
                        }

                        actions.isAlwaysOnEnabled -> {
                            Text(
                                text = stringResource(R.string.settings_live_update_always_on_armed_status),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("settings_live_update_active_status")
                            )
                        }
                    }
                }

                if (isSessionActive) {
                    TactileButton(
                        onClick = actions.onStopLiveSession,
                        clickHaptic = TactileClickFeedback.DestructiveConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .testTag("settings_stop_live_session_button"),
                        shape = RoundedCornerShape(50),
                        containerColor = colorScheme.errorContainer.copy(alpha = 0.78f),
                        contentColor = colorScheme.onErrorContainer,
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(R.string.action_stop_live_session),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    TactileButton(
                        onClick = { runWithNotificationPermission(actions.onStartManualLiveSession) },
                        clickHaptic = TactileClickFeedback.ToggleConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .testTag("settings_start_live_session_button"),
                        shape = RoundedCornerShape(50),
                        containerColor = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_start_live_session_2h),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 控制項 2 & 3: 24hr 常駐開關 + 行內 6 格液態 Emoji 圖示選取列
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 1.dp,
                color = colorScheme.outlineVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AllInclusive,
                        contentDescription = null,
                        tint = if (actions.isAlwaysOnEnabled) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_live_update_always_on_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier.height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Switch(
                            checked = actions.isAlwaysOnEnabled,
                            onCheckedChange = { enabled ->
                                tactileHaptics.performUiToggle()
                                if (enabled) {
                                    runWithNotificationPermission { actions.onToggleAlwaysOn(true) }
                                } else {
                                    actions.onToggleAlwaysOn(false)
                                }
                            },
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = 0.80f
                                    scaleY = 0.80f
                                }
                                .testTag("settings_live_always_on_switch")
                        )
                    }
                }

                HorizontalDivider(
                    color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                    modifier = Modifier.padding(horizontal = 10.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_live_update_icon_label),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ChecklistLiveEmojiLiquidRow(
                        selectedEmoji = actions.liveIconEmoji,
                        onSelectEmoji = actions.onSelectLiveIconEmoji,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_live_emoji_row")
                    )
                }
            }
        }
    }
}

/**
 * 固定 6 格非滑動液態即時動態圖示選擇列 (對齊 UI-21 LiquidFixedTagIconRow 互動與液態物理):
 * - Slot 0: 預設通知鈴鐺 (重設為 null)
 * - Slot 1..4: 4 個清單常用 Emoji
 * - Slot 5: 三圓點「⋯」更多按鈕 (若已選用其餘預設圖示則直接顯示該 Emoji 並套用液態膠囊高亮)
 */
@Composable
private fun ChecklistLiveEmojiLiquidRow(
    selectedEmoji: String?,
    onSelectEmoji: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current

    val primaryEmojis = EmojiIconRenderer.CHECKLIST_PRIMARY_LIVE_EMOJIS
    val extraEmojis = EmojiIconRenderer.CHECKLIST_EXTRA_LIVE_EMOJIS
    val slotState = remember(selectedEmoji) {
        resolveChecklistLiveEmojiSlotState(selectedEmoji)
    }
    val selectedSlotIndex = slotState.selectedSlotIndex

    var isMorePopupOpen by remember { mutableStateOf(false) }
    var isMorePopupMounted by remember { mutableStateOf(false) }
    LaunchedEffect(isMorePopupOpen) {
        if (isMorePopupOpen) {
            isMorePopupMounted = true
        }
    }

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
            ChecklistLiveEmojiTrackRow(
                primaryEmojis = primaryEmojis,
                extraEmojis = extraEmojis,
                selectedSlotIndex = selectedSlotIndex,
                trailingSlotEmoji = slotState.trailingSlotEmoji,
                iconTint = unselectedIconColor,
                interactive = true,
                isMorePopupOpen = isMorePopupOpen,
                isMorePopupMounted = isMorePopupMounted,
                onSelectDefault = {
                    isMorePopupOpen = false
                    onSelectEmoji(null)
                },
                onSelectPrimary = { emoji ->
                    isMorePopupOpen = false
                    onSelectEmoji(emoji)
                },
                onToggleMorePopup = {
                    isMorePopupOpen = !isMorePopupOpen
                },
                onSelectMoreEmoji = { emoji ->
                    onSelectEmoji(emoji)
                    isMorePopupOpen = false
                },
                onDismissMorePopup = { isMorePopupOpen = false },
                onMorePopupExitFinished = {
                    if (!isMorePopupOpen) {
                        isMorePopupMounted = false
                    }
                },
                onBoundsMeasured = { index, left, right ->
                    val next = left to right
                    if (itemBounds[index] != next) {
                        itemBounds[index] = next
                    }
                }
            )

            // 覆蓋於液態膠囊裁切區內之向量圖示高亮反色層 (Emoji 本身為彩色位圖, 僅重繪向量圖示槽位避免雙層疊字)
            ChecklistLiveEmojiTrackRow(
                primaryEmojis = primaryEmojis,
                extraEmojis = emptyList(),
                selectedSlotIndex = selectedSlotIndex,
                trailingSlotEmoji = slotState.trailingSlotEmoji,
                iconTint = selectedIconColor,
                interactive = false,
                isMorePopupOpen = false,
                isMorePopupMounted = false,
                onSelectDefault = {},
                onSelectPrimary = {},
                onToggleMorePopup = {},
                onSelectMoreEmoji = {},
                onDismissMorePopup = {},
                onMorePopupExitFinished = {},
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
private fun ChecklistLiveEmojiTrackRow(
    primaryEmojis: List<String>,
    extraEmojis: List<String>,
    selectedSlotIndex: Int,
    trailingSlotEmoji: String?,
    iconTint: Color,
    interactive: Boolean,
    isMorePopupOpen: Boolean,
    isMorePopupMounted: Boolean,
    onSelectDefault: () -> Unit,
    onSelectPrimary: (String) -> Unit,
    onToggleMorePopup: () -> Unit,
    onSelectMoreEmoji: (String) -> Unit,
    onDismissMorePopup: () -> Unit,
    onMorePopupExitFinished: () -> Unit,
    onBoundsMeasured: (index: Int, left: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val defaultDesc = stringResource(R.string.cd_reminder_live_icon_default)
    val moreDesc = stringResource(R.string.cd_checklist_live_more_emojis)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Slot 0: 預設通知鈴鐺
        val isDefaultSelected = selectedSlotIndex == CHECKLIST_LIVE_EMOJI_DEFAULT_SLOT_INDEX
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
                                onBoundsMeasured(CHECKLIST_LIVE_EMOJI_DEFAULT_SLOT_INDEX, left, right)
                            }
                            .semantics {
                                selected = isDefaultSelected
                                contentDescription = defaultDesc
                            }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Tab,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                clickHaptic = if (isDefaultSelected) {
                                    TactileClickFeedback.None
                                } else {
                                    TactileClickFeedback.LightClick
                                },
                                onClick = onSelectDefault
                            )
                            .testTag("settings_live_emoji_slot_default")
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(15.dp)
            )
        }

        // Slots 1..4: 4 個清單常用 Emoji
        primaryEmojis.forEachIndexed { idx, emoji ->
            val slotIndex = idx + 1
            val isSelected = selectedSlotIndex == slotIndex
            val emojiCd = if (interactive) {
                stringResource(R.string.cd_reminder_live_icon_preset, emoji)
            } else {
                ""
            }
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
                                    onBoundsMeasured(slotIndex, left, right)
                                }
                                .semantics {
                                    selected = isSelected
                                    contentDescription = emojiCd
                                }
                                .slideOutCancelClickable(
                                    shape = RoundedCornerShape(50),
                                    role = Role.Tab,
                                    sinkScale = 1f,
                                    sinkTranslationY = 0.dp,
                                    maxDeepenAlpha = 0.08f,
                                    clickHaptic = if (isSelected) {
                                        TactileClickFeedback.None
                                    } else {
                                        TactileClickFeedback.LightClick
                                    },
                                    onClick = { onSelectPrimary(emoji) }
                                )
                                .testTag("settings_live_emoji_slot_$slotIndex")
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (interactive) {
                    Text(
                        text = emoji,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Slot 5: 更多按鈕 (「⋯」或當前已選之其餘預設 Emoji)
        val isTrailingSelected = selectedSlotIndex == CHECKLIST_LIVE_EMOJI_MORE_SLOT_INDEX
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
                                onBoundsMeasured(CHECKLIST_LIVE_EMOJI_MORE_SLOT_INDEX, left, right)
                            }
                            .semantics {
                                selected = isTrailingSelected
                                contentDescription = moreDesc
                            }
                            .slideOutCancelClickable(
                                shape = RoundedCornerShape(50),
                                role = Role.Button,
                                sinkScale = 1f,
                                sinkTranslationY = 0.dp,
                                maxDeepenAlpha = 0.08f,
                                clickHaptic = TactileClickFeedback.LightClick,
                                onClick = onToggleMorePopup
                            )
                            .testTag("settings_live_emoji_more_button")
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (trailingSlotEmoji != null) {
                if (interactive) {
                    Text(
                        text = trailingSlotEmoji,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (interactive && isMorePopupMounted && extraEmojis.isNotEmpty()) {
                MoreChecklistLiveEmojiPopup(
                    visible = isMorePopupOpen,
                    extraEmojis = extraEmojis,
                    selectedEmoji = trailingSlotEmoji,
                    onSelectEmoji = onSelectMoreEmoji,
                    onDismiss = onDismissMorePopup,
                    onExitFinished = onMorePopupExitFinished,
                )
            }
        }
    }
}

private class MoreEmojiPopupAnchorMetrics {
    var pivotX: Float = 0.88f
    var isPlacedAbove: Boolean = true
}

@Composable
private fun MoreChecklistLiveEmojiPopup(
    visible: Boolean,
    extraEmojis: List<String>,
    selectedEmoji: String?,
    onSelectEmoji: (String) -> Unit,
    onDismiss: () -> Unit,
    onExitFinished: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isReducedMotion = LocalReducedMotion.current
    val currentOnExitFinished by rememberUpdatedState(onExitFinished)
    val emojiRows = remember(extraEmojis) { extraEmojis.chunked(4) }

    val gapPx = with(density) { 8.dp.roundToPx() }
    val edgeMarginPx = with(density) { 12.dp.roundToPx() }
    val overflowPadDp = 12.dp
    val overflowPadPx = with(density) { overflowPadDp.roundToPx() }

    val openProgress = remember { Animatable(0f) }
    val anchorMetrics = remember { MoreEmojiPopupAnchorMetrics() }

    LaunchedEffect(visible, isReducedMotion) {
        if (visible) {
            if (isReducedMotion) {
                openProgress.snapTo(1f)
            } else {
                openProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 560f,
                        visibilityThreshold = 0.002f
                    )
                )
            }
        } else {
            if (isReducedMotion) {
                openProgress.snapTo(0f)
            } else {
                openProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 155,
                        easing = FastOutLinearInEasing
                    )
                )
            }
            currentOnExitFinished()
        }
    }

    val positionProvider = remember(gapPx, edgeMarginPx, overflowPadPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val surfaceW = (popupContentSize.width - overflowPadPx * 2).coerceAtLeast(1)
                val surfaceH = (popupContentSize.height - overflowPadPx * 2).coerceAtLeast(1)
                val maxSurfaceX = (windowSize.width - surfaceW - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val surfaceX = (anchorBounds.right - surfaceW).coerceIn(edgeMarginPx, maxSurfaceX)
                val aboveSurfaceY = anchorBounds.top - gapPx - surfaceH
                val belowSurfaceY = anchorBounds.bottom + gapPx
                val maxSurfaceY = (windowSize.height - surfaceH - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                val placedAbove = aboveSurfaceY >= edgeMarginPx
                val surfaceY = if (placedAbove) {
                    aboveSurfaceY
                } else {
                    belowSurfaceY.coerceIn(edgeMarginPx, maxSurfaceY)
                }

                val anchorCenterX = (anchorBounds.left + anchorBounds.right) * 0.5f
                anchorMetrics.pivotX = ((anchorCenterX - surfaceX.toFloat()) / surfaceW.toFloat())
                    .coerceIn(0.08f, 0.92f)
                anchorMetrics.isPlacedAbove = placedAbove

                return IntOffset(
                    x = surfaceX - overflowPadPx,
                    y = surfaceY - overflowPadPx
                )
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = {
            if (visible) {
                onDismiss()
            }
        },
        properties = PopupProperties(focusable = true)
    ) {
        Box(modifier = Modifier.padding(overflowPadDp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerHigh,
                shadowElevation = 10.dp,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .graphicsLayer {
                        val p = openProgress.value
                        val clampedP = p.coerceIn(0f, 1f)
                        val pivotY = if (anchorMetrics.isPlacedAbove) 1f else 0f
                        transformOrigin = TransformOrigin(anchorMetrics.pivotX, pivotY)
                        if (isReducedMotion) {
                            scaleX = 1f
                            scaleY = 1f
                            translationY = 0f
                            alpha = clampedP
                        } else {
                            val scale = (0.18f + (1f - 0.18f) * p).coerceAtLeast(0.05f)
                            scaleX = scale
                            scaleY = scale
                            val travelPx = gapPx.toFloat() * (1f - clampedP)
                            translationY = if (anchorMetrics.isPlacedAbove) travelPx else -travelPx
                            alpha = (clampedP * 1.65f).coerceIn(0f, 1f)
                        }
                    }
                    .testTag("settings_live_emoji_more_popup")
            ) {
                Column(
                    modifier = Modifier.padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    emojiRows.forEachIndexed { rowIdx, rowEmojis ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowEmojis.forEachIndexed { colIdx, emoji ->
                                val globalIdx = rowIdx * 4 + colIdx
                                val isSelected = emoji == selectedEmoji
                                val cellCd = stringResource(R.string.cd_reminder_live_icon_preset, emoji)
                                Surface(
                                    modifier = Modifier
                                        .size(width = 38.dp, height = 34.dp)
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = cellCd
                                        }
                                        .slideOutCancelClickable(
                                            enabled = visible,
                                            shape = RoundedCornerShape(10.dp),
                                            role = Role.RadioButton,
                                            clickHaptic = if (isSelected) {
                                                TactileClickFeedback.None
                                            } else {
                                                TactileClickFeedback.LightClick
                                            },
                                            onClick = { onSelectEmoji(emoji) }
                                        )
                                        .testTag("settings_live_emoji_more_option_$globalIdx"),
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
                                        Text(
                                            text = emoji,
                                            fontSize = 16.sp,
                                            maxLines = 1,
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
