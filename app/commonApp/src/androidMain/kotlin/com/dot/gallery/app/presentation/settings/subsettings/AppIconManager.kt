package com.dot.gallery.app.presentation.settings.subsettings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

data class AppIconOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val aliasClassName: String,
    val previewResName: String,
    val previewResType: String = "drawable"
)

object AppIconManager {
    private const val PREFS_NAME = "galaxy_app_icon_prefs"
    private const val KEY_SELECTED_ICON = "selected_app_icon_id"
    private const val DEFAULT_ICON_ID = "default"

    val options: List<AppIconOption> = listOf(
        AppIconOption(
            id = "default",
            title = "Default Icon",
            subtitle = "The official Galaxy icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityDefault",
            previewResName = "ic_launcher",
            previewResType = "mipmap"
        ),
        AppIconOption(
            id = "c01",
            title = "Scandinavian Vista",
            subtitle = "Minimalist Nordic landscape artwork",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom01",
            previewResName = "preview_icon_c01"
        ),
        AppIconOption(
            id = "c02",
            title = "Watercolor Bloom",
            subtitle = "Soft hand-painted watercolor aesthetic",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom02",
            previewResName = "preview_icon_c02"
        ),
        AppIconOption(
            id = "c03",
            title = "Poetic Dusk",
            subtitle = "Expressive digital art portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom03",
            previewResName = "preview_icon_c03"
        ),
        AppIconOption(
            id = "c04",
            title = "Japandi Calm",
            subtitle = "Warm minimalist Japandi art piece",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom04",
            previewResName = "preview_icon_c04"
        ),
        AppIconOption(
            id = "c05",
            title = "Studio Horizon",
            subtitle = "Clean contemporary editorial artwork",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom05",
            previewResName = "preview_icon_c05"
        ),
        AppIconOption(
            id = "c06",
            title = "Gallery Frame",
            subtitle = "Classic fine-art gallery composition",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom06",
            previewResName = "preview_icon_c06"
        ),
        AppIconOption(
            id = "c07",
            title = "Stoic Echo",
            subtitle = "Philosophical vintage art illustration",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom07",
            previewResName = "preview_icon_c07"
        ),
        AppIconOption(
            id = "c08",
            title = "Artisan Print",
            subtitle = "Curated vintage poster aesthetic",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom08",
            previewResName = "preview_icon_c08"
        ),
        AppIconOption(
            id = "c09",
            title = "Tranquil Sea",
            subtitle = "Serene deep-blue ocean painting",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom09",
            previewResName = "preview_icon_c09"
        ),
        AppIconOption(
            id = "c10",
            title = "Renaissance Sky",
            subtitle = "Classical fresco-inspired artwork",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom10",
            previewResName = "preview_icon_c10"
        ),
        AppIconOption(
            id = "c11",
            title = "Museum Classic",
            subtitle = "Heritage oil painting collection",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom11",
            previewResName = "preview_icon_c11"
        ),
        AppIconOption(
            id = "c12",
            title = "Pastoral Canvas",
            subtitle = "Timeless museum landscape painting",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom12",
            previewResName = "preview_icon_c12"
        ),
        AppIconOption(
            id = "c13",
            title = "Balanced Ember",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom13",
            previewResName = "preview_icon_c13"
        ),
        AppIconOption(
            id = "c14",
            title = "Deep Cascade",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom14",
            previewResName = "preview_icon_c14"
        ),
        AppIconOption(
            id = "c15",
            title = "Balanced Dusk",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom15",
            previewResName = "preview_icon_c15"
        ),
        AppIconOption(
            id = "c16",
            title = "Balanced Opal",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom16",
            previewResName = "preview_icon_c16"
        ),
        AppIconOption(
            id = "c17",
            title = "Balanced Saffron",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom17",
            previewResName = "preview_icon_c17"
        ),
        AppIconOption(
            id = "c18",
            title = "Balanced Cobalt",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom18",
            previewResName = "preview_icon_c18"
        ),
        AppIconOption(
            id = "c19",
            title = "Balanced Indigo",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom19",
            previewResName = "preview_icon_c19"
        ),
        AppIconOption(
            id = "c20",
            title = "Balanced Coral",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom20",
            previewResName = "preview_icon_c20"
        ),
        AppIconOption(
            id = "c21",
            title = "Deep Ivory",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom21",
            previewResName = "preview_icon_c21"
        ),
        AppIconOption(
            id = "c22",
            title = "Warm Obsidian",
            subtitle = "Warm Crimson uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom22",
            previewResName = "preview_icon_c22"
        ),
        AppIconOption(
            id = "c23",
            title = "Balanced Meadow",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom23",
            previewResName = "preview_icon_c23"
        ),
        AppIconOption(
            id = "c24",
            title = "Balanced Terra",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom24",
            previewResName = "preview_icon_c24"
        ),
        AppIconOption(
            id = "c25",
            title = "Balanced Canyon",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom25",
            previewResName = "preview_icon_c25"
        ),
        AppIconOption(
            id = "c26",
            title = "Deep Lagoon",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom26",
            previewResName = "preview_icon_c26"
        ),
        AppIconOption(
            id = "c27",
            title = "Balanced Mist",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom27",
            previewResName = "preview_icon_c27"
        ),
        AppIconOption(
            id = "c30",
            title = "Deep Halo",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom30",
            previewResName = "preview_icon_c30"
        ),
        AppIconOption(
            id = "c31",
            title = "Balanced Echo",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom31",
            previewResName = "preview_icon_c31"
        ),
        AppIconOption(
            id = "c32",
            title = "Deep Pulse",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom32",
            previewResName = "preview_icon_c32"
        ),
        AppIconOption(
            id = "c33",
            title = "Balanced Drift",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom33",
            previewResName = "preview_icon_c33"
        ),
        AppIconOption(
            id = "c34",
            title = "Balanced Bloom",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom34",
            previewResName = "preview_icon_c34"
        ),
        AppIconOption(
            id = "c35",
            title = "Balanced Spark",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom35",
            previewResName = "preview_icon_c35"
        ),
        AppIconOption(
            id = "c36",
            title = "Balanced Slate",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom36",
            previewResName = "preview_icon_c36"
        ),
        AppIconOption(
            id = "c37",
            title = "Balanced Quartz",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom37",
            previewResName = "preview_icon_c37"
        ),
        AppIconOption(
            id = "c38",
            title = "Deep Moss",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom38",
            previewResName = "preview_icon_c38"
        ),
        AppIconOption(
            id = "c39",
            title = "Balanced Amber",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom39",
            previewResName = "preview_icon_c39"
        ),
        AppIconOption(
            id = "c40",
            title = "Deep Jade",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom40",
            previewResName = "preview_icon_c40"
        ),
        AppIconOption(
            id = "c41",
            title = "Bright Ruby",
            subtitle = "Bright Pastel uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom41",
            previewResName = "preview_icon_c41"
        ),
        AppIconOption(
            id = "c42",
            title = "Bright Pearl",
            subtitle = "Bright Pastel uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom42",
            previewResName = "preview_icon_c42"
        ),
        AppIconOption(
            id = "c43",
            title = "Deep Flint",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom43",
            previewResName = "preview_icon_c43"
        ),
        AppIconOption(
            id = "c44",
            title = "Deep Sienna",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom44",
            previewResName = "preview_icon_c44"
        ),
        AppIconOption(
            id = "c45",
            title = "Deep Ochre",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom45",
            previewResName = "preview_icon_c45"
        ),
        AppIconOption(
            id = "c46",
            title = "Deep Azure",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom46",
            previewResName = "preview_icon_c46"
        ),
        AppIconOption(
            id = "c47",
            title = "Deep Breeze",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom47",
            previewResName = "preview_icon_c47"
        ),
        AppIconOption(
            id = "c48",
            title = "Bright Crest",
            subtitle = "Bright Pastel uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom48",
            previewResName = "preview_icon_c48"
        ),
        AppIconOption(
            id = "c49",
            title = "Balanced Grove",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom49",
            previewResName = "preview_icon_c49"
        ),
        AppIconOption(
            id = "c50",
            title = "Bright Haven",
            subtitle = "Bright Pastel uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom50",
            previewResName = "preview_icon_c50"
        ),
        AppIconOption(
            id = "c51",
            title = "Deep Peak",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom51",
            previewResName = "preview_icon_c51"
        ),
        AppIconOption(
            id = "c52",
            title = "Balanced Ridge",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom52",
            previewResName = "preview_icon_c52"
        ),
        AppIconOption(
            id = "c53",
            title = "Deep Shore",
            subtitle = "Deep Cobalt uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom53",
            previewResName = "preview_icon_c53"
        ),
        AppIconOption(
            id = "c54",
            title = "Balanced Vale",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom54",
            previewResName = "preview_icon_c54"
        ),
        AppIconOption(
            id = "c55",
            title = "Balanced Velvet",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom55",
            previewResName = "preview_icon_c55"
        ),
        AppIconOption(
            id = "c56",
            title = "Balanced Solstice",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom56",
            previewResName = "preview_icon_c56"
        ),
        AppIconOption(
            id = "c57",
            title = "Balanced Aura",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom57",
            previewResName = "preview_icon_c57"
        ),
        AppIconOption(
            id = "c58",
            title = "Balanced Mirage",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom58",
            previewResName = "preview_icon_c58"
        ),
        AppIconOption(
            id = "c59",
            title = "Balanced Prism",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom59",
            previewResName = "preview_icon_c59"
        ),
        AppIconOption(
            id = "c62",
            title = "Balanced Nocturne",
            subtitle = "Balanced Classic uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom62",
            previewResName = "preview_icon_c62"
        ),
        AppIconOption(
            id = "c28",
            title = "Golden Mirage",
            subtitle = "Golden Amber uncropped square art icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom28",
            previewResName = "preview_icon_c28"
        ),
        AppIconOption(
            id = "c60",
            title = "Paper Wash",
            subtitle = "Soft textured watercolor paper icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCustom60",
            previewResName = "preview_icon_c60"
        )
    )

