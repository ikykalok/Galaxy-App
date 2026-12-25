package com.dot.gallery.app.presentation.search

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dot.gallery.ui.theme.Spacing
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dot.gallery.core.LocalEventHandler
import com.dot.gallery.core.Position
import com.dot.gallery.core.Settings.Misc.rememberGridSize
import com.dot.gallery.core.Settings.Misc.rememberMosaicGridSize
import com.dot.gallery.core.SettingsEntity
import com.dot.gallery.core.navigate
import com.dot.gallery.core.navigateUp
import com.dot.gallery.core.presentation.components.SelectionSheet
import com.dot.gallery.core.ui.components.SettingsItem
import com.dot.gallery.feature.classifier.ui.components.CategoryCarouselItem
import com.dot.gallery.feature.classifier.ui.search.SearchActions
import com.dot.gallery.feature.classifier.ui.search.SearchContent
import com.dot.gallery.feature.classifier.ui.search.SearchState
import com.dot.gallery.core.presentation.util.Screen
import com.dot.gallery.feature.search.SearchViewModel
import com.dot.gallery.feature.viewer.insight.TextSearchHighlight
import com.dot.gallery.domain.uri.query


/**
 * App shell for `:feature:classifier`'s [SearchContent] — collects the
 * [SearchViewModel] state and wires routes through `Screen`.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SearchScreen(
    isScrolling: MutableState<Boolean>,
    sharedTransitionScope: SharedTransitionScope,
    animatedContentScope: AnimatedContentScope,
    viewModel: SearchViewModel,
) {
    val eventHandler = LocalEventHandler.current
    val searchResults by viewModel.searchResultsState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val selectedImageMedia by viewModel.selectedImageMedia.collectAsStateWithLifecycle()
    val isModelAvailable by viewModel.isModelAvailable.collectAsStateWithLifecycle()
    val searchableMediaIds by viewModel.searchableMediaIds.collectAsStateWithLifecycle()
    val searchIndexerState by viewModel.searchIndexerState.collectAsStateWithLifecycle()
    val topCategories by viewModel.topCategories.collectAsStateWithLifecycle()
    val topLocations by viewModel.topLocations.collectAsStateWithLifecycle()
    val topMimeTypes by viewModel.topMimeTypes.collectAsStateWithLifecycle()
    val topLensModels by viewModel.topLensModels.collectAsStateWithLifecycle()
    val topMediaModes by viewModel.topMediaModes.collectAsStateWithLifecycle()
    val topGroupTypes by viewModel.topGroupTypes.collectAsStateWithLifecycle()
    val typedSuggestions by viewModel.typedSuggestions.collectAsStateWithLifecycle()

    SearchContent(
        state = SearchState(
            query = query,
            searchResults = searchResults,
            selectedImageMedia = selectedImageMedia,
            isModelAvailable = isModelAvailable,
            searchableMediaIds = searchableMediaIds,
            searchIndexerState = searchIndexerState,
            topCategories = topCategories.map { categoryMedia ->
                CategoryCarouselItem(
                    id = categoryMedia.category.id,
                    name = categoryMedia.category.name,
                    mediaCount = categoryMedia.category.mediaCount,
                    thumbnailMedia = categoryMedia.thumbnailMedia,
                )
            },
            topLocations = topLocations,
            topMimeTypes = topMimeTypes,
            topLensModels = topLensModels,
            topMediaModes = topMediaModes,
            topGroupTypes = topGroupTypes,
            typedSuggestions = typedSuggestions,
        ),
        actions = SearchActions(
            onBack = { eventHandler.navigateUp() },
            onClearQuery = viewModel::clearQuery,
            onQueryChange = viewModel::setQuery,
            onSubmitSearch = { newQuery ->
                viewModel.setQuery(newQuery, apply = true)
                viewModel.addHistory(newQuery)
            },
            onRestoreImageSearch = viewModel::restoreImageSearch,
            onRemoveHistory = viewModel::removeHistory,
            onRemoveImageHistory = viewModel::removeImageHistory,
            onImageSelected = viewModel::setSelectedMedia,
            onClearSelectedMedia = viewModel::clearSelectedMedia,
            onMimeTypeFilter = viewModel::setMimeTypeQuery,
            onLensModelFilter = viewModel::setLensModelQuery,
            onMediaModeFilter = viewModel::setMediaModeQuery,
            onGroupTypeFilter = viewModel::setGroupTypeQuery,
            onRetrySearch = viewModel::retrySearch,
            onOpenCategory = { categoryId ->
                eventHandler.navigate(Screen.CategoryViewScreen.categoryId(categoryId))
            },
            onOpenLocation = { city, country, latitude, longitude ->
                eventHandler.navigate(
                    Screen.LocationTimelineScreen.location(
                        gpsLocationNameCity = city,
                        gpsLocationNameCountry = country,
                        latitude = latitude,
                        longitude = longitude,
                    )
                )
            },
            onOpenMedia = { mediaId ->
                eventHandler.navigate(Screen.MediaViewScreen.idAndAlbum(mediaId, -1L))
            },
            onOpenSearchResult = { mediaId ->
                TextSearchHighlight.query = null
                eventHandler.navigate(Screen.MediaViewScreen.idAndQuery(mediaId))
            },
            onOpenTextMatch = { mediaId ->
                TextSearchHighlight.query = query
                eventHandler.navigate(Screen.MediaViewScreen.idAndQuery(mediaId))
            },
            onClearHistory = viewModel::clearHistory,
            onOpenAlbum = { albumId, label ->
                eventHandler.navigate(Screen.AlbumViewScreen.album(albumId, label))
            },
            onFavoritesFilter = viewModel::setFavoritesQuery,
            onSetUpSmartSearch = {
                eventHandler.navigate(Screen.IntelligenceFeatureScreen.feature("SMART_SEARCH"))
            },
            onSeeAllCategories = { eventHandler.navigate(Screen.CategoriesScreen()) },
            onSeeAllPlaces = { eventHandler.navigate(Screen.LocationsScreen()) },
        ),
        isScrolling = isScrolling,
        sharedTransitionScope = sharedTransitionScope,
        animatedContentScope = animatedContentScope,
        selectionSheetContent = { allMedia, selectedMediaList ->
            SelectionSheet(
                modifier = Modifier.align(Alignment.BottomEnd),
                allMedia = allMedia,
                selectedMedia = selectedMediaList
            )
        },
        lastCellIndex = rememberGridSize(),
        lastMosaicCellIndex = rememberMosaicGridSize(),
    )
}
