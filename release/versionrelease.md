# AIO Mobile v0.3.1 — Version Release Notes

- **App Name:** AIO Mobile
- **Application ID:** `com.aistudio.aiomobile.vxqrtn`
- **Version:** `0.3.1` (`versionCode` `14`)
- **Min / Target / Compile SDK:** `27` / `36` / `36`
- **Artifact:** `release/aiov0.3.1.apk`
- **Size:** `6,863,831` bytes (~6.55 MB, R8 minified & resource-shrunk)
- **SHA-256:** `0a8435735783757f255ecfe1f773924b3d35f79cd1608a08a2ea1ad88c334ce1`
- **DEX Layout:** Single DEX (`classes.dex`)
- **Signature Verification:** `apksigner verify --verbose` passed (APK Signature Scheme v2, 1 signer)

## What Changed in v0.3.1 (Publishability, Normal-Chat Creation & Beta-Tester Readiness)

- **Play-Safe APK Export (No Install Permission):** Removed `REQUEST_INSTALL_PACKAGES` from the manifest and upgraded the Export & Icon Studio wizard to **Save APK** (system file saver to Downloads/Files), **Share APK** (`FileProvider`), and **Copy details** (package ID, size, and SHA-256 verification summary).
- **Zero-Permission Media & Opt-In Overlay:** Removed `READ_MEDIA_AUDIO` and `READ_EXTERNAL_STORAGE`, replaced device audio scanning with zero-permission document picking, and set the floating voice overlay to **off by default** (opt-in inside **Settings → Advanced**).
- **SaaS-Grade Normal-Chat Creations & Offline Libraries:** Expanded model output token ceilings (up to 64k), prevented unrelated project bindings from hijacking fresh single-shot builds, bundled offline vendor rewriting for `three`, `three/addons/`, `three/examples/jsm/`, and `muse-motion` (including CDN specifiers and import-map merging), and exempted SVG/notation symbols in UI emoji checks.
- **Rich Android Bridge APIs & Generated Media Serving:** Added structured collection storage (`AIO.db`), native Android print/PDF export (`AIO.print`), `Blob`/`ArrayBuffer` binary saving (`AIO.files.save`), image picker (`AIO.pickImage`), 12 MB document-reader streaming, and virtual HTTPS serving + HTTP Range playback for generated images and audio (`https://aio.ark.local/aio-media/<file>`).
- **Firebase AI First + Split-Timeout Failover:** Enforced per-model thinking-level guards (`LOW` on `gemini-4-hydrogen` / `gemini-3.8-flash`, `MINIMAL` on `gemini-3.5-flash-lite`, `MEDIUM` default on `gemini-nano-banana-2.1`) and added automatic failover from primary Firebase AI models (`25s`) to `gemini-3.5-flash-lite` (`35s`) on timeouts, `429`, `503`, or `504` errors (never failing over on `400`, `403`, or cancellations). Removed the debug App Check fallback from release builds.
- **Focused UX (AI Chat + Projects Studio):** Simplified onboarding copy, Chat welcome starters, and top-level Settings (`Account`, `AI`, `Appearance`), tucking Web Session, API keys, Workspace OAuth (Beta), Local Workspace/Terminal, overlay, and Diagnostics under **Advanced**. Renamed "Dusk 4 GB Virtual OS" wording to **Local Workspace**, defaulted project storage to on-device Local Workspace, and removed the placeholder `default_web_client_id`.
- **Repo Hygiene & Reliability Fixes:** Hardened SSRF protections in `WebResearchClient`, added atomic cloud deletion tombstones, made read-only code inspection skip retry-guard mutation, deleted stray `6.4 MB` `app/apk.txt`, added `temporal/.gitkeep`, and archived old `V01_*.md` / phase audit docs to `docs/archive/`.

## Verification Summary
- `compile_applet` — Passed.
- `:gemini-protocol:test` — Passed.
- `:app:testDebugUnitTest` (`Phase2CreationAndQualityAuditTest`, `WorkModeResolverTest`, `PublishabilityReadinessTest`, `ProviderAndSyncAuditTest`) — Passed (33 tests).
- `:app:assembleRelease` + `aapt2 dump badging` + `apksigner verify --verbose` — Passed (`REQUEST_INSTALL_PACKAGES`, `READ_MEDIA_AUDIO`, and `READ_EXTERNAL_STORAGE` confirmed absent from the release APK).

> **Before Google Play Console upload:** Sign with your private upload keystore (or Play App Signing) and register the release/Play SHA-1 and SHA-256 fingerprints in Firebase.

---

# AIO Mobile v0.3.0 — Version Release Notes

- **App Name:** AIO Mobile
- **Application ID:** `com.aistudio.aiomobile.vxqrtn`
- **Version:** `0.3.0` (`versionCode` `13`)
- **Min / Target / Compile SDK:** `27` / `36` / `36`
- **Artifact:** `release/aiov0.3.0.apk`
- **Size:** `6,830,011` bytes (~6.51 MB)
- **SHA-256:** `19cd7d51972ad54b7968bdd5ec1f51462c92c70a0e1b749ad4c893ff8be7c02d`
- **DEX Layout:** Single DEX (`classes.dex`, R8 minified & resource-shrunk)
- **Signature Verification:** `apksigner verify --verbose` passed (APK Signature Scheme v2, 1 signer)

