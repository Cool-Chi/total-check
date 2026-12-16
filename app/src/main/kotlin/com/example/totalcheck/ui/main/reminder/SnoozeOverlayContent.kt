package com.example.totalcheck.ui.main.reminder

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.rememberTactileHaptics
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TARGET_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun SnoozeOverlayContent(
    title: String,
    initialNowEpochMillis: Long,
    onCommitSnooze: suspend (delayMinutes: Int) -> Boolean,
    onFinished: () -> Unit,
) {
    val tactileHaptics = rememberTactileHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 入場／退場動畫狀態（全程於 drawBehind / graphicsLayer 讀取，避免重組）
    val scrimAlpha = remember { Animatable(0f) }
    val cardProgress = remember { Animatable(0f) }
    val cardSlideOffsetPx = with(density) { 24.dp.toPx() }

    // 刻度滑桿動畫狀態（0f..7f 連續位置、拇指縮放與取消淡化）
    val sliderPosAnim = remember { Animatable(DEFAULT_STOP_INDEX.toFloat()) }
    val thumbScaleAnim = remember { Animatable(1f) }
    val cancelBlendAnim = remember { Animatable(0f) }

    var activeStopIndex by remember { mutableIntStateOf(DEFAULT_STOP_INDEX) }
    var isCancelArmed by remember { mutableStateOf(false) }
    var isConfirmed by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var nowEpochMillis by remember { mutableLongStateOf(initialNowEpochMillis) }

    // 入場動效（遮罩 180ms 淡入，卡片自底部 +24.dp 彈性上浮）
    LaunchedEffect(Unit) {
        launch {
            scrimAlpha.animateTo(
                targetValue = 0.48f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
            )
        }
        launch {
            cardProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = 380f
                )
            )
        }
    }

    // 定期刷新目標時間基準，確保跨分鐘邊界時「→ HH:mm」始終準確
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowEpochMillis = System.currentTimeMillis()
        }
    }

    fun dismissWithoutCancellingNotification() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            launch {
                scrimAlpha.animateTo(0f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
            }
            cardProgress.animateTo(0f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
            onFinished()
        }
    }

    fun commitStop(targetIndex: Int, initialVelocityStopsPerSec: Float = 0f) {
        if (isClosing) return
        isClosing = true
        val clampedIndex = targetIndex.coerceIn(0, SNOOZE_STOPS.lastIndex)
        activeStopIndex = clampedIndex
        isCancelArmed = false

        scope.launch {
            launch { thumbScaleAnim.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f)) }
            launch { cancelBlendAnim.animateTo(0f, tween(120)) }
            sliderPosAnim.animateTo(
                targetValue = clampedIndex.toFloat(),
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 360f
                ),
                initialVelocity = initialVelocityStopsPerSec.coerceIn(-12f, 12f)
            )

            // 吸附定格回饋：確認觸覺 + 清脆確認音效，停留 160ms 讓使用者清楚確認目標時間
            isConfirmed = true
            tactileHaptics.performClickFeedback(TactileClickFeedback.ToggleConfirm)

            val delayMinutes = SNOOZE_STOPS[clampedIndex]
            val commitJob = launch {
                onCommitSnooze(delayMinutes)
            }
            delay(160L)
            commitJob.join()

            launch {
                scrimAlpha.animateTo(0f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
            }
            cardProgress.animateTo(0f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
            onFinished()
        }
    }

    BackHandler(enabled = !isClosing) {
        dismissWithoutCancellingNotification()
    }

    val scrimDismissCd = stringResource(R.string.cd_snooze_overlay_scrim)
    val resolvedTitle = title.ifBlank { stringResource(R.string.snooze_overlay_default_title) }
    val activeMinutes = SNOOZE_STOPS[activeStopIndex]
    val targetTimeText = remember(activeMinutes, nowEpochMillis) {
        val targetMillis = nowEpochMillis + activeMinutes * 60_000L
        Instant.ofEpochMilli(targetMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(TARGET_TIME_FORMATTER)
    }

    val colorScheme = MaterialTheme.colorScheme
    val thumbRadiusPx = with(density) { 14.dp.toPx() }

    val sliderCd = stringResource(R.string.cd_snooze_slider)
    val minutesLabel = stringResource(R.string.snooze_overlay_minutes_format, activeMinutes)
    val targetTimeLabel = stringResource(R.string.snooze_overlay_target_time_format, targetTimeText)
    val a11yActionLabels = SNOOZE_STOPS.map { minutes ->
        stringResource(R.string.a11y_snooze_confirm_minutes, minutes)
    }
    val a11yActions = remember(a11yActionLabels) {
        a11yActionLabels.mapIndexed { idx, actionLabel ->
            CustomAccessibilityAction(label = actionLabel) {
                commitStop(idx)
                true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("snooze_overlay_scrim")
            .drawBehind {
                val alpha = scrimAlpha.value.coerceIn(0f, 1f)
                if (alpha > 0f) {
                    drawRect(color = Color.Black.copy(alpha = alpha))
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = scrimDismissCd
            ) {
                dismissWithoutCancellingNotification()
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .testTag("snooze_overlay_card")
                .graphicsLayer {
                    val progress = cardProgress.value
                    translationY = (1f - progress) * cardSlideOffsetPx
                    alpha = progress.coerceIn(0f, 1f)
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { /* 攔截卡片內部點擊，避免穿透至遮罩關閉 */ }
                ),
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
            shadowElevation = 14.dp,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                // ─── 頂部即時讀數列：左側目標標題，右側等寬數字「+XX 分鐘 → HH:mm」或取消提示 ───
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(
                                    color = if (isCancelArmed) {
                                        colorScheme.surfaceContainerHighest
                                    } else {
                                        colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    },
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConfirmed) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.Snooze
                                },
                                contentDescription = null,
                                tint = if (isCancelArmed) {
                                    colorScheme.onSurfaceVariant
                                } else {
                                    colorScheme.primary
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = resolvedTitle,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    AnimatedContent(
                        targetState = isCancelArmed,
                        transitionSpec = {
                            fadeIn(tween(110)) togetherWith fadeOut(tween(90))
                        },
                        label = "snooze_readout_mode"
                    ) { cancelMode ->
                        if (cancelMode) {
                            Text(
                                text = stringResource(R.string.snooze_overlay_release_to_cancel),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = colorScheme.error,
                                maxLines = 1
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = minutesLabel,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.primary,
                                    maxLines = 1
                                )
                                Text(
                                    text = targetTimeLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                SnoozeSliderTrack(
                    sliderPosAnim = sliderPosAnim,
                    thumbScaleAnim = thumbScaleAnim,
                    cancelBlendAnim = cancelBlendAnim,
                    thumbRadiusPx = thumbRadiusPx,
                    isClosingProvider = { isClosing },
                    activeStopIndexProvider = { activeStopIndex },
                    isCancelArmedProvider = { isCancelArmed },
                    onActiveStopIndexChange = { activeStopIndex = it },
                    onCancelArmedChange = { isCancelArmed = it },
                    onCommitStop = { projected, stopsPerSec ->
                        commitStop(
                            targetIndex = projected,
                            initialVelocityStopsPerSec = stopsPerSec
                        )
                    },
                    sliderCd = sliderCd,
                    stateDesc = "$minutesLabel $targetTimeLabel",
                    a11yActions = a11yActions,
                )

                Spacer(modifier = Modifier.height(4.dp))

                // ─── 軌道下方精準對齊刻度標記（僅於 0, 2, 4, 7 顯示精簡標籤，其餘顯示極簡點） ───
                SnoozeScaleLabelsRow(
                    activeStopIndex = activeStopIndex,
                    isCancelArmed = isCancelArmed,
                    horizontalInsetPx = thumbRadiusPx,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // ─── 底部輕量提示文案 ───
                Text(
                    text = if (isConfirmed) {
                        stringResource(R.string.snooze_overlay_confirmed_hint)
                    } else {
                        stringResource(R.string.snooze_overlay_drag_hint)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isConfirmed) {
                        colorScheme.primary
                    } else {
                        colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}
