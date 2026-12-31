# AIO Mobile v0.1.0 — Safe Build Handbook, Architecture Benchmark & Persona Impact Ranking

> **Purpose:** Authoritative engineering benchmark, operational safety handbook, and persona-driven prioritization guide for the assigned agent and engineering team working on `com.aistudio.aiomobile.vxqrtn`.
> **Scope:** Grounded in live codebase inspection (`V01_AUDIT_DISCOVERIES.md`, `V01_FIX_BLUEPRINT.md`) and verified 2025/2026 production AI coding harnesses (Claude Code, Cursor Composer, StackBlitz Bolt.new / WebContainers, Vercel v0, Aider, and OpenHands).
> **UI Cleanliness & UX Specification:** `/V01_UI_CLEANLINESS_AND_UX_SPECIFICATION.md` (Detailed design system, chat, menus, VC voice call, and 5-stage creation lifecycle).
> **Planning Conflicts & Canonical Architecture:** `/V01_PLANNING_CONFLICTS_AND_CANONICAL_ARCHITECTURE.md` (Deep trace of the 7 planning conflicts, dual-end prompt contradictions, and Devin/Cursor-grade state machine).
> **Step-Skipping & Unplanned Enforcement Specification:** `/V01_STEP_SKIPPING_AND_UNPLANNED_ENFORCEMENT.md` (Forensic trace of premature answer dumping, roadmap wiping in `finally`, 4-step generic filler fabrication, and LangGraph/OpenHands deterministic step sequencer).
> **Status:** Research, operational handbook & architectural specification only — **zero app source code has been modified**.

---

## 1. Safe Build & Verification Handbook (Operational Protocol)

This section provides the assigned agent and developers with the exact, battle-tested operational rules for building, testing, and verifying the Android codebase without breaking environment integrity, cryptographic signing, or past user compatibility.

### 1.1 Environment Constraints & Ground Facts
- **Execution Environment:** Cloud-based Android Linux build container (`x86_64`, Ubuntu-based).
- **Android SDK:** `compileSdk = 36`, `targetSdk = 36`, `minSdk = 27`.
- **Pre-Configured SDK Root:** `ANDROID_SDK_ROOT` is pre-configured in the container environment. **NEVER create or edit `local.properties`**; creating one can override container paths and break build tools.
- **No Emulator / No ADB:** There is **no Android Emulator or ADB (Android Debug Bridge)** available to the agent or in local command execution.
  - **NEVER** write or run instrumented tests in `app/src/androidTest/` that require an emulator or Espresso.
  - **ALL automated tests MUST be local JVM/Robolectric unit tests** located in `app/src/test/java/`.
- **Incremental Gradle Build:** The platform uses Gradle's incremental compilation. Running `./gradlew clean` significantly slows down subsequent compilation; avoid `clean` unless explicitly troubleshooting a corrupted build cache.
- **Shell Wrapper Pipe Quirk:** In this container, commands containing pipes (`|`) inside `run_command` shell wrappers can fail with exit code 127 (`/usr/bin/sh: 1: {command:}: not found`). Always invoke `./gradlew`, `find`, or `grep` directly without pipes.

### 1.2 The Absolute Non-Negotiables (Zero-Tolerance Rules)
Violating any of these rules breaks application deployment, keystore verification, or platform identity:

1. **Keystore & Signing Configs (CRITICAL):**
   - **NEVER modify, delete, or regenerate** `debug.keystore` or `debug.keystore.base64`.
   - **NEVER modify or remove** any `signingConfigs` (`release` and `debugConfig`) or the `signingConfig` assignments in `buildTypes` (`release` and `debug`) inside `app/build.gradle.kts`.
   - Modifying signing configurations permanently invalidates signature compatibility with past APK versions and breaks over-the-air updates.
2. **Platform Identity & Application Metadata:**
   - **NEVER remove** `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` from `majorCapabilities` in root `metadata.json`. It is strictly required by the hosting platform.
   - If the application name in `res/values/strings.xml` (`app_name`) is ever updated, `name` in `metadata.json` MUST be kept identical.
3. **Build Versions & SDK Alignment:**
   - **NEVER modify** `compileSdk`, `targetSdk`, `minSdk`, Android Gradle Plugin (AGP), or Kotlin plugin versions unless explicitly directed. They are tested as a compatible group.
4. **No Plaintext or Mock Fallbacks:**
   - **NEVER** store encryption keys, tokens, or plaintext secrets in `SharedPreferences`.
   - **NEVER** invent mock data, fake pricing, or hardcoded model availability flags (`isAlwaysAvailable = true`).

