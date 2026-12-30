---
trigger: glob
globs: "**/cloud/**"
---

# Cloud Provider Rules (`**/cloud/**`)
- **Secrets & Keystore:** Never embed Dropbox App Secret, Google OAuth `.json`, or hardcoded API keys in code, `BuildConfig`, or Git. Store all tokens/keys via Keystore AES-256-GCM (`CloudCredentialStore` / `CredentialEncryptor`).
- **Media-Only Filtering:** Enforce `CloudMediaFilter.isMediaFile` across Drive, Photos Picker, Dropbox, MEGA, and Tele2Drive so only images, videos, and folders appear in Galaxy.
- **Top-Level Folder Visibility:** Preserve `"Main"` (`CloudFolderVisibility.ROOT_MAIN_ID`) and direct root-level folders (`Settings.Cloud.excludedFolders`). Never list nested subfolders in `Folders to show`.
- **TDLib & MEGA Safety:** Guard `SetTdlibParameters` with `paramsSentForCurrentClient` (`AtomicBoolean`) inside `AuthorizationStateWaitTdlibParameters`, and only call `MegaApiJava` methods verified in `MegaApiJava.java` (`getRootNode()`, `getRubbishNode()`, `getVaultNode()` — no `getInboxNode()`). Keep strong refs to JNI listeners until callbacks finish.
- **Storage Quota & Performance:** Populate `usedFormatted`, `totalFormatted`, and `usedPercentage` in `BaseUnifiedRemoteProvider.getStorageInfo()` (use `totalBytes = -1L` for `"Unlimited"`), batch Room inserts (`chunked(200)`), and offload heavy crypto/IO to `Dispatchers.IO`.
