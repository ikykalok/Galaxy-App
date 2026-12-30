# Galaxy

> A fast, private, on-device Android Gallery app built with Jetpack Compose & Kotlin Multiplatform.

[![Latest Release](https://img.shields.io/github/v/release/ikykalok/Galaxy-App?label=Latest%20Release&color=%23034F46)](https://github.com/ikykalok/Galaxy-App/releases/latest)
[![Android CI](https://github.com/ikykalok/Galaxy-App/actions/workflows/android-release.yml/badge.svg?branch=main)](https://github.com/ikykalok/Galaxy-App/actions/workflows/android-release.yml)
[![License](https://img.shields.io/badge/License-Apache--2.0-2A2825)](./LICENSE)

- **Package ID:** `com.ikykalok.Galaxy`
- **Latest Version:** `v1.0.11`
- **Minimum Requirement:** Android 10 / 11+ (`arm64-v8a`)
- **Maintainer:** Alok ([`ikykalok`](https://github.com/ikykalok))

---

## Key Features

- **Private & On-Device First:** Your local photos and videos stay on your device, with an encrypted Vault & Private Folder.
- **Unified Multi-Cloud Integration:** Connect and browse **Tele2Drive** (unlimited private Telegram cloud drive via TDLib with QR/Phone/2FA login, 1900 MiB splitting, and optional AES-256-CTR vault), **Google Photos** (privacy-first Picker API), **Google Drive**, **Dropbox** (OAuth 2.0 PKCE), **MEGA** (official end-to-end encrypted C++ SDK with 2FA support), plus self-hosted **Immich**, **Nextcloud**, **ownCloud**, **WebDAV**, **SMB**, and **NFS** — strictly filtered to show **only photos, videos, and folders**, with Keystore AES-256-GCM credential protection and **streaming cross-cloud copy/move transfers**.
- **Rich Theme Suite & Organic Ink Transitions:** Choose from 9 curated themes — `Light` (default), `Dark`, `AMOLED`, `Follow system`, `NOTHING`, `NOTHING LIGHT`, `Monochrome`, `Monochrome OLED`, and the editorial `NoType` theme — alongside Material You `Dynamic` colour support and an interactive **Organic Ink-Spread** transition (`0.1s`–`5.0s`, default `1.5s`) with a custom **Toggle-Squash** switch.
- **Custom App Fonts:** Live app-wide typography switching across `System Default`, `Google Sans`, `Sans Flex`, `Outfit`, and `Plus Jakarta Sans`, plus **Import Custom Font** support for custom `.ttf` / `.otf` files.
- **60+ Custom App Icons & Custom Home Icon:** Switch between 60+ uncropped curated launcher icons with a crisp preview confirmation dialog, or create a **Custom Icon** home-screen shortcut straight from your gallery.
- **Built-in Galaxy Photo & Video Editor:** Edit both local and cloud photos directly in the Galaxy Editor (with round-trip upload back to writable clouds) and configurable **Save Quality** inside `Settings -> General`.
- **Smart Features (Strict On-Demand Opt-In):** On-device OCR, QR scanning, categories, search, and people grouping download AI models **only** when explicitly tapped by you — zero background auto-downloads.
- **Fluid Performance:** High refresh rate (`90Hz` / `120Hz`) support, Baseline Profile (`baseline.prof`) AOT optimization, and a clean 2-screen editorial onboarding flow.

---

## Download & Installation

Download the latest signed APK directly from [GitHub Releases](https://github.com/ikykalok/Galaxy-App/releases/latest):

1. Open the [latest release page](https://github.com/ikykalok/Galaxy-App/releases/latest) and download `Galaxy v1.0.11.apk`.
2. Install the APK on your `arm64-v8a` Android device.
3. All official **Galaxy** releases are signed with the same permanent release certificate (`versionCode` monotonically incremented), so new versions install seamlessly over existing installs without uninstalling or losing data.

---

## Building from Source

### Prerequisites
- JDK 17
- **Android SDK (`compileSdk 37`, `build-tools 35.0.0`, `ndk 29.0.14206865`, `cmake 3.31.6`)**
- Linux build tools when compiling native libraries (`cmake`, `ninja-build`, `nasm`, `yasm`, `autoconf`, `automake`, `libtool`, `pkg-config`, `meson`, `swig`)

### Configuration
1. Copy `secrets.properties.example` to `secrets.properties` and configure optional build-time keys (`CARTO_BASEMAP_KEY`, `GOOGLE_ANDROID_CLIENT_ID`, `DROPBOX_APP_KEY`, `DROPBOX_REDIRECT_URI`). Never embed client secrets such as Dropbox App Secret in mobile builds.
2. Configure release signing via either environment variables (`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) or a local gitignored `keystore.properties` file.
3. Build native libraries and the release APK:
   ```bash
   ./scripts/native/build-mega.sh arm64-v8a
   ./gradlew :app:androidApp:assembleArm64-v8aNoMLRelease
   ```

---

## Developer & Support

- **Developer:** Alok (`ikykalok`)
- **GitHub:** [github.com/ikykalok](https://github.com/ikykalok)
- **Website:** [teramusic.vercel.app](https://teramusic.vercel.app)
- **Instagram:** [@ikyk.alok](https://instagram.com/ikyk.alok)
- **X (Twitter):** [@ikykAlok](https://x.com/ikykAlok)
- **Support:** [buymeacoffee.com/ikyk](https://buymeacoffee.com/ikyk)

---

## License & Attribution

Galaxy is licensed under the **Apache License, Version 2.0** — see [LICENSE](./LICENSE) for full terms.

- Galaxy is a customized derivative distribution built on open-source Android Gallery components originally licensed under the Apache License, Version 2.0.
- MEGA integration incorporates the official **MEGA SDK (`meganz/sdk`)**, licensed under the **Simplified (2-clause) BSD License** — Copyright (c) Mega Limited, Auckland, New Zealand.
- Tele2Drive integration incorporates **TDLib** (`tdlib-android`), licensed under the **Boost Software License 1.0**.
