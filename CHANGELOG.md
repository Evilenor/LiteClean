# Changelog

## 1.3.1

- Fixed the About line and the file-access message, which still said the app has no internet permission. They now say that the internet is used only for the optional update check and nothing from the phone is sent.

## 1.3.0

Updates and support, like LiteDocs and LiteQR.

- Automatic update check: when the app opens, LiteClean looks for a newer release on GitHub, downloads it in the background, verifies its SHA-256 and package identity, and shows an "Install" bar on the home screen. One tap hands it to Android's installer.
- Settings: "Check for updates automatically" switch, a "Check for updates" row that shows the current state, and the version line.
- Donate card on the home screen (with a softly beating heart) and a "Support LiteClean" row in Settings. Both open the same support page as the other Lite apps.
- Safety of the updater: HTTPS to GitHub only (github.com, api.github.com, githubusercontent.com), redirects anywhere else are refused, 20 MB size limit, nothing from the phone is sent, and an APK whose checksum does not match is never installed.
- The app now declares the INTERNET permission (for the update check and download only) and REQUEST_INSTALL_PACKAGES (to hand the verified APK to Android). The automatic check can be switched off in Settings.
- APK size budget in CI raised from 150 KB to 175 KB.

## 1.2.0

The Noir redesign.

- New home: one hero with a single big number, a split-flap status board and one button, then the findings list and a Bento grid of live tiles (storage with a segment bar, memory, app cache, large files, duplicates, auto-clean).
- Floating dock for Home, Apps, Files and Settings.
- Review screen for every category: untick what must stay, and press and hold an item to ignore it forever. Safe categories start ticked; risky ones start empty and ask first.
- App-cache auto-clean (opt-in): with the Accessibility switch on, LiteClean presses the real "Clear cache" button in Settings for each app, a few seconds each. It only ever touches Settings, only that exact button, and stops by itself if a screen looks unfamiliar. Android's own "clear cached data" prompt is the fallback, and unticked or protected apps are always skipped.
- Settings: three near-black grounds (Black, Carbon, Ink), eight accent colours, a corner-radius slider, glow strength, the split-flap board, starfield motif, mono numbers, press animation and haptics, dock labels, auto-clean and the protected-apps list.
- The last scan shows instantly while a fresh scan runs in the background.
- Fixed a start-up crash risk on Android 11 when drawing edge to edge.
- Still no internet permission, no ads and no dependencies. English and Persian.
## 1.1.0

A new look and deeper scanning.

- All-new interface: live storage ring, storage and memory cards, tools grid, tappable categories, new launcher icon (adaptive and themed).
- App cache screen: every installed app with its cache and total size, sorted by cache. Needs the "usage access" permission (Android 8+), which you grant yourself.
- Large files screen: the biggest files on the phone with size filters; tick what you do not need and delete.
- Duplicates screen: finds files with exactly the same content (size, then partial and full hash). The oldest copy is always kept.
- Leftovers of removed apps: folders of apps that are no longer installed (off by default, asks first).
- Still no internet permission and no dependencies.
## 1.0.0

First release.

- One-tap clean of the safe junk: cache of all apps, thumbnails and hidden caches, temporary and unfinished files, logs, empty folders.
- Opt-in categories (off by default): Android trash and installer (.apk) files.
- Free RAM button with a keep list; VPNs, keyboards, launchers and system apps are protected automatically.
- Daily auto-clean while charging and idle (safe items only) and a Quick Settings tile.
- English and Persian (Farsi, right-to-left).
- No internet permission, no dependencies, tiny APK.
