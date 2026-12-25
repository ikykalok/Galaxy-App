/*
 * SPDX-FileCopyrightText: 2023-2026 IacobIacob01
 * SPDX-License-Identifier: Apache-2.0
 */

package com.dot.gallery.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private val customFontCache = ConcurrentHashMap<String, FontFamily>()

actual fun loadCustomFontFamily(path: String): FontFamily? {
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.exists()) return null
    val cacheKey = "$path@${file.lastModified()}"
    customFontCache[cacheKey]?.let { return it }
    return runCatching {
        val typeface = Typeface.createFromFile(file)
        FontFamily(androidx.compose.ui.text.font.Typeface(typeface)).also {
            customFontCache[cacheKey] = it
        }
    }.getOrNull()
}
