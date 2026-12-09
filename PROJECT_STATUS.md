# AIO Mobile Project Status — v2.0.0

## Product Direction
AIO Mobile is an Android-native multi-provider AI chat and interactive creation studio (Android 7.0–15+, first-class Android 8.1 / API 27 support). Every interactive creation renders as a clean edge-to-edge 16:10 thumbnail card with a single top-right Star button, preserves full source across iterative edits, inspects itself via offscreen WebView rendering, and runs offline fullscreen or pinned to the home screen.

## Completed Upgrades (v2.0.0)
1. **Zero-UI Creation Cards & Starred Persistence**:
   - During generation, replies render the live dot-matrix progress block. When complete, `ArkInteractiveCard` (in Chat) and `InteractiveCreationCard` / `MediaCreationCard` (in Creations) display an edge-to-edge 16:10 thumbnail preview and a single top-right Star (★) toggle button.
   - Room v3 (`MIGRATION_2_3`) adds persisted `isStarred` flags on `dev_files` and `creative_assets`. `CreationRetentionManager` wipes expired unstarred items (configurable 7/14/30d or Manual only, with confirmation dialog and explicit unrecoverability notice) while protecting all starred items.
2. **Full Source Preservation & Progressive Context Reader**:
   - `CreationSourceTracker` locates the complete source code across thread history or saved `dev_files` for iterative follow-ups (`"add weapons"`, `"Improve in Chat"`, etc.) without rebuilding from a lossy summary.
   - `ProgressiveContextReader` detects tight context windows (Pollinations, DeepSeek, <=32K models), splits huge pastes/code along structural boundaries, reads them section by section with live progress headings, and recovers on context-overflow responses. High-context models (e.g., Gemini 1M) receive full source directly.
   - `ChatScreen` auto-converts large pastes (`>=1,200` chars or `>=26` lines) into previewable attachment pills with detected extensions.
3. **Web Search, URL Inspection & Autonomous Offscreen Creation Repair**:
   - `WebResearchClient` provides SSRF-hardened web search (DuckDuckGo HTML + Wikipedia API) and readable-page extraction for all providers, plus a 1-turn `[[WEB_SEARCH: ...]]` / `[[READ_URL: ...]]` agent loop.
   - `OffscreenCreationInspector` renders creations offline in a software offscreen `WebView`, checks JS errors, horizontal overflow, blank frames, and collapsed `<canvas>` sizing, writes live PNG thumbnails directly to `CreationThumbnailStore`, and runs a silent visual repair pass on flagged issues.
4. **Android 8.1 Compatibility & Real Wallpaper Theme Extraction**:
   - Fixed adaptive wallpaper theming on all Android versions (`WallpaperThemeExtractor` + `ThemeProvider`): API 31+ uses Material You dynamic colors with derived `AioVisualTokens`; Android 8.1–11 (API 27–30) uses zero-permission `WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` + `OnColorsChangedListener` and pure-Kotlin WCAG-checked HSL tonal palettes; optional gallery photo color extraction via Android Photo Picker (`PickVisualMedia`).
   - Added `100vh` + `var(--aio-vh)` fallbacks for pre-`dvh` WebViews, Canvas frosted sheen parity (`GlassModifiers.kt`), and `HomeShortcutInstaller` (`ShortcutManagerCompat.requestPinShortcut`) to pin interactive HTML/AIO creations directly to the Android home screen.

## Verification Status
- **Verified**: `compile_applet` (`compileDebugKotlin`), `:app:assembleDebug` (`13 MB`), and 27 JVM unit tests in `ReasoningAndCreationTest` (`tests=27, failures=0, skipped=0, errors=0`), including unit tests for `ProgressiveContextReader`, `CreationSourceTracker`, `WallpaperThemeExtractor`, `CreationRetentionManager`, and `WebResearchClient` SSRF guards.
- **Unverified / Blocked**:
  - `AioCreationCatalogTest` (annotated with `@RunWith(RobolectricTestRunner::class)`) failed in this offline build container while trying to fetch Android API 36 artifacts from Maven Central.
  - Physical Android 8.1 device rendering, WebView touch/DPAD/audio QA, and physical home-screen pinning remain unverified (no emulator/ADB is attached in the cloud build container).
  - Compiling standalone native Android APKs (such as an `InputMethodService` IME keyboard) directly inside the Android device remains not implemented without bundling a ~150 MB native `kotlinc`/`d8`/`aapt2` toolchain or remote build service; web/HTML creations pin natively as Home Screen apps via `HomeShortcutInstaller`.
