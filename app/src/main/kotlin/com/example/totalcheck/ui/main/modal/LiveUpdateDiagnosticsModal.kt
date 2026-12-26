package com.example.totalcheck.ui.main.modal

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.totalcheck.R
import com.example.totalcheck.data.liveupdate.LiveUpdatePocOutcome
import com.example.totalcheck.data.liveupdate.LiveUpdatePocTester
import com.example.totalcheck.data.liveupdate.LiveUpdateSettingsTarget
import com.example.totalcheck.data.local.CheckItemEntity
import com.example.totalcheck.data.local.ChecklistEntity
import com.example.totalcheck.data.preferences.LiveUpdateChannelMode
import com.example.totalcheck.ui.main.MainLiveUpdateState
import com.example.totalcheck.ui.main.tactile.TactileButton
import com.example.totalcheck.ui.main.tactile.TactileClickFeedback
import com.example.totalcheck.ui.main.tactile.TactileTextButton

private enum class LiveUpdateTestChannel {
    ANDROID_16_NATIVE,
    HYPER_ISLAND_KIT,
    HYPER_ISLAND_HINT_INFO,
    HYPER_ISLAND_CUSTOM_EXPAND,
    HYPER_ISLAND_TOP_ACTION,
    HYPER_ISLAND_PROGRESS_3BTN,
    HYPER_ISLAND_STEP_TIMER,
}

/**
 * 隱藏工程診斷彈窗（UI-52）：長按 UI-05 頂欄設定鈕（500ms）觸發，
 * 保留 Phase 0 雙通道 PoC 測試，並提供超級島進階實驗通道、渲染通道覆寫切換與目前活躍即時動態摘要。
 */
