package com.example.totalcheck.data.theme

/**
 * TotalCheck 原生 Curated 深色（OLED 層次深色）與淺色（戶外高可視暖白）純 ARGB 色票常數。
 * 本檔不含任何 Compose 或 Android Framework 依賴，供資料層、桌面小工具與 UI 主題共用單一真相來源。
 */
object CorePaletteArgb {
    // Curated Palette: Dark Mode (OLED 層次深色)
    const val DARK_SURFACE: Int = 0xFF0E1116.toInt()
    const val DARK_SURFACE_CONTAINER_LOW: Int = 0xFF12161C.toInt()
    const val DARK_SURFACE_CONTAINER: Int = 0xFF161B23.toInt()
    const val DARK_SURFACE_CONTAINER_HIGH: Int = 0xFF1C222B.toInt()
    const val DARK_SURFACE_CONTAINER_HIGHEST: Int = 0xFF252D38.toInt()

    const val DARK_PRIMARY: Int = 0xFF38BDF8.toInt()               // 電光青主強調色
    const val DARK_ON_PRIMARY: Int = 0xFF052433.toInt()
    const val DARK_PRIMARY_CONTAINER: Int = 0xFF0C4A6E.toInt()
    const val DARK_ON_PRIMARY_CONTAINER: Int = 0xFFE0F2FE.toInt()

    const val DARK_TERTIARY: Int = 0xFFF59E0B.toInt()              // 琥珀橘（待備飽和標籤與數量警示）
    const val DARK_ON_TERTIARY: Int = 0xFF2B1800.toInt()
    const val DARK_TERTIARY_CONTAINER: Int = 0xFF452A00.toInt()
    const val DARK_ON_TERTIARY_CONTAINER: Int = 0xFFFEF3C7.toInt()

    const val DARK_ON_SURFACE: Int = 0xFFF1F5F9.toInt()
    const val DARK_ON_SURFACE_VARIANT: Int = 0xFF94A3B8.toInt()
    const val DARK_OUTLINE: Int = 0xFF475569.toInt()
    const val DARK_OUTLINE_VARIANT: Int = 0xFF2A323E.toInt()

    // Curated Palette: Light Mode (戶外高可視暖白)
    const val LIGHT_SURFACE: Int = 0xFFF8FAFC.toInt()
    const val LIGHT_SURFACE_CONTAINER_LOW: Int = 0xFFF1F5F9.toInt()
    const val LIGHT_SURFACE_CONTAINER: Int = 0xFFEFF4F9.toInt()
    const val LIGHT_SURFACE_CONTAINER_HIGH: Int = 0xFFFFFFFF.toInt()
    const val LIGHT_SURFACE_CONTAINER_HIGHEST: Int = 0xFFE2E8F0.toInt()

    const val LIGHT_PRIMARY: Int = 0xFF0284C7.toInt()              // 戶外高對比電光青
    const val LIGHT_ON_PRIMARY: Int = 0xFFFFFFFF.toInt()
    const val LIGHT_PRIMARY_CONTAINER: Int = 0xFFE0F2FE.toInt()
    const val LIGHT_ON_PRIMARY_CONTAINER: Int = 0xFF0C4A6E.toInt()

    const val LIGHT_TERTIARY: Int = 0xFFD97706.toInt()             // 戶外高對比琥珀橘
    const val LIGHT_ON_TERTIARY: Int = 0xFFFFFFFF.toInt()
    const val LIGHT_TERTIARY_CONTAINER: Int = 0xFFFEF3C7.toInt()
    const val LIGHT_ON_TERTIARY_CONTAINER: Int = 0xFF78350F.toInt()

    const val LIGHT_ON_SURFACE: Int = 0xFF0F172A.toInt()
    const val LIGHT_ON_SURFACE_VARIANT: Int = 0xFF475569.toInt()
    const val LIGHT_OUTLINE: Int = 0xFF94A3B8.toInt()
    const val LIGHT_OUTLINE_VARIANT: Int = 0xFFE2E8F0.toInt()

    // Error Container Contrast Tokens (Material 3 error90 / error10)
    const val DARK_ON_ERROR_CONTAINER: Int = 0xFFFFDAD6.toInt()
    const val LIGHT_ON_ERROR_CONTAINER: Int = 0xFF410E0B.toInt()
}
