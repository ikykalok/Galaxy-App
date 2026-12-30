# Galaxy Codebase Map

> Jump directly to these exact paths instead of scanning directories. All paths verified relative to `E:\Galaxy\Galaxy App`.

---

## 1. App Entry, DI, Navigation & Build
- **Application & Shared OkHttp / Sketch:** `app/androidApp/src/main/kotlin/com/dot/gallery/GalleryApp.kt`
- **Main Activity & Edge-to-Edge / High Refresh Rate:** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/main/MainActivity.kt`
- **DI Graph (`kotlin-inject`):** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/injection/AppComponent.kt`, `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/di/UnifiedCloudProviderComponent.kt`
- **Navigation & Routes:** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/presentation/components/NavigationComp.kt`, `app/core/ui/src/androidMain/kotlin/com/dot/gallery/core/presentation/util/Screen.kt`
- **Android Build, Versioning, Signing & ProGuard:** `app/androidApp/build.gradle.kts`, `app/androidApp/src/main/AndroidManifest.xml`, `app/androidApp/proguard-rules.pro`, `app/androidApp/src/main/res/raw/keep.xml`
- **CI Release Pipeline:** `.github/workflows/android-release.yml`, `release.md`

## 2. Themes, Hue Palette & Ink Transition
- **Theme Engine & 9 Modes:**
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/Theme.kt`
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/NothingTheme.kt`
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/NoTypeTheme.kt`
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/ThemePreferences.kt`
- **Android Locals & GPU Ink Reveal:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/ui/theme/AppThemeLocals.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/ui/theme/InkTransitionHost.kt`
- **Theme & Colours Screen (`Hue` Slider, Dotted Speed, `NoType` 1-Col):**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/ThemeAndColoursScreen.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/SquashSwitch.kt`

## 3. App Fonts (15 M3 Slots + Custom `.ttf`/`.otf`)
- **Typography & Expect/Actual Font Loader:**
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/Type.kt`
  - `app/core/ui/src/commonMain/kotlin/com/dot/gallery/ui/theme/CustomFontLoader.kt`
  - `app/core/ui/src/androidMain/kotlin/com/dot/gallery/ui/theme/CustomFontLoader.kt`
  - `app/core/ui/src/wasmJsMain/kotlin/com/dot/gallery/ui/theme/CustomFontLoader.kt`
- **Font Picker Screen & Bundled Fonts:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AppFontScreen.kt`
  - `app/core/ui/src/commonMain/composeResources/font/`

## 4. App Icons (60+1 Launcher Aliases & Custom Shortcut)
- **Icon Manager & Picker:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AppIconManager.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AppIconScreen.kt`
- **Custom Home Icon Shortcut & Cropper:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/CustomIconShortcut.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/CustomIconEditorDialog.kt`
- **R8 Protection & Manifest Aliases:** `app/androidApp/src/main/res/raw/keep.xml`, `app/androidApp/src/main/AndroidManifest.xml`

## 5. Settings, Appearance, General & About
- **Settings Hub & Search Registry:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/SettingsScreen.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsScreenContent.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsRoutes.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/search/SettingsSearchRegistry.kt`
- **Appearance Hub:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/ColorPaletteScreen.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/ColorPaletteContent.kt`
- **General Settings (`Save quality` & `Search sources`):**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/SettingsGeneralScreen.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsGeneralContent.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsGeneralState.kt`
  - `app/feature/settings/src/commonMain/kotlin/com/dot/gallery/feature/settings/ui/SettingsGeneralActions.kt`
- **Custom About Screen:** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/settings/subsettings/AboutScreen.kt`
- **Preferences & Room Schema:** `app/core/domain/src/commonMain/kotlin/com/dot/gallery/domain/settings/SettingsKeys.kt`, `app/core/ui/src/androidMain/kotlin/com/dot/gallery/core/Settings.kt`, `app/core/data/src/commonMain/kotlin/com/dot/gallery/data/InternalDatabase.kt`

## 6. 2-Screen Onboarding
- **Setup Shell & Screens:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/setup/SetupScreen.kt`
  - `app/feature/setup/src/commonMain/kotlin/com/dot/gallery/feature/setup/ui/SetupContent.kt`
  - `app/feature/setup/src/commonMain/kotlin/com/dot/gallery/feature/setup/ui/SetupWelcomeContent.kt`
  - `app/feature/setup/src/commonMain/kotlin/com/dot/gallery/feature/setup/ui/SetupPermissionsContent.kt`

## 7. Cloud Providers, Folders, Quota & Media Pipeline
- **Contracts, Credentials & Transfers:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/unified/CloudProvider.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/unified/BaseUnifiedRemoteProvider.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/unified/CloudCredentialStore.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/unified/CrossCloudTransferManager.kt`
  - `app/core/domain/src/commonMain/kotlin/com/dot/gallery/cloud/core/CloudFolderVisibility.kt`
- **Google Drive & Photos Picker:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/google/GoogleOAuthHelper.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/google/GoogleDriveCloudProvider.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/google/GooglePhotosCloudProvider.kt`
- **Dropbox PKCE:** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/dropbox/DropboxCloudProvider.kt`
- **MEGA (C++ SDK JNI):**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/mega/MegaCloudProvider.kt`
  - `app/cloud/mega/src/main/kotlin/com/dot/gallery/cloud/mega/MegaEngine.kt`
  - `app/cloud/mega/proguard-rules.pro`
- **Tele2Drive (TDLib):**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/tele2drive/Tele2DriveClient.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/tele2drive/Tele2DriveCloudProvider.kt`
- **Sync, Fetchers & Streaming:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/di/CloudProviderInitializer.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/image/CloudMediaFetcher.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/image/CloudImageSource.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/media/CloudDataSource.kt`
- **Cloud Accounts, Folder Picker & Browser:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/CloudAccountsViewModel.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/CloudAccountsScreen.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/UnifiedCloudConnectScreen.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/UnifiedCloudConnectCoordinator.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/settings/CloudProviderSettingsContent.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/browser/CloudMediaBrowserScreen.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/cloud/ui/browser/CloudMediaBrowserViewModel.kt`

## 8. Editor, Smart Features, Search, Highlights & Media Distributor
- **Media Distributor (Unified Timeline/Albums/Cloud Filters):** `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/MediaDistributorImpl.kt`
- **Smart Features & Workers:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/smart/SmartScanPhaseProcessor.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/smart/OcrIndexPhaseProcessor.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/smart/SmartScanScheduler.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/core/workers/ModelDownloadWorker.kt`
  - `app/feature/settings/src/androidMain/kotlin/com/dot/gallery/feature/settings/subsettings/SmartFeaturesViewModel.kt`
- **Search:**
  - `app/feature/search/src/androidMain/kotlin/com/dot/gallery/feature/search/SearchViewModel.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/search/SearchScreen.kt`
- **Highlights & Story Cards:**
  - `app/feature/timeline/src/androidMain/kotlin/com/dot/gallery/feature/timeline/storycards/StoryCardsViewModel.kt`
  - `app/feature/timeline/src/commonMain/kotlin/com/dot/gallery/feature/timeline/StoryCardsMergePolicy.kt`
- **Editor:**
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/edit/EditActivity.kt`
  - `app/commonApp/src/androidMain/kotlin/com/dot/gallery/app/presentation/edit/EditScreen.kt`
