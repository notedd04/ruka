# AIO Mobile v7 (`0.3.0`) — Build & Install Guide (`INSTALL.md`)

## Installing the Compact Signed Release APK
1. Locate or assemble the signed release APK (**v0.3.0 / versionCode 13, 6.86 MB / 7,197,206 bytes, V2 signed**, SHA-256 `67fa7bd44305fca1b5378000f8f16f8e1a2cdeef081504281fbf0f40a3e2aaac`):
   - Direct build output: `app/build/outputs/apk/release/app-release.apk`
   - Compact safe-build assembly (stored once — zero duplicate `.apk.txt` copies): open `safebuilds/assembly/assembler.html` offline in any browser and select/drop `safebuilds/assembly/aio_V7.0.part{1,2,3}.apk.part.txt` (~2.4 MB each) to verify SHA-256 and download `aio_v7.0.apk`.
2. Transfer `aio_v7.0.apk` to your Android phone (Android 8.1+ / API 27+).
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
