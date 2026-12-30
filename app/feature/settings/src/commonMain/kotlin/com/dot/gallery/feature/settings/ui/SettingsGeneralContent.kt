/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.feature.settings.ui

import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.PhonelinkErase
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import com.dot.gallery.core.Position
import com.dot.gallery.core.SettingsEntity
import com.dot.gallery.core.ui.components.BaseSettingsScreen
import com.dot.gallery.core.ui.components.ChooserPreferenceDetailScreen
import com.dot.gallery.core.ui.components.PreferenceOption
import com.dot.gallery.core.ui.components.SwitchPreferenceDetailScreen
import com.dot.gallery.core.ui.components.rememberPreference
import com.dot.gallery.core.ui.components.rememberSwitchPreference
import com.dot.gallery.core.ui.settings.rememberPreference
import com.dot.gallery.domain.settings.DELETE_SCOPE_ASK
import com.dot.gallery.domain.settings.DELETE_SCOPE_BOTH
import com.dot.gallery.domain.settings.DELETE_SCOPE_CLOUD
import com.dot.gallery.domain.settings.DELETE_SCOPE_DEVICE
import com.dot.gallery.domain.settings.LAUNCH_ROUTE_AUTO
import com.dot.gallery.domain.settings.REENCODE_MODE_AUTO
import com.dot.gallery.domain.settings.REENCODE_MODE_MANUAL
import com.dot.gallery.domain.settings.SettingsKeys
import com.dot.gallery.domain.settings.normalizeLaunchRoute
import org.jetbrains.compose.resources.stringResource
import com.dot.gallery.feature.settings.generated.resources.Res
import com.dot.gallery.feature.settings.generated.resources.allow_vibrations
import com.dot.gallery.feature.settings.generated.resources.allow_vibrations_description
import com.dot.gallery.feature.settings.generated.resources.allow_vibrations_summary
import com.dot.gallery.feature.settings.generated.resources.auto_open_search_keyboard
import com.dot.gallery.feature.settings.generated.resources.auto_open_search_keyboard_description
import com.dot.gallery.feature.settings.generated.resources.auto_open_search_keyboard_summary
import com.dot.gallery.feature.settings.generated.resources.delete_scope_ask
import com.dot.gallery.feature.settings.generated.resources.delete_scope_from_both
import com.dot.gallery.feature.settings.generated.resources.delete_scope_from_cloud
import com.dot.gallery.feature.settings.generated.resources.delete_scope_from_device
import com.dot.gallery.feature.settings.generated.resources.launch_auto
import com.dot.gallery.feature.settings.generated.resources.launch_auto_description
import com.dot.gallery.feature.settings.generated.resources.launch_on_library
import com.dot.gallery.feature.settings.generated.resources.launch_on_library_description
import com.dot.gallery.feature.settings.generated.resources.launch_on_timeline
import com.dot.gallery.feature.settings.generated.resources.launch_on_timeline_description
import com.dot.gallery.feature.settings.generated.resources.launch_screen_description
import com.dot.gallery.feature.settings.generated.resources.other
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_jxl_effort
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_lossy
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_mode_auto_summary
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_mode_manual
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_summary
import com.dot.gallery.feature.settings.generated.resources.reencode_quality_title
import com.dot.gallery.feature.settings.generated.resources.settings_delete_scope_summary
import com.dot.gallery.feature.settings.generated.resources.settings_delete_scope_title
import com.dot.gallery.feature.settings.generated.resources.set_default_launch_screen
import com.dot.gallery.feature.settings.generated.resources.set_default_screen
import com.dot.gallery.feature.settings.generated.resources.settings_general
import com.dot.gallery.feature.settings.generated.resources.settings_general_startup_header
import com.dot.gallery.feature.settings.generated.resources.settings_open_trash
import com.dot.gallery.feature.settings.generated.resources.settings_open_trash_summary
import com.dot.gallery.feature.settings.generated.resources.settings_trash_confirmation_requires_trash
import com.dot.gallery.feature.settings.generated.resources.settings_trash_confirmation_summary
import com.dot.gallery.feature.settings.generated.resources.settings_trash_confirmation_title
import com.dot.gallery.feature.settings.generated.resources.settings_trash_summary
import com.dot.gallery.feature.settings.generated.resources.settings_trash_title
import com.dot.gallery.feature.settings.generated.resources.trash
import com.dot.gallery.feature.settings.generated.resources.trash_confirmation_description
import com.dot.gallery.feature.settings.generated.resources.trash_confirmation_requires_trash_description
import com.dot.gallery.feature.settings.generated.resources.trash_enabled_description
import com.dot.gallery.feature.settings.generated.resources.use_last_opened_screen

