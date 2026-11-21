package com.example.totalcheck.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.totalcheck.R
import com.example.totalcheck.ui.theme.LocalReducedMotion

@Composable
internal fun TopAppHeaderBar(
    isDarkTheme: Boolean,
    useDynamicColor: Boolean,
    @Suppress("UNUSED_PARAMETER")
    isThemeTransitioning: Boolean,
    settingsRotationProgressProvider: () -> Float,
    onSettingsAnchorPositioned: (centerInRoot: Offset) -> Unit,
    onOpenGlobalSettings: (originInRoot: Offset) -> Unit,
    onToggleTheme: (originInRoot: Offset) -> Unit,
    onToggleDynamicColor: (originInRoot: Offset) -> Unit,
    onPreCaptureTheme: () -> Unit,
    onCancelPreCaptureTheme: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val isReducedMotion = LocalReducedMotion.current
    var settingsButtonCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var themeButtonCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // end = 12.dp 搭配 40.dp 主題鈕，與下方清單頁籤列最右側 40.dp 頁籤新增鈕（end = 12.dp）完全同軸對齊
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.header_brand_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = colorScheme.onSurface,
            modifier = Modifier.testTag("header_brand_title")
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TactileIconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val origin = settingsButtonCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center
                        ?: Offset.Unspecified
                    onOpenGlobalSettings(origin)
                },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("global_settings_button")
                    .onGloballyPositioned { coords ->
                        settingsButtonCoords = coords
                        if (coords.isAttached) {
                            onSettingsAnchorPositioned(coords.boundsInRoot().center)
                        }
                    },
                shape = RoundedCornerShape(16.dp),
                containerColor = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.cd_global_settings),
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            if (!isReducedMotion) {
                                rotationZ = settingsRotationProgressProvider().coerceIn(0f, 1f) * 120f
                            }
                        }
                )
            }

            TactileIconButton(
                onClick = {
                    val origin = themeButtonCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center
                        ?: Offset.Unspecified
                    onToggleTheme(origin)
                },
                onPressDown = onPreCaptureTheme,
                onPressCancelled = onCancelPreCaptureTheme,
                onClickWithLocalOffset = { localPos ->
                    val origin = themeButtonCoords?.takeIf { it.isAttached }?.localToRoot(localPos)
                        ?: themeButtonCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center
                        ?: Offset.Unspecified
                    onToggleTheme(origin)
                },
                onLongClickLabel = stringResource(
                    if (useDynamicColor) R.string.cd_disable_dynamic_color else R.string.cd_enable_dynamic_color
                ),
                onLongClickWithLocalOffset = { localPos ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val coords = themeButtonCoords?.takeIf { it.isAttached }
                    val origin = when {
                        coords != null && localPos.isSpecified -> coords.localToRoot(localPos)
                        coords != null -> coords.boundsInRoot().center
                        else -> Offset.Unspecified
                    }
                    onToggleDynamicColor(origin)
                },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("theme_toggle_button")
                    .onGloballyPositioned { themeButtonCoords = it },
                shape = RoundedCornerShape(16.dp),
                containerColor = colorScheme.surfaceContainerHigh,
                contentColor = colorScheme.primary,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = stringResource(
                        if (isDarkTheme) R.string.cd_switch_to_light_mode else R.string.cd_switch_to_dark_mode
                    ),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
