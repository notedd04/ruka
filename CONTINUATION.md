# Ruka full-app continuation checkpoint — Pass 03

## User's standing direction

Continue improving the entire app independently. Explore adjacent useful capabilities instead of asking for routine feature choices. Each pass should inspect a subsystem, choose a coherent direction, implement working changes, validate and highlight user-visible results. Don't stop at one screen, one provider or one implementation strategy. Aim for 20+ meaningful capability improvements over time, but count only substantial user-visible features—not refactors, prompt-only changes or cosmetic relabeling.

Preserve Ruka's existing playful, teasing, expressive, affectionate and funny personality. The knife joke was genuinely funny and is a positive reference. Do not sanitize the character. No per-action approval gates; ordinary instructions should flow naturally under existing Auto-Run preferences. In public server conversation use `echo`/`EDD`; private affectionate nicknames remain private.

## Working paths and source evidence

- Project root: `/mnt/data/ruka_work/ruka-discord-main`.
- Source archive base: `/mnt/data/ruka-discord-main(1).zip`.
- Screenshot archive `omgs.zip`: 41 images; transcript `docs/evidence/OMGS_SCREENSHOT_TRANSCRIPT.md`, findings `docs/evidence/OMGS_FINDINGS.md`.
- App version: 1.3.0 / versionCode 4; Room schema 7.
- Android stack: Kotlin + Jetpack Compose, Room, DataStore, OkHttp, coroutines.
- No Gradle wrapper launchers/JAR, Gradle distribution or Android SDK are available in this execution environment. Never claim an APK or Android build is verified.

## Delivered checkpoints

- Pass 01: security and Gateway reliability foundation. Not counted as user-facing product upgrades.
- Pass 02: 20 meaningful user-facing capabilities for Discord awareness, correct intent/operations, persistent context, history and persona/provider continuity.
- Pass 03: 9 additional capabilities for persistent generation/trace recovery, Discord work presence and Ruka Lounge. The exact list and evidence are in `UPGRADE_ROADMAP.md` and `PROJECT_STATUS.md`. Supporting save/cutoff race fixes are not counted separately.
- Total product capabilities: 29, excluding engineering hardening.

## Pass 03 implementation details

### Persistent agent generation

- Room `RukaChatMessageEntity` includes `generationStatus` and `generationPrompt`; DB v7 migrates 6→7.
- `AgentStreamingPreview.kt` extracts a progressively visible reply from the streaming agent document.
- `AiProviderRouter.kt` captures finish reasons for OpenAI-compatible, Anthropic and Gemini calls. Output-limit stops return partial result and failure status; don't treat partial structured output as completed actions.
- `RukaAgentEngine.kt` rejects incomplete structured plans before execution.
- `RukaViewModel.kt` persists incremental text/trace/steps, drains pending writes before terminal commit, stores interrupted drafts and offers `continueInterruptedRukaMessage`.
- `RukaAgentScreen.kt` exposes Continue and now shows the full accumulated live text in scrollable panes rather than only the last 900–1,800 chars.
- Stop cancels the run and waits for its non-cancellable draft write to finish before the composer is released.

### Discord presence

- `DiscordGatewayManager.kt` refreshes native typing during ordinary replies and autonomous agent operations.
- Long tasks get one temporary editable work-status message; the message is updated between stages and removed when task completes/cancels.
- Discord Custom Typing Indicator (released 2026-11-25) is a Nitro mobile account preference with emoji/animation/preset words, not a bot API control. The bot-compatible status message is the practical implementation.

### Lounge

- Navigation tab `RukaTab.LOUNGE` and screen `RukaLoungeScreen.kt`.
- Six local games: Trivia, Number Duel, Word Chain, Would You Rather, RPS Duel, Emoji Decode.
- `LoungeGamePolicy.kt` rules tested by `scripts/kotlin/LoungeGamePolicySmokeTest.kt`.
- Local audio files imported with OpenMultipleDocuments; MediaPlayer queue with play/pause/seek/previous/next/shuffle/repeat; `LoungePlaybackPolicy.kt` has its own smoke test.
- Android `SpeechRecognizer` sends spoken prompts to Ruka and displays partial transcripts.
- Android `TextToSpeech` reads replies and lyrics; select installed system voices, adjust speed/pitch and auto-speak new replies.
- Original lyrics prompt and M4A vocal recording/sharing via FileProvider. `file_provider_paths.xml` exposes `files/vocal_takes/`; microphone is optional hardware in manifest.
- Important boundary: this is local file music and TTS speech, not online music streaming or AI singing. Vocal recording is not AI-generated music. Multiplayer Discord games are future Activity work. Ruka does not yet join Discord voice channels.

## Current verification

- `python3 scripts/verify_project.py --skip-kotlin` passes all static repository checks, XML, app navigation, Lounge feature presence, microphone optional feature and FileProvider path, Room migration 6→7, awareness/persona/typing checks and generation continuity. The verifier now has `--skip-kotlin` for environments where sequential compiler runs exceed the time window.
- `LoungeGamePolicy` runtime smoke test passes.
- Other pure Kotlin harnesses are in `scripts/kotlin/`; run `python3 scripts/verify_project.py` to run them sequentially when possible.
- `python3 -m py_compile scripts/verify_project.py` passes.
- Android Gradle / APK build / device tests are not available in this environment.

## Dropbox delivery truth

User asked for a different Dropbox upload route. Dropbox root listing works, but the only exposed binary `upload_file` action requires a ChatGPT-injected `source_file` attachment and rejects a local runtime path. I inspected available Dropbox tools; no alternate raw-path file upload/import action is exposed. Do not construct a fake `source_file`, encode a 20MB archive into Paper, or claim cloud upload. Link the verified local archive and explain the connector limitation if asked. If a future supported source-file attachment flow becomes available, upload to `/Ruka_Discord_Android_1.3.0_Persistent_Voice_Lounge_Pass_03.zip` and verify `status=completed`.

## Next pass — continue without asking the user to choose

1. Improve Discord awareness coverage UI (permission/intent gaps and last-observed time per channel).
2. Implement REST side-effect reconciliation for uncertain sends/creates after network timeouts.
3. Expand the whole app: permissions auditor, welcome/onboarding flow, self-serve roles, community event/night planner, moderation casebook, templates and automation recipes.
4. Explore a real Discord Activity architecture for multiplayer games. Use `@discord/embedded-app-sdk`, instance-scoped shared state and reconnect/guest lifecycle; do not pretend local minigames are multiplayer.
5. Compare supported online music playback API routes, OAuth and content rights.
6. Research legitimate AI song/vocal-generation providers and test whether a prompt/lyrics workflow can create downloadable original sung audio and instrumentals.
7. Research DAVE voice support before implementing Discord voice join/play/record. Discord requires DAVE E2EE for non-Stage calls since March 2026; a legacy voice bot is not compatible.

Read `AGENTS.md`, `WORKING_PREFS.md`, `PROJECT_STATUS.md` and `UPGRADE_ROADMAP.md` before changes. Do not re-open/re-transcribe the 41 screenshots unless a specific unreadable entry must be checked. Package a complete checkpoint at the end of each substantive pass.
