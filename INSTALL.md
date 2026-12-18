# AIO Mobile — Installation & Operations Guide

AIO Mobile is an autonomous creative and engineering studio for Android built in Kotlin and Jetpack Compose, featuring:
- Direct **Gemini Web Session** integration with per-account usage metering and real rate limit handling.
- **Calm Editorial** design system adhering strictly to Material Design 3 (M3).
- **Dusk Workspace** with atomic transactional patches, hash verification, and structured check findings.
- **Floating Call Tray** (Dot, Pill, Peek, Full) with active-chat oneness.

---

## 1. Project Architecture

The codebase is split into two Gradle modules:
1. `:gemini-protocol` — Pure-Kotlin module (zero Android dependencies) responsible for request building, `SNlM0e`/`bl`/`f.sid` bootstrap parsing, framed stream chunk decoding (`wrb.fr`), delta diffing, usage page parsing, and log redaction.
2. `:app` — Android layer responsible for the Jetpack Compose Calm Editorial UI, Keystore-backed AES-256-GCM `WebSessionVault`, OkHttp HTTP/2 connection pooling, `GeminiForegroundTurnService`, Room database (v10 with migrations), and Dusk virtual file system.

---

## 2. Prerequisites & Building

- **Gradle Build**: Uses Gradle 8.11.1+ with Android Gradle Plugin (AGP) 8.7.2.
- **Java / Kotlin**: JDK 17, Kotlin 2.0.21.
- **Android Target**: `compileSdk = 35`, `minSdk = 26` (tested through Android 8.1 / Chrome 101).

### Build APK
```bash
./gradlew :app:assembleDebug
```

### Run Unit Tests
```bash
./gradlew :gemini-protocol:test :app:testDebugUnitTest
```

---

## 3. Gemini Connection Setup

Navigate to **Settings → Account → Gemini Connection**:
1. **Connection Mode**:
   - `Web session`: Direct connection to Gemini web sessions (HanaokaYuzu/gemini_webapi protocol). Provides per-account usage metering, reset timers, and multi-account switching.
   - `Gemini API`: Standard Google AI Studio API key route (`BuildConfig.GEMINI_API_KEY`).
   - `Google account`: Firebase AI Logic (`Firebase.ai`) Google Identity route.

2. **Connecting a Web Session Account**:
   - **Method 1 (Google Sign-In)**: Opens embedded WebView at `gemini.google.com`. After sign-in redirect lands on `/app`, cookies are extracted, tested with a bootstrap request, and securely stored in Android Keystore.
   - **Method 2 (Paste Full Cookie Header)**: For environments where embedded WebView sign-in is blocked. Paste the `Cookie:` header from desktop browser Developer Tools.
   - **Method 3 (Two-Field Entry)**: Enter `__Secure-1PSID` and optional `__Secure-1PSIDTS` manually.

3. **Rate Limit Switch Policy**:
   - `Ask me` *(Default)*: Prompts with a dialog before switching accounts or models; never switches silently.
   - `Auto-switch`: Automatically rotates to next active account.
   - `Wait for reset`: Waits until account reset time.

---

## 4. Dusk Workspace Shell & Plan Roadmap

- **Fixed Layout**:
  - `src/` — Source code files (`index.html`, `main.js`, `styles.css`, etc.)
  - `.aio/` — Work orders, plan, roadmap, and truth-source file (`project.aio`)
  - `.history/` — Transactional snapshots for one-tap Undo and rollback
  - `logs/` — Shell execution and check run logs
- **Dusk Commands**:
  - `aio project info` — Inspect current project manifest and revision
  - `aio check` — Run static and syntax checks across project source files (excluding `.aio/` and `.history/`)
  - `dusk status` — Workspace status and file diffs