private const val DETAIL_TRASH = "trash"
private const val DETAIL_TRASH_CONFIRM = "trash_confirm"
private const val DETAIL_DELETE_SCOPE = "delete_scope"
private const val DETAIL_VIBRATIONS = "vibrations"
private const val DETAIL_LAUNCH_SCREEN = "launch_screen"
private const val DETAIL_OPEN_KEYBOARD = "open_keyboard"
private const val DETAIL_SEARCH_SOURCES = "search_sources"

@OptIn(ExperimentalComposeUiApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsGeneralContent(
    state: SettingsGeneralState,
    actions: SettingsGeneralActions,
) {
    var detailKey by rememberSaveable { mutableStateOf<String?>(null) }

    var trashCanEnabled by rememberPreference(SettingsKeys.trashEnabled)
    var trashConfirmationEnabled by rememberPreference(SettingsKeys.trashConfirmEnabled)
    var deleteScope by rememberPreference(SettingsKeys.cloudDeleteScope)
    var allowVibrations by rememberPreference(SettingsKeys.allowVibrations)
    var lastScreen by rememberPreference(SettingsKeys.lastScreen)
    var forcedLastScreen by rememberPreference(SettingsKeys.forcedLastScreen)
    var autoOpenKeyboard by rememberPreference(SettingsKeys.autoOpenSearchKeyboard)

    when (detailKey) {
        DETAIL_LAUNCH_SCREEN -> {
            BackHandler { detailKey = null }
            ChooserPreferenceDetailScreen(
                title = stringResource(Res.string.set_default_launch_screen),
                description = stringResource(Res.string.launch_screen_description),
                options = listOf(
                    PreferenceOption(
                        LAUNCH_ROUTE_AUTO,
                        stringResource(Res.string.use_last_opened_screen),
                        !forcedLastScreen,
                        description = stringResource(Res.string.launch_auto_description),
                    ),
                    PreferenceOption(
                        state.timelineRoute,
                        stringResource(Res.string.launch_on_timeline),
                        forcedLastScreen && lastScreen == state.timelineRoute,
                        description = stringResource(Res.string.launch_on_timeline_description),
                    ),
                    PreferenceOption(
                        state.libraryRoute,
                        stringResource(Res.string.launch_on_library),
                        forcedLastScreen && normalizeLaunchRoute(lastScreen) == state.libraryRoute,
                        description = stringResource(Res.string.launch_on_library_description),
                    ),
                ),
                onOptionSelected = { selected ->
                    if (selected == LAUNCH_ROUTE_AUTO) {
                        forcedLastScreen = false
                        lastScreen = state.timelineRoute
                    } else {
                        forcedLastScreen = true
                        lastScreen = selected
                    }
                },
            )
        }
        DETAIL_OPEN_KEYBOARD -> {
            BackHandler { detailKey = null }
            SwitchPreferenceDetailScreen(
                title = stringResource(Res.string.auto_open_search_keyboard),
                isChecked = autoOpenKeyboard,
                onCheckedChange = { autoOpenKeyboard = it },
                description = stringResource(Res.string.auto_open_search_keyboard_description),
            )
        }
        DETAIL_TRASH -> {
            BackHandler { detailKey = null }
            SwitchPreferenceDetailScreen(
                title = stringResource(Res.string.settings_trash_title),
                isChecked = trashCanEnabled,
                onCheckedChange = { trashCanEnabled = it },
                description = stringResource(Res.string.trash_enabled_description),
            )
        }
        DETAIL_TRASH_CONFIRM -> {
            BackHandler { detailKey = null }
            SwitchPreferenceDetailScreen(
                title = stringResource(Res.string.settings_trash_confirmation_title),
                isChecked = trashConfirmationEnabled,
                onCheckedChange = { trashConfirmationEnabled = it },
                description = if (trashCanEnabled) {
                    stringResource(Res.string.trash_confirmation_description)
                } else {
                    stringResource(Res.string.trash_confirmation_requires_trash_description)
                },
                enabled = trashCanEnabled,
            )
        }
        DETAIL_DELETE_SCOPE -> {
            BackHandler { detailKey = null }
            ChooserPreferenceDetailScreen(
                title = stringResource(Res.string.settings_delete_scope_title),
                description = stringResource(Res.string.settings_delete_scope_summary),
                options = listOf(
                    PreferenceOption(
                        DELETE_SCOPE_ASK,
                        stringResource(Res.string.delete_scope_ask),
                        deleteScope == DELETE_SCOPE_ASK
                    ),
                    PreferenceOption(
                        DELETE_SCOPE_DEVICE,
                        stringResource(Res.string.delete_scope_from_device),
                        deleteScope == DELETE_SCOPE_DEVICE
                    ),
                    PreferenceOption(
                        DELETE_SCOPE_CLOUD,
                        stringResource(Res.string.delete_scope_from_cloud),
                        deleteScope == DELETE_SCOPE_CLOUD
                    ),
                    PreferenceOption(
                        DELETE_SCOPE_BOTH,
                        stringResource(Res.string.delete_scope_from_both),
                        deleteScope == DELETE_SCOPE_BOTH
                    ),
                ),
                onOptionSelected = { deleteScope = it },
            )
        }
        DETAIL_VIBRATIONS -> {
            BackHandler { detailKey = null }
            SwitchPreferenceDetailScreen(
                title = stringResource(Res.string.allow_vibrations),
                isChecked = allowVibrations,
                onCheckedChange = { allowVibrations = it },
                description = stringResource(Res.string.allow_vibrations_description),
            )
        }
        DETAIL_SEARCH_SOURCES -> {
            BackHandler { detailKey = null }
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Search sources") },
                        navigationIcon = {
                            IconButton(onClick = { detailKey = null }) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                            }
                        }
                    )
                }
            ) { innerPadding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item(key = "search_sources_header") {
                        com.dot.gallery.core.ui.components.SettingsItem(
                            item = SettingsEntity.Header(
                                title = "Choose which device storage and cloud accounts are included in Search & Smart Search results. Does not affect Home or Albums."
                            )
                        )
                    }
                    itemsIndexed(
                        state.searchSources,
                        key = { _, item -> item.key }
                    ) { index, source ->
                        val pos = when {
                            state.searchSources.size == 1 -> Position.Alone
                            index == 0 -> Position.Top
                            index == state.searchSources.lastIndex -> Position.Bottom
                            else -> Position.Middle
                        }
                        com.dot.gallery.core.ui.components.SettingsItem(
                            item = SettingsEntity.SwitchPreference(
                                title = source.title,
                                summary = source.subtitle,
                                isChecked = source.enabled,
                                onCheck = { checked -> actions.onToggleSearchSource(source.key, checked) },
                                screenPosition = pos,
                            )
                        )
                    }
                }
            }
        }
        else -> {
            GeneralListScreen(
                trashCanEnabled = trashCanEnabled,
                onTrashChange = { trashCanEnabled = it },
                trashConfirmationEnabled = trashConfirmationEnabled,
                onTrashConfirmChange = { trashConfirmationEnabled = it },
                deleteScope = deleteScope,
                allowVibrations = allowVibrations,
                onVibrationsChange = { allowVibrations = it },
                launchSummary = launchScreenSummary(
                    lastScreen = lastScreen,
                    forcedLastScreen = forcedLastScreen,
                    timelineRoute = state.timelineRoute,
                ),
                autoOpenKeyboard = autoOpenKeyboard,
                onAutoOpenKeyboardChange = { autoOpenKeyboard = it },
                searchSources = state.searchSources,
                supportsTrash = state.supportsTrash,
                onDetailClick = { detailKey = it },
                onOpenTrash = actions.onOpenTrash,
                searchRoute = actions.searchRoute,
                searchSink = actions.searchSink,
            )
        }
    }
}