---

## What Was Fixed and Improved in v0.3.0

### 1. Reliable Generated Media Link Extraction & Normalization
- **Canonical Media Link Normalization (`GeminiTextSanitizer.normalizeCandidateMediaUrl`):**
  - Unescapes JSON-encoded URL sequences (`\u003d`, `\u0026`, `&amp;`, `\/`) and trims trailing Markdown punctuation or unmatched closing brackets without altering query parameters.
  - Resolves protocol-relative URLs (`//lh3.googleusercontent.com/...`), site-relative Gemini media paths (`/gg/`, `/gg-dl/`, `/rd-gg/`, `/rd-gg-dl/`, `/aida/` -> `https://lh3.googleusercontent.com...`), and bare media host strings (`lh*.googleusercontent.com/`, `storage.googleapis.com/`, `contrib*.googleusercontent.com/`).
  - Recursively unwraps Google redirect links (`google.*/url?q=...` and `%2Frd-gg-dl%2F...` targets) so links inside chat streams and history batches resolve directly to downloadable media endpoints.
- **Accurate Stream & History Classification (`FramedStreamParser`, `UsagePageParser`):**
  - Latches media-generation context (`music_generation_content`, `audio_generation_content`, `video_generation_content`) across frames of a streamed response (`rememberedStreamMimeHint`), preventing late-arriving `/rd-gg-dl/` audio or music tracks from being misclassified as images when Google replaces placeholder tokens mid-stream.
  - Expands Markdown and bare-URL scanning to catch escaped, site-relative, and Google-storage URLs cleanly while still stripping internal Google plumbing placeholders from visible message prose.

### 2. Cross-Process Media Caching, Auth Cookie Recovery & Streaming
- **Cross-Process Registry Sync (`LocalMediaStreamingProxy`):**
  - Fixed a cross-process lookup gap between `:workstation_engine` and the UI process caused by 1-second filesystem `lastModified()` granularity on `aio_media_refs.json`: the proxy now tracks both file timestamp and byte length, reloads and merges from disk on any in-memory cache miss, and merges disk entries before writing so neither process overwrites the other.
  - Tightened `isLoopbackProxyUrl()` specifically to `/stream/` proxy endpoints and re-binds dead or cross-process loopback URLs to the active local proxy port transparently.
- **Hardened Upstream Fetch & Local Playback (`LocalMediaStreamingProxy`, `WebSessionGeminiClient`, `GeminiMediaPlayerCard`, `AudioMediaHelper`):**
  - Rejects HTTP `401`/`403` auth failures and non-media HTML/`)]}'`/JSON error payloads before caching, automatically calls `rotateCookies(accountId)` between fetch attempts, and expands cookie/header scoping to `lh*.google.com`, `drive.google.com`, and `docs.google.com` (keeping `storage.googleapis.com` and `googlevideo.com` cookie-free).
  - Sniffs `Content-Type` headers and binary magic bytes (`WAV`, `MP3/ID3`, `OGG`, `FLAC`, `MP4`, `PNG`, `JPEG`, `WEBP`), caches MIME sidecars (`.mime`), supports `invalidateCache` / `forceRefresh` on Retry, and prefers local file descriptor / cached file playback in `MediaPlayer` to eliminate localhost streaming stalls.

### 3. Live Gemini Status, Chronological Thinking Steps & Cleaner UI
- Extracts nested Gemini thinking blocks (`cand[37]`) into clean, expandable chronological steps inside `ReasoningStatusHeader`, replacing generic spinners with real-time Gemini phase indicators (e.g., thinking headlines, *Composing track…*, *Writing code…*, *Writing response…*, *Syncing final result…*).
- Decluttered the chat header and inline status presentation for an Anthropic/Claude-inspired calm surface hierarchy.

### 4. Smoother Streaming & Background Worker Reliability
- Reduced streaming UI jank and scrolling lag by avoiding redundant `fsync()` calls on high-frequency journal writes, omitting duplicate trailing prose from per-tick segment JSON snapshots, hoisting heavy Markdown regexes, and memoizing parsed blocks in `MarkdownAndCodeView`.
- Hardened `:workstation_engine` (`AiWorkerProcessService`) with `START_STICKY` task recovery, scoped `WakeLock`/`WifiLock` acquisition during turns, periodic 2-second heartbeats (`AiWorkerCoordinator`), and Room persistence reconciliation before clearing active streaming UI.

---

## Verification Summary
- `:gemini-protocol:test` — Passed (including URL normalization, cross-frame `music_generation_content` classification, error 15 trailer handling, and redirected history media parsing).
- `:app:testDebugUnitTest` (`AioWorkerAndTimelineFixesTest`, `AnimationAndInterleavedTimelineTest`, `GeminiReliabilityUpgradeTest`, `WebSessionAndDuskOverhaulTest`) — Passed (including cross-process `LocalMediaStreamingProxy` token resolution, HTTP 206 byte-range WAV streaming, HTML rejection, and `forceRefresh` recovery).
- `:app:assembleRelease` + `compile_applet` — Passed.
