# Galaxy v1.0.11

## What's New
- **Tele2Drive (Unlimited Telegram Cloud Drive):** Full native Android port powered by **TDLib** with QR Code, Phone/OTP, and 2FA login (`my.telegram.org/auth` setup guide), private `"Tele2Drive"` channel + pinned `teledisco-indice.json` three-way merge sync (100% compatible with desktop `Tele2Drive`), automatic 1900 MiB multi-part splitting & streaming concatenation, FLOOD_WAIT backoff, one-tap **Import Telegram Media** from Saved Messages/Channels, and optional **AES-256-CTR + scrypt** file encryption.
- **MEGA Cloud Connection Fixed:** Fixed session revocation after sign-in (`releaseLocalInstance()` preserves server session tokens for `fastLogin`), added Android X.509 CA trust bootstrap (`SSL_CERT_FILE` / `SSL_CERT_DIR`) for native `libcurl`+OpenSSL, added JNI listener strong retention & RPC timeouts, and improved actionable error diagnostics.
- **Google Drive & Cloud Albums Full Loading Fixed:** Fixed Google Drive root folder resolution (`GET /files/root?fields=id`), full multi-page cursor pagination (`supportsAllDrives=true`), `CloudBinaryContentProvider` authenticated thumbnail fetching (eliminating `lh3` bearer 401/403 drops), automatic 401/429 retry, full album indexing across **Google Drive**, **Dropbox**, **MEGA**, and **Tele2Drive**, and immediate cloud library DB persistence + album refresh.
- **Smoothness & Performance:** Added `contentType` optimization to cloud grids, concurrency-bounded thumbnail fetching, and off-main-thread crypto/TDLib execution.

## Installation & Update Notes
- Permanently signed with the official Galaxy release key (`versionCode = 124`, `arm64-v8a`) — installs cleanly over `v1.0.10` and earlier releases without uninstalling.
