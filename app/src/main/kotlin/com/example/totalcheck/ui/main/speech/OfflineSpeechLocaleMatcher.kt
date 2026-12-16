package com.example.totalcheck.ui.main.speech

import android.speech.SpeechRecognizer
import com.example.totalcheck.data.preferences.AppLanguage
import java.util.Locale

internal fun speechErrorCodeName(code: Int): String = when (code) {
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
    SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
    SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
    SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
    SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
    SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
    10 -> "ERROR_TOO_MANY_REQUESTS"
    11 -> "ERROR_SERVER_DISCONNECTED"
    12 -> "ERROR_LANGUAGE_NOT_SUPPORTED"
    13 -> "ERROR_LANGUAGE_UNAVAILABLE"
    14 -> "ERROR_CANNOT_CHECK_SUPPORT"
    15 -> "ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS"
    else -> "ERROR_$code"
}

/**
 * 依據引擎實際回報的已安裝 BCP-47 語系清單，智慧對齊與當前 App 語系最相符的精確標籤。
 * 可化解 Google 語音服務以 cmn-Hant-TW / zh-Hant-TW / zh-TW / zh-CN 等不同格式註冊離線模型所造成的誤拒。
 */
internal fun resolveMatchingInstalledLanguage(
    appLanguage: AppLanguage,
    installedLanguages: List<String>
): String? {
    if (installedLanguages.isEmpty()) return null

    fun findExact(tag: String): String? =
        installedLanguages.firstOrNull { it.equals(tag, ignoreCase = true) }

    fun findByPrefix(vararg prefixes: String): String? =
        installedLanguages.firstOrNull { candidate ->
            val lower = candidate.lowercase(Locale.ROOT)
            prefixes.any { prefix -> lower == prefix || lower.startsWith("$prefix-") }
        }

    val preferredOrder: List<String> = when (appLanguage) {
        AppLanguage.ZH_HANT -> listOf(
            "zh-TW", "cmn-Hant-TW", "zh-Hant-TW", "zh-Hant",
            "zh-HK", "yue-Hant-HK", "zh-CN", "cmn-Hans-CN", "zh-Hans-CN"
        )
        AppLanguage.EN -> listOf("en-US", "en-GB", "en-AU", "en-CA")
        AppLanguage.SYSTEM -> {
            val sysLocale = Locale.getDefault()
            val sysTag = sysLocale.toLanguageTag()
            val list = ArrayList<String>(8)
            if (sysTag.isNotBlank()) list.add(sysTag)
            if (sysLocale.language.equals("zh", ignoreCase = true)) {
                val isTraditional = sysLocale.script.equals("Hant", ignoreCase = true) ||
                    sysLocale.country.equals("TW", ignoreCase = true) ||
                    sysLocale.country.equals("HK", ignoreCase = true) ||
                    sysLocale.country.equals("MO", ignoreCase = true)
                if (isTraditional) {
                    list.addAll(listOf("zh-TW", "cmn-Hant-TW", "zh-Hant-TW", "zh-Hant", "zh-CN", "cmn-Hans-CN"))
                } else {
                    list.addAll(listOf("zh-CN", "cmn-Hans-CN", "zh-Hans-CN", "zh-TW", "cmn-Hant-TW"))
                }
            } else if (sysLocale.language.equals("en", ignoreCase = true)) {
                list.addAll(listOf("en-US", "en-GB"))
            }
            list
        }
    }

    for (tag in preferredOrder) {
        findExact(tag)?.let { return it }
    }

    when (appLanguage) {
        AppLanguage.ZH_HANT -> {
            findByPrefix("cmn-hant", "zh-hant", "zh", "cmn")?.let { return it }
            findByPrefix("en")?.let { return it }
        }
        AppLanguage.EN -> {
            findByPrefix("en")?.let { return it }
        }
        AppLanguage.SYSTEM -> {
            val sysLang = Locale.getDefault().language.lowercase(Locale.ROOT)
            if (sysLang == "zh") {
                findByPrefix("zh", "cmn")?.let { return it }
            } else if (sysLang.isNotBlank()) {
                findByPrefix(sysLang)?.let { return it }
            }
            findByPrefix("en")?.let { return it }
        }
    }

    return installedLanguages.firstOrNull()
}

/**
 * 將使用者點選下載的快捷語系（zh-TW / zh-CN / en-US）對應為目標引擎實際支援清單中的精確語系代碼。
 */
internal fun resolveDownloadLanguageTag(
    requestedTag: String,
    supportedLanguages: List<String>
): String {
    if (supportedLanguages.isEmpty()) return requestedTag

    fun findExact(tag: String): String? =
        supportedLanguages.firstOrNull { it.equals(tag, ignoreCase = true) }

    findExact(requestedTag)?.let { return it }

    val aliases = when (requestedTag.lowercase(Locale.ROOT)) {
        "zh-tw" -> listOf("cmn-Hant-TW", "zh-Hant-TW", "zh-Hant", "zh-TW", "zh-HK")
        "zh-cn" -> listOf("cmn-Hans-CN", "zh-Hans-CN", "zh-Hans", "zh-CN")
        "en-us" -> listOf("en-US", "en-GB", "en")
        else -> emptyList()
    }
    for (alias in aliases) {
        findExact(alias)?.let { return it }
    }

    val prefix = requestedTag.substringBefore('-').lowercase(Locale.ROOT)
    if (prefix == "zh") {
        val isTraditional = requestedTag.contains("TW", ignoreCase = true) ||
            requestedTag.contains("Hant", ignoreCase = true)
        val filtered = supportedLanguages.firstOrNull { candidate ->
            val lower = candidate.lowercase(Locale.ROOT)
            if (isTraditional) {
                lower.contains("hant") || lower.endsWith("-tw")
            } else {
                lower.contains("hans") || lower.endsWith("-cn")
            }
        }
        if (filtered != null) return filtered
    } else if (prefix.isNotBlank()) {
        supportedLanguages.firstOrNull { candidate ->
            candidate.lowercase(Locale.ROOT).startsWith("$prefix-")
        }?.let { return it }
    }

    return requestedTag
}

/**
 * 判斷某一快捷語系（zh-TW / zh-CN / en-US）是否已存在於指定的已安裝離線語系清單中。
 */
internal fun isLanguageFamilyInstalled(
    requestedTag: String,
    installedLanguages: List<String>
): Boolean {
    if (installedLanguages.isEmpty()) return false
    val lowerSet = installedLanguages.map { it.lowercase(Locale.ROOT) }
    return when (requestedTag.lowercase(Locale.ROOT)) {
        "zh-tw" -> lowerSet.any {
            it == "zh-tw" || it == "cmn-hant-tw" || it == "zh-hant-tw" || it == "zh-hant"
        }
        "zh-cn" -> lowerSet.any {
            it == "zh-cn" || it == "cmn-hans-cn" || it == "zh-hans-cn" || it == "zh-hans"
        }
        "en-us" -> lowerSet.any { it == "en-us" || it.startsWith("en-") || it == "en" }
        else -> lowerSet.any { it.equals(requestedTag, ignoreCase = true) }
    }
}
