# Validation — Raha TV Browser 0.7.0 RC1

Date: 2026-09-20. Baseline: 0.6.0 R3 fixed. Version code: 19.

## Completed checks

- Real Gradle 8.13 / AGP 8.13.2 / JDK 17 build: `:app:assembleCompact :app:lintCompact :app:bundleRelease` — BUILD SUCCESSFUL.
- Android lint: **0 errors, 59 warnings**. Full report included under docs/validation.
- Java compilation and R8/resource shrinking passed for compact and release builds.
- APK signature verification passed (development certificate, **not the old installed certificate**).
- APK: **2,171,273 bytes (2.07 MiB)**. AAB: 3,654,466 bytes.
- APK package: `com.raha.browser.tv.preview`. Official permanently signed builds use `com.raha.browser.tv`.
- APK native libraries: none. One bundled Vazirmatn font (241328 bytes); Media3 also includes its small numeric Roboto font (3316 bytes).
- XML parsing and duplicate resource-name checks passed.
- 8 JSDOM scenarios passed: Persian/English × RTL/LTR × dark/light, Home clicks, recent history, escaped titles and search submission.
- 5 Java assertions passed for SRT/WebVTT timing, clamping at zero and preserving cue text/settings.

## Not verified

- Chromium visual test could not run: environment denied the browser's local singleton socket (`Operation not permitted`). The JSDOM test is **not** a substitute for rendering or pointer hit-testing on Android.
- No physical Android TV, emulator installation, USB device or real JW Player stream was tested.
- No actual 1080p/4K frame-rate, rebuffer or codec benchmark. Diagnostics are provided to make those tests possible.
- No upgrade against the previous APK/signature. Preview is intentionally separate and does not migrate previous data.
- No full dependency-CVE audit or penetration test. Source review found security defects and corrected them; it does not certify absence of malware or vulnerabilities.

## Warning assessment

The remaining warnings include platform-feature analysis through helper methods, JavaScript/HTTP browser functionality, newer dependency suggestions, scoped/limited photo access, accessibility/layout/style and hardcoded technical labels. They are retained in the report, not hidden with a lint baseline. Media3 unstable API usage is explicitly opted into against the pinned version. Custom Back handling uses AndroidX dispatcher.

## Device acceptance before calling this final

1. Test mouse and D-pad on Persian and English Home; reach recent visits; open/close tabs; toggle private without adding a tab; switch themes without losing normal tab URLs.
2. Test a known HLS 1080p stream, a hardware-supported 4K HLS/DASH stream and a local MKV, recording decoder, dropped frames and buffer.
3. Open an IPTV list with relative channel paths; search while playing; return from full screen; reopen saved sources.
4. Load SRT/VTT, change font size/style and timing; test audio/subtitle selection and resume.
5. Select USB folders, navigate down/up and test a large image. Confirm behavior when the TV has no document picker.
6. Build with the **existing permanent keystore**, compare signer SHA-256 and install over the old version without uninstalling it.

See ../SIGNING_AND_UPDATE_FA.md and REVIEW-0.7.0-FA.md for details and outstanding feature gaps.
