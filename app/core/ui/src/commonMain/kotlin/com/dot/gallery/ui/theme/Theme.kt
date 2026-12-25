/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember

private val LocalGalleryDarkTheme = compositionLocalOf<Boolean?> { null }

/** Returns the effective theme, including explicit app and preview overrides. */
@Composable
fun isDarkTheme(): Boolean {
    LocalGalleryDarkTheme.current?.let { return it }
    val prefs = LocalThemePreferences.current
    val systemDarkTheme = isSystemInDarkTheme()
    return when (AppThemeMode.fromValue(prefs.themeMode)) {
        AppThemeMode.NOTHING -> true
        AppThemeMode.NOTHING_LIGHT, AppThemeMode.NOTYPE -> false
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK, AppThemeMode.AMOLED, AppThemeMode.MONOCHROME_OLED -> true
        AppThemeMode.MONOCHROME -> if (prefs.forceTheme) prefs.isDarkMode else systemDarkTheme
        AppThemeMode.FOLLOW_SYSTEM -> if (prefs.forceTheme) prefs.isDarkMode else systemDarkTheme
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    ignoreUserPreference: Boolean = false,
    content: @Composable () -> Unit
) {
    val prefs = LocalThemePreferences.current
    val mode = if (ignoreUserPreference) AppThemeMode.FOLLOW_SYSTEM else AppThemeMode.fromValue(prefs.themeMode)

    val isNothingTheme = !ignoreUserPreference && (mode == AppThemeMode.NOTHING || mode == AppThemeMode.NOTHING_LIGHT)
    val isNoTypeTheme = !ignoreUserPreference && mode == AppThemeMode.NOTYPE
    val isMonochrome = !ignoreUserPreference && (mode == AppThemeMode.MONOCHROME || mode == AppThemeMode.MONOCHROME_OLED)
    val forcedDarkTheme = when {
        ignoreUserPreference -> darkTheme
        mode == AppThemeMode.NOTHING -> true
        mode == AppThemeMode.NOTHING_LIGHT || mode == AppThemeMode.NOTYPE -> false
        mode == AppThemeMode.LIGHT -> false
        mode == AppThemeMode.DARK || mode == AppThemeMode.AMOLED || mode == AppThemeMode.MONOCHROME_OLED -> true
        prefs.forceTheme -> prefs.isDarkMode
        else -> darkTheme
    }
    val isAmoledMode = !ignoreUserPreference && (
        mode == AppThemeMode.AMOLED ||
            mode == AppThemeMode.MONOCHROME_OLED ||
            prefs.amoledMode
        )

    val effectiveDynamicColor = dynamicColor && (ignoreUserPreference || prefs.dynamicColor)
    val themeColorSeed = if (ignoreUserPreference) THEME_SEED_SYSTEM else prefs.themeColorSeed

    val dynamicScheme = if (effectiveDynamicColor && !isNothingTheme && !isNoTypeTheme && !isMonochrome) {
        platformDynamicColorScheme(forcedDarkTheme)
    } else {
        null
    }

    val colorScheme = remember(dynamicScheme, effectiveDynamicColor, forcedDarkTheme, isAmoledMode, themeColorSeed, isNothingTheme, isNoTypeTheme, isMonochrome) {
        when {
            isNothingTheme -> nothingColorScheme(forcedDarkTheme)
            isNoTypeTheme -> noTypeColorScheme()
            isMonochrome -> {
                val base = neutralColorScheme(forcedDarkTheme, isAmoledMode).toGrayscaleColorScheme()
                if (isAmoledMode && forcedDarkTheme) base.maybeAmoled(true) else base
            }
            effectiveDynamicColor && dynamicScheme != null && themeColorSeed == THEME_SEED_SYSTEM ->
                dynamicScheme.maybeAmoled(isAmoledMode && forcedDarkTheme)
            themeColorSeed == THEME_SEED_NEUTRAL ->
                neutralColorScheme(forcedDarkTheme, isAmoledMode)
            themeColorSeed != THEME_SEED_SYSTEM -> {
                val seedArgb = themeColorSeed.toLongOrNull(16)?.toInt() ?: seed.value.toInt()
                colorSchemeFromSeed(seedArgb, forcedDarkTheme, isAmoledMode)
            }
            dynamicScheme != null -> dynamicScheme.maybeAmoled(isAmoledMode && forcedDarkTheme)
            else -> if (forcedDarkTheme) DarkColors.maybeAmoled(isAmoledMode) else LightColors
        }
    }

    val nothingTokens = remember(forcedDarkTheme) {
        if (forcedDarkTheme) NothingDarkTokens else NothingLightTokens
    }

    val selectedFont = if (ignoreUserPreference) AppFont.SYSTEM else AppFont.fromValue(prefs.appFont)
    val customFontPath = if (ignoreUserPreference) "" else prefs.customFontPath
    val resolvedFont = resolveAppFontFamily(selectedFont, customFontPath)
    val dotMatrixFont = DotGothicFontFamily
    val interFont = InterFontFamily
    val monoFont = JetBrainsMonoFontFamily

    val specialEliteFont = SpecialEliteFontFamily
    val figtreeFont = FigtreeFontFamily

    val activeTypography = when {
        isNothingTheme && selectedFont == AppFont.SYSTEM -> remember(dotMatrixFont, interFont, monoFont) {
            buildNothingTypography(dotMatrixFont, interFont, monoFont)
        }
        isNoTypeTheme && selectedFont == AppFont.SYSTEM -> remember(specialEliteFont, figtreeFont) {
            buildNoTypeTypography(specialEliteFont, figtreeFont)
        }
        selectedFont == AppFont.SYSTEM -> SystemTypography
        else -> remember(resolvedFont) { buildExpressiveTypography(resolvedFont, resolvedFont) }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = Shapes,
        typography = activeTypography
    ) {
        CompositionLocalProvider(
            LocalGalleryDarkTheme provides forcedDarkTheme,
            LocalIsNothingTheme provides isNothingTheme,
            LocalNothingTokens provides nothingTokens,
            LocalOverscrollFactory provides null,
            content = content
        )
    }
}
