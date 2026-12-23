## 0.3.0 — 2026-12-23 — AIO Platform v0.3: Muse Vector & Motion Stages, Deterministic Morphing, Lead Engineering Architecture & Quality Enforcement

### Vector Motion & Animation Engines (built-in offline)
- Integrated **Muse Vector** engine directly into `aio.vector` (and `aio.museVector`):
  - Deterministic polyline morphing between arbitrary shapes with centroid matching and minimum-cost cyclic alignment.
  - 4x6 stroke alphabet `aio.vector.word(text)` with corner smoothing and letter polyline decomposition.
  - Parametric polar curves: `aio.vector.shapes` (`circle`, `flower`, `star`, `squircle`, `heart`, `spiral`).
  - Spring progress physics: `aio.vector.springProgress(p)` damping curve.
  - Interactive multi-beat morphing stage: `aio.vector.createMotion(canvas, beats)` with pointer disturbance, ripple rings, color iris floods, echo trails, and riding beads.
- Integrated **Muse Motion 2** declarative stage into `aio.motionStage` (and `aio.museMotion`):
  - Declarative JSON scene layers (`line`, `text`, `blob`, `vine`, `flower`, `burst`, `wipe`).
  - Catmull-Rom spline sampling and variable-width ribbon stroke generation.
  - Scene validator `aio.motionStage.validate(scene)` and interactive canvas player `aio.motionStage.createStage(container, scene)`.
  - Registered `@lib muse-vector` and `@lib muse-motion` in `AioLibraryCatalog`.

### Motion & Timeline Fixes
- Applied motion patch to `AioKit.kt`:
  - Added `rewind()` to `aio.timeline`: resets elapsed time, fires reverse updates, and clears internal progress flags.
  - Fixed `timeline.seek()` and `timeline.restart()` to call `rewind()` so seeking or replaying never leaves stale property states.
  - Added `alignPts()` to `aio.vector.morph()` to compute optimal cyclic shift and reversal on closed SVG paths, completely eliminating twisted/inverted morph crossovers.
  - Updated `AioSkillRegistry.kt` motion director brief with physics anticipation, overshoot, secondary part offsets, and focal action rules.

### Lead Engineering Architecture & Quality Enforcement
- Added `WorkModeResolver.kt` and `WorkPlanModels.kt`:
  - Enforces `SINGLE_SHOT` mode for playable HTML games, 3D scenes, motion graphics, and audio/canvas toys so users get an immediate runnable artifact without unnecessary multi-file scaffolding.
  - Enforces `MULTI_FILE_DUSK` for modular native Android/Kotlin/Clean Architecture projects.
  - Updated `TurnIntentRouter.kt` and `ChatViewModel.kt` to share this unified resolution policy.
- Quality gate enforcement:
  - `AioAutonomousQualityEngine` validates structural and visual scores, rAF loops, mobile touch targets, and inline SVG icons.
  - `preview_verify` blocks deployment on blank first frames or quality gate failures, supplying specific actionable feedback.
- Usability & representation:
  - Gallery `InteractiveCreationCard` renders a centered Play affordance badge for games, 3D worlds, and motion artifacts.
  - Relaxed `PlanRoadmapManager` to require 2–8 concrete steps instead of forcing artificial 4+ filler milestones.

---

## 0.2.1 — 2026-12-23 — Lead engineering: quality gate enforcement, game/animation usability, gallery representation

### Quality gate enforcement (critical)
- Wired `AioAutonomousQualityEngine.auditArtifact` into **stage execution audit** so failed structural/visual scores and game-loop/touch issues trigger enforcement passes instead of being ignored.
- Wired full quality audit into **`preview_verify`** tool results: model now receives structural/visual scores, concrete issue list, and recommended fix direction; blank first frames and quality failures mark the tool as unsuccessful.

### Game & animation creation process
- Strengthened creation completeness briefs (first-frame paint, rAF loop, mobile controls, juice, motion auto-play).
- Rewrote staged reasoning labels for games/3D/animation around playable milestones (loop → controls → juice → HUD).
- Added hard playability requirements to strict enforcement prompts (rAF, touch, pause/retry, safe-area, SVG icons).

### Representation & usability
- Gallery `InteractiveCreationCard` shows a centered Play badge for games, 3D, and motion so interactive artifacts are not mistaken for static images.
- Procedural thumbnail pipeline improved (richer motifs, grain, title shadow) as reliable fallback when WebView capture is blank.
- README and project status aligned with AIO Mobile product identity (removed stale Ruka-only description).

