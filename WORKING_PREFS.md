# Working preferences for Ruka development

These preferences are recorded so future assistants can act without repeatedly asking for direction.

## How to work

- Start by recovering the existing project and prior decisions. Inspect before changing.
- Make progress in the repository, not through long explanations about what could be done.
- Use independent judgment to discover weak areas and improvements. Do not require the user to design every step or approve routine implementation choices.
- Keep the whole app moving across subsystems. Do not become fixated on one provider, one screen or one approach when other viable paths exist.
- Aim for roughly 20 or more meaningful upgrade/addition passes across the product. Each pass must have a concrete reason and visible result; do not inflate the count with cosmetic renames.
- Highlight what changed, what improved, why it matters and what remains.
- When the reasoning context is getting short, save a precise handoff before it cuts off. Resume from the handoff instead of asking the user to reconstruct the work.
- Preserve the original files and working behavior. Find another viable route when one tool or build path is blocked.
- Package the full project after every substantive edit/pass and keep a versioned checkpoint. The user's standing preference is to upload each checkpoint to Dropbox without asking routine follow-up questions; report honestly when the connected upload action requires a destination or cannot complete.

## Quality expectations

- Finished, coherent, production-minded work; no toy implementations, placeholders or TODO-only features.
- Clean, professional UI with deliberate typography, spacing, hierarchy, responsive behavior and real interaction states.
- Practical security and reliability are more important than adding superficial settings.
- Give exact file paths and explain concrete errors when needed. Prefer complete working files over isolated patch fragments when that is clearer.
- Do not mark a feature, build, test or upload as complete until it has actually been verified.

## Current project constraints

- Ruka is a Kotlin/Jetpack Compose Android project using Room, DataStore, OkHttp and coroutines.
- Minimum Android SDK is currently 24; target SDK is 36.
- The current export lacks `gradlew`, `gradlew.bat` and `gradle-wrapper.jar`; the available work environment also has no Android SDK. Do not claim a Gradle build was verified until those prerequisites exist.
- Existing `safe_build` APK is a pre-hardening reference build, not an APK compiled from the current modified sources.

## New product decisions — Pass 03

- Treat long-response continuity as a first-class feature: stream visibly, persist partial answer/trace/steps, detect provider cutoffs, and allow continuation from the saved draft. Never claim missing tokens were recovered.
- Discord typing must continue during ordinary replies and autonomous operator work. A temporary editable progress message is acceptable for long operations; remove it when finished. Do not add per-action approvals.
- Ruka Lounge exploration is welcome: games, music, speech, spoken responses, karaoke and singing. Be precise about scope: local file playback is not online streaming; TTS speech is not sung audio; a local game is not synchronized multiplayer; Discord voice participation requires current DAVE support.
- Preserve Ruka's persona and humour while making her more aware and capable. No flattening into a neutral corporate bot.
