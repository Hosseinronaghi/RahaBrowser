# Raha TV Browser 1.2.0 • build 34

1.2: use Subtitles → Primary / Second to preview encodings, normalize Persian letters, sync two lines, adjust FPS, search and save a UTF-8 copy. Text mode reads SRT, WebVTT and SSA/ASS dialogue (not advanced styling). Embedded captions and TTML use Media3. Audio → Music & sound includes device effects, shuffle, repeat and optional background playback while the player remains open. In Photos use More to choose a soundtrack or interval; use arrows to pan when zoomed. Media formats and audio effects depend on the TV.

Android TV browser using system WebView and Media3. Small universal APK, Persian/English UI, real isolated private profiles when supported, native streaming/local playback and IPTV lists.

Home now combines search, editable shortcuts, favorites, recent visits and optional local playback previews. Menu opens the tools drawer. The player starts on play/pause; captions have a dedicated shortcut.

QA artifacts are separate from signed releases. Device playback, USB compatibility and actual TV upgrades still require verification. See README_FA.md for remote control, XMLTV and live TV instructions.

Build: JDK 17, Gradle 8.13, Android SDK 36, `gradle :app:assembleCompact :app:lintCompact :app:bundleRelease`.
QA uses `com.raha.browser.tv.qa`. Official builds retain `com.raha.browser.tv`. The upgrade baseline is official build 26. Preview installs are separate. See SIGNING_AND_UPDATE_FA.md.
