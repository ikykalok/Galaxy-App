/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.dot.gallery.core.ui.generated.resources.Res
import com.dot.gallery.core.ui.generated.resources.caveat
import com.dot.gallery.core.ui.generated.resources.dot_gothic_16
import com.dot.gallery.core.ui.generated.resources.eb_garamond
import com.dot.gallery.core.ui.generated.resources.figtree
import com.dot.gallery.core.ui.generated.resources.google_sans_bold
import com.dot.gallery.core.ui.generated.resources.google_sans_bold_italic
import com.dot.gallery.core.ui.generated.resources.google_sans_flex
import com.dot.gallery.core.ui.generated.resources.google_sans_italic
import com.dot.gallery.core.ui.generated.resources.google_sans_medium
import com.dot.gallery.core.ui.generated.resources.google_sans_medium_italic
import com.dot.gallery.core.ui.generated.resources.google_sans_regular
import com.dot.gallery.core.ui.generated.resources.google_sans_semibold
import com.dot.gallery.core.ui.generated.resources.inter
import com.dot.gallery.core.ui.generated.resources.jetbrains_mono
import com.dot.gallery.core.ui.generated.resources.outfit
import com.dot.gallery.core.ui.generated.resources.plus_jakarta_sans
import com.dot.gallery.core.ui.generated.resources.sans_flex
import com.dot.gallery.core.ui.generated.resources.special_elite
import org.jetbrains.compose.resources.Font

val GoogleSansFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(Res.font.google_sans_regular, FontWeight.Normal),
        Font(Res.font.google_sans_italic, FontWeight.Normal, FontStyle.Italic),
        Font(Res.font.google_sans_medium, FontWeight.Medium),
        Font(Res.font.google_sans_medium_italic, FontWeight.Medium, FontStyle.Italic),
        Font(Res.font.google_sans_semibold, FontWeight.SemiBold),
        Font(Res.font.google_sans_bold, FontWeight.Bold),
        Font(Res.font.google_sans_bold_italic, FontWeight.Bold, FontStyle.Italic),
    )

@OptIn(ExperimentalTextApi::class)
val GoogleSansExpressiveFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(
            resource = Res.font.google_sans_flex,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
        Font(
            resource = Res.font.google_sans_flex,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(500),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
        Font(
            resource = Res.font.google_sans_flex,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(700),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
    )

@OptIn(ExperimentalTextApi::class)
val SansFlexFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(
            resource = Res.font.sans_flex,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(400),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
        Font(
            resource = Res.font.sans_flex,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(500),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
        Font(
            resource = Res.font.sans_flex,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(700),
                FontVariation.width(100f),
                FontVariation.Setting("ROND", 100f),
            ),
        ),
    )

@OptIn(ExperimentalTextApi::class)
val OutfitFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(
            resource = Res.font.outfit,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            resource = Res.font.outfit,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            resource = Res.font.outfit,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )

@OptIn(ExperimentalTextApi::class)
val PlusJakartaSansFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(
            resource = Res.font.plus_jakarta_sans,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            resource = Res.font.plus_jakarta_sans,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            resource = Res.font.plus_jakarta_sans,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )

val DotGothicFontFamily: FontFamily
    @Composable
    get() = FontFamily(Font(Res.font.dot_gothic_16, FontWeight.Normal))

val SpecialEliteFontFamily: FontFamily
    @Composable
    get() = FontFamily(Font(Res.font.special_elite, FontWeight.Normal))

val FigtreeFontFamily: FontFamily
    @Composable
    get() = FontFamily(Font(Res.font.figtree, FontWeight.Normal))

val CaveatFontFamily: FontFamily
    @Composable
    get() = FontFamily(Font(Res.font.caveat, FontWeight.Normal))

val EBGaramondFontFamily: FontFamily
    @Composable
    get() = FontFamily(Font(Res.font.eb_garamond, FontWeight.Normal))

@OptIn(ExperimentalTextApi::class)
val InterFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(Res.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(Res.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(Res.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(Res.font.inter, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

@OptIn(ExperimentalTextApi::class)
val JetBrainsMonoFontFamily: FontFamily
    @Composable
    get() = FontFamily(
        Font(Res.font.jetbrains_mono, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(Res.font.jetbrains_mono, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(Res.font.jetbrains_mono, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )

@Composable
fun resolveAppFontFamily(appFont: AppFont, customFontPath: String): FontFamily {
    val googleSans = GoogleSansExpressiveFontFamily
    val sansFlex = SansFlexFontFamily
    val outfit = OutfitFontFamily
    val jakarta = PlusJakartaSansFontFamily
    return remember(appFont, customFontPath, googleSans, sansFlex, outfit, jakarta) {
        when (appFont) {
            AppFont.SYSTEM -> FontFamily.Default
            AppFont.GOOGLE_SANS -> googleSans
            AppFont.SANS_FLEX -> sansFlex
            AppFont.OUTFIT -> outfit
            AppFont.PLUS_JAKARTA_SANS -> jakarta
            AppFont.CUSTOM -> loadCustomFontFamily(customFontPath) ?: FontFamily.Default
        }
    }
}

fun buildExpressiveTypography(brandFont: FontFamily, plainFont: FontFamily = brandFont): Typography =
    Typography(
        displayLarge = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 57.sp, lineHeight = 64.sp, letterSpacing = (-0.25).sp),
        displayMedium = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 45.sp, lineHeight = 52.sp, letterSpacing = 0.sp),
        displaySmall = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = 0.sp),
        headlineLarge = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 32.sp, lineHeight = 40.sp, letterSpacing = 0.sp),
        headlineMedium = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 36.sp, letterSpacing = 0.sp),
        headlineSmall = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 32.sp, letterSpacing = 0.sp),
        titleLarge = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Normal, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = 0.sp),
        titleMedium = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
        titleSmall = TextStyle(fontFamily = brandFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
        bodyLarge = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.5.sp),
        bodyMedium = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp),
        bodySmall = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
        labelLarge = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
        labelMedium = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
        labelSmall = TextStyle(fontFamily = plainFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    )

private val defaultTypography = Typography()

val Typography: Typography
    @Composable
    get() = Typography(
        displayLarge = defaultTypography.displayLarge.copy(fontFamily = GoogleSansFontFamily),
        displayMedium = defaultTypography.displayMedium.copy(fontFamily = GoogleSansFontFamily),
        displaySmall = defaultTypography.displaySmall.copy(fontFamily = GoogleSansFontFamily),
        headlineLarge = defaultTypography.headlineLarge.copy(fontFamily = GoogleSansFontFamily),
        headlineMedium = defaultTypography.headlineMedium.copy(fontFamily = GoogleSansFontFamily),
        headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = GoogleSansFontFamily),
        titleLarge = defaultTypography.titleLarge.copy(fontFamily = GoogleSansFontFamily),
        titleMedium = defaultTypography.titleMedium.copy(fontFamily = GoogleSansFontFamily),
        titleSmall = defaultTypography.titleSmall.copy(fontFamily = GoogleSansFontFamily),
        bodyLarge = defaultTypography.bodyLarge.copy(fontFamily = GoogleSansFontFamily),
        bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = GoogleSansFontFamily),
        bodySmall = defaultTypography.bodySmall.copy(fontFamily = GoogleSansFontFamily),
        labelLarge = defaultTypography.labelLarge.copy(fontFamily = GoogleSansFontFamily),
        labelMedium = defaultTypography.labelMedium.copy(fontFamily = GoogleSansFontFamily),
        labelSmall = defaultTypography.labelSmall.copy(fontFamily = GoogleSansFontFamily),
    )

val SystemTypography = Typography()
