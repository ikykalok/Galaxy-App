package com.dot.gallery.app.presentation.settings.subsettings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dot.gallery.core.ui.settings.rememberPreference
import com.dot.gallery.domain.settings.SettingsKeys
import com.dot.gallery.ui.theme.AppThemeMode
import com.dot.gallery.ui.theme.DotGothicFontFamily
import com.dot.gallery.ui.theme.LocalInkTransitionController
import com.dot.gallery.ui.theme.NoTypeTokens
import com.dot.gallery.ui.theme.NothingDarkTokens
import com.dot.gallery.ui.theme.NothingLightTokens
import com.dot.gallery.ui.theme.NothingRed
import com.dot.gallery.ui.theme.SpecialEliteFontFamily
import com.dot.gallery.ui.theme.isNothingTheme
import com.dot.gallery.ui.theme.nothing
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeAndColoursScreen(
    navigateUp: () -> Unit,
) {
    var themeModeValue by rememberPreference(SettingsKeys.themeMode)
    var forceTheme by rememberPreference(SettingsKeys.forceTheme)
    var darkMode by rememberPreference(SettingsKeys.darkMode)
    var amoledMode by rememberPreference(SettingsKeys.amoledMode)
    var dynamicColor by rememberPreference(SettingsKeys.dynamicColor)
    var inkTransitionEnabled by rememberPreference(SettingsKeys.inkTransitionEnabled)
    var inkDurationMs by rememberPreference(SettingsKeys.inkTransitionDurationMs)

    val currentMode = AppThemeMode.fromValue(themeModeValue)
    val isNothing = MaterialTheme.isNothingTheme
    val tokens = MaterialTheme.nothing
    val inkController = LocalInkTransitionController.current
    val isDynamicLocked = isNothing ||
        currentMode == AppThemeMode.NOTYPE ||
        currentMode == AppThemeMode.MONOCHROME ||
        currentMode == AppThemeMode.MONOCHROME_OLED

    fun applyMode(mode: AppThemeMode) {
        themeModeValue = mode.value
        when (mode) {
            AppThemeMode.NOTHING -> {
                forceTheme = true
                darkMode = true
                amoledMode = true
            }
            AppThemeMode.NOTHING_LIGHT, AppThemeMode.NOTYPE -> {
                forceTheme = true
                darkMode = false
                amoledMode = false
            }
            AppThemeMode.FOLLOW_SYSTEM -> {
                forceTheme = false
                amoledMode = false
            }
            AppThemeMode.LIGHT -> {
                forceTheme = true
                darkMode = false
                amoledMode = false
            }
            AppThemeMode.DARK -> {
                forceTheme = true
                darkMode = true
                amoledMode = false
            }
            AppThemeMode.AMOLED -> {
                forceTheme = true
                darkMode = true
                amoledMode = true
            }
            AppThemeMode.MONOCHROME -> {
                forceTheme = false
                amoledMode = false
            }
            AppThemeMode.MONOCHROME_OLED -> {
                forceTheme = true
                darkMode = true
                amoledMode = true
            }
        }
    }

    fun selectModeWithInk(mode: AppThemeMode, tapInRoot: Offset) {
        if (currentMode == mode) return
        if (inkController != null) {
            inkController.trigger(tapInRoot) { applyMode(mode) }
        } else {
            applyMode(mode)
        }
    }

    Scaffold(
        containerColor = if (isNothing) tokens.canvas else MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isNothing) "THEME & COLOURS" else "Theme & Colours",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = navigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isNothing) tokens.canvas else Color.Transparent,
                    scrolledContainerColor = if (isNothing) tokens.canvas else MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "theme_mode") {
                Text(
                    text = "Theme Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
                )

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        NothingThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "NOTHING",
                            darkPreview = true,
                            isSelected = currentMode == AppThemeMode.NOTHING,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.NOTHING, pos) },
                        )
                        NothingThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "NOTHING LIGHT",
                            darkPreview = false,
                            isSelected = currentMode == AppThemeMode.NOTHING_LIGHT,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.NOTHING_LIGHT, pos) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Follow system",
                            icon = Icons.Rounded.BrightnessAuto,
                            isSelected = currentMode == AppThemeMode.FOLLOW_SYSTEM,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.FOLLOW_SYSTEM, pos) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Light",
                            icon = Icons.Rounded.LightMode,
                            isSelected = currentMode == AppThemeMode.LIGHT,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.LIGHT, pos) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Dark",
                            icon = Icons.Rounded.DarkMode,
                            isSelected = currentMode == AppThemeMode.DARK,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.DARK, pos) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "AMOLED",
                            icon = Icons.Rounded.Contrast,
                            isSelected = currentMode == AppThemeMode.AMOLED,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.AMOLED, pos) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Monochrome",
                            icon = Icons.Rounded.Tonality,
                            isSelected = currentMode == AppThemeMode.MONOCHROME,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.MONOCHROME, pos) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Monochrome OLED",
                            icon = Icons.Rounded.Tonality,
                            isSelected = currentMode == AppThemeMode.MONOCHROME_OLED,
                            onTap = { pos -> selectModeWithInk(AppThemeMode.MONOCHROME_OLED, pos) },
                        )
                    }

                    // Very last card: NoType Editorial theme
                    NoTypeThemeModeCard(
                        modifier = Modifier.fillMaxWidth(),
                        isSelected = currentMode == AppThemeMode.NOTYPE,
                        onTap = { pos -> selectModeWithInk(AppThemeMode.NOTYPE, pos) },
                    )
                }
            }

            item(key = "divider_1") {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
            }

            item(key = "colour_palette") {
                Text(
                    text = "Colour Palette",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
                )

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isDynamicLocked) 0.55f else 1f),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    elevation = CardDefaults.cardElevation(0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isDynamicLocked) { dynamicColor = !dynamicColor }
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "Dynamic",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (isDynamicLocked) {
                                    Text(
                                        text = "Locked for ${
                                            when (currentMode) {
                                                AppThemeMode.NOTYPE -> "NoType"
                                                AppThemeMode.NOTHING -> "NOTHING"
                                                AppThemeMode.NOTHING_LIGHT -> "NOTHING LIGHT"
                                                else -> "Monochrome"
                                            }
                                        }",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Switch(
                            checked = dynamicColor && !isDynamicLocked,
                            enabled = !isDynamicLocked,
                            onCheckedChange = { if (!isDynamicLocked) dynamicColor = it },
                        )
                    }
                }
            }

            item(key = "divider_2") {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                )
            }

            item(key = "ink_transition") {
                Text(
                    text = "Theme Transition",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    elevation = CardDefaults.cardElevation(0.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { inkTransitionEnabled = !inkTransitionEnabled },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Ink Transition",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Spread new themes like ink from your tap",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            SquashSwitch(
                                checked = inkTransitionEnabled,
                                onCheckedChange = { inkTransitionEnabled = it },
                            )
                        }

                        AnimatedVisibility(visible = inkTransitionEnabled) {
                            val clampedSec = (inkDurationMs.coerceIn(100, 5000) / 100f).roundToInt() / 10f
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Ink Speed",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = String.format("%.1fs", clampedSec),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = clampedSec,
                                    onValueChange = { v ->
                                        val snapped = ((v * 10f).roundToInt().coerceIn(1, 50)) * 100
                                        inkDurationMs = snapped
                                    },
                                    valueRange = 0.1f..5.0f,
                                    steps = 48,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "0.1s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "5.0s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoTypeThemeModeCard(
    modifier: Modifier = Modifier,
    isSelected: Boolean,
    onTap: (Offset) -> Unit,
) {
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.015f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "noTypeCardScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onGloballyPositioned { rootPos = it.positionInRoot() }
            .clip(RoundedCornerShape(22.dp))
            .background(NoTypeTokens.Paper)
            .border(
                width = if (isSelected) 2.5.dp else 1.dp,
                color = if (isSelected) NoTypeTokens.FjordGreen else NoTypeTokens.Line,
                shape = RoundedCornerShape(22.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures { localOffset ->
                    onTap(rootPos + localOffset)
                }
            }
            .padding(vertical = 20.dp, horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "NoType",
                    fontFamily = SpecialEliteFontFamily,
                    fontSize = 22.sp,
                    color = NoTypeTokens.Ink,
                )
                Text(
                    text = "Warm cream paper & fjord green ink",
                    style = MaterialTheme.typography.bodySmall,
                    color = NoTypeTokens.SoftInk,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(NoTypeTokens.FjordGreen)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFFCEB)))
                Text(
                    text = "PAPER",
                    fontFamily = SpecialEliteFontFamily,
                    fontSize = 11.sp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun NothingThemeModeCard(
    modifier: Modifier = Modifier,
    title: String,
    darkPreview: Boolean,
    isSelected: Boolean,
    onTap: (Offset) -> Unit,
) {
    val previewTokens = if (darkPreview) NothingDarkTokens else NothingLightTokens
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nothingCardScale",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onGloballyPositioned { rootPos = it.positionInRoot() }
            .clip(RoundedCornerShape(22.dp))
            .background(previewTokens.surface1)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) NothingRed else previewTokens.border,
                shape = RoundedCornerShape(22.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures { localOffset ->
                    onTap(rootPos + localOffset)
                }
            }
            .padding(vertical = 22.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(previewTokens.canvas)
                    .border(1.dp, previewTokens.border, CircleShape)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(NothingRed))
                Text(
                    text = "OS",
                    fontFamily = DotGothicFontFamily,
                    fontSize = 13.sp,
                    letterSpacing = 1.4.sp,
                    color = previewTokens.textPrimary,
                )
            }
            Text(
                text = title,
                fontFamily = DotGothicFontFamily,
                fontSize = 14.sp,
                letterSpacing = 1.2.sp,
                color = previewTokens.textPrimary,
            )
        }
    }
}

