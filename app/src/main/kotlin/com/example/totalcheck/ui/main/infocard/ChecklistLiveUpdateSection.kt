package com.example.totalcheck.ui.main.infocard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.LiveIconSpec
import com.example.totalcheck.data.preferences.ActiveLiveSessionRecord
import com.example.totalcheck.ui.main.modal.AppIconPickerMode
import com.example.totalcheck.ui.main.modal.AppIconPickerRow
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.slideOutCancelClickable
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * UI-22d 設定面板即時通知區 (第 5 張獨立卡片):
 * 嚴格對齊標籤設定卡 (TagScopeSettingsCard) 外框與雙列骨架, 零容器套容器,
 * 並遵守 ADR-008 (標題列簡潔無右上副標):
 * - 上列左側: 待機態為三段式液態時長選取器 (1 時 | 4 時 | 常駐), 進行態平滑切換為即時狀態 (HH:MM:SS 或 常駐進行中)
 * - 上列右側: 待機態為「啟動」, 進行態為「結束」
 * - 下列: 共用 6 格非滑動液態圖示軌 (預設鈴鐺 + 清單常用 4 圖示 + 4x5 分組浮窗)
 */
@Composable
internal fun ChecklistLiveUpdateSettingsCard(
    checklistId: Long,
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
        color = colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.info_settings_card_live_update_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            ChecklistLiveUpdateSection(
                checklistId = checklistId,
                activeLiveSession = activeLiveSession,
                actions = actions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun ChecklistLiveUpdateSection(
    checklistId: Long,
    activeLiveSession: ActiveLiveSessionRecord?,
    actions: ChecklistLiveSessionActions,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val isReducedMotion = LocalReducedMotion.current

    var selectedDurationOrdinal by rememberSaveable(checklistId) {
        mutableIntStateOf(ChecklistLiveDurationOption.ONE_HOUR.ordinal)
    }
    val selectedDuration = ChecklistLiveDurationOption.entries
        .getOrElse(selectedDurationOrdinal) { ChecklistLiveDurationOption.ONE_HOUR }

    var isTimedLocallyExpired by remember(
        activeLiveSession?.checklistId,
        activeLiveSession?.endAtMillis,
        activeLiveSession?.dismissed,
        activeLiveSession?.isAlwaysOn,
    ) {
        val expired = activeLiveSession != null &&
            !activeLiveSession.dismissed &&
            !activeLiveSession.isAlwaysOn &&
            System.currentTimeMillis() >= activeLiveSession.endAtMillis
        mutableStateOf(expired)
    }

    var pendingPermissionAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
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
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingPermissionAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    val hasVisibleSession = activeLiveSession != null && !activeLiveSession.dismissed
    val isAlwaysOnActive = actions.isAlwaysOnEnabled || (hasVisibleSession && activeLiveSession?.isAlwaysOn == true)
    val isTimedActive = hasVisibleSession && activeLiveSession?.isAlwaysOn == false && !isTimedLocallyExpired
    val isLiveActive = isAlwaysOnActive || isTimedActive

    val currentIconSpec = remember(actions.liveIconEmoji) {
        LiveIconSpec.decode(actions.liveIconEmoji)
    }

    val rowHeight = 32.dp
    val controlCorner = 12.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_live_update_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 上列: 左側時長選取器 / 進行中狀態膠囊 + 右側啟動 / 結束鈕 (嚴格對齊標籤設定卡輸入列高度與間距)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AnimatedContent(
                targetState = isLiveActive,
                transitionSpec = {
                    val durationMs = if (isReducedMotion) 1 else 160
                    fadeIn(tween(durationMs)) togetherWith fadeOut(tween(durationMs))
                },
                label = "ui22d_live_status_or_duration",
                modifier = Modifier.weight(1f),
            ) { active ->
                if (active) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .testTag("settings_live_update_active_status"),
                        shape = RoundedCornerShape(controlCorner),
                        color = colorScheme.primaryContainer.copy(alpha = 0.48f),
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.36f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(color = colorScheme.primary, shape = CircleShape),
                            )
                            if (isTimedActive && activeLiveSession != null) {
                                LiveSessionCountdownText(
                                    endAtMillis = activeLiveSession.endAtMillis,
                                    onExpired = { isTimedLocallyExpired = true },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.live_update_status_always_on_active),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                    ChecklistLiveDurationLiquidSelector(
                        selectedOption = selectedDuration,
                        onSelectOption = { option -> selectedDurationOrdinal = option.ordinal },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .testTag("settings_live_duration_selector"),
                    )
                }
            }

            if (isLiveActive) {
                TactileButton(
                    onClick = {
                        if (isAlwaysOnActive) {
                            actions.onToggleAlwaysOn(false)
                        } else {
                            actions.onStopLiveSession()
                        }
                    },
                    clickHaptic = TactileClickFeedback.DestructiveConfirm,
                    shape = RoundedCornerShape(controlCorner),
                    containerColor = colorScheme.errorContainer.copy(alpha = 0.84f),
                    contentColor = colorScheme.onErrorContainer,
                    border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(rowHeight)
                        .testTag("settings_stop_live_session_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = stringResource(R.string.live_update_btn_stop),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            } else {
                TactileButton(
                    onClick = {
                        runWithNotificationPermission {
                            val minutes = selectedDuration.durationMinutes
                            if (minutes != null) {
                                actions.onStartManualLiveSession(minutes)
                            } else {
                                actions.onToggleAlwaysOn(true)
                            }
                        }
                    },
                    clickHaptic = TactileClickFeedback.ToggleConfirm,
                    shape = RoundedCornerShape(controlCorner),
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(rowHeight)
                        .testTag("settings_start_live_session_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = stringResource(R.string.live_update_btn_start),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }

        // 下列: 固定 6 格非滑動液態圖示選擇列 (Slot 0 鈴鐺 + 清單常用 4 圖示 + 4x5 分組浮窗)
        AppIconPickerRow(
            mode = AppIconPickerMode.WITH_DEFAULT_BELL,
            frequentKeys = AppIconCatalog.CHECKLIST_LIVE_FREQUENT_KEYS,
            outlined = false,
            selectedSpec = currentIconSpec,
            onSelectDefaultBell = { actions.onSelectLiveIconEmoji(null) },
            onSelectIconKey = { key ->
                actions.onSelectLiveIconEmoji(LiveIconSpec.LibraryIcon(key).encode())
            },
            testTagPrefix = "settings_live_icon",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_live_emoji_row"),
        )
    }
}

/**
 * 獨立每秒倒數計時子元件:
 * 將每秒狀態更新完全隔離於此葉節點, 避免牽動整張資訊卡或清單頁面重組,
 * 搭配等寬數字 (tnum) 確保 HH:MM:SS 零水平抖動.
 */
@Composable
private fun LiveSessionCountdownText(
    endAtMillis: Long,
    onExpired: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    var remainingMillis by remember(endAtMillis) {
        mutableLongStateOf((endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L))
    }

    LaunchedEffect(endAtMillis) {
        while (true) {
            val left = (endAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            remainingMillis = left
            if (left <= 0L) {
                onExpired()
                break
            }
            val nextTickDelay = (left % 1_000L).let { mod ->
                if (mod == 0L) 1_000L else mod + 16L
            }
            delay(nextTickDelay)
        }
    }

    Text(
        text = formatLiveCountdownHms(remainingMillis),
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
        ),
        color = colorScheme.onPrimaryContainer,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = modifier.testTag("settings_live_countdown_text"),
    )
}

/**
 * 三段式液態時長選取器 (1 時 | 4 時 | 常駐):
 * 沿用雙彈簧錯速液態滑塊與 clipPath 反色文字層, 零硬編碼色票且遵守 LocalReducedMotion.
 */
@Composable
private fun ChecklistLiveDurationLiquidSelector(
    selectedOption: ChecklistLiveDurationOption,
    onSelectOption: (ChecklistLiveDurationOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalReducedMotion.current
    val options = ChecklistLiveDurationOption.entries
    val selectedIndex = selectedOption.ordinal

    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val leadingEdge = remember { Animatable(0f) }
    val trailingEdge = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var lastSelectedIndex by remember { mutableIntStateOf(selectedIndex) }

    val targetBounds = itemBounds[selectedIndex]

    LaunchedEffect(selectedIndex, targetBounds, isReducedMotion) {
        val (targetLeft, targetRight) = targetBounds ?: return@LaunchedEffect

        if (!hasInitialized || isReducedMotion || selectedIndex == lastSelectedIndex) {
            leadingEdge.snapTo(targetLeft)
            trailingEdge.snapTo(targetRight)
            hasInitialized = true
            lastSelectedIndex = selectedIndex
            return@LaunchedEffect
        }

        val currentCenter = (leadingEdge.value + trailingEdge.value) * 0.5f
        val targetCenter = (targetLeft + targetRight) * 0.5f
        val movingRight = targetCenter >= currentCenter
        lastSelectedIndex = selectedIndex

        val fastSpring = spring<Float>(
            dampingRatio = 0.82f,
            stiffness = 550f,
            visibilityThreshold = 0.5f,
        )
        val slowSpring = spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 380f,
            visibilityThreshold = 0.5f,
        )

        coroutineScope {
            launch {
                leadingEdge.animateTo(
                    targetValue = targetLeft,
                    animationSpec = if (movingRight) slowSpring else fastSpring,
                )
            }
            launch {
                trailingEdge.animateTo(
                    targetValue = targetRight,
                    animationSpec = if (movingRight) fastSpring else slowSpring,
                )
            }
        }
    }

    val trackColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.36f)
    val indicatorColor = colorScheme.primaryContainer
    val selectedTextColor = colorScheme.onPrimaryContainer
    val unselectedTextColor = colorScheme.onSurfaceVariant
    val indicatorPath = remember { Path() }

    Box(
        modifier = modifier
            .selectableGroup()
            .clip(RoundedCornerShape(12.dp))
            .background(trackColor)
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                    val cornerPx = 10.dp.toPx().coerceAtMost(size.height * 0.5f)
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset(left, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                },
        ) {
            DurationSegmentRow(
                options = options,
                selectedIndex = selectedIndex,
                textColor = unselectedTextColor,
                interactive = true,
                onSelectOption = onSelectOption,
                onBoundsMeasured = { index, left, right ->
                    val next = left to right
                    if (itemBounds[index] != next) {
                        itemBounds[index] = next
                    }
                },
            )

            DurationSegmentRow(
                options = options,
                selectedIndex = selectedIndex,
                textColor = selectedTextColor,
                interactive = false,
                onSelectOption = {},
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
                        val cornerPx = 10.dp.toPx().coerceAtMost(size.height * 0.5f)
                        indicatorPath.reset()
                        indicatorPath.addRoundRect(
                            RoundRect(
                                left = left,
                                top = 0f,
                                right = right,
                                bottom = size.height,
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                            ),
                        )
                        clipPath(indicatorPath) {
                            this@drawWithContent.drawContent()
                        }
                    },
            )
        }
    }
}

@Composable
private fun DurationSegmentRow(
    options: List<ChecklistLiveDurationOption>,
    selectedIndex: Int,
    textColor: Color,
    interactive: Boolean,
    onSelectOption: (ChecklistLiveDurationOption) -> Unit,
    onBoundsMeasured: (index: Int, left: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = index == selectedIndex
            val labelRes = when (option) {
                ChecklistLiveDurationOption.ONE_HOUR -> R.string.live_update_duration_1h
                ChecklistLiveDurationOption.FOUR_HOURS -> R.string.live_update_duration_4h
                ChecklistLiveDurationOption.ALWAYS_ON -> R.string.live_update_duration_always
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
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
                                    shape = RoundedCornerShape(10.dp),
                                    role = Role.Tab,
                                    sinkScale = 1f,
                                    sinkTranslationY = 0.dp,
                                    maxDeepenAlpha = 0.08f,
                                    clickHaptic = if (isSelected) {
                                        TactileClickFeedback.None
                                    } else {
                                        TactileClickFeedback.LightClick
                                    },
                                    onClick = { onSelectOption(option) },
                                )
                                .testTag("settings_live_duration_${option.name.lowercase()}")
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}
