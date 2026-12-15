package com.example.totalcheck

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.totalcheck.data.preferences.AppLanguageManager
import com.example.totalcheck.ui.main.MainViewModel
import com.example.totalcheck.ui.main.ProvideTactileHaptics
import com.example.totalcheck.ui.main.ProvideTactileSounds
import com.example.totalcheck.ui.main.TotalCheckScreen
import com.example.totalcheck.ui.theme.RadialThemeTransitionContainer
import com.example.totalcheck.ui.theme.TotalCheckTheme

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels { MainViewModel.factory(application) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleWidgetIntent(intent)
        setContent {
            val themeConfig by mainViewModel.themeConfig.collectAsStateWithLifecycle()
            val appLanguage by mainViewModel.appLanguage.collectAsStateWithLifecycle()
            val hapticSettings by mainViewModel.hapticSettings.collectAsStateWithLifecycle()
            val soundSettings by mainViewModel.soundSettings.collectAsStateWithLifecycle()
            val currentTheme = themeConfig ?: return@setContent

            val localizedContext = remember(this, appLanguage) {
                AppLanguageManager.createLocalizedActivityContext(this, appLanguage)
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
                        RadialThemeTransitionContainer(
                            onToggleTheme = { mainViewModel.toggleDarkMode() },
                            onToggleDynamicColor = { mainViewModel.toggleDynamicColor() }
                        ) { triggerTransition, triggerDynamicColorTransition, onPreCapture, onCancelPreCapture, isTransitioning ->
                            LaunchedEffect(currentTheme.isDarkMode, isTransitioning) {
                                if (!isTransitioning) {
                                    enableEdgeToEdge(
                                        statusBarStyle = if (currentTheme.isDarkMode) {
                                            SystemBarStyle.dark(Color.TRANSPARENT)
                                        } else {
                                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                                        },
                                        navigationBarStyle = if (currentTheme.isDarkMode) {
                                            SystemBarStyle.dark(Color.TRANSPARENT)
                                        } else {
                                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                                        }
                                    )
                                }
                            }
                            TotalCheckScreen(
                                viewModel = mainViewModel,
                                onToggleTheme = triggerTransition,
                                onToggleDynamicColor = triggerDynamicColorTransition,
                                onPreCaptureTheme = onPreCapture,
                                onCancelPreCaptureTheme = onCancelPreCapture,
                                isThemeTransitioning = isTransitioning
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
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        if (intent == null) return
        val hasChecklistExtra = intent.hasExtra(EXTRA_WIDGET_CHECKLIST_ID)
        val hasAutoFocusExtra = intent.getBooleanExtra(EXTRA_AUTO_FOCUS_INPUT, false)
        if (!hasChecklistExtra && !hasAutoFocusExtra) return

        if (hasChecklistExtra) {
            val checklistId = intent.getLongExtra(EXTRA_WIDGET_CHECKLIST_ID, -1L)
            if (checklistId > 0L) {
                mainViewModel.selectAndScrollToChecklist(checklistId)
            }
            intent.removeExtra(EXTRA_WIDGET_CHECKLIST_ID)
        }
        if (hasAutoFocusExtra) {
            mainViewModel.requestAutoFocusInput()
            intent.removeExtra(EXTRA_AUTO_FOCUS_INPUT)
        }
    }

    companion object {
        const val EXTRA_WIDGET_CHECKLIST_ID = "extra_widget_checklist_id"
        const val EXTRA_AUTO_FOCUS_INPUT = "extra_auto_focus_input"
    }
}
