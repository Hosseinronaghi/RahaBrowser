# Raha TV Browser 0.7.0 RC3

Android TV browser using system WebView and Media3. Small universal APK, Persian/English UI, real isolated private profiles when supported, native streaming/local playback and IPTV lists.

This is a release candidate. Device playback, USB compatibility and upgrade signing still require verification. Read README_FA.md and docs/REVIEW-0.7.0-FA.md for exact implemented features and known gaps. See docs/RC2-TV-FA.md for build and test evidence.

Build: JDK 17, Gradle 8.13, Android SDK 36, `gradle :app:assembleCompact :app:lintCompact :app:bundleRelease`.
QA uses `com.raha.browser.tv.qa`. Official builds retain `com.raha.browser.tv`. The RC1 upgrade track retains `com.raha.browser.tv.preview` and requires the original RC1 key. See SIGNING_AND_UPDATE_FA.md.