---

### 1.3 Step-by-Step Build & Verification Lifecycle

Execute verification using the official Gradle wrapper `./gradlew`.

#### A. Standard Unit Test Verification (Run Frequently)
```bash
# Run all unit and Robolectric tests with plain console output
./gradlew :app:testDebugUnitTest --console=plain
```

#### B. Targeted Test Class Verification (Fast Inner Loop)
When working on a specific subsystem, run only its dedicated test suite to get instant feedback:
```bash
# Verify Plan Mode conformance:
./gradlew :app:testDebugUnitTest --tests "com.example.PlanRoadmapManagerUpdate5ConformanceTest" --console=plain

# Verify Provider and Sync logic:
./gradlew :app:testDebugUnitTest --tests "com.example.ProviderAndSyncAuditTest" --console=plain

# Verify Reliability Sweep:
./gradlew :app:testDebugUnitTest --tests "com.example.V01ReliabilitySweepTest" --console=plain

# Verify Gemini Reliability:
./gradlew :app:testDebugUnitTest --tests "com.example.GeminiReliabilityUpgradeTest" --console=plain
```

#### C. Full Applet Compilation Verification
Before concluding any task turn, invoke the dedicated verification tool:
- Use `compile_applet` tool call. This checks compilation of all Gradle modules, Kotlin symbol processing (KSP), Room schema generation, and Jetpack Compose compiler checks.
- Do **NOT** routinely run `lint_applet` on Android unless specifically diagnosing XML/manifest lint issues (full Android Lint is very slow and redundant with `compile_applet`).

---

### 1.4 Diagnostic Handling of Pre-Existing Unit Test Failures

As recorded in Section 6 (`P16`) of `/V01_AUDIT_DISCOVERIES.md`, running the full test suite produces **35 tests, 31 passed, 4 pre-existing failures** inside `StudioFixesAndFallbacksTest.kt`:

| Failing Test | Location | Underlying Cause | Assigned Agent Rule |
|---|---|---|---|
| `theme contrast keeps clean neutral light mode...` | `StudioFixesAndFallbacksTest.kt:74` | Color contrast assert fails against legacy light theme palette | **DO NOT confuse with new regressions.** Do not delete or `@Ignore` this test. |
| `ark engine auto-upgrades three js bare specifier...` | `StudioFixesAndFallbacksTest.kt:204` | Regex expectation for legacy Three.js CDN import rewrite | Keep isolated; address in Phase 4 cleanup. |
| `ark engine strips accidental typescript...` | `StudioFixesAndFallbacksTest.kt:279` | Legacy Ark engine script tag stripping expectation | Keep isolated; address in Phase 4 cleanup. |
| `unfenced creation blocks, leaked css...` | `StudioFixesAndFallbacksTest.kt:373` | Expects legacy creation-block fence parsing | Keep isolated; address in Phase 4 cleanup. |

**Rule for the Assigned Agent:** When running `./gradlew :app:testDebugUnitTest`, verify that **zero NEW test failures are introduced**. Your changes must pass 100% of the new tests you add (e.g., `ProviderWireContractTest`, `ToolLoopAndPlanRegressionTest`, `DuskAndSecurityRegressionTest`) and keep all existing passing tests green.

---

### 1.5 Safe APK Assembly & Integrity Verification

To assemble and verify the debug APK without deploying or altering signatures:
```bash
./gradlew :app:assembleDebug --stacktrace --console=plain
```
- **Output Artifact:** `app/build/outputs/apk/debug/app-debug.apk`
- **Integrity Checks:**
  - APK file size should remain ~6.5 MB to 7.5 MB.
  - V2 Signature must remain valid (verified automatically by AGP using `debug.keystore`).
  - Room exported schemas must appear under `app/schemas/com.example.data.local.AioDatabase/13.json` once Ticket `T0.4` is applied.

---

## 2. Online Architecture Benchmark: Leading 2025/2026 Agent Harnesses vs AIO Mobile v0.1