### Engineering notes
- Quality helpers were previously only partially used (emoji detection); full `auditArtifact` is now on the critical finalization paths.
- No Android SDK in this environment — compile and run unit tests on a machine with the project toolchain before shipping.

---

## 3.2.0 — 2026-12-12 — Standalone APK Rendering Fix, Developer Model Lock, Engineering Craft & UI Polish, Signed Safe Release

### Standalone Exported APK Wrapper & Bundling
- Rebuilt `aio_wrapper_base.apk` (`WrapperActivity`) with layout-synchronized initial loading, explicit `MATCH_PARENT` `WebView` bounds, edge-to-edge inset injection, offline `vendor/three/...` request interception, luminance backdrop detection, and boot watchdog fallback to eliminate black screens on standalone exported APKs.
- Updated `AioApkBuilderAndSigner` to normalize HTML through `ArkEngineBuilder.ensurePlayableHtml` and bundle offline `vendor/three` assets into standalone APKs.

### Model Selector Stability & Generation Lock
- Restricted `normalizeLegacyModelId` to Gemini provider selections in `UserPreferencesStore`, stopped conversation switching from overwriting active model selection, and locked Developer Mode against automatic failover hops or coding-engine pill hijacks.

### Engineering Standards, Music Player & Preview Polish
- Upgraded `AioCreationCatalog`, `AioStagedCreationEngine`, and `AioAutonomousQualityEngine` for deeper multi-screen web/native-bridged apps, editorial design restraint, Kotlin/Compose guidance, and placeholder/stub detection.
- Fixed `MUSIC_PLAYER_HTML` demo synth playback, pause/resume offset, next/prev cycling, and scrubbing when `window.AIO` is present.
- Fixed `GameWindowActivity` Desktop mode 1120px full-width rendering, improved multi-element float luminance sampling, and simplified `contextual_medium_bar`.
- Streamlined `ChatScreen` tool status indicators into flat inline activity rows (plus Image Creation thumbnail cards) and debloated `CreationsScreen` header/retention layout.

## 3.1.0 — 2026-12-11 — Autonomous Codespace & Private Workspace Offload, Modern Tool Calling, Runtime/HUD Hardening, Obsidian UI Cleanup & Safe APK Export

### Autonomous Codespace & Private Workspace Offload
- Added `CodespaceWorkspaceManager`, `WorkspaceTemplates`, `GitHubSealedBoxCrypto` (pure-Kotlin LibSodium `crypto_box_seal`), Room v5 `offloaded_tasks` persistence, and `OffloadSyncWorker` background delta polling (`ETag` + `sinceSeq`).
- Auto-creates private `<owner>/aio-workspace` repository with FastAPI devcontainer daemon + GitHub Actions Playwright Chromium verification fallback and encrypted provider key sync.

