package com.dot.gallery.app.presentation.settings.subsettings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.dot.gallery.R

data class AppIconOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val aliasClassName: String,
    @param:DrawableRes val previewRes: Int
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
            previewRes = R.drawable.ic_galaxy_logo
        ),
        AppIconOption(
            id = "billie",
            title = "Billie Eilish",
            subtitle = "Playful candid with pink bow",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityBillie",
            previewRes = R.drawable.preview_icon_billie
        ),
        AppIconOption(
            id = "sabrina",
            title = "Sabrina Classic",
            subtitle = "Glamorous blue-backdrop portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivitySabrina",
            previewRes = R.drawable.preview_icon_sabrina
        ),
        AppIconOption(
            id = "sabrina2",
            title = "Sabrina Smile",
            subtitle = "Candid backstage smile icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivitySabrina2",
            previewRes = R.drawable.preview_icon_sabrina2
        ),
        AppIconOption(
            id = "sadie",
            title = "Sadie Sink",
            subtitle = "Warm red-hair portrait icon",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivitySadie",
            previewRes = R.drawable.preview_icon_sadie
        ),
        AppIconOption(
            id = "wierd_cat",
            title = "Spiral Cat",
            subtitle = "Quirky monochrome spiral cat",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityWierdCat",
            previewRes = R.drawable.preview_icon_wierd_cat
        ),
        AppIconOption(
            id = "marilyn_pop",
            title = "Marilyn Pop",
            subtitle = "Vibrant pink & blue pop-art portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityMarilynPop",
            previewRes = R.drawable.preview_icon_marilyn_pop
        ),
        AppIconOption(
            id = "emerald_studio",
            title = "Emerald Studio",
            subtitle = "Moody editorial studio portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityEmeraldStudio",
            previewRes = R.drawable.preview_icon_emerald_studio
        ),
        AppIconOption(
            id = "starlight_smile",
            title = "Starlight Smile",
            subtitle = "Radiant portrait with bokeh lights",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityStarlightSmile",
            previewRes = R.drawable.preview_icon_starlight_smile
        ),
        AppIconOption(
            id = "crimson_bridal",
            title = "Crimson Bridal",
            subtitle = "Rich red & gold traditional portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCrimsonBridal",
            previewRes = R.drawable.preview_icon_crimson_bridal
        ),
        AppIconOption(
            id = "golden_spiral",
            title = "Golden Spiral",
            subtitle = "Warm aesthetic with woven backdrop",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityGoldenSpiral",
            previewRes = R.drawable.preview_icon_golden_spiral
        ),
        AppIconOption(
            id = "amber_glow",
            title = "Amber Glow",
            subtitle = "Warm sunlit close-up portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityAmberGlow",
            previewRes = R.drawable.preview_icon_amber_glow
        ),
        AppIconOption(
            id = "coastal_sun",
            title = "Coastal Sun",
            subtitle = "Golden hour coastal rock portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityCoastalSun",
            previewRes = R.drawable.preview_icon_coastal_sun
        ),
        AppIconOption(
            id = "retro_shades",
            title = "Retro Shades",
            subtitle = "Bold vintage-style studio portrait",
            aliasClassName = "com.dot.gallery.app.presentation.main.MainActivityRetroShades",
            previewRes = R.drawable.preview_icon_retro_shades
        )
    )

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
                    pm.setComponentEnabledSetting(
                        ComponentName(pkgName, option.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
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
