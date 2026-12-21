# AIO v6 — Build & Install Guide (`INSTALL.md`)

## Installing the APK
1. Export or locate the built release APK (verified **v0.1.0 / versionCode 10, 6.7 MB / 7,034,359 bytes, V2 signed**, SHA-256 `194e40761ff5079c611563a90b42f1a00331424c124b05eeb6373a10fabcbaea`):
   - `app/build/outputs/apk/release/app-release.apk`
   - Identical safe-build copies: `safebuilds/aiov0.1.apk.txt`, `safebuilds/aiov6.apk.txt`, `aiov6.apk.txt`, and `apk.txt` (rename `.apk.txt` to `aio-0.1.apk` before installing).
2. Transfer the APK to your Android phone (Android 7.0+ / tested target Android 8.1+).
3. Allow installation from your file manager when prompted, then install.

## First-Time Gemini Web Session Setup
1. Open **Profile** (Account & Connections) -> **Gemini connection**.
2. Choose **Web session** (your saved accounts remain encrypted locally with Android Keystore AES-GCM and are never included in backups).
3. Tap **Add account** and use one of the three methods in order:
   - **Connect with Google** (in-app WebView; reads cookies from this app's isolated store only, never Chrome).
   - **Paste full cookie header** (fallback if Google blocks embedded sign-in).
   - **Manual two-field entry** (`__Secure-1PSID` and optional `__Secure-1PSIDTS`).
4. Under **When a limit is reached**, the default is **Ask me** (zero silent switching across providers, models, or accounts).

## Optional API Keys / Cloud Config
- Third-party keys (if using API key mode instead of Web Session) are entered inside the app's **Models & keys** screen or via the **Secrets panel in AI Studio** (`BuildConfig`), never in `local.properties`.

## Local Developer Verification Commands
```bash
# Pure-Kotlin protocol tests
./gradlew :gemini-protocol:test --no-daemon

# Focused AIO v6 architecture & web session unit tests
./gradlew :app:testDebugUnitTest --tests "com.example.AioV6ArchitectureTest" --tests "com.example.WebSessionAndDuskOverhaulTest" --no-daemon

# Build release APK
./gradlew :app:assembleRelease --no-daemon
```
