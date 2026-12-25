# Galaxy v1.0.7

## What's New
- **New `NoType` Theme:** Warm editorial paper (`#ECE7DC`), deep espresso ink (`#2A2825`), forest teal (`#034F46`), and signature editorial typography (`Special Elite`, `EB Garamond`, `Figtree`), added as the final card in `Settings -> Appearance -> Theme & Colours` (with `Dynamic` colour palette locked for palette fidelity).
- **Organic Ink-Spread Theme Transition:** Switching between any themes now animates with a smooth, multi-harmonic organic ink wipe expanding from your exact tap point, paired with a new `Ink Transition` squash-toggle switch and configurable `Ink Speed` slider (`0.1s` – `5.0s`, default `1.5s`).
- **Redesigned 2-Screen Onboarding:** Fresh editorial welcome screen with tilted corner sticky notes, warm radial glow, hand-drawn arrow, and cohesive warm-toned Permissions screen with a sunlit completion transition into Home.
- **Streamlined Editing & Settings:** Locked photo and video editing directly to the Galaxy Editor, removed `Settings -> Editors`, and relocated `Save quality` controls into `Settings -> General`.

## Performance, Size & Stability
- **Major APK Size Reduction:** Switched release builds to on-demand Smart Features (`NoML` flavor — zero bundled ML bloat and zero automatic model downloads on startup), enabled compressed native libraries (`jniLibs.useLegacyPackaging = true`), and converted custom launcher icon mipmaps to crisp WebP.
- **Peak Smoothness:** Preserved Baseline Profile (`baseline.prof`) AOT optimization, uncompressed DEX loading, and 90Hz/120Hz display refresh rate support.

## Installation & Update Notes
- Permanently signed with the official Galaxy release key (`versionCode = 84`, `arm64-v8a`) — installs cleanly over previous Galaxy releases without uninstalling.
