/*
 * SPDX-FileCopyrightText: 2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.app.presentation.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dot.gallery.core.LocalEventHandler
import com.dot.gallery.core.navigate
import com.dot.gallery.core.presentation.util.Screen
import com.dot.gallery.feature.settings.search.SettingsSearchCatalog
import com.dot.gallery.feature.settings.search.SettingsSearchRegistry
import com.dot.gallery.feature.settings.search.SettingsSearchTarget
import com.dot.gallery.feature.settings.ui.SettingsSearchContent

@Composable
fun SettingsSearchScreen() {
    val eventHandler = LocalEventHandler.current
    val registeredSettings by SettingsSearchRegistry.entries.collectAsStateWithLifecycle()
    val searchIndex = remember(registeredSettings) {
        SettingsSearchCatalog.build(registeredSettings)
    }

    SettingsSearchContent(
        searchIndex = searchIndex,
        onNavigate = { item ->
            val destination = item.route ?: when (item.target) {
                SettingsSearchTarget.SETTINGS -> Screen.SettingsScreen()
                SettingsSearchTarget.APPEARANCE -> Screen.ColorPaletteScreen()
                SettingsSearchTarget.APP_ICON -> Screen.AppIconScreen()
                SettingsSearchTarget.APP_FONT -> Screen.AppFontScreen()
                SettingsSearchTarget.THEME_AND_COLOURS -> Screen.ThemeAndColoursScreen()
                SettingsSearchTarget.GENERAL -> Screen.SettingsGeneralScreen()
                SettingsSearchTarget.TIMELINE_ALBUMS -> Screen.SettingsTimelineAlbumsScreen()
                SettingsSearchTarget.MEDIA_VIEWER -> Screen.SettingsMediaViewerScreen()
                SettingsSearchTarget.GESTURES -> Screen.SettingsGesturesScreen()
                SettingsSearchTarget.SECURITY -> Screen.SettingsSecurityScreen()
                SettingsSearchTarget.BACKUP -> Screen.SettingsBackupScreen()
                SettingsSearchTarget.SMART_FEATURES -> Screen.SettingsSmartFeaturesScreen()
                SettingsSearchTarget.CLOUD_ACCOUNTS -> Screen.CloudAccountsScreen()
                SettingsSearchTarget.ABOUT -> Screen.AboutScreen()
                null -> Screen.SettingsScreen()
            }
            eventHandler.navigate(destination)
        },
    )
}
