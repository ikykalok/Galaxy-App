# Galaxy Memory & Codebase Map

> **AI Operating Rules (Read First):**
> 1. **Read `MEMORY.md` BEFORE scanning files.** Jump directly to the exact file paths below instead of recursively searching the repository.
> 2. **NEVER run heavy local Windows Gradle builds** (`assembleRelease`, `:app:commonApp:compileAndroidMain`, etc.) — Windows RAM stalls/crashes. Run fast static/syntax/XML/YAML audits only, push cleanly to `origin main`, and let Linux GitHub Actions compile.
> 3. **Do NOT touch `scripts/native/*` or `CMakeLists.txt`** unless fixing a native build bug — touching them invalidates the cached CI native prebuilts (`native-prebuilts-arm64-*`).
> 4. **Update `MEMORY.md`** at the end of every version/feature change (bump version, update changed paths, append a 1-line release entry).

---

## 1. Identity, Repo & Signing Snapshot
- **App Name:** `Galaxy` (locked — users can change launcher icon, NEVER app name) | **Package ID:** `com.ikykalok.Galaxy`
- **Local Workspace:** `E:\Galaxy\Galaxy App` | **Local Output APKs (gitignored):** `E:\Galaxy\Galaxy App\output` (`output/.gitkeep` tracked)
- **GitHub Repo (Public):** `https://github.com/ikykalok/Galaxy-App.git` (`main`)
- **Current Version:** `1.0.12` (`versionCode = 13`, `arm64-v8a` `134`)
- **Signing:** `ryno-release.jks` (gitignored). Local via `keystore.properties`; CI via fail-fast GitHub Secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (no throwaway fallback keystore).
- **Secrets (gitignored):** `keystore.properties`, `secrets.properties` (`CARTO_BASEMAP_KEY`, `GOOGLE_ANDROID_CLIENT_ID`, `DROPBOX_APP_KEY`, `DROPBOX_REDIRECT_URI`), `GITHUB_SECRETS_LOCAL_ONLY.txt`. Never embed Dropbox App Secret in APK.
- **CI Pipeline:** `.github/workflows/android-release.yml` -> Gradle task `:app:androidApp:assembleArm64-v8aNoMLRelease`, `release.md` -> Release notes, Tag `v.<VERSION>`, Title `Galaxy v<VERSION>`, Asset `Galaxy v<VERSION>.apk`, `ci-native-cache` + `actions/cache/save@v5`, `concurrency.cancel-in-progress: false`.

---

## 2. Architecture Overview
- **Stack:** Kotlin + Jetpack Compose Multiplatform (`commonMain`, `androidMain`, `wasmJsMain`) with KSP / `kotlin-inject` (`AppComponent`) and Room3 (`InternalDatabase.kt`, `version = 60`).
- **Native Codecs & Cloud Native:** C/C++ decoders (`libheif`, `x265`, `aom`, `LibRaw`, `openjpeg`, `libjpeg-turbo`, `zxing-cpp`, `jxl`) in `scripts/native/*` + `app/androidApp/src/main/cpp`, isolated `:app:cloud:mega` (`meganz/sdk` v10.24.0 via SWIG JNI -> `libmega.so`), and prebuilt TDLib AAR for `Tele2Drive`.
- **Runtime Performance:** `jniLibs.useLegacyPackaging = false`, `dex.useLegacyPackaging = false` (direct `mmap`), R8 shrink + resource shrinking (`proguard-rules.pro` + `keep.xml`), `baseline.prof`, Sketch 256 MB disk cache + 70% memory cache, tuned `OkHttpClient` (`maxRequests = 64`, `maxRequestsPerHost = 12`), high refresh rate (`90Hz` / `120Hz`).

---

## 3. Exact Module & Feature File Map

