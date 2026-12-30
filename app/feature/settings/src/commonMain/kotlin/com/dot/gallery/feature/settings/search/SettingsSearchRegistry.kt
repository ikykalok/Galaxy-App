/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.feature.settings.search

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-lifetime registry of settings titles discovered at runtime so opened settings
 * screens supplement the built-in Settings search catalog immediately.
 */
object SettingsSearchRegistry {

    private val _entries = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val entries: StateFlow<Map<String, List<String>>> = _entries.asStateFlow()

    /** Replace the known setting titles for [route]. Empty titles clear the entry. */
    fun register(route: String, titles: List<String>) {
        val normalized = titles.filter(String::isNotBlank).distinct()
        _entries.update { current ->
            if (normalized.isEmpty()) {
                current - route
            } else {
                current + (route to normalized)
            }
        }
    }

    /** Immutable snapshot of route -> setting titles for synchronous index building. */
    fun snapshot(): Map<String, List<String>> = entries.value
}

enum class SettingsSearchTarget {
    SETTINGS,
    APPEARANCE,
    APP_ICON,
    APP_FONT,
    THEME_AND_COLOURS,
    GENERAL,
    TIMELINE_ALBUMS,
    MEDIA_VIEWER,
    GESTURES,
    SECURITY,
    BACKUP,
    SMART_FEATURES,
    CLOUD_ACCOUNTS,
    ABOUT,
}

data class SettingsSearchItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val target: SettingsSearchTarget? = null,
    val route: String? = null,
    val keywords: List<String> = emptyList(),
)

object SettingsSearchCatalog {

