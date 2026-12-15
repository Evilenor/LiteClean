# LiteClean

**Featherweight cleaner for Android.** One tap clears the junk that quietly fills a phone â€” cache, thumbnails, temporary files, logs, empty folders â€” and a button frees RAM. A tiny APK, no ads, no analytics, no dependencies, and **internet only for the optional update check**. Built for old phones with little storage and memory.

[Download the latest APK](https://github.com/Evilenor/LiteClean/releases/latest) Â· [ÙØ§Ø±Ø³ÛŒ](README.fa.md)

## What it cleans

| Category | What it is | Default |
|---|---|---|
| Apps' cache | Cache of every installed app, cleared by asking Android itself to make room | on |
| Thumbnails & hidden caches | `.thumbnails`, `.cache`, `.tmp` folders | on |
| Temporary & unfinished files | `.tmp`, stalled downloads (`.crdownload`, `.part`) | on |
| Log files | `.log` | on |
| Empty folders | Left behind by removed apps | on |
| Recently deleted | Android trash (`.trashed-*`) | **off** |
| Installer files | `.apk` packages | **off** |

Safe by design:

- Files younger than 24 hours (7 days for unfinished downloads) are never touched.
- Photos, videos, documents, music and everything else not listed above are never matched.
- `Android/` (other apps' private data) is never entered; symbolic links are never followed.
- Anything that is not on by default asks for confirmation first.

## Tools

- **App cache** — every installed app with its cache and total size (grant "usage access" once, Android 8+).
- **Large files** — the biggest files on the phone, with size filters.
- **Duplicates** — files with exactly the same content; the oldest copy is always kept.

## Free RAM

Asks background apps to release memory and shows the RAM that really became available. System apps, keyboards, launchers, VPN apps, accessibility services, the default phone/SMS apps and your **keep list** are never touched.

## Automatic

- **Auto-clean** every 12 hours while the phone is charging and idle (safe items only).
- **Quick Settings tile** â€” pull the shade down, tap, done (junk + RAM).

## What Android does not allow

Android does not let a normal app delete other apps' private cache folders directly (and since Android 11 `Android/data` is closed even with all-files access). LiteClean uses the official routes that work without root: it asks the system to allocate space and the system drops cache to make room; it can open Android's own "clear cached data" prompt (one tap clears every app); and, if you switch it on, an Accessibility auto-clean presses the real "Clear cache" button in Settings for each app. It only ever presses that one button, only inside Settings, and stops by itself if a screen looks unfamiliar. Cache only — app data is never touched. How much each route frees is decided by Android, and LiteClean shows only what really became free. For deeper cleaning you would need root or Shizuku-style access, which LiteClean deliberately does not require.

## Privacy

Internet is used only for the optional update check: HTTPS to GitHub, nothing from your phone is sent, and a download that does not match its SHA-256 is never installed. You can switch the check off in Settings. See [docs/SECURITY.md](docs/SECURITY.md).

## Requirements

Android 5.0+ (API 21). Cleaning other apps' cache needs Android 8.0+. On Android 11+ allow "All files access" when asked; on Android 6â€“10 allow storage permission.

## Build

Built, tested, signed and released by GitHub Actions (`Build & Release`). A release is created by pushing a `vX.Y.Z` tag that matches `versionName`; the workflow publishes `LiteClean.apk` and its SHA-256 checksum.

## License

Proprietary, free to use â€” see [LICENSE](LICENSE). Support: https://the-evilenor.vercel.app/support
