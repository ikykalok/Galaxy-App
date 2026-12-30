package com.dot.gallery.cloud.core

/**
 * Shared top-level folder visibility and search-source identity helpers.
 * Pure Kotlin (commonMain) so domain, data, UI, and feature modules share one source of truth.
 */
data class CloudTopLevelFolder(
    val folderId: String,
    val name: String,
    val mediaCount: Int = 0,
    val isMainRoot: Boolean = false
)

object CloudFolderVisibility {
    const val ROOT_MAIN_ID = "__ROOT_MAIN__"
    const val ROOT_MAIN_LABEL = "Main"
    const val SEARCH_LOCAL_KEY = "local"

    fun searchCloudKey(configId: Long): String = "cloud_$configId"

    /**
     * Resolves a cloud item's top-level folder key from its relative/display path:
     * - Direct files inside account root (no directory slash) -> [ROOT_MAIN_ID] ("Main")
     * - Files in `/Folder/...` or `Folder/Sub/...` -> top-level `"Folder"`
     */
    fun topLevelKeyForPath(path: String, providerTypeName: String = ""): String {
        var clean = path.trim().trimStart('/')
        if (providerTypeName == "MEGA" && clean.startsWith("MEGA/")) {
            clean = clean.removePrefix("MEGA/")
        }
        val slash = clean.indexOf('/')
        return if (slash <= 0) ROOT_MAIN_ID else clean.substring(0, slash)
    }
}
