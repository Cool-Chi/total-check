package com.example.totalcheck.data.preferences

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val storageCode: String) {
    SYSTEM("system"),
    ZH_HANT("zh-Hant"),
    EN("en");

    companion object {
        fun fromStorageCode(raw: String?): AppLanguage {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "zh-hant", "zh-tw", "zh_tw", "zh" -> ZH_HANT
                "en", "en-us", "en_us" -> EN
                else -> SYSTEM
            }
        }
    }
}

object AppLanguageManager {

    private const val PREFS_NAME = "totalcheck_language_sync"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun readCachedLanguage(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AppLanguage.fromStorageCode(prefs.getString(KEY_APP_LANGUAGE, null))
    }

    fun writeCachedLanguage(context: Context, language: AppLanguage) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_APP_LANGUAGE, language.storageCode).commit()
    }

    fun resolveTargetLocale(language: AppLanguage): Locale {
        return when (language) {
            AppLanguage.ZH_HANT -> Locale.forLanguageTag("zh-Hant")
            AppLanguage.EN -> Locale.ENGLISH
            AppLanguage.SYSTEM -> {
                val systemLocales = Resources.getSystem().configuration.locales
                if (!systemLocales.isEmpty) {
                    systemLocales[0]
                } else {
                    Locale.getDefault()
                }
            }
        }
    }

    /**
     * 供 Activity.attachBaseContext 與桌面小工具渲染器使用的輕量語系包裝。
     */
    fun wrapContext(
        base: Context,
        language: AppLanguage = readCachedLanguage(base)
    ): Context {
        val targetLocale = resolveTargetLocale(language)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(targetLocale)
            setLocales(LocaleList(targetLocale))
            setLayoutDirection(targetLocale)
        }
        return base.createConfigurationContext(config)
    }

    /**
     * 供 Compose 根節點即時切換語系使用：保留原始 Activity 作為 baseContext，
     * 避免破壞 ActivityResultRegistry 或視窗上下文，同時即時替換 Resources 與 Configuration。
     */
    fun createLocalizedActivityContext(
        activityContext: Context,
        language: AppLanguage
    ): Context {
        val resourceContext = wrapContext(activityContext, language)
        return LocalizedActivityContextWrapper(
            base = activityContext,
            resourceContext = resourceContext
        )
    }
}

private class LocalizedActivityContextWrapper(
    base: Context,
    private val resourceContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = resourceContext.resources
    override fun getAssets(): AssetManager = resourceContext.assets
}
