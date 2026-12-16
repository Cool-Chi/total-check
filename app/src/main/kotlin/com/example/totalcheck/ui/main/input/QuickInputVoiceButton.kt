package com.example.totalcheck.ui.main.input

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.VoiceInputMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.totalcheck.ui.main.speech.OfflineSpeechChecker
import com.example.totalcheck.ui.main.speech.OfflineSpeechPhase

private const val VOICE_TAP_START_DELAY_MS = 60L
private const val VOICE_HOLD_THRESHOLD_MS = 300L

/**
 * 底部快速輸入列右側離線語音按鈕（48.dp）：
 * - 原地即時模式：短按（< 300ms）自動停頓＋再點手動停止；長按（>= 300ms）放開即停，收音中以零重組 drawBehind 繪製聲波光環。
 * - 系統彈窗模式：點擊直接喚起系統原生語音辨識彈窗（ACTION_RECOGNIZE_SPEECH + EXTRA_PREFER_OFFLINE）並回填輸入框。
 * - 裝置不支援目前模式時呈現停用態。
 * - 按壓縮放與圓底底色皆下沉至 graphicsLayer / drawBehind，避免動畫每幀觸發按鈕重組。
 */
@Composable
internal fun QuickInputVoiceButton(
    enabled: Boolean,
    isOfflineSupported: Boolean,
    voiceInputMode: VoiceInputMode,
    speechPhase: OfflineSpeechPhase,
    rmsLevelProvider: () -> Float,
    isReducedMotion: Boolean,
    onLaunchSystemDialog: () -> Unit,
    onRequestPermissionAndStart: () -> Unit,
    onStartListening: () -> Boolean,
    onPromoteToHoldMode: () -> Unit,
    onStopListening: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val isActive = speechPhase.isActive
    var isPressed by remember { mutableStateOf(false) }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentVoiceInputMode by rememberUpdatedState(voiceInputMode)
    val currentSpeechPhase by rememberUpdatedState(speechPhase)
    val currentOnLaunchSystemDialog by rememberUpdatedState(onLaunchSystemDialog)
    val currentOnRequestPermissionAndStart by rememberUpdatedState(onRequestPermissionAndStart)
    val currentOnStartListening by rememberUpdatedState(onStartListening)
    val currentOnPromoteToHoldMode by rememberUpdatedState(onPromoteToHoldMode)
    val currentOnStopListening by rememberUpdatedState(onStopListening)

    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "quickInputVoicePressScale"
    )
    val containerColorState = animateColorAsState(
        targetValue = when {
            !enabled -> colorScheme.onSurface.copy(alpha = 0.12f)
            isActive -> colorScheme.primary
            else -> colorScheme.secondaryContainer
        },
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "quickInputVoiceContainerColor"
    )
    val contentColorState = animateColorAsState(
        targetValue = when {
            !enabled -> colorScheme.onSurface.copy(alpha = 0.38f)
            isActive -> colorScheme.onPrimary
            else -> colorScheme.onSecondaryContainer
        },
        animationSpec = tween(durationMillis = if (isReducedMotion) 1 else 180),
        label = "quickInputVoiceContentColor"
    )
    val ringColor = colorScheme.primary

    val breathState: State<Float>? = if (isActive && !isReducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "voicePulseBreath")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "voicePulseBreathValue"
        )
    } else {
        null
    }

    val voiceContentDesc = when {
        !isOfflineSupported -> stringResource(R.string.cd_voice_input_unavailable)
        voiceInputMode == VoiceInputMode.SYSTEM_DIALOG -> stringResource(R.string.cd_voice_input_dialog_start)
        isActive -> stringResource(R.string.cd_voice_input_stop)
        else -> stringResource(R.string.cd_voice_input_start)
    }

    val holdSlopPx = with(density) { 24.dp.toPx() }

    Box(
        modifier = modifier
            .size(48.dp)
            .drawBehind {
                if (isActive) {
                    val rms = rmsLevelProvider().coerceIn(0f, 1f)
                    val breath = breathState?.value ?: 0f
                    val baseRadius = size.minDimension / 2f
                    val expansion = if (isReducedMotion) {
                        baseRadius * 0.14f
                    } else {
                        baseRadius * (0.12f + rms * 0.24f + breath * 0.08f)
                    }
                    drawCircle(
                        color = ringColor.copy(alpha = 0.24f + rms * 0.18f),
                        radius = baseRadius + expansion
                    )
                }
            }
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .drawBehind {
                drawCircle(color = containerColorState.value)
            }
            .semantics {
                role = Role.Button
                contentDescription = voiceContentDesc
                if (!enabled) {
                    disabled()
                } else {
                    onClick(label = voiceContentDesc) {
                        if (currentVoiceInputMode == VoiceInputMode.SYSTEM_DIALOG) {
                            currentOnLaunchSystemDialog()
                            return@onClick true
                        }
                        when (currentSpeechPhase) {
                            OfflineSpeechPhase.IDLE -> {
                                if (OfflineSpeechChecker.hasRecordAudioPermission(context)) {
                                    currentOnStartListening()
                                } else {
                                    currentOnRequestPermissionAndStart()
                                }
                            }
                            OfflineSpeechPhase.LISTENING_TAP,
                            OfflineSpeechPhase.LISTENING_HOLD -> currentOnStopListening()
                            OfflineSpeechPhase.FINISHING -> Unit
                        }
                        true
                    }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture

                    // 系統語音彈窗模式：單次放開即啟動系統原生語音辨識視窗
                    if (currentVoiceInputMode == VoiceInputMode.SYSTEM_DIALOG) {
                        isPressed = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) break
                                val pos = change.position
                                val inside = pos.x in 0f..size.width.toFloat() &&
                                    pos.y in 0f..size.height.toFloat()
                                if (!change.pressed) {
                                    if (inside) {
                                        currentOnLaunchSystemDialog()
                                    }
                                    break
                                }
                            }
                        } finally {
                            isPressed = false
                        }
                        return@awaitEachGesture
                    }

                    val phaseAtDown = currentSpeechPhase
                    if (phaseAtDown == OfflineSpeechPhase.FINISHING) return@awaitEachGesture

                    isPressed = true
                    var gestureEnded = false

                    // 若已在收音中：輕點按鈕放開即手動停止辨識
                    if (phaseAtDown == OfflineSpeechPhase.LISTENING_TAP ||
                        phaseAtDown == OfflineSpeechPhase.LISTENING_HOLD
                    ) {
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) break
                                val pos = change.position
                                val inside = pos.x in -holdSlopPx..(size.width + holdSlopPx) &&
                                    pos.y in -holdSlopPx..(size.height + holdSlopPx)
                                if (!change.pressed) {
                                    if (inside) {
                                        currentOnStopListening()
                                    }
                                    break
                                }
                            }
                        } finally {
                            isPressed = false
                        }
                        return@awaitEachGesture
                    }

                    // 尚未具備麥克風權限：放開時喚起系統動態權限請求
                    if (!OfflineSpeechChecker.hasRecordAudioPermission(context)) {
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) break
                                val pos = change.position
                                val inside = pos.x in 0f..size.width.toFloat() &&
                                    pos.y in 0f..size.height.toFloat()
                                if (!change.pressed) {
                                    if (inside) {
                                        currentOnRequestPermissionAndStart()
                                    }
                                    break
                                }
                            }
                        } finally {
                            isPressed = false
                        }
                        return@awaitEachGesture
                    }

                    // 已具麥克風權限：雙模式手勢（短按自動停頓 / 長按 ≥300ms 放開即停，60ms 預啟動避免吞首字）
                    var startedInThisGesture = false
                    var promotedToHold = false
                    val holdJob = scope.launch {
                        delay(VOICE_TAP_START_DELAY_MS)
                        if (gestureEnded || !currentEnabled) return@launch
                        startedInThisGesture = currentOnStartListening()
                        if (!startedInThisGesture) return@launch
                        delay((VOICE_HOLD_THRESHOLD_MS - VOICE_TAP_START_DELAY_MS).coerceAtLeast(1L))
                        if (gestureEnded || !currentEnabled) return@launch
                        promotedToHold = true
                        currentOnPromoteToHoldMode()
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                gestureEnded = true
                                holdJob.cancel()
                                if (promotedToHold) {
                                    currentOnStopListening()
                                }
                                break
                            }
                            if (!change.pressed) {
                                gestureEnded = true
                                holdJob.cancel()
                                val pos = change.position
                                val insideStrict = pos.x in -holdSlopPx..(size.width + holdSlopPx) &&
                                    pos.y in -holdSlopPx..(size.height + holdSlopPx)
                                if (promotedToHold) {
                                    currentOnStopListening()
                                } else if (!startedInThisGesture && insideStrict) {
                                    currentOnStartListening()
                                }
                                break
                            }
                        }
                    } finally {
                        gestureEnded = true
                        holdJob.cancel()
                        isPressed = false
                    }
                }
            }
            .testTag("quick_input_voice_button"),
        contentAlignment = Alignment.Center
    ) {
        QuickInputVoiceGlyph(
            isStopIcon = speechPhase == OfflineSpeechPhase.LISTENING_TAP,
            contentColorState = contentColorState,
        )
    }
}

@Composable
private fun QuickInputVoiceGlyph(
    isStopIcon: Boolean,
    contentColorState: State<Color>,
) {
    Icon(
        imageVector = if (isStopIcon) {
            Icons.Rounded.Stop
        } else {
            Icons.Rounded.Mic
        },
        contentDescription = null,
        tint = contentColorState.value,
        modifier = Modifier.size(22.dp)
    )
}
