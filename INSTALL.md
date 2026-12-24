# AIO Mobile v7 (`0.3.0`) — Build & Install Guide (`INSTALL.md`)

## Installing the Compact Signed Release APK
1. Locate or assemble the signed release APK (**v0.3.0 / versionCode 13, 6.89 MB / 7,230,654 bytes, V2 signed**, SHA-256 `fc12ba5d689ce594b435d618ba4c2b5e62330f168ac312c6a2b0a63149c6e2ae`):
   - Direct safe-build file: `safebuilds/aiov0.3.apk.txt` (rename extension from `.txt` to `.apk` to install directly)
   - Direct build output: `app/build/outputs/apk/release/app-release.apk`
   - Compact safe-build assembly: open `safebuilds/assembly/assembler.html` offline in any browser and select/drop `safebuilds/assembly/aio_v0.3.0.part{1,2,3}.apk.part.txt` (or `aio_V7.0.part{1,2,3}`) (~2.4 MB each) to verify SHA-256 and download `aio_v0.3.0.apk`.
2. Transfer `aio_v0.3.0.apk` to your Android phone (Android 8.1+ / API 27+).
3. Allow installation from your file manager when prompted, then install.

## First-Time Gemini Web Session Setup
1. Open **Profile** (Account & Connections) -> **Gemini connection**.
2. Choose **Web session** (saved accounts remain encrypted locally with Android Keystore AES-GCM and are never included in backups).
3. Tap **Add account** and connect via Google sign-in, full cookie header paste, or manual `__Secure-1PSID` + `__Secure-1PSIDTS` entry.
4. Under **When a limit is reached**, the default is **Ask me**.

## Optional API Keys / Cloud Config
- Third-party keys (if using API key mode instead of Web Session) are entered inside the app's **Models & keys** screen or via the **Secrets panel in AI Studio** (`BuildConfig`), never in `local.properties`.

## Local Developer Verification Commands
```bash
# Pure-Kotlin protocol tests
./gradlew :gemini-protocol:test --no-daemon

# Full Android unit & Compose UI test suite
./gradlew :app:testDebugUnitTest --console=plain

# Build signed compact release APK (~6.86 MB)
./gradlew :app:assembleRelease -x lintVitalRelease --console=plain
```
