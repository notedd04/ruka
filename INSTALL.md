# Installing AIO v6

## Safe Build Locations
When the signed release APK export completes, identical copies are placed at:
- `/safebuilds/aiov5.apk.txt`
- `/aiov5.apk.txt`
- `/apk.txt`

> Note: The `.apk.txt` extension prevents chat/cloud filters from stripping the binary. Rename the file to `aiov6.apk` before installing on Android.

## Install Steps
1. Download one of the exported files and rename it from `.apk.txt` to `.apk`.
2. Verify file integrity if desired using `sha256sum` against the exported hash printed in the build summary.
3. Transfer the APK to your Android device (Android 8.1 / API 27 or newer).
4. Allow **Install unknown apps** for your file manager when prompted, then install.
5. Do **not** uninstall an older version signed with the same debug/release key if you want to keep local projects and chats intact.

## Connecting Gemini Web Session
1. Open **Settings → Account → Gemini connection**.
2. Select **Web session**.
3. Choose one of the three sign-in methods:
   - **Connect with Google (WebView)** — isolated browser jar; clears cookies before and after capture.
   - **Paste full cookie header** — fallback if Google blocks embedded WebView login.
   - **Two-field manual entry** — masked `__Secure-1PSID` and optional `__Secure-1PSIDTS`.
4. Leave **When a limit is reached** on **Ask me** (default) so AIO never switches accounts or providers silently.

## Troubleshooting & Safe Mode
- If startup crashes twice within 60 seconds during Web session initialization, AIO automatically launches in **Safe mode** (skips auto-bootstrap). Open **Settings → Advanced → Developer mode → Diagnostics** to copy the redacted crash report and tap **Resume** when ready.
- Project files live inside Dusk's virtual `/projects/<slug>/` workspace and are never deleted by unstarred draft cleanup.
