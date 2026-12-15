package com.example.totalcheck.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.Placeable
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs

internal const val ACTIVE_TAG_SCALE = 1.08f
internal const val FLOATING_TAG_LIFT_SCALE = 1.06f

@Immutable
internal class ImmutableList<T>(val items: List<T>) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImmutableList<*> && items == other.items)
    override fun hashCode(): Int = items.hashCode()
}

@Immutable
internal class ImmutableMap<K, V>(val map: Map<K, V>) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImmutableMap<*, *> && map == other.map)
    override fun hashCode(): Int = map.hashCode()
}

@Stable
internal class DistantTabTransition(
    val fromPage: Int,
    val toPage: Int,
    val progress: Animatable<Float, AnimationVector1D> = Animatable(0f),
    val isPreparing: MutableState<Boolean> = mutableStateOf(false)
)

@Stable
internal class TabPressState(
    val pressAnim: Animatable<Float, AnimationVector1D> = Animatable(0f),
    val pressFractionState: MutableFloatState = mutableFloatStateOf(0f),
    var animJob: Job? = null
)

internal class TabReflowAnim(
    var currentOffsetPx: Float = 0f,
    var lastNaturalLeftPx: Float? = null,
    var activeAnim: TargetBasedAnimation<Float, AnimationVector1D>? = null,
    var startNanos: Long = 0L
)

@Stable
internal class ExpandingTagMetricsHolder(
    var baseWidthPx: Float = 0f,
    var expandedWidthPx: Float = 0f,
    var pillHeightPx: Int = 0
)

internal class StableCountWidthHolder(
    var bucketDigits: Int = -1,
    var lockedWidthPx: Float = 0f
)

internal fun buildStableCountTemplate(totalCount: Int): String {
    if (totalCount <= 0) return "(0)"
    val digits = totalCount.toString().length.coerceAtLeast(1)
    val maxDigits = "8".repeat(digits)
    return "($maxDigits/$maxDigits)"
}

internal class TagRowBoundsHolder {
    var placeablesBuffer: Array<Placeable?> = arrayOfNulls(16)
    var idsBuffer: LongArray = LongArray(16)
    var baseWidthsBuffer: FloatArray = FloatArray(16)
    var expandedWidthsBuffer: FloatArray = FloatArray(16)
    var fractionsBuffer: FloatArray = FloatArray(16)
    var scalesBuffer: FloatArray = FloatArray(16)
    var unscaledLeftsBuffer: FloatArray = FloatArray(16)
    var visualLefts: FloatArray = FloatArray(16)
    var visualRights: FloatArray = FloatArray(16)
    var visualHeights: FloatArray = FloatArray(16)
    var unscaledHeights: FloatArray = FloatArray(16)
    var layoutUnscaledLefts: FloatArray = FloatArray(16)
    var count: Int = 0
    var maxTagHeightPx: Int = 0

    val reflowFrameNanos = mutableLongStateOf(0L)
    val reflowSignal = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private val reflowAnims = HashMap<Long, TabReflowAnim>()
    private var suppressedReflowId: Long? = null
    private var lastOrderedIds: LongArray = LongArray(0)

    fun suppressNextReflowFor(id: Long) {
        suppressedReflowId = id
    }

    fun ensureCapacity(size: Int) {
        if (placeablesBuffer.size < size || visualLefts.size < size) {
            val nextSize = maxOf(size, placeablesBuffer.size * 2, visualLefts.size * 2)
            placeablesBuffer = arrayOfNulls(nextSize)
            idsBuffer = LongArray(nextSize)
            baseWidthsBuffer = FloatArray(nextSize)
            expandedWidthsBuffer = FloatArray(nextSize)
            fractionsBuffer = FloatArray(nextSize)
            scalesBuffer = FloatArray(nextSize)
            unscaledLeftsBuffer = FloatArray(nextSize)
            visualLefts = FloatArray(nextSize)
            visualRights = FloatArray(nextSize)
            visualHeights = FloatArray(nextSize)
            unscaledHeights = FloatArray(nextSize)
            layoutUnscaledLefts = FloatArray(nextSize)
        }
    }

