package com.example.totalcheck.ui.main

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.totalcheck.data.preferences.AppLanguage
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.data.preferences.HapticSettings
import com.example.totalcheck.data.preferences.SoundSettings
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.ui.theme.TotalCheckTheme
import com.example.totalcheck.ui.main.tactile.ProvideTactileHaptics
import com.example.totalcheck.ui.main.tactile.ProvideTactileSounds

/**
 * 同步更新 Activity 的透明邊到邊系統列深淺對比樣式，供主畫面與透明延後浮層共用。
 */
internal fun ComponentActivity.applyTransparentSystemBarStyle(isDarkMode: Boolean) {
    enableEdgeToEdge(
        statusBarStyle = if (isDarkMode) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        },
        navigationBarStyle = if (isDarkMode) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
    )
}

/**
 * 共用 Activity Compose 根容器（供 `MainActivity` 與 `SnoozeOverlayActivity` 共用）：
 * 統一注入多語系 `Context`/`Configuration`、操作音效與觸覺回饋 Provider 以及 `TotalCheckTheme`，
 * 並可選擇自動依深淺主題同步透明系統列樣式。
 */
@Composable
fun TotalCheckActivityRoot(
    activity: ComponentActivity,
    themeConfig: ThemeConfig,
    appLanguage: AppLanguage,
    hapticSettings: HapticSettings,
    soundSettings: SoundSettings,
    syncEdgeToEdgeOnThemeChange: Boolean = false,
    content: @Composable () -> Unit,
) {
    val localizedContext = remember(activity, appLanguage) {
        AppLanguageManager.createLocalizedActivityContext(activity, appLanguage)
    }

    if (syncEdgeToEdgeOnThemeChange) {
        LaunchedEffect(themeConfig.isDarkMode) {
            activity.applyTransparentSystemBarStyle(themeConfig.isDarkMode)
        }
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedContext.resources.configuration
    ) {
        ProvideTactileSounds(settings = soundSettings) {
            ProvideTactileHaptics(settings = hapticSettings) {
                TotalCheckTheme(
                    darkTheme = themeConfig.isDarkMode,
                    dynamicColor = themeConfig.useDynamicColor,
                    customPrimaryArgb = themeConfig.customPrimaryArgb,
                    customTertiaryArgb = themeConfig.customTertiaryArgb,
                ) {
                    content()
                }
            }
        }
    }
}