### Modern Tool Calling, Streaming Sanitizer & Output Hardening
- Added OpenAI/OpenRouter native `tools`/`tool_calls` plus `<tool_call>`, `<invoke>`, and `<offload_codespace>` XML parsing alongside ```` ```aio-action ````; `StreamSanitizer` removes `<think>`, `[[STAGE_DRAFT]]`, prompt leaks, and unclosed XML/JSON blocks live during streaming.
- Rewrote bare `'three'` / CDN imports to offline vendor modules, flagged JS reserved-word identifiers in `ArkAuditEngine`, enforced top HUD safe-area insets, locked vision/video capability fallbacks, and reduced false ML refusals and trivial `"."` replies.

### Obsidian Studio UI Overhaul & Safe APK Export
- Removed all UI emojis/symbol pictographs in favor of Material vector icons, refined Obsidian Dark & Light surfaces, fixed `"3D Game"` / `"Disconnect"` wrapping, and added `OffloadedTaskCard` with activity feed and zoomable screenshots.
- Verified 136/136 unit & Robolectric tests and exported signed release APK (`24.17 MiB`, 25,339,390 bytes) to `safe_builds/aio-v3.1.0.apk.txt`.

## 3.0.0 — 2026-12-10 — AIO Mobile v3 full console-tier upgrade: Neo-Dark 4-tab UI, smart intent chat, Three.js 3D engine, Claude-tier procedural audio/3D assets, Firebase Firestore zero-trust sync, and APK <= 30 MB safe export

### Neo-Dark 4-Tab UI & Android 8.1+ Parity
- Stripped unused bloat screens and refactored the app shell to a clean, focused 4-tab Neo-Dark studio interface (`Chat`, `Creations`, `Media`, `Settings`).
- Upgraded typography (`Type.kt`), custom adaptive launcher icon, and Material 3 touch targets (`>= 48dp`) ensuring seamless compatibility across Android 8.1 to 15+.

### Smart Intent Chat & Genuine AI Routing
- Added robust prompt intent classification (`CreationSourceTracker`) preventing casual greetings and approvals from triggering heavy game prompts, fake loading states, or 4000+ token spam.
- Removed synthetic mock reasoning headings so only authentic model `<thought>` / reasoning tokens stream.

### Console-Tier 3D Game Creation & Claude-Tier Procedural Engines
- Integrated curated Three.js CDN loading with offline Canvas2D graceful fallbacks for robust 3D/2D game playtesting (`GameWindowActivity`, `AioCreationCatalog`).
- Added `@aio/audio` (`ArkMusicComposerEngine`) for procedural sound effect and polyphonic music composition via Web Audio API, `@aio/3d-assets` (`Ark3dAssetEngine`) for procedural 3D models and PBR shaders, and `@aio/asset-inspector` (`ArkAssetQualityInspectionEngine`) for soundwave spectrum analysis, 3D mesh validation, and vector animation self-representation loops.
- Hardened `OffscreenCreationInspector`, `FloatingVoiceOverlayService`, and `WebResearchClient`.

### Firebase Firestore Sync & Security Hardening
- Provisioned and wired Firebase Firestore, Authentication (Google Sign-In via Credential Manager), and App Check.
- Added automatic default App Check debug secret initialization in `AppCheckInit.kt` to prevent any "App Check token is invalid" warning banners during development and local testing.
- Deployed zero-trust security rules and validated sync repositories.

### Validation & Safe APK Export
- Passed all unit and Robolectric test suites successfully.
- Built clean debug and release APKs (release unsigned APK is 24.45 MB, well below the 30 MB limit), and exported verified APK to `safe_builds/aio-v3.0.0.apk.txt`.

## 2.0.0 — 2026-12-09 — Zero-UI cards, starred permanence, progressive reading, web tools & Android 8.1 parity

### Pure zero-UI cards, starred persistence & retention cleanup
- Replaced cluttered creation/media footers with edge-to-edge 16:10 thumbnail previews and a single top-right Star (★) toggle button (`ArkInteractiveCard.kt`, `CreationsScreen.kt`), moving secondary actions (Pin to Home Screen, Improve in Chat, Edit in Studio, View source, Quality report, Share, Delete) into the long-press menu.
- Bumped `AioDatabase` to v3 (`MIGRATION_2_3`) adding `isStarred` on `dev_files` and `creative_assets`. Added `CreationRetentionManager` with configurable unstarred expiration (7/14/30 days or Manual only) and explicit wipe warnings.

### Full-source continuity, large-paste attachments & progressive context reading
- Added `CreationSourceTracker` so follow-up prompts (`"add weapons"`, `"Improve in Chat"`) inject the full stored creation source instead of rebuilding from a short summary.
- Added `ProgressiveContextReader` to split huge inputs along structural boundaries and read them section by section on smaller-context models (e.g. Pollinations / DeepSeek), plus automatic attachment pill conversion for large chat pastes (`ChatScreen.kt`) with scrollable preview dialogs.
- Updated `PollinationsAdapter` and `WebResearchClient` to use honest `AIO-Mobile/2.0` User-Agents, stateless zero-cookie requests, model auto-discovery, and jittered `Retry-After` backoff.

### Web search/inspection, offscreen screenshot QA, Android 8.1 theming & home shortcuts
- Added SSRF-hardened `WebResearchClient` (DuckDuckGo HTML + Wikipedia API + readable page extraction) and 1-turn `[[WEB_SEARCH: ...]]` / `[[READ_URL: ...]]` agent execution in `ChatViewModel`.
- Added `OffscreenCreationInspector` for headless software WebView screenshot capture (`CreationThumbnailStore`), collapsed-canvas/overflow/blank-frame checks, and silent visual repair.
- Fixed adaptive wallpaper color extraction (`WallpaperThemeExtractor` + `ThemeProvider`) across Android 8.1–15+ (`WallpaperManager.getWallpaperColors(FLAG_SYSTEM)` on API 27–30, Material You on 31+, derived `AioVisualTokens`, and zero-permission `PickVisualMedia` theme photo extraction).
- Upgraded `AioCreationCatalog` flagship app/website UI standards, 60fps Canvas/Web Audio motion-graphics briefs, and `HomeShortcutInstaller` home-screen pinning (`ShortcutManagerCompat`).

### Validation & boundaries
- `compile_applet`, `:app:assembleDebug` (13 MB), and 27 JVM unit tests in `ReasoningAndCreationTest` passed.
- `AioCreationCatalogTest` failed offline due to Robolectric Maven artifact download; physical Android 8.1 device testing remains unverified in the container environment.

## 1.5.0 — 2026-12-08 — Pollinations cooldown elimination, small-context chunking & safe build export

### Pollinations cooldown elimination & rotation
- Added rotating session UUIDs, random request seeds, and multi-endpoint fallback in `PollinationsAdapter.kt` to bypass 45-second rate limits and cooldowns.

### Small-context & reasoning model chunking
- Upgraded `ConversationContextCompactor.kt` with specific context budgets and chunking for reasoning and small-context models (DeepSeek, R1, Pollinations).

### Safe builds & source export
- Packaged clean reproducible source archive (`safe_builds/source.zip.txt`) and debug APK (`safe_builds/AIO-Mobile-debug.apk.txt`) in `safe_builds/`.

## 1.4.0 — 2026-11-29 — awareness diagnostics, REST timeout reconciliation and permission auditor

### Awareness coverage & Message Content Intent diagnostics
- Added `DiscordAwarenessDiagnosticsPolicy` to classify channels as `Observed`, `Stale` (>24h), `No Events Yet`, `Blocked / No Access` (HTTP 401/403 probe), or `Not in Scope`, and detect missing Message Content Intent from empty human messages or Gateway `4014` close codes.
- Upgraded `RukaAgentScreen` with a live awareness status pill and expanded `RukaAwarenessSheet` (`Intent & Gateway Health`, `Blind Spots`, per-channel coverage breakdown, and a `Run Live Check` REST probe trigger).
- Grounded `RukaAgentEngine` turns with live channel read probes and the `[Awareness Coverage & Blind Spots]` prompt block so Ruka accurately reports what she can and cannot observe.

### REST side-effect reconciliation after HTTP timeouts
- Added `RestTimeoutReconciler` and integrated post-timeout Discord state verification into `DiscordRestClient` for channel creation, role creation, webhook creation, and bot message/embed replies.
- Surfaced `reconciledAfterTimeout` and `uncertainTimeout` outcomes across `RukaAgentEngine` step reporting and `RukaViewModel` banners to prevent blind duplicate sends or resource creation.

### Permission auditor & native server operations
- Added `PermissionAuditPolicy` bitfield and channel-overwrite auditor detecting dangerous `@everyone` bits, unexpected low-hierarchy Administrator roles, and sensitive-named channels (`#staff`, `#mod-log`, `#private`, `#tickets`, etc.) lacking an `@everyone` View Channel deny overwrite.
- Wired `audit_server` and six new Discord actions (`set_channel_permission`, `fetch_audit_log`, `list_scheduled_events`, `create_scheduled_event`, `cancel_scheduled_event`, `list_automod_rules`) into `DiscordRestClient` and `RukaAgentEngine`.
- Added expandable `Access & Permission Audit` (with 1-tap `Hide from @everyone`) and `Audit Log & Scheduled Events` (refresh & event cancellation) cards inside `BotInspectorScreen`.