| Feature | Exact File Path(s) | Key Notes |
|---|---|---|
| **App Entry, Build, Signing & ProGuard** | `app/androidApp/build.gradle.kts`, `app/androidApp/src/main/AndroidManifest.xml`, `app/androidApp/proguard-rules.pro`, `app/androidApp/src/main/res/raw/keep.xml`, `app/androidApp/src/main/kotlin/com/dot/gallery/GalleryApp.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/main/MainActivity.kt` | `versionCode`, `versionName`, OkHttp/Sketch config, 61 icon `<activity-alias>` entries in manifest |
| **Navigation & Search Registry** | `app/core/ui/src/androidMain/kotlin/com/dot/gallery/core/presentation/util/Screen.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/presentation/components/NavigationComp.kt`, `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsRoutes.kt`, `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/search/SettingsSearchRegistry.kt` | Route graph + settings search index |
| **Themes, `NoType`, `Hue`/`Dynamic` Palette & `InkTransitionHost`** | `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/Theme.kt`, `NothingTheme.kt`, `NoTypeTheme.kt`, `ThemePreferences.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/ui/theme/AppThemeLocals.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/ui/theme/InkTransitionHost.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/ThemeAndColoursScreen.kt`, `SquashSwitch.kt` | Fresh-install default = `ThemeMode.LIGHT`; 9 themes; RenderThread `InkTransitionOverlay`; `EcoHueSlider` & `EcoDottedSpeedSlider` (`0.1s`–`5.0s`, default `1.5s`) |
| **Global App Fonts** | `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/Type.kt`, `CustomFontLoader.kt`, `app/core/ui/src/androidMain/kotlin/com/dot/gallery/ui/theme/CustomFontLoader.kt`, `app/core/ui/src/wasmJsMain/kotlin/com/dot/gallery/ui/theme/CustomFontLoader.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AppFontScreen.kt`, `app/core/ui/src/commonMain/composeResources/font/` | 15 typography slots; `System Default`, `Google Sans`, `Sans Flex`, `Outfit`, `Plus Jakarta Sans`, Custom `.ttf`/`.otf` import |
| **Appearance Hub** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/ColorPaletteScreen.kt`, `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/ColorPaletteContent.kt` | `App Icon`, `App Font`, `Theme` + visual effects (old duplicate theme/colors removed) |
| **App Icon Picker & Custom Shortcut** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AppIconManager.kt`, `AppIconScreen.kt`, `CustomIconShortcut.kt`, `CustomIconEditorDialog.kt` | 60+1 launcher icons (`Default` pill + confirmation dialog) & gallery pinned shortcut |
| **2-Screen Onboarding** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/setup/SetupScreen.kt`, `app/feature/setup/src/commonMain/kotlin/com/dot/gallery/feature/setup/ui/SetupWelcomeContent.kt`, `SetupPermissionsContent.kt` | Editorial welcome + permissions -> direct smooth Home transition |
| **Settings, General (`Save quality`, `Search sources`) & About** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/SettingsScreen.kt`, `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsScreenContent.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/SettingsGeneralScreen.kt`, `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsGeneralContent.kt`, `SettingsGeneralState.kt`, `SettingsGeneralActions.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AboutScreen.kt` | `Save quality` & `Search sources` live in `Settings -> General`; custom `Alok`/`ikykalok` `About` screen |
| **Settings Persistence & Cloud Visibility** | `app/core/domain/src/commonMain/kotlin/com/dot/gallery/domain/settings/SettingsKeys.kt`, `app/core/domain/src/commonMain/kotlin/com/dot/gallery/cloud/core/CloudFolderVisibility.kt`, `app/core/ui/src/androidMain/kotlin/com/dot/gallery/core/Settings.kt`, `app/core/data/src/commonMain/kotlin/com/dot/gallery/data/InternalDatabase.kt` | DataStore keys (`excludedCloudFolders`, `excludedSearchSources`, `themeMode`, `appFont`, `inkTransition*`) |
| **Cloud Core, Sync & Transfers** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/unified/CloudProvider.kt`, `BaseUnifiedRemoteProvider.kt`, `CloudCredentialStore.kt`, `CrossCloudTransferManager.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/di/CloudProviderInitializer.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/image/CloudMediaFetcher.kt`, `CloudImageSource.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/media/CloudDataSource.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/MediaDistributorImpl.kt` | Unified contract, Keystore AES-256-GCM credentials, quota formatting, folder filtering, Sketch/ExoPlayer loaders |
| **Cloud Providers (Google, Dropbox, MEGA, Tele2Drive)** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/google/GoogleDriveCloudProvider.kt`, `GooglePhotosCloudProvider.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/dropbox/DropboxCloudProvider.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/mega/MegaCloudProvider.kt`, `app/cloud/mega/src/main/kotlin/com/dot/gallery/cloud/mega/MegaEngine.kt`, `app/cloud/mega/build.gradle.kts`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/tele2drive/Tele2DriveClient.kt`, `Tele2DriveCloudProvider.kt` | `CloudMediaFilter` strictly media-only; `MegaEngine` isolated SWIG bindings |
| **Cloud Accounts, Folder Picker & Browser UI** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/CloudAccountsViewModel.kt`, `CloudAccountsScreen.kt`, `UnifiedCloudConnectScreen.kt`, `UnifiedCloudConnectCoordinator.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/settings/CloudProviderSettingsScreen.kt`, `CloudProviderSettingsContent.kt`, `CloudProviderSettingsContentState.kt`, `CloudProviderSettingsContentActions.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/browser/CloudMediaBrowserScreen.kt`, `CloudMediaBrowserViewModel.kt` | Top-level `Folders to show` (`Select all` + `Main`), parallel quota fetch, async Tele2Drive ZXing QR |
| **Smart Features & Search** | `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/workers/ModelDownloadWorker.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/smart/SmartScanPhaseProcessor.kt`, `OcrIndexPhaseProcessor.kt`, `app/feature/settings/src/androidMain/kotlin/com/dot/gallery/feature/settings/subsettings/SmartFeaturesViewModel.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/SettingsSmartFeaturesScreen.kt`, `AIModelsManagerScreen.kt`, `app/feature/search/src/androidMain/kotlin/com/dot/gallery/feature/search/SearchViewModel.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/search/SearchScreen.kt` | Strictly manual model download; immediate `manual()` scan post-download; cloud indexing ON by default; `Search sources` filtering |
| **Highlights & Editor** | `app/feature/timeline/src/androidMain/kotlin/com/dot/gallery/feature/timeline/storycards/StoryCardsViewModel.kt`, `app/feature/timeline/src/commonMain/kotlin/com/dot/gallery/feature/timeline/monthhighlights/MonthHighlightsBuilder.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/monthhighlights/MonthHighlightsScreen.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/edit/EditScreen.kt`, `editor/` | Cloud Albums + `Cloud Highlights` Story Cards; single Galaxy Photo & Video Editor |

