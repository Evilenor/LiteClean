# Security

- **Internet is used for updates only.** LiteClean can read your storage to find junk, so its network use is kept as small as possible: one request to GitHub's release API to see whether a newer version exists, and the download of that release's APK. Both are HTTPS and only to `github.com`, `api.github.com` and `*.githubusercontent.com`; a redirect to any other host is refused. Nothing from your phone (no file names, app list or identifiers) is sent. There is no analytics and there are no accounts. "Check for updates automatically" in Settings switches the silent check off.
- **Updates are verified.** The downloaded APK is limited to 20 MB, checked against the SHA-256 published with the release (a download with no checksum is refused), and its package name must match the installed app and its version must be newer. Anything else is deleted and never offered for install. Installing always goes through Android's own installer, with your tap, and Android itself refuses an update that is not signed with the same key as the installed app. Release builds are checked in CI to be signed with the same key as the previous release.
- Permissions and why:
  - `INTERNET`: the update check and download described above, nothing else.
  - `REQUEST_INSTALL_PACKAGES`: lets LiteClean hand the verified update to Android's installer. Android asks you once to allow it.
  - `MANAGE_EXTERNAL_STORAGE` (Android 11+) / `READ`+`WRITE_EXTERNAL_STORAGE` (Android 6-10): find and remove temporary files, thumbnails, logs and empty folders in shared storage.
  - `KILL_BACKGROUND_PROCESSES`: the Free RAM button asks background apps to release memory.
  - `QUERY_ALL_PACKAGES`: to know which apps are installed (for Free RAM and the keep list). The list never leaves the phone.
  - `PACKAGE_USAGE_STATS` (optional, granted by you in Settings): read-only; lets the App cache screen show each app's cache and size. Never leaves the phone.
  - `RECEIVE_BOOT_COMPLETED`: keeps the daily auto-clean schedule after a reboot.
- What is cleaned is decided by `Rules.kt` (unit tested): only caches an app rebuilds by itself and clearly stale leftovers (`.tmp`, `.log`, unfinished downloads, empty folders). Files younger than 24 hours (7 days for unfinished downloads) are never touched. Your photos, videos, documents and music are never matched.
- The `Android/` folder (other apps' private data) is never entered. Symbolic links are never followed.
- Cache of other apps is cleared by asking Android itself to make room (`StorageManager.allocateBytes`); the system decides what to drop, so app data and accounts are not touched.
- Free RAM never touches system apps, keyboards, launchers, VPN apps, accessibility services, the default phone/SMS apps, live wallpapers or your keep list.
- Auto-clean only runs the safe items, only while the phone is charging and idle.
- Settings are stored in private SharedPreferences. There is nothing else to leak.
- Releases are built and signed by GitHub Actions and published with a SHA-256 checksum.

Found a problem? Open a GitHub issue.
