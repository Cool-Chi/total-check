package com.example.totalcheck.ui.main.modal

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder as OutlinedFolder
import androidx.compose.material.icons.outlined.Home as OutlinedHome
import androidx.compose.material.icons.outlined.Lightbulb as OutlinedLightbulb
import androidx.compose.material.icons.outlined.LocalOffer as OutlinedLocalOffer
import androidx.compose.material.icons.outlined.Luggage as OutlinedLuggage
import androidx.compose.material.icons.outlined.MedicalServices as OutlinedMedicalServices
import androidx.compose.material.icons.outlined.OutlinedFlag
import androidx.compose.material.icons.outlined.ShoppingCart as OutlinedShoppingCart
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.totalcheck.data.model.TagScope

@Immutable
data class TagIconOption(
    val key: String,
    val solidIcon: ImageVector,
    val outlinedIcon: ImageVector
) {
    fun iconFor(scope: TagScope): ImageVector {
        return if (scope == TagScope.CHECKLIST) outlinedIcon else solidIcon
    }
}

object TagIconCatalog {
    // 精選 12 組實心（全域標籤）與空心（清單標籤）輪廓差異鮮明之圖示
    val PRESET_ICONS: List<TagIconOption> = listOf(
        TagIconOption(
            key = "star",
            solidIcon = Icons.Rounded.Star,
            outlinedIcon = Icons.Outlined.StarOutline
        ),
        TagIconOption(
            key = "favorite",
            solidIcon = Icons.Rounded.Favorite,
            outlinedIcon = Icons.Outlined.FavoriteBorder
        ),
        TagIconOption(
            key = "bookmark",
            solidIcon = Icons.Rounded.Bookmark,
            outlinedIcon = Icons.Outlined.BookmarkBorder
        ),
        TagIconOption(
            key = "flag",
            solidIcon = Icons.Rounded.Flag,
            outlinedIcon = Icons.Outlined.OutlinedFlag
        ),
        TagIconOption(
            key = "offer",
            solidIcon = Icons.Rounded.LocalOffer,
            outlinedIcon = Icons.Outlined.OutlinedLocalOffer
        ),
        TagIconOption(
            key = "work",
            solidIcon = Icons.Rounded.Work,
            outlinedIcon = Icons.Outlined.WorkOutline
        ),
        TagIconOption(
            key = "home",
            solidIcon = Icons.Rounded.Home,
            outlinedIcon = Icons.Outlined.OutlinedHome
        ),
        TagIconOption(
            key = "cart",
            solidIcon = Icons.Rounded.ShoppingCart,
            outlinedIcon = Icons.Outlined.OutlinedShoppingCart
        ),
        TagIconOption(
            key = "medical",
            solidIcon = Icons.Rounded.MedicalServices,
            outlinedIcon = Icons.Outlined.OutlinedMedicalServices
        ),
        TagIconOption(
            key = "lightbulb",
            solidIcon = Icons.Rounded.Lightbulb,
            outlinedIcon = Icons.Outlined.OutlinedLightbulb
        ),
        TagIconOption(
            key = "luggage",
            solidIcon = Icons.Rounded.Luggage,
            outlinedIcon = Icons.Outlined.OutlinedLuggage
        ),
        TagIconOption(
            key = "folder",
            solidIcon = Icons.Rounded.Folder,
            outlinedIcon = Icons.Outlined.OutlinedFolder
        )
    )

    // 舊版已移除之實空同形圖示鍵值相容映射，避免既有資料失去辨識度
    private val LEGACY_ICON_KEY_FALLBACK: Map<String, String> = mapOf(
        "bolt" to "star",
        "flight" to "luggage",
        "build" to "folder"
    )

    fun resolveTagIcon(
        iconKey: String,
        scope: TagScope = TagScope.GLOBAL
    ): ImageVector {
        val normalizedKey = LEGACY_ICON_KEY_FALLBACK[iconKey] ?: iconKey
        val option = PRESET_ICONS.firstOrNull { it.key == normalizedKey }
        return if (option != null) {
            option.iconFor(scope)
        } else if (scope == TagScope.CHECKLIST) {
            Icons.Outlined.OutlinedLocalOffer
        } else {
            Icons.Rounded.LocalOffer
        }
    }
}