@Composable
private fun ThemeModeCard(
    modifier: Modifier = Modifier,
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    onTap: (Offset) -> Unit,
) {
    val isNothing = MaterialTheme.isNothingTheme
    val tokens = MaterialTheme.nothing
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "themeCardScale",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "themeCardBorder",
    )
    val borderColor = when {
        isNothing && isSelected -> NothingRed
        isNothing -> tokens.border
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    }
    val backgroundBrush = when {
        isNothing -> Brush.linearGradient(
            colors = listOf(
                if (isSelected) tokens.surface2 else tokens.surface1,
                if (isSelected) tokens.surface2 else tokens.surface1,
            )
        )
        isSelected -> Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            )
        )
        else -> Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.surfaceContainerLow,
                MaterialTheme.colorScheme.surfaceContainerLow,
            )
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onGloballyPositioned { rootPos = it.positionInRoot() }
            .clip(RoundedCornerShape(24.dp))
            .background(backgroundBrush)
            .border(borderWidth, borderColor, RoundedCornerShape(24.dp))
            .pointerInput(Unit) {
                detectTapGestures { localOffset ->
                    onTap(rootPos + localOffset)
                }
            }
            .padding(vertical = 24.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isNothing && isSelected -> tokens.textPrimary
                    isNothing -> tokens.textSecondary
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    isNothing && isSelected -> tokens.textPrimary
                    isNothing -> tokens.textSecondary
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}
