package com.example.totalcheck.data.common

import androidx.annotation.DrawableRes
import com.example.totalcheck.R
import com.example.totalcheck.data.model.AppIconCatalog

/**
 * 全 App 統一圖示庫之 Android VectorDrawable 資源映射表 (純資源映射, 零 Compose 與 UI 依賴):
 * 將 [AppIconCatalog] 20 組圖示鍵 (含舊標籤鍵相容映射) 單向對應至 40 支純白 2D XML 資源,
 * 供 `data/liveupdate` (實心即時動態圖示) 與 `ui/main` (實心全域 / 空心清單標籤) 共用.
 */
object AppIconDrawableRegistry {

    @DrawableRes
    fun resolveDrawableRes(key: String, outlined: Boolean = false): Int? {
        val canonicalKey = AppIconCatalog.normalizeKey(key) ?: return null
        return when (canonicalKey) {
            // MARK (標記)
            "star" -> if (outlined) R.drawable.ic_app_star_outlined else R.drawable.ic_app_star_solid
            "favorite" -> if (outlined) R.drawable.ic_app_favorite_outlined else R.drawable.ic_app_favorite_solid
            "bookmark" -> if (outlined) R.drawable.ic_app_bookmark_outlined else R.drawable.ic_app_bookmark_solid
            "flag" -> if (outlined) R.drawable.ic_app_flag_outlined else R.drawable.ic_app_flag_solid
            "offer" -> if (outlined) R.drawable.ic_app_offer_outlined else R.drawable.ic_app_offer_solid
            // CARRY (隨身)
            "luggage" -> if (outlined) R.drawable.ic_app_luggage_outlined else R.drawable.ic_app_luggage_solid
            "key" -> if (outlined) R.drawable.ic_app_key_outlined else R.drawable.ic_app_key_solid
            "wallet" -> if (outlined) R.drawable.ic_app_wallet_outlined else R.drawable.ic_app_wallet_solid
            "umbrella" -> if (outlined) R.drawable.ic_app_umbrella_outlined else R.drawable.ic_app_umbrella_solid
            "commute" -> if (outlined) R.drawable.ic_app_commute_outlined else R.drawable.ic_app_commute_solid
            // LIFE (生活)
            "home" -> if (outlined) R.drawable.ic_app_home_outlined else R.drawable.ic_app_home_solid
            "cart" -> if (outlined) R.drawable.ic_app_cart_outlined else R.drawable.ic_app_cart_solid
            "restaurant" -> if (outlined) R.drawable.ic_app_restaurant_outlined else R.drawable.ic_app_restaurant_solid
            "medical" -> if (outlined) R.drawable.ic_app_medical_outlined else R.drawable.ic_app_medical_solid
            "fitness" -> if (outlined) R.drawable.ic_app_fitness_outlined else R.drawable.ic_app_fitness_solid
            // WORK (事務)
            "work" -> if (outlined) R.drawable.ic_app_work_outlined else R.drawable.ic_app_work_solid
            "folder" -> if (outlined) R.drawable.ic_app_folder_outlined else R.drawable.ic_app_folder_solid
            "lightbulb" -> if (outlined) R.drawable.ic_app_lightbulb_outlined else R.drawable.ic_app_lightbulb_solid
            "school" -> if (outlined) R.drawable.ic_app_school_outlined else R.drawable.ic_app_school_solid
            "alarm" -> if (outlined) R.drawable.ic_app_alarm_outlined else R.drawable.ic_app_alarm_solid
            else -> null
        }
    }

    @DrawableRes
    fun defaultFallbackDrawableRes(outlined: Boolean = false): Int {
        return if (outlined) {
            R.drawable.ic_app_offer_outlined
        } else {
            R.drawable.ic_app_offer_solid
        }
    }

    @DrawableRes
    fun resolveDrawableResOrDefault(
        key: String?,
        outlined: Boolean = false,
        @DrawableRes fallbackResId: Int = defaultFallbackDrawableRes(outlined),
    ): Int {
        if (key.isNullOrBlank()) return fallbackResId
        return resolveDrawableRes(key = key, outlined = outlined) ?: fallbackResId
    }
}
