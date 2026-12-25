# Galaxy v1.0.8

## What's New
- **GPU-Accelerated Organic Ink-Spread Theme Transition:** Re-engineered `InkTransitionHost` using asynchronous `PixelCopy` GPU framebuffer capture and an Android 13+ AGSL `RuntimeShader` fragment mask (plus zero-allocation offscreen path fallback on Android 10–12), eliminating the 2–3s UI freeze and gliding smoothly at 90Hz/120Hz across all 9 themes.
- **Working `Dynamic` Colour Palette & Multi-Color Swatches:** Fixed Material You dynamic palette precedence inside `GalleryTheme` and restored selectable Wallpaper & Curated Colour Swatches directly inside `Settings -> Appearance -> Theme & Colours` (locked cleanly for `NOTHING`, `NOTHING LIGHT`, `Monochrome`, `Monochrome OLED`, and `NoType`).
- **Cleaner Settings & Appearance:** Completely removed `Help` (`Tutorials and tips`) from Settings, search, navigation, and APK, and removed duplicate legacy Theme, AMOLED, and Colors controls from `Settings -> Appearance`.
- **Single-Column `NoType` Theme Card:** Resized the `NoType` card in `Theme & Colours` to match the exact 1-column grid card geometry of the other themes.

## Performance & Stability
- **Unrestricted `mmap` Runtime Packaging:** Re-enabled uncompressed native libraries (`jniLibs.useLegacyPackaging = false`) and uncompressed DEX (`dex.useLegacyPackaging = false`) for instant native codec `mmap` loading alongside Baseline Profiles (`baseline.prof`).
- **Faster Image Loading & Smooth UI:** Expanded Sketch disk cache (`256 MB`) & parallel decode limit, moved App Icon preview decoding off the main thread onto `Dispatchers.IO`, cached custom font loading in memory, and eliminated first-frame stretch flicker on `SquashSwitch`.

## Installation & Update Notes
- Permanently signed with the official Galaxy release key (`versionCode = 94`, `arm64-v8a`) — installs cleanly over `v1.0.7` and earlier releases without uninstalling.