To transform AIO Mobile from a fragile prototype into a rock-solid, production-grade mobile engineering studio, we benchmarked its internal architecture against the leading production coding and agent harnesses: **Claude Code (Anthropic)**, **Cursor Composer**, **StackBlitz Bolt.new / WebContainers**, **Vercel v0**, and **Aider / OpenHands**.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        MODERN PRODUCTION AGENT HARNESS PARADIGM                        │
│                                                                                        │
│   ┌─────────────────────┐       ┌──────────────────────┐       ┌───────────────────┐   │
│   │     BRAIN (LLM)     │ <---> │   HARNESS RUNTIME    │ <---> │  ENVIRONMENT/OS   │   │
│   │ Native Intelligence │       │ Minimalist Loop      │       │ VFS / Sandbox     │   │
│   │ Dynamic Reasoning   │       │ Prompt Cache Prefix  │       │ Real Terminal     │   │
│   │ Structured Tool_Use │       │ Permission Gates     │       │ Verified Compiler │   │
│   └─────────────────────┘       └──────────────────────┘       └───────────────────┘   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

### 2.1 Deep Comparative Breakdown

#### 1. Claude Code (Anthropic 2025/2026)
- **Architectural Philosophy ("Strip It Down"):** Anthropic's central architectural design for Claude Code is decoupling the Brain from the Hands. Instead of constructing giant, brittle, multi-tiered decision trees or hardcoded flowcharts, Claude Code uses a minimalist, single-threaded REPL harness that lets the frontier model reason dynamically.
- **Generalized Primitives over Complex Tool Proliferation:** Claude Code exposes a minimal set of clean primitives: `Bash` (run commands, tests, git), `File View/Edit` (read, write, str_replace), and `Search` (`Grep`, `Glob`).
- **Strict Turn Alternation:** 
  $$\text{User} \longrightarrow \text{Assistant (with tool\_use)} \longrightarrow \text{User (with tool\_result)} \longrightarrow \text{Assistant}$$
  Every tool result is appended with its cryptographic `tool_use_id` and explicit `is_error: true/false`.
- **Prompt Caching Discipline:** The system prompt, tool definitions, and repository guide (`CLAUDE.md`) are placed at the static prefix with `"cache_control": {"type": "ephemeral"}`. Dynamic user messages never invalidate the cached prefix.
- **Where AIO Mobile v0.1 Diverges:**
  - AIO Mobile attempts to micromanage the model with 48,000 characters of hardcoded, contradictory prompt rules (`PromptInjectionBuilder.kt`).
  - AIO Mobile flattens structured tool calls on round 2+ into fake XML strings (`"Executing verified workspace step N..."`), destroying native `tool_use`/`tool_result` correlation, `thoughtSignature`, and prompt cache boundaries (`PR1`).

#### 2. Cursor Composer
- **Multi-File Staging & Transactional Diffs:** Cursor Composer does not edit files directly on disk in an uncoordinated manner. It creates transactional edits across multiple files in a virtual workspace layer, rendering clear multi-file diffs (green/red additions and deletions) before committing.
- **The Fast Apply Engine:** Because standard LLMs hallucinate line numbers in unified diffs on large files, Cursor utilizes specialized fast-apply decoding models trained specifically for structured block swaps conditioned on original text.
- **The Closed Linter / Compiler Loop:** Cursor's most powerful feature is feeding compiler errors, linter diagnostics, and missing import warnings directly back into the agent context as an immediate self-correction prompt:
  $$\text{Model Edit} \longrightarrow \text{Apply Diff} \longrightarrow \text{Linter/Compiler Check} \longrightarrow \text{Feedback Errors} \longrightarrow \text{Auto-Repair}$$
- **The "Editing Loop Trap" Defense:** Cursor explicitly guards against circular loops where an agent flips between applying and reverting the same broken patch.
- **Where AIO Mobile v0.1 Diverges:**
  - `DuskProjectCompiler` is not a compiler; it is a rudimentary regex and brace-counter (`C4`/`DT4`) that fails on valid Kotlin string interpolations.
  - AIO Mobile's `AioPatchEngine` commits partially, silently drops disk write failures, and falls back to matching files across *all* projects (`DT3`), corrupting Project A when Project B is edited.
  - AIO Mobile's watchdog kills active multi-file builds at an arbitrary 25 calls (`H1`), mistaking productive progress for a stuck loop.

#### 3. StackBlitz Bolt.new & WebContainers
- **In-Browser Sandboxed OS:** Bolt.new runs a full Node.js environment natively inside the browser via WebContainers (WebAssembly-based OS). It spins up a Vite/Node development server in the browser tab, piping live Hot Module Replacement (HMR) directly into an iframe.
- **Real Package Management & Self-Healing:** The agent executes real `npm install` inside the container. When runtime errors occur in the preview, the stack trace is captured and injected back into the agent loop for automated self-healing.
- **Where AIO Mobile v0.1 Diverges:**
  - AIO Mobile's `DuskDependencyFetcher` downloads `.tgz` packages into a dead cache directory (`DT5`) that is never passed to the VFS, compiler, or WebView.
  - `GameWindowActivity` runs a raw Android WebView with permissive CORS (`*`), disables file access security, and passes unisolated project slugs (`SEC2`/`WV1`), creating cross-project data leakage risks.