    fun syncReflowOnMeasure(
        ids: LongArray,
        naturalLefts: FloatArray,
        itemCount: Int,
        draggedId: Long?,
        isReducedMotion: Boolean
    ) {
        var orderChanged = lastOrderedIds.size != itemCount
        if (!orderChanged) {
            for (i in 0 until itemCount) {
                if (lastOrderedIds[i] != ids[i]) {
                    orderChanged = true
                    break
                }
            }
        }
        val hadPreviousOrder = lastOrderedIds.isNotEmpty()
        if (!orderChanged && hadPreviousOrder && draggedId == null && suppressedReflowId == null) {
            if (reflowAnims.isNotEmpty()) {
                for (i in 0 until itemCount) {
                    reflowAnims[ids[i]]?.lastNaturalLeftPx = naturalLefts[i]
                }
            }
            return
        }
        if (orderChanged) {
            lastOrderedIds = ids.copyOf(itemCount)
            val currentIdSet = HashSet<Long>(itemCount)
            for (i in 0 until itemCount) {
                currentIdSet.add(ids[i])
            }
            val iter = reflowAnims.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next() !in currentIdSet) {
                    iter.remove()
                }
            }
        }

        // 僅於清單排列順序改變（拖曳換位、無障礙左移/右移或增刪清單）時啟動重排補償彈簧；
        // 一般分頁滑動或點擊切換造成的膠囊寬度平滑伸縮直接 1:1 跟隨，徹底消除每幀新建動畫與雙重動效重疊
        val allowNewReflowSpring = orderChanged && hadPreviousOrder
        var startedAny = false
        for (i in 0 until itemCount) {
            val id = ids[i]
            val naturalLeft = naturalLefts[i]
            val animState = reflowAnims.getOrPut(id) {
                TabReflowAnim(lastNaturalLeftPx = naturalLeft)
            }
            val prevNatural = animState.lastNaturalLeftPx
            if (id == draggedId || id == suppressedReflowId || isReducedMotion) {
                animState.activeAnim = null
                animState.currentOffsetPx = 0f
                animState.startNanos = 0L
                if (id == suppressedReflowId) {
                    suppressedReflowId = null
                }
            } else if (allowNewReflowSpring && prevNatural != null && abs(naturalLeft - prevNatural) > 0.5f) {
                val startOffset = (animState.currentOffsetPx + (prevNatural - naturalLeft))
                    .coerceIn(-420f, 420f)
                if (abs(startOffset) > 0.5f) {
                    animState.currentOffsetPx = startOffset
                    animState.activeAnim = TargetBasedAnimation(
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                        typeConverter = Float.VectorConverter,
                        initialValue = startOffset,
                        targetValue = 0f
                    )
                    animState.startNanos = 0L
                    startedAny = true
                } else {
                    animState.activeAnim = null
                    animState.currentOffsetPx = 0f
                }
            }
            animState.lastNaturalLeftPx = naturalLeft
        }
        if (startedAny) {
            reflowSignal.tryEmit(Unit)
        }
    }

    fun hasActiveReflow(): Boolean {
        return reflowAnims.values.any { it.activeAnim != null }
    }

    fun stepReflowAnimations(frameNanos: Long): Boolean {
        var anyRunning = false
        for (animState in reflowAnims.values) {
            val anim = animState.activeAnim ?: continue
            if (animState.startNanos == 0L) {
                animState.startNanos = frameNanos
            }
            val elapsedNanos = (frameNanos - animState.startNanos).coerceAtLeast(0L)
            if (anim.isFinishedFromNanos(elapsedNanos)) {
                animState.currentOffsetPx = 0f
                animState.activeAnim = null
                animState.startNanos = 0L
            } else {
                animState.currentOffsetPx = anim.getValueFromNanos(elapsedNanos)
                anyRunning = true
            }
        }
        return anyRunning
    }

    fun getReflowOffset(id: Long): Float {
        return reflowAnims[id]?.currentOffsetPx ?: 0f
    }
}
