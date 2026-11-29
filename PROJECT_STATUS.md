# Ruka project status — 2026-11-29

## Product direction

Ruka is a personality-rich Android Discord companion and server operator. Preserve her playful, teasing, expressive, affectionate, funny character; the butter-knife banter is a positive reference. Do not sanitize her personality, and do not add per-action approval gates. Keep existing Auto-Run behavior.

Main product concerns are accurate Discord awareness, stable interaction continuity and a broader companion experience through games, music, voice and creativity.

## Source baseline

- Project: `ruka-discord-main` (this directory).
- Original supplied source archive: `ruka-discord-main(1).zip`.
- Screenshot source: `omgs.zip` (41 images), transcribed at `docs/evidence/OMGS_SCREENSHOT_TRANSCRIPT.md` and analysed in `docs/evidence/OMGS_FINDINGS.md`.
- Stack: Kotlin, Jetpack Compose/Material 3, Room schema 7, Preferences DataStore, OkHttp REST/Gateway, coroutines/StateFlow.
- Android: min SDK 24, target SDK 36; AGP 9.1.1, Kotlin 2.4.21, configured Gradle 9.3.1.
- App version: **1.3.0**, versionCode **4**.
- APK build: not verified. Export lacks `gradlew`, `gradlew.bat`, `gradle-wrapper.jar`; no Gradle distribution/Android SDK available in this environment.

## Pass 02 — 20 delivered product capabilities

See `UPGRADE_ROADMAP.md` for the item-by-item table. They cover persistent Discord awareness, source-grounded context, thread/reply understanding, history lookup, time-window recaps, operation checkpoints, intent correctness, shared preferences, persona continuity and provider recovery.

## Pass 03 — 9 additional delivered product capabilities

21. Persistent, resumable generation: streamed answer, available provider trace and action progress persist in Room; cutoff/incomplete plans become interrupted drafts and can be continued.
22. Full live answer/trace viewer: complete accumulated content remains scrollable in live and saved message views.
23. Discord work presence: typing refresh for normal and autonomous paths plus one temporary editable status message during long tasks.
24. Six local mini-games: trivia, number duel, word chain, Would You Rather, Rock–Paper–Scissors and Emoji Decoder.
25. Local audio-file player/queue with seek, shuffle and repeat.
26. Speech-recognition voice prompts to Ruka.
27. Spoken replies, auto-speak, installed TTS voice selection and speech rate/pitch controls.
28. Original lyric drafts from Ruka.
29. Local M4A vocal recording and sharing through FileProvider.

Stop/save ordering, incomplete-plan execution refusal, provider output-limit mapping and generation-token race handling are supporting reliability improvements and are **not** counted as separate product upgrades. The Pass 01 security/Gateway foundations are also excluded. Total delivered user-facing product capabilities across Pass 02 and Pass 03: **29**.

## Precisely what is not implemented yet

- Lounge music plays local files selected by the user; there is no online streaming-provider integration yet.
- Android TTS reads text aloud; it does not generate singing or a song instrumental.
- Vocal take recording exists; mixing, pitch correction, effects and AI song/vocal generation are future work.
- Current games are local single-player modes, not shared multiplayer Discord Activities.
- The app does not join Discord voice channels. Modern non-Stage Discord voice calls require DAVE E2EE support, which is a substantial protocol integration; see the official DAVE links in `UPGRADE_ROADMAP.md`.
- Discord's Custom Typing Indicator launched for Nitro human accounts on mobile on 2026-11-25; it uses emoji, an animation and preset verbs. It is not a bot API setting. Ruka uses native typing refresh plus a temporary editable progress message.

## Validation performed

- `python3 scripts/verify_project.py --skip-kotlin`: **all portable static/source/XML/metadata checks passed** after Pass 03 changes.
- `kotlinc` runtime assertions run individually for `LoungeGamePolicy`, `LoungePlaybackPolicy` and `AgentGenerationPolicy`/`AgentStreamingPreview` passed.
- Additional Gateway, channel/activity resolver, event-key, intent and model-selection Kotlin harnesses exist in `scripts/kotlin/`. A full sequential compiler run exceeded the available command window; it is not reported as a complete pass.
- `python3 -m py_compile scripts/verify_project.py` passed.
- This is not an Android Gradle build, APK build, emulator test or physical-device validation.

## Dropbox status

A Dropbox root listing was accessible, but the available Dropbox binary upload action requires a ChatGPT-injected file attachment parameter and does not accept a local filesystem path. The previous upload attempts failed at argument validation before uploading bytes. I checked the available Dropbox tools for an alternate raw-path upload/transfer action; none is exposed in this session. Do not report the local ZIP as being in Dropbox. The generated source ZIP will be linked in the conversation instead.

## Immediate next development direction

1. Add awareness coverage diagnostics and explain unreadable channels/threads, stale context and missing privileged intents where detectable.
2. Reconcile REST side effects after timeouts to avoid duplicate message sends or resource creation.
3. Explore server operations and community workflows: permission-overwrite auditor, event planner, role menus, welcome journeys, moderation casebook and automation recipes.
4. Build a standalone Discord Embedded Activity prototype for real multiplayer games, with instance-scoped state, reconnect handling and invite lifecycle.
5. Compare online music provider integrations and AI singing/song-generation providers before choosing one. Include costs, OAuth, content rights, quality and export formats.
6. Research DAVE voice client architecture before voice-channel work; no legacy unauthenticated/Opus-only voice shortcut.

See `UPGRADE_ROADMAP.md` for delivered capabilities and the separate future discovery queues. Read `WORKING_PREFS.md`, `AGENTS.md` and this file before each continuation. Do not re-review all 41 screenshot images; use the transcript/findings.
