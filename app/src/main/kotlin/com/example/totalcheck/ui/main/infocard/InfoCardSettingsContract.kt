package com.example.totalcheck.ui.main.infocard

internal const val SETTINGS_CARD_COUNT = 4

internal fun logicalCardIndex(virtualPage: Int): Int {
    return ((virtualPage % SETTINGS_CARD_COUNT) + SETTINGS_CARD_COUNT) % SETTINGS_CARD_COUNT
}
