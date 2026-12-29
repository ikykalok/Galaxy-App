# Galaxy v1.0.10

## What's New
- **Google Photos Integration (Picker API):** Connect securely with Google (`photospicker.mediaitems.readonly`), pick photos & videos via Chrome Custom Tabs, stream thumbnails & full-resolution photos/videos, download locally, or copy items across clouds (honest read-only handling).
- **Google Drive Integration:** Full media-only browsing (`image/*` & `video/*` plus folder navigation), pagination, streaming download, resumable chunked uploads, folder creation, in-cloud move, delete, and direct edit + save back via Galaxy Editor.
- **Dropbox Integration (OAuth 2.0 PKCE):** Official Dropbox Android SDK with PKCE authorization (zero App Secret in APK or repo), Keystore-encrypted refresh credentials, media-only gallery browsing, high-res thumbnails, chunked video uploads, temporary streaming links, move, delete, and edit save-back.
- **MEGA End-to-End Encrypted Integration:** Official MEGA C++ SDK (`libmega.so` via isolated `:app:cloud:mega` JNI module) with Email/Password + 2FA TOTP login, Keystore-encrypted session tokens (`dumpSession` / `fastLogin` — zero plaintext passwords), media-only node & folder navigation, E2EE thumbnails, streaming download/upload, video playback, move, delete, and edit save-back.
- **Cross-Cloud Streaming Transfers:** Copy or Move photos & videos directly between connected clouds with live progress, transfer speed, cancellation, and destination integrity verification before optional source deletion.

## Installation & Update Notes
- Permanently signed with the official Galaxy release key (`versionCode = 114`, `arm64-v8a`) — installs cleanly over `v1.0.9` and earlier releases without uninstalling.
