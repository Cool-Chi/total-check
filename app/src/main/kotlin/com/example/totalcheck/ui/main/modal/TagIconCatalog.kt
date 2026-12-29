package com.example.totalcheck.ui.main.modal

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.totalcheck.R
import com.example.totalcheck.data.common.AppIconDrawableRegistry
import com.example.totalcheck.data.model.AppIconCatalog
import com.example.totalcheck.data.model.TagScope

/**
 * 標籤與全 App 圖示庫解析門面:
 * 全面統一由 [AppIconCatalog] (20 組) + [AppIconDrawableRegistry] (40 支純白 2D XML 向量資源) 驅動,
 * 全域標籤渲染實心圖示, 清單標籤渲染空心圖示, 並維持舊版鍵值相容 ("bolt", "flight", "build") 與未知鍵回退.
 */
object TagIconCatalog {

    val PRESET_ICON_KEYS: List<String> = AppIconCatalog.ALL_ENTRIES.map { it.key }

    fun normalizeIconKey(iconKey: String?): String {
        return AppIconCatalog.normalizeKey(iconKey) ?: AppIconCatalog.DEFAULT_FALLBACK_KEY
    }

    fun isKnownIconKey(iconKey: String?): Boolean {
        return AppIconCatalog.normalizeKey(iconKey) != null
    }

    @DrawableRes
    fun resolveTagIconRes(
        iconKey: String?,
        scope: TagScope = TagScope.GLOBAL,
    ): Int {
        val outlined = scope == TagScope.CHECKLIST
        return AppIconDrawableRegistry.resolveDrawableResOrDefault(
            key = iconKey,
            outlined = outlined,
        )
    }

    @StringRes
    fun resolveIconLabelRes(iconKey: String?): Int {
        return when (normalizeIconKey(iconKey)) {
            "star" -> R.string.icon_label_star
            "favorite" -> R.string.icon_label_favorite
            "bookmark" -> R.string.icon_label_bookmark
            "flag" -> R.string.icon_label_flag
            "offer" -> R.string.icon_label_offer
            "luggage" -> R.string.icon_label_luggage
            "key" -> R.string.icon_label_key
            "wallet" -> R.string.icon_label_wallet
            "umbrella" -> R.string.icon_label_umbrella
            "commute" -> R.string.icon_label_commute
            "home" -> R.string.icon_label_home
            "cart" -> R.string.icon_label_cart
            "restaurant" -> R.string.icon_label_restaurant
            "medical" -> R.string.icon_label_medical
            "fitness" -> R.string.icon_label_fitness
            "work" -> R.string.icon_label_work
            "folder" -> R.string.icon_label_folder
            "lightbulb" -> R.string.icon_label_lightbulb
            "school" -> R.string.icon_label_school
            "alarm" -> R.string.icon_label_alarm
            else -> R.string.icon_label_offer
        }
    }
}
