package com.example.totalcheck.data.widget

import android.content.Context
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.example.totalcheck.R
import com.example.totalcheck.data.preferences.ThemeConfig
import com.example.totalcheck.data.theme.CorePaletteArgb
import com.example.totalcheck.data.theme.ThemeColorMath

enum class WidgetThemeVariant {
    CURATED_DARK,
    CURATED_LIGHT,
    DYNAMIC_DARK,
    DYNAMIC_LIGHT,
}

data class WidgetThemeStyle(
    val variant: WidgetThemeVariant,
    val hasCustomColors: Boolean = false,
    @DrawableRes val containerBgRes: Int,
    @DrawableRes val tileUncheckedBgRes: Int,
    @DrawableRes val tileCheckedBgRes: Int,
    @DrawableRes val tileAutoRestoreUncheckedBgRes: Int,
    @DrawableRes val tileAutoRestoreCheckedBgRes: Int,
    @DrawableRes val dotIconRes: Int,
    @DrawableRes val autoRestoreDotIconRes: Int,
    @DrawableRes val checkIconRes: Int,
    @DrawableRes val reminderBellIconRes: Int,
    @DrawableRes val reminderBellMutedIconRes: Int,
    @DrawableRes val tagSolidIconRes: Int,
    @DrawableRes val tagOutlineIconRes: Int,
    @DrawableRes val buttonPillBgRes: Int,
    @DrawableRes val primaryPillBgRes: Int,
    @DrawableRes val tertiaryPillBgRes: Int,
    @DrawableRes val surfacePillBgRes: Int,
    @DrawableRes val errorPillBgRes: Int,
    @ColorInt val textPrimary: Int,
    @ColorInt val textMuted: Int,
    @ColorInt val accentPrimary: Int,
    @ColorInt val accentTertiary: Int,
    @ColorInt val primaryContainer: Int,
    @ColorInt val onPrimaryContainer: Int,
    @ColorInt val tertiaryContainer: Int,
    @ColorInt val onTertiary: Int,
    @ColorInt val onErrorContainer: Int,
)

private const val CURATED_ON_ERROR_DARK_CONTAINER = 0xFFFFDAD6.toInt()
private const val CURATED_ON_ERROR_LIGHT_CONTAINER = 0xFF410E0B.toInt()

