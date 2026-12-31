# Raha TV Browser 1.1.0 • build 33

Android TV browser using system WebView and Media3. Small universal APK, Persian/English UI, real isolated private profiles when supported, native streaming/local playback and IPTV lists.

Home now combines search, editable shortcuts, favorites, recent visits and optional local playback previews. Menu opens the tools drawer. The player starts on play/pause; captions have a dedicated shortcut.

QA artifacts are separate from signed releases. Device playback, USB compatibility and actual TV upgrades still require verification. See README_FA.md for remote control, XMLTV and live TV instructions.

Build: JDK 17, Gradle 8.13, Android SDK 36, `gradle :app:assembleCompact :app:lintCompact :app:bundleRelease`.
QA uses `com.raha.browser.tv.qa`. Official builds retain `com.raha.browser.tv`. The upgrade baseline is official build 26. Preview installs are separate. See SIGNING_AND_UPDATE_FA.md.
