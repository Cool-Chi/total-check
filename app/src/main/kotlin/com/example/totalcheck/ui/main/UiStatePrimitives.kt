package com.example.totalcheck.ui.main

import androidx.compose.runtime.Immutable

/**
 * Shared lightweight Compose stability wrappers and non-recomposition mutable holders
 * used across ui/main and its feature subpackages without creating cross-subpackage cycles.
 */
@Immutable
class ImmutableList<T>(val items: List<T>) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImmutableList<*> && items == other.items)

    override fun hashCode(): Int = items.hashCode()
}

@Immutable
class ImmutableMap<K, V>(val map: Map<K, V>) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImmutableMap<*, *> && map == other.map)

    override fun hashCode(): Int = map.hashCode()
}

internal class FloatValueHolder(var value: Float)

internal class EditingDraftHolder(var text: String = "")