---

## 4. Permanently Removed Features (DO NOT RE-ADD!)
- `:app:feature:help` / `Help` (`Tutorials and tips`) in Settings & search index
- `What's New` page, 3-dot overflow changelog, and `SupportSheet`
- `Developer` section (`Logs, diagnostics and bug reports`)
- Top purple Settings header (`by IacobIonut01` / `Donate` / `<> GitHub`) & upstream GitHub links
- `Settings -> Editors` page, old `Built-in Editor`, `Google Photos` editor option, `Ask Every Time` (`Save quality` moved to `Settings -> General`)
- Old duplicate `Appearance` controls (`Light`/`Auto`/`Dark` theme row, `Use Amoled Mode`, old `Colors` circular swatches)
- Old `ReFra` branding/icons, old 13 v1.0.3 icons, `COMMUNITY` section in `About`
- Background/automatic AI model downloads on fresh install (must stay strictly manual on user tap)
- Legacy upstream workflows (`website.yml`, `nightly.yml`, `stable.yml`)

---

## 5. Known Gotchas & Permanent Fixes
- **Windows Gradle Hang:** Local Windows full compiles stall (`1073807364`); validate Kotlin/XML/YAML statically and build/release via GitHub Actions Linux CI.
- **R8 Resource Shrinking Blanks Icons:** `app/androidApp/src/main/res/raw/keep.xml` must keep `@drawable/preview_icon_*`, `@drawable/ic_galaxy_logo`, `@mipmap/ic_launcher*`.
- **MEGA SWIG Bindings (`:app:cloud:mega`):**
  - Only call methods present in `MegaApiJava.java` (`getRootNode()`, `getRubbishNode()`, `getVaultNode()` — there is **no** `getInboxNode()`).
  - Local `httpServer*` / `TCP_SERVER_*` stubs stay disabled (libuv HTTP server not compiled into `libmega.so`).
  - Keep strong references to `MegaRequestListenerInterface` / `MegaTransferListenerInterface` in `activeListeners` until `onRequestFinish`/`onTransferFinish` to prevent ART GC mid-RPC; keep `nz.mega.sdk.**` in `proguard-rules.pro`.
