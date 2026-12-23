# AIO Mobile v0.1.0 — Deep Audit & Defect Discoveries

> **Status:** Findings documented only — **no code changes applied in this turn**.
> **Baseline APK:** `com.aistudio.aiomobile.vxqrtn` `v0.1.0` (`versionCode = 11`), SHA-256 `569bc64560096fd439062979e2862e6bc24b161a893a7f51c3eed4ed1a7094ac`.
> **Purpose:** Honest record of every verified bug, silent failure, UX gap, and half-wired subsystem holding v0.1 back from feeling solid, mature, and trustworthy—especially for real multi-file apps and strong models like Gemini Helium.

---

## 1. Critical Pipeline & Tool-Loop Bugs

### C1. Tool calls #7+ are silently dropped *and* permanently poisoned
- **Where:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt:4656–4670`
- **What happens:** Both `readCalls` and `writeCalls` mutate `executedToolSignatures.add(...)` (and `readLocalSourceSignatures.add(...)`) inside `.filter { ... }` **before** `.take(6)`.
- **Impact:** When a strong model emits 8–12 file writes/reads in one round (common when scaffolding an Android/Kotlin/backend app), calls #7+ are **never executed** *and* are permanently recorded as already executed, so retrying them next round gets silently ignored as duplicates.
- **Planned fix:** Filter read-only without mutating the signature sets, apply `.take(...)` (or increase the per-round cap / queue overflow calls for the next round), and add signatures only for calls that actually execute.

### C2. Web Session strips every tool's parameter schema
- **Where:** `app/src/main/java/com/example/gemini/android/UnifiedGeminiProviderAdapter.kt:484–488`
- **What happens:** Even when `toolsActive == true`, `adaptSystemPromptForWebSession` only passes a comma-separated list of tool *names* (`list_files, read_file, grep_project, write_file, write_files_batch, apply_patch, dusk_scaffold, shell, dusk_check, preview_verify, dusk_build_apk, ...`) with zero JSON argument schemas. Meanwhile `AioToolRegistry.kt:218–288` already maintains the full compact manifest.
- **Impact:** Gemini Helium on Web Session must guess argument names/shapes (`path` vs `file_path`, `old_string`/`new_string`, `files` array shape, `action: "status"` + `run_id`, `points` schema for `plan_create`).
- **Planned fix:** Reuse the compact parameter manifest (trimmed to the active tool set) inside `adaptSystemPromptForWebSession` and avoid stripping it during follow-up turns on bound threads (`UnifiedGeminiProviderAdapter.kt:281–282`).

### C3. Unbounded tool-loop context growth + swallowed stream errors
- **Where:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt:4577, 5043–5089, 5160–5167`
- **What happens:**
  - `loopTurns` starts with `requestTurns.takeLast(4)` (dropping earlier instructions/context in long conversations).
  - Inside `while (toolRound < 25)`, each round appends up to `48,000` chars of tool output with **no sliding-window eviction or compaction** across rounds.
  - On lines `5163–5166`, if a follow-up round returns blank text + empty tool calls because of a network/rate-limit/server error (`grounded.error != null`), the loop breaks silently and **drops `grounded.error`**, leaving a misleading fallback summary like `"Updated foo.kt."` or `"AIO summary: ..."`.
- **Impact:** Multi-round engineering builds grow until hitting context/timeout walls, and mid-run failures look like successful completions.
- **Planned fix:** Keep a rolling budget on `loopTurns` (pinning the user goal + latest roadmap/error diagnostics while summarizing/evicting older raw read dumps) and surface `grounded.error` explicitly whenever the loop terminates due to a failure.

### C4. False-positive Kotlin syntax failures in `DuskProjectCompiler`
- **Where:** `app/src/main/java/com/example/engine/DuskProjectCompiler.kt:308–430`
- **What happens:** `checkCodeDelimiters` mishandles valid Kotlin/JS constructs:
  - Kotlin string interpolation containing nested quotes (e.g. `"user=${map["name"] ?: "anon"}"`) prematurely flips `inDouble` off/on and raises a false `Unclosed '"' string literal`.
  - Raw triple-quoted strings ending in 4+ quotes (`""""`) leave a trailing `"` that flips `inDouble = true`.
  - Kotlin nested block comments (`/* /* ... */ */`) exit on the first `*/`.
  - Kotlin backticked identifiers (e.g. `` fun `my test`() ``) flip `inTemplate = true`.
  - Unclosed JS/TS single-quoted strings (`'...'`) are never reported at newline/EOF.
- **Impact:** Completely valid Kotlin/Compose code can fail `dusk_check` and get blocked from `dusk_build_apk`.
- **Planned fix:** Track brace-interpolation depth inside `"..."` and `` `...` `` strings, track block-comment nesting depth when `isKotlin == true`, guard backticks properly for Kotlin vs JS, handle `"""` closing greedily, and report unclosed single-quoted strings in JS/TS.

