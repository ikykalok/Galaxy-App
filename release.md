# Galaxy v1.0.3

## What's New
- **Custom App Icon Picker:** Added a dedicated **App Icon** screen inside **Settings → Appearance** with a segmented Material 3 card layout, crisp square preview thumbnails, radio selection, and 14 selectable launcher icons (the official Galaxy icon + 13 newly curated custom icons).
- **Safe Instant Icon Switching:** Crash-proof `PackageManager` alias switching with persistent state and zero duplicate home-screen icons.

## Performance & Stability
- **Zero-Compromise Speed & Smoothness:** Enabled uncompressed native libraries (`jniLibs`) and DEX packaging (`useLegacyPackaging = false`) for faster direct `mmap` startup, smoother 90Hz/120Hz scrolling, and snappier screen transitions alongside `baseline.prof` AOT optimization.
- **Bug Fixes:** Resolved resource lookup, navigation wiring, and layout polish issues across Appearance and Settings.

## Installation & Update Notes
- Permanently signed with the official Galaxy release keystore — install directly over previous Galaxy versions without uninstalling.
- Built for `arm64-v8a` Android devices (`com.ikykalok.Galaxy`).
