# Security boundaries

The Home bridge is restricted to the appassets HTTPS origin and main frame. Remote pages only receive a URL-discovery bridge that cannot itself launch activities. Web navigation accepts HTTP(S); local content/file access is disabled in web settings. SSL certificate validation remains enabled. Cleartext HTTP remains supported for user-selected legacy sites and streams.

Private profiles are feature-gated; normal sessions are never re-labelled private while retaining normal cookies. Private data cleanup is requested on close and abandoned profiles are cleaned on the next launch. This is not forensic secure erasure.

Stream Cookie/Authorization credentials are removed on cross-origin redirects, segments or external subtitle requests. Playlist and subtitle inputs have size limits. Image decoding samples down large media. Native activities other than the browser launcher are not exported.

No secrets/keystores belong in the repository. Use permanent signing secrets for official upgrades. Dependency vulnerability scanning and physical-device penetration testing were not completed for RC1. Read the validation report before release.