### C5. Broken, duplicate-firing, and misleading Android CI builds
- **Where:** `app/src/main/java/com/example/engine/AioToolExecutor.kt:2759–2876`, `app/src/main/java/com/example/engine/WorkspaceTemplates.kt:137–176`, `app/src/main/java/com/example/engine/AioSandboxVfs.kt:1684–1722`
- **What happens:**
  1. `syncProjectTreeToGitHub(...)` pushes to `main` (triggering Run #1 via `on: push`), and line `2837` immediately calls `triggerWorkflow(...)` (triggering Run #2). Two 20-minute builds compete every single time.
  2. `dusk_build_apk` does **not** record `previousTopRunId` before dispatching, so `runs.firstOrNull()` right after dispatch can be an **old completed run**—returning stale success/failure logs even if the new dispatch failed (`dispatchRes.isFailure` isn't checked before lines `2852–2861`).
  3. `action == "status" | "logs"` only marks `conclusion=failure` as failed (`2783–2794`). Conclusions like `cancelled`, `timed_out`, `action_required`, and `startup_failure` are misreported as `"still running"` with `success = true, syntaxOk = true`.
  4. `ANDROID_BUILD_WORKFLOW_YML` hardcodes `gradle-version: "8.10.2"`, runs global `gradle` instead of `./gradlew` when present, skips Android SDK setup verification (`setup-android` / SDK API level matching), has no `--stacktrace` for actionable failure logs, and uses `if-no-files-found: warn` (passing green even when zero APKs were built).
  5. `buildAndroidCleanArchTemplate` generates `compileSdk = 35` / AGP `8.7.2` / Kotlin `2.0.21` with no `gradle-wrapper.properties` and no `INTERNET` permission.
- **Planned fix:** Switch workflow trigger strategy (push **or** dispatch, not both), snapshot `previousTopRunId` before dispatch, check `dispatchRes` first, handle all terminal non-success conclusions, align workflow + template Gradle/SDK versions, prefer `./gradlew` when present, and fail artifact upload if no APK exists.

### C6. Hardcoded Gemini catalog & fake local "availability" discovery
- **Where:** `app/src/main/java/com/example/ai/GeminiFirebaseAdapter.kt:122–320, 551, 595–629`, `app/src/main/java/com/example/ai/ProviderModels.kt:59–69`
- **What happens:**
  - `geminiCatalog` is still hardcoded (`gemini-4-helium`, `gemini-4-hydrogen`, `gemini-4-neon`, `gemini-4-carbon`, `gemini-4-argon`, `gemini-3.8-flash`, `gemini-3.5-flash-lite`, image/TTS/live models).
  - Several entries hardcode `promptPricePerMillion = null` + `isFree = false`, which `ProviderModels.kt:62–63` turns into `"Tier / API quota"` / `"Usage-billed"`.
  - When REST `/models` returns empty, line `551` falls back to `restByokFallbackCatalog(...)` (hardcoded list).
  - Line `609` runs `firebaseAi.generativeModel(candidate.id)`—which is a pure local constructor with zero network probe—so every hardcoded model is marked `isAvailable = true`.
- **Also verify:** `BootstrapParser.kt:104–142` and `GeminiProtocolConstants.kt:137–193` still maintain hardcoded `isAlwaysAvailable` flags for Helium/Hydrogen/Flash in Web Session mode.
- **Planned fix:** Discover strictly from live provider endpoints, show honest `"Unknown"`/`"Account tier"` pricing when no billing metadata is returned instead of inventing `"Usage-billed"`, return zero models when no provider/key is configured, and remove fake local constructor "probing".

---

## 2. High-Severity Reliability & Truthfulness Defects

### H1. 25-call watchdog cap aborts legitimate multi-file apps
- **Where:** `app/src/main/java/com/example/engine/CrashRecoveryCoordinator.kt:93`
- **What happens:** `DEFAULT_MAX_TOOL_CALLS_PER_TURN = 25`. Building a real multi-file Android/Kotlin/backend project (e.g., 12–16 files + reads + patches + `dusk_check` + `dusk_build_apk`) hits this ceiling and aborts mid-build.
- **Planned fix:** Separate total budget (e.g., higher cap for active builds with progress) from stuck-loop detection (identical consecutive calls / zero-progress rounds).

### H2. Missing `delete_file` / `move_file` / `rename_file` tools
- **Where:** `app/src/main/java/com/example/engine/AioToolRegistry.kt` & `app/src/main/java/com/example/engine/AioToolExecutor.kt`
- **What happens:** Verified zero dedicated file delete/move/rename tools exist—the model can only write/patch or shell out to `rm`/`mv`.
- **Planned fix:** Add transactional `delete_file` and `move_file` tools with `.history/` snapshots and cache invalidation.

### H3. False-positive `preview_verify` when WebView crashes or times out
- **Where:** `app/src/main/java/com/example/engine/AioToolExecutor.kt:1006–1012`
- **What happens:** `val ok = compileReport.passed && (inspectReport == null || !inspectReport.hasIssues)`. If the offscreen WebView is unavailable or times out (`inspectReport == null`), it still returns `success = true` and `"Preview verified clean"`.
- **Planned fix:** Return an explicit unverified/warning state (`runtime_verified=false`) rather than `"verified clean"`.

### H4. Inconsistent `AgentEvent`, media, and roadmap tracking across tool execution branches
- **Where:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt`
  - Consent-approved retry branch (`4772–4792`): skips `AgentEvent.ToolResult`, `FileChanged`, `CheckResult`, and `StepProgress`.
  - Auto-approved `writeCalls` branch (`4952–4995`): skips `FileChanged`, `CheckResult`, `StepProgress`, and does not collect `mediaPaths`, `audioPaths`, or `duskFileMarkers` from `writeRes`.
  - User-approved `pendingToolGateWaiters` branch (`5009–5023`): skips `AgentEvent.ToolResult`, `patchedFilePaths`, `syntaxOk`, `read_file` cache invalidation, and `planRoadmapManager.recordToolOutcome`.
- **Planned fix:** Route all tool execution paths through one unified post-result recorder helper.

### H5. Ephemeral `LocalMediaStreamingProxy` URLs break permanently after app restart
- **Where:** `app/src/main/java/com/example/gemini/android/LocalMediaStreamingProxy.kt:44, 68–76, 178–182, 230–236, 281–296`
- **What happens:**
  - `registerPlayableUrl` returns `http://127.0.0.1:<ephemeral-port>/stream/<token>`, backed only by an in-memory `ConcurrentHashMap`. Once the app restarts, the port and registry vanish, permanently breaking media links stored in Room chat history.
  - HTTP suffix range headers (`bytes=-500`) parse as `start = 0, end = 500` instead of the last 500 bytes.
  - `data:` URI branch (`281–296`) omits `wroteHeaders = true`, risking corrupt response framing if an exception occurs mid-write.
- **Planned fix:** Persist upstream metadata/local cache index in Room so expired localhost URLs re-register seamlessly on tap/render, fix RFC 7233 suffix ranges, and set `wroteHeaders = true` before writing `data:` responses.

### H6. Inconsistent `plan_update` verification & Web Session tail recitation
- **Where:** `app/src/main/java/com/example/engine/AioToolExecutor.kt:1077–1086`, `app/src/main/java/com/example/viewmodel/ChatViewModel.kt:3600–3616, 5076–5086`
- **What happens:**
  - `plan_update` accepts any non-blank stdout when `exitCode == 0` as proof for marking a point `DONE`, even if `checkHint` was never really a runnable check.
  - On `WEB_SESSION` turns, initial `tailRecitation` omits `consumeOwnerNotice` and brief constraints, while subsequent rounds inside `runAgenticToolLoop` append the full `buildTailRecitation(...)` anyway.

---

## 3. Underimplemented, Unwired & Dead Subsystems (UX & Polish Debt)

### U1. `WorkSummarySheet` is completely orphaned
- **Where:** `app/src/main/java/com/example/ui/components/WorkSummarySheet.kt:50`
- **Finding:** Zero callers exist anywhere in the project. `ChatScreen.kt:1540, 1773` opens a separate legacy `SummarySheetConfig` sheet instead of the Gemini-unified 4-tab **Steps | Files | Checks | Thinking** sheet—even though `ChatViewModel` actively writes `AgentEvent` rows into Room via `agentEventCoordinator`.

### U2. `GeminiForegroundTurnService` is never started
- **Where:** `app/src/main/java/com/example/gemini/android/GeminiForegroundTurnService.kt`, `app/src/main/java/com/example/MainActivity.kt:97, 104`
- **Finding:** Only `isAppInForeground` is toggled in `MainActivity`. No chat turn or tool loop ever starts the foreground service to keep long-running builds alive when backgrounded.

### U3. `CrashRecoveryCoordinator.findInterruptedRuns()` has zero callers
- **Where:** `app/src/main/java/com/example/engine/CrashRecoveryCoordinator.kt:112`
- **Finding:** Interrupted `RUNNING` runs and checkpoints are saved to Room, but nothing inspects or offers resume/recovery on app launch.

### U4. `ChatViewModel.kt:3570` unreachable branch + monolithic file size
- **Where:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (`6,545 lines` / `336 KB`)
- **Finding:** Compiler warns line `3570` (`!isCreationRequest && !hasCachedActiveTarget && activeCreation != null && !alreadyInPrevTurn`) is always `false`. More broadly, `ChatViewModel.kt` (6,545 lines), `ChatScreen.kt` (4,228 lines), `AioToolExecutor.kt` (2,945 lines), `GeminiFirebaseAdapter.kt` (2,183 lines), `AioSandboxVfs.kt` (2,086 lines), and `AioToolRegistry.kt` (1,812 lines) are massively overloaded—making regressions easy to introduce and hard to reason about.

### U5. Other observed gaps / UX roughness worth auditing next
- **Pre-existing compiler/API warnings seen in release build:**
  - `AioDatabase.kt:787`: deprecated `fallbackToDestructiveMigrationFrom(...)` (risk of silent schema wipe if misused).
  - `GeminiFirebaseAdapter.kt:1814`: `isFirebaseAiReady()` check `FirebaseApp.getInstance() != null` is always `true` (throws instead of returning null).
  - `WebViewBridgeSecurity.kt:49`: non-exhaustive `when` on `Any?`.
  - `AioLocalShellEngine.kt:952–955`: unnecessary safe calls on non-null `VfsManifest`.
  - `UniversalVoiceEngine.kt:508`: missing `@OptIn(ExperimentalCoroutinesApi::class)`.
  - Multiple deprecated Material icons & `isStatusBarContrastEnforced` / `databaseEnabled` / `resume(Unit, ...)` calls.
- **Unresolved UX / architectural debt to audit in a future pass (not yet deeply traced line-by-line):**
  - Actual end-to-end UX inside `ChatScreen.kt` (message rendering, scrolling jitter, streaming flicker, long replies, plan card triggers, inline audio/image failure/retry cards).
  - `AccountConnectionsScreen.kt` / `GeminiWebSignInActivity.kt` / `WebSessionVault.kt` real-device sign-in, cookie rotation, and account-switching UX.
  - `DuskWorkspaceSheet.kt` / `MainWorkspaceViewModel.kt` flow for browsing files, inspecting diffs, exporting APKs/ZIPs, and reading CI errors comfortably on a phone screen.
  - `AioCreationCatalog` / `CreationsScreen.kt` read-only legacy viewer UX and empty/error states.
  - Real-device testing on Android 8.1 / WebView Chrome 101 (unverified in this container — see `PHASE_REPORT.md`).

---

## 4. Suggested Order When Ready to Fix
1. **Unbreak agentic engineering first:** C1 (tool dedupe/.take bug), C2 (Web Session schemas), C3 (loop compaction + error surfacing), C4 (Kotlin delimiter checker), H1 (watchdog budget), H2 (delete/move tools).
2. **Make CI & verification truthful:** C5 (GitHub Actions workflow + stale run ID + duplicate trigger), H3 (`preview_verify` unverified state), H4 (unified tool-result recording).
3. **Eliminate hardcoded/fake model states & broken media:** C6 (true dynamic discovery + honest pricing), H5 (persistent media proxy re-registration + range fix).
4. **Finish what's already built before adding anything new:** U1 (wire `WorkSummarySheet`), U2 (actually start `GeminiForegroundTurnService`), U3 (launch-time crash recovery prompt), plus a real UX pass on `ChatScreen.kt`, `DuskWorkspaceSheet.kt`, and `AccountConnectionsScreen.kt`.
5. **Refactor hotspots gradually as fixes land:** Split `ChatViewModel.kt` and `AioToolExecutor.kt` along clear boundaries (loop runner, prompt builder, tool handlers, media coordinator) only when actively fixing each area.

---

## 5. Deep Investigation — Planning Mode & Everything Connected to It

Verified end-to-end across `ChatViewModel.kt`, `PlanRoadmapManager.kt`, `PromptInjectionBuilder.kt`, `AioToolExecutor.kt`, `UnifiedGeminiProviderAdapter.kt`, `ChatScreen.kt`, and `AioAppShell.kt`. **No app code was modified.**

### P1. Double-broken **Dismiss (X)** button on the Plan Proposal card
- **Where:** `ChatScreen.kt:477, 2360–2365`, `AioAppShell.kt:795–841`, `ChatViewModel.kt:818–821`, `PlanRoadmapManager.kt:495–504`
- **What happens:**
  1. `ChatScreen` exposes `onDismissPlanProposal: () -> Unit = {}` and binds the X button (`plan_proposal_dismiss_btn`) to it — **but `AioAppShell.kt` never passes `onDismissPlanProposal`.** Tapping X is a literal no-op.
  2. Even if wired, `ChatViewModel.dismissPlanProposal()` only nulls `_pendingPlanProposal` and `_roadmapState` in memory and **never calls `container.planRoadmapManager.dismissProposal(projId)`** (which already exists and is completely unused!). So `plan_meta.json` stays `awaitingApproval: true, dismissed: false`, and `guardToolExecution` (`PlanRoadmapManager.kt:848–854`) blocks all file writes/edits on the very next turn with `"Phase is PLAN. Tool is blocked until the user approves the plan."`

### P2. Tapping **Proceed** on Gemini Web Session tells Helium to dump HTML & stop calling tools
- **Where:** `ChatViewModel.kt:1639–1645`
- **What happens:** When `isWebMode == true`, `proceedWithPlan()` sends:
  > `"Proceed with the approved implementation plan$planRef. Start with P1 and deliver clean, complete modular code or runnable files directly (use markdown code blocks or ```aio / ```html deliverables; do not emit raw XML tool calls)."`
- **Impact:** The moment a user approves a plan with Gemini Helium, AIO explicitly orders it **not** to use Dusk XML tools and to dump raw markdown/HTML blocks in chat instead — directly sabotaging the multi-file engineering pipeline.
- **Extra mismatch:** On non-Web mode, `proceedPrompt` tells the model to write `.aio/work/P1.md` even though `PlanRoadmapManager.approvePlan()` (`472`) already created `.aio/work/P1.md` via `ensurePointBriefExistsSync`.

### P3. Proactively calling `plan_create` on a normal turn contradicts itself
- **Where:** `AioToolExecutor.kt:1031–1037`, `PlanRoadmapManager.kt:412–434`, `ChatViewModel.kt:4720–4723, 5630–5637`
- **What happens:**
  1. On a normal turn (`isPlanMode = false`), `PlanRoadmapManager.createPlan()` sets `phase = PlanPhase.EXECUTE`, `awaitingApproval = false`, `planApproved = true`, and marks `P1` as `IN_PROGRESS` (`[/]`) immediately.
  2. Yet `ChatViewModel.kt:5630` still calls `publishPlanProposalIfNeeded()` because `invokedPlanCreateTool == true`, popping up `_pendingPlanProposal` ("Proposed blueprint · Ready to review") for a plan that is **already approved and executing**!
  3. Worse, `invokedPlanCreateTool = true` is set at line `4721` **before** `executeReadTool` runs — so even if `plan_create` is **rejected** by PS3/PS8 (`success == false`), the app still pops up the proposal card at the end of the turn.

### P4. `publishPlanProposalIfNeeded` fabricates fake plans & ignores validation failures
- **Where:** `ChatViewModel.kt:6441–6537`
- **What happens:**
  - Lines `6466–6481`: If a plan turn produces prose with 0 steps (or 1–3 steps), AIO silently invents generic hardcoded P1–P4 steps (`"Confirm requirements & architecture scope"`, `"Structure files & state management"`, `"Implement core features & UI components"`, `"Verify build & edge cases"`).
  - Lines `6496–6536`: If `planRoadmapManager.createPlan(...)` returns `ok = false` (e.g., rejected by PS3/PS8), it only logs a warning and **still pops up `_pendingPlanProposal`** using fabricated `fallbackMilestones` that were never persisted or validated.
  - Line `6488–6491`: If `existingDiskPlan` is empty or `extractedPlan != null && parsedSteps.size >= 2`, it overwrites the disk plan automatically.

### P5. Plan state leaks across conversations (wrong chat, wrong project)
- **Where:** `ChatViewModel.kt:761–784, 806–816, 1620–1638`
- **What happens:**
  - `selectConversation()`, `openConversationById()`, and `startNewConversation()` **never clear** `_pendingPlanProposal`, `_roadmapState`, `_planModeEnabled`, or `planApprovedForNextRun`.
  - Switching from Chat A (with a pending plan card) to Chat B or a brand-new empty chat keeps Chat A's Plan Proposal card pinned on screen. Tapping **Proceed** sends the prompt into Chat B while calling `approvePlan(ChatA.projectId)`.

### P6. Ghost `ROADMAP.md` written after single-file saves puts finished projects into `PlanPhase.PLAN`
- **Where:** `ChatViewModel.kt:5817–5829`, `ChatViewModel.kt:4293–4325`, `PlanRoadmapManager.kt:285–291`
- **What happens:**
  1. During streaming on any creation request, seeing ```` ```aio ````, ```` ```html ````, or `<!doctype` (`4293`) auto-populates `_roadmapState` with hardcoded `defaultMilestones` (`"Design Clean Architecture"`, `"Scaffold Dusk workspace"`, `"Implement core modules & UI"`, `"Verify build & checks"`) even when no plan was requested.
  2. When saving the creation (`5817–5829`), if `trackedPlan.points.isEmpty() && _roadmapState.value?.steps?.isNotEmpty() == true`, it writes a brand-new `docs/ROADMAP.md` with **all unticked `- [ ]` checkboxes** directly to disk, bypassing `PlanRoadmapManager` and `plan_meta.json`!
  3. On the next turn, `loadOrRehydrate()` reads that ghost `ROADMAP.md`, infers `PlanPhase.PLAN`, and pollutes the project's planning state.

### P7. `finally` block destroys `_roadmapState` — hiding `BLOCKED [!]` recovery controls
- **Where:** `ChatViewModel.kt:4019–4021`
- **What happens:** At the end of every turn, if `_pendingPlanProposal.value == null`, `finally` sets `_roadmapState.value = null`.
- **Impact:** When a point hits 3 failures and becomes `BLOCKED [!]`, the agentic loop pauses cleanly (`ChatViewModel.kt:5037–5041`), then the `finally` block **immediately wipes `_roadmapState`** — stripping the blocked status, `Retry`, `Skip`, `Revert`, and activity log UI right when the user needs to recover!

### P8. `PlanRoadmapManager` persistence & rule gaps
- **Where:** `PlanRoadmapManager.kt:272–277, 301–314, 495–504, 848–854, 1144–1167`
- **Findings:**
  - `persistPlanFilesSync()` (`1162–1166`) always writes `dismissed = false`, overwriting any prior dismissal whenever any unrelated tool records activity via `recordToolOutcome()`.
  - `loadOrRehydrate()` (`273–277`) returns the in-memory `statesByProject[projectId]` cache without checking if disk `ROADMAP.md` / `PLAN.md` was edited externally (e.g., via Dusk editor or `write_file`).
  - `guardToolExecution()` (`848`) keeps blocking writes for any project where `plan_meta.json` happens to have `awaitingApproval == true && phase == PLAN`, and because Dismiss is broken (P1), users can get stuck in read-only PLAN lock until they tap Proceed or manually edit files.
  - `plan_update` (`AioToolExecutor.kt:1077–1086`) runs `pt.checkHint` in `AioLocalShellEngine` and treats any non-blank stdout + `exitCode == 0` as proof to mark a point `DONE`, even if `checkHint` was never a real test/build check.
  - `PlanRoadmapManager.kt:1174–1193` uses unguarded `runCatching` on `plan_meta.json` with no schema/error reporting.

### P9. Inconsistent Plan Mode prompts & UI affordances
- **Where:** `ChatViewModel.kt:3327–3331, 3600–3616, 5076–5086`, `ChatScreen.kt:2380–2466`, `PromptInjectionBuilder.kt:173–194, 353–368`
- **Findings:**
  - When a user starts an explicit Plan Mode turn with no existing disk plan, `ChatViewModel.kt:3327–3331` immediately seeds hardcoded placeholder steps (`P1 Inspect context & draft plan`, `P2 Outline actionable steps`, `P3 Await approval`).
  - On `WEB_SESSION` turns, initial `tailRecitation` (`3600–3605`) strips the owner-edit notice and full point brief (`consumeOwnerNotice = true` isn't called), while subsequent rounds inside `runAgenticToolLoop` (`5076–5086`) inject the full `buildTailRecitation(...)`.
  - The Plan Proposal card (`ChatScreen.kt:2380–2466`) renders **no inline editing UI** for proposed steps even though `editPlanPoint` / `onEditPlanPoint` / `handleOwnerEditPoint` all exist.
  - `PromptInjectionBuilder.kt:353–368` strips `<aio_plan>` tags into `### Title` markdown in chat, while `ChatScreen.kt:2289` shows the Plan Proposal card separately — duplicating the entire plan text on screen at the same time (once inside the chat bubble and again inside the expandable card).
  - Unrelated reliability note caught alongside `finally`: in non-developer mode (`ChatViewModel.kt:4001–4015`), **every** uncaught exception is disguised as `"The model powering AIO is under high demand right now — request paused."`, hiding real bugs.
  - `ChatViewModel.kt:1324, 1308, 3297–3302`: `planApprovedForNextRun` is a single mutable boolean not tied to a specific `conversationId`/`projectId`; if `sendMessage` gets paused at the first-project storage picker dialog (`1320`), it stays `true` until a future send.

### P10. Clean target architecture (when ready to overhaul Planning Mode)
1. **Single source of truth scoped by `(conversationId, projectId)`** — clear/rebind cleanly on every conversation switch and never store plan state in loose ViewModel booleans (`_planModeEnabled`, `planApprovedForNextRun`).
2. **Explicit state machine:** `NONE -> DRAFTING -> AWAITING_APPROVAL -> EXECUTING -> VERIFYING -> BLOCKED | COMPLETED | DISMISSED`. Never let `finally` wipe `BLOCKED`, `EXECUTING`, or `AWAITING_APPROVAL` states from UI.
3. **Zero fake plans or silent fallbacks:** Remove hardcoded P1–P4 fabrication in `publishPlanProposalIfNeeded`, remove `defaultMilestones` auto-injection during normal builds, stop writing ghost `ROADMAP.md` on single-file saves, and only show the approval card when a valid plan is actually awaiting approval (`awaitingApproval == true && !dismissed`).
4. **Wire every existing control properly:** Pass `onDismissPlanProposal` from `AioAppShell.kt`, persist `dismissProposal(projId)` to disk, keep `dismissed` intact, and allow editing steps inline before approving.
5. **Never cripple Web Session on Proceed:** Remove the `"do not emit raw XML tool calls"` sabotage from `proceedWithPlan()` so Gemini Helium uses real Dusk tools when executing approved multi-file plans.
6. **Eliminate duplicate UI rendering:** Show the structured Plan Proposal card inline once rather than duplicating the full plan body both inside the message bubble and inside the card.

---

## 6. Second-Pass Forensic Audit — Planning Mode Engine, Guards, Schemas & Test Reality

Completed after user directed a stricter verification pass on Planning Mode and everything connected to it. **No app source code was modified.**

### P11. `guardToolExecution` is bypassed by `shell`, `write_files_batch`, `writeCalls`, and `plan_update.id`
- **Where:** `PlanRoadmapManager.kt:152–163, 848–895`, `ChatViewModel.kt:4690–4715, 4889–4898`, `AioLocalShellEngine.kt:1330–1381`
- **What happens:**
  1. **`shell` is missing from both `PLAN_MODE_MUTATION_TOOLS` and `WORK_MUTATION_TOOLS`.** While in read-only `PLAN` phase or while a point is `BLOCKED [!]`, the model can still execute `shell` commands (`ni`, `rm`, `mv`, `cpi`, `mi`, or `aio plan update P1 done`) and freely mutate workspace files.
  2. **`write_files_batch` completely bypasses the PS9 deliverable guard.** `ChatViewModel.kt:4690–4692` only inspects top-level `path`, `file_path`, and `cmd`. Because `write_files_batch` stores paths inside `files: [{path: ...}]`, `targetPathArg` is always `""`, so later-point deliverables (`P2`, `P3`, `P4`) can all be written during `P1`.
  3. **`explicitTargetPointId` misses `"id"`.** `ChatViewModel.kt:4693` only reads `point_id` and `step_id`, ignoring the canonical OpenAI schema key `id` used by `plan_update` (`AioToolExecutor.kt:1046`).
  4. **`writeCalls` loop (`ChatViewModel.kt:4889–4898`)** omits `targetPathOrCmd` and `explicitTargetPointId` completely, and skips `recordToolOutcome` when rejected.
  5. **False auto-blocking on guard rejections:** In `readCalls` (`4706–4712`), a guard-rejected `write_file` calls `recordToolOutcome(..., toolName = "write_file", ok = false)`. Because `write_file` is in `WORK_MUTATION_TOOLS` (`PlanRoadmapManager.kt:946–953`), 3 wrong-file guard rejections **auto-block the active point `[!]`** even though no file write ran and no syntax error occurred.
  6. **Deliverable basename collision:** `PlanRoadmapManager.kt:887` compares `d.substringAfterLast('/') == cleanTarget`, so a later point deliverable `other/styles.css` falsely blocks editing an unrelated `src/styles.css` in the current point.

### P12. `PlanRoadmapManager` state-machine & data-integrity bugs
- **Where:** `PlanRoadmapManager.kt:119, 125, 165–228, 350–396, 447–478, 543–830, 900–969, 977–1021, 1070–1167`
- **What happens:**
  1. **Dual-active PS9 violation on `SKIPPED` (`704–710`) and `DONE` (`802–808`):** Both branches promote `working.indexOfFirst { it.status == PENDING }` to `IN_PROGRESS` without checking if another point is already `IN_PROGRESS` or `BLOCKED [!]`. Skipping a later pending point creates two active `[/]` points simultaneously.
  2. **`remove` leaves inconsistent phase & status (`583–593`):** Removing the active point sets `activePointId` to the first `PENDING` point without changing its status to `IN_PROGRESS`, and never transitions `phase` to `REPORT` when no pending points remain.
  3. **`revertLastPlanChange` drops core state (`1007–1021`):** Restores only `points`, `planMarkdown`, and `IN_PROGRESS` `activePointId` — it does **not** restore `phase`, `awaitingApproval`, `planApproved`, or `VERIFYING`/`BLOCKED` active pointers.
  4. **`createPlan` allows duplicate IDs & pre-blocked/pre-skipped points (`350–352, 393–396`):** Never checks uniqueness of `P\d+` IDs (two `"P1"` points corrupt lookups, `.aio/work/P1.md`, and `activityByPoint`), and only rejects `DONE`/`IN_PROGRESS`/`VERIFYING` — allowing newly created plans with `BLOCKED` or `SKIPPED` items and blank reasons.
  5. **`approvePlan` mis-points `activePointId` (`456–463`):** Only starts `idx == 0` if `PENDING`; if `P1` is already `DONE`/`SKIPPED`, `P2` remains `PENDING` while `activePointId` falls back to `startedPoints.first()` (`P1`).
  6. **`DONE` transition quirks (`750–798`):** Always writes `VERIFYING`/`phase = VERIFY` even if the point was already `DONE` or `BLOCKED`, never resets `retryCount = 0` on success, and keeps `phase = EXECUTE` after 3 failures auto-block the point (`780`). The `else ->` branch (`823–828`) allows silently resetting any point back to `PENDING` with no reason or phase update.
  7. **`recordToolOutcome` retry-streak corruption (`941–958`):** Ignores `dusk_check`/`preview_verify` failures for retry counting (`946`), yet resets `retryCount = 0` and wipes `reason` on *any* successful `WORK_MUTATION_TOOLS` call (`955`) even for an unrelated file.
  8. **Lossy `ROADMAP.md` round-trip (`125, 165–228`):** `serializeRoadmapMarkdown` escapes `;` in `reason` and `evidence` only — **not** in `checkHint` or `deliverable` — so a chained check like `cd app; aio check` truncates to `cd app` on reload. `retryCount` and `ownerEdited` are **never persisted to disk**, so restarting the app resets retry streaks to `0` (defeating PS13's 3-retry auto-block). `ROADMAP_LINE_REGEX` rejects lowercase `p1` or numbered bullets silently.
  9. **Zero concurrency protection & global `activePlanState` (`119, 272–330, 506–832, 900–969`):** `ConcurrentHashMap` does not guard read-modify-persist sequences, so parallel calls can overwrite each other's points, activity, or `plan_meta.json`. Single global `_activePlanState` lets a background project overwrite the visible project's live state.
  10. **`buildTailRecitation` contradicts blocked state & uses dot notation (`1119, 1120–1125`):** Line `1119` still instructs `plan.create` (dot notation), and when `active.status == BLOCKED`, lines `1120–1125` still say `"Your next action must advance <id>"` instead of warning that mutations are blocked.
  11. **`add` in `REPORT` phase (`543–568`)** appends a new `PENDING` point without moving `phase` back to `EXECUTE`.

### P13. `aio plan` shell subcommand gaps & recursive check hazard
- **Where:** `AioLocalShellEngine.kt:1330–1381`
- **What happens:**
  - Only implements `show`/`status` and `update` (status only — no `reword`, `add`, `remove`, `reorder`, or `reason` argument).
  - Unrecognized subcommands (including `aio plan create`) hit `else ->` (`1376–1379`) and silently return `docs/PLAN.md` with `exitCode = 0`.
  - `verificationCheck` (`1368–1372`) calls `execute(projectId, checkCmd)` with **no recursion guard** (e.g., if `checkHint` itself invokes `aio plan update`) and accepts `exitCode == 0` even when both `evidence` and `checkRes.output` are blank.

### P14. Tool-schema drift & Web Session blind planning
- **Where:** `AioToolRegistry.kt:227–229, 283, 340–384, 473–478, 1179–1184, 1276`, `PromptInjectionBuilder.kt:175–187`, `PlanRoadmapManager.kt:358, 369, 388, 1119`, `UnifiedGeminiProviderAdapter.kt:259–260, 479–483`
- **What happens:**
  - **Dot vs underscore mismatch:** OpenAI/Anthropic/Gemini schemas (`toOpenAiToolsJsonArray`) register `plan_create`, `plan_update`, and `plan_show` (underscores), while `PromptInjectionBuilder.kt:175, 177, 187` and `PlanRoadmapManager.kt:358, 369, 388, 1119` still instruct models to call `plan.create` / `plan.show` (dots). Only `parseInvocation` (`1179–1184`) aliases dots to underscores — strict native tool-calling validators reject dot names.
  - **Missing schema fields:** `plan_update` in `AioToolRegistry.kt:367–379` omits `insert_after` and `index` (even though `AioToolExecutor.kt:1062–1063` consumes them). Tool display helper (`AioToolRegistry.kt:1276`) ignores `point_id`. (Side finding: `dusk_build_apk` OpenAI schema at `473–478` omits `action`, `run_id`, and `wait_seconds` present in the text manifest at line `283` and `AioToolExecutor`.)
  - **Web Session Plan Mode strips ALL tools (`UnifiedGeminiProviderAdapter.kt:260, 479–483`):** Sets `toolsActive = false` and explicitly instructs Gemini `"do NOT emit JSON/XML tool calls"`. So in Web Session Plan Mode, Gemini cannot inspect the project (`list_files`, `read_file`, `grep_project`), read `docs/ROADMAP.md`, or invoke `plan_create` — it writes plans completely blind.

### P15. Connected UI wiring gaps (`ChatScreen`, `ChatViewModel`, `SummaryTimelineSheet`)
- **Where:** `ChatViewModel.kt:823–865, 4482–4533`, `ChatScreen.kt:2643, 3606–3618`
- **What happens:**
  - `editPlanPoint`, `retryBlockedPoint`, `skipBlockedPoint`, and `revertPlanChange` (`ChatViewModel.kt:823–865`) only read `conversations.value.firstOrNull { it.id == convId }?.boundProjectId` and silently `return` if blank — unlike `proceedWithPlan`/`revisePlan` which fall back to `proposal?.projectId ?: _roadmapState.value?.projectId`.
  - `editPlanPoint`, `retryBlockedPoint`, `skipBlockedPoint`, and `revertPlanChange` are wired to **`DotMatrixDraftCard`** (`DotMatrixDraftCard.kt:183–186, 429, 466–468, 591–644`), which vanishes when `finally` wipes `_roadmapState` (P7).
  - `ChatScreen.kt:2643` uses `else if`, hiding active mode chips (`Plan`, `Deep think`, `Web search`) whenever `pendingPlanProposal` is displayed.
  - `ChatScreen.kt:3614` sets `isCurrentProjectPlan = roadmapState?.planPoints?.isNotEmpty() == true` without verifying `roadmapState.projectId` matches the active conversation's project.
  - `ChatViewModel.kt:4482–4533` (`advanceRoadmapSequential`) silently fabricates `defaultMilestones` if `cur.milestones` is empty and clamps progress purely arithmetically.
  - *(Note verified cleanly: `DuskWorkspaceSheet.kt:650` properly scopes `planState?.takeIf { it.projectId == selectedProjectId && it.points.isNotEmpty() }` — the chat screen and `ChatViewModel` do not.)*

### P16. Verified Unit Test Reality & Blind Spots
Executed `./gradlew :app:testDebugUnitTest --tests "com.example.PlanRoadmapManagerUpdate5ConformanceTest" --tests "com.example.Step3PlanModeAndMemoryTest" --tests "com.example.V01ReliabilitySweepTest" --tests "com.example.GeminiReliabilityUpgradeTest" --tests "com.example.StudioFixesAndFallbacksTest" --console=plain`:
- **Results (35 tests run, 4 failed):**
  - `PlanRoadmapManagerUpdate5ConformanceTest`: **8/8 passed**
  - `Step3PlanModeAndMemoryTest`: **4/4 passed**
  - `V01ReliabilitySweepTest`: **6/6 passed**
  - `GeminiReliabilityUpgradeTest`: **5/5 passed**
  - `StudioFixesAndFallbacksTest`: **8/12 passed, 4 FAILED** (pre-existing):
    - `StudioFixesAndFallbacksTest.kt:204` (`ark engine auto-upgrades three js bare specifier and promotes classic script to es module`)
    - `StudioFixesAndFallbacksTest.kt:74` (`theme contrast keeps clean neutral light mode without pink wash and deep obsidian dark mode`)
    - `StudioFixesAndFallbacksTest.kt:373` (`unfenced creation blocks, leaked css, and prompt heading leaks are handled cleanly`)
    - `StudioFixesAndFallbacksTest.kt:279` (`ark engine strips accidental typescript and rewrites bare three import even when minified`)
- **Why 12/12 passing plan tests give *false confidence*:**
  - `PlanRoadmapManagerUpdate5ConformanceTest` only exercises `PlanRoadmapManager` in isolation on clean happy-path inputs (no `;` in `checkHint`, no duplicate IDs, no skip-later-point PS9 check, no `remove` active point, no `revertLastPlanChange` phase check, no restart with `retryCount > 0`, no concurrent writes).
  - `Step3PlanModeAndMemoryTest` only asserts substrings inside `PromptInjectionBuilder` and a `NormalizedChatRequest` default boolean.
  - **Zero automated tests exist** for: `ChatViewModel` Planning Mode (`dismissPlanProposal`, `proceedWithPlan`, `revisePlan`, `publishPlanProposalIfNeeded`, conversation switching leaks, `finally` wiping `BLOCKED` recovery, `write_files_batch`/`shell`/`writeCalls` guards, `plan_update` `"id"` key, ghost `ROADMAP.md`), `AioAppShell` wiring of `onDismissPlanProposal`, `AioLocalShellEngine.executeAioPlanSubcommand`, `UnifiedGeminiProviderAdapter` Plan Mode prompt/tool stripping, or `ChatScreen` Plan Proposal card / mode chip visibility.

---

## 7. User-Perspective Post-Send Audit — What Actually Happens After Tapping Send

Traced line-by-line across `ChatScreen.kt`, `ChatViewModel.kt`, `DeviceIntentRouter.kt`, `AioStagedCreationEngine.kt`, `CreationSourceTracker.kt`, `PromptInjectionBuilder.kt`, `WebResearchClient.kt`, and `WorkspacePreferenceMemorySynthesizer.kt` for every common intent: **chat, story, music, image, document, game, and real multi-file project**. **No app source code was modified.**

### S1. Composer wipes the prompt immediately & storage picker silently destroys it
- **Where:** `ChatScreen.kt:651–653`, `ChatViewModel.kt:957–961, 1306–1322`, `AioStagedCreationEngine.kt:200–249`, `CreationSourceTracker.kt:112–114`
- **What the user sees:**
  1. The moment the user taps **Send**, `ChatScreen.kt:651` clears `composerInput = ""`.
  2. `detectIntendedCategory` treats almost any prompt with a verb (`write`, `make`, `create`, `compose`, `draft`, `draw`, `paint`, etc.) as a non-null category (`GENERAL_AIO`, `MUSIC_AUDIO`, `DOCUMENT`, `ART_IMAGE`, `GAME`, etc.), which makes `classifyPromptIntent` return **`PromptIntent.CREATE_NEW`**.
  3. On a new user who hasn't picked a storage backend yet, **even `"write me a sci-fi story"`, `"draft an email"`, `"write a poem"`, or `"compose a lo-fi beat"` is blocked by the `"Choose where to save your projects"` dialog.**
  4. If the user taps outside / dismisses the dialog, `dismissFirstProjectStoragePrompt()` clears `deferredSendAfterStorageChoice = null`, **and the user's typed prompt is permanently gone** (never sent, never restored to the input box).

### S2. Unanchored `DeviceIntentRouter` hijacks music/app/coding prompts before the AI ever sees them
- **Where:** `ChatViewModel.kt:1508–1540`, `DeviceIntentRouter.kt:247–306`
- **What the user sees:**
  - `matchSafeAction` runs **on every text chat message** (even with Plan Mode ON) using **unanchored substring regexes** for media & diagnostics:
    - `"I want to build a music player that can pause music and skip song"` matches `\b(pause music|...)\b` (`263`) or `\b(skip song|...)\b` (`267`), **immediately firing a media control command to the user's phone** and replying `"Paused media."` without ever calling the AI.
    - Same for `"play music"`, `"mute"`, `"unmute"`, `"check storage"`, `"battery status"`, `"check ram"`, and `"open <app>"` (e.g., `"open settings"`, `"launch discord"`).

### S3. Non-code requests (music, images, essays/resumes, stories) get hijacked into the coding/HTML app pipeline
- **Where:** `ChatViewModel.kt:3206–3295, 3431, 4100–4139, 5324–5379`, `AioStagedCreationEngine.kt:230–272, 493–505`
- **What the user sees:**
  1. Because `detectIntendedCategory` returns non-null for stories (`GENERAL_AIO`), songs (`MUSIC_AUDIO`), essays/resumes (`DOCUMENT`), and drawings (`ART_IMAGE`), AIO sets `isCreationRequest = true`, creates a `proj_<id>` Dusk workspace on disk, syncs `devFileDao().listAll()`, switches to the **coding system prompt** (`buildCodingPrompt`), enables `effectiveHighThinking = true`, and injects `SILENT STAGED ARCHITECTURE` telling the model to reply with **`"ONE complete runnable ```aio (or ```html) fence, and one short control guide"`**.
  2. **Post-stream overwrite bug (music, image, document):** `auditStageExecution` sets `expectsRunnableArtifact = true` for `MUSIC_AUDIO`, `DOCUMENT`, and `ART_IMAGE` (`AioStagedCreationEngine.kt:494`). When a user asks for a song and the model legitimately calls `generate_music_track` (producing a real WAV in `audioPaths`, not `patchedFilePaths` and not an HTML fence) — or calls `generate_image`, or writes a plain-text essay/resume — **`ChatViewModel.kt:5324–5379` flags `"No runnable ```aio/html creation emitted"`, flashes `"Completing ... build stages…"`, fires a second LLM call with `allowTools = false`, and OVERWRITES the reply with an HTML/AIO web app.**
  3. *(Side note verified: `GENERAL_AIO` skips `expectsRunnableArtifact` unless `drafts.isNotEmpty()`, so a story won't get overwritten unless the model drafted code while thinking — but it still gets the wrong workspace, coding system prompt, high-thinking delay, and `"output ONE runnable ```aio/html fence"` instruction.)*

### S4. Contradictory instructions for games & real multi-file projects
- **Where:** `ChatViewModel.kt:3305–3314, 3385–3405`, `AioStagedCreationEngine.kt:261–271`, `PromptInjectionBuilder.kt:156–194`
- **What the user sees:** For any game or project request that does **not** literally say `"single file"` / `"html file"` (e.g., `"make a neon space shooter game"` or `"build a Discord RPC app with Spotify sign-in"`), `preferSingleRunnableOutput` is `false` — so `PromptInjectionBuilder` orders the model to **`dusk_scaffold` + write modular files**, while `AioStagedCreationEngine` **simultaneously** injects **`"Reply with one crisp intro sentence, ONE complete runnable ```aio (or ```html) fence, and one short control guide"`** into the exact same system prompt.

### S5. Even pure casual chat pays coding/search/DB overhead & persists accidental global preferences
- **Where:** `ChatViewModel.kt:1357–1361, 3227–3237, 3439–3464, 4142–4160, 4248`, `WebResearchClient.kt:88–101`, `WorkspacePreferenceMemorySynthesizer.kt:19–76`
- **What the user sees:**
  - Sending `"hey"` creates and saves a `proj_<id>` `boundProjectId` on the conversation in Room (`3227–3237`).
  - Every casual chat turn still injects the **entire `AioToolRegistry.buildUnifiedToolManifest(...)`** (~6 KB of coding/GitHub/Codespace/Dusk/patch instructions) and sends `toolsSchemaString` with `allowTools = true` (`4155, 4248`).
  - When Search Grounding is ON on non-Gemini providers, `WebResearchClient.shouldAutoSearch` (`88–101`) runs a **blocking web search + page fetch** (`"Searching live web…"`, `"Reading link…"`) on almost **every** prompt of length `6..420` (stories, poems, jokes, music requests) before the model even begins streaming.
  - `WorkspacePreferenceMemorySynthesizer` (`1357–1361`) regex-scans **every** user message and permanently saves matches into global `userPreferenceDao`, silently altering system prompts across *all* future threads (e.g., a one-off `"don't use planning for this quick question"`).

### S6. `"Creating Artwork"` false-positive card & flat Web Session tiers
- **Where:** `ChatScreen.kt:1782–1785, 1808–1816`, `ChatViewModel.kt:6312–6316`
- **What the user sees:**
  - `ChatScreen.kt:1784` checks `"image" in lower || "art" in lower || "illustration" in lower || "draw" in lower || "paint" in lower` on `activeToolStatus`. Because **`"art"` is a substring**, statuses like `"Starting…"`, `"Writing article…"`, `"Building chart…"`, or `"Generating particle…"` (and `"draw"` in `"src/drawer.kt"` or `"image"` in `"image_loader.kt"`) falsely flash the **`"Creating Artwork"` (`IMAGE`) `DotMatrixDraftCard`**.
  - On Gemini Web Session (`ChatViewModel.kt:6312–6316`), `LOW`, `MEDIUM`, and `HIGH` tiers ALL prioritize `"gemini-4-helium"` first — changing the tier selector has no practical effect when Helium is available.

---

## 8. Sticky Plan UI Above Chat Box & Provider-Perspective Round-Trip Audit

### A. Sticky Plan Proposal UI Above the Chat Box (`U-PLAN1`)
- **Where:** `ChatScreen.kt:477, 2289–2643`, `AioAppShell.kt:805–814`, `ChatViewModel.kt:761–784, 818–821, 1334, 1685–1752, 5630–5637, 6518–6535`
- **What the user sees:** `PlanProposalCard` is docked permanently in the composer footer directly above the input box (outside the scrollable `LazyColumn`), with **zero collapse/minimize toggle**. With milestones (`heightIn(max = 204.dp)` at `2385`), expandable markdown (`heightIn(max = 220.dp)` at `2516`), and inline revise (`heightIn(min = 84.dp)` at `2567`) plus header/divider/action row, it consumes most of a phone screen right above the chat box.
- **Why it literally never goes away:**
  1. **Dead Dismiss (`X`) button:** `plan_proposal_dismiss_btn` (`ChatScreen.kt:2360–2365`) invokes `onDismissPlanProposal`, which defaults to `{}` (`477`). `AioAppShell.kt:805–814` **never passes `onDismissPlanProposal`**, even though `ChatViewModel.dismissPlanProposal()` exists (`818–821`).
  2. **Cross-chat & new-chat leak:** `selectConversation()` (`761–766`), `openConversationById()` (`768–774`), and `startNewConversation()` (`776–784`) never clear `_pendingPlanProposal`, so the card remains pinned above the chat box across conversation switches and fresh chats.
  3. **Regenerate & Edit-and-Resend leak:** Neither `regenerateLastResponse()` (`1685–1718`) nor `editAndResend()` (`1720–1752`) clears `_pendingPlanProposal` (unlike `sendMessage` at `1334`).
  4. **Normal-turn re-pop:** Calling `plan_create` on a non-Plan-Mode turn (`isPlanRun == false`) still sets `_pendingPlanProposal` (`5630–5637`, `6518–6535`), pinning the card back above the chat box.
  5. **Hides mode chips:** While `activeProposal != null`, `ChatScreen.kt:2643` uses `else if`, hiding active `Plan`, `Deep think`, and `Web search` chips.

### B. Provider-Perspective Payload & Round-Trip Defects (`PR1`–`PR7`)

#### PR1. All providers lose native tool-call / tool-result protocol on round 2+
- **Where:** `ProviderModels.kt:85–95`, `ChatViewModel.kt:5065–5088`
- **Root cause:** `ChatTurn` only stores `(role: String, content: String)` — it cannot carry `tool_calls`, `tool_call_id`, Anthropic `tool_use`/`tool_result`, Gemini `functionCall`/`functionResponse`, or `thoughtSignature` (even though `StructuredToolCall` at `ProviderModels.kt:94` captures `thoughtSignature: String?`).
- **Impact:** `ChatViewModel.runAgenticToolLoop` (`5065–5088`) discards every structured tool call returned by all adapters and feeds round 2+ back as a fake `"assistant"` message (`"Executing verified workspace step N…"`) plus a fake `"user"` message containing raw tool output + `tailRecitation`. This breaks tool-call ID correlation, Gemini `thoughtSignature` preservation, Anthropic `tool_use`/`tool_result` pairing, and prompt-cache reuse.

#### PR2. Gemini Web Session drops prompt context, pollutes real Gemini.google.com threads, and keeps stale bindings
- **Where:** `UnifiedGeminiProviderAdapter.kt:234–290, 353–443, 450–503`, `Daos.kt:632–647`, `GeminiAccountSyncCoordinator.kt:250–268`
- **Findings:**
  1. **Round 1 context loss (`useBinding == false`, `450–503`):** `adaptSystemPromptForWebSession` keeps only `<user_memory>`, `Workspace Context:`, and `User Instructions:`, **silently dropping** `activeSourceContent`, `activeMemorySliceXml`, `pastedArtifacts`, `domainSkillsBlock`, `stagedWorkflowInstruction`, `preferSingleRunnableOutput`, and all tool parameter schemas.
  2. **Follow-up & tool-loop blindness (`useBinding == true`, `279–285`):** Skips both `adaptSystemPromptForWebSession` and `previousTurns`, sending only a 2-line `"Follow-up note: ..."` + `lastMsg`. Updated workspace context, instructions, or memory changes are never sent.
  3. **Pollutes real Gemini.google.com history (`353–362`):** Round 1 persists `RemoteChatBindingEntity`, so tool-loop round 2+ appends raw tool outputs + `tailRecitation` directly into the user's real Gemini Web chat as ordinary user messages.
  4. **Stale binding never invalidated (`397–402, 435–443`, `Daos.kt:646`):** `retriedAsFreshNeeded` retries without `activeBinding` but never deletes the broken `RemoteChatBindingEntity`. `remoteBindingDao.deleteForConversation` is only called inside `GeminiAccountSyncCoordinator.deleteRemoteChatIfLinked` (`250–268`) — never on retry-as-fresh, `editAndResend`, or `regenerateLastResponse`.
  5. **Silent attachment drop & missing terminal guard (`241–247, 396–421`):** Failed `uploadFileForChat` (`null`) drops attachments with no error or warning; `GeminiEvent.Error` lacks `return@collect` or a terminal guard against duplicate errors or `Done` after `Error`.
  - *(Verified non-issue: `GeminiTextSanitizer.sanitizeFinalText` at `GeminiTextSanitizer.kt:175–212` preserves fenced code blocks and only strips Google redirect/placeholder URLs and `[cite:]` tags; it does not strip `<tool_call>` XML.)*

#### PR3. Native Gemini Google Search Grounding is disabled on every turn
- **Where:** `ChatViewModel.kt:3619–3621, 4248`, `GeminiFirebaseAdapter.kt:734–738, 1132–1137`
- **Root cause:** Both the Firebase SDK path (`734–738`) and REST path (`1132–1137`) make `functionDeclarations` and `googleSearch` mutually exclusive (`when { functionDecls.isNotEmpty() -> ...; useSearch -> ... }`). Because `ChatViewModel` passes `toolsSchemaString` on every turn (including casual chat), `Tool.googleSearch()` / `google_search` is silently skipped whenever tools are enabled.

#### PR4. `taskIntent = convId` makes Gemini REST `"MEDIUM"` thinking dead code; SDK & REST diverge
- **Where:** `ChatViewModel.kt:4247`, `GeminiFirebaseAdapter.kt:696–707, 1114–1124`
- **Root cause:** `ChatViewModel.kt:4247` sets `taskIntent = convId.ifBlank { if (isCreationRequest) "coding" else "chat" }`. Since `convId` is always non-blank (`conv_...`), `request.taskIntent.equals("coding", ignoreCase = true)` at `GeminiFirebaseAdapter.kt:1120` is always false. In addition, the Firebase SDK path (`696–707`) omits both the `taskIntent == "coding"` (`"MEDIUM"`) and `gemini-4-argon` (`"HIGH"`) branches present on REST (`1118–1121`), so `gemini-4-argon` defaults to `"LOW"` on SDK vs `"HIGH"` on REST when `enableHighThinking` is false.

#### PR5. Nested schema `required` dropped; SDK drops `thoughtSignature` & `finishReason`; content-based dedupe
- **Where:** `GeminiFirebaseAdapter.kt:809–858, 1451, 1463–1486, 1559–1578`
- **Findings:**
  1. `jsonPropToFirebaseSchema` (`1559–1578`) unconditionally adds every nested `object` property to `optionalProperties` (`subOpt.add(k)`), ignoring any nested `required` array.
  2. Firebase SDK streaming (`821–835`) never captures `thoughtSignature` (unlike REST at `1451`) and never checks `candidate.finishReason` (unlike REST at `1481–1486`).
  3. Both Firebase SDK (`832`) and REST (`1474`) deduplicate `toolCalls` by `(name, argumentsJson)`, dropping valid repeated calls with distinct `id`s.

#### PR6. OpenRouter & OpenAI-compatible adapters silently strip all tools on any 400/422 mentioning `"tool"`/`"function"`
- **Where:** `OpenRouterAdapter.kt:416–424, 544`, `OpenAiCompatibleAdapter.kt:282–286, 355–380`
- **Findings:** Any single invalid schema field causes `includeTools = false` and a silent retry with **zero tools** and no warning surfaced to the ViewModel or user. Additionally, `OpenAiCompatibleAdapter.kt:355–380` ignores `finish_reason` completely (unlike `OpenRouterAdapter.kt:544`), missing `length`-truncated/empty replies.

#### PR7. Anthropic SSE path hardcodes `max_tokens`, omits `thinking`, drops retry/fallback, ignores `stop_reason`
- **Where:** `OpenAiCompatibleAdapter.kt:722–730, 802–899`
- **Findings:** `max_tokens` is hardcoded to `8192` (`724`). No `thinking` config is sent even when `request.enableHighThinking` is true (though the parser listens for `thinking_delta` at `820`). There is no `400/422` field-stripping or transient retry logic, and `stop_reason` (`max_tokens`, `refusal`, etc.) is never inspected.

---

## 9. Full End-to-End Provider Flow Audit (`PF1`–`PF12`)

End-to-end trace across: `executeStreamingCompletion` → `ConversationContextCompactor` / `ProgressiveContextReader` → `runSingleStreamPass` → adapters (`UnifiedGeminiProviderAdapter` / `WebSessionGeminiClient` / `FramedStreamParser`, `GeminiFirebaseAdapter`, `OpenRouterAdapter`, `OpenAiCompatibleAdapter`) → `AioToolRegistry` → `runAgenticToolLoop` → `runPostStreamVerificationAndSave`.

### A. Pre-Flight Assembly & Compaction

#### PF1. Double compaction on OpenRouter & OpenAI-compatible; none on Anthropic; fragile `subList` mutation
- **Where:** `ChatViewModel.kt:3583`, `OpenRouterAdapter.kt:297`, `OpenAiCompatibleAdapter.kt:150, 664`, `ConversationContextCompactor.kt:67–97`
- **Findings:**
  1. `ChatViewModel` compacts history (`maxRecentTurns = 8`), then `OpenRouterAdapter` and `OpenAiCompatibleAdapter` compact it a **second time** inside the adapter — risking double summarization/wrapping of `[Earlier conversation recap]`.
  2. Anthropic (`OpenAiCompatibleAdapter.kt:664`) never calls `compactForRequest` at all.
  3. `ConversationContextCompactor.kt:88–90` calls `olderTurns.add(evicted)` on a `subList` view of `sanitizedMessages` (an `ArrayList` returned by `mapIndexed`), mutating `sanitizedMessages` in-place while indexing into it at line `94`.

#### PF2. `ProgressiveContextReader` drops earlier history and text attachments before round 1
- **Where:** `ChatViewModel.kt:3503–3562`
- **Finding:** When `capabilityAssessment.requiresProgressiveReading` is true (`sections.size >= 2`), it runs up to 8 pre-flight LLM calls, keeps only `rawHistory.dropLast(1).takeLast(2)` truncated to `450` chars each (`3541–3543`), and strips text attachments from `requestAttachments` (`3545`).

### B. Streaming Pass, Watchdog, Rate-Limit & Failover Contradictions

#### PF3. Hardcoded `allowAutoFallback = true` contradicts both settings and "never silently switch" policy
- **Where:** `ChatViewModel.kt:3624, 3717–3719, 3854–3917, 5106–5145`
- **Findings:**
  1. Line `3624` hardcodes `val allowAutoFallback = true`, ignoring any user opt-out (even though comment `3854` claims opt-in only).
  2. On round 1 errors, `ChatViewModel` enforces `"NEVER silently switch providers"` (`3717–3718`). Yet on **tool-loop round 2+ (`5106–5145`)**, any error silently switches to a fallback model/provider, **keeps round 1's `systemPrompt`** (containing the old model's identity/rules), never updates `triedModelKeys` (allowing oscillation), and still passes `convId` (binding to the fallback's Web Session thread if switching to Gemini Web).
  3. After a mid-loop switch, `runPostStreamVerificationAndSave` (`3963–3964`) still receives the **original failed `activeModel` and `activeAdapter`**, so post-stream stage enforcement (`5358–5372`) calls back into the failed model instead of the working fallback.

#### PF4. Partial text hides mid-stream errors; `"limit" in errLower` misclassifies errors as HTTP 429
- **Where:** `ChatViewModel.kt:3721, 3726–3727, 3739–3772, 3800–3811, 4350–4375`
- **Findings:**
  1. `receivedError = streamError != null && finalContent.isBlank() && activeToolCalls.isEmpty()` (`3721`). If a stream emits partial text and then errors/disconnects, `streamError` is silently ignored and the truncated reply is saved as a normal completed message.
  2. `"limit" in errLower` (`3727`) treats **any** error mentioning the word `"limit"` (e.g., context/token/time/recursion limit) as `RATE_LIMITED`, triggering Web Session account switching and `"reached its limit"` prompts.
  3. When Web Session `AUTO_SWITCH` retries on a second account and also fails (`3739–3772`), lines `3800–3851` still report the **first account's** `streamError` and `retryAfterMs`.
  4. `_emptyReplyPrompt` (`3804–3810`) hardcodes `attemptCount = 2` and `canContinueOnSite = true` even when only one fresh attempt ran.

### C. Gemini Web Protocol Wire Layer (`gemini-protocol` + `WebSessionGeminiClient`)

#### PF5. Duplicate JSPB model header hashes & lossy Web model normalization
- **Where:** `GeminiProtocolConstants.kt:137–155, 177–195`, `UnifiedGeminiProviderAdapter.kt:170–185`
- **Findings:**
  1. `gemini-4-helium` and `gemini-4-hydrogen` send the **exact same JSPB header hash** (`56fdd199312815e2`).
  2. `gemini-3.0-pro` and `gemini-deep-research` send the **exact same JSPB header hash** (`9d8ca3786ebdfbea`).
  3. `normalizeWebModelId` maps all `flash`/`lite`/`neon` models to `gemini-2.5-flash` and all `pro`/`argon`/`carbon`/`thinking` models to `gemini-3.0-pro`.

#### PF6. Silent Web account switch & mutable `activeAccount` race
- **Where:** `UnifiedGeminiProviderAdapter.kt:196–203, 223`, `WebSessionGeminiClient.kt:318–329, 734`
- **Findings:**
  1. If the selected `activeWebAccountId` is unhealthy or lacks cookies, `UnifiedGeminiProviderAdapter` silently falls back to the first other healthy account without notifying the user or checking `webSessionLimitPolicy`.
  2. `webSessionClient.setActiveAccount(activeAcct)` mutates shared state before `send()` runs asynchronously inside `channelFlow`, racing with concurrent calls (including background `usage()` at `609–611`).

#### PF7. Retry/error loop bugs, empty heartbeat defeating watchdog, and truncated final frames
- **Where:** `WebSessionGeminiClient.kt:428–463, 545–577, 634–687, 724–731`, `UnifiedGeminiProviderAdapter.kt:311–314`, `FramedStreamParser.kt:56–65`
- **Findings:**
  1. On `TOKEN_STALE`, `BUSY`, or `terminalError` inside `wrb.fr` (`449–463`), the reader loop does **not** break — it keeps reading until EOF (up to `readTimeout = 120s`).
  2. `UnifiedGeminiProviderAdapter.kt:311–314` converts every `GeminiEvent.Status` (including retries/queueing) into an empty `NormalizedStreamEvent.Delta()`, resetting `watchdog.markStreamActivity()` (`ChatViewModel.kt:4252`) and defeating the 65s/100s stall watchdog.
  3. On `SocketTimeoutException` / `IOException` (`634–687`), if `salvaged.length >= 160 && hasStructurallyCompleteReply(salvaged)` (merely even ```` ``` ```` count and no unclosed `<aio_plan>`), the client deletes the journal and emits `GeminiEvent.Done`, silently presenting a truncated answer as complete.
  4. `FramedStreamParser.finish()` (`56–65`) inspects only `lineBuffer`, never `frameAccumulator`, silently dropping a truncated final JSON frame with no `ProtocolError`.

### D. OpenRouter & OpenAI-Compatible Wire Details

#### PF8. Missing `stream_options`, unrequested reasoning cost, retry-budget cap, silent binary drops
- **Where:** `OpenRouterAdapter.kt:337–344, 362–387`, `OpenAiCompatibleAdapter.kt:177–184, 202–225, 252–296, 635–641, 662–694`
- **Findings:**
  1. Neither `OpenRouterAdapter` nor `OpenAiCompatibleAdapter` sends `stream_options: {"include_usage": true}`, starving token usage/budget accounting on OpenAI-compatible SSE streams.
  2. `OpenRouterAdapter.kt:372–382` sends `"reasoning": {"effort": "medium", "exclude": false}` even when `enableHighThinking == false` for any model tagged `REASONING` (adding latency/cost to casual chat), and still sends `"reasoning": {"effort": "low", "exclude": true}` when `forceDisableReasoning == true`.
  3. `OpenAiCompatibleAdapter.kt:252` limits retries to `attemptIdx in 0..2` (only 2 retries), insufficient if a model rejects 3 optional fields (`temperature`, `tools`, `reasoning_effort`).
  4. OpenRouter, OpenAI-compatible, and Anthropic all silently drop non-image binary attachments (PDF/audio/video/bytes without `textSnippet`) with zero notice.

### E. Tool Extraction, Agentic Loop & Persistence

#### PF9. Invalid JSON tool args silently become `{}`; arg named `"type"` hijacks tool dispatch
- **Where:** `AioToolRegistry.kt:1072–1076`
- **Finding:** When `StructuredToolCall.argumentsJson` fails JSON parsing, `runCatching { JSONObject(...) }.getOrElse { JSONObject() }` silently invokes the tool with empty args instead of returning a parse error to the model. Additionally, `if (!argsObj.has("type")) argsObj.put("type", call.name)` lets any tool argument literally named `"type"` override `parseInvocation`'s tool-type dispatcher.

#### PF10. Tool loop wipes history past last 4 turns & drops `isExplicitPlanMode` on round 2+
- **Where:** `ChatViewModel.kt:4577, 5091–5105`
- **Findings:**
  1. `val loopTurns = requestTurns.takeLast(4).toMutableList()` (`4577`) discards all conversation turns prior to the last 4 the instant any tool runs.
  2. Round 2+ calls `runSingleStreamPass` (`5091–5105`) without passing `isExplicitPlanMode = isPlanRun`, silently defaulting it to `false`. On Gemini Web Session during Plan Mode, round 2 flips back to emitting `<tool_call>` instructions.

#### PF11. Eager `executedToolSignatures.add` before `.take(6)` permanently poisons calls 7+
- **Where:** `ChatViewModel.kt:4656–4670`
- **Finding:** Both `readCalls` and `writeCalls` execute `executedToolSignatures.add(...)` inside `.filter { ... }` **before** `.take(6)`. If a model emits 7+ read or write tool calls in one round, calls 7+ are marked as already executed, **never run**, return **no tool result**, and cannot be retried on later rounds.

#### PF12. Tool output truncation re-sorts outputs mid-stream; post-stream enforcement hits real Gemini Web thread
- **Where:** `ChatViewModel.kt:5047–5059, 5358–5372`
- **Findings:**
  1. When `rawToolCtx.length > maxToolCtxChars`, `toolOutputs` is re-sorted by error/fail keywords and sliced mid-line (`prioritized.take(...)`), scrambling tool-to-output order and breaking JSON/code blocks.
  2. When post-stream enforcement fires (`5358–5372`), it sends a single `ChatTurn("user", enforcementPrompt)` with `convId` still attached — appending an internal HTML-app enforcement prompt directly into the user's real Gemini.google.com thread on Web Session.

---

## 10. AIO v1 Target Architecture Blueprint ("How It Should Work")

Goal: move from fragile patches inside a 6,545-line `ChatViewModel` to a predictable, testable, v1-grade **harness architecture** (`Reliable Agent = Model + Guides + Runtime + Sensors`) where every layer has one owner, one typed contract, and deterministic failure modes.

### 1. Single-Pass Intent Routing & Clean Composer Lifecycle
- **Clear composer only after acceptance:** Keep the user's draft intact until any storage picker, auth gate, or pre-flight validation succeeds (or restore it on dismiss/cancel).
- **One explicit `TurnMode` classifier before touching DB, tools, or search:**
  - `CASUAL_CHAT`: No `boundProjectId` created, no coding prompt, no tool manifest/schemas unless explicitly toggled, no auto web search unless the query actually asks for current/external info.
  - `CREATIVE_TEXT` (story, essay, resume, lyrics): Plain high-quality prose prompt; **never** sets `expectsRunnableArtifact = true` and **never** runs an HTML enforcement rewrite.
  - `MEDIA_GEN` (image, song, voice): Exposes only media tools; treats produced `mediaPaths`/`audioPaths` as valid final artifacts so post-stream checks never overwrite them with HTML apps.
  - `DEVICE_ACTION`: Requires anchored imperative intent (or explicit confirm card) so coding prompts mentioning `"pause music"` or `"open settings"` are never hijacked before reaching the model.
  - `PROJECT_BUILD` (single-file artifact vs modular Dusk project): Choose **one** output contract per turn — never inject modular `dusk_scaffold` and `"ONE runnable ```aio fence"` rules into the same prompt.
  - `PLAN_MODE`: Read-only research phase -> structured proposal -> explicit user gate -> execute phase.

### 2. Canonical Typed Provider Contract (Anti-Corruption Layer)
Replace `ChatTurn(role: String, content: String)` with an append-only typed message model shared across UI history, tool loop, compaction, and every adapter:
- **`ConversationMessage`:** `id`, `role` (`User`, `Assistant`, `Tool`), `blocks: List<ContentBlock>`.
- **`ContentBlock` sealed hierarchy:**
  - `Text(text)`
  - `Thinking(text, signature: String?, redacted: Boolean)` — preserved **verbatim** when replaying assistant turns during tool loops.
  - `ToolCall(id, name, argumentsJson, thoughtSignature: String?)` — never flattened into fake assistant prose.
  - `ToolResult(callId, name, content, isError: Boolean)` — correlated by exact `callId`, never merged into fake user prompts.
  - `Attachment(meta, bytes/bitmap/textSnippet)` — adapters explicitly reject unsupported modalities with a structured warning instead of silently dropping bytes.
- **Strict per-provider serializers (each adapter translates *only* at the boundary):**
  - **Gemini (Firebase SDK & REST):** Use `functionCall` + `functionResponse` parts; echo back exact `thoughtSignature` bytes on Gemini 3/4 multi-step tool calls (prevents HTTP 400 validation errors). Pass **both** `google_search` and `function_declarations` on models that support combined tools (Gemini 3/4) instead of making them mutually exclusive. Keep nested object `required` arrays intact. Pass semantic `taskIntent` (`"coding"`, `"chat"`, `"plan"`) separately from `conversationId`. Dedupe by `call.id`, never by `(name, args)`. Stop ignoring `finishReason` on SDK path.
  - **Anthropic Messages API:** Append full assistant message (`thinking` + `redacted_thinking` + `tool_use` untouched), then user message with all `tool_result` blocks **first** (no trailing text mimicking a user turn, `is_error: true` on tool failures). Send explicit `thinking` config when requested with dynamic `max_tokens` headroom (thinking counts toward `max_tokens`). Branch strictly on `stop_reason` (`tool_use`, `end_turn`, `max_tokens`, `refusal`, `pause_turn`). Put `cache_control: {"type": "ephemeral"}` at the end of static tools/system prefix.
  - **OpenAI & OpenRouter:** Emit native `assistant.tool_calls` + `role: "tool"` with `tool_call_id`. Always send `stream_options: {"include_usage": true}` and capture usage from the trailing empty-`choices` chunk. Accumulate streaming tool args by `index` and parse JSON only after `finish_reason == "tool_calls"`. Preserve `reasoning_content` / `reasoning_details` across tool rounds. Gate `reasoning` effort on user toggle/task rather than forcing `"medium"` on casual chat. Replace silent `includeTools = false` stripping with an explicit `SchemaRejected` error/warning so the agent never loses all tools invisibly.
  - **Gemini Web Session (honest consumer-web contract):** Treat consumer web chat as a **first-class text/media/search session**, NOT a hidden raw tool-calling bus. Pass an immutable `AccountRef` per request (no mutable shared `activeAccount`). Distinct model-header registry entries (no duplicate hashes). Never write internal tool dumps, `[TOOL OUTPUTS]`, or HTML enforcement prompts into a user's real Gemini.google.com history; run internal/ephemeral retries detached from `RemoteChatBindingEntity`, and delete/invalidate stale bindings on edit, regenerate, or retry-as-fresh. Break out of the reader loop immediately on terminal/retryable protocol errors, inspect `frameAccumulator` in `finish()`, and never promote a `SocketTimeoutException`/`IOException` partial buffer to `Done` (save it as `INTERRUPTED` with Resume/Retry).

### 3. Hardened Agentic Harness (Split `ChatViewModel`)
Decompose `ChatViewModel` into focused, unit-testable components:
- `TurnRouter` (single-pass intent/mode classification + storage/auth pre-flight)
- `PromptAssembler` (cache-stable prefix + dynamic tail)
- `ContextManager` (single-pass compaction, budget accounting, tool-result clearing)
- `ProviderGateway` (normalized request/stream/error/retry/failover policy)
- `AgentHarness` (bounded tool loop + validation + guards + sensors)
- `PlanStateStore` (Room-backed single source of truth + mutex)

Runtime rules inside `AgentHarness`:
- **Never coerce invalid JSON args to `{}`:** Return `ToolResult(isError = true, content = "Invalid JSON arguments: ...")` so the model self-corrects.
- **Keep tool name and args strictly separate:** Never inject `"type": call.name` into `argsObj`; pass `name` and `args` as distinct fields.
- **No eager dedupe poisoning:** Select the bounded batch (e.g., `.take(N)`) *before* recording executed keys, and explicitly return a `ToolResult(isError = true, "Deferred: max batch size reached")` for any overflow call (or queue it for the next round).
- **Ordered, structure-safe truncation:** Never re-sort tool outputs by keyword or slice mid-JSON. Cap each individual result cleanly with head+tail summary and file/line pointers, keeping exact `callId` pairing.
- **Central phase & safety guard:** Enforce read-only Plan Mode, path containment, destructive-action confirmations, and retry budgets in **one** executor middleware covering `shell`, `write_files_batch`, single writes, and patches alike.
- **Fast automated sensors:** Feed real compiler/linter/validator/test errors straight back as structured `ToolResult(isError = true)` with file:line diagnostics so the model repairs real bugs instead of guessing.
- **Explicit run budgets:** Per-run wall-clock timeout, max rounds, max tokens/cost, repeated-error circuit breaker, and clean `CancellationException` propagation.

### 4. Deterministic Planning Mode & Non-Sticky UI
- **Single authoritative `PlanStateStore`:** Scoped by `(conversationId, projectId)`, persisted atomically in Room behind a `Mutex` (optional `PLAN.md` export/sync, never competing sources of truth).
- **Explicit state machine:** `IDLE -> RESEARCHING (read-only) -> PROPOSED -> APPROVED -> EXECUTING -> (BLOCKED | DONE | CANCELLED)`. Enforce single-active-point invariant (`<= 1` `IN_PROGRESS`), preserve `retryCount`/`ownerEdited` across restarts, and store structured verification checks (no lossy `;` string splitting).
- **Non-sticky Plan UI:**
  - Show proposals primarily as an **inline card in the message stream** plus a **slim collapsible pill/header bar** above the composer when active — never an uncollapsible half-screen card covering chat.
  - Wire `onDismissPlanProposal` properly; clear UI proposal state on conversation switch, new chat, regenerate, and edit-and-resend; never hide active mode chips behind the card.
  - Only show `PlanProposalCard` when the user explicitly entered Plan Mode or explicitly requested a plan (never randomly on normal-turn tool calls).

### 5. Context Engineering & Prompt Caching Discipline
- **Canonical prefix order (most stable → most volatile):**
  1. Deterministically sorted static tool schemas (frozen descriptions, zero runtime timestamps/paths)
  2. Static system instructions (core behavior for selected `TurnMode`)
  3. Stable project map / pinned docs
  4. Append-only immutable conversation history (never rewrite past turns)
  5. Dynamic tail: active plan state, live timestamp/diagnostics, current user message
- **Single-pass compaction:** Compact **once** in `ContextManager` (never again inside adapters, never skipped for Anthropic). Replace fragile `subList` mutation with clean immutable partitioning.
- **Tool-result clearing & loop memory:** Never drop history via `requestTurns.takeLast(4)` when a tool runs. Keep the original user goal + active plan brief + pinned decisions + recent turns intact; clear bulky *older* raw file reads once superseded by newer reads/edits.
- **Measure caching:** Surface `promptTokens`, `cachedTokens`, `outputTokens`, and `reasoningTokens` from real provider usage metadata in diagnostics so cache misses are immediately visible.

### 6. Unified Error Taxonomy, Failover Policy & Testing Pyramid
- **Typed `ProviderError` sealed hierarchy (no substring heuristics like `"limit" in errLower`):**
  `AuthExpired`, `RateLimited(retryAfterMs, scope)`, `ContextOverflow`, `Timeout(phase, partialText)`, `Truncated(finishReason)`, `ContentBlocked(reason)`, `SchemaRejected(fieldHint)`, `ProtocolChanged(sample)`, `Network`, `Cancelled`.
- **One coherent failover policy:**
  - Respect user preference (`ASK_ME` vs `AUTO_SWITCH` vs `FAIL_FAST`) uniformly across round 1, tool-loop round 2+, false-refusal recovery, and Web account rotation.
  - On any permitted switch: rebuild `systemPrompt` for the new model, re-check modality/tool capabilities, update `triedModelKeys`, **pass the active fallback model/adapter forward** into post-stream stages, and surface the *latest* attempt's real error if retries fail.
  - Never silently save truncated partial text as a clean completion when `streamError != null` or `finishReason == "length"`/`"max_tokens"`.
  - Keep watchdog heartbeats strictly tied to *real progress tokens/frames* (never infinite empty retry pings masking a dead stream).
- **Testing pyramid (zero flaky live API dependency):**
  1. **Adapter contract tests + chunk-chopped SSE/framed-stream fixtures:** Replay recorded byte-accurate responses (text, thinking + `thoughtSignature`, multi-tool calls, `include_usage`, 400/429/500, mid-stream error, truncated final chunk, non-SSE JSON) chopped across arbitrary TCP boundaries.
  2. **Deterministic stream state machine tests:** Verify legal transitions (`Connecting -> Streaming -> ToolCall -> Completed/Error/Interrupted`) and reject invalid transitions (e.g., `Done` after `Error`).
  3. **Plan state-machine & guard conformance tests:** Single-active-point invariant, restart persistence, edit/skip/retry/revert, and unified guard coverage across all write/shell paths.
  4. **Harness end-to-end golden tests:** Scripted fake provider driving multi-round tool calls, invalid JSON args, >6 batch calls, compaction, cancellation, and failover — verifying Room persistence and UI state match reality.

### 7. Recommended Phased Stabilization Order (No Big-Bang Rewrite)
1. **Phase 1 — Stop the bleeding (UI & data loss):** Fix sticky `PlanProposalCard` dismiss/reset/collapse, composer clearing on picker cancel, unanchored `DeviceIntentRouter`, `executedToolSignatures` `.take(6)` poisoning, `loopTurns.takeLast(4)`, invalid JSON `{}` args, `"type"` dispatch hijack, and silent Web account/binding leaks.
2. **Phase 2 — Fix the provider contract:** Introduce typed `ContentBlock` messages, preserve `thoughtSignature` & Anthropic `thinking`/`tool_use`/`tool_result`, enable combined Gemini search + tools, fix `taskIntent` vs `convId`, add `stream_options: include_usage`, add `finish_reason`/`stop_reason` handling, single-pass `ContextManager`, and typed `ProviderError`.
3. **Phase 3 — Separate modes & unify harness:** Roll out `TurnRouter` (`CASUAL_CHAT` / `CREATIVE_TEXT` / `MEDIA_GEN` / `PROJECT_BUILD` / `PLAN_MODE`), fix HTML enforcement overwrites, unify failover policy across all rounds, make Web Session honest (no polluting real Gemini.google.com history with tool dumps), and isolate `PlanStateStore` + central guard middleware.
4. **Phase 4 — Lock in quality with fixtures:** Add recorded chunk-chopped SSE/framed-stream contract tests for all 4 adapters + golden `AgentHarness` tests + cache-hit telemetry + explicit budget/circuit-breaker checks before cutting `v0.1.x` stable.

---

## 11. Deep Forensic Audit — Dusk Workspace, Patch Engine, Shell, Compiler, APK Builder & Sensors

All findings below are verified directly against current source lines (zero app source modified).

### DT1. Write, patch, shell & media-gen tools run inside `executeReadTool` (CRITICAL)
- **File:** `app/src/main/java/com/example/engine/AioToolExecutor.kt:135–1547`
- **Finding:** ALL of the following mutating/shell/generative tools are dispatched inside `suspend fun executeReadTool(...)` — meaning they bypass the confirmation path in `executeWriteOrExternalTool` (`2149+`):
  - `apply_patch` (`376`), `apply_patch_hunks` (`401`), `save_memory` (`424`), `patch_symbol` (`779`), `patch_region` (`806`)
  - `shell` (`1017`), `plan_create` (`1027`), `plan_update` (`1045`)
  - `dusk_scaffold` (`1137`), `write_file` (`1192`), `write_files_batch` (`1224`), `rollback_file` (`1270`)
  - `generate_image` (`1312`), `generate_voice_audio` (`1410`), `generate_music_track` (`1481`)
- **Additional defects in `AioToolExecutor.kt`:**
  - `148` & `2159`: `runCatching { JSONObject(invocation.rawJson) }.getOrElse { JSONObject() }` silently coerces malformed JSON tool args to `{}`.
  - `39–61` (`currentCapabilities()`): runs `authorizeWorkspaceScopes` with a `1_200L` ms timeout on every online signed-in turn (even casual chat).
  - `1233` (`write_files_batch`): silently stops at `minOf(filesArr.length(), 20)` — files 21+ are dropped with no error.
  - `1157` (`dusk_scaffold`): only links `.take(16)` files in the output manifest.

### DT2. `dusk rollback` bypasses `AioPatchEngine.rollbackFile()` and desyncs state (HIGH)
- **File:** `app/src/main/java/com/example/engine/AioLocalShellEngine.kt:1008–1019`
- **Finding:** Unlike `AioPatchEngine.rollbackFile()` (`649–679`), the shell command `dusk rollback` writes directly to VFS and `fileCache` — it does **NOT** validate syntax, does **NOT** snapshot the overwritten content to `.history/`, does **NOT** write to `patchJournalDao`, does **NOT** sync `DevFileEntity` / `CreationCheckpointEntity`, and does **NOT** refresh `repo_map` or `AIO_INDEX`.
- **Virtual shell scope:** `AioLocalShellEngine` (`850–918`) is strictly a virtual POSIX-style command emulator (`ls`, `cat`, `sed`, `grep`, `rm`, local `git status/diff/log`, `aio`/`dusk` subcommands) — NOT real `bash`, `node`, `python`, `gradle`, `npm`, or remote `git`. `execute()` contains no internal plan-mode guard and relies solely on callers.

### DT3. `AioPatchEngine.commitPostPatch` & `syncDevFileAndCheckpoint` silent drift (HIGH)
- **File:** `app/src/main/java/com/example/engine/AioPatchEngine.kt:681–876`
- **Findings:**
  - `715–773`: `vfs?.snapshotBeforeWrite`, `vfs?.syncSourceFileToVfs`, `repo_map` snapshot, and `AIO_INDEX` persistence are all wrapped in silent `runCatching { ... }`. Disk/index write failures are swallowed while the method still returns `success = true, status = "applied"`.
  - `802–803`: `syncDevFileAndCheckpoint` matches `DevFileEntity` by `projectId`, falling back to **`it.path.equals(filePath, ignoreCase = true)` across ALL projects**. Patching `src/index.html` in Project B when `projectId` doesn't match can overwrite Project A's Creation record.
  - `892–894`: `validateSyntax` for `js`, `css`, `kt`, `kts`, and `java` only calls `AioLint.balance(content)` (delimiter balancing, no real parser).

### DT4. `DuskProjectCompiler` is a delimiter/regex checker, not a compiler (HIGH)
- **File:** `app/src/main/java/com/example/engine/DuskProjectCompiler.kt:45–47, 69–70, 119–258`
- **Findings:**
  - For Android/Kotlin, explicitly checks only structure, brace balance, JSON, and XML well-formedness (`46`). For Web/JS/CSS, no JS AST/runtime check, no TypeScript, no CSS parser.
  - `lastFailedHashByProject` and `retryCountByProject` (`69–70`) are in-memory `ConcurrentHashMap`s and reset on process death/restart.
  - Placeholder scan (`186–215`) uses naive `startsWith("/*")` / `contains("*/")` tracking, fooled by inline comments or string literals.

### DT5. `DuskDependencyFetcher` downloads into a dead cache + redirect bypass (HIGH)
- **Files:** `app/src/main/java/com/example/engine/DuskDependencyFetcher.kt:27–83`, `DuskBackgroundBuildManager.kt:35–95`
- **Findings:**
  - `DuskBackgroundBuildManager.kt:58` fetches packages via `depFetcher.fetchPackage(dep)` into `filesDir/dusk_deps_cache/<sha256>.<ext>` and **never passes them to `DuskProjectCompiler.compileAndCheck`, VFS, WebView, or APK bundling**. Even on fetch failure, line `81` reports `"Checks passed (dependency warning)"`.
  - `DuskBackgroundBuildManager` has zero job cancellation or deduplication per `projectId` — rapid calls race and overwrite `_status` out of order.
  - `DuskDependencyFetcher.kt:46`: `host in allowedHosts` checks only the initial URL — OkHttp follows HTTP 301/302 redirects by default without re-checking the redirected host.
  - `DuskDependencyFetcher.kt:73`: ignores `tmp.renameTo(target)` return value.

### DT6. `AioApkBuilderAndSigner` only wraps WebView HTML — never compiles native Android (HIGH)
- **File:** `app/src/main/java/com/example/engine/AioApkBuilderAndSigner.kt:48–219`
- **Findings:**
  - Patches a pre-compiled WebView wrapper APK (`assets/aio_wrapper_base.apk`) with `assets/aio_app.html`, edits binary `AndroidManifest.xml`, swaps launcher PNGs, and signs v1+v2. It cannot compile Kotlin/Compose/Gradle projects.
  - Hardcoded keystore password `KEYSTORE_PASS = "aio-signer-key-v1"` (`62`).
  - `121–122`: `normalizedHtml.contains("THREE", ignoreCase = false)` falsely bundles offline Three.js assets into any APK whose HTML happens to contain uppercase `"THREE"`.
  - `166–219`: `detectRequiredPermissions` uses plain substring matching (comments/unrelated strings can trigger extra Android permissions).

### DT7. `OffscreenCreationInspector` breaks WebGL & flags user-requested emojis as bugs (MEDIUM)
- **File:** `app/src/main/java/com/example/engine/OffscreenCreationInspector.kt:62, 169, 192, 205, 264–273`
- **Findings:**
  - `192`: Uses `View.LAYER_TYPE_SOFTWARE` — WebGL/Three.js scenes render blank in software layer, causing false blank-screen diagnostics.
  - `169`: Same brittle `compiledHtml.contains("THREE", ignoreCase = false)` WebGL detection.
  - `264–273`: External network fetches during inspection silently return empty HTTP 200 (`text/javascript` or `text/plain`) rather than blocking/reporting missing CDN dependencies.
  - `62`: `emojiUiCount > 0` sets `hasIssues = true` even if the user explicitly requested emojis.
  - `205`: `settings.safeBrowsingEnabled = false` on AI-generated HTML.

---

## 12. Deep Forensic Audit — Database, Vaults, Security, WebView, Media Proxy & Codespace Daemon

### SEC1. Unauthenticated Remote Code Execution on Codespace Daemon port 8765 (CRITICAL)
- **Files:** `app/src/main/java/com/example/engine/WorkspaceTemplates.kt:29–30, 754–869`, `CodespaceWorkspaceManager.kt:952, 965–970, 1143–1148`
- **Finding:** `DEVCONTAINER_JSON` launches `uvicorn agent_runner.server:app --host 0.0.0.0 --port 8765` and `CodespaceWorkspaceManager` instructs users to enable public port 8765. `SERVER_PY` exposes `/files/read`, `/files/write`, `/run` (arbitrary `bash -lc` and `python3 -c`!), `/tasks`, and `/tasks/{id}/artifact` with **ZERO authentication** (no token, no HMAC, no origin validation). `CodespaceWorkspaceManager` sends no `Authorization` header either. Anyone who discovers a forwarded `*-8765.app.github.dev` URL gets full RCE in the user's Codespace (which holds all synced AI provider API keys via Codespaces Secrets).

### SEC2. `GameWindowActivity` WebView privilege & cross-project isolation gaps (CRITICAL)
- **File:** `app/src/main/java/com/example/GameWindowActivity.kt:1761–1779, 1813–1825, 1910–1942, 2015–2022, 2046–2050`
- **Findings:**
  - `2046–2050`: Passes `expectedProjectSlug = hostSlug ?: currentProjectSlug` into `projectLoader.interceptRequest(...)`. Supplying `hostSlug` defeats cross-project isolation — combined with `Access-Control-Allow-Origin: *` in `ProjectWebViewLoader.kt:59–63`, one project can fetch files from another project's `https://p-<other-slug>.aio.local/` origin.
  - `1910–1942` (`onPermissionRequest`): Grants `RESOURCE_AUDIO_CAPTURE` / `RESOURCE_VIDEO_CAPTURE` solely based on whether the host app already holds `RECORD_AUDIO` / `CAMERA` permission — without checking `request.origin`, `currentDeclaredPermissions`, or asking the user.
  - `1775–1777`: `allowFileAccess = true`, `allowContentAccess = true`, `mixedContentMode = MIXED_CONTENT_ALWAYS_ALLOW`, `javaScriptCanOpenWindowsAutomatically = true`, `mediaPlaybackRequiresUserGesture = false` — applied even when `isRemoteUrl == true`.
  - `2015–2022`: Lets remote URLs navigate freely in the WebView and fires `Intent.ACTION_VIEW` for arbitrary non-http/https schemes without confirmation.
  - `1813–1825`: Enqueues arbitrary HTTP/HTTPS downloads to public `Downloads` without user confirmation.
  - **Positive note:** `GameWindowActivity` uses `WebViewCompat.addWebMessageListener` with `WebViewBridgeSecurity.ALLOWED_ORIGIN_RULES` (`1845–1855`) instead of raw `addJavascriptInterface`.

### SEC3. `WebSessionVault` silently falls back to a plaintext AES key in SharedPreferences (HIGH)
- **File:** `app/src/main/java/com/example/gemini/android/WebSessionVault.kt:273–316`
- **Finding:** If `getOrCreateAesKey()` returns `null` (any Android Keystore failure/corruption, not gated to test builds), `encryptString` generates a random AES key and stores it **plaintext** under `_jvm_fb_key` in the exact same `SharedPreferences` XML as the `fb1:`-prefixed encrypted Google `__Secure-1PSID` cookies.
- **Sign-out gap (`GoogleAuthHelper.kt:288–311`):** `signOutGoogle` clears Firebase Auth, Workspace token caches, and `AioAuthEventBus.clearWebAuthData(context)`, but does **NOT** wipe `WebSessionVault`, `EncryptedKeyVault`, or `LocalMediaStreamingProxy` caches.

### SEC4. `LocalMediaStreamingProxy` hygiene & cache collision bugs (MEDIUM)
- **File:** `app/src/main/java/com/example/gemini/android/LocalMediaStreamingProxy.kt:68–76, 107–114, 194–297, 334`
- **Findings:**
  - `registry` (`44`) is an unbounded `ConcurrentHashMap` that is never evicted/expired (memory leak).
  - Tokens use only 6 hex UUID characters (`73` — ~24 bits of entropy) with no HTTP method, `Host`, or `Origin` validation.
  - Cached files use `"${reg.item.id}.bin"` (`114`, `226`, `334`) with no `accountId` scoping — two accounts with the same media ID collide.
  - Unbounded `data:` base64 decoding into RAM (`107–112`, `281–297`) risks OOM crashes.
  - `250–254`: `fis.skip(toSkip)` exits early if `skipped <= 0L`; malformed `Range` headers are silently clamped rather than returning `416`.
  - `shutdown()` (`172`) is not synchronized with `ensureStarted()` (`178`).
  - `GoogleAuthHelper.kt:122, 133`: `isNetworkOnline` fails open (`true`) on exception or null `ConnectivityManager`.

### DB1. Single-column primary-key collisions in Room (`file_cache` & `recent_models`) (HIGH)
- **Files:** `app/src/main/java/com/example/data/local/Entities.kt:109–110, 254–255`, `AioDatabase.kt:198–208, 787`
- **Findings:**
  - `FileCacheEntity` uses `@PrimaryKey val path: String` instead of composite `(projectId, path)`. Two Dusk projects sharing paths (`src/index.html`, `package.json`, `MainActivity.kt`, `app/build.gradle.kts`) silently overwrite each other in `file_cache`.
  - `RecentModelEntity` uses `@PrimaryKey val modelId: String` without `providerId`, colliding when the same model ID exists across providers.
  - `AioDatabase.kt:787` uses `.fallbackToDestructiveMigrationFrom(1)` (with backup). Migrations `MIGRATION_7_8` through `MIGRATION_11_12` (`260–756`) are properly indexed and clean.

### WV1. `ProjectWebViewLoader` permissive CORS & synchronous 404 tree walk (MEDIUM)
- **File:** `app/src/main/java/com/example/engine/ProjectWebViewLoader.kt:59–63, 288, 382`
- **Findings:**
  - `59–63`: Serves `Access-Control-Allow-Origin: *` on every local project resource (enables cross-origin reads across `p-<slug>.aio.local` when combined with SEC2).
  - `382`: Runs synchronous `projectRoot.walkTopDown()` on every 404 to look for case-mismatch near-misses.

---

## 13. Deep Forensic Audit — Creative Synthesis, Offload/CI, Memory, Skills & Model Routing

### CR1. Media generation tools silently substitute third-party/local fallbacks (HIGH)
- **Files:** `app/src/main/java/com/example/engine/AioToolExecutor.kt:1312–1545`, `AioSongSynthesizer.kt:17–184`
- **Findings:**
  - **`generate_image` (`1312–1408`):** In `WEB_SESSION` mode it skips Gemini completely and silently calls **Pollinations.ai** (`flux` / `turbo`, `1332`). In API mode it tries hardcoded `"gemini-nano-banana-2.1"` (`1343`) and silently falls back to Pollinations.
  - **`generate_voice_audio` (`1410–1479`):** In `WEB_SESSION` mode without a Gemini API key, silently skips cloud TTS and falls back to on-device `universalVoiceEngine.synthesizeToWavFile`, while still writing `metadataJson = {"voice":"$requestedVoice"}`.
  - **`generate_music_track` (`1481–1545`):** **100% deterministic local PCM synthesizer** (`AioSongSynthesizer`) — chords, bass, arpeggio, kick/snare/hi-hat WAV output. Never calls Lyria, Gemini, or any generative AI music model.

### CI1. `dusk_build_apk` CI workflow can pass with 0 APKs and never downloads the APK (HIGH)
- **Files:** `app/src/main/java/com/example/engine/WorkspaceTemplates.kt:137–177`, `AioToolExecutor.kt:2852–2874`
- **Findings:**
  - `ANDROID_BUILD_WORKFLOW_YML` runs `gradle assembleDebug testDebugUnitTest --no-daemon` (`gradle-version: "8.10.2"`, JDK 17) without explicitly provisioning Android SDK / build-tools, and sets `if-no-files-found: warn` (`176`) so a run producing zero APKs still finishes green.
  - `dusk_build_apk` (`2852–2874`) returns text diagnostics only and **never downloads the built `.apk` artifact** back to the device.

### CI2. Offload workers swallow errors and use 3 inconsistent fallback workspace IDs (MEDIUM)
- **File:** `app/src/main/java/com/example/engine/OffloadSyncWorker.kt:49–65, 95–119, 148, 158, 163`
- **Findings:**
  - `registerVerifiedArtifactInCreations` (`100`) defaults `workspaceId` to `"ws_ark_studio"` (while other files use `"ws_aio_dev"`), and `CloudSyncWorker` (`158`) defaults `projectId` to `"default_project"`.
  - Registered artifacts do not update `FileCacheEntity` or VFS.
  - Both `OffloadSyncWorker` (`148`) and `CloudSyncWorker` (`163`) swallow all exceptions in `runCatching` and unconditionally return `Result.success()`, defeating WorkManager retry/backoff.
  - `startForegroundWatcherIfNeeded` (`49–65`) polls every `4_500L` ms + schedules WorkManager every `18L` s with no terminal failure cap on permanent 401/404 errors.

### MEM1. Hardcoded developer-complaint regexes & noisy automatic memory capture (MEDIUM)
- **Files:** `app/src/main/java/com/example/ai/WorkspacePreferenceMemorySynthesizer.kt:19–50, 88`, `DreamingConsolidationWorker.kt:109–117`, `RefusalDetector.kt:9–90`
- **Findings:**
  - `WorkspacePreferenceMemorySynthesizer` embeds literal regexes matching one developer's past complaints (`"no_ark_engine"`, `"sudnt"`, `"yapping"`, `"yap"`, `"no one-shot html"`), and injects raw `priorUserPrompts` across the entire workspace into `<user_memory>` regardless of project/topic.
  - `DreamingConsolidationWorker` (`109–117`) promotes any user message containing `"always "`, `"never "`, `"use "`, `"prefer "`, `"theme"`, `"palette"`, or `"architecture"` into a persistent project-level `"decision"` memory — polluting coding projects with casual chat sentences.
  - `RefusalDetector.kt:9–15` injects a broad `"AUTHORIZED DEVELOPER WORKBENCH CONTEXT"` preamble on requests; its false-refusal heuristic (`72–88`) works carefully for benign engineering prompts while skipping unsafe keywords.

### MR1. Hardcoded fictional/non-standard Gemini model IDs in routing & tools (HIGH)
- **Files:** `app/src/main/java/com/example/engine/AioModelCapabilityRouter.kt:142, 186–188`, `AioToolExecutor.kt:1343`
- **Findings:**
  - `AioModelCapabilityRouter` ranks `"gemini-4-helium"`, `"gemini-4-argon"`, `"gemini-4-hydrogen"`, and `"gemini-4-neon"` as top-priority targets.
  - `AioToolExecutor.kt:1343` calls `"gemini-nano-banana-2.1"` as the primary image generation model.
  - Paired with duplicate JSPB header hashes noted in Section 9 (`PF5`), routing relies on unverified/aliased model identifiers.

---

## 14. End-to-End Reality Check — What Actually Works vs What Doesn't Today

| Capability | Actual Status Today | Root Cause |
|---|---|---|
| **Casual chat & creative text** | Partially works, degraded | Over-injected coding prompts, sticky Plan UI, double/missing compaction, dropped Web Session context, partial-buffer errors promoted to `Done`. |
| **Image generation** | Works via fallback (misleading) | API mode hits `"gemini-nano-banana-2.1"` then falls back silently to Pollinations.ai; Web Session silently hits Pollinations.ai directly. |
| **Voice / TTS generation** | Works via fallback (misleading) | Web Session without API key silently uses on-device Android TTS while logging requested Gemini voice name in metadata. |
| **Music generation** | Procedural synth only | `generate_music_track` is 100% offline `AioSongSynthesizer` (chords/bass/drums WAV), not AI music generation. |
| **Local web/HTML apps & games** | Mostly works, fragile sensors | Live preview runs inside `GameWindowActivity` WebView, but `OffscreenCreationInspector` uses software rendering (breaks WebGL), `dusk rollback` desyncs DB, and `file_cache` overwrites across projects. |
| **Native Kotlin/Android APK builds** | Cannot build locally; CI incomplete | `AioApkBuilderAndSigner` only wraps HTML in a WebView APK. `DuskProjectCompiler` only balances braces/XML. `dusk_build_apk` triggers GitHub Actions with `if-no-files-found: warn`, no explicit SDK setup, and never downloads the APK. |
| **Real external apps (e.g., Discord RPC + Spotify OAuth)** | Not reliably buildable end-to-end | Virtual shell lacks `node`/`python`/`gradle`/`npm`; `DuskDependencyFetcher` downloads into an unused cache; Codespace daemon has zero auth (RCE risk if publicly forwarded); native tool-call/result loop is broken across providers. |
| **Multi-project workspace integrity** | Unsafe today | `file_cache` PK collision (`path` only), `syncDevFileAndCheckpoint` cross-project path fallback, `GameWindowActivity` `hostSlug` override + `ACAO: *`. |

**Full codebase audit complete.** Zero app source files were modified; all findings across Sections 1–14 are verified against exact source lines.
