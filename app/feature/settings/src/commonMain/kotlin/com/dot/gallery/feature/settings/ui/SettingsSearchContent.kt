/*
 * SPDX-FileCopyrightText: 2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.feature.settings.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dot.gallery.core.Position
import com.dot.gallery.core.SettingsEntity
import com.dot.gallery.core.presentation.components.AppSearchField
import com.dot.gallery.core.presentation.components.GalleryPageTopBar
import com.dot.gallery.core.presentation.components.rememberScrolledUnderTopBar
import com.dot.gallery.core.presentation.util.LocalHazeState
import com.dot.gallery.core.ui.components.SettingsItem
import com.dot.gallery.feature.settings.search.SettingsSearchCatalog
import com.dot.gallery.feature.settings.search.SettingsSearchItem
import dev.chrisbanes.haze.hazeSource

@Composable
fun SettingsSearchContent(
    searchIndex: List<SettingsSearchItem>,
    onNavigate: (SettingsSearchItem) -> Unit,
) {
    val listState = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, searchIndex) {
        SettingsSearchCatalog.search(searchIndex, query, limit = 40)
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Scaffold(
        topBar = {
            GalleryPageTopBar(
                title = "Search settings",
                hazeState = LocalHazeState.current,
                scrolled = rememberScrolledUnderTopBar(listState),
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().hazeSource(LocalHazeState.current),
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(LocalLayoutDirection.current),
                end = padding.calculateEndPadding(LocalLayoutDirection.current),
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            item(key = "settings_search_field") {
                AppSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    hint = "Search settings",
                    onClear = { query = "" },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .focusRequester(focusRequester),
                )
                Spacer(Modifier.height(8.dp))
            }
            if (query.isNotBlank()) {
                if (results.isEmpty()) {
                    item(key = "settings_search_empty") {
                        Text(
                            text = "No matching settings",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                        )
                    }
                } else {
                    itemsIndexed(results, key = { _, item -> item.id }) { index, item ->
                        val position = when {
                            results.size == 1 -> Position.Alone
                            index == 0 -> Position.Top
                            index == results.lastIndex -> Position.Bottom
                            else -> Position.Middle
                        }
                        SettingsItem(
                            item = SettingsEntity.Preference(
                                icon = Icons.Outlined.Tune,
                                title = item.title,
                                summary = item.subtitle,
                                screenPosition = position,
                                onClick = { onNavigate(item) },
                            )
                        )
                    }
                }
            }
        }
    }
}