#### 4. Aider & OpenHands (SWE-bench Industry Leaders)
- **Repository Map via AST Graph:** Aider maintains a dense repository map using Tree-Sitter AST tags (classes, methods, signatures) ranked by PageRank over the dependency graph. This gives the model global context without blowing up the token budget.
- **Strict Architect / Editor Split:** High-reasoning models plan the change; fast, focused models or specialized diff formats apply the edit.
- **Atomic Commit-per-Tool Discipline:** Every successful tool modification creates an immediate atomic git commit. If a step fails verification, the harness rolls back cleanly to the exact prior commit with zero desynchronization.
- **Where AIO Mobile v0.1 Diverges:**
  - `dusk rollback` bypasses `AioPatchEngine.rollbackFile()`, writes directly to disk, and desynchronizes Room and the VFS (`DT2`).
  - A single 6,545-line file (`ChatViewModel.kt`) handles UI, routing, streaming, tool loops, consent, and database persistence, creating massive coupling and unhandled failure branches (`U4`).

---

### 2.2 Direct Architectural Comparison Matrix

| Architectural Dimension | State of the Art (Claude Code, Cursor, Bolt.new, Aider) | AIO Mobile v0.1 Today | Target v0.1.x Architecture (Post-Fix) |
|---|---|---|---|
| **Harness Loop** | Single-threaded, deterministic REPL loop; decoupled Brain vs Hands. | Monolithic 6,545-line `ChatViewModel` mixing UI, prompt injection, and tool loop. | Decoupled `ToolLoopRunner` with strict turn alternation and typed event bus. |
| **Tool Execution** | Minimalist primitive tools (Read, Write, Search, Bash); explicit permissions. | 35+ specialized tools; mutating and shell tools execute inside `executeReadTool` (`DT1`). | Side-effect-free `executeReadTool`; all mutations in guarded `executeWriteOrExternalTool`. |
| **Tool Protocol Wire** | Native `tool_use`/`tool_result` with IDs, `thoughtSignature`, and `thinking` preservation. | Flattens tool calls to raw XML on round 2+ (`PR1`); strips schemas on Web Session (`C2`). | Full `ChatTurn` protocol preservation matching Gemini, Anthropic, and OpenAI 2026 specs. |
| **Multi-File Edits** | Transactional VFS staging; structured block swaps; atomic git checkpoint per edit. | In-memory VFS with silent disk write drops (`DT3`); cross-project file overwrites (`DB1`). | Project-scoped `(projectId, path)` Room composite PKs; verified atomic rollback engine. |
| **Verification Loop** | Real compiler/linter/runtime stack traces fed back into context for self-healing. | Rudimentary delimiter counter (`C4`); false `preview_verify` clean reports on timeout (`H3`). | Robust Kotlin/JS lexer; explicit `runtime_verified=false` on WebView inspection timeouts. |
| **Context Management** | Stable prefix prompt caching (`CLAUDE.md`); sliding-window tool compaction. | Drops history to last 4 turns on tool round 1 (`PF10`); unbounded tool context growth (`C3`). | Single-pass `ContextManager`; cache-stable prefix; per-tool output truncation. |
| **Sandbox & Security** | WebAssembly / Container isolation; authenticated daemon ports; origin isolation. | Unauthenticated Codespace daemon on public port 8765 (`SEC1`); CORS `*` in WebView (`WV1`). | Bearer token auth (`hmac.compare_digest`); origin-restricted WebView (`https://p-<slug>.aio.local`). |
| **Intent Routing** | Clear separation between conversation, single-turn query, and multi-file project. | Every casual chat prompt pays 48,000-char coding overhead and runs tool checks (`S3`/`S5`). | Explicit `TurnIntent` router: casual chat stays fast and clean; coding tools load on demand. |

---

## 3. Deep User Persona Impact Analysis: Why v0.1 Feels Unusable Today