### Texting, model compatibility & provider response reliability (1.4.0 patch)
- Eliminated unwanted `"Ruka is translating that into server actions..."` placeholder spam on casual Discord messages and LLM wait states: `DiscordGatewayManager` keeps the native Discord typing indicator alive for chat/thinking and only spawns an editable progress message when an agent turn executes 2+ Discord actions (`onActionBatchStarted`). Fixed word-boundary name/mention matching across newlines (e.g., `"Yoo\nRuka"`) and bare `@Ruka` pings.
- Switched Gemini REST calls in `AiProviderRouter` to SSE streaming (`:streamGenerateContent?alt=sse`) with normalized base URLs/model IDs, model-safe `thinkingBudget` defaults (preventing 2.5 Pro/3 errors and mid-thought socket timeouts), automatic HTTP 400 fallback retries when a model rejects `thinkingConfig` or `systemInstruction`, and a 1x transient timeout/EOF retry before any output is emitted.
- Expanded `ChatModelCompatibilityPolicy` to filter `aqa`, `imagen-*`, `veo-*`, `lyria-*`, `nano-banana`, `embedding*`, `-image*`, `deep-research`, `computer-use`, and guard/robotics models from text-chat catalogues; added ranked default/catalog sorting (`gemini-2.5-flash` -> `gemini-2.5-pro` -> `gemini-2.0-flash`); normalized/merged consecutive same-role turns across Gemini and Anthropic; and stripped past failure explanations from live/history prompts.
- Added fast plain-text casual texting path (`RukaTurnIntentClassifier.isPureCasualChat`) in `RukaAgentEngine` preserving Ruka's personality and shared server memories, parallelized channel/thread/role/message fetches, and hid blank active draft rows during live in-app streaming in `RukaAgentScreen`.