    fun loadPreviewDrawable(context: Context, option: AppIconOption): Drawable? {
        val resId = context.resources.getIdentifier(
            option.previewResName,
            option.previewResType,
            context.packageName
        )
        return if (resId != 0) AppCompatResources.getDrawable(context, resId) else null
    }

    private val previewCache = ConcurrentHashMap<String, ImageBitmap>()

    fun getCachedPreviewBitmap(iconId: String): ImageBitmap? = previewCache[iconId]

    fun loadPreviewBitmap(context: Context, option: AppIconOption, sizePx: Int = 192): ImageBitmap? {
        previewCache[option.id]?.let { return it }
        val resId = context.resources.getIdentifier(
            option.previewResName,
            option.previewResType,
            context.packageName
        )
        if (resId == 0) return null
        val bitmap = if (option.previewResType == "drawable") {
            BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap()
        } else {
            AppCompatResources.getDrawable(context, resId)
                ?.toBitmap(width = sizePx, height = sizePx)
                ?.asImageBitmap()
        }
        if (bitmap != null) {
            previewCache[option.id] = bitmap
        }
        return bitmap
    }

    fun getSelectedIconId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SELECTED_ICON, DEFAULT_ICON_ID) ?: DEFAULT_ICON_ID
        return if (options.any { it.id == saved }) saved else DEFAULT_ICON_ID
    }

    fun getSelectedOption(context: Context): AppIconOption {
        val id = getSelectedIconId(context)
        return options.firstOrNull { it.id == id } ?: options.first()
    }

    fun setAppIcon(context: Context, iconId: String): Boolean {
        val targetOption = options.firstOrNull { it.id == iconId } ?: return false
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val pkgName = appContext.packageName

        return try {
            pm.setComponentEnabledSetting(
                ComponentName(pkgName, targetOption.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            for (option in options) {
                if (option.id != targetOption.id) {
                    try {
                        pm.setComponentEnabledSetting(
                            ComponentName(pkgName, option.aliasClassName),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    } catch (_: Exception) {
                    }
                }
            }

            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SELECTED_ICON, targetOption.id)
                .apply()

            true
        } catch (_: Exception) {
            false
        }
    }
}
