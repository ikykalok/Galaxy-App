---
trigger: glob
globs: "**/ui/theme/**, **/settings/**"
---

# Theme & Settings UI Rules (`**/ui/theme/**`, `**/settings/**`)
- **Fresh-Install Theme Default:** Keep `ThemeMode.LIGHT` as the fresh-install default. Support all 9 modes (`NOTHING`, `NOTHING LIGHT`, `Follow system`, `Light`, `Dark`, `AMOLED`, `Monochrome`, `Monochrome OLED`, `NoType` 1-column card) and lock `Dynamic` on curated/monochrome themes.
- **Eco Music Palette & Smooth Ink Reveal:** Use local `mutableFloatStateOf` during `EcoHueSlider` / `EcoDottedSpeedSlider` drags and persist to DataStore only on release (`on*Finished`) in one atomic `edit { }` transaction. Keep `controller.progress.value` reads inside `graphicsLayer { }` / `Canvas { }` inside `InkTransitionOverlay` (0 Compose recompositions per frame).
- **KMP Boundaries & Delegated Properties:** Keep `commonMain` screens (`SettingsGeneralContent.kt`, `SettingsScreenContent.kt`) free of Android imports, and assign Kotlin `by` delegated properties to a local `val` before null/type checks instead of relying on smart casts.
- **Icon Resources & Locked App Name:** Never add any app name switcher (name stays `Galaxy`), and ensure custom `preview_icon_*` drawables stay listed in `app/androidApp/src/main/res/raw/keep.xml`.