    val staticEntries: List<SettingsSearchItem> = listOf(
        SettingsSearchItem(
            id = "appearance",
            title = "Appearance",
            subtitle = "App icon, font, theme, visual effects and navigation",
            target = SettingsSearchTarget.APPEARANCE,
            keywords = listOf(
                "theme", "appearance", "blur", "fancy blur", "navbar", "navigation",
                "old navbar", "auto hide", "dual pane", "contrast", "auto contrast",
                "shared elements", "high refresh rate", "120hz", "90hz", "map appearance",
            ),
        ),
        SettingsSearchItem(
            id = "app_icon",
            title = "App Icon",
            subtitle = "Choose your launcher icon or create a custom icon",
            target = SettingsSearchTarget.APP_ICON,
            keywords = listOf("icon", "launcher", "custom icon", "shortcut"),
        ),
        SettingsSearchItem(
            id = "app_font",
            title = "App Font",
            subtitle = "System Default, Google Sans, Sans Flex, Outfit, Plus Jakarta Sans or Custom font",
            target = SettingsSearchTarget.APP_FONT,
            keywords = listOf("font", "typography", "typeface", "ttf", "otf", "import font"),
        ),
        SettingsSearchItem(
            id = "theme_colours",
            title = "Theme & Colours",
            subtitle = "Light, Dark, AMOLED, NOTHING, Monochrome, NoType, Dynamic palette & Ink Transition",
            target = SettingsSearchTarget.THEME_AND_COLOURS,
            keywords = listOf(
                "theme", "colour", "color", "palette", "dynamic", "amoled", "oled",
                "nothing", "monochrome", "notype", "ink", "transition", "speed", "dark mode", "light mode",
            ),
        ),
        SettingsSearchItem(
            id = "general",
            title = "General",
            subtitle = "Launch screen, trash, save quality, vibrations & delete behavior",
            target = SettingsSearchTarget.GENERAL,
            keywords = listOf(
                "general", "launch", "launch screen", "startup", "auto open keyboard", "search keyboard",
                "trash", "trash confirmation", "vibrations", "delete scope", "archive",
                "save quality", "jxl", "jxl effort", "lossless", "reencode", "quality",
            ),
        ),
        SettingsSearchItem(
            id = "timeline_albums",
            title = "Timeline & albums",
            subtitle = "Month highlights, recaps, per-album view overrides, grid layout & date format",
            target = SettingsSearchTarget.TIMELINE_ALBUMS,
            keywords = listOf(
                "timeline", "albums", "grid", "column", "date", "format", "iso", "capture date", "story",
                "month highlights", "recap", "places", "album override", "sort", "filter",
                "group similar", "gif animation", "raw", "edited copies", "burst", "cloud local",
                "merge albums", "sections", "media type albums", "date headers", "selection titles",
                "auto hide searchbar",
            ),
        ),
        SettingsSearchItem(
            id = "media_viewer",
            title = "Media viewer",
            subtitle = "Brightness, video playback, HDR, QR/barcode reading, slideshow & visual search",
            target = SettingsSearchTarget.MEDIA_VIEWER,
            keywords = listOf(
                "viewer", "video", "hdr", "slideshow", "ken burns", "autoplay", "loop", "mute", "wifi",
                "brightness", "full brightness", "date header", "dark media viewer",
                "code scan", "qr", "barcode", "surface rebind", "action bar", "smoothing", "visual search",
            ),
        ),
        SettingsSearchItem(
            id = "gestures",
            title = "Gestures",
            subtitle = "Taps, swipes and long-press actions in the viewer",
            target = SettingsSearchTarget.GESTURES,
            keywords = listOf("gestures", "swipe", "tap", "long press", "double tap", "zoom"),
        ),
        SettingsSearchItem(
            id = "security",
            title = "Security & privacy",
            subtitle = "Secure mode, sandboxing, metadata isolation, encryption, private folder & vault",
            target = SettingsSearchTarget.SECURITY,
            keywords = listOf("security", "privacy", "vault", "lock", "biometric", "encryption", "private", "sandbox"),
        ),
        SettingsSearchItem(
            id = "backup",
            title = "Backup & restore",
            subtitle = "Back up settings, library data, album views, cloud accounts & vaults",
            target = SettingsSearchTarget.BACKUP,
            keywords = listOf("backup", "restore", "export", "import", "health"),
        ),
        SettingsSearchItem(
            id = "cloud_accounts",
            title = "Cloud accounts",
            subtitle = "Google Photos, Google Drive, Dropbox, MEGA, Tele2Drive, Immich and more",
            target = SettingsSearchTarget.CLOUD_ACCOUNTS,
            keywords = listOf("cloud", "google", "drive", "photos", "dropbox", "mega", "tele2drive", "telegram", "immich", "nextcloud", "owncloud", "webdav", "smb", "nfs", "loopback"),
        ),
        SettingsSearchItem(
            id = "smart_features",
            title = "Smart features",
            subtitle = "EmbeddingGemma 2, CLIP, YuNet & SFace people grouping, OCR v6 & remote inference",
            target = SettingsSearchTarget.SMART_FEATURES,
            keywords = listOf(
                "smart", "ai", "models", "search", "categories", "people", "ocr", "text recognition",
                "embeddinggemma", "yunet", "sface", "clip", "handover", "remote inference", "duplicates",
            ),
        ),
        SettingsSearchItem(
            id = "about",
            title = "About",
            subtitle = "Version, developer & support links",
            target = SettingsSearchTarget.ABOUT,
            keywords = listOf("about", "version", "developer", "alok", "ikykalok", "support"),
        ),
    )

    fun build(registered: Map<String, List<String>>): List<SettingsSearchItem> {
        val dynamicItems = registered.flatMap { (route, titles) ->
            titles.mapIndexed { idx, title ->
                SettingsSearchItem(
                    id = "reg_${route}_$idx",
                    title = title,
                    subtitle = "Setting",
                    route = route,
                )
            }
        }
        return staticEntries + dynamicItems
    }

    fun search(items: List<SettingsSearchItem>, query: String, limit: Int = 40): List<SettingsSearchItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return items
            .mapNotNull { item ->
                val t = item.title.lowercase()
                val s = item.subtitle.lowercase()
                val k = item.keywords.any { it.contains(q) }
                val score = when {
                    t == q -> 100
                    t.startsWith(q) -> 90
                    t.contains(q) -> 80
                    k -> 70
                    s.contains(q) -> 60
                    else -> 0
                }
                if (score > 0) score to item else null
            }
            .sortedByDescending { it.first }
            .distinctBy { it.second.title.lowercase() to (it.second.target ?: it.second.route) }
            .take(limit)
            .map { it.second }
    }
}
