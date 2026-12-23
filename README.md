# AIO Mobile — AI Creation Studio

AIO Mobile is an Android-native multi-provider AI chat, hardware-bridged web studio, and standalone APK creation platform (Android 7.0–15+). It turns natural-language prompts into polished interactive web apps, 3D worlds, games, music tools, editorial sites, and more — all runnable inside a Chrome-grade WebView with offline Three.js, native `window.AIO` hardware bridges, and one-tap signed APK export.

## Product highlights

- **Smart intent routing** — casual chat stays lightweight; studio / engineering mode activates tools, roadmaps, and quality gates.
- **Creation engine** — domain-authentic HTML5 / Three.js / Web Audio artifacts with autonomous quality gates (SVG icons, no emoji UI, mobile viewport resilience, first-frame visual impact).
- **Thumbnail pipeline** — real offscreen WebView captures preferred; high-fidelity procedural museum-grade covers as reliable fallback.
- **APK builder & signer** — packages creations into standalone Android apps with offline vendor assets and correct WebView boot.
- **Gemini protocol layer** — pure-Kotlin streaming, Web Session vault, framed stream parsing, and multi-provider support.
- **Security** — Android Keystore AES-GCM credential vault, encrypted preferences, zero-trust Firebase rules where enabled.
- **Discord / Ruka companion features** — multi-bot Gateway awareness, moderation, scheduled posts, Lounge mini-games (where present).

## Project stack

- Kotlin + Jetpack Compose / Material 3
- Room (schema versions 5–13) + Preferences DataStore
- Android Keystore AES-GCM vault
- OkHttp + WebView + offline Three.js (vendor assets)
- Gradle Kotlin DSL, modern AGP / Kotlin toolchain
- Pure-Kotlin `:gemini-protocol` module for stream framing & sanitization

## Import and run

1. Open this directory in a compatible Android Studio installation.
2. Install Android SDK platform matching `compileSdk` / `targetSdk` (see `app/build.gradle.kts`).
3. Use a JDK version supported by the configured Gradle / AGP pair (typically JDK 17 or 21).
4. Allow Android Studio to sync the Gradle distribution.
5. Run the `app` configuration on an Android 7.0+ device or emulator.

Never commit `.env`, API keys, bot tokens, or signing keystores.

## Architecture notes

- `com.example.engine.*` — creation catalog, staged generation, quality gates, thumbnail pipeline, APK builder, tool executor, Dusk/VFS, Codespace offload.
- `com.example.ui.*` — Compose M3 screens (Chat, Creations, Settings, studio components, thumbnail renderer).
- `com.example.viewmodel.ChatViewModel` — unified streaming pipeline, intent classification, agentic tool loop.
- `com.example.gemini.*` + `:gemini-protocol` — Web Session, streaming, sanitization.
- Quality gates and creation briefs reject placeholders, emoji-as-UI, sparse CSS, and blank first frames so artifacts stay visually appealing.

## Known focus areas (lead engineering)

- Keep real WebView thumbnail capture reliable (software layer for DOM, hardware awareness for WebGL).
- Prefer captured frames over procedural covers when the frame is non-uniform and free of placeholder markers.
- Enforce the autonomous quality engine before finalizing any creation so the gallery never fills with duff stubs.
- Maintain first-frame paint and 16:10 thumbnail readiness as non-negotiable requirements in the system prompt.

## Version

See `app/build.gradle.kts` and `metadata.json` for the current `versionName` / `versionCode`.
