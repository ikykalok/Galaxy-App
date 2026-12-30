# Galaxy Repository Agent Instructions (`com.ikykalok.Galaxy`)

## 0. Project Identity
- **App:** Galaxy — Private Android Gallery (`com.ikykalok.Galaxy`, package app shell `com.dot.gallery.app`, shared modules `com.dot.gallery.*`).
- **Stack:** Kotlin Multiplatform + Jetpack Compose (`commonMain`, `androidMain`, `wasmJsMain`), `kotlin-inject`, Room3 (`InternalDatabase.kt`), Sketch, Media3/ExoPlayer, C/C++ native codecs, MEGA SDK v10.24.0 JNI (`:app:cloud:mega`), and TDLib (`Tele2Drive`).
- **Repo:** `https://github.com/ikykalok/Galaxy-App.git` (`main`) | **Primary Release Variant:** `arm64-v8aNoMLRelease` (`app/androidApp/build.gradle.kts`).

## 1. FIRST RULE — Token-Saving Lookup Before Searching
- **BEFORE scanning directories or reading source files, ALWAYS read [`MEMORY.md`](./MEMORY.md) and [`CODEBASE_MAP.md`](./CODEBASE_MAP.md) first.**
- Jump directly to the exact file paths listed in `CODEBASE_MAP.md` for the requested task.
- **NEVER** recursively scan the repository (`app/feature/*`, `editor/`, `ml-models/`, `app/androidApp/build/`) unless a needed file is genuinely absent from `CODEBASE_MAP.md`.

## 2. Hard Redlines (Never Violate)
1. **No Heavy Local Windows Gradle Builds:** NEVER run `assembleRelease`, `:app:commonApp:compileAndroidMain`, or full CMake/NDK compiles on Windows (stalls on RAM). Run fast static/syntax/XML/YAML/import audits locally, push cleanly to `origin main`, and let `.github/workflows/android-release.yml` build on Linux.
2. **Protect CI Native Cache:** NEVER edit `scripts/native/*`, `CMakeLists.txt`, or `app/cloud/mega/src/swigGenerated/**` unless explicitly fixing a native C++ bug (keeps the 0s `ci-native-cache` warm).
3. **Never Re-Add Removed Features:** Do NOT re-introduce `:app:feature:help` / `Help`, `Developer` settings, `What's New`, `SupportSheet`, top purple Settings header (`by IacobIonut01`), `Settings -> Editors`, old Built-in Editor / Google Photos editor / Ask Every Time, old duplicate Appearance theme/color toggles, `ReFra` branding, `COMMUNITY` section in `About`, or automatic background AI model downloads.
4. **Zero Secret or Binary Commits:** NEVER stage or commit `*.apk`, `*.aab`, `*.jks`, `keystore.properties`, `secrets.properties`, `client_secret_*.json`, `GITHUB_SECRETS_LOCAL_ONLY.txt`, Dropbox App Secret, or GitHub PATs. Keep `.git/config` remote URL token-free.
5. **Preserve Core Defaults & Signing:** Keep app name permanently **`Galaxy`** (users can change launcher icon, NEVER app name), fresh-install default theme `ThemeMode.LIGHT`, `Save quality` inside `Settings -> General`, manual-only Smart Features downloads, strict monotonic `versionCode`, and permanent release keystore (`ryno-release.jks` via GitHub Secrets).
6. **Maintain Context:** Update `MEMORY.md` (and `release.md` on version bumps) at the end of every feature or bug-fix task.
