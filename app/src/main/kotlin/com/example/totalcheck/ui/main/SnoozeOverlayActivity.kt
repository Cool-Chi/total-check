package com.example.totalcheck.ui.main

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.R
import com.example.totalcheck.data.local.AppDatabase
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.preferences.UserPreferencesRepository
import com.example.totalcheck.data.reminder.NotificationHelper
import com.example.totalcheck.data.reminder.ReminderScheduler
import com.example.totalcheck.data.reminder.SnoozeOverlayContract
import com.example.totalcheck.ui.theme.TotalCheckTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TARGET_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private data class SnoozeOverlayPayload(
    val notificationId: Int,
    val reminderId: Long,
    val checklistId: Long,
    val itemId: Long?,
    val onlyIfUnchecked: Boolean,
    val title: String,
) {
    val isValid: Boolean
        get() = checklistId > 0L || reminderId > 0L
}

/**
 * 獨立透明浮層 Activity：由通知欄「調時間 / Snooze…」直接透過 [android.app.PendingIntent.getActivity] 啟動
 * （遵守 Android 12+ Notification Trampoline 規範）。
 *
 * 隔離策略：
 * - `taskAffinity=""`、`excludeFromRecents="true"`、`noHistory="true"`、`launchMode="singleInstance"`
 *   確保絕不拉起 [com.example.totalcheck.MainActivity] 且不殘留於系統多工清單。
 * - 安全閉環：唯有在 [ReminderScheduler.scheduleSnooze] 成功完成排程後，才清除原通知並 `finish()`；
 *   點擊背景遮罩、系統返回鍵或垂直滑出取消時皆保留原通知不取消。
 */
class SnoozeOverlayActivity : ComponentActivity() {

    private var payloadState by mutableStateOf<SnoozeOverlayPayload?>(null)
    private var sessionId by mutableIntStateOf(0)
    private var sessionStartEpochMillis by mutableLongStateOf(System.currentTimeMillis())

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableSystemWindowTransitions()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val initialPayload = parsePayload(intent)
        if (!initialPayload.isValid) {
            finishWithoutTransition()
            return
        }
        payloadState = initialPayload
        sessionStartEpochMillis = System.currentTimeMillis()

        val prefsRepository = UserPreferencesRepository(applicationContext)

        setContent {
            val payload = payloadState ?: return@setContent
            val themeConfig by prefsRepository.themeConfig.collectAsStateWithLifecycle(initialValue = null)
            val appLanguage by prefsRepository.appLanguage.collectAsStateWithLifecycle(
                initialValue = AppLanguageManager.readCachedLanguage(applicationContext)
            )
            val hapticSettings by prefsRepository.hapticSettings.collectAsStateWithLifecycle(
                initialValue = HapticSettings()
            )
            val soundSettings by prefsRepository.soundSettings.collectAsStateWithLifecycle(
                initialValue = SoundSettings()
            )
            val currentTheme: ThemeConfig = themeConfig ?: return@setContent

            val localizedContext = remember(this, appLanguage) {
                AppLanguageManager.createLocalizedActivityContext(this, appLanguage)
            }

            LaunchedEffect(currentTheme.isDarkMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (currentTheme.isDarkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (currentTheme.isDarkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                ProvideTactileSounds(settings = soundSettings) {
                    ProvideTactileHaptics(settings = hapticSettings) {
                        TotalCheckTheme(
                            darkTheme = currentTheme.isDarkMode,
                            dynamicColor = currentTheme.useDynamicColor,
                            customPrimaryArgb = currentTheme.customPrimaryArgb,
                            customTertiaryArgb = currentTheme.customTertiaryArgb,
                        ) {
                            key(sessionId) {
                                SnoozeOverlayContent(
                                    title = payload.title,
                                    initialNowEpochMillis = sessionStartEpochMillis,
                                    onCommitSnooze = { delayMinutes ->
                                        commitSnoozeAndCancelNotification(payload, delayMinutes)
                                    },
                                    onFinished = {
                                        finishWithoutTransition()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val updated = parsePayload(intent)
        if (!updated.isValid) {
            finishWithoutTransition()
            return
        }
        payloadState = updated
        sessionStartEpochMillis = System.currentTimeMillis()
        sessionId += 1
    }

    private suspend fun commitSnoozeAndCancelNotification(
        payload: SnoozeOverlayPayload,
        delayMinutes: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = applicationContext
        val resolvedChecklistId = if (payload.checklistId > 0L) {
            payload.checklistId
        } else if (payload.reminderId > 0L) {
            runCatching {
                AppDatabase.getInstance(appContext).reminderDao()
                    .getReminderById(payload.reminderId)?.checklistId
            }.getOrNull() ?: -1L
        } else {
            -1L
        }

        if (resolvedChecklistId <= 0L) return@withContext false

        val scheduled = runCatching {
            ReminderScheduler.scheduleSnooze(
                context = appContext,
                reminderId = payload.reminderId,
                checklistId = resolvedChecklistId,
                itemId = payload.itemId,
                onlyIfUnchecked = payload.onlyIfUnchecked,
                delayMinutes = delayMinutes.coerceIn(1, 180)
            )
            true
        }.getOrDefault(false)

        if (scheduled && payload.notificationId > 0) {
            NotificationHelper.cancelNotificationById(appContext, payload.notificationId)
        }
        scheduled
    }

    private fun parsePayload(intent: Intent?): SnoozeOverlayPayload {
        if (intent == null) {
            return SnoozeOverlayPayload(-1, -1L, -1L, null, true, "")
        }
        val notificationId = intent.getIntExtra(SnoozeOverlayContract.EXTRA_NOTIFICATION_ID, -1)
        val reminderId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_REMINDER_ID, -1L)
        val checklistId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_CHECKLIST_ID, -1L)
        val itemId = intent.getLongExtra(SnoozeOverlayContract.EXTRA_ITEM_ID, -1L).takeIf { it > 0L }
        val onlyIfUnchecked = intent.getBooleanExtra(SnoozeOverlayContract.EXTRA_ONLY_IF_UNCHECKED, true)
        val title = intent.getStringExtra(SnoozeOverlayContract.EXTRA_TITLE).orEmpty().trim()
        return SnoozeOverlayPayload(
            notificationId = notificationId,
            reminderId = reminderId,
            checklistId = checklistId,
            itemId = itemId,
            onlyIfUnchecked = onlyIfUnchecked,
            title = title
        )
    }

    private fun disableSystemWindowTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishWithoutTransition() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

@Composable
private fun SnoozeOverlayContent(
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