To understand why the application feels frustrating and broken today, we traced the exact end-to-end journey for three distinct user personas.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                              USER PERSONA REALITY CHECK                                │
│                                                                                        │
│   ┌────────────────────────┐  ┌─────────────────────────┐  ┌────────────────────────┐  │
│   │   PERSONA A: DEV       │  │   PERSONA B: CREATOR    │  │   PERSONA C: CASUAL    │  │
│   │ Multi-file app builds  │  │ Interactive Web/Games   │  │ Everyday chat & story  │  │
│   │ Real tests & CI builds │  │ Media & Plan proposals  │  │ Quick music & advice   │  │
│   │                        │  │                         │  │                        │  │
│   │ TODAY: Tool poisoning  │  │ TODAY: Stuck Plan card  │  │ TODAY: Wiped prompts   │  │
│   │ False compiler errors  │  │ Software WebGL black-out│  │ Regex hijacking        │  │
│   │ Duplicate failed CI    │  │ Plan approval sabotage  │  │ Fake 'Creating Art'    │  │
│   └────────────────────────┘  └─────────────────────────┘  └────────────────────────┘  │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

### 3.1 Persona A: The Android & Systems Developer (The Power User / Author)

* **Who they are:** A developer building real multi-file Android, Kotlin, or backend applications directly from their phone or connected tablet.
* **Their typical journey:**
  1. The user asks: *"Scaffold an Android Clean Architecture app with a Room database, repository, ViewModel, and 3 Compose screens."*
  2. The model reasons well and emits 10 file write calls in its first turn.
  3. The user expects all 10 files to be created and verified.
* **What ACTUALLY happens to them today:**
  - **Tool Poisoning (`C1`):** The app executes the first 6 files. Files 7 through 10 are **silently dropped** by `.take(6)`. Even worse, their signatures are eagerly added to `executedToolSignatures`, so when the model notices missing files next round and retries, the app treats them as duplicates and ignores them. The project is left half-scaffolded.
  - **False Compiler Errors (`C4`):** When the developer writes standard Kotlin string interpolations like `"user=${map["name"] ?: "anon"}"` or multi-line `"""` strings, `DuskProjectCompiler` falsely screams `ERROR: Unclosed '"' string literal` and aborts.
  - **Watchdog Execution Ceiling (`H1`):** As the developer asks the agent to fix the remaining files and run tests, the 25-call loop watchdog fires and terminates the build with `DEFAULT_MAX_TOOL_CALLS_PER_TURN = 25`, destroying the session.
  - **Broken Cloud CI (`C5` / `CI1`):** When they trigger a cloud APK build, the app pushes to git (firing GitHub Actions Run #1) and immediately dispatches a manual workflow (firing Run #2). The build finishes green even when 0 APKs are produced (`if-no-files-found: warn`), and `dusk_build_apk` never downloads the APK to the phone anyway.
  - **Severe Security Vulnerability (`SEC1`):** If they connect their GitHub Codespace, the background daemon port 8765 is left wide open with zero authentication, allowing anyone to execute arbitrary bash commands in their cloud workspace.
* **User Verdict:** **"Completely unusable for real engineering."** The developer feels betrayed because the model seems smart, but the execution harness constantly drops files, reports fake errors, and breaks builds.

---

### 3.2 Persona B: The Professional Creator / Prototyper / Freelancer

* **Who they are:** A web designer, creative technologist, or product manager prototyping interactive HTML5/WebGL games, interactive tools, audio clips, and structured project plans.
* **Their typical journey:**
  1. The user asks: *"Plan an interactive 3D solar system simulation using Three.js with audio and realistic planet orbits."*
  2. They review the plan, approve it, and test the interactive preview.
* **What ACTUALLY happens to them today:**
  - **The Permanent Sticky Plan Card (`P1` / `U-PLAN1`):** A massive `PlanProposalCard` pops up above the composer. When the user taps the **Dismiss (X)** button, **nothing happens** because `onDismissPlanProposal` was left unwired in `AioAppShell.kt`. The card stays glued to the bottom of the screen, consuming 60% of the display and hiding the mode chips (`Plan`, `Deep think`, `Web search`).
  - **Plan Approval Sabotage (`P2`):** When the user taps **Proceed** on Gemini Web Session, the app literally appends: `"(use markdown code blocks or ```aio deliverables; do not emit raw XML tool calls)"`. The model obeys and dumps a broken single-file HTML block into chat, refusing to call workspace tools!
  - **Blank Screen on 3D / WebGL (`DT7`):** When the user opens the preview, `OffscreenCreationInspector` inspects it using `View.LAYER_TYPE_SOFTWARE`. WebGL fails to render in software mode, causing the inspector to falsely report a blank canvas bug on valid 3D code.
  - **Silent Creative Substitution (`CR1`):** When the user requests a custom background image or game music track:
    - Image requests silently hit third-party **Pollinations.ai** rather than Gemini.
    - Music requests run a hardcoded local procedural PCM oscillator (`AioSongSynthesizer`), not AI music generation.
    - Voice requests silently run on-device Android TTS while claiming to use a Gemini cloud voice in metadata.
  - **Cross-Project File Corruption (`DB1`):** If the user creates Project B, its `src/index.html` silently overwrites Project A's `src/index.html` in Room's `file_cache` table because primary keys were single-column (`path` alone).