- **Tele2Drive TDLib Auth:** Only send `SetTdlibParameters` once inside `AuthorizationStateWaitTdlibParameters` guarded by `paramsSentForCurrentClient` (`AtomicBoolean`); handle benign `400 Unexpected setTdlibParameters` with `GetAuthorizationState` resync.
- `InkTransitionHost` & `ThemeAndColoursScreen`: Read `progress.value` only inside `graphicsLayer { }` / `Canvas { }` (RenderThread draw phase) for 0 recompositions/frame; atomic DataStore edit for theme switches; include `animateDpAsState` import whenever animating border widths.
- Kotlin Delegated Properties: Properties declared with `by ...` (`remember`, `produceState`, `collectAsState`) cannot be smart-cast across `!= null` or `is` checks — assign `val local = delegateProp` first before passing to composables or casting.
- `SettingsGeneralScreen` / `SettingsGeneralContent`: `SettingsGeneralContent` lives in `commonMain` (`:app:feature:settings`); keep Android-only `Context`/ViewModel lookups in `SettingsGeneralScreen.kt` and pass pure data (`SearchSourceOption`) through `SettingsGeneralState`.
- **Theme Default:** `ThemeMode.LIGHT` (`SettingsKeys.themeMode = "light"`) is always the fresh-install default.
- **Dropbox Security:** OAuth 2.0 PKCE only; Dropbox App Secret is never embedded in APK or committed.
- **GitHub Actions `pipefail` + `SIGPIPE`:** Always redirect `aapt2 dump badging` to a temp file and inspect with `grep -Fq` (never pipe large output to `grep -q` / `head -n1`).

---

## 6. Recent Release Log
- `v1.0.5`: `Appearance` overhaul, 62 uncropped square icons + Custom home icon, App Font system, 8 themes, manual-only AI models.
- `v1.0.6`: App-wide global Theme & Font engines, `ThemeMode.LIGHT` default, `keep.xml` icon preview fix, `Default` badge & icon confirm dialog.
- `v1.0.7`: `NoType` editorial theme, `InkTransitionHost` (`1.5s` default) + `SquashSwitch`, 2-screen editorial onboarding, removed `Settings -> Editors` & moved `Save quality` to `Settings -> General`.
- `v1.0.8`: Removed `Help` & duplicate Appearance sections, bulletproofed CI `native-prebuilts` cache against curl 403/7d expiry.
- `v1.0.9`: Fast-ported upstream `ReFra 6.0.0` improvements while preserving all Galaxy customizations & branding.
- `v1.0.10`: Unified 4-Cloud Integration (`Google Photos Picker`, `Google Drive`, `Dropbox` PKCE, `MEGA` E2EE C++ SDK via JNI), media-only browsing, cross-cloud streaming transfers.
- `v1.0.11`: Added `Tele2Drive` (TDLib Telegram Cloud Drive), fixed MEGA session persistence (`releaseLocalInstance`), fixed Google Drive full pagination & authenticated thumbnails.
- `v1.0.12` *(current)*: Fixed MEGA auto-display & metered initial index, added top-level cloud folder picker (`Select all` + `Main`), live quota bar (`Unlimited` for Tele2Drive), fixed Tele2Drive `400 Unexpected setTdlibParameters` + delegated QR smart-cast, fixed `MediaDistributorImpl` `CloudUri` import & `ThemeAndColoursScreen` `animateDpAsState` import, fixed Smart Features post-download `manual()` scan + cloud indexing by default, added `Settings -> General -> Search sources` + Cloud Highlights Story Cards, ported Eco Music `Hue` slider & RenderThread 120Hz `InkTransitionOverlay`.

---

## 7. Update Protocol
1. After finishing any feature, bug fix, or release, bump the version/code snapshot in Section 1 and append a 1-line summary under Section 6.
2. Whenever a new file is added or relocated, update [`CODEBASE_MAP.md`](./CODEBASE_MAP.md) in the same commit.
3. Record any non-obvious compiler, ProGuard/R8, Room, native SDK, or CI gotcha under Section 5 so it is never repeated.
