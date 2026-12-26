# Privacy — 1.0.0

No app analytics, advertising SDK or remote code loader is included in the reviewed source. Websites and the user's selected search/voice providers process their own requests. Android System WebView may use platform Safe Browsing services.

Favorites, last ten visits, normal tab URLs, IPTV sources and media resume positions are stored locally. IPTV sources may contain access tokens; do not share exported app data. Android app backup is disabled.

Private browsing requires WebView multi-profile support; otherwise it is unavailable. Private tabs do not enter history or tab restoration. Saving a private favorite requires confirmation. Closing private tabs requests data cleanup. Disk erasure is not instantaneous or guaranteed secure deletion. WebView private data may temporarily survive an abnormal process exit until cleanup on next launch. Private playback does not store resume positions.

Voice recognition uses a system-provided recognizer. File access is through user-selected documents or storage that Android grants to the app. Native playback sends site-provided headers, but cookie/authentication headers are scoped to the initial stream origin.


Site display preferences, station bookmarks and the last 20 station identifiers are saved locally. Opening a playlist may load logos from third parties. Requesting the guide contacts its XMLTV provider. The Xtream login form sends credentials to the selected HTTPS provider to request its M3U list, without adding the credential URL to saved sources. URLs added manually may include tokens and are included in exported backups.

Phone pairing is optional and runs over local HTTP on a trusted Wi-Fi/Ethernet network. The QR token expires after two minutes if not approved. The session ends on leaving the activity or after ten minutes. Do not send passwords. Checking for updates contacts GitHub only on request. Continue watching stores non-private media addresses and progress locally; clear them in Settings.
