/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

enum class AppFont(val value: String) {
    SYSTEM("system"),
    GOOGLE_SANS("google_sans"),
    SANS_FLEX("sans_flex"),
    OUTFIT("outfit"),
    PLUS_JAKARTA_SANS("plus_jakarta_sans"),
    CUSTOM("custom");

    companion object {
        fun fromValue(value: String): AppFont =
            entries.firstOrNull { it.value == value } ?: SYSTEM
    }
}

enum class AppThemeMode(val value: String) {
    NOTHING("nothing"),
    NOTHING_LIGHT("nothing_light"),
    FOLLOW_SYSTEM("follow_system"),
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled"),
    MONOCHROME("monochrome"),
    MONOCHROME_OLED("monochrome_oled"),
    NOTYPE("notype");

    companion object {
        fun fromValue(value: String): AppThemeMode =
            entries.firstOrNull { it.value == value } ?: FOLLOW_SYSTEM
    }
}

/** Resolved user theming choices, provided above each composable root. */
@Immutable
data class ThemePreferences(
    val forceTheme: Boolean = false,
    val isDarkMode: Boolean = false,
    val amoledMode: Boolean = false,
    val themeColorSeed: String = THEME_SEED_SYSTEM,
    val useSystemFont: Boolean = false,
    val appFont: String = AppFont.SYSTEM.value,
    val customFontPath: String = "",
    val themeMode: String = AppThemeMode.LIGHT.value,
    val dynamicColor: Boolean = true,
    val inkTransitionEnabled: Boolean = true,
    val inkTransitionDurationMs: Int = 1500,
)

val LocalThemePreferences = compositionLocalOf { ThemePreferences() }
