# Ruka project status — 2026-11-29 (Pass 04)

## Product direction

Ruka is a personality-rich Android Discord companion and server operator. Preserve her playful, teasing, expressive, affectionate, funny character; the butter-knife banter is a positive reference. Do not sanitize her personality, and do not add per-action approval gates. Keep existing Auto-Run behavior.

Main product concerns are accurate Discord awareness, stable interaction continuity, timeout-safe server operations, and a broader companion experience through games, music, voice, and server governance.

## Source baseline

- Stack: Kotlin, Jetpack Compose/Material 3, Room schema 7, Preferences DataStore, OkHttp REST/Gateway, coroutines/StateFlow.
- Android: min SDK 24, target SDK 36; AGP 9.1.1, Kotlin 2.4.21, configured Gradle 9.3.1.
- App version: **1.4.0**, versionCode **5**.
- `applicationId`: `com.aistudio.rukacompanion.kxvrzq` (`namespace = "com.example"`).

## Pass 02 & Pass 03 — 29 delivered product capabilities

See `UPGRADE_ROADMAP.md` for the full itemized tables covering persistent Discord awareness, source-grounded context, thread/reply understanding, history lookup, time-window recaps, operation checkpoints, persistent resumable generation, Discord work presence, and Ruka Lounge (6 games, local audio queue, voice prompts/TTS, lyric drafting, and vocal take recording).

## Pass 04 — 4 additional delivered product capabilities (33 total)

30. **Awareness coverage & Message Content Intent diagnostics**: `DiscordAwarenessDiagnosticsPolicy`, live channel probes (`Run Live Check`), upgraded `RukaAwarenessSheet` (`Intent & Gateway Health`, `Blind Spots`, per-channel coverage statuses), and `[Awareness Coverage & Blind Spots]` injection into `RukaAgentEngine`.
31. **REST side-effect reconciliation after timeouts**: `RestTimeoutReconciler` matches committed channels, roles, webhooks, and bot messages/embeds after HTTP timeouts in `DiscordRestClient` and surfaces `reconciledAfterTimeout` / `uncertainTimeout` across `RukaAgentEngine` and `RukaViewModel`.
32. **Permission-overwrite & role risk auditor**: `PermissionAuditPolicy` checks `@everyone`, high-privilege roles, and exposed private/staff channels; wired into `audit_server` and `BotInspectorScreen` (`Access & Permission Audit` card with 1-tap `Hide from @everyone`).
33. **Audit logs, scheduled events & AutoMod operations**: `fetchAuditLog`, `fetchScheduledEvents`, `createScheduledEvent`, `cancelScheduledEvent`, `fetchAutoModRules`, and `setChannelViewPermission` wired into `DiscordRestClient`, `RukaAgentEngine`, `RukaViewModel`, and `BotInspectorScreen` (`Audit Log & Scheduled Events` card).

## Precisely what is not implemented yet

- Lounge music plays local files selected by the user; there is no online streaming-provider integration yet.
- Android TTS reads text aloud; it does not generate singing or a song instrumental.
- Vocal take recording exists; mixing, pitch correction, effects and AI song/vocal generation are future work.
- Current games are local single-player modes, not shared multiplayer Discord Activities.
- The app does not join Discord voice channels (DAVE E2EE client work required for non-Stage calls).
- Live Android emulator/device UI verification and live Discord bot token runtime tests were not run in this container.

## Validation performed

- `compile_applet` (Android debug Kotlin/Compose compilation) and `gradle :app:assembleDebug` (fresh APK copied to `safe_build/app-debug.apk.txt`): **PASSED**.
- `gradle :app:testDebugUnitTest --tests "com.example.data.network.*"` (`GatewaySessionPolicyTest`, `DiscordAwarenessDiagnosticsPolicyTest`, `RestTimeoutReconcilerTest`, `PermissionAuditPolicyTest`, `ChatAndModelReliabilityTest`): **PASSED**.
- `gradle :app:testDebugUnitTest`: offline `ExampleRobolectricTest` fails attempting to fetch Robolectric SDK artifacts from Maven Central; all local JVM unit tests under `com.example.data.network.*` pass.
- `python3 -m py_compile scripts/verify_project.py && python3 scripts/verify_project.py --archive builds/Ruka_Discord_Android_1.4.0_Diagnostics_Reconciliation_Audit_Pass_04.zip`: **all static, XML, TOML, JSON, archive, and Pass 01–04 source checks passed** (`kotlinc` standalone CLI smoke tests skipped because `kotlinc` is not installed on PATH; covered by Gradle unit tests above).

## Immediate next development direction (Pass 05 queue)

1. Expand community operations: welcome/onboarding journeys, self-serve role menus, reusable announcement templates, and scheduled event reminders.
2. Expand moderation & structure tooling: server blueprint snapshot/diff, moderation casebook / raid pattern detection, and visual automation recipes.
3. Forum post & richer multi-level reply-chain awareness + jump-to-source message links.
4. Explore standalone Discord Embedded Activity prototype (`@discord/embedded-app-sdk`), online music provider OAuth comparison, and DAVE voice client architecture.

Read `AGENTS.md`, `WORKING_PREFS.md`, `UPGRADE_ROADMAP.md` and `CONTINUATION.md` before each continuation.