* **User Verdict:** **"Obstructive and untrustworthy."** The creator cannot see their chat box because of the stuck plan card, and the generated media and previews are misleading or visually broken.

---

### 3.3 Persona C: The Casual / Everyday Consumer

* **Who they are:** A regular user who opened the app on a bad day just wanting to ask a question, brainstorm a personal issue, write a creative story, get advice, or use voice commands.
* **Their typical journey:**
  1. The user types: *"Hey, I'm having a rough day. Can you help me brainstorm a short story about a lighthouse keeper who finds a mysterious radio signal?"*
* **What ACTUALLY happens to them today:**
  - **Wiped Prompt on Permissions (`S1`):** If a storage dialog or permission prompt appears and the user taps "Cancel" or backs out, their entire carefully typed prompt is instantly wiped from the composer.
  - **Regex Hijacking (`S2`):** If their prompt contains the words `"play music"`, `"flashlight"`, or `"check storage"` anywhere (e.g. *"Write a story where two characters play music by the campfire"*), `DeviceIntentRouter`'s unanchored regex intercepts the prompt locally and toggles Android media playback instead of answering the user!
  - **Enormous System Prompt Overhead (`S3` / `S5`):** Even on a simple greeting or story prompt, AIO Mobile loads Dusk coding instructions, single-file HTML rules, and repo indexes into the prompt, slowing down inference, increasing latency, and burning tokens.
  - **The Fake "Creating Artwork" Card (`S6`):** If the user's prompt or status text contains the letters `"art"` (e.g. words like `"start"`, `"article"`, `"smart"`, `"part"`), `ChatScreen.kt:1784` triggers an image-generation draft card with a spinning indicator saying `"Creating Artwork"` for a pure text conversation!
  - **Disabled Google Search (`PR3`):** If the user asks a real-world question with the search chip enabled, native Gemini Google Search Grounding is silently skipped because tool schemas are passed on every turn and the adapter treats tools and search as mutually exclusive.
* **User Verdict:** **"Cluttered, confusing, and intimidating."** A casual user encountering stuck technical cards, false artwork spinners, and hijacked prompts quickly abandons the app.

---

## 4. Multi-Dimensional Prioritization & Ranked Action Roadmap

To ensure the engineering team solves the most damaging defects first, every ticket from `/V01_FIX_BLUEPRINT.md` is ranked below using the **ICE Framework** (Impact on User Experience, Confidence in Fix, Ease of Implementation) and prioritized by user relief.

```
       HIGH IMPACT
            ▲
            │   [T1.5 Unstick Plan UI]    [T0.1 Fix RCE Auth]
            │   [T1.1 Fix Tool Poison]    [T1.8 Fix Wiped Composer]
            │   [T1.6 Fix Plan Sabotage]  [T0.2 WebView Lockdown]
            │   [T0.4 Room PK Migration]  [T1.2 Surface Errors]
            │
            │   [T3.1 Kotlin Lexer]       [T2.2 Gemini thoughtSig]
            │   [T0.5 Split Mutating]     [T2.5 Web Session Wire]
            │   [T3.5 Fix Android CI]     [T1.9 Intent Router]
            │
            │   [T3.8 Honest Media]       [T4.1 Wire Summary Sheet]
            │   [T3.2 Rollback VFS]       [T4.2 Foreground Service]
            │
            └───────────────────────────────────────────────────► HIGH EASE
```

---

### 4.1 Master Prioritization Matrix

