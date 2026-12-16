package com.example.totalcheck.ui.main.tactile

/**
 * Hermite 平滑插值（smoothstep），用於中心聚焦縮放與液態標籤動效的連續緩動映射。
 */
internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
