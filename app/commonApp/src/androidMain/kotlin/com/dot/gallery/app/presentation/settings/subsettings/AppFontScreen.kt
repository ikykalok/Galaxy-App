package com.dot.gallery.app.presentation.settings.subsettings

import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dot.gallery.core.ui.settings.rememberPreference
import com.dot.gallery.domain.settings.SettingsKeys
import com.dot.gallery.ui.theme.AppFont
import com.dot.gallery.ui.theme.GoogleSansExpressiveFontFamily
import com.dot.gallery.ui.theme.OutfitFontFamily
import com.dot.gallery.ui.theme.PlusJakartaSansFontFamily
import com.dot.gallery.ui.theme.SansFlexFontFamily
import com.dot.gallery.ui.theme.resolveAppFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private data class FontOptionItem(
    val font: AppFont,
    val title: String,
    val description: String,
    val previewFamily: FontFamily,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppFontScreen(
    navigateUp: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFontValue by rememberPreference(SettingsKeys.appFont)
    var customFontPath by rememberPreference(SettingsKeys.customFontPath)
    var useSystemFont by rememberPreference(SettingsKeys.useSystemFont)

    val selectedFont = AppFont.fromValue(selectedFontValue)
    val activeFontFamily = resolveAppFontFamily(selectedFont, customFontPath)

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }
                    fontsDir.listFiles()?.forEach { old ->
                        if (old.name.startsWith("custom_font")) old.delete()
                    }
                    val destFile = File(fontsDir, "custom_font_${System.currentTimeMillis()}.ttf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    } ?: return@runCatching null
                    // Validate font file can be loaded
                    Typeface.createFromFile(destFile)
                    destFile.absolutePath
                }.getOrNull()
            }
            if (savedPath != null) {
                customFontPath = savedPath
                selectedFontValue = AppFont.CUSTOM.value
                useSystemFont = false
                Toast.makeText(context, "Custom font imported", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Invalid font file (.ttf / .otf)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val options = listOf(
        FontOptionItem(AppFont.SYSTEM, "System Default", "Use the default system font", FontFamily.Default),
        FontOptionItem(AppFont.GOOGLE_SANS, "Google Sans", "Use Google Sans font", GoogleSansExpressiveFontFamily),
        FontOptionItem(AppFont.SANS_FLEX, "Sans Flex", "Use Sans Flex font", SansFlexFontFamily),
        FontOptionItem(AppFont.OUTFIT, "Outfit", "Use Outfit font", OutfitFontFamily),
        FontOptionItem(AppFont.PLUS_JAKARTA_SANS, "Plus Jakarta Sans", "Use Plus Jakarta Sans font", PlusJakartaSansFontFamily),
        FontOptionItem(
            AppFont.CUSTOM,
            "Custom",
            "Use a custom font",
            if (customFontPath.isNotBlank()) resolveAppFontFamily(AppFont.CUSTOM, customFontPath) else FontFamily.Default
        ),
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "App Font",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = navigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                    Text(
                        text = "TYPOGRAPHY PREVIEW",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )

                    Text(
                        text = "The quick brown fox jumps over the lazy dog",
                        fontFamily = activeFontFamily,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )

                    Text(
                        text = "Expressive typeface is applied to display, headlines, and titles. Body copy and labels remain in the system font for maximum readability.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "FONT SELECTION",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEachIndexed { index, item ->
                    val isFirst = index == 0
                    val isLast = index == options.lastIndex
                    val isSelected = selectedFont == item.font

                    val shape = RoundedCornerShape(
                        topStart = if (isFirst) 24.dp else 4.dp,
                        topEnd = if (isFirst) 24.dp else 4.dp,
                        bottomStart = if (isLast) 24.dp else 4.dp,
                        bottomEnd = if (isLast) 24.dp else 4.dp,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable {
                                if (item.font == AppFont.CUSTOM && customFontPath.isBlank()) {
                                    fontPickerLauncher.launch(
                                        arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")
                                    )
                                } else {
                                    selectedFontValue = item.font.value
                                    useSystemFont = (item.font == AppFont.SYSTEM)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontFamily = item.previewFamily,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = item.description,
                                fontFamily = item.previewFamily,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (item.font == AppFont.CUSTOM) {
                            TextButton(
                                onClick = {
                                    fontPickerLauncher.launch(
                                        arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")
                                    )
                                }
                            ) {
                                Text("Import Custom Font")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