| Rank | Ticket | Core Defect | Primary Persona Relieved | ICE Score | Why It Must Be Done in This Order |
|---|---|---|---|---|---|
| **#1** | **`T1.5`** | Unstick Plan Card (`X` button & composer dock) | **All (Developer, Creator, Casual)** | **9.8** | Most visible flagship visual defect. Completely unblocks the composer UI. |
| **#2** | **`T0.1`** | Codespace Daemon Bearer Auth (`SEC1`) | **Developer / Power User** | **9.7** | Critical remote code execution vulnerability on public port 8765. Zero tolerance. |
| **#3** | **`T1.1`** | Fix Tool Call #7+ Poisoning (`C1`) | **Developer & Creator** | **9.6** | Primary cause of broken multi-file project scaffolding and missing code files. |
| **#4** | **`T1.8`** | Post-Send Composer Preservation & Anchored Regex (`S1`, `S2`) | **All Users (Casual, Dev, Creator)** | **9.5** | Prevents prompt data loss and stops regexes from hijacking ordinary prompts. |
| **#5** | **`T1.6`** | Fix `proceedWithPlan()` Sabotage & Plan Leakage (`P2`–`P7`) | **Creator & Developer** | **9.4** | Stops the app from telling the model to stop calling tools upon plan approval. |
| **#6** | **`T0.4`** | Room `MIGRATION_12_13` Composite PKs (`DB1`) | **Developer & Creator** | **9.2** | Stops Project B from silently overwriting Project A's files in SQLite database. |
| **#7** | **`T1.2`** | Bounded Tool-Loop Context & Surface Mid-Loop Errors (`C3`) | **Developer & Creator** | **9.1** | Stops hidden mid-run failures from being falsely presented as successful completions. |
| **#8** | **`T0.2`** | WebView Isolation, Origin CORS & Permission Lockdown (`SEC2`) | **Developer & Creator** | **9.0** | Eliminates cross-project file theft in WebView and locks down camera/mic grants. |
| **#9** | **`T0.5`** | Split Mutating Tools Out of `executeReadTool` (`DT1`, `PF9`) | **Developer & Creator** | **8.9** | Ensures writes, patches, and shell commands undergo proper security guards. |
| **#10** | **`T3.1`** | Fix `DuskProjectCompiler` Kotlin/JS Lexer (`C4`) | **Developer** | **8.8** | Stops false syntax errors on valid Kotlin string interpolations and raw strings. |
| **#11** | **`T1.9`** | Intent Router & Eliminate `"Creating Artwork"` False Positive (`S3`–`S6`) | **Casual & Creator** | **8.7** | Strips heavy coding prompts from casual chat and kills the fake artwork card. |
| **#12** | **`T2.2`** | Gemini API Conformance (`thoughtSignature`, Search + Tools) (`C6`, `PR3`–`PR5`) | **Developer & Creator** | **8.6** | Satisfies Gemini 3+ function calling requirements and unblocks Google Search. |
| **#13** | **`T2.5`** | Gemini Web Session Schemas, Context & Wire Fixes (`C2`, `PR2`, `PF7`) | **Developer & Creator** | **8.5** | Provides real parameter schemas to Gemini Web and stops promoting timeouts to Done. |
| **#14** | **`T3.5`** | Fix Android CI Workflow, Duplicate Triggers & APK Download (`C5`, `CI1`) | **Developer** | **8.4** | Makes cloud APK builds functional, single-dispatch, and downloads the output `.apk`. |
| **#15** | **`T1.3`** | Split Watchdog Budget (Progress vs Stuck-Loop) (`H1`) | **Developer** | **8.3** | Allows legitimate 50+ step multi-file project builds without arbitrary termination. |
| **#16** | **`T2.3`** | OpenRouter & OpenAI-Compatible Spec Conformance (`PR6`, `PF8`) | **Developer (BYOK)** | **8.2** | Supports `stream_options`, tool-call fragments by index, and reasoning details. |
| **#17** | **`T2.4`** | Anthropic Messages API Conformance & Prompt Caching (`PR7`) | **Developer (BYOK)** | **8.2** | Preserves `thinking` blocks, cryptographic signatures, and turn alternation. |
| **#18** | **`T0.3`** | Remove Plaintext AES Key Fallback & Complete Sign-Out (`SEC3`) | **All Users** | **8.1** | Purges insecure fallback keys and ensures full credential cleanup on sign-out. |
| **#19** | **`T0.6`** | `LocalMediaStreamingProxy` Security & Range Fix (`SEC4`, `H5`) | **Creator & Casual** | **8.0** | Fixes persistent audio/video playback and RFC 7233 range requests. |
| **#20** | **`T3.7`** | Truthful `preview_verify` & Hardware WebGL Inspection (`H3`, `DT7`) | **Creator (Games/3D)** | **7.9** | Prevents false blank-screen bug reports on Three.js/WebGL scenes. |
| **#21** | **`T3.8`** | Honest Creative Media Labeling & Memory Hygiene (`CR1`, `MEM1`) | **Creator & Casual** | **7.8** | Eliminates silent third-party API swapping and stops casual chat memory pollution. |
| **#22** | **`T3.3`** | Add Transactional `delete_file` & `move_file` Tools (`H2`) | **Developer** | **7.7** | Gives the agent safe, auditable primitives for file deletion and renaming. |
| **#23** | **`T3.4`** | Fix `DuskDependencyFetcher` Redirect Bypass (`DT5`) | **Developer** | **7.6** | Secures package downloads against un-allowlisted HTTP redirects. |
| **#24** | **`T3.2`** | Fix `dusk rollback` & Patch Engine Project Scoping (`DT2`, `DT3`) | **Developer** | **7.5** | Keeps disk, VFS, and Room synchronized during file rollbacks. |
| **#25** | **`T4.1`–`T4.5`** | Wire Orphans, Foreground Service & Regression Tests (`U1`–`U5`) | **All Users** | **7.4** | Wires `WorkSummarySheet`, background worker resilience, and full test suite. |

