# Galaxy v.1.0.4

## What's New
- Official website updated to **https://galaxy.itsalok.in/**
- Pre-configured one-command release build setup (`versionCode = 54`, `versionName = 1.0.4`)

## Fixes
- **Uncropped Default App Icon:** Restored the full, uncropped official Galaxy pixel-art logo across the launcher adaptive icon safe zone, legacy mipmaps, splash/about screens, and App Icon picker
- **Custom Icon Thumbnails Fixed:** Fixed missing/invisible custom icon previews in **Settings -> Appearance -> App Icon** so all 14 launcher icons render crisply in release builds

## Improvements
- Protected all launcher and preview drawables from R8 resource shrinking with static resource references and `keep.xml`
- Streamlined release packaging to automatically output signed APKs to `output/Galaxy v.<versionName>.apk`
