# Ruka full-app continuation checkpoint — Pass 04

## User's standing direction

Continue improving the entire app independently across all subsystems without asking for routine decisions. Preserve Ruka's established playful, teasing, expressive, affectionate personality (butter-knife banter is a positive reference). No per-action approval gates; existing Auto-Run preferences remain intact. In public Discord channels address the creator as `echo`/`EDD`.

## Working baseline

- App version: **1.4.0** / versionCode **5** (`app/build.gradle.kts`, `metadata.json`); Room schema **7**; `applicationId = "com.aistudio.rukacompanion.kxvrzq"`, `namespace = "com.example"`.
- Total delivered product capabilities across Passes 02–04: **33** (`UPGRADE_ROADMAP.md`), excluding Pass 01 reliability/security hardening.

## Pass 04 completed work & changed files

1. **Awareness coverage & Message Content Intent diagnostics**:
   - `DiscordAwarenessDiagnosticsPolicy.kt`: classifies channels (`OBSERVED`, `STALE`, `QUIET`, `UNREADABLE`, `OUT_OF_SCOPE`), inspects HTTP read probes + `4014` close codes + empty human messages (`LIKELY_DISABLED`, `GATEWAY_OFFLINE`, `VERIFIED_CONTENT`, `UNKNOWN`), formats `[Awareness Coverage & Blind Spots]` for prompts.
   - `RukaAgentEngine.kt` & `RukaViewModel.kt`: collect `ChannelReadProbe` during live fetches and `runAwarenessCoverageCheck()`, using exact Gateway metadata keys `"attachments"` and `"embeds"`.
   - `RukaAgentScreen.kt` & `MainActivity.kt`: added awareness health pill and upgraded `RukaAwarenessSheet` (`Intent & Gateway Health`, `Run Live Check` button `awareness_run_live_check_button`, `Blind Spots`, per-channel statuses + event feed).
2. **REST side-effect reconciliation after HTTP timeouts**:
   - `RestTimeoutReconciler.kt`: detects timeout exceptions and matches committed recent bot messages (including embed titles & clock skew), channels, roles, and webhooks.
   - `DiscordRestClient.kt`, `RukaAgentEngine.kt`, `RukaViewModel.kt`: reconcile timed-out writes (`createChannel`, `createRole`, `sendBotChannelMessage`, `sendBotTextReply`, `createChannelWebhook`) and surface `reconciledAfterTimeout` / `uncertainTimeout`.
3. **Permission-overwrite & role risk auditor + native server operations**:
   - `DiscordModels.kt` & `DiscordRestClient.kt`: added overwrite/role-bitfield/embed-title parsing plus `setChannelViewPermission`, `setChannelPermissionOverwrite`, `fetchAuditLog`, `fetchScheduledEvents`, `createScheduledEvent`, `cancelScheduledEvent`, `fetchAutoModRules`.
   - `PermissionAuditPolicy.kt`: audits `@everyone`, unexpected Administrator/management grants, and sensitive-named channels exposed without `@everyone` `VIEW_CHANNEL` deny.
   - `RukaAgentEngine.kt`, `RukaViewModel.kt`, `BotInspectorScreen.kt`, `MainActivity.kt`: upgraded `audit_server`, added agent actions (`set_channel_permission`, `fetch_audit_log`, `list_scheduled_events`, `create_scheduled_event`, `cancel_scheduled_event`, `list_automod_rules`), and added Inspector cards (`inspector_permission_audit_card` with 1-tap `Hide from @everyone`, `inspector_audit_and_events_card`).
4. **Tests, build hygiene & verification**:
   - Added JUnit suites `DiscordAwarenessDiagnosticsPolicyTest.kt`, `RestTimeoutReconcilerTest.kt`, `PermissionAuditPolicyTest.kt` and standalone smoke tests in `scripts/kotlin/`.
   - Created `.env.example` placeholder for Secrets Gradle Plugin and fixed `RukaLoungeScreen.kt` compile issues (`PaddingValues` import, duplicate `val file`).
   - Updated `scripts/verify_project.py` (Pass 04 checks) and `scripts/package_project.py` (exclude `builds`/`.build-outputs`, version `1.4.0`).
5. **Discord & in-app texting, model compatibility & Gemini SSE reliability (1.4.0 patch)**:
   - `ChatModelCompatibilityPolicy.kt` & `VaultScreen.kt`: excluded non-chat models (`aqa`, `imagen-*`, `veo-*`, `lyria-*`, `nano-banana`, `embedding*`, `-image*`, `deep-research`, `computer-use`, guard/robotics), added flagship catalog/default ranking (`gemini-2.5-flash` -> `gemini-2.5-pro` -> `gemini-2.0-flash`), Gemini URL/ID normalization, safe `thinkingBudget` resolution, consecutive same-role turn merging, and failure-explanation detection.
   - `AiProviderRouter.kt`, `AgentStreamingPreview.kt`, `RukaTurnIntentClassifier.kt`, `RukaAgentEngine.kt`, `DiscordGatewayManager.kt`, `RukaViewModel.kt`, `RukaAgentScreen.kt`: switched Gemini calls to SSE streaming with 400 config-fallback + transient timeout retry, removed `"Ruka is translating that into server actions..."` placeholder messages during casual chat and LLM thinking (spawning temporary batch progress only for `>= 2` actual Discord REST actions), added fast casual-chat routing preserving personality/memories, fixed multiline/word-boundary name detection and bare `@Ruka` pings, excluded failure explanations from conversation history, and added `ChatAndModelReliabilityTest.kt`.

## Validation run & results

- `compile_applet` & `gradle :app:assembleDebug`: **PASSED**; `safe_build/app-debug.apk.txt` refreshed from `app/build/outputs/apk/debug/app-debug.apk`.
- `gradle :app:testDebugUnitTest --tests "com.example.data.network.*"`: **PASSED** (`GatewaySessionPolicyTest`, `DiscordAwarenessDiagnosticsPolicyTest`, `RestTimeoutReconcilerTest`, `PermissionAuditPolicyTest`, `ChatAndModelReliabilityTest`).
- `gradle :app:testDebugUnitTest`: `ExampleRobolectricTest` failed offline due to unreachable Maven Central for Robolectric SDK jar downloads.
- `python3 scripts/verify_project.py --archive builds/Ruka_Discord_Android_1.4.0_Diagnostics_Reconciliation_Audit_Pass_04.zip`: **all repository and archive checks passed** (`kotlinc` CLI skipped as not installed on PATH; covered by Gradle Kotlin compilation and JUnit execution).

## Known risks & environment limits

- Emulator/UI instrumentation tests and live Discord Bot API requests against real guilds were not executed here.
- Dropbox binary upload remains unavailable in this environment; archive is saved locally and checked with `--archive`.

## Remaining Pass 05 priority queue & single next action

1. **Next action:** Implement **Forum post & thread reply-chain awareness + jump-to-source message URLs** across `DiscordModels.kt`, `DiscordRestClient.kt`, `RukaAgentEngine.kt`, and `RukaAwarenessSheet` so recaps link directly to Discord messages (`https://discord.com/channels/{guildId}/{channelId}/{messageId}`).
2. Build Community Operations UX (welcome/onboarding journeys, self-serve role menus, reusable announcement templates, event reminders).
3. Add Server Blueprint snapshot/diff, Moderation Casebook (from Audit Log + context events), and visual automation recipes.
4. Explore standalone Discord Embedded App SDK Activity prototype, online music OAuth options, and DAVE E2EE voice architecture.
