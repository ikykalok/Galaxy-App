package com.dot.gallery.cloud.ui.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.dot.gallery.app.presentation.edit.EditActivity
import com.dot.gallery.cloud.core.ProviderType
import com.dot.gallery.cloud.core.ThumbnailSize
import com.dot.gallery.cloud.image.CloudMediaFetcher
import com.dot.gallery.cloud.media.CloudDataSource
import com.dot.gallery.cloud.ui.descriptor.ProviderBrandIcon
import com.dot.gallery.cloud.unified.CloudMediaItem
import com.dot.gallery.cloud.unified.CloudTransferMode
import com.dot.gallery.cloud.unified.CloudTransferProgress
import com.dot.gallery.cloud.unified.CloudTransferStatus
import com.dot.gallery.core.LocalEventHandler
import com.dot.gallery.core.navigate
import com.dot.gallery.core.presentation.util.Screen
import com.dot.gallery.injection.injectViewModel
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.request.ComposableImageRequest
import com.github.panpf.zoomimage.SketchZoomAsyncImage
import com.github.panpf.zoomimage.rememberSketchZoomState
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CloudMediaBrowserScreen(
    configId: Long,
    viewModel: CloudMediaBrowserViewModel = injectViewModel { cloudMediaBrowserViewModel }
) {
    val eventHandler = LocalEventHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()

    var activeViewerItem by remember { mutableStateOf<CloudMediaItem?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var pendingDeleteItems by remember { mutableStateOf<List<CloudMediaItem>?>(null) }
    var pendingMoveItems by remember { mutableStateOf<List<CloudMediaItem>?>(null) }
    var pendingTransferItems by remember { mutableStateOf<List<CloudMediaItem>?>(null) }
    var showTele2DriveEncryptionDialog by remember { mutableStateOf(false) }
    var tele2DrivePassphrase by remember { mutableStateOf("") }
    var tele2DrivePassphraseVisible by remember { mutableStateOf(false) }

    val editorLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.handleEditorReturnedSuccess()
        }
    }

    val uploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadLocalUris(uris)
        }
    }

    LaunchedEffect(configId) {
        viewModel.loadAccount(configId)
    }

    LaunchedEffect(state.infoMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessages()
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 12 && state.nextPageToken != null && !state.isLoadingMore
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) viewModel.loadMore()
    }

    BackHandler(enabled = activeViewerItem != null || state.selectedIds.isNotEmpty() || state.breadcrumbs.size > 1) {
        when {
            activeViewerItem != null -> activeViewerItem = null
            state.selectedIds.isNotEmpty() -> viewModel.clearSelection()
            else -> viewModel.navigateUpFolder()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.selectedIds.isNotEmpty()) {
                val selectedItems = state.filteredMedia.filter { it.remoteId in state.selectedIds }
                TopAppBar(
                    title = { Text("${selectedItems.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.downloadItemsToPhone(selectedItems) }) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download")
                        }
                        if (state.availableTransferTargets.isNotEmpty()) {
                            IconButton(onClick = { pendingTransferItems = selectedItems }) {
                                Icon(Icons.Outlined.SwapHoriz, contentDescription = "Copy/Move to Cloud")
                            }
                        }
                        if (state.canMoveRemote && state.folders.isNotEmpty()) {
                            IconButton(onClick = { pendingMoveItems = selectedItems }) {
                                Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = "Move folder")
                            }
                        }
                        IconButton(onClick = { pendingDeleteItems = selectedItems }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProviderBrandIcon(
                                providerType = state.providerType,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = state.accountTitle.ifBlank { state.providerType.displayName },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    state.accountDetails?.email?.takeIf { it.isNotBlank() }?.let { append(it) }
                                    val used = state.accountDetails?.usedBytes ?: 0L
                                    val total = state.accountDetails?.totalBytes ?: 0L
                                    if (total > 0L) {
                                        if (isNotEmpty()) append(" · ")
                                        append(
                                            "${Formatter.formatShortFileSize(context, used)} / ${
                                                Formatter.formatShortFileSize(context, total)
                                            }"
                                        )
                                    }
                                }
                                if (sub.isNotBlank()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (!viewModel.navigateUpFolder()) {
                                eventHandler.navigateUpAction()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (state.isGooglePhotos) {
                            IconButton(onClick = {
                                viewModel.launchAdditionalGooglePhotosPick { session ->
                                    CustomTabsIntent.Builder().build().launchUrl(context, session.pickerUri.toUri())
                                }
                            }) {
                                Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Pick more Google Photos")
                            }
                        }
                        if (state.isTele2Drive) {
                            IconButton(onClick = viewModel::importTele2DriveMedia) {
                                Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Import Telegram media")
                            }
                            IconButton(onClick = {
                                tele2DrivePassphrase = ""
                                showTele2DriveEncryptionDialog = true
                            }) {
                                Icon(
                                    if (state.tele2driveEncrypted && !state.tele2driveUnlocked) {
                                        Icons.Outlined.Lock
                                    } else {
                                        Icons.Outlined.LockOpen
                                    },
                                    contentDescription = "Tele2Drive encryption"
                                )
                            }
                        }
                        if (state.canCreateFolder) {
                            IconButton(onClick = { showCreateFolderDialog = true }) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New folder")
                            }
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                        }
                        IconButton(onClick = {
                            eventHandler.navigate(Screen.CloudProviderSettingsScreen.configId(configId))
                        }) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Account settings")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (state.canUpload && state.selectedIds.isEmpty()) {
                FloatingActionButton(
                    onClick = { uploadPickerLauncher.launch(arrayOf("image/*", "video/*")) }
                ) {
                    Icon(Icons.Outlined.CloudUpload, contentDescription = "Upload media")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            AnimatedVisibility(visible = state.isBusyAction) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    state.busyMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (state.isGooglePhotos && state.pendingPickerSession != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Finished choosing photos?",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Button(onClick = viewModel::importPendingGooglePhotosPick) {
                            Text("Import Selected")
                        }
                    }
                }
            }

            // Breadcrumbs + Filter row
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(state.breadcrumbs) { index, crumb ->
                    FilterChip(
                        selected = index == state.breadcrumbs.lastIndex,
                        onClick = { viewModel.navigateToBreadcrumb(index) },
                        label = { Text(crumb.title) }
                    )
                }
                item {
                    Spacer(Modifier.width(4.dp))
                }
                items(CloudMediaTypeFilter.entries) { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = {
                            Text(
                                when (filter) {
                                    CloudMediaTypeFilter.ALL -> "All"
                                    CloudMediaTypeFilter.PHOTOS -> "Photos"
                                    CloudMediaTypeFilter.VIDEOS -> "Videos"
                                }
                            )
                        }
                    )
                }
            }

            // Active cross-cloud transfer strip
            val visibleTransfers = transfers.filter {
                it.sourceConfigId == configId || it.destinationConfigId == configId
            }
            if (visibleTransfers.isNotEmpty()) {
                TransferProgressBanner(
                    transfers = visibleTransfers,
                    onCancel = viewModel::cancelTransfer,
                    onDismiss = viewModel::dismissTransfer
                )
            }

            when {
                state.isLoading && state.mediaItems.isEmpty() && state.folders.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                state.filteredMedia.isEmpty() && state.folders.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProviderBrandIcon(state.providerType, modifier = Modifier.size(48.dp))
                            Text(
                                text = if (state.isGooglePhotos) {
                                    "No photos or videos selected yet"
                                } else {
                                    "No photos or videos found in this folder"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (state.isGooglePhotos) {
                                    "Tap below to open Google Photos Picker and choose media to view in Galaxy."
                                } else {
                                    "Only image and video files are shown here. Documents & non-media files are filtered out."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (state.isGooglePhotos) {
                                Button(onClick = {
                                    viewModel.launchAdditionalGooglePhotosPick { session ->
                                        CustomTabsIntent.Builder().build().launchUrl(context, session.pickerUri.toUri())
                                    }
                                }) {
                                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Pick from Google Photos")
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        state = gridState,
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (state.folders.isNotEmpty()) {
                            item(
                                key = "__folders__",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = { "folders" }
                            ) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(state.folders, key = { it.folderId }) { folder ->
                                        AssistChip(
                                            onClick = { viewModel.openFolder(folder) },
                                            label = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.Folder,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        items(
                            items = state.filteredMedia,
                            key = { it.remoteId },
                            contentType = { if (it.isVideo) "video" else "image" }
                        ) { item ->
                            val isSelected = item.remoteId in state.selectedIds
                            val thumbUri = remember(item.remoteId, item.configId) {
                                CloudMediaFetcher.buildUri(
                                    providerType = item.providerType,
                                    remoteId = item.remoteId,
                                    size = ThumbnailSize.THUMBNAIL,
                                    configId = item.configId
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                width = 3.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                        } else Modifier
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (state.selectedIds.isNotEmpty()) {
                                                viewModel.toggleSelection(item.remoteId)
                                            } else {
                                                activeViewerItem = item
                                            }
                                        },
                                        onLongClick = { viewModel.toggleSelection(item.remoteId) }
                                    )
                            ) {
                                AsyncImage(
                                    request = ComposableImageRequest(thumbUri),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.isVideo) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.Black.copy(alpha = 0.62f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.PlayCircleOutline,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        item.durationMillis?.takeIf { it > 0L }?.let { ms ->
                                            Text(
                                                text = formatDuration(ms),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Outlined.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(22.dp)
                                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                                    )
                                }
                            }
                        }

                        if (state.isLoadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Full-screen Media Viewer Overlay (Photo Zoom + ExoPlayer Video Streaming)
    activeViewerItem?.let { currentItem ->
        CloudItemViewerDialog(
            item = currentItem,
            canTransfer = state.availableTransferTargets.isNotEmpty(),
            canMoveFolder = state.canMoveRemote && state.folders.isNotEmpty(),
            onDismiss = { activeViewerItem = null },
            onDownload = { viewModel.downloadItemsToPhone(listOf(currentItem)) },
            onEdit = {
                scope.launch {
                    val tempFileRes = viewModel.prepareTempFileForEditor(currentItem)
                    tempFileRes.onSuccess { file ->
                        viewModel.markEditLaunched(currentItem)
                        activeViewerItem = null
                        editorLauncher.launch(
                            Intent(context, EditActivity::class.java).apply {
                                data = Uri.fromFile(file)
                            }
                        )
                    }.onFailure { err ->
                        snackbarHostState.showSnackbar(err.message ?: "Failed to download media for editing")
                    }
                }
            },
            onMove = {
                activeViewerItem = null
                pendingMoveItems = listOf(currentItem)
            },
            onTransfer = {
                activeViewerItem = null
                pendingTransferItems = listOf(currentItem)
            },
            onDelete = {
                activeViewerItem = null
                pendingDeleteItems = listOf(currentItem)
            }
        )
    }

    // Create folder dialog
    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Create folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createFolder(newFolderName)
                        newFolderName = ""
                        showCreateFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Delete confirmation dialog
    pendingDeleteItems?.let { itemsToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItems = null },
            title = {
                Text(
                    if (state.isGooglePhotos) "Remove from Galaxy?"
                    else "Delete ${itemsToDelete.size} item(s)?"
                )
            },
            text = {
                Text(
                    if (state.isGooglePhotos) {
                        "Google Photos Picker is read-only. This removes the selected item(s) from Galaxy's list only without deleting anything from Google Photos."
                    } else {
                        "This will permanently delete or trash the selected item(s) from ${state.providerType.displayName}."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = itemsToDelete
                        pendingDeleteItems = null
                        viewModel.deleteItems(targets)
                    }
                ) {
                    Text(if (state.isGooglePhotos) "Remove" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItems = null }) { Text("Cancel") }
            }
        )
    }

    if (showTele2DriveEncryptionDialog) {
        val isExistingVault = state.tele2driveEncrypted
        AlertDialog(
            onDismissRequest = { showTele2DriveEncryptionDialog = false },
            title = {
                Text(
                    when {
                        !isExistingVault -> "Enable Tele2Drive Encryption"
                        state.tele2driveUnlocked -> "Verify Encryption Password"
                        else -> "Unlock Encrypted Files"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isExistingVault) {
                            "Enter your Tele2Drive scrypt + AES-256-CTR password to decrypt encrypted photos and videos."
                        } else {
                            "Set an optional password to encrypt new Tele2Drive uploads end-to-end with AES-256-CTR (interoperable with desktop Tele2Drive)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = tele2DrivePassphrase,
                        onValueChange = { tele2DrivePassphrase = it },
                        label = { Text("Encryption password") },
                        singleLine = true,
                        visualTransformation = if (tele2DrivePassphraseVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { tele2DrivePassphraseVisible = !tele2DrivePassphraseVisible }) {
                                Icon(
                                    if (tele2DrivePassphraseVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pass = tele2DrivePassphrase
                        showTele2DriveEncryptionDialog = false
                        tele2DrivePassphrase = ""
                        viewModel.applyTele2DriveEncryptionPassphrase(pass)
                    }
                ) {
                    Text(if (isExistingVault) "Unlock" else "Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTele2DriveEncryptionDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Move within cloud folder dialog
    pendingMoveItems?.let { itemsToMove ->
        AlertDialog(
            onDismissRequest = { pendingMoveItems = null },
            title = { Text("Move to folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            pendingMoveItems = null
                            viewModel.moveItemsWithinCloud(itemsToMove, null)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Root folder")
                    }
                    state.folders.forEach { folder ->
                        TextButton(
                            onClick = {
                                pendingMoveItems = null
                                viewModel.moveItemsWithinCloud(itemsToMove, folder.folderId)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Folder, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(folder.name)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingMoveItems = null }) { Text("Cancel") }
            }
        )
    }

    // Cross-cloud Copy / Move bottom sheet
    pendingTransferItems?.let { xferItems ->
        var selectedTargetId by remember {
            mutableStateOf(state.availableTransferTargets.firstOrNull()?.id ?: -1L)
        }
        var selectedDestFolderId by remember { mutableStateOf<String?>(null) }
        var transferMode by remember { mutableStateOf(CloudTransferMode.COPY) }

        LaunchedEffect(selectedTargetId) {
            if (selectedTargetId > 0L) {
                selectedDestFolderId = null
                viewModel.loadDestinationFolders(selectedTargetId)
            }
        }

        ModalBottomSheet(onDismissRequest = { pendingTransferItems = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Transfer ${xferItems.size} item(s) to another cloud",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = transferMode == CloudTransferMode.COPY,
                        onClick = { transferMode = CloudTransferMode.COPY },
                        label = { Text("Copy") }
                    )
                    if (state.canDeleteRemote) {
                        FilterChip(
                            selected = transferMode == CloudTransferMode.MOVE,
                            onClick = { transferMode = CloudTransferMode.MOVE },
                            label = { Text("Move (verify & delete source)") }
                        )
                    }
                }
                Text("Destination cloud", style = MaterialTheme.typography.labelLarge)
                state.availableTransferTargets.forEach { target ->
                    val writable = target.providerType != ProviderType.GOOGLE_PHOTOS
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = writable) { selectedTargetId = target.id }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedTargetId == target.id,
                            onClick = { if (writable) selectedTargetId = target.id },
                            enabled = writable
                        )
                        ProviderBrandIcon(target.providerType, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = target.displayName.ifBlank { target.providerType.displayName },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = if (writable) target.providerType.displayName else "Read-only (Picker API)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (state.destinationFolders.isNotEmpty()) {
                    Text("Destination folder (optional)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedDestFolderId == null,
                                onClick = { selectedDestFolderId = null },
                                label = { Text("Root") }
                            )
                        }
                        items(state.destinationFolders) { folder ->
                            FilterChip(
                                selected = selectedDestFolderId == folder.folderId,
                                onClick = { selectedDestFolderId = folder.folderId },
                                label = { Text(folder.name) }
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        val dst = selectedTargetId
                        val dstFolder = selectedDestFolderId
                        val mode = transferMode
                        pendingTransferItems = null
                        if (dst > 0L) {
                            viewModel.startCrossCloudTransfer(xferItems, dst, dstFolder, mode)
                        }
                    },
                    enabled = selectedTargetId > 0L &&
                        state.availableTransferTargets.firstOrNull { it.id == selectedTargetId }?.providerType != ProviderType.GOOGLE_PHOTOS,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (transferMode == CloudTransferMode.MOVE) "Move Now" else "Copy Now")
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Editor Round-Trip Dialog ("Save edited photo back to cloud?")
    state.editRoundTripReady?.let { ready ->
        val supportsOverwrite = state.providerType == ProviderType.GOOGLE_DRIVE ||
            state.providerType == ProviderType.DROPBOX
        AlertDialog(
            onDismissRequest = viewModel::dismissEditRoundTrip,
            title = { Text("Save edits back to ${state.providerType.displayName}?") },
            text = {
                Text(
                    if (state.isGooglePhotos) {
                        "Your edited copy was saved to your phone gallery. Google Photos Picker is read-only and does not allow modifying photos inside Google Photos."
                    } else {
                        "Your edit of \"${ready.item.name}\" is saved locally. Would you like to upload it back to ${state.providerType.displayName}?"
                    }
                )
            },
            confirmButton = {
                if (!state.isGooglePhotos) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.uploadEditedPhotoToCloud(overwriteOriginal = false) }) {
                            Text("Save as copy")
                        }
                        if (supportsOverwrite) {
                            Button(onClick = { viewModel.uploadEditedPhotoToCloud(overwriteOriginal = true) }) {
                                Text("Replace original")
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissEditRoundTrip) {
                    Text(if (state.isGooglePhotos) "OK" else "Keep local only")
                }
            }
        )
    }
}

@Composable
private fun TransferProgressBanner(
    transfers: List<CloudTransferProgress>,
    onCancel: (String) -> Unit,
    onDismiss: (String) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        transfers.take(3).forEach { xfer ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${xfer.mode.name}: ${xfer.itemName}",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (xfer.status in setOf(
                                CloudTransferStatus.QUEUED,
                                CloudTransferStatus.DOWNLOADING,
                                CloudTransferStatus.UPLOADING,
                                CloudTransferStatus.VERIFYING
                            )
                        ) {
                            TextButton(onClick = { onCancel(xfer.id) }) { Text("Cancel") }
                        } else {
                            TextButton(onClick = { onDismiss(xfer.id) }) { Text("Dismiss") }
                        }
                    }
                    if (xfer.status in setOf(
                            CloudTransferStatus.DOWNLOADING,
                            CloudTransferStatus.UPLOADING,
                            CloudTransferStatus.VERIFYING
                        )
                    ) {
                        LinearProgressIndicator(
                            progress = { xfer.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        val speedStr = if (xfer.speedBytesPerSec > 0L) {
                            " · ${Formatter.formatShortFileSize(context, xfer.speedBytesPerSec)}/s"
                        } else ""
                        Text(
                            text = "${xfer.status.name.lowercase().replaceFirstChar { it.uppercase() }} (${(xfer.fraction * 100).toInt()}%)$speedStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = xfer.errorMessage ?: xfer.status.name.lowercase().replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (xfer.status == CloudTransferStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CloudItemViewerDialog(
    item: CloudMediaItem,
    canTransfer: Boolean,
    canMoveFolder: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onTransfer: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val originalCloudUri = remember(item.remoteId, item.configId) {
        CloudMediaFetcher.buildOriginalUri(
            providerType = item.providerType,
            remoteId = item.remoteId,
            configId = item.configId
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (item.isVideo) {
                    val exoPlayer = remember(originalCloudUri) {
                        ExoPlayer.Builder(context)
                            .setMediaSourceFactory(DefaultMediaSourceFactory(CloudDataSource.Factory(context)))
                            .build()
                            .apply {
                                setMediaItem(MediaItem.fromUri(originalCloudUri))
                                prepare()
                                playWhenReady = true
                            }
                    }
                    DisposableEffect(exoPlayer) {
                        onDispose { exoPlayer.release() }
                    }
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = true
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    SketchZoomAsyncImage(
                        zoomState = rememberSketchZoomState(),
                        uri = originalCloudUri,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Top Overlay Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close", tint = Color.White)
                    }
                    Text(
                        text = item.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Bottom Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .navigationBarsPadding()
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = onDownload) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download", tint = Color.White)
                    }
                    if (!item.isVideo) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit in Galaxy", tint = Color.White)
                        }
                    }
                    if (canMoveFolder) {
                        IconButton(onClick = onMove) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = "Move folder", tint = Color.White)
                        }
                    }
                    if (canTransfer) {
                        IconButton(onClick = onTransfer) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Transfer to another cloud", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = Color.White)
                    }
                }
            }
        }
    }
}

private fun formatDuration(millis: Long): String {
    val totalSec = millis / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