fun resolveWidgetStyle(
    context: Context,
    themeConfig: ThemeConfig,
): WidgetThemeStyle {
    if (themeConfig.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (themeConfig.isDarkMode) {
            WidgetThemeStyle(
                variant = WidgetThemeVariant.DYNAMIC_DARK,
                containerBgRes = R.drawable.widget_bg_dynamic_dark,
                tileUncheckedBgRes = R.drawable.widget_tile_unchecked_dynamic_dark,
                tileCheckedBgRes = R.drawable.widget_tile_checked_dynamic_dark,
                tileAutoRestoreUncheckedBgRes = R.drawable.widget_tile_auto_restore_unchecked_dynamic_dark,
                tileAutoRestoreCheckedBgRes = R.drawable.widget_tile_auto_restore_checked_dynamic_dark,
                dotIconRes = R.drawable.widget_ic_dot_dynamic_dark,
                autoRestoreDotIconRes = R.drawable.widget_ic_dot_auto_restore_dynamic_dark,
                checkIconRes = R.drawable.widget_ic_check_dynamic_dark,
                reminderBellIconRes = R.drawable.widget_ic_bell_dynamic_dark,
                reminderBellMutedIconRes = R.drawable.widget_ic_bell_muted_dark,
                tagSolidIconRes = R.drawable.widget_ic_tag_solid_dark,
                tagOutlineIconRes = R.drawable.widget_ic_tag_outline_dark,
                buttonPillBgRes = R.drawable.widget_pill_btn_dynamic_dark,
                primaryPillBgRes = R.drawable.widget_pill_primary_dynamic_dark,
                tertiaryPillBgRes = R.drawable.widget_pill_tertiary_dynamic_dark,
                surfacePillBgRes = R.drawable.widget_pill_surface_dynamic_dark,
                errorPillBgRes = R.drawable.widget_pill_error_dark,
                textPrimary = ContextCompat.getColor(context, android.R.color.system_neutral1_100),
                textMuted = ContextCompat.getColor(context, android.R.color.system_neutral2_200),
                accentPrimary = ContextCompat.getColor(context, android.R.color.system_accent1_200),
                accentTertiary = ContextCompat.getColor(context, android.R.color.system_accent3_200),
                primaryContainer = ContextCompat.getColor(context, android.R.color.system_accent1_700),
                onPrimaryContainer = ContextCompat.getColor(context, android.R.color.system_accent1_100),
                tertiaryContainer = ContextCompat.getColor(context, android.R.color.system_accent3_700),
                onTertiary = ContextCompat.getColor(context, android.R.color.system_accent3_800),
                onErrorContainer = CURATED_ON_ERROR_DARK_CONTAINER,
            )
        } else {
            WidgetThemeStyle(
                variant = WidgetThemeVariant.DYNAMIC_LIGHT,
                containerBgRes = R.drawable.widget_bg_dynamic_light,
                tileUncheckedBgRes = R.drawable.widget_tile_unchecked_dynamic_light,
                tileCheckedBgRes = R.drawable.widget_tile_checked_dynamic_light,
                tileAutoRestoreUncheckedBgRes = R.drawable.widget_tile_auto_restore_unchecked_dynamic_light,
                tileAutoRestoreCheckedBgRes = R.drawable.widget_tile_auto_restore_checked_dynamic_light,
                dotIconRes = R.drawable.widget_ic_dot_dynamic_light,
                autoRestoreDotIconRes = R.drawable.widget_ic_dot_auto_restore_dynamic_light,
                checkIconRes = R.drawable.widget_ic_check_dynamic_light,
                reminderBellIconRes = R.drawable.widget_ic_bell_dynamic_light,
                reminderBellMutedIconRes = R.drawable.widget_ic_bell_muted_light,
                tagSolidIconRes = R.drawable.widget_ic_tag_solid_light,
                tagOutlineIconRes = R.drawable.widget_ic_tag_outline_light,
                buttonPillBgRes = R.drawable.widget_pill_btn_dynamic_light,
                primaryPillBgRes = R.drawable.widget_pill_primary_dynamic_light,
                tertiaryPillBgRes = R.drawable.widget_pill_tertiary_dynamic_light,
                surfacePillBgRes = R.drawable.widget_pill_surface_dynamic_light,
                errorPillBgRes = R.drawable.widget_pill_error_light,
                textPrimary = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                textMuted = ContextCompat.getColor(context, android.R.color.system_neutral2_700),
                accentPrimary = ContextCompat.getColor(context, android.R.color.system_accent1_600),
                accentTertiary = ContextCompat.getColor(context, android.R.color.system_accent3_600),
                primaryContainer = ContextCompat.getColor(context, android.R.color.system_accent1_100),
                onPrimaryContainer = ContextCompat.getColor(context, android.R.color.system_accent1_900),
                tertiaryContainer = ContextCompat.getColor(context, android.R.color.system_accent3_100),
                onTertiary = ContextCompat.getColor(context, android.R.color.system_accent3_0),
                onErrorContainer = CURATED_ON_ERROR_LIGHT_CONTAINER,
            )
        }
    }

    val hasCustom = themeConfig.hasCustomColors
    val customPrimary = themeConfig.customPrimaryArgb?.let {
        ThemeColorMath.deriveAccentPalette(it, darkTheme = themeConfig.isDarkMode)
    }
    val customTertiary = themeConfig.customTertiaryArgb?.let {
        ThemeColorMath.deriveAccentPalette(it, darkTheme = themeConfig.isDarkMode)
    }
    val hasCustomPrimary = themeConfig.customPrimaryArgb != null

    return if (themeConfig.isDarkMode) {
        WidgetThemeStyle(
            variant = WidgetThemeVariant.CURATED_DARK,
            hasCustomColors = hasCustom,
            containerBgRes = R.drawable.widget_bg_curated_dark,
            tileUncheckedBgRes = R.drawable.widget_tile_unchecked_dark,
            tileCheckedBgRes = R.drawable.widget_tile_checked_dark,
            tileAutoRestoreUncheckedBgRes = if (hasCustomPrimary) {
                R.drawable.widget_tile_unchecked_dark
            } else {
                R.drawable.widget_tile_auto_restore_unchecked_dark
            },
            tileAutoRestoreCheckedBgRes = if (hasCustomPrimary) {
                R.drawable.widget_tile_checked_dark
            } else {
                R.drawable.widget_tile_auto_restore_checked_dark
            },
            dotIconRes = R.drawable.widget_ic_dot_curated_dark,
            autoRestoreDotIconRes = R.drawable.widget_ic_dot_auto_restore_curated_dark,
            checkIconRes = R.drawable.widget_ic_check_curated_dark,
            reminderBellIconRes = R.drawable.widget_ic_bell_curated_dark,
            reminderBellMutedIconRes = R.drawable.widget_ic_bell_muted_dark,
            tagSolidIconRes = R.drawable.widget_ic_tag_solid_dark,
            tagOutlineIconRes = R.drawable.widget_ic_tag_outline_dark,
            buttonPillBgRes = R.drawable.widget_pill_btn_dark,
            primaryPillBgRes = R.drawable.widget_pill_primary_dark,
            tertiaryPillBgRes = R.drawable.widget_pill_tertiary_dark,
            surfacePillBgRes = R.drawable.widget_pill_surface_dark,
            errorPillBgRes = R.drawable.widget_pill_error_dark,
            textPrimary = CorePaletteArgb.DARK_ON_SURFACE,
            textMuted = CorePaletteArgb.DARK_ON_SURFACE_VARIANT,
            accentPrimary = customPrimary?.accent ?: CorePaletteArgb.DARK_PRIMARY,
            accentTertiary = customTertiary?.accent ?: CorePaletteArgb.DARK_TERTIARY,
            primaryContainer = customPrimary?.container ?: CorePaletteArgb.DARK_PRIMARY_CONTAINER,
            onPrimaryContainer = customPrimary?.onContainer ?: CorePaletteArgb.DARK_ON_PRIMARY_CONTAINER,
            tertiaryContainer = customTertiary?.container ?: CorePaletteArgb.DARK_TERTIARY_CONTAINER,
            onTertiary = customTertiary?.onAccent ?: CorePaletteArgb.DARK_ON_TERTIARY,
            onErrorContainer = CURATED_ON_ERROR_DARK_CONTAINER,
        )
    } else {
        WidgetThemeStyle(
            variant = WidgetThemeVariant.CURATED_LIGHT,
            hasCustomColors = hasCustom,
            containerBgRes = R.drawable.widget_bg_curated_light,
            tileUncheckedBgRes = R.drawable.widget_tile_unchecked_light,
            tileCheckedBgRes = R.drawable.widget_tile_checked_light,
            tileAutoRestoreUncheckedBgRes = if (hasCustomPrimary) {
                R.drawable.widget_tile_unchecked_light
            } else {
                R.drawable.widget_tile_auto_restore_unchecked_light
            },
            tileAutoRestoreCheckedBgRes = if (hasCustomPrimary) {
                R.drawable.widget_tile_checked_light
            } else {
                R.drawable.widget_tile_auto_restore_checked_light
            },
            dotIconRes = R.drawable.widget_ic_dot_curated_light,
            autoRestoreDotIconRes = R.drawable.widget_ic_dot_auto_restore_curated_light,
            checkIconRes = R.drawable.widget_ic_check_curated_light,
            reminderBellIconRes = R.drawable.widget_ic_bell_curated_light,
            reminderBellMutedIconRes = R.drawable.widget_ic_bell_muted_light,
            tagSolidIconRes = R.drawable.widget_ic_tag_solid_light,
            tagOutlineIconRes = R.drawable.widget_ic_tag_outline_light,
            buttonPillBgRes = R.drawable.widget_pill_btn_light,
            primaryPillBgRes = R.drawable.widget_pill_primary_light,
            tertiaryPillBgRes = R.drawable.widget_pill_tertiary_light,
            surfacePillBgRes = R.drawable.widget_pill_surface_light,
            errorPillBgRes = R.drawable.widget_pill_error_light,
            textPrimary = CorePaletteArgb.LIGHT_ON_SURFACE,
            textMuted = CorePaletteArgb.LIGHT_ON_SURFACE_VARIANT,
            accentPrimary = customPrimary?.accent ?: CorePaletteArgb.LIGHT_PRIMARY,
            accentTertiary = customTertiary?.accent ?: CorePaletteArgb.LIGHT_TERTIARY,
            primaryContainer = customPrimary?.container ?: CorePaletteArgb.LIGHT_PRIMARY_CONTAINER,
            onPrimaryContainer = customPrimary?.onContainer ?: CorePaletteArgb.LIGHT_ON_PRIMARY_CONTAINER,
            tertiaryContainer = customTertiary?.container ?: CorePaletteArgb.LIGHT_TERTIARY_CONTAINER,
            onTertiary = customTertiary?.onAccent ?: CorePaletteArgb.LIGHT_ON_TERTIARY,
            onErrorContainer = CURATED_ON_ERROR_LIGHT_CONTAINER,
        )
    }
}