@Composable
internal fun LiveUpdateDiagnosticsModalBody(
    sessionKey: Int,
    isOpen: Boolean,
    liveUpdateState: MainLiveUpdateState,
    allChecklists: List<ChecklistEntity>,
    onSelectChannelMode: (LiveUpdateChannelMode) -> Unit,
    panelProgressProvider: () -> Float,
    translateYPx: Float,
    isReducedMotion: Boolean,
    primaryFocus: FocusRequester,
    cancelFocus: FocusRequester,
    confirmFocus: FocusRequester,
    onDismissRequest: () -> Unit,
    onRequestClose: (restoreFocus: Boolean) -> Unit,
    itemsByChecklist: Map<Long, List<CheckItemEntity>> = emptyMap(),
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var envSnapshot by remember(sessionKey, context) {
        mutableStateOf(LiveUpdatePocTester.inspectEnvironment(context))
    }
    DisposableEffect(lifecycleOwner, context, sessionKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                envSnapshot = LiveUpdatePocTester.inspectEnvironment(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var android16Step by remember(sessionKey) { mutableIntStateOf(0) }
    var hyperIslandStep by remember(sessionKey) { mutableIntStateOf(0) }
    var pendingChannel by remember(sessionKey) { mutableStateOf<LiveUpdateTestChannel?>(null) }
    val idleResultText = stringResource(R.string.live_diag_result_idle)
    var statusSummary by remember(sessionKey) {
        mutableStateOf(idleResultText)
    }
    var statusIsError by remember(sessionKey) { mutableStateOf(false) }

    val executeChannelTest: (LiveUpdateTestChannel) -> Unit = { channel ->
        envSnapshot = LiveUpdatePocTester.inspectEnvironment(context)
        when (channel) {
            LiveUpdateTestChannel.ANDROID_16_NATIVE -> {
                val nextStep = LiveUpdatePocTester.nextStep(android16Step)
                android16Step = nextStep
                val outcome = LiveUpdatePocTester.postAndroid16NativeTest(context, nextStep)
                statusSummary = formatNativeOutcome(resources, outcome)
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_KIT -> {
                val nextStep = LiveUpdatePocTester.nextStep(hyperIslandStep)
                hyperIslandStep = nextStep
                val outcome = LiveUpdatePocTester.postHyperIslandKitTest(context, nextStep)
                statusSummary = formatHyperIslandOutcome(resources, outcome)
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_HINT_INFO -> {
                val outcome = LiveUpdatePocTester.postHintInfoExperiment(context)
                statusSummary = formatHyperIslandExperimentOutcome(
                    resources = resources,
                    label = "HintInfo",
                    outcome = outcome,
                )
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_CUSTOM_EXPAND -> {
                val outcome = LiveUpdatePocTester.postCustomExpandRemoteViewExperiment(context)
                statusSummary = formatHyperIslandExperimentOutcome(
                    resources = resources,
                    label = "CustomExpand",
                    outcome = outcome,
                )
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_TOP_ACTION -> {
                val outcome = LiveUpdatePocTester.postTopLevelActionExperiment(context)
                statusSummary = formatHyperIslandExperimentOutcome(
                    resources = resources,
                    label = "TopAction",
                    outcome = outcome,
                )
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_PROGRESS_3BTN -> {
                val outcome = LiveUpdatePocTester.postProgressBarThreeButtonsExperiment(context)
                statusSummary = formatHyperIslandExperimentOutcome(
                    resources = resources,
                    label = "Exp F",
                    outcome = outcome,
                )
                statusIsError = !outcome.isSuccess
            }
            LiveUpdateTestChannel.HYPER_ISLAND_STEP_TIMER -> {
                val outcome = LiveUpdatePocTester.postStepProgressTimerExperiment(context)
                statusSummary = formatHyperIslandExperimentOutcome(
                    resources = resources,
                    label = "Exp G",
                    outcome = outcome,
                )
                statusIsError = !outcome.isSuccess
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        envSnapshot = LiveUpdatePocTester.inspectEnvironment(context)
        val channelToRun = pendingChannel
        pendingChannel = null
        if (granted && channelToRun != null) {
            executeChannelTest(channelToRun)
        } else if (!granted) {
            statusSummary = resources.getString(R.string.live_diag_error_permission_missing)
            statusIsError = true
        }
    }

    val launchChannelWithPermissionCheck: (LiveUpdateTestChannel) -> Unit = { channel ->
        val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        if (needsRuntimePermission) {
            pendingChannel = channel
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            executeChannelTest(channel)
        }
    }

    ModalPanelContainer(
        panelProgressProvider = panelProgressProvider,
        translateYPx = translateYPx,
        isReducedMotion = isReducedMotion,
        hasTextInput = false,
        confirmEnabled = false,
        animateSize = true,
        primaryFocus = primaryFocus,
        cancelFocus = cancelFocus,
        confirmFocus = confirmFocus,
        onDismissRequest = onDismissRequest,
        headerContent = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.live_diag_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.live_diag_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        },
        footerContent = { onFocusIndexChanged ->
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileTextButton(
                    onClick = {
                        if (!isOpen) return@TactileTextButton
                        LiveUpdatePocTester.clearPocNotifications(context)
                        android16Step = 0
                        hyperIslandStep = 0
                        statusSummary = resources.getString(R.string.live_diag_result_cleared)
                        statusIsError = false
                    },
                    contentColor = colorScheme.error,
                    clickHaptic = TactileClickFeedback.DestructiveConfirm,
                    modifier = Modifier.testTag("live_diag_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.live_diag_action_clear))
                }
                TactileTextButton(
                    onClick = { if (isOpen) onRequestClose(true) },
                    modifier = Modifier
                        .focusRequester(cancelFocus)
                        .onFocusChanged { if (it.isFocused) onFocusIndexChanged(0) }
                        .testTag("live_diag_close_button")
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    ) { _ ->
        // 環境狀態表
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_env_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DiagnosticStatusRow(
                    label = stringResource(R.string.live_diag_env_api),
                    value = stringResource(R.string.live_diag_env_api_value, envSnapshot.sdkInt),
                    isPositive = envSnapshot.supportsPromotedNotificationsApi,
                    isNeutral = !envSnapshot.supportsPromotedNotificationsApi
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                DiagnosticStatusRow(
                    label = stringResource(R.string.live_diag_env_device),
                    value = stringResource(
                        if (envSnapshot.isXiaomiOrHyperOs) {
                            R.string.live_diag_value_yes
                        } else {
                            R.string.live_diag_value_no
                        }
                    ),
                    isPositive = envSnapshot.isXiaomiOrHyperOs,
                    isNeutral = !envSnapshot.isXiaomiOrHyperOs
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                DiagnosticStatusRow(
                    label = stringResource(R.string.live_diag_env_notif_perm),
                    value = stringResource(
                        if (envSnapshot.hasNotificationPermission) {
                            R.string.live_diag_value_granted
                        } else {
                            R.string.live_diag_value_missing
                        }
                    ),
                    isPositive = envSnapshot.hasNotificationPermission,
                    isNeutral = false
                )
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                DiagnosticStatusRow(
                    label = stringResource(R.string.live_diag_env_promoted_perm),
                    value = when {
                        !envSnapshot.supportsPromotedNotificationsApi ->
                            stringResource(R.string.live_diag_value_api36_required)
                        envSnapshot.canPostPromotedNotifications ->
                            stringResource(R.string.live_diag_value_allowed)
                        else ->
                            stringResource(R.string.live_diag_value_not_allowed)
                    },
                    isPositive = envSnapshot.canPostPromotedNotifications,
                    isNeutral = !envSnapshot.supportsPromotedNotificationsApi
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LiveUpdateChannelOverrideCard(
            selectedMode = liveUpdateState.channelMode,
            onSelectMode = { mode, modeLabel ->
                if (!isOpen) return@LiveUpdateChannelOverrideCard
                onSelectChannelMode(mode)
                statusSummary = resources.getString(
                    R.string.live_diag_result_channel_mode_updated,
                    modeLabel
                )
                statusIsError = false
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        ActiveLiveSessionsSummaryCard(
            activeSessions = liveUpdateState.activeSessions,
            checklists = allChecklists,
            itemsByChecklist = itemsByChecklist,
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (envSnapshot.supportsPromotedNotificationsApi) {
            TactileButton(
                onClick = {
                    if (!isOpen) return@TactileButton
                    val target = LiveUpdatePocTester.openPromotedNotificationSettings(context)
                    statusSummary = when (target) {
                        LiveUpdateSettingsTarget.PROMOTION_SETTINGS ->
                            resources.getString(R.string.live_diag_result_opened_promotion_settings)
                        LiveUpdateSettingsTarget.APP_NOTIFICATION_SETTINGS ->
                            resources.getString(R.string.live_diag_result_opened_notif_fallback)
                        LiveUpdateSettingsTarget.APP_DETAILS_SETTINGS ->
                            resources.getString(R.string.live_diag_result_opened_details_fallback)
                        LiveUpdateSettingsTarget.FAILED ->
                            resources.getString(R.string.live_diag_result_open_settings_failed)
                    }
                    statusIsError = target == LiveUpdateSettingsTarget.FAILED
                },
                shape = RoundedCornerShape(16.dp),
                containerColor = colorScheme.surfaceContainerHighest,
                contentColor = colorScheme.onSurface,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_diag_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.live_diag_action_open_settings),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        TactileButton(
            onClick = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.ANDROID_16_NATIVE)
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_a_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (android16Step in 1..LiveUpdatePocTester.TOTAL_STEPS) {
                    stringResource(
                        R.string.live_diag_action_test_a_progress,
                        android16Step,
                        LiveUpdatePocTester.TOTAL_STEPS
                    )
                } else {
                    stringResource(R.string.live_diag_action_test_a)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        TactileButton(
            onClick = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_KIT)
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.tertiaryContainer,
            contentColor = colorScheme.onTertiaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_b_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (hyperIslandStep in 1..LiveUpdatePocTester.TOTAL_STEPS) {
                    stringResource(
                        R.string.live_diag_action_test_b_progress,
                        hyperIslandStep,
                        LiveUpdatePocTester.TOTAL_STEPS
                    )
                } else {
                    stringResource(R.string.live_diag_action_test_b)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        TactileButton(
            onClick = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_HINT_INFO)
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_hint_info_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_diag_action_test_hint_info),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        TactileButton(
            onClick = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_CUSTOM_EXPAND)
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_custom_expand_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_diag_action_test_custom_expand),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        TactileButton(
            onClick = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_TOP_ACTION)
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
            clickHaptic = TactileClickFeedback.ToggleConfirm,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_test_top_action_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_diag_action_test_top_action),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        HyperIslandAdvancedExperimentsButtons(
            onRunProgressThreeButtons = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_PROGRESS_3BTN)
            },
            onRunStepProgressTimer = {
                if (isOpen) launchChannelWithPermissionCheck(LiveUpdateTestChannel.HYPER_ISLAND_STEP_TIMER)
            },
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 底部單行執行結果回顯文字（可水平滑動檢視完整例外訊息）
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (statusIsError) {
                colorScheme.errorContainer.copy(alpha = 0.72f)
            } else {
                colorScheme.surfaceContainer
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (statusIsError) {
                    colorScheme.error.copy(alpha = 0.45f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.55f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_diag_result_readout")
        ) {
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum"
                ),
                color = if (statusIsError) {
                    colorScheme.onErrorContainer
                } else {
                    colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun DiagnosticStatusRow(
    label: String,
    value: String,
    isPositive: Boolean,
    isNeutral: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    val badgeBg = when {
        isPositive -> colorScheme.primaryContainer
        isNeutral -> colorScheme.surfaceContainerHighest
        else -> colorScheme.errorContainer
    }
    val badgeFg = when {
        isPositive -> colorScheme.onPrimaryContainer
        isNeutral -> colorScheme.onSurfaceVariant
        else -> colorScheme.onErrorContainer
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = badgeBg
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                fontWeight = FontWeight.Bold,
                color = badgeFg,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

private fun formatNativeOutcome(
    resources: Resources,
    outcome: LiveUpdatePocOutcome,
): String {
    val stepLabel = "${outcome.step}/${outcome.totalSteps}"
    return if (outcome.isSuccess) {
        val mode = resources.getString(
            if (outcome.usedNativeApi36Path) {
                R.string.live_diag_mode_api36
            } else {
                R.string.live_diag_mode_legacy
            }
        )
        resources.getString(R.string.live_diag_result_test_a_ok, stepLabel, mode)
    } else {
        resources.getString(
            R.string.live_diag_result_test_a_err,
            stepLabel,
            outcome.errorDetail.orEmpty()
        )
    }
}

private fun formatHyperIslandOutcome(
    resources: Resources,
    outcome: LiveUpdatePocOutcome,
): String {
    val stepLabel = "${outcome.step}/${outcome.totalSteps}"
    val supportedStr = (outcome.hyperIslandSupported == true).toString()
    return if (outcome.isSuccess) {
        resources.getString(R.string.live_diag_result_test_b_ok, stepLabel, supportedStr)
    } else {
        resources.getString(
            R.string.live_diag_result_test_b_err,
            stepLabel,
            supportedStr,
            outcome.errorDetail.orEmpty()
        )
    }
}

private fun formatHyperIslandExperimentOutcome(
    resources: Resources,
    label: String,
    outcome: LiveUpdatePocOutcome,
): String {
    val supportedStr = (outcome.hyperIslandSupported == true).toString()
    return if (outcome.isSuccess) {
        resources.getString(R.string.live_diag_result_exp_ok, label, supportedStr)
    } else {
        resources.getString(
            R.string.live_diag_result_exp_err,
            label,
            supportedStr,
            outcome.errorDetail.orEmpty()
        )
    }
}
