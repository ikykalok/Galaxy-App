/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.app.presentation.settings.subsettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dot.gallery.cloud.core.CloudFolderVisibility
import com.dot.gallery.cloud.ui.CloudAccountsViewModel
import com.dot.gallery.core.LocalEventHandler
import com.dot.gallery.core.Settings
import com.dot.gallery.core.navigate
import com.dot.gallery.core.util.SdkCompat
import com.dot.gallery.feature.settings.ui.SearchSourceOption
import com.dot.gallery.feature.settings.ui.SettingsGeneralActions
import com.dot.gallery.feature.settings.ui.SettingsGeneralContent
import com.dot.gallery.feature.settings.ui.SettingsGeneralState
import com.dot.gallery.feature.settings.search.SettingsSearchRegistry
import com.dot.gallery.core.presentation.util.Screen
import com.dot.gallery.injection.injectViewModel
import kotlinx.coroutines.launch

/**
 * Android shell for [SettingsGeneralContent]: owns trash navigation, the real launch-screen
 * routes, Search sources toggles, and the settings-search sink.
 */
@Composable
fun SettingsGeneralScreen() {
    val eventHandler = LocalEventHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloudAccountsViewModel: CloudAccountsViewModel = injectViewModel { cloudAccountsViewModel }
    val cloudConfigs by cloudAccountsViewModel.accountState.collectAsStateWithLifecycle()
    val excludedSearchSources by remember(context) {
        Settings.Search.excludedSources(context)
    }.collectAsStateWithLifecycle(initialValue = emptySet())

    val searchSources = remember(cloudConfigs, excludedSearchSources) {
        buildList {
            add(
                SearchSourceOption(
                    key = CloudFolderVisibility.SEARCH_LOCAL_KEY,
                    title = "On this device",
                    subtitle = "Photos & videos stored locally on your phone",
                    enabled = CloudFolderVisibility.SEARCH_LOCAL_KEY !in excludedSearchSources
                )
            )
            cloudConfigs.filter { it.isActive }.forEach { cfg ->
                val key = CloudFolderVisibility.searchCloudKey(cfg.id)
                add(
                    SearchSourceOption(
                        key = key,
                        title = cfg.displayName.ifBlank { cfg.providerType.displayName },
                        subtitle = cfg.username?.takeIf { it.isNotBlank() }?.let { "${cfg.providerType.displayName} • $it" }
                            ?: "Cloud • ${cfg.providerType.displayName}",
                        enabled = key !in excludedSearchSources
                    )
                )
            }
        }
    }

    val actions = SettingsGeneralActions(
        onOpenTrash = { eventHandler.navigate(Screen.TrashedScreen()) },
        searchSink = SettingsSearchRegistry::register,
        searchRoute = Screen.SettingsGeneralScreen(),
        onToggleSearchSource = { key, enabled ->
            scope.launch {
                Settings.Search.setSourceEnabled(context, key, enabled)
            }
        },
    )

    SettingsGeneralContent(
        state = SettingsGeneralState(
            supportsTrash = SdkCompat.supportsTrash,
            timelineRoute = Screen.TimelineScreen(),
            libraryRoute = Screen.LibraryScreen(),
            searchSources = searchSources,
        ),
        actions = actions,
    )
}
