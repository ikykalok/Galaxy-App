---
trigger: glob
globs: "**/.github/workflows/**, **/build.gradle.kts, **/proguard-rules.pro, **/scripts/native/**"
---

# CI, Build & ProGuard Rules
- **Linux CI Only for Full Builds:** Never run `assembleRelease` or heavy full KMP compiles locally on Windows. Validate Kotlin/XML/YAML/ProGuard statically, push once cleanly to `main`, and build via `.github/workflows/android-release.yml` (`:app:androidApp:assembleArm64-v8aNoMLRelease`).
- **Protect 0-Second Native Cache:** Never modify `scripts/native/*`, `CMakeLists.txt`, or `app/cloud/mega/src/swigGenerated/**` unless fixing a genuine native build bug.
- **Permanent Release Signing:** Require `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` via GitHub Secrets (`ryno-release.jks`). Fail fast if missing — never fall back to a random/debug keystore. Always keep `versionCode` strictly monotonic.
- **R8 / ProGuard & Workflow Hygiene:** Maintain keep + `-dontwarn` rules for `nz.mega.sdk.**`, `org.drinkless.tdlib.**`, `com.dropbox.core.**`, `com.google.android.gms.auth.**`, `ai.onnxruntime.**`, Room3, WorkManager, and `com.dot.gallery.cloud.**`. Under `set -o pipefail`, write `aapt2 dump badging` to a temp file before `grep -Fq` (never pipe directly to `grep -q`/`head`).
