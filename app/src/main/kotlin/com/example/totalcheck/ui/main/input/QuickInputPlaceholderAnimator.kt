package com.example.totalcheck.ui.main.input

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.main.speech.OfflineSpeechPhase
import com.example.totalcheck.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// 提示文字順序淡出 160ms + 浮現 160ms = 320ms，精準對齊頂部清單頁籤列與 HorizontalPager 切頁時長
private const val PLACEHOLDER_FADE_HALF_DURATION_MS = 160

/**
 * 方向性提示文字轉場（總長 320ms = 160ms 滑出淡出 + 160ms 滑入浮現，精準對齊頂部清單切換）：
 * - 向右切換清單 (+1)：左右滑入滑出（舊文字向左滑出、新文字自右側滑入）
 * - 向左切換清單 (-1)：上下滑入滑出（舊文字向下滑出、新文字自上方滑入）
 * - 同清單更新 (0)：原地柔順淡出浮現
 * - 新舊文字相同：保持靜止、不觸發動畫
 */
@Composable
internal fun QuickInputAnimatedPlaceholder(
    activeChecklistId: Long?,
    activeChecklistIndex: Int,
    customPlaceholder: String,
    speechPhase: OfflineSpeechPhase,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val isReducedMotion = LocalReducedMotion.current

    val defaultPlaceholder = stringResource(R.string.quick_add_placeholder)
    val resolvedPlaceholder = customPlaceholder.trim().ifEmpty { defaultPlaceholder }
    var displayedPlaceholder by remember { mutableStateOf(resolvedPlaceholder) }
    var lastTrackedChecklistId by remember { mutableStateOf(activeChecklistId) }
    var lastTrackedChecklistIndex by remember { mutableIntStateOf(activeChecklistIndex) }
    val placeholderAlphaAnim = remember { Animatable(1f) }
    val placeholderOffsetXAnim = remember { Animatable(0f) }
    val placeholderOffsetYAnim = remember { Animatable(0f) }
    val slideDistanceXPx = with(density) { 22.dp.toPx() }
    val slideDistanceYPx = with(density) { 14.dp.toPx() }

    LaunchedEffect(activeChecklistId, activeChecklistIndex, resolvedPlaceholder, isReducedMotion) {
        val prevChecklistId = lastTrackedChecklistId
        val prevChecklistIndex = lastTrackedChecklistIndex
        val switchDirection = when {
            prevChecklistId == null || activeChecklistId == null -> 0
            prevChecklistId == activeChecklistId -> 0
            prevChecklistIndex >= 0 && activeChecklistIndex > prevChecklistIndex -> 1
            prevChecklistIndex >= 0 && activeChecklistIndex < prevChecklistIndex -> -1
            else -> 0
        }
        lastTrackedChecklistId = activeChecklistId
        lastTrackedChecklistIndex = activeChecklistIndex

        if (resolvedPlaceholder == displayedPlaceholder) {
            val needsRecover = placeholderAlphaAnim.value != 1f ||
                placeholderOffsetXAnim.value != 0f ||
                placeholderOffsetYAnim.value != 0f
            if (needsRecover) {
                if (isReducedMotion) {
                    placeholderAlphaAnim.snapTo(1f)
                    placeholderOffsetXAnim.snapTo(0f)
                    placeholderOffsetYAnim.snapTo(0f)
                } else {
                    val remainingFadeInMs = (
                        (1f - placeholderAlphaAnim.value).coerceIn(0f, 1f) *
                            PLACEHOLDER_FADE_HALF_DURATION_MS
                        ).roundToInt().coerceAtLeast(1)
                    val recoverSpec = tween<Float>(
                        durationMillis = remainingFadeInMs,
                        easing = FastOutSlowInEasing
                    )
                    coroutineScope {
                        launch { placeholderAlphaAnim.animateTo(1f, recoverSpec) }
                        launch { placeholderOffsetXAnim.animateTo(0f, recoverSpec) }
                        launch { placeholderOffsetYAnim.animateTo(0f, recoverSpec) }
                    }
                }
            }
            return@LaunchedEffect
        }

        if (isReducedMotion) {
            displayedPlaceholder = resolvedPlaceholder
            placeholderAlphaAnim.snapTo(1f)
            placeholderOffsetXAnim.snapTo(0f)
            placeholderOffsetYAnim.snapTo(0f)
            return@LaunchedEffect
        }

        val exitTargetX = if (switchDirection > 0) -slideDistanceXPx else 0f
        val exitTargetY = if (switchDirection < 0) slideDistanceYPx else 0f
        val enterStartX = if (switchDirection > 0) slideDistanceXPx else 0f
        val enterStartY = if (switchDirection < 0) -slideDistanceYPx else 0f

        val currentAlpha = placeholderAlphaAnim.value.coerceIn(0f, 1f)
        if (currentAlpha > 0.001f) {
            val exitDurationMs = (currentAlpha * PLACEHOLDER_FADE_HALF_DURATION_MS)
                .roundToInt()
                .coerceAtLeast(1)
            val exitSpec = tween<Float>(
                durationMillis = exitDurationMs,
                easing = FastOutSlowInEasing
            )
            coroutineScope {
                launch { placeholderAlphaAnim.animateTo(0f, exitSpec) }
                launch { placeholderOffsetXAnim.animateTo(exitTargetX, exitSpec) }
                launch { placeholderOffsetYAnim.animateTo(exitTargetY, exitSpec) }
            }
        } else {
            placeholderAlphaAnim.snapTo(0f)
        }

        displayedPlaceholder = resolvedPlaceholder
        placeholderOffsetXAnim.snapTo(enterStartX)
        placeholderOffsetYAnim.snapTo(enterStartY)

        val enterSpec = tween<Float>(
            durationMillis = PLACEHOLDER_FADE_HALF_DURATION_MS,
            easing = FastOutSlowInEasing
        )
        coroutineScope {
            launch { placeholderAlphaAnim.animateTo(1f, enterSpec) }
            launch { placeholderOffsetXAnim.animateTo(0f, enterSpec) }
            launch { placeholderOffsetYAnim.animateTo(0f, enterSpec) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
    ) {
        if (speechPhase.isActive) {
            Text(
                text = stringResource(
                    if (speechPhase == OfflineSpeechPhase.LISTENING_HOLD) {
                        R.string.quick_input_voice_hold_hint
                    } else {
                        R.string.quick_input_voice_listening_hint
                    }
                ),
                color = colorScheme.primary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Text(
                text = displayedPlaceholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = placeholderAlphaAnim.value
                    translationX = placeholderOffsetXAnim.value
                    translationY = placeholderOffsetYAnim.value
                }
            )
        }
    }
}