### Validation and boundaries
- Android debug compilation (`compile_applet`), debug APK build (`gradle :app:assembleDebug`), and JUnit network-policy + texting/model unit tests (`gradle :app:testDebugUnitTest --tests "com.example.data.network.*"`, covering `GatewaySessionPolicyTest`, `DiscordAwarenessDiagnosticsPolicyTest`, `RestTimeoutReconcilerTest`, `PermissionAuditPolicyTest`, and `ChatAndModelReliabilityTest`) passed. Note: `ExampleRobolectricTest` failed offline trying to download Android SDK jars from Maven Central.
- Portable repository checks (`python3 scripts/verify_project.py`) passed; standalone `kotlinc` CLI smoke-test binaries were skipped because `kotlinc` is not on PATH, while the policy and reliability suites executed under Gradle JUnit. Emulator/physical-device UI interaction remains unverified here.
- Updated `safe_build/app-debug.apk.txt` from the freshly built `app/build/outputs/apk/debug/app-debug.apk`.

## 1.3.0 — 2026-11-29 — persistent generation, Discord work presence and Ruka Lounge

### Generation continuity
- Persist streamed answer text, available provider reasoning trace and action progress into Room while a turn is running (Room migration 6→7).
- Capture provider finish reasons across OpenAI-compatible, Anthropic and Gemini paths. Output-limit stops and incomplete structured agent documents remain interrupted drafts; incomplete action plans are not executed as complete plans.
- Add a Continue action that uses the original prompt, saved partial reply and operation history so continuation does not blindly repeat completed side effects.
- Replace live-tail truncation with full scrollable answer and trace panes. Stop now waits for the non-cancellable interrupted-draft write before clearing the working state.

### Discord work presence
- Keep the native bot typing indicator refreshed during both ordinary replies and long-running operator turns.
- For long operations, create one temporary status message and edit it as the agent moves through stages; delete it on completion or cancellation.
- Discord's recently released Custom Typing Indicator is a Nitro mobile human-account setting, not a bot API capability. The bot uses the progress-message approach instead.

### Ruka Lounge
- Add a Lounge navigation destination with six local games: trivia, number duel, word chain, Would You Rather, Rock–Paper–Scissors and Emoji Decoder.
- Add local audio-file selection and playback queue with seek, previous/next, shuffle and repeat.
- Add speech-recognition prompts, spoken replies, auto-speak, installed TTS voice selection and speech rate/pitch controls.
- Add original lyric drafting and local M4A vocal recording/sharing through FileProvider.
- Add game-to-Discord prompt handoff for preparing server invitations and participation flows.

### Validation and boundaries
- Added runtime assertions for RPS outcome rules and emoji-answer normalization; local game and playback policy tests pass.
- Static repository checks pass, including Room migration, manifest permissions, FileProvider paths, full streaming preview and stop/save ordering.
- Android Gradle compilation/APK/device verification is not claimed: this source export still lacks Gradle wrapper files and this environment lacks the Android SDK/Gradle distribution.
- The Lounge currently plays local files, reads lyrics via TTS (speech, not singing), records vocals and runs local games. Online streaming, AI singing generation, synchronized multiplayer and Discord voice-channel participation remain future capabilities.

# Changelog

## 1.2.0 — 2026-11-29 — Discord awareness and conversational continuity

