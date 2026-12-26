# 1.0.0 — build 32

- 0.7.1: guard background WebView callbacks, focus, keyboard and tab restoration.
- 0.8.0: remote shortcuts, queue and explicit web Next, resume, subtitle decoding, sleep timer, buffer/retry policy.
- 0.8.5: IPTV channel number and search improvements; local sorting, captions and slideshows.
- 0.9.0: compact bilingual home, configurable rows and web full screen.
- 0.9.5: temporary phone pairing on a trusted LAN, backup options and manual release checks.
- 1.0.0: optional startup PIN, update file verification, build-26 QA upgrade test and separate offline signing.

# 0.7.0 RC4

Redesigned the bilingual TV home with flat light and dark palettes, compact shortcuts and favorites, and expandable recent visits. The remote moves between controls without editing the address; OK opens the on-screen keyboard. Application IDs and signer requirements stay on their existing tracks.

# 0.7.0 RC3

Flat two-color launcher icon and TV branding. Dedicated RC1 upgrade signing track, with application ID and certificate checks. Separate QA and official signing tracks.

# 0.7.0 RC2

Clean full screen, categorized playback settings, lazy tabs, background IPTV processing and JSON backup. See docs/RC2-TV-FA.md.

# 0.7.0 RC1 — 2026-09-20

- Fix cursor/content coordinate mapping and toolbar focus interception.
- Fix Home recent-history DOM collision and restrict privileged home actions to the local origin.
- Load Home via WebViewAssetLoader; bundle Vazirmatn once with OFL license.
- Replace shared-cookie pseudo-private tabs with feature-gated isolated WebView profiles.
- Restore ordinary tab URLs; close tabs individually; pause hidden web video.
- Add address keyboard; desktop overview and centered mobile viewport; web fullscreen callback.
- Bound playback memory, enable decoder fallback, add track selection and diagnostics.
- Add external SRT/WebVTT timing adjustment and bounded background subtitle/image reads.
- Scope native stream credentials to their original origin.
- Distinguish IPTV HLS manifests from channel lists; resolve relative URLs and bound downloads.
- Browse SAF directories asynchronously with parent navigation.
- Include new macOS-style Raha leaf/compass/play icon and TV banner.
- Build one universal APK. Isolate temporary-signature preview installs from the user's official app.
- Fix legacy Android URL-encoding compatibility and migrate custom Back handling to the dispatcher.

Known gaps and test boundaries: docs/REVIEW-0.7.0-FA.md and docs/RC2-TV-FA.md.
