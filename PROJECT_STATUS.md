# AIO Mobile Project Status — v3.2.0

## Product Direction
AIO Mobile is an Android-native multi-provider AI chat, hardware-bridged web studio, and standalone APK creation platform (Android 7.0–15+). Version 3.2.0 resolves standalone APK rendering & Three.js offline bundling, locks Developer Mode and Casual model selection against unintended switches, elevates web/native-bridged engineering & UI craft, fixes desktop Chrome preview width and music player synth playback, streamlines Chat activity rows and Creations chrome, and ships a verified signed release build to `safe_builds/aio-v3.2.0.apk.txt`.

## Completed Upgrades (v3.2.0)
1. **Standalone APK Black-Screen Fix & Wrapper Rewrite**:
   - Rebuilt `aio_wrapper_base.apk` (`WrapperActivity`) with explicit `FrameLayout` + `WebView` match-parent layout, layout-synchronized `addOnLayoutChangeListener` boot, `WindowInsets` `--aio-vw`/`--aio-vh` injection, offline `vendor/three` asset request interception with CORS, and native boot watchdog fallback.
   - Updated `AioApkBuilderAndSigner` to normalize HTML via `ArkEngineBuilder.ensurePlayableHtml` and auto-bundle offline Three.js assets inside exported `.apk` packages.
2. **Model Selector Consistency & Lock**:
   - Guarded `normalizeLegacyModelId` strictly to Gemini models in `UserPreferencesStore`, removed automatic model mutation on conversation switches and Developer Mode retries (`maxFailoverHops = 0`), and aligned selector pills with actual generation models.
3. **Deep Web/Native Engineering, Music Player & Preview Polish**:
   - Upgraded `AioCreationCatalog`, `AioStagedCreationEngine`, and `AioAutonomousQualityEngine` with domain-authentic editorial UI standards, full `window.AIO` hardware parity, Kotlin/Compose engineering guidance, and placeholder/stub rejection.
   - Fixed `MUSIC_PLAYER_HTML` synth demo playback/next/prev/scrubbing when `window.AIO` exists, fixed Desktop Chrome mode 1120px layout scaling and page luminance detection in `GameWindowActivity`, replaced boxed tool pills with subtle inline activity rows + Image Creation thumbnail cards in `ChatScreen`, and removed redundant header/retention bloat in `CreationsScreen`.

## Verification Status
- **Verified**: Unit/Robolectric suite (`:app:testDebugUnitTest`), `compile_applet`, `:app:compileReleaseKotlin`, `:app:assembleRelease`, cryptographic `apksigner verify` on both `app-release.apk` and `safe_builds/aio-v3.2.0.apk.txt`.
- **Unverified / Blocked**: Physical Android device rendering and audio QA (no physical device / emulator / ADB attached in cloud container).