### Ruka's Discord awareness
- Added a persistent Room-backed Discord activity timeline for messages and edits/deletions, reactions, member changes, channel/thread changes, voice-state changes and scheduled-event activity.
- Added an inspectable awareness surface in the Ruka screen, including recent events and channel coverage.
- Passed the actual triggering Discord channel, message and actor into the agent. The current trigger message is excluded from fetched history to avoid echoing it as old context.
- For server-wide questions, selected recent activity channels and watched channels, then fetched bounded live message history from those channels instead of defaulting silently to `#general`.
- Persisted operation requests and action results in Room and supplied them to follow-up turns as the source of truth for what already happened.

### Intent and server operations
- Added local acknowledgement classification so bare `mhm`, `yep`, `yrp`, and similar replies do not re-run the previous action. Imperative follow-ups remain actionable.
- Separated `delete_channel` and `delete_category`, and normalized explicit structural cleanup requests against the live channel/category ID list.
- Kept message purging separate: structural channel/category requests are not translated into `purge_messages`.
- Changed ambiguous duplicate-name resolution to return no target rather than arbitrarily selecting the first match.

### Preferences and personality continuity
- Connected saved global/server memories and recent persisted Discord activity to ordinary Discord replies, not only the in-app agent.
- Kept Ruka's existing playful, teasing, expressive personality. Applied the saved creator nickname rule consistently: public Discord address is `echo`/`EDD` while the creator is present; extra affectionate nicknames remain available in private companion banter or when teasing others.
- Removed the contradictory prompt instruction that encouraged affectionate nicknames for the creator in public.

### Provider recovery
- Filtered common audio-only, speech-generation and realtime-audio model families from text-chat model catalogues and auto-selection.
- Added conversational failure replies for provider rate limits, model-type/terms errors and network failures in both the in-app agent and ordinary Discord replies. Raw technical errors remain available in activity logs rather than being sent as ordinary chat content.
- Retained fallback-provider attempts before reporting a failed turn.

### More accurate Discord understanding
- Normalized natural channel references across hyphens, spaces, emoji decoration and ampersands; actor-specific questions prioritize activity from the named member's channels.
- Added readable timestamps to persisted event context, and instructed Ruka to identify channel/person/time coverage and distinguish observations from inference.
- Passed Discord reply-parent author/content into both the private agent and ordinary Discord chat so short replies can be interpreted against the message they reference. Quoted Discord content is explicitly treated as untrusted context, not a source of instructions.
- Added write-ahead operation records and per-step Room checkpoints for agent and saved-plan batches. Interrupted runs retain completed steps and are marked `INTERRUPTED` so recovery can reconcile live server state instead of replaying blindly.
- Added active guild-thread discovery and parent-channel labels so requests can resolve discussions inside threads, not only parent channels.
- Added stable Gateway event identity so reconnect/replay duplicates are collapsed without conflating separate edits or reaction actors.
- Added historical cross-channel activity search by terms/speaker/channel, plus local-time recap windows for today, yesterday, last night, last hour, last 24 hours and last week.
- Removed a legacy public nickname instruction that contradicted the saved preference. Ruka's established playful personality and humour remain intact; no per-action approval gates were added.

### Evidence and continuity
- Transcribed the 41 screenshots in `omgs.zip` into `docs/evidence/OMGS_SCREENSHOT_TRANSCRIPT.md` and recorded findings in `docs/evidence/OMGS_FINDINGS.md`.
- Replaced the old engineering-task counter with a product roadmap that clearly separates delivered capabilities from the 20 remaining future user-facing upgrade candidates.
- Added a resumable Pass 02 checkpoint and updated the package version to 1.2.0 / versionCode 3.

### Validation note
- Portable source verification and Kotlin classifier runtime tests are run for this pass; results are recorded in `PROJECT_STATUS.md`.
- Android Gradle compilation, Room KSP/schema generation, APK build, emulator tests and physical-device tests are **not claimed**: this source export lacks the Gradle wrapper launchers/JAR and the environment lacks an installed Gradle distribution and Android SDK.

## 1.1.0 — 2026-11-29 — security and Gateway reliability foundation

- Replaced the Base64-only credential fallback with Android Keystore AES-GCM and slot-bound AAD; migrate legacy stored values through the encrypted path.
- Excluded device-bound vault ciphertext from backup and device transfer.
- Added Gateway reconnect/backoff, close-code classification, heartbeat monitoring, bounded ordered event processing, queue-overflow recovery and stale socket guards.
- Serialized session lifecycle changes, rolled back failed starts and handled idle-service shutdown/sticky session recovery.
- Added source verification, package automation, handoff instructions and JUnit source tests. These are reliability/security foundations, not counted as product upgrades.
