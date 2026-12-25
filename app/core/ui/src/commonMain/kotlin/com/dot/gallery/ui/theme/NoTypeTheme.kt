/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Editorial paper-and-ink color tokens extracted from DESIGN.md / notype-main.
 */
object NoTypeTokens {
    val Paper = Color(0xFFECE7DC)
    val PaperLight = Color(0xFFF5F2E8)
    val PaperPanel = Color(0xFFE2DCCF)
    val PaperMuted = Color(0xFFDED6C5)
    val Ink = Color(0xFF2A2825)
    val SoftInk = Color(0xFF6B6458)
    val FjordGreen = Color(0xFF034F46)
    val LacquerGreen = Color(0xFF162F2B)
    val Plum = Color(0xFF5E224A)
    val CrimsonError = Color(0xFF9C241E)
    val Line = Color(0x242A2825)
}

fun noTypeColorScheme(): ColorScheme = lightColorScheme(
    primary = NoTypeTokens.FjordGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E5E1),
    onPrimaryContainer = NoTypeTokens.FjordGreen,
    inversePrimary = Color(0xFF4FB3A2),
    secondary = NoTypeTokens.LacquerGreen,
    onSecondary = Color.White,
    secondaryContainer = NoTypeTokens.PaperMuted,
    onSecondaryContainer = NoTypeTokens.Ink,
    tertiary = NoTypeTokens.Plum,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF4DCE2),
    onTertiaryContainer = NoTypeTokens.Plum,
    background = NoTypeTokens.Paper,
    onBackground = NoTypeTokens.Ink,
    surface = NoTypeTokens.Paper,
    onSurface = NoTypeTokens.Ink,
    surfaceVariant = NoTypeTokens.PaperPanel,
    onSurfaceVariant = NoTypeTokens.SoftInk,
    surfaceTint = Color.Transparent,
    inverseSurface = NoTypeTokens.Ink,
    inverseOnSurface = NoTypeTokens.Paper,
    error = NoTypeTokens.CrimsonError,
    onError = Color.White,
    errorContainer = Color(0xFFF6D9D7),
    onErrorContainer = NoTypeTokens.CrimsonError,
    outline = Color(0x452A2825),
    outlineVariant = NoTypeTokens.Line,
    scrim = Color(0x732A2825),
    surfaceBright = NoTypeTokens.PaperLight,
    surfaceDim = NoTypeTokens.PaperMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = NoTypeTokens.PaperLight,
    surfaceContainer = NoTypeTokens.Paper,
    surfaceContainerHigh = NoTypeTokens.PaperPanel,
    surfaceContainerHighest = NoTypeTokens.PaperMuted,
)

fun buildNoTypeTypography(
    specialElite: FontFamily,
    figtree: FontFamily,
): Typography = Typography(
    displayLarge = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 54.sp, lineHeight = 60.sp, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-0.3).sp),
    displaySmall = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 34.sp, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = specialElite, fontWeight = FontWeight.Normal, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = figtree, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = figtree, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = figtree, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = figtree, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = figtree, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = figtree, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = figtree, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = figtree, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp),
)