---

### 4.2 The 4 Action Tiers (Execution Blueprint)

#### Tier 1: Emergency Relief (Unstick the UI & Prevent Immediate Failures)
* **Goal:** Fix the defects that ruin the user experience on turn 1 regardless of what they ask for.
* **Tickets:** `T1.5` (Unstick Plan UI), `T0.1` (Codespace Auth), `T1.1` (Tool Poisoning), `T1.8` (Composer & Regex), `T1.6` (Plan Sabotage).
* **Immediate Result:** The user can dismiss the Plan Card, prompts are never lost, casual queries don't get hijacked, and the model doesn't drop files #7+.

#### Tier 2: Developer & Builder Core (Reliable Multi-File Engineering)
* **Goal:** Provide a dependable, self-healing loop for multi-file coding and project generation matching Cursor and Claude Code.
* **Tickets:** `T0.4` (Room Composite PKs), `T1.2` (Surface Errors), `T0.2` (WebView Security), `T0.5` (Split Mutating Tools), `T3.1` (Kotlin Lexer), `T1.3` (Watchdog Budget), `T3.5` (Android CI & APK Download).
* **Immediate Result:** Complex Android and web apps compile cleanly, database records don't collide across projects, and cloud APKs build and download reliably.

#### Tier 3: Wire Protocol, Truthfulness & Multi-Model Stability
* **Goal:** Conform strictly to modern 2026 model provider specifications and eliminate misleading UI claims.
* **Tickets:** `T2.1`–`T2.5` (Gemini `thoughtSignature`, Anthropic `thinking`, OpenRouter `reasoning_details`, Web Session Schemas), `T0.3` (Crypto Fallback Purge), `T0.6` (Media Proxy), `T3.7` (WebGL Preview), `T3.8` (Honest Media Engines).
* **Immediate Result:** Google Search Grounding works, Web Session models receive real schemas, timeouts aren't faked as Done, and media tools report their real providers.

#### Tier 4: Polish, Orphan Wiring & Modular Harness Architecture
* **Goal:** Clean up architectural debt and wire pre-built features that were left orphaned.
* **Tickets:** `T1.9` (Intent Router), `T3.2` (Patch Rollback), `T3.3` (Delete/Move Tools), `T3.4` (Dependency Fetcher), `T4.1` (Wire `WorkSummarySheet`), `T4.2` (Foreground Service), `T4.3` (Crash Recovery), `T4.5` (Automated Contract Tests).
* **Immediate Result:** The app operates as a mature, responsive, modular AI studio with full visibility into background steps, files, checks, and thinking traces.

---

## 5. Summary Instructions for the Assigned Agent

1. **Keep this file (`/V01_SAFE_BUILD_AND_ARCHITECTURE_BENCHMARK.md`) and `/V01_FIX_BLUEPRINT.md` as your strict guides.**
2. Follow the ticket execution order in `V01_FIX_BLUEPRINT.md` Section 1, starting with Phase 0 (`T0.1`).
3. After every ticket, run:
   ```bash
   ./gradlew :app:testDebugUnitTest --console=plain
   ```
   Confirm your new tests pass and no regressions are introduced against the 31 passing baseline tests.
4. Once all tickets are complete, run the sign-off checklist in Section 8 of `/V01_FIX_BLUEPRINT.md` to certify that AIO Mobile v0.1.x is mature, reliable, and ready for all user personas.
