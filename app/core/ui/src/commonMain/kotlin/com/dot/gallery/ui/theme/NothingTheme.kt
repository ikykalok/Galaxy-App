/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val NothingRed = Color(0xFFD71921)

@Immutable
data class NothingTokens(
    val isDark: Boolean,
    val canvas: Color,
    val surface1: Color,
    val surface2: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentRed: Color = NothingRed,
    val cardRadius: Dp = 22.dp,
    val borderWidth: Dp = 1.dp,
)

val NothingDarkTokens = NothingTokens(
    isDark = true,
    canvas = Color(0xFF000000),
    surface1 = Color(0xFF111111),
    surface2 = Color(0xFF1C1C1E),
    border = Color(0xFF2A2A2D),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF8E8E93),
    textMuted = Color(0xFF48484A),
)

val NothingLightTokens = NothingTokens(
    isDark = false,
    canvas = Color(0xFFF4F4F4),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFE8E8EA),
    border = Color(0xFFD4D4D8),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF636366),
    textMuted = Color(0xFFAEAEB2),
)

val LocalIsNothingTheme = staticCompositionLocalOf { false }
val LocalNothingTokens = staticCompositionLocalOf { NothingDarkTokens }

val MaterialTheme.isNothingTheme: Boolean
    @Composable @ReadOnlyComposable get() = LocalIsNothingTheme.current

val MaterialTheme.nothing: NothingTokens
    @Composable @ReadOnlyComposable get() = LocalNothingTokens.current

fun nothingColorScheme(darkTheme: Boolean): ColorScheme {
    val t = if (darkTheme) NothingDarkTokens else NothingLightTokens
    return if (darkTheme) {
        darkColorScheme(
            primary = t.textPrimary,
            onPrimary = t.canvas,
            primaryContainer = t.surface2,
            onPrimaryContainer = t.textPrimary,
            inversePrimary = t.canvas,
            secondary = t.textSecondary,
            onSecondary = t.canvas,
            secondaryContainer = t.surface2,
            onSecondaryContainer = t.textPrimary,
            tertiary = NothingRed,
            onTertiary = Color.White,
            tertiaryContainer = NothingRed.copy(alpha = 0.16f),
            onTertiaryContainer = NothingRed,
            background = t.canvas,
            onBackground = t.textPrimary,
            surface = t.canvas,
            onSurface = t.textPrimary,
            surfaceVariant = t.surface2,
            onSurfaceVariant = t.textSecondary,
            surfaceTint = Color.Transparent,
            inverseSurface = t.textPrimary,
            inverseOnSurface = t.canvas,
            error = NothingRed,
            onError = Color.White,
            errorContainer = NothingRed.copy(alpha = 0.18f),
            onErrorContainer = NothingRed,
            outline = t.border,
            outlineVariant = t.border,
            scrim = Color.Black.copy(alpha = 0.72f),
            surfaceBright = t.surface2,
            surfaceDim = t.canvas,
            surfaceContainerLowest = t.canvas,
            surfaceContainerLow = t.surface1,
            surfaceContainer = t.surface1,
            surfaceContainerHigh = t.surface2,
            surfaceContainerHighest = t.surface2,
        )
    } else {
        lightColorScheme(
            primary = t.textPrimary,
            onPrimary = t.surface1,
            primaryContainer = t.surface2,
            onPrimaryContainer = t.textPrimary,
            inversePrimary = t.surface1,
            secondary = t.textSecondary,
            onSecondary = t.surface1,
            secondaryContainer = t.surface2,
            onSecondaryContainer = t.textPrimary,
            tertiary = NothingRed,
            onTertiary = Color.White,
            tertiaryContainer = NothingRed.copy(alpha = 0.12f),
            onTertiaryContainer = NothingRed,
            background = t.canvas,
            onBackground = t.textPrimary,
            surface = t.canvas,
            onSurface = t.textPrimary,
            surfaceVariant = t.surface2,
            onSurfaceVariant = t.textSecondary,
            surfaceTint = Color.Transparent,
            inverseSurface = t.textPrimary,
            inverseOnSurface = t.surface1,
            error = NothingRed,
            onError = Color.White,
            errorContainer = NothingRed.copy(alpha = 0.14f),
            onErrorContainer = NothingRed,
            outline = t.border,
            outlineVariant = t.border,
            scrim = Color.Black.copy(alpha = 0.45f),
            surfaceBright = t.surface1,
            surfaceDim = t.surface2,
            surfaceContainerLowest = t.surface1,
            surfaceContainerLow = t.surface1,
            surfaceContainer = t.surface1,
            surfaceContainerHigh = t.surface2,
            surfaceContainerHighest = t.surface2,
        )
    }
}

fun buildNothingTypography(
    dotMatrix: FontFamily,
    sans: FontFamily,
    mono: FontFamily,
): Typography = Typography(
    displayLarge = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 44.sp, lineHeight = 50.sp, letterSpacing = 0.06.em),
    displayMedium = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = 0.07.em),
    displaySmall = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = 0.08.em),
    headlineLarge = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = 0.07.em),
    headlineMedium = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.07.em),
    headlineSmall = TextStyle(fontFamily = dotMatrix, fontWeight = FontWeight.Normal, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.06.em),
    titleLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = mono, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = mono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 16.sp),
)

private fun Color.toGrayscale(): Color {
    val luma = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    return Color(luma, luma, luma, alpha)
}

fun ColorScheme.toGrayscaleColorScheme(): ColorScheme = copy(
    primary = primary.toGrayscale(),
    onPrimary = onPrimary.toGrayscale(),
    primaryContainer = primaryContainer.toGrayscale(),
    onPrimaryContainer = onPrimaryContainer.toGrayscale(),
    inversePrimary = inversePrimary.toGrayscale(),
    secondary = secondary.toGrayscale(),
    onSecondary = onSecondary.toGrayscale(),
    secondaryContainer = secondaryContainer.toGrayscale(),
    onSecondaryContainer = onSecondaryContainer.toGrayscale(),
    tertiary = tertiary.toGrayscale(),
    onTertiary = onTertiary.toGrayscale(),
    tertiaryContainer = tertiaryContainer.toGrayscale(),
    onTertiaryContainer = onTertiaryContainer.toGrayscale(),
    background = background.toGrayscale(),
    onBackground = onBackground.toGrayscale(),
    surface = surface.toGrayscale(),
    onSurface = onSurface.toGrayscale(),
    surfaceVariant = surfaceVariant.toGrayscale(),
    onSurfaceVariant = onSurfaceVariant.toGrayscale(),
    surfaceTint = surfaceTint.toGrayscale(),
    inverseSurface = inverseSurface.toGrayscale(),
    inverseOnSurface = inverseOnSurface.toGrayscale(),
    error = error.toGrayscale(),
    onError = onError.toGrayscale(),
    errorContainer = errorContainer.toGrayscale(),
    onErrorContainer = onErrorContainer.toGrayscale(),
    outline = outline.toGrayscale(),
    outlineVariant = outlineVariant.toGrayscale(),
    scrim = scrim.toGrayscale(),
    surfaceBright = surfaceBright.toGrayscale(),
    surfaceDim = surfaceDim.toGrayscale(),
    surfaceContainer = surfaceContainer.toGrayscale(),
    surfaceContainerHigh = surfaceContainerHigh.toGrayscale(),
    surfaceContainerHighest = surfaceContainerHighest.toGrayscale(),
    surfaceContainerLow = surfaceContainerLow.toGrayscale(),
    surfaceContainerLowest = surfaceContainerLowest.toGrayscale(),
)
