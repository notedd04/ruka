# Ruka — Discord Bot Command Centre

Ruka is an Android-native Discord companion and server operator. It combines a multi-bot fleet, persistent Gateway awareness (including active threads, historical search and time-window recaps), context-grounded AI operations, moderation, a multi-provider credential vault, webhook/embed publishing, server snapshots, scheduled posts and activity logs. Its established playful character is preserved while Discord context, saved preferences and completed actions are shared across the private companion and Discord reply paths.

## Project stack

- Kotlin + Jetpack Compose / Material 3
- Preferences DataStore for encrypted credentials
- Room schema version 7 for persistent chat generation drafts and Discord context history
- Android Keystore AES-GCM vault encryption
- OkHttp REST and Discord Gateway WebSocket clients
- Kotlin coroutines and StateFlow
- Gradle Kotlin DSL, AGP 9.1.1, Kotlin 2.4.21

## Import and run

1. Open this directory in a compatible Android Studio installation.
2. Install Android SDK platform 36.1 and the matching Android build tools.
3. Use JDK 21 (or the JDK version supported by the configured Gradle/AGP pair).
4. Allow Android Studio to sync the configured Gradle 9.3.1 distribution.
5. Run the `app` configuration on an Android 7.0+ device or emulator.

The uploaded source export did not include `gradlew`, `gradlew.bat` or `gradle-wrapper.jar`. This environment also had no Android SDK or Gradle installation, so a fresh build could not be verified here. Use Android Studio's Gradle sync or install the configured Gradle distribution before running `:app:testDebugUnitTest` and `:app:assembleDebug`.

## Ruka Lounge

The Lounge includes six local games (trivia, number duel, word chain, Would You Rather, Rock–Paper–Scissors and emoji decoder), a local audio-file queue with shuffle/repeat, speech-to-text prompts, Android text-to-speech with installed voice/rate/pitch selection, original lyric drafting and local M4A vocal recording/sharing. It is not yet an online music subscription player, an AI singing generator or a Discord voice-channel client. See `UPGRADE_ROADMAP.md` for the researched next steps.

## Credentials and security

- Discord bot tokens and AI provider keys are stored in Preferences DataStore encrypted with Android Keystore AES-GCM. New `GCM2:` entries authenticate the preference slot as additional authenticated data.
- If Keystore encryption fails, credential saving fails rather than storing Base64-obfuscated plaintext.
- Previous `GCM:` ciphertext and `PLAIN:` Base64 fallback entries are migrated to slot-bound AES-GCM on first successful read. If migration cannot use Keystore, the credential is not returned to API callers and should be re-entered after device security services are available.
- The vault file is excluded from cloud backup and device-to-device transfer because the corresponding Keystore key is device-bound.
- Never commit `.env`, API keys, bot tokens, `debug.keystore` or upload-signing keystores.

## Discord Gateway runtime

The Gateway connection is managed by a foreground service declared with the `dataSync` type. Android 15+ limits background `dataSync` foreground-service runtime to six hours in a 24-hour period. Ruka now performs bounded cleanup when Android invokes the timeout callback, but this service type does not provide indefinite background runtime. Do not change it to another foreground-service type unless that type's documented use case genuinely applies.

The service uses sticky restart recovery and attempts to restore bots whose persisted local state says they were active. Start/stop and fatal-close retirement are serialized so stale callbacks cannot corrupt a replacement session's state. The Gateway retries transient disconnections with capped exponential backoff and jitter, handles resumable invalid sessions, checks heartbeat acknowledgements and stops retrying on fatal authentication/shard/API-version/intent close codes. Incoming dispatches are serialized in a bounded queue; heartbeat control frames bypass slow AI/moderation event work. Queue overflow triggers a reconnect so Discord can replay from the last processed sequence. A 4008 rate-limit close waits one 60-second Gateway send window before retrying. The foreground service remains eligible to shut down when the final active bot disappears, including after an individual bot is stopped while others remain online.

Android 15+ `dataSync` timeouts are documented by [Android Developers](https://developer.android.com/develop/background-work/services/fgs/timeout); Ruka implements the required timeout callback and bounded service shutdown but cannot promise indefinite background Gateway runtime under this service type.

Discord protocol decisions are based on the [official Gateway opcodes and close-code reference](https://github.com/discord/discord-api-docs/blob/main/developers/topics/opcodes-and-status-codes.mdx) and [Gateway event/rate-limit documentation](https://github.com/discord/discord-api-docs/blob/main/developers/events/gateway.mdx).

## Build validation

Run the portable repository verifier and package a full versioned source checkpoint:

```bash
python scripts/verify_project.py
python scripts/package_project.py
```

The verifier compiles and runs pure Kotlin smoke checks for Gateway policy, turn intent, Discord channel/history/time-window resolution, event replay identity and text-chat model compatibility when `kotlinc` and Java are available. It does not replace Android Gradle compilation or device tests.

With Gradle and Android SDK installed, run:

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

## Continuation instructions

Read these files before continuing work:

- `AGENTS.md` — mandatory project workflow and validation rules.
- `WORKING_PREFS.md` — how the user expects project work to be carried out.
- `CONTINUATION.md` — the full-app 20+ upgrade directive and exact next action.
- `PROJECT_STATUS.md` — current state, blockers and next work.
- `UPGRADE_ROADMAP.md` — delivered product capabilities and the future discovery queue (separate from engineering hardening).
- `CHANGELOG.md` — completed changes.

Do not restart the project or repeat already completed changes. Work through the roadmap in focused validated passes and checkpoint after every substantive edit.

## Generation continuity and Discord work presence

The in-app agent writes streamed response drafts, available provider trace and completed steps into Room while it works. Provider output-limit stops and incomplete structured plans are retained as interrupted drafts; use Continue to generate a continuation rather than treating a partial plan as complete. The live panes display the full accumulated text in scrollable containers. In Discord, Ruka refreshes the native typing indicator and may show one temporary editable progress message for longer tasks, then removes it when finished.

## Existing APK artifact

`safe_build/PREVIOUS_BUILD_REFERENCE_NOT_UPDATED.apk` is an APK carried forward from the original ZIP. It predates the 1.2.0 awareness and 1.1.0 security/Gateway passes and is retained for reference only; it is not a build of the modified source.
