# Galaxy v1.0.9

## What's New
- **Full ReFra 6.0.0 Feature & Quality Parity:** Merged and verified all ReFra 6.0.0 features, Expressive Redesign chrome, Library Home draggable/resizable shortcuts, Galaxy Photo & Video Editor upgrades (circle & rounded-square crop, curves, HSL, colour wheels, looks, markup with face mosaic, RAW develop, video editor), on-device OCR text in photos (manual language pack downloads), QR/barcode scanner, CLIP + EmbeddingGemma 2 smart search + optional Handover remote inference, YuNet/SFace people models (manual download only), Exact Duplicates finder, Monthly Highlights, manual album ordering & per-album filters, whole-app backup & restore, category/location metadata stripping, lossless EXIF JPEG rotation, and WebDAV/Nextcloud/Immich/SMB/NFS improvements.
- **Preserved Galaxy Customizations:** Keeps Galaxy's `NoType` theme, GPU-accelerated Organic Ink-Spread transition (`0.1s`–`5.0s`, `SquashSwitch`), working `Dynamic` + 12 Colour Palette swatches, 60+1 App Icons (`Default` badge, `Cancel`/`OK` dialog, `Custom icon`), App Font engine, 2-screen editorial onboarding, custom `About` screen, and `Save quality` inside `Settings -> General` (with `Help`, `Developer`, and `Settings -> Editors` excluded).

## Performance & Stability
- **Unrestricted `mmap` Runtime Packaging:** Keeps uncompressed native libraries (`jniLibs.useLegacyPackaging = false`) and uncompressed DEX (`dex.useLegacyPackaging = false`) alongside Baseline Profiles (`baseline.prof`), 256 MB Sketch disk cache, and 90Hz/120Hz display refresh rate support.

## Installation & Update Notes
- Permanently signed with the official Galaxy release key (`versionCode = 104`, `arm64-v8a`) — installs cleanly over `v1.0.8` and earlier releases without uninstalling.