@Composable
private fun GeneralListScreen(
    trashCanEnabled: Boolean,
    onTrashChange: (Boolean) -> Unit,
    trashConfirmationEnabled: Boolean,
    onTrashConfirmChange: (Boolean) -> Unit,
    deleteScope: String,
    allowVibrations: Boolean,
    onVibrationsChange: (Boolean) -> Unit,
    launchSummary: String,
    autoOpenKeyboard: Boolean,
    onAutoOpenKeyboardChange: (Boolean) -> Unit,
    searchSources: List<SearchSourceOption>,
    supportsTrash: Boolean,
    onDetailClick: (String) -> Unit,
    onOpenTrash: () -> Unit,
    searchRoute: String?,
    searchSink: ((String, List<String>) -> Unit)?,
) {
    val listState = rememberLazyListState()

    val launchScreenPref = rememberPreference(
        launchSummary,
        title = stringResource(Res.string.set_default_screen),
        icon = Icons.Outlined.Home,
        summary = launchSummary,
        onClick = { onDetailClick(DETAIL_LAUNCH_SCREEN) },
        screenPosition = Position.Top
    )

    val autoOpenKeyboardPref = rememberSwitchPreference(
        autoOpenKeyboard,
        title = stringResource(Res.string.auto_open_search_keyboard),
        icon = Icons.Outlined.Keyboard,
        summary = stringResource(Res.string.auto_open_search_keyboard_summary),
        isChecked = autoOpenKeyboard,
        onCheck = onAutoOpenKeyboardChange,
        onClick = { onDetailClick(DETAIL_OPEN_KEYBOARD) },
        screenPosition = if (searchSources.isNotEmpty()) Position.Middle else Position.Bottom
    )

    val enabledSearchCount = searchSources.count { it.enabled }
    val searchSourcesSummary = when {
        searchSources.isEmpty() -> "On this device"
        enabledSearchCount == searchSources.size -> "All sources (${searchSources.size})"
        else -> "$enabledSearchCount of ${searchSources.size} enabled"
    }
    val searchSourcesPref = rememberPreference(
        searchSourcesSummary,
        title = "Search sources",
        icon = Icons.Outlined.ManageSearch,
        summary = searchSourcesSummary,
        onClick = { onDetailClick(DETAIL_SEARCH_SOURCES) },
        screenPosition = Position.Bottom
    )

    val openTrashPref = rememberPreference(
        title = stringResource(Res.string.settings_open_trash),
        icon = Icons.Outlined.Delete,
        summary = stringResource(Res.string.settings_open_trash_summary),
        onClick = onOpenTrash,
        screenPosition = Position.Top,
    )

    val trashCanEnabledPref = rememberSwitchPreference(
        trashCanEnabled,
        title = stringResource(Res.string.settings_trash_title),
        icon = Icons.Outlined.RestoreFromTrash,
        summary = stringResource(Res.string.settings_trash_summary),
        isChecked = trashCanEnabled,
        onCheck = onTrashChange,
        onClick = { onDetailClick(DETAIL_TRASH) },
        screenPosition = Position.Middle
    )

    val trashConfirmationEnabledPref = rememberSwitchPreference(
        trashConfirmationEnabled,
        trashCanEnabled,
        title = stringResource(Res.string.settings_trash_confirmation_title),
        icon = Icons.Outlined.TaskAlt,
        summary = stringResource(
            if (trashCanEnabled) {
                Res.string.settings_trash_confirmation_summary
            } else {
                Res.string.settings_trash_confirmation_requires_trash
            }
        ),
        enabled = trashCanEnabled,
        isChecked = trashConfirmationEnabled,
        onCheck = onTrashConfirmChange,
        onClick = { onDetailClick(DETAIL_TRASH_CONFIRM) },
        screenPosition = Position.Bottom
    )

    val allowVibrationsPref = rememberSwitchPreference(
        allowVibrations,
        title = stringResource(Res.string.allow_vibrations),
        icon = Icons.Outlined.Vibration,
        summary = stringResource(Res.string.allow_vibrations_summary),
        isChecked = allowVibrations,
        onCheck = onVibrationsChange,
        onClick = { onDetailClick(DETAIL_VIBRATIONS) },
        screenPosition = Position.Top
    )

    val deleteScopeSummary = when (deleteScope) {
        DELETE_SCOPE_DEVICE -> stringResource(Res.string.delete_scope_from_device)
        DELETE_SCOPE_CLOUD -> stringResource(Res.string.delete_scope_from_cloud)
        DELETE_SCOPE_BOTH -> stringResource(Res.string.delete_scope_from_both)
        else -> stringResource(Res.string.delete_scope_ask)
    }
    val deleteScopePref = rememberPreference(
        deleteScope,
        title = stringResource(Res.string.settings_delete_scope_title),
        icon = Icons.Outlined.PhonelinkErase,
        summary = deleteScopeSummary,
        onClick = { onDetailClick(DETAIL_DELETE_SCOPE) },
        screenPosition = Position.Bottom
    )

    val startupHeader = stringResource(Res.string.settings_general_startup_header)
    val trashHeader = stringResource(Res.string.trash)
    val otherHeader = stringResource(Res.string.other)

    var reencodeMode by rememberPreference(SettingsKeys.reencodeQualityMode)
    var reencodeLossyQuality by rememberPreference(SettingsKeys.reencodeLossyQuality)
    var reencodeJxlEffort by rememberPreference(SettingsKeys.reencodeJxlEffort)
    val isManualQuality = reencodeMode == REENCODE_MODE_MANUAL
    val saveQualityHeaderTitle = stringResource(Res.string.reencode_quality_title)
    val manualQualityPref = rememberSwitchPreference(
        reencodeMode,
        title = stringResource(Res.string.reencode_quality_mode_manual),
        icon = Icons.Outlined.Tune,
        summary = stringResource(
            if (isManualQuality) Res.string.reencode_quality_summary
            else Res.string.reencode_quality_mode_auto_summary
        ),
        isChecked = isManualQuality,
        onCheck = { manual ->
            reencodeMode = if (manual) REENCODE_MODE_MANUAL else REENCODE_MODE_AUTO
        },
        screenPosition = if (isManualQuality) Position.Top else Position.Alone
    )
    val lossyQualityPref = remember(reencodeLossyQuality) {
        SettingsEntity.SeekPreference(
            title = "",
            icon = Icons.Outlined.HighQuality,
            currentValue = reencodeLossyQuality.toFloat(),
            minValue = 1f,
            maxValue = 100f,
            step = 0,
            valueMultiplier = 1,
            onSeek = { reencodeLossyQuality = it.roundToInt().coerceIn(1, 100) },
            screenPosition = Position.Middle
        )
    }.copy(title = stringResource(Res.string.reencode_quality_lossy))
    val jxlEffortPref = remember(reencodeJxlEffort) {
        SettingsEntity.SeekPreference(
            title = "",
            icon = Icons.Outlined.Speed,
            currentValue = reencodeJxlEffort.toFloat(),
            minValue = 1f,
            maxValue = 9f,
            step = 0,
            valueMultiplier = 1,
            onSeek = { reencodeJxlEffort = it.roundToInt().coerceIn(1, 9) },
            screenPosition = Position.Bottom
        )
    }.copy(title = stringResource(Res.string.reencode_quality_jxl_effort))

    val settingsList: SnapshotStateList<SettingsEntity> = remember(
        launchScreenPref, autoOpenKeyboardPref, searchSourcesPref, searchSources, startupHeader,
        openTrashPref, trashCanEnabledPref, trashConfirmationEnabledPref,
        allowVibrationsPref, deleteScopePref, trashHeader, otherHeader,
        supportsTrash, saveQualityHeaderTitle, manualQualityPref, lossyQualityPref,
        jxlEffortPref, isManualQuality,
    ) {
        mutableStateListOf<SettingsEntity>().apply {
            add(SettingsEntity.Header(title = startupHeader))
            add(launchScreenPref)
            add(autoOpenKeyboardPref)
            if (searchSources.isNotEmpty()) {
                add(searchSourcesPref)
            }
            if (supportsTrash) {
                add(SettingsEntity.Header(title = trashHeader))
                add(openTrashPref)
                add(trashCanEnabledPref)
                add(trashConfirmationEnabledPref)
            }
            add(SettingsEntity.Header(title = saveQualityHeaderTitle))
            add(manualQualityPref)
            if (isManualQuality) {
                add(lossyQualityPref)
                add(jxlEffortPref)
            }
            add(SettingsEntity.Header(title = otherHeader))
            add(allowVibrationsPref)
            add(deleteScopePref)
        }
    }

    BaseSettingsScreen(
        title = stringResource(Res.string.settings_general),
        settingsList = settingsList,
        listState = listState,
        searchRoute = searchRoute,
        searchSink = searchSink,
    )
}

/** The launch-screen row's summary: the forced screen's label, or the "last screen" label. */
@Composable
private fun launchScreenSummary(
    lastScreen: String,
    forcedLastScreen: Boolean,
    timelineRoute: String,
): String = when {
    !forcedLastScreen -> stringResource(Res.string.launch_auto)
    lastScreen == timelineRoute -> stringResource(Res.string.launch_on_timeline)
    else -> stringResource(Res.string.launch_on_library)
}
