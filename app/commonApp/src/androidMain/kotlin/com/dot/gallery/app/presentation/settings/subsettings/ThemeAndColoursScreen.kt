package com.dot.gallery.app.presentation.settings.subsettings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dot.gallery.core.ui.settings.rememberPreference
import com.dot.gallery.domain.settings.SettingsKeys
import com.dot.gallery.ui.theme.AppThemeMode
import com.dot.gallery.ui.theme.DotGothicFontFamily
import com.dot.gallery.ui.theme.NothingDarkTokens
import com.dot.gallery.ui.theme.NothingLightTokens
import com.dot.gallery.ui.theme.NothingRed
import com.dot.gallery.ui.theme.isNothingTheme
import com.dot.gallery.ui.theme.nothing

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

    val currentMode = AppThemeMode.fromValue(themeModeValue)
    val isNothing = MaterialTheme.isNothingTheme
    val tokens = MaterialTheme.nothing

    fun selectMode(mode: AppThemeMode) {
        themeModeValue = mode.value
        when (mode) {
            AppThemeMode.NOTHING -> {
                forceTheme = true
                darkMode = true
                amoledMode = true
            }
            AppThemeMode.NOTHING_LIGHT -> {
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
                            onClick = { selectMode(AppThemeMode.NOTHING) },
                        )
                        NothingThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "NOTHING LIGHT",
                            darkPreview = false,
                            isSelected = currentMode == AppThemeMode.NOTHING_LIGHT,
                            onClick = { selectMode(AppThemeMode.NOTHING_LIGHT) },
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
                            onClick = { selectMode(AppThemeMode.FOLLOW_SYSTEM) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Light",
                            icon = Icons.Rounded.LightMode,
                            isSelected = currentMode == AppThemeMode.LIGHT,
                            onClick = { selectMode(AppThemeMode.LIGHT) },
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
                            onClick = { selectMode(AppThemeMode.DARK) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "AMOLED",
                            icon = Icons.Rounded.Contrast,
                            isSelected = currentMode == AppThemeMode.AMOLED,
                            onClick = { selectMode(AppThemeMode.AMOLED) },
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
                            onClick = { selectMode(AppThemeMode.MONOCHROME) },
                        )
                        ThemeModeCard(
                            modifier = Modifier.weight(1f),
                            title = "Monochrome OLED",
                            icon = Icons.Rounded.Tonality,
                            isSelected = currentMode == AppThemeMode.MONOCHROME_OLED,
                            onClick = { selectMode(AppThemeMode.MONOCHROME_OLED) },
                        )
                    }
                }
            }

            item(key = "divider") {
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
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    elevation = CardDefaults.cardElevation(0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { dynamicColor = !dynamicColor }
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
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
                            Text(
                                text = "Dynamic",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Switch(
                            checked = dynamicColor && !isNothing && currentMode != AppThemeMode.MONOCHROME && currentMode != AppThemeMode.MONOCHROME_OLED,
                            onCheckedChange = { dynamicColor = it },
                        )
                    }
                }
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
    onClick: () -> Unit,
) {
    val previewTokens = if (darkPreview) NothingDarkTokens else NothingLightTokens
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
            .clip(RoundedCornerShape(22.dp))
            .background(previewTokens.surface1)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) NothingRed else previewTokens.border,
                shape = RoundedCornerShape(22.dp),
            )
            .clickable(onClick = onClick)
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
    onClick: () -> Unit,
) {
    val isNothing = MaterialTheme.isNothingTheme
    val tokens = MaterialTheme.nothing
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
            .clip(RoundedCornerShape(24.dp))
            .background(backgroundBrush)
            .border(borderWidth, borderColor, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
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
