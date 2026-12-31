# AIO Mobile v0.1.0 — Engineering Fix Blueprint (Agent Handoff Specification)

> **Purpose:** Complete, zero-ambiguity execution handbook for a junior/assigned coding agent to fix every verified bug, security vulnerability, protocol defect, and UX flaw cataloged in `/V01_AUDIT_DISCOVERIES.md`.
> **Status:** Research & specification only — **zero app source code has been modified**.
> **Target Project:** `com.aistudio.aiomobile.vxqrtn` (`minSdk = 27`, `targetSdk = 36`, `compileSdk = 36`, baseline APK `v0.1.0` / `versionCode = 11`).
> **Companion Audit:** `/V01_AUDIT_DISCOVERIES.md` (741 lines, Sections 1–14).
> **Safe Build & Architecture Benchmark:** `/V01_SAFE_BUILD_AND_ARCHITECTURE_BENCHMARK.md` (Safe build protocol, Claude Code/Cursor/Bolt architecture benchmark, and user persona ranking).
> **UI Cleanliness & UX Specification:** `/V01_UI_CLEANLINESS_AND_UX_SPECIFICATION.md` (Chat, menus, voice call VC, 5-tier creation categorization, and 5-stage creation lifecycle).
> **Planning Conflicts & Canonical Architecture:** `/V01_PLANNING_CONFLICTS_AND_CANONICAL_ARCHITECTURE.md` (Deep trace of the 7 planning conflicts, dual-end prompt contradictions, and Devin/Cursor-grade state machine).
> **Step-Skipping & Unplanned Enforcement Specification:** `/V01_STEP_SKIPPING_AND_UNPLANNED_ENFORCEMENT.md` (Forensic trace of premature answer dumping, roadmap wiping in `finally`, 4-step generic filler fabrication, and LangGraph/OpenHands deterministic step sequencer).

---

## 0. Mandatory Ground Rules (Read Before Touching Any File)

1. **One ticket at a time, in exact order (Phase 0 -> Phase 4).** Do not batch unrelated phases into one giant edit. Verify each ticket compiles and passes its tests before starting the next.
2. **Files you must NEVER modify or create:**
   - Do **NOT** modify `debug.keystore`, `debug.keystore.base64`, `signingConfigs`, or `signingConfig` assignments in `buildTypes` in `app/build.gradle.kts`.
   - Do **NOT** create or edit `local.properties`.
   - Do **NOT** remove `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` from `metadata.json`.
   - Do **NOT** change `compileSdk`, `targetSdk`, `minSdk`, AGP, or Kotlin plugin versions.
   - Do **NOT** run `./gradlew clean` unless explicitly required as a last resort.
   - Do **NOT** run `adb` or write `androidTest/` Espresso tests (there is no emulator/ADB in this container — use local JVM/Robolectric tests under `app/src/test/`).
3. **Zero silent fallbacks / zero mock infrastructure:**
   - Never add plaintext crypto fallbacks.
   - Never invent hardcoded model catalogs, fake prices, or `isAlwaysAvailable = true` flags.
   - Never return `success = true` when a tool call, JSON parse, network call, CI run, disk write, or WebView inspection failed or was skipped.
   - Never silently swap Gemini cloud media gen for Pollinations.ai or on-device TTS without explicit user opt-in and honest UI/metadata labeling.
4. **Standard verification command (JVM unit tests):**
   ```bash
   ./gradlew :app:testDebugUnitTest --console=plain
   ```
   To run a single test class:
   ```bash
   ./gradlew :app:testDebugUnitTest --tests "com.example.YourTestClass" --console=plain
   ```
5. **Known pre-existing test failures (DO NOT confuse with your regressions):**
   From the verified baseline (`V01_AUDIT_DISCOVERIES.md` P16, 35 tests run, 31 pass, 4 pre-existing failures in `StudioFixesAndFallbacksTest`):
   - `StudioFixesAndFallbacksTest.kt:74` (`theme contrast keeps clean neutral light mode without pink wash and deep obsidian dark mode`)
   - `StudioFixesAndFallbacksTest.kt:204` (`ark engine auto-upgrades three js bare specifier and promotes classic script to es module`)
   - `StudioFixesAndFallbacksTest.kt:279` (`ark engine strips accidental typescript and rewrites bare three import even when minified`)
   - `StudioFixesAndFallbacksTest.kt:373` (`unfenced creation blocks, leaked css, and prompt heading leaks are handled cleanly`)
   Do **NOT** delete or `@Ignore` those tests. Fix them only as a dedicated cleanup ticket after Phase 4, or leave them tracked separately if out of scope.
6. **Shell safety note:** On this container, avoid piping (`|`) inside shell wrappers if `sh` fails with exit 127; invoke `./gradlew` or `grep` directly.
7. **Always keep existing tests compiling:** When extending shared data classes like `ChatTurn` or DAOs, prefer backwards-compatible default parameter values during intermediate tickets so all 29 existing test files stay green.

---

## 1. Execution Order & Defect Coverage Matrix

Execute strictly top-to-bottom. Each row maps every audit ID from `/V01_AUDIT_DISCOVERIES.md` to its ticket.

| Phase | Ticket | Title | Covers Audit IDs | Primary Files |
|---|---|---|---|---|
| **0** | `T0.1` | Codespace Daemon Bearer Auth (RCE fix) | `SEC1` | `WorkspaceTemplates.kt`, `CodespaceWorkspaceManager.kt` |
| **0** | `T0.2` | WebView Isolation, CORS & Permission Lockdown | `SEC2`, `WV1` | `GameWindowActivity.kt`, `ProjectWebViewLoader.kt` |
| **0** | `T0.3` | Remove Plaintext Key Fallback & Complete Sign-Out Wipe | `SEC3` | `WebSessionVault.kt`, `GoogleAuthHelper.kt` |
| **0** | `T0.4` | Room `MIGRATION_12_13` Composite Primary Keys | `DB1` | `Entities.kt`, `Daos.kt`, `AioDatabase.kt`, `ProjectFileCacheRepository.kt` |
| **0** | `T0.5` | Split Mutating Tools Out of `executeReadTool` & Strict Arg Parsing | `DT1`, `PF9` | `AioToolExecutor.kt`, `AioToolRegistry.kt` |
| **0** | `T0.6` | `LocalMediaStreamingProxy` Security, Range & Persistence Fix | `SEC4`, `H5` | `LocalMediaStreamingProxy.kt`, `GoogleAuthHelper.kt` |
| **1** | `T1.1` | Fix Tool-Call `.take(6)` Poisoning | `C1`, `PF11` | `ChatViewModel.kt` |
| **1** | `T1.2` | Bounded Tool-Loop Context + Surface Mid-Loop Errors | `C3`, `PF10`, `PF12` | `ChatViewModel.kt` |
| **1** | `T1.3` | Split Watchdog Budget (Progress vs Stuck-Loop) | `H1` | `CrashRecoveryCoordinator.kt`, `ChatViewModel.kt` |
| **1** | `T1.4` | Unified Post-Tool Result Recorder | `H4` | `ChatViewModel.kt` |
| **1** | `T1.5` | Fix Dead Plan Dismiss Button & Sticky Plan Card UI | `P1`, `U-PLAN1`, `P15` | `AioAppShell.kt`, `ChatScreen.kt`, `ChatViewModel.kt` |
| **1** | `T1.6` | Fix `proceedWithPlan()` Sabotage & Plan Leakage | `P2`, `P3`, `P4`, `P5`, `P6`, `P7`, `P9` | `ChatViewModel.kt` |
| **1** | `T1.7` | Fix `PlanRoadmapManager` Guards, Escaping, Persistence & `Mutex` | `P8`, `P11`, `P12`, `P13`, `P14`, `H6` | `PlanRoadmapManager.kt`, `AioToolExecutor.kt`, `AioLocalShellEngine.kt` |
| **1** | `T1.8` | Post-Send Composer Preservation & Anchored `DeviceIntentRouter` | `S1`, `S2` | `ChatScreen.kt`, `ChatViewModel.kt`, `DeviceIntentRouter.kt` |
| **1** | `T1.9` | Explicit `TurnIntent` Router & Eliminate `"Creating Artwork"` False Positive | `S3`, `S4`, `S5`, `S6` | `ChatViewModel.kt`, `PromptInjectionBuilder.kt`, `ChatScreen.kt` |
| **2** | `T2.1` | Typed Provider Contract & Backwards-Compatible `ChatTurn` Extension | `PR1` | `ProviderModels.kt`, `ChatViewModel.kt` |
| **2** | `T2.2` | Gemini API Adapter (`thoughtSignature`, Search + Tools, Live Discovery) | `C6`, `MR1`, `PR3`, `PR4`, `PR5` | `GeminiFirebaseAdapter.kt`, `AioModelCapabilityRouter.kt`, `ProviderModels.kt` |
| **2** | `T2.3` | OpenRouter & OpenAI-Compatible Streaming Spec Conformance | `PR6`, `PF8` | `OpenRouterAdapter.kt`, `OpenAiCompatibleAdapter.kt` |
| **2** | `T2.4` | Anthropic Messages API Spec Conformance & Prompt Caching | `PR7`, `PF1`, `PF8` | `OpenAiCompatibleAdapter.kt` |
| **2** | `T2.5` | Gemini Web Session Contract, Context, Binding Hygiene & Wire Fixes | `C2`, `PR2`, `PF5`, `PF6`, `PF7` | `UnifiedGeminiProviderAdapter.kt`, `WebSessionGeminiClient.kt`, `FramedStreamParser.kt`, `GeminiProtocolConstants.kt`, `BootstrapParser.kt` |
| **2** | `T2.6` | Single-Pass `ContextManager` + Coherent Failover Policy | `PF1`, `PF2`, `PF3`, `PF4` | `ConversationContextCompactor.kt`, `ChatViewModel.kt` |
| **3** | `T3.1` | Fix `DuskProjectCompiler` Kotlin/JS Lexer & Persist Retry Counts | `C4`, `DT4` | `DuskProjectCompiler.kt` |
| **3** | `T3.2` | Fix `dusk rollback`, `AioPatchEngine` Silent Drift & Project Scoping | `DT2`, `DT3` | `AioLocalShellEngine.kt`, `AioPatchEngine.kt` |
| **3** | `T3.3` | Add Transactional `delete_file` & `move_file` Tools | `H2` | `AioToolRegistry.kt`, `AioToolExecutor.kt`, `PlanRoadmapManager.kt` |
| **3** | `T3.4` | Fix `DuskDependencyFetcher` Redirect Bypass & Dead Cache | `DT5` | `DuskDependencyFetcher.kt`, `DuskBackgroundBuildManager.kt` |
| **3** | `T3.5` | Fix Android CI Workflow, Duplicate Triggers, Stale Run ID & APK Download | `C5`, `CI1` | `WorkspaceTemplates.kt`, `AioToolExecutor.kt`, `AioSandboxVfs.kt` |
| **3** | `T3.6` | Fix `OffloadSyncWorker` Retry & Canonical Workspace ID | `CI2` | `OffloadSyncWorker.kt` |
| **3** | `T3.7` | Truthful `preview_verify`, `OffscreenCreationInspector` & APK Builder | `H3`, `DT6`, `DT7` | `AioToolExecutor.kt`, `OffscreenCreationInspector.kt`, `AioApkBuilderAndSigner.kt` |
| **3** | `T3.8` | Honest Creative Media Labeling & Clean Automatic Memory Capture | `CR1`, `MEM1` | `AioToolExecutor.kt`, `WorkspacePreferenceMemorySynthesizer.kt`, `DreamingConsolidationWorker.kt` |
| **4** | `T4.1` | Wire Orphaned `WorkSummarySheet` | `U1` | `ChatScreen.kt`, `WorkSummarySheet.kt` |
| **4** | `T4.2` | Start `GeminiForegroundTurnService` for Active Long Builds | `U2` | `ChatViewModel.kt`, `GeminiForegroundTurnService.kt` |
| **4** | `T4.3` | Invoke `CrashRecoveryCoordinator.findInterruptedRuns()` on Launch | `U3` | `MainActivity.kt` / `ChatViewModel.kt`, `AioAppShell.kt` |
| **4** | `T4.4` | Remove Unreachable Branch & Compiler Warning Cleanup | `U4`, `U5` | `ChatViewModel.kt`, `GeminiFirebaseAdapter.kt`, `WebViewBridgeSecurity.kt`, `AioLocalShellEngine.kt` |
| **4** | `T4.5` | Automated Contract & Regression Test Suite | `P16` | `app/src/test/java/com/example/*` |

---

## 2. Phase 0 — Security & Data-Loss Blockers (Do First)

### Ticket `T0.1` — Codespace Daemon Bearer Auth (`SEC1`)
- **Severity:** CRITICAL (Remote Code Execution on public forwarded port `8765`)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/engine/WorkspaceTemplates.kt` (`SERVER_PY`, lines `750–870`)
  2. `app/src/main/java/com/example/engine/CodespaceWorkspaceManager.kt` (around daemon client HTTP requests & setup instructions, lines `952`, `965–970`, `1143–1148`)
- **Root cause:** `SERVER_PY` exposes `/files/read`, `/files/write`, `/run` (`bash -lc` and `python -c`), `/tasks`, `/tasks/{id}/delta`, `/tasks/{id}/screenshot/{name}`, and `/tasks/{id}/artifact` with **zero authentication**, and `CodespaceWorkspaceManager` sends no `Authorization` header.
- **Exact fix (`WorkspaceTemplates.kt` — `SERVER_PY`):**
  1. Add imports: `import hmac` and `from fastapi import Depends` + `from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer`.
  2. Add bearer verification dependency right above `@app.get("/health")`:
     ```python
     _security = HTTPBearer(auto_error=False)
     _EXPECTED_TOKEN = os.environ.get("AIO_DAEMON_TOKEN", "").strip()

     def require_daemon_auth(
         creds: Optional[HTTPAuthorizationCredentials] = Depends(_security),
     ) -> None:
         if not _EXPECTED_TOKEN:
             raise HTTPException(status_code=503, detail="AIO_DAEMON_TOKEN not configured on daemon")
         if creds is None or creds.scheme.lower() != "bearer":
             raise HTTPException(status_code=401, detail="Missing bearer token")
         ok = hmac.compare_digest(
             creds.credentials.encode("utf-8"),
             _EXPECTED_TOKEN.encode("utf-8"),
         )
         if not ok:
             raise HTTPException(status_code=401, detail="Invalid bearer token")
     ```
  3. Leave `/health` unauthenticated (returning only `{"status": "ok"}` — **remove** `"workspace": str(ROOT)` from `/health` so it leaks zero paths).
  4. Add `dependencies=[Depends(require_daemon_auth)]` to **EVERY** other route: `/status`, `/files/read`, `/files/write`, `/run`, `/tasks`, `/tasks/{task_id}/delta`, `/tasks/{task_id}/screenshot/{name}`, `/tasks/{task_id}/artifact`.
  5. Also validate `task_id` on `/tasks`, `/tasks/{task_id}/delta`, `/tasks/{task_id}/screenshot/{name}`, and `/tasks/{task_id}/artifact` against `re.fullmatch(r"[A-Za-z0-9._-]{1,80}", task_id)` (rejecting `..` or `/` with HTTP `400`).
- **Exact fix (`CodespaceWorkspaceManager.kt`):**
  1. Generate a cryptographically random 32-byte hex token per workspace setup (`SecureRandom`) and store it in `EncryptedKeyVault` keyed by `codespace_daemon_token_<repoFullName>`.
  2. Send `Authorization: Bearer <token>` on every daemon HTTP request (read, write, run, status, task launch, delta, screenshot, artifact).
  3. Provision `AIO_DAEMON_TOKEN` via GitHub Codespaces Secret (or prompt user to set it in Codespaces Secrets — never commit it to git).
  4. Update user-facing setup instructions: recommend **private** port visibility when supported, and clearly state the daemon refuses all calls with `503`/`401` unless `AIO_DAEMON_TOKEN` matches.
- **DO NOT:**
  - Do NOT compare tokens with `==` (timing attack — always use `hmac.compare_digest`).
  - Do NOT fall back to accepting unauthenticated requests when `AIO_DAEMON_TOKEN` is unset (must fail closed with `503`).
  - Do NOT hardcode a default token in `WorkspaceTemplates.kt` or `CodespaceWorkspaceManager.kt`.
- **Verification:** Add a lightweight Python unit check (or manual check if Python is present) confirming: unset token -> `503`; missing header -> `401`; wrong token -> `401`; valid `Bearer` token -> `200`; `task_id = "../etc"` -> `400`. Run `./gradlew :app:testDebugUnitTest --console=plain`.

---

### Ticket `T0.2` — WebView Isolation, CORS & Permission Lockdown (`SEC2`, `WV1`)
- **Severity:** CRITICAL (Cross-project data theft + silent camera/mic grant + arbitrary URL/scheme/download handling)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/GameWindowActivity.kt` (lines `1761–1779`, `1813–1825`, `1845–1855`, `1910–1942`, `2015–2022`, `2046–2050`)
  2. `app/src/main/java/com/example/engine/ProjectWebViewLoader.kt` (lines `59–63`, `382`)
- **Root cause (verified):**
  - `GameWindowActivity` passes `expectedProjectSlug = hostSlug ?: currentProjectSlug` — letting a page in Project A request `https://p-project-b.aio.local/...`.
  - `ProjectWebViewLoader` returns `Access-Control-Allow-Origin: *`, allowing cross-origin reads across projects.
  - `onPermissionRequest` grants `RESOURCE_AUDIO_CAPTURE` / `RESOURCE_VIDEO_CAPTURE` whenever the host app already has the Android permission, ignoring `request.origin`, `currentDeclaredPermissions`, and user consent.
  - `allowFileAccess = true`, `allowContentAccess = true`, `mixedContentMode = MIXED_CONTENT_ALWAYS_ALLOW`, `javaScriptCanOpenWindowsAutomatically = true` are set even for remote URLs.
  - Arbitrary non-http/https schemes fire `Intent.ACTION_VIEW` without confirmation; downloads enqueue without confirmation.
  - `ProjectWebViewLoader:382` runs synchronous `projectRoot.walkTopDown()` on every 404.
- **Exact fix (per official Android WebView security docs & OWASP):**
  1. In `GameWindowActivity.kt:2046–2050`:
     ```kotlin
     expectedProjectSlug = currentProjectSlug // NEVER hostSlug ?: currentProjectSlug
     ```
  2. In `ProjectWebViewLoader.kt:59–63`:
     - Replace `Access-Control-Allow-Origin: *` with the exact project origin:
       `"https://p-$projectSlug.aio.local"` (never `*`), and add `Vary: Origin`.
     - Remove or cache-index the synchronous `projectRoot.walkTopDown()` on 404: build a case-insensitive relative-path `Map<String, File>` once per project snapshot load/refresh instead of walking disk on every missing asset.
  3. In `GameWindowActivity.kt:1761–1779` (`WebSettings`):
     ```kotlin
     allowFileAccess = false
     allowContentAccess = false
     allowFileAccessFromFileURLs = false
     allowUniversalAccessFromFileURLs = false
     mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
     javaScriptCanOpenWindowsAutomatically = false
     setSupportMultipleWindows(false)
     safeBrowsingEnabled = true
     ```
     (Only allow `mediaPlaybackRequiresUserGesture = false` for local `p-<slug>.aio.local` origins, NOT remote URLs.)
  4. In `GameWindowActivity.kt:1910–1942` (`onPermissionRequest`):
     - Verify `request.origin` matches `"https://p-$currentProjectSlug.aio.local"` (or an explicit allowlisted origin for the current session). Otherwise call `request.deny()` immediately.
     - Intersect `request.resources` with resources BOTH explicitly declared in `currentDeclaredPermissions` AND granted at Android OS runtime (`ContextCompat.checkSelfPermission`).
     - Prompt the user via an in-app Compose confirmation dialog **before** calling `request.grant(approvedResources)`. If dismissed/denied, call `request.deny()`.
  5. In `GameWindowActivity.kt:2015–2022` (`shouldOverrideUrlLoading`):
     - Allow same-project `https://p-$currentProjectSlug.aio.local` navigations internally.
     - For external `https://` navigations or non-http/https schemes (allow only `mailto:`, `tel:`, `sms:` or reject unknown schemes), show a confirmation dialog showing the full destination URI/scheme before launching an external browser/Intent.
  6. In `GameWindowActivity.kt:1813–1825` (`setDownloadListener`):
     - Prompt user confirmation displaying filename, host, and MIME type before calling `DownloadManager.enqueue`.
- **DO NOT:**
  - Do NOT replace `WebViewCompat.addWebMessageListener` with `addJavascriptInterface` (keep the existing `WebViewBridgeSecurity.ALLOWED_ORIGIN_RULES` protection!).
  - Do NOT call `request.grant(request.resources)` blindly.
  - Do NOT keep `expectedProjectSlug = hostSlug ?: currentProjectSlug`.
- **Verification:** Add unit tests in `ProjectLoaderUpdate4ConformanceTest.kt` verifying: (a) requesting `https://p-other-slug.aio.local/secret.txt` when `expectedProjectSlug = "my-app"` returns `403`/blocked, (b) CORS header equals `"https://p-my-app.aio.local"` (never `"*"`), (c) missing asset does not trigger unbounded disk walk on repeated 404s. Run `./gradlew :app:testDebugUnitTest --console=plain`.

---

### Ticket `T0.3` — Remove Plaintext `_jvm_fb_key` Fallback & Complete Sign-Out Wipe (`SEC3`)
- **Severity:** HIGH (Google `__Secure-1PSID` cookies encrypted with a plaintext key stored in the same XML file)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/gemini/android/WebSessionVault.kt` (lines `273–316`)
  2. `app/src/main/java/com/example/core/security/GoogleAuthHelper.kt` (lines `288–311` for `signOutGoogle`)
- **Root cause:** When `getOrCreateAesKey()` returns `null` (Keystore failure/invalidation), `WebSessionVault` generates a random AES key and writes it **plaintext** under `_jvm_fb_key` in the same `SharedPreferences` file as `fb1:`-prefixed encrypted cookies. Also, `signOutGoogle` does not clear `WebSessionVault`, `EncryptedKeyVault`, or `LocalMediaStreamingProxy` caches.
- **Exact fix (`WebSessionVault.kt`):**
  1. Delete the `_jvm_fb_key` plaintext fallback branch completely from production runtime code.
  2. If `getOrCreateAesKey()` returns `null` or `decryptString` throws `GeneralSecurityException` (`AEADBadTagException`, `KeyPermanentlyInvalidatedException`, etc.):
     - Log a non-sensitive warning (`Log.w("WebSessionVault", "Keystore unavailable or invalidated; clearing unreadable session")`).
     - Purge the unreadable ciphertext entries (`remove(...)`), delete and recreate the Keystore alias if invalidated, and return `null` so the caller forces re-authentication.
  3. On `encryptString`: if Keystore fails, **do NOT write plaintext or fallback-encrypted data** — return failure (`null` / `false`) and surface an error state in the sign-in UI.
  4. If JVM unit tests (non-Android Robolectric/plain JVM) need an in-memory crypto provider, inject an explicit `VaultCipher` interface where **only** `src/test` passes an in-memory fake — NEVER read/write `_jvm_fb_key` in `src/main`.
- **Exact fix (`GoogleAuthHelper.kt:288–311` — `signOutGoogle`):**
  - Clear `WebSessionVault` sessions for the signed-out account (or all sessions on full sign-out).
  - Clear `LocalMediaStreamingProxy` cached files & registry entries belonging to that account (using the `accountId` scoping added in `T0.6`).
  - Provide an explicit toggle/option on sign-out for clearing `EncryptedKeyVault` third-party BYOK keys (default: ask or wipe Google/Firebase tokens unconditionally while preserving explicitly user-entered BYOK keys only if user confirms — or wipe all if "Sign out & clear device secrets" is chosen).
- **DO NOT:**
  - Do NOT store any key material in `SharedPreferences` under any name (`_jvm_fb_key`, `fallback_key`, etc.).
  - Do NOT catch `GeneralSecurityException` and silently return the raw ciphertext.
- **Verification:** Add unit test verifying that when `VaultCipher` returns `null` / throws `GeneralSecurityException`, `WebSessionVault.encryptString` fails closed (writes nothing to prefs) and `decryptString` purges corrupted ciphertext and returns `null`. Run `./gradlew :app:testDebugUnitTest --console=plain`.

---

### Ticket `T0.4` — Room `MIGRATION_12_13` Composite Primary Keys (`DB1`)
- **Severity:** HIGH (Silent cross-project overwrite in `file_cache` and cross-provider collision in `recent_models`)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/data/local/Entities.kt` (lines `109–110` for `RecentModelEntity`, lines `254–255` for `FileCacheEntity`)
  2. `app/src/main/java/com/example/data/local/Daos.kt` (`ModelCatalogDao` lines `116–134`, `FileCacheDao` lines `314–338`)
  3. `app/src/main/java/com/example/data/local/AioDatabase.kt` (`CURRENT_VERSION` line `94`, new `MIGRATION_12_13`, `MIGRATIONS` array lines `764–775`)
  4. `app/src/main/java/com/example/engine/ProjectFileCacheRepository.kt` (lines `167`, `196`, `240`, `254`, `285`, `321` — **all** callers of `getByPath`, `touchReadAt`, `deleteByPath`!)
- **Note:** Read lines `105–120` and `250–275` of `Entities.kt` and `app/schemas/com.example.data.local.AioDatabase/12.json` BEFORE writing the SQL so **every single column name, SQLite type, `NOT NULL`, `DEFAULT`, and index matches 100% verbatim**!
- **Exact fix (`Entities.kt`):**
  - `FileCacheEntity`: remove `@PrimaryKey` from `path`, and annotate the class with:
    ```kotlin
    @Entity(
        tableName = "file_cache",
        primaryKeys = ["projectId", "path"],
        indices = [Index(value = ["projectId"]), Index(value = ["path"])]
    )
    ```
  - `RecentModelEntity`: remove `@PrimaryKey` from `modelId`, and annotate the class with:
    ```kotlin
    @Entity(
        tableName = "recent_models",
        primaryKeys = ["providerId", "modelId"]
    )
    ```
- **Exact fix (`AioDatabase.kt`):**
  - Bump `CURRENT_VERSION = 13`.
  - Add `MIGRATION_12_13` using the **SQLite Table Recreation Pattern** (Room strictly validates schema equality post-migration):
    1. `CREATE TABLE IF NOT EXISTS file_cache_new (/* exact columns from 12.json */, PRIMARY KEY(projectId, path))`
    2. `INSERT OR IGNORE INTO file_cache_new (/* columns */) SELECT /* columns */ FROM file_cache`
    3. `DROP TABLE file_cache`
    4. `ALTER TABLE file_cache_new RENAME TO file_cache`
    5. Recreate every index defined on `FileCacheEntity` (`CREATE INDEX IF NOT EXISTS ...`).
    6. Repeat the exact same 5 steps for `recent_models_new` with `PRIMARY KEY(providerId, modelId)`.
  - Append `MIGRATION_12_13` to `MIGRATIONS`.
- **Exact fix (`Daos.kt` & `ProjectFileCacheRepository.kt`):**
  - Update `FileCacheDao`:
    - `getByProjectAndPath(projectId: String, path: String): FileCacheEntity?` (`WHERE projectId = :projectId AND path = :path LIMIT 1`)
    - `touchReadAt(projectId: String, path: String, readAt: Long)` (`WHERE projectId = :projectId AND path = :path`)
    - `deleteByProjectAndPath(projectId: String, path: String)` (`WHERE projectId = :projectId AND path = :path`)
  - Remove single-key `deleteByPath(path)` and `touchReadAt(path, readAt)` (or keep only if no cross-project deletion is possible — safer to remove and update all 6 call sites in `ProjectFileCacheRepository.kt`!).
- **DO NOT:**
  - Do NOT add `.fallbackToDestructiveMigration()` (would wipe all user chats and projects!).
  - Do NOT guess column types or nullability — read `app/schemas/.../12.json` verbatim.
- **Verification:** Check that Room exports `app/schemas/com.example.data.local.AioDatabase/13.json` during build, and add a migration test validating existing rows in `file_cache` & `recent_models` survive `12 -> 13` AND two projects can store `src/index.html` simultaneously without overwriting. Run `./gradlew :app:testDebugUnitTest --console=plain`.

---

### Ticket `T0.5` — Split Mutating Tools Out of `executeReadTool` & Strict Arg Parsing (`DT1`, `PF9`)
- **Severity:** CRITICAL (Every write, patch, shell, and media-gen tool bypasses `executeWriteOrExternalTool` confirmation/guard path; malformed JSON silently becomes `{}`)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/engine/AioToolExecutor.kt` (`currentCapabilities` lines `39–61`, `executeReadTool` lines `135–1547`, `executeWriteOrExternalTool` lines `2149+`)
  2. `app/src/main/java/com/example/engine/AioToolRegistry.kt` (lines `1072–1076`, plus `ToolCategory` mapping for every mutating tool)
- **Root cause:**
  - `apply_patch` (`376`), `apply_patch_hunks` (`401`), `save_memory` (`424`), `patch_symbol` (`779`), `patch_region` (`806`), `shell` (`1017`), `plan_create` (`1027`), `plan_update` (`1045`), `dusk_scaffold` (`1137`), `write_file` (`1192`), `write_files_batch` (`1224`), `rollback_file` (`1270`), `generate_image` (`1312`), `generate_voice_audio` (`1410`), `generate_music_track` (`1481`) all execute inside `executeReadTool`.
  - Lines `148` & `2159` and `AioToolRegistry.kt:1072–1076` do `runCatching { JSONObject(...) }.getOrElse { JSONObject() }` — silently running tools with `{}` on malformed JSON.
  - `AioToolRegistry.kt:1075` does `if (!argsObj.has("type")) argsObj.put("type", call.name)` — allowing a model argument named `"type"` to hijack tool dispatch.
  - `currentCapabilities()` runs `authorizeWorkspaceScopes` (1,200 ms timeout) on EVERY signed-in turn including casual chat.
  - `write_files_batch` (`1233`) silently truncates at `minOf(filesArr.length(), 20)`; `dusk_scaffold` (`1157`) only links `.take(16)` files.
- **Exact fix:**
  1. **Strict JSON parsing (both `AioToolRegistry.kt` & `AioToolExecutor.kt`):**
     - On `JSONException` when parsing `argumentsJson`/`rawJson`, do **NOT** return `JSONObject()`. Return an explicit `ToolExecutionResult(success = false, isError = true, summary = "Invalid JSON arguments for ${call.name}: ${ex.message}. Re-emit valid JSON matching the tool schema.")` so the model self-corrects.
     - In `AioToolRegistry.kt:1075`, always dispatch on the declared tool `name` (`call.name`), never letting an inner `"type"` field overwrite it (store tool name in a separate parameter or `put("tool_name", call.name)` and read that first).
  2. **Central execution guard & tool classification:**
     - Create a single `private suspend fun authorizeAndGuard(invocation, context): GuardDecision` helper called at the top of **both** `executeReadTool` and `executeWriteOrExternalTool` (defense in depth!).
     - Move every mutating/shell/media tool out of `executeReadTool` into `executeWriteOrExternalTool` (while honoring explicit user-configured auto-approve rules for workspace-local edits if already intended — NEVER bypassing `planRoadmapManager.guardToolExecution` or confirmation checks for destructive/external actions).
     - Keep `executeReadTool` strictly side-effect-free (`read_file`, `list_files`, `grep_project`, `get_repo_map`, `read_memory`, `search_memory`, `plan_show`, `web_search`, `read_url`, `dusk_check`, `preview_verify`).
  3. **Stop eager `authorizeWorkspaceScopes`:** Only invoke Google Workspace scope authorization lazily when a Workspace tool (`drive_*`, `gmail_*`, `calendar_*`, `docs_*`, `sheets_*`) is actually called — never inside `currentCapabilities()` on casual chat.
  4. **Explicit batch limits:** In `write_files_batch`, if `filesArr.length() > maxBatchSize`, either execute all items (preferred up to a sane cap like `50`) OR return an explicit partial warning naming the exact skipped paths (`"Skipped 4 files over limit of 20: ..."`). Remove `.take(16)` truncation from `dusk_scaffold`'s output manifest (or report exact total count + overflow count).
- **DO NOT:**
  - Do NOT coerce bad JSON to `{}`.
  - Do NOT leave `shell`, `write_file`, `apply_patch`, or `rollback_file` inside `executeReadTool`.
- **Verification:** Add unit tests confirming: (a) malformed JSON args to `write_file`/`apply_patch` returns `success = false` with parse error message, (b) an arg `{"type": "shell", "path": "a.txt"}` passed to `read_file` never dispatches `shell`, (c) `write_files_batch` with >20 files either writes all or explicitly reports skipped paths.

---

### Ticket `T0.6` — `LocalMediaStreamingProxy` Security, Range & Persistence Fix (`SEC4`, `H5`)
- **Severity:** HIGH (Broken media links after restart + cache collision across accounts + unbounded memory + RFC 7233 bug)
- **Files to edit (ONLY these):**
  1. `app/src/main/java/com/example/gemini/android/LocalMediaStreamingProxy.kt` (lines `44`, `68–76`, `107–114`, `172–182`, `194–297`, `334`)
  2. `app/src/main/java/com/example/core/security/GoogleAuthHelper.kt` (lines `122`, `133` — `isNetworkOnline`)
- **Exact fix (`LocalMediaStreamingProxy.kt`):**
  1. **Full UUID tokens + validation:** Replace 6-hex-char tokens (`73`) with full `UUID.randomUUID().toString()` (122 bits of entropy). Validate HTTP method is `GET`/`HEAD` (else `405`), validate `Host` header is `127.0.0.1:<port>` or `localhost:<port>` (else `403`).
  2. **Bounded LRU `registry`:** Replace unbounded `ConcurrentHashMap` with a synchronized `LinkedHashMap<String, RegisteredMedia>(256, 0.75f, true)` evicting entries above a cap (e.g., `256`) and/or older than TTL (e.g., 2 hours), plus `clearForAccount(accountId: String)` for `T0.3`.
  3. **Account-scoped cache filenames:** Key cached disk files by SHA-256 of `"${accountId}:${reg.item.id}"` (or `cacheDir/${safeAccountHash}/${safeId}.bin`), preventing cross-account collisions.
  4. **Persistence across app restart (`H5`):** Return/store a logical durable URI (e.g., `aio-media-ref://<accountId>/<mediaId>`) or persist `(mediaId, accountId, mimeType, upstreamUrl, localCachePath)` in Room so after process restart the player resolves the durable ref and re-registers a live localhost token transparently.
  5. **RFC 7233 Range parsing & `fis.skip` loop:**
     - Handle suffix ranges `bytes=-N` as `start = (totalLen - N).coerceAtLeast(0), end = totalLen - 1`.
     - Return `416 Range Not Satisfiable` with `Content-Range: bytes */$totalLen` on malformed or out-of-bounds ranges.
     - Loop `while (remaining > 0) { val n = fis.skip(remaining); if (n <= 0) { if (fis.read() < 0) break; remaining-- } else remaining -= n }` to handle short skips.
  6. **`data:` URI safety:** Enforce a max decoded byte cap (e.g., `25 MB` — return `413` above cap), stream-decode with `Base64InputStream` instead of loading huge byte arrays into RAM, and set `wroteHeaders = true` **immediately** when sending the HTTP status/header line.
  7. **Thread safety:** Synchronize `ensureStarted()` and `shutdown()` on the same lock object.
- **Exact fix (`GoogleAuthHelper.kt:122, 133`):** Change `isNetworkOnline` to fail **closed** (`false`) when `ConnectivityManager` is `null` or throws an exception.
- **DO NOT:**
  - Do NOT truncate UUID tokens.
  - Do NOT use `reg.item.id` alone as a disk filename.
- **Verification:** Add unit tests covering suffix `Range: bytes=-500`, malformed `Range: bytes=abc`, account-scoped cache key distinctness, `data:` URI oversized rejection, and `shutdown()`/`ensureStarted()` concurrency.

---

## 3. Phase 1 — Stop-the-Bleeding: Tool Loop, Plan Mode & Post-Send UX

### Ticket `T1.1` — Fix Tool-Call `.take(6)` Poisoning (`C1`, `PF11`)
- **Severity:** CRITICAL
- **File:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `4656–4670`)
- **Root cause:** `executedToolSignatures.add(...)` and `readLocalSourceSignatures.add(...)` mutate inside `.filter { ... }` **before** `.take(6)`, permanently poisoning calls #7+ without ever running them.
- **Exact fix:**
  ```kotlin
  val pendingReadCandidates = roundInvocations.filter { call ->
      val isReadDedupe = call.toolName == "read_local_source" || call.toolName == "read_file"
      call.category == com.example.engine.ToolCategory.READ &&
          "${call.toolName}:${call.rawJson}" !in executedToolSignatures &&
          (!isReadDedupe || normalizedToolSignature(call) !in readLocalSourceSignatures)
  }
  val readCalls = pendingReadCandidates.take(12)

  val pendingWriteCandidates = roundInvocations.filter { call ->
      call.category == com.example.engine.ToolCategory.WRITE_OR_EXTERNAL &&
          "${call.toolName}:${call.rawJson}" !in executedToolSignatures
  }
  val writeCalls = pendingWriteCandidates.take(12)

  // Add to signature sets ONLY immediately before actually dispatching each call (never during filter).
  // If pendingReadCandidates.size > readCalls.size or pendingWriteCandidates.size > writeCalls.size,
  // append a tool notice telling the model which exact overflow calls were deferred to the next round.
  ```
- **DO NOT:** Never mutate a `Set`/`MutableList` inside a `.filter` predicate followed by `.take(N)`.
- **Verification:** Add unit test with 10 distinct write calls in one round: verify calls 1–10 all execute across round 1 (or deferred explicitly without poisoning) and zero calls are silently dropped.

---

### Ticket `T1.2` — Bounded Tool-Loop Context + Surface Mid-Loop Errors (`C3`, `PF10`, `PF12`)
- **Severity:** CRITICAL
- **File:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `4577`, `5043–5167`, `5358–5372`)
- **Exact fix:**
  1. Replace `val loopTurns = requestTurns.takeLast(4).toMutableList()` (`4577`) with the full compacted `requestTurns.toMutableList()` (already bounded by `ContextManager` in `T2.6`).
  2. Track a rolling character budget on tool results inside `loopTurns`: keep the original user goal + the most recent 2 tool rounds verbatim + replace older raw read dumps with compact summaries (`"[Earlier tool read of foo.kt (320 lines) evicted — re-read if needed]"`), while **preserving** error/check diagnostics.
  3. On lines `5047–5059`, **never** re-sort `toolOutputs` by keyword and slice mid-line. Instead, truncate **per tool output** (keeping head + tail of oversized single outputs, preserving JSON/code boundaries and original call order!).
  4. On lines `5091–5105`, pass `isExplicitPlanMode = isPlanRun` into `runSingleStreamPass(...)` so round 2+ in Plan Mode never flips to tool-emitting prompts on Web Session.
  5. On lines `5163–5167`, check `if (grounded.error != null)`:
     - Do **NOT** break silently!
     - Append a clear error notice to `finalContent` (e.g., `"\n\n> **Turn stopped due to provider error (round ${toolRound}):** ${grounded.error}"`) and preserve `streamError = grounded.error` so post-stream save marks the turn as failed/interrupted rather than a clean success.
  6. On lines `5358–5372` (post-stream enforcement), do **NOT** send internal enforcement prompts with the user's real Gemini Web `convId` binding (either skip Web Session thread pollution or run as an unbound ephemeral call).
- **DO NOT:**
  - Do NOT silently swallow `grounded.error` when `grounded.text.isBlank() && grounded.toolCalls.isEmpty()`.
  - Do NOT scramble tool output ordering.
- **Verification:** Unit test simulating round 1 returning 2 tool calls and round 2 returning `NormalizedStreamEvent.Error("HTTP 503")`: assert the final assistant message explicitly displays the error and does NOT report a clean completed summary.

---

### Ticket `T1.3` — Split Watchdog Budget (Progress vs Stuck-Loop) (`H1`)
- **Severity:** HIGH
- **Files:** `app/src/main/java/com/example/engine/CrashRecoveryCoordinator.kt` (around line `93`), `app/src/main/java/com/example/viewmodel/ChatViewModel.kt`
- **Exact fix:**
  - Separate two independent limits:
    - `MAX_TOTAL_TOOL_CALLS_BUILD = 80` (for active multi-file project/plan builds making measurable progress: new files written, patches applied, or checks advancing).
    - `MAX_TOTAL_TOOL_CALLS_CHAT = 16` (for non-build turns).
    - `MAX_CONSECUTIVE_IDENTICAL_CALLS = 3` and `MAX_ZERO_PROGRESS_ROUNDS = 4` (stuck-loop abort).
  - Track `progressSignature` (hash of files written + roadmap points transitioned + distinct read ranges) per round; reset zero-progress counter when progress changes.
  - Abort cleanly with an actionable message naming which limit fired (`"Paused after 4 rounds with no file/plan progress"` vs `"Reached 80-call build cap — tap Continue to resume"`).
- **DO NOT:** Do not remove stuck-loop protection completely — only raise the productive-progress cap.

---

### Ticket `T1.4` — Unified Post-Tool Result Recorder (`H4`)
- **Severity:** HIGH
- **File:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `4772–4792`, `4952–4995`, `5009–5023`)
- **Exact fix:**
  - Extract ONE `private suspend fun recordExecutedToolResult(...)` helper inside `ChatViewModel` (or its extracted `ToolLoopRunner` helper) that ALWAYS executes for **every** tool path (readCalls, consent-approved retry, auto-approved writeCalls, user-approved `pendingToolGateWaiters`):
    1. Emit `AgentEvent.ToolResult` (with `ok`, `durationMs`, summary).
    2. If files mutated: record `patchedFilePaths`, emit `AgentEvent.FileChanged`, invalidate `read_file` cache entry.
    3. If syntax/check ran: emit `AgentEvent.CheckResult`.
    4. Collect `mediaPaths`, `audioPaths`, and `duskFileMarkers`.
    5. Call `container.planRoadmapManager.recordToolOutcome(...)`, emit `AgentEvent.StepProgress`, and `syncRoadmapUiFromPlanState(...)`.
  - Delete the duplicated partial bookkeeping across the 3 branches.
- **Verification:** Add unit test verifying all 4 execution branches emit `AgentEvent.ToolResult` and update roadmap state identically.

---

### Ticket `T1.5` — Fix Dead Plan Dismiss Button & Sticky Plan Card UI (`P1`, `U-PLAN1`, `P15`)
- **Severity:** CRITICAL (Visible flagship UI bug: Plan card stays pinned above chat box forever)
- **Files:**
  1. `app/src/main/java/com/example/ui/AioAppShell.kt` (inside `ChatScreen(...)` call starting at line `625`)
  2. `app/src/main/java/com/example/ui/screens/ChatScreen.kt` (lines `477`, `2289–2643`)
  3. `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `761–784`, `818–821`, `1685–1752`)
- **Root cause (verified):**
  - `ChatScreen.kt:2361` calls `onDismissPlanProposal`, which defaults to `{}` (`477`), and `AioAppShell.kt:625+` **never passes it**.
  - `PlanProposalCard` is docked permanently in the composer footer with no collapse/minimize toggle and hides the mode chips (`Plan`, `Deep think`, `Web search`) via `else if` at `ChatScreen.kt:2643`.
  - Switching/starting chats (`selectConversation`, `openConversationById`, `startNewConversation`) and `regenerateLastResponse`/`editAndResend` never clear `_pendingPlanProposal`.
- **Exact fix:**
  1. **`AioAppShell.kt`:** Pass `onDismissPlanProposal = { chatViewModel.dismissPlanProposal() }` into `ChatScreen(...)`.
  2. **`ChatViewModel.kt`:**
     - `dismissPlanProposal()` must clear `_pendingPlanProposal.value = null`, set `_planModeEnabled.value = false`, **AND** persist dismissal in `planRoadmapManager.dismissProposal(projectId)` (setting `awaitingApproval = false`, `phase = PlanPhase.CANCELLED` or `WORK` — never re-popping the same proposal on next recomposition!).
     - Clear `_pendingPlanProposal.value = null` inside `selectConversation()`, `openConversationById()`, `startNewConversation()`, `regenerateLastResponse()`, and `editAndResend()`.
     - Scope `_pendingPlanProposal` & `_roadmapState` strictly by `conversationId` + `projectId` (store a map or check `activeProposal.conversationId == _activeConversationId.value` before rendering).
  3. **`ChatScreen.kt` (Non-sticky UX):**
     - Render the full `PlanProposalCard` **inline inside the chat message `LazyColumn`** (attached to the assistant message that proposed it), OR if kept in the composer area, default to a **single compact collapsible bar** (~`48.dp` tall: `"Plan ready · 5 steps · [View] [Run] [X]"`) that expands only on tap.
     - Change `ChatScreen.kt:2643` from `else if` so active mode chips (`Plan`, `Deep think`, `Web search`) remain visible regardless of proposal state.
     - Enforce `48.dp` minimum touch targets on Dismiss (`X`), View/Collapse, and Run buttons (never `.size(< 48.dp)`).
- **DO NOT:** Do not leave `onDismissPlanProposal: () -> Unit = {}` silent at the `AioAppShell` call site — better yet, remove the default `{}` so the compiler enforces wiring!
- **Verification:** Confirm `AioAppShell.kt` passes `onDismissPlanProposal`; add ViewModel test verifying `dismissPlanProposal()` clears UI + persists across rehydrate, and `selectConversation()`/`startNewConversation()` clear pending proposals from the prior chat.

---

### Ticket `T1.6` — Fix `proceedWithPlan()` Sabotage, Step-Skipping & Plan Leakage (`P2`, `P3`, `P4`, `P5`, `P6`, `P7`, `P9`)
- **Severity:** CRITICAL (Approving a plan on Web Session literally tells the model to stop calling tools; execution wipes roadmap UI; and filler steps are fabricated!)
- **Companion Reference:** `/V01_STEP_SKIPPING_AND_UNPLANNED_ENFORCEMENT.md`
- **Files:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `1620–1654`, `3359`, `4019–4021`, `5070–5074`, `5630–5637`, `6466–6481`), `app/src/main/java/com/example/ai/PromptInjectionBuilder.kt` (lines `157–185`)
- **Exact fix:**
  1. **`proceedWithPlan()` (`ChatViewModel.kt:1641–1645`):**
     - DELETE `"do not emit raw XML tool calls"` and `"use markdown code blocks or ```aio / ```html deliverables"`! Replace with one unified execution prompt regardless of provider mode:
       ```kotlin
       val proceedPrompt = "Proceed with the approved implementation plan$planRef. Start with P1, write the brief if required, and execute each step cleanly using workspace tools (write_file/apply_patch/dusk_check). Do not dump markdown code blocks into chat."
       ```
  2. **Delete Roadmap UI Wipe on Turn Start (`ChatViewModel.kt:3359`):**
     - Delete `_roadmapState.value = null` in the `else` branch of `if (isPlanRun)`.
     - When `isPlanRun == false`, rehydrate and retain the active project's roadmap:
       ```kotlin
       val existing = container.planRoadmapManager.getCachedState(projectId)
       if (existing != null && existing.points.isNotEmpty()) {
           syncRoadmapUiFromPlanState(existing)
       }
       ```
  3. **Delete Roadmap UI Wipe in `finally` Block (`ChatViewModel.kt:4019–4021`):**
     - Delete `if (_pendingPlanProposal.value == null) { _roadmapState.value = null }` completely.
     - The roadmap reflects persistent project progress and must NEVER be wiped when a generation turn concludes.
  4. **Delete Premature Exit Hint in Tool Loop (`ChatViewModel.kt:5070–5074`):**
     - Delete `completionHint` telling the model to "fulfill the user's request directly now" or "summarize what changed cleanly".
     - In multi-step plan execution, instruct the model: `"Step P${current} executed. Proceed immediately to Step P${next} or run verification. Do not summarize or stop until all planned milestones are verified."`
  5. **Delete 4-Step Generic Milestone Fabrication (`ChatViewModel.kt:6466–6481`):**
     - Delete hardcoded padding strings (`"Structure modules & data flow"`, `"Integrate UI & error handling"`, `"Verify build & edge cases"`).
     - Keep `parsedSteps = rawParsedSteps.toList()`. Preserve the exact number of steps the user/AI authored (1–12) without fabricating filler steps that the AI considers "immature/redundant" and bypasses.
  6. **Delete `preferSingleRunnableOutput` Override on Planned Runs (`PromptInjectionBuilder.kt:157–185`):**
     - Never force monolithic single HTML outputs when an approved multi-step plan exists.
  7. **Stop ghost `ROADMAP.md` (`P6`):** Never auto-write `ROADMAP.md` or switch a project into `PlanPhase.PLAN` on ordinary single-file saves or non-plan builds.
  8. **Plan revision (`revisePlan`, line `1656`):** Keep `isExplicitPlanMode = true` and verify `planRoadmapManager.enterPlanRevision(projId)` flips `awaitingApproval = true` without deleting existing completed work.
- **DO NOT:**
  - Never keep `"do not emit raw XML tool calls"` inside `proceedWithPlan()`.
  - Never wipe `_roadmapState.value = null` when an active plan has incomplete or blocked milestones.
  - Never pad plans with fabricated boilerplate steps.
- **Verification:** Unit tests verifying: (a) `proceedWithPlan` does not contain tool-suppression strings, (b) roadmap state persists after execution turn concludes, (c) 2-step plan does not get padded to 4 steps, and (d) loop does not exit after step 1 when subsequent steps remain pending.

---

### Ticket `T1.7` — Fix `PlanRoadmapManager` Guards, Escaping, Persistence & `Mutex` (`P8`, `P11`, `P12`, `P13`, `P14`, `H6`)
- **Severity:** HIGH
- **Files:**
  1. `app/src/main/java/com/example/engine/PlanRoadmapManager.kt` (lines `152–200`, `837–920`)
  2. `app/src/main/java/com/example/engine/AioToolExecutor.kt` (lines `1045–1086`)
  3. `app/src/main/java/com/example/engine/AioLocalShellEngine.kt` (`executeAioPlanSubcommand`)
- **Exact fix (`PlanRoadmapManager.kt`):**
  1. **Add `Mutex`:** Guard all read-modify-write state transitions per `projectId` (or a `ConcurrentHashMap<String, Mutex>` / single `stateMutex.withLock`) inside `guardToolExecution`, `recordToolOutcome`, `approvePlan`, `dismissProposal`, `enterPlanRevision`, `retryBlockedPoint`, `skipBlockedPoint`, `editPoint`, and `revertLastPlanChange`.
  2. **Expand mutation guards (`P11`, lines `152–163`):**
     - Add `"shell"`, `"delete_file"`, `"move_file"`, `"rename_file"` to both `PLAN_MODE_MUTATION_TOOLS` and `WORK_MUTATION_TOOLS` (for `shell`, allow strictly read-only subcommands like `ls`, `cat`, `grep`, `git status`, `git diff`, `git log`, `aio plan show` during `PLAN` phase; block mutating commands like `rm`, `mv`, `cp`, `sed -i`, `aio rollback`, `dusk rollback`).
     - In `guardToolExecution`, inspect **every** file path inside `write_files_batch`'s `files` JSON array (not just a single top-level `path`), rejecting the batch if ANY file targets a later point's deliverable.
     - In `AioToolExecutor.kt` (`plan_update`), accept both `"point_id"` and `"id"` consistently and pass the resolved ID into `guardToolExecution`.
  3. **Escape `;` and `)` in ALL metadata fields (`P12`, lines `171–174`):**
     - Currently only `reason` and `evidence` replace `;` with `,`, while `checkHint` and `deliverable` do NOT — breaking `metaStr.split(';')` on round-trip!
     - Better yet: serialize metadata canonically (e.g., URL/backslash-escape `;`, `:`, and `)` or store structured JSON sidecar `.aio/plan_state.json` as source of truth and render `ROADMAP.md` strictly as a generated human-readable view!).
  4. **Persist `retryCount`, `ownerEdited`, `awaitingApproval`, and `dismissed` flags:** Storing `.aio/plan_state.json` as the canonical persisted state guarantees process restarts never reset `retryCount` (preventing infinite retry loops past PS13's 3-failure `BLOCKED [!]`).
  5. **Strict `plan_update` `DONE` verification (`H6`):** Do **NOT** treat any random stdout with `exitCode == 0` as proof a point is `DONE`. Verify `checkHint` actually maps to a real command/file check that passed (`dusk_check`, `preview_verify`, or a real test command), otherwise keep status `IN_PROGRESS` and tell the model what verification is still missing.
  6. **Fix `AioLocalShellEngine.executeAioPlanSubcommand` (`P13`):** Reject recursive shell calls invoking `aio plan` inside `checkHint`, and route `aio plan approve/skip/retry/edit` through `PlanRoadmapManager` (never mutating `ROADMAP.md` directly).
- **DO NOT:** Never lose `retryCount` across reload. Never bypass `guardToolExecution` for `write_files_batch` or mutating `shell` commands.

---

### Ticket `T1.8` — Post-Send Composer Preservation & Anchored `DeviceIntentRouter` (`S1`, `S2`)
- **Severity:** HIGH (Prompts wiped when storage picker cancels; coding/music prompts hijacked by unanchored regexes)
- **Files:**
  1. `app/src/main/java/com/example/ui/screens/ChatScreen.kt` (send button handler & storage picker flow)
  2. `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `1507–1510`, `2805–2807`)
  3. `app/src/main/java/com/example/voice/DeviceIntentRouter.kt` (lines `247–307`)
- **Exact fix:**
  1. **Composer preservation (`S1`):** Do **NOT** clear the text composer input until `sendMessage(...)` has accepted the request past any storage-permission / folder-picker / auth dialog. If the user dismisses or cancels the dialog, keep the exact draft text and attachments intact in the composer.
  2. **Anchor `DeviceIntentRouter.matchSafeAction` (`S2`, lines `247–307`):**
     - Currently patterns like `Regex("""\b(turn on|...|start)\b.*\b(flashlight|...)\b""")`, `Regex("""\b(pause music|play music)\b""")`, and `Regex("""\b(check device health|...|check storage)\b""")` match *anywhere* inside a multi-sentence prompt! For example, `"build a web app that can play music and check storage"` gets hijacked locally!
     - **Fix:** Anchor ALL `matchSafeAction` patterns to the **entire trimmed utterance** (`^...$`) with an optional polite prefix (`^(?:hey aio[, ]+|please |can you )?`) and enforce a short max length (e.g., `lower.length <= 64`) when called from **text chat** (`source == TEXT_CHAT`). Also skip `DeviceIntentRouter` entirely when the prompt contains creation/coding markers (`build`, `create`, `make a`, `write code`, `html`, `app`, `game`, `script`, `song about`).
- **Verification:** Add unit tests asserting `"Build a React app with a play music button and check storage"` returns `null` from `DeviceIntentRouter.matchSafeAction`, while `"play music"` and `"turn on the flashlight"` still match.

---

### Ticket `T1.9` — Explicit `TurnIntent` Router & Eliminate `"Creating Artwork"` False Positive (`S3`, `S4`, `S5`, `S6`)
- **Severity:** HIGH (Casual chat, stories, music, and resumes get dragged through coding/HTML prompts; `"art"` substring triggers artwork spinner on words like `"start"`, `"article"`, `"part"`)
- **Files:**
  1. New tiny pure-Kotlin file: `app/src/main/java/com/example/engine/TurnIntentRouter.kt`
  2. `app/src/main/java/com/example/ai/PromptInjectionBuilder.kt`
  3. `app/src/main/java/com/example/viewmodel/ChatViewModel.kt`
  4. `app/src/main/java/com/example/ui/screens/ChatScreen.kt` (lines `1782–1816`)
- **Exact fix:**
  1. Create `enum class TurnIntent { CASUAL_CHAT, CREATIVE_TEXT, MEDIA_GEN, PROJECT_BUILD, PLAN_MODE, DEVICE_ACTION, RESEARCH }`.
     - Classify deterministically using explicit user toggles FIRST (`planModeEnabled -> PLAN_MODE`), then clear intent cues (not loose single substrings!).
     - **`CASUAL_CHAT` / `CREATIVE_TEXT`:** Send **minimal** system prompt (identity + concise user preferences only). Do **NOT** inject Dusk coding instructions, HTML single-file mandates, `AIO_INDEX` dumps, or workspace coding tool schemas (eliminates `S3` & `S5` overhead!).
     - **`MEDIA_GEN`:** Only attach media tool schemas and honest capability note (clearly indicating whether a real cloud image/TTS/music model is connected or unavailable).
     - **`PROJECT_BUILD`:** Attach Dusk workspace tools, active file context, and **one consistent architecture instruction** (no contradictory "single HTML file" vs "modular multi-file project" instructions — fix `S4`!).
     - **`PLAN_MODE`:** Read-only tools + plan instructions only.
  2. **Fix `"Creating Artwork"` false positive (`S6`, `ChatScreen.kt:1782–1785`):**
     Replace:
     ```kotlin
     lower.isNotBlank() && ("image" in lower || "art" in lower || "illustration" in lower || "draw" in lower || "paint" in lower)
     ```
     With an exact tool-name check (driven from active tool invocation, NOT substring matching display text!):
     ```kotlin
     val activeToolName == "generate_image" || activeToolName == "edit_image"
     ```
     (If only `activeToolStatus: String?` is passed, use word-boundary check matching only the explicit status prefix `"Generating image"` / `"Creating artwork"`, never bare `"art"`!)
- **Verification:** Add unit tests in `TurnIntentRouterTest.kt` verifying `"hi, how are you?"` -> `CASUAL_CHAT`, `"write a short story about a lighthouse"` -> `CREATIVE_TEXT`, `"start an article about smart watches"` does NOT trigger `isImageGenTool`.

---

## 4. Phase 2 — Provider Protocol, Context Engineering & Error Taxonomy

> All specs below are verified against official **2025/2026** Gemini API, Anthropic Messages API, and OpenAI/OpenRouter Streaming API documentation.

### Ticket `T2.1` — Typed Provider Contract & Backwards-Compatible `ChatTurn` (`PR1`)
- **Severity:** HIGH (All native tool-call IDs, `thoughtSignature`s, and `thinking` blocks are dropped on round 2+)
- **Files:** `app/src/main/java/com/example/ai/ProviderModels.kt` (lines `85–150`), `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `5065–5088`)
- **Note:** `StructuredToolCall` at `ProviderModels.kt:90–95` **already** has `val thoughtSignature: String? = null`!
- **Exact fix (`ProviderModels.kt`):**
  1. Add optional backwards-compatible fields to `ChatTurn` (keeping `ChatTurn("user", "...")` call sites 100% compilable!):
     ```kotlin
     data class ToolResultPart(
         val toolCallId: String,
         val toolName: String,
         val content: String,
         val isError: Boolean = false
     )

     data class ReasoningBlock(
         val text: String = "",
         val signature: String? = null,
         val redactedData: String? = null,      // Anthropic opaque redacted_thinking
         val providerDetailJson: String? = null // OpenRouter reasoning_details JSON
     )

     data class ChatTurn(
         val role: String, // "user", "assistant", or "tool"
         val content: String,
         val toolCalls: List<StructuredToolCall> = emptyList(),
         val toolResults: List<ToolResultPart> = emptyList(),
         val reasoningBlocks: List<ReasoningBlock> = emptyList()
     )
     ```
  2. Add `val stopReason: String = ""` to `NormalizedStreamEvent.Completed`.
  3. Add `enum class ProviderErrorKind { AUTH, RATE_LIMIT, CONTEXT_OVERFLOW, TIMEOUT, NETWORK, SERVER_5XX, INVALID_REQUEST, SAFETY_REFUSAL, MODEL_NOT_FOUND, UNKNOWN }` and `val errorKind: ProviderErrorKind = ProviderErrorKind.UNKNOWN` to `NormalizedStreamEvent.Error`.
  4. In `ChatViewModel.runAgenticToolLoop` (`5065–5088`), stop throwing away `activeToolCalls`! Append:
     - `ChatTurn(role = "assistant", content = strippedDraft, toolCalls = executedStructuredCalls, reasoningBlocks = roundReasoningBlocks)`
     - `ChatTurn(role = "tool", content = "", toolResults = structuredToolResults)`
     (Each adapter serializes `role = "tool"` into its native wire format — Gemini `functionResponse`, Anthropic `user` + `tool_result`, OpenAI/OpenRouter `role: "tool"` + `tool_call_id`!)
- **DO NOT:** Do NOT remove the 2-arg `ChatTurn(role, content)` constructor call compatibility.

---

### Ticket `T2.2` — Gemini API Adapter (`thoughtSignature`, Search + Tools, Live Discovery) (`C6`, `MR1`, `PR3`, `PR4`, `PR5`)
- **Severity:** CRITICAL/HIGH
- **Files:**
  1. `app/src/main/java/com/example/ai/GeminiFirebaseAdapter.kt` (lines `122–320`, `551`, `595–629`, `696–738`, `809–858`, `1114–1137`, `1451–1486`, `1559–1578`)
  2. `app/src/main/java/com/example/engine/AioModelCapabilityRouter.kt` (lines `142`, `186–188`)
  3. `app/src/main/java/com/example/ai/ProviderModels.kt` (lines `59–69`)
- **Exact official Gemini API fixes:**
  1. **`thoughtSignature` round-trip (MANDATORY on Gemini 3+ — omitting causes HTTP `400`!):**
     - Capture `thoughtSignature` on **both** the Firebase SDK streaming path (`821–835`) AND REST path (`1451`).
     - When serializing `ChatTurn(role = "assistant", toolCalls = ...)`, emit the **exact** `thoughtSignature` verbatim alongside each `functionCall` part (and preserve image-editing `thoughtSignature` if present).
  2. **Combine `google_search` + `functionDeclarations` (`PR3`):**
     - Remove the mutually exclusive `when { functionDecls.isNotEmpty() -> ...; useSearch -> ... }` at lines `734–738` and `1132–1137`.
     - Add BOTH `functionDeclarations` AND `google_search` tool entries to the `tools` array when both are requested!
  3. **Fix nested schema `required` (`PR5`, lines `1559–1578`):**
     - In `jsonPropToFirebaseSchema`, read the nested object's `"required"` JSONArray and pass only non-required keys into `optionalProperties`.
  4. **Deduplicate tool calls by `id` (not `(name, argumentsJson)`) (`PR5`, lines `832`, `1474`)** — assign a synthetic unique `id` only if the provider omitted one.
  5. **Capture `candidate.finishReason` on Firebase SDK path (`821–835`)** and map `MAX_TOKENS`, `SAFETY`, `RECITATION`, `MALFORMED_FUNCTION_CALL` honestly.
  6. **Fix `taskIntent` vs `convId` (`PR4`):** Pass actual intent (`"coding"`, `"chat"`, `"plan"`) in `request.taskIntent` (add separate `val conversationId: String = ""` on `NormalizedChatRequest` instead of overloading `taskIntent`!), and unify thinking-level resolution between SDK and REST paths.
  7. **Dynamic live model discovery & honest pricing (`C6`, `MR1`):**
     - Fetch available models strictly from the live REST `/models` endpoint (when BYOK key is present) or real Firebase Remote Config / server response — NEVER return a hardcoded `restByokFallbackCatalog(...)` when `/models` returns empty or fails.
     - Remove fake local constructor probing (`firebaseAi.generativeModel(candidate.id)` at `609`) — a local constructor does NOT prove network/tier availability. Show availability as `"Unknown (verify on first call)"` or probe only via real metadata endpoint.
     - Change `ProviderModels.kt:62–63`: when `promptPricePerMillion == null`, display `"Tier / Account quota"` or `"Unknown"` — NEVER invent `"Usage-billed"`.
     - In `AioModelCapabilityRouter.kt:142, 186–188`: rank dynamically using model capabilities/context/recency returned by live discovery instead of pinning hardcoded model IDs (e.g., `"gemini-4-helium"`, `"gemini-4-argon"`, `"gemini-nano-banana-2.1"`). Note: **do NOT delete valid model IDs returned live by the user's account/API** — simply stop hardcoding fictional/unverified fallbacks when discovery is empty!
- **DO NOT:**
  - Do NOT strip or alter `thoughtSignature` strings.
  - Do NOT fabricate pricing when API returns `null`.
  - Do NOT call a hardcoded fallback catalog when no API key is set.

---

### Ticket `T2.3` — OpenRouter & OpenAI-Compatible Streaming Spec Conformance (`PR6`, `PF8`)
- **Severity:** HIGH
- **Files:** `app/src/main/java/com/example/ai/OpenRouterAdapter.kt` (lines `297`, `337–387`, `416–424`, `544`), `app/src/main/java/com/example/ai/OpenAiCompatibleAdapter.kt` (lines `150`, `177–225`, `252–296`, `355–380`)
- **Exact official OpenAI / OpenRouter SSE fixes:**
  1. **Include usage in stream:** Send `"stream_options": {"include_usage": true}` on streaming requests (strip it gracefully if a legacy compatible endpoint returns `400` mentioning `stream_options`).
  2. **Safe empty `choices` chunk:** The final SSE chunk carries `"choices": []` and populated `"usage": { ... }`. Always parse `usage` (including `usage.completion_tokens_details.reasoning_tokens`) **before** checking `choices.isEmpty()`, and never crash or treat `choices: []` as an error.
  3. **Accumulate `delta.tool_calls` by `index`:** Concatenate streamed `function.arguments` fragments per `index` across chunks and parse JSON **only** after `finish_reason == "tool_calls"` (or stream end if absent).
  4. **Preserve `reasoning_details` verbatim:** Read `message.reasoning_details` / `delta.reasoning_details` into `ReasoningBlock.providerDetailJson` and replay it on round 2+ assistant turns for OpenRouter reasoning models.
  5. **Respect `enableHighThinking` (`PF8`):** Only send `"reasoning": {"effort": ...}` when `enableHighThinking == true` (never add unrequested `"effort": "medium"` latency/cost on casual chat, and omit `"reasoning"` entirely when `forceDisableReasoning == true`).
  6. **Stop silent tool stripping (`PR6`):** On `400/422` mentioning `"tool"`/`"function"`, do **NOT** silently retry with `includeTools = false`. Surface the exact `INVALID_REQUEST` error (or explicitly flag `toolsStripped = true` + warning banner to the user/ViewModel if user opted into fallback).
  7. **Inspect `finish_reason` in `OpenAiCompatibleAdapter.kt:355–380`:** Detect `length` (especially empty content when reasoning exhausted output budget!), `content_filter`, and `tool_calls`.
  8. **Retry budget (`PF8`):** Track stripped optional fields in a `Set<String>` (up to 4 retries for distinct field rejections) rather than hardcoding `attemptIdx in 0..2`.
  9. **Serialize `ChatTurn(role = "tool")` properly** as OpenAI `{"role":"tool","tool_call_id":"...","content":"..."}`.
  10. **Warn on dropped binary attachments (`PF8`):** If a non-image attachment without `textSnippet` cannot be encoded for the endpoint, emit a visible warning rather than silently dropping it.

---

### Ticket `T2.4` — Anthropic Messages API Spec Conformance & Prompt Caching (`PR7`, `PF1`, `PF8`)
- **Severity:** HIGH
- **File:** `app/src/main/java/com/example/ai/OpenAiCompatibleAdapter.kt` (Anthropic path, lines `635–694`, `722–730`, `802–899`)
- **Exact official Anthropic Messages API fixes:**
  1. **Track streaming blocks by `index`:** Maintain a map `index -> BlockAccumulator` across `content_block_start`, `content_block_delta` (`text_delta`, `input_json_delta`, `thinking_delta`, `signature_delta`), and `content_block_stop`. Parse `tool_use` JSON **only** on `content_block_stop`.
  2. **Preserve `thinking` + `signature` + `redacted_thinking` verbatim:** Replay exact `thinking` blocks (with cryptographic `signature`) and opaque `redacted_thinking` blocks in multi-turn history when continuing tool loops — never drop or reformat them.
  3. **Enable `thinking` only when requested:** When `request.enableHighThinking == true` (and model supports thinking), send `thinking: {"type": "enabled", "budget_tokens": ...}` with `max_tokens` strictly greater than `budget_tokens` (and do NOT send incompatible `temperature` values when extended thinking is active!).
  4. **Dynamic `max_tokens`:** Use model capability output limit (e.g., `model.maxOutputTokens.coerceIn(4096, 16384)` instead of hardcoded `8192`).
  5. **Strict turn alternation & `tool_result` mapping:** Convert `ChatTurn(role = "tool")` into a `"user"` message containing `tool_result` content blocks (`{"type":"tool_result","tool_use_id":"...","content":"...","is_error":true|false}`). Merge consecutive `"user"` messages if needed so Anthropic never sees two adjacent `"user"` turns.
  6. **Inspect `stop_reason`:** Branch explicitly on `end_turn`, `max_tokens`, `tool_use`, `pause_turn`, `refusal`, `stop_sequence`.
  7. **Prompt caching:** Place `"cache_control": {"type": "ephemeral"}` at the end of the **static** system prompt and tool definitions array (never mutate early prefix bytes per turn).
  8. **Add transient retry (429/529/5xx with backoff)** respecting `Retry-After`.
  9. **Serialize errors & surface non-image dropped attachments** (same as `T2.3`).
- **DO NOT:** Never alter `signature` or `redacted_thinking.data`. Never send `tool_use` without a matching `tool_result` in the immediately following `user` message.

---

### Ticket `T2.5` — Gemini Web Session Contract, Context, Binding Hygiene & Wire Fixes (`C2`, `PR2`, `PF5`, `PF6`, `PF7`)
- **Severity:** CRITICAL
- **Files:**
  1. `app/src/main/java/com/example/gemini/android/UnifiedGeminiProviderAdapter.kt` (lines `170–290`, `311–314`, `353–443`, `450–503`)
  2. `app/src/main/java/com/example/gemini/android/WebSessionGeminiClient.kt` (lines `318–329`, `428–463`, `545–577`, `634–687`, `724–734`)
  3. `gemini-protocol/src/main/kotlin/com/example/gemini/protocol/FramedStreamParser.kt` (lines `56–65`)
  4. `gemini-protocol/src/main/kotlin/com/example/gemini/protocol/GeminiProtocolConstants.kt` (lines `137–195`)
  5. `gemini-protocol/src/main/kotlin/com/example/gemini/protocol/BootstrapParser.kt` (lines `104–142`)
- **Exact fixes:**
  1. **Compact tool parameter schemas (`C2`):** In `adaptSystemPromptForWebSession` (`484–488`), inject the **compact JSON parameter manifest** from `AioToolRegistry.kt:218–288` trimmed to the **active** tool set (never just bare tool names!). Include the active tool schema note on bound follow-up turns (`281–282`) when tools changed or on tool-loop rounds.
  2. **Preserve context (`PR2`):** In `adaptSystemPromptForWebSession`, stop silently dropping `activeSourceContent`, `activeMemorySliceXml`, `pastedArtifacts`, `domainSkillsBlock`, and `stagedWorkflowInstruction` (budget them cleanly instead of discarding them).
  3. **Stop polluting real Gemini.google.com history (`PR2`):** On internal agentic tool-loop rounds (when feeding raw `[TOOL OUTPUTS]`), either execute unbound ephemeral turns OR clearly label/keep tool transcripts isolated so the user's real Gemini Web chat history isn't spammed with raw file dumps and `tailRecitation`.
  4. **Delete stale bindings (`PR2`):** Whenever `retriedAsFreshNeeded` fires (`397–402, 435–443`), AND on `editAndResend` / `regenerateLastResponse`, call `remoteBindingDao.deleteForConversation(convId)`.
  5. **Attachment upload failure (`PR2`, lines `241–247`):** If `uploadFileForChat` returns `null`, emit an explicit error/warning instead of silently dropping the user's attachment.
  6. **Terminal guard in collector (`PR2`, lines `396–421`):** Track `var terminalEmitted = false`; on `GeminiEvent.Error`, set `terminalEmitted = true` and ignore any trailing `Done`/duplicate `Error`.
  7. **Pass immutable `AccountRef` (`PF6`):** Eliminate mutable `webSessionClient.setActiveAccount(activeAcct)` before `send()`! Pass `account: WebAccount` directly on `SendRequest` / `usage(account)` so concurrent calls cannot race across accounts.
  8. **Stop silent account switch (`PF6`, lines `196–203`):** If the user's selected account is unhealthy/expired, respect `webSessionLimitPolicy` (`ASK_ME` -> error/prompt user; `AUTO_SWITCH` -> switch AND emit a visible notice naming both accounts).
  9. **Break reader loop on errors (`PF7`, lines `449–463`):** On `TOKEN_STALE`, `BUSY`, or `terminalError` inside `wrb.fr`, immediately break/close the response stream instead of reading until the 120s timeout.
  10. **Stop empty heartbeats from defeating watchdog (`PF7`, `UnifiedGeminiProviderAdapter.kt:311–314`):** Do NOT emit empty `NormalizedStreamEvent.Delta()` for `GeminiEvent.Status` events (or add a dedicated `NormalizedStreamEvent.Status(message)` that updates UI status text WITHOUT calling `watchdog.markStreamActivity()`!).
  11. **Stop promoting truncated timeout buffers to `Done` (`PF7`, lines `634–687`):** On `SocketTimeoutException` / `IOException`, emit `GeminiEvent.Error(isTimeout = true, partialText = salvaged)` instead of `GeminiEvent.Done` — let the UI show `"Interrupted — partial response preserved [Retry]"`.
  12. **Inspect `frameAccumulator` in `FramedStreamParser.finish()` (`PF7`, lines `56–65`):** If `frameAccumulator.isNotBlank()` at EOF, emit `ProtocolError("Truncated trailing JSON frame")` instead of dropping it silently.
  13. **Model header hashes (`PF5`) & `isAlwaysAvailable` (`C6`):**
      - Audit and document exact JSPB header hashes verified from live `BootstrapParser` payloads; remove duplicate mismatched aliases (`gemini-4-helium` vs `gemini-4-hydrogen`, `gemini-3.0-pro` vs `gemini-deep-research`) unless live account bootstrap actually returns distinct hashes.
      - Remove hardcoded `isAlwaysAvailable = true` flags in `BootstrapParser.kt:104–142` and `GeminiProtocolConstants.kt:137–193`.
- **DO NOT:**
  - Do NOT promote socket timeouts to `GeminiEvent.Done`.
  - Do NOT mutate shared `activeAccount` before async `channelFlow` execution.

---

### Ticket `T2.6` — Single-Pass `ContextManager` + Coherent Failover Policy (`PF1`, `PF2`, `PF3`, `PF4`)
- **Severity:** HIGH
- **Files:**
  1. `app/src/main/java/com/example/ai/ConversationContextCompactor.kt` (lines `67–97`)
  2. `app/src/main/java/com/example/ai/OpenRouterAdapter.kt` (remove line `297` double compaction)
  3. `app/src/main/java/com/example/ai/OpenAiCompatibleAdapter.kt` (remove line `150` double compaction)
  4. `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (lines `3503–3624`, `3717–3964`, `4247`, `5106–5145`)
- **Exact fix:**
  1. **Fix `subList` bug (`PF1`, `ConversationContextCompactor.kt:88–90`):** Copy `val olderTurns = sanitizedMessages.subList(...).toMutableList()` (never mutate a live `subList` view while indexing `sanitizedMessages`!).
  2. **Single-pass compaction (`PF1`):** Run compaction **EXACTLY ONCE** in `ChatViewModel` (for ALL providers including Anthropic!) before invoking any adapter. Remove adapter-level `compactForRequest` calls in `OpenRouterAdapter` and `OpenAiCompatibleAdapter`.
  3. **Canonical cache-stable prefix ordering:**
     `[1. Static system prompt + invariants]` -> `[2. Sorted static tool definitions]` -> `[3. Pinned project brief / memory slice]` -> `[4. Compacted earlier summary]` -> `[5. Recent turns]` -> `[6. Dynamic tail / current user turn]`.
     Never inject per-turn timestamps or random IDs into sections 1–2 (preserves prompt cache hit rate!).
  4. **Fix `ProgressiveContextReader` truncation (`PF2`, lines `3541–3545`):** Keep full compacted recent history and text attachment summaries rather than blindly slicing `takeLast(2)` at 450 chars.
  5. **Single coherent failover policy (`PF3`):**
     - Remove hardcoded `val allowAutoFallback = true` (`3624`)! Read from user preference (`FailoverPolicy.ASK_ME` / `AUTO_SWITCH` / `FAIL_FAST`, default `ASK_ME` or explicit UI setting).
     - Track `triedModelKeys: MutableSet<String>` across round 1 AND round 2+ to prevent oscillation.
     - On mid-loop switch, **rebuild `systemPrompt` for the new model/provider**, stop passing the old provider's `convId` Web binding, AND pass the **actual final `currentLoopModel` / `currentLoopAdapter`** into `runPostStreamVerificationAndSave` (`3963–3964`)!
  6. **Accurate error classification (`PF4`, lines `3721–3811`):**
     - Set `receivedError = streamError != null` (even if partial text arrived! Save partial text with an explicit interrupted/error banner + retry action).
     - Remove `"limit" in errLower` (`3727`)! Classify `RATE_LIMIT` **only** on HTTP `429`, `RESOURCE_EXHAUSTED`, `"rate limit"`, `"rate_limit"`, `"quota exceeded"`, `"too many requests"` — never on `"context limit"`, `"time limit"`, or `"token limit"`.
     - Report the **latest** account's `streamError` / `retryAfterMs` when `AUTO_SWITCH` fails on account #2 (`3739–3772`), and record actual `attemptCount` (never hardcoded `2`) in `_emptyReplyPrompt`.

---

## 5. Phase 3 — Dusk Workspace, CI Builds, Dependency Fetcher, Creative Truthfulness & Memory

### Ticket `T3.1` — Fix `DuskProjectCompiler` Kotlin/JS Lexer & Persist Retry Counts (`C4`, `DT4`)
- **Severity:** CRITICAL
- **File:** `app/src/main/java/com/example/engine/DuskProjectCompiler.kt` (lines `69–70`, `186–215`, `294–431`)
- **Exact fix for `checkCodeDelimiters`:**
  1. **Kotlin nested block comments:** Replace `var inBlockComment = false` with `var blockCommentDepth = 0` when `isKotlin == true` (`/*` increments, `*/` decrements).
  2. **Kotlin backticked identifiers:** Only enter `inTemplate` on `` ` `` when `!isCss && !isKotlin`. (In Kotlin, `` fun `my test`() `` toggles backtick identifier mode ended by the next `` ` `` on the same line, with NO template interpolation!)
  3. **Kotlin raw triple-quoted strings (`"""`):** On closing `"""`, consume greedy extra `"` quotes (e.g., `""""` = 1 literal `"` + closing `"""` — leave `inTripleDouble = false` and do NOT flip `inDouble = true`!).
  4. **String interpolation nesting (`"..."` in Kotlin & `` `...` `` in JS/TS):** Maintain a stack `sealed class LexFrame`:
     - `StringLit(delim, isTriple)`
     - `TemplateExpr(braceDepth)` (entered on `${` inside Kotlin `"..."`/`"""..."""` or JS `` `...` ``; pops back to enclosing `StringLit` when `}` brings `braceDepth` to `0`!)
     Using a small explicit stack cleanly parses `"user=${map["name"] ?: "anon"}"` and `` `hello ${fn("a{b}")}` `` with zero false positives!
  5. **Unclosed JS/TS single-quoted strings:** At newline (for non-raw) and at EOF, emit `ERROR` if `inSingle` is still true.
  6. **Placeholder scan (`186–215`):** Reuse the same lexer state (skip string literals) instead of naive `startsWith("/*")` / `contains("*/")`.
  7. **Persist retry counts (`69–70`):** Persist `lastFailedHashByProject` and `retryCountByProject` into Room or `.aio/compiler_state.json` (not in-memory `ConcurrentHashMap`).
  8. **Honest naming:** Document clearly in tool output that `dusk_check` performs **static structure/delimiter/XML/JSON validation** (NOT full `kotlinc`/`tsc` semantic compilation).
- **Verification:** Add unit tests in `DuskProjectCompilerLexerTest.kt` for all 5 Kotlin/JS edge cases: nested interpolation quotes, `""""` raw string, `/* /* nested */ */`, `` fun `my test`() ``, unclosed JS `'abc`.

---

### Ticket `T3.2` — Fix `dusk rollback`, `AioPatchEngine` Silent Drift & Project Scoping (`DT2`, `DT3`)
- **Severity:** HIGH
- **Files:** `app/src/main/java/com/example/engine/AioLocalShellEngine.kt` (lines `1008–1019`), `app/src/main/java/com/example/engine/AioPatchEngine.kt` (lines `649–894`)
- **Exact fix:**
  1. **`AioLocalShellEngine.kt:1008–1019`:** Replace raw VFS/fileCache write inside `dusk rollback` with a direct delegation call to `patchEngine.rollbackFile(...)` (so it validates syntax, snapshots overwritten content to `.history/`, logs `patchJournalDao`, syncs `DevFileEntity`/`CreationCheckpointEntity`, and refreshes `repo_map` + `AIO_INDEX`).
  2. **`AioPatchEngine.kt:802–803`:** In `syncDevFileAndCheckpoint`, **DELETE** the cross-project fallback `it.path.equals(filePath, ignoreCase = true)` across all projects! Match strictly by `projectId` AND normalized `path` (if no matching `DevFileEntity` exists for that `projectId`, create a new one or log a warning — NEVER overwrite another project's file!).
  3. **`AioPatchEngine.kt:715–773`:** Stop swallowing disk/VFS/index failures in silent `runCatching { ... }`. Collect any failure into `warnings: MutableList<String>`; if `snapshotBeforeWrite` or `syncSourceFileToVfs` fails, return `success = false` (or `status = "partial_failure"` with exact error details — never silently `applied`).
- **Verification:** Unit test patching `src/index.html` in Project B when Project A also has `src/index.html`: verify Project A's `DevFileEntity` is untouched. Unit test `dusk rollback` verifies a `.history/` backup and `patchJournalDao` row are created.

---

### Ticket `T3.3` — Add Transactional `delete_file` & `move_file` Tools (`H2`)
- **Severity:** HIGH
- **Files:** `app/src/main/java/com/example/engine/AioToolRegistry.kt`, `app/src/main/java/com/example/engine/AioToolExecutor.kt`, `app/src/main/java/com/example/engine/PlanRoadmapManager.kt`
- **Exact fix:**
  1. Register two new `WRITE_OR_EXTERNAL` tools in `AioToolRegistry` (with JSON schemas + compact manifest entries):
     - `delete_file` (`{"path": "string", "reason": "string"}`)
     - `move_file` (`{"source_path": "string", "dest_path": "string", "overwrite": false}`)
  2. Implement both inside `executeWriteOrExternalTool` (guarded by `authorizeAndGuard` + `planRoadmapManager.guardToolExecution`):
     - Reject path traversal (`..`, absolute paths outside project root).
     - Snapshot removed/overwritten files into `.history/` before mutating.
     - Log to `patchJournalDao`.
     - Update/remove rows in `file_cache` (using `projectId` + `path` from `T0.4`!), `dev_files`, and refresh `repo_map` + `AIO_INDEX`.
  3. Ensure `delete_file` and `move_file` are in `PLAN_MODE_MUTATION_TOOLS` and `WORK_MUTATION_TOOLS` (already included in `T1.7`).

---

### Ticket `T3.4` — Fix `DuskDependencyFetcher` Redirect Bypass & Dead Cache (`DT5`)
- **Severity:** HIGH
- **Files:** `app/src/main/java/com/example/engine/DuskDependencyFetcher.kt` (lines `27–83`), `app/src/main/java/com/example/engine/DuskBackgroundBuildManager.kt` (lines `35–95`)
- **Exact fix (`DuskDependencyFetcher.kt`):**
  1. Build the OkHttpClient with `.followRedirects(false)` and `.followSslRedirects(false)`.
  2. Handle `301/302/303/307/308` manually (max 3 hops): resolve the `Location` URL, require `https://`, and **re-validate `host in allowedHosts` on every single hop** before requesting! (Also block redirects to `localhost`, `127.0.0.1`, `10.*`, `169.254.*`, `172.16–31.*`, `192.168.*` private IPs.)
  3. Check the return value of `tmp.renameTo(target)` (`73`) — if `false`, fall back to atomic `Files.move(tmp.toPath(), target.toPath(), REPLACE_EXISTING)` or delete `tmp` and return failure (never return success if the move failed!).
- **Exact fix (`DuskBackgroundBuildManager.kt`):**
  1. Track active `Job` per `projectId` (`ConcurrentHashMap<String, Job>`) and cancel the prior job on a new build trigger for the same project (preventing out-of-order `_status` overwrites).
  2. Do **NOT** report `"Checks passed"` when a dependency fetch fails — report explicit `status = FAILED_DEPS` (or `WARNING` with exact failed package name & HTTP status).
  3. Either mount fetched JS/CSS packages into VFS/`vendor/` so `DuskProjectCompiler` & `ProjectWebViewLoader` actually consume them, OR clearly label unsupported native Maven/npm builds as `"Requires Cloud CI build"` rather than downloading into a dead cache.
- **DO NOT:** Do NOT leave OkHttp's default redirect-following enabled on host-allowlisted clients.

---

### Ticket `T3.5` — Fix Android CI Workflow, Duplicate Triggers, Stale Run ID & APK Download (`C5`, `CI1`)
- **Severity:** CRITICAL
- **Files:**
  1. `app/src/main/java/com/example/engine/WorkspaceTemplates.kt` (`ANDROID_BUILD_WORKFLOW_YML`, lines `137–177`)
  2. `app/src/main/java/com/example/engine/AioToolExecutor.kt` (`dusk_build_apk`, lines `2759–2876`)
  3. `app/src/main/java/com/example/engine/AioSandboxVfs.kt` (`buildAndroidCleanArchTemplate`, lines `1684–1722`)
- **Exact fix (`WorkspaceTemplates.kt` — `ANDROID_BUILD_WORKFLOW_YML`):**
  1. Trigger ONLY via `workflow_dispatch:` (remove `on: push` so pushing + dispatching never launches two competing 20-minute builds!).
  2. Provision Android SDK explicitly using `android-actions/setup-android@v3`!
  3. Prefer `./gradlew` when present (fallback to `gradle` only if no wrapper exists), add `--stacktrace --no-daemon`, and fail upload if **zero** APKs were produced (`if-no-files-found: error`!):
     ```yaml
     name: AIO Dusk Android APK Build

     on:
       workflow_dispatch:

     permissions:
       contents: read

     jobs:
       build_android_apk:
         runs-on: ubuntu-latest
         timeout-minutes: 25
         steps:
           - name: Checkout repository
             uses: actions/checkout@v4

           - name: Set up JDK 17
             uses: actions/setup-java@v4
             with:
               distribution: temurin
               java-version: "17"

           - name: Set up Android SDK
             uses: android-actions/setup-android@v3

           - name: Set up Gradle
             uses: gradle/actions/setup-gradle@v4

           - name: Build Debug APK & Run Unit Tests
             run: |
               if [ -f ./gradlew ]; then
                 chmod +x ./gradlew
                 ./gradlew assembleDebug testDebugUnitTest --no-daemon --stacktrace
               else
                 gradle assembleDebug testDebugUnitTest --no-daemon --stacktrace
               fi

           - name: Upload Built APK Artifact
             uses: actions/upload-artifact@v4
             with:
               name: dusk-android-debug-apk
               path: app/build/outputs/apk/debug/*.apk
               if-no-files-found: error
     ```
  4. Align `buildAndroidCleanArchTemplate` (`AioSandboxVfs.kt`) with valid `compileSdk`/`agp`/`kotlin` versions, include `gradle/wrapper/gradle-wrapper.properties` matching the installed Gradle version, and include `<uses-permission android:name="android.permission.INTERNET" />` when needed.
- **Exact fix (`AioToolExecutor.kt` — `dusk_build_apk`, lines `2759–2876`):**
  1. Before dispatching, query existing runs and record `val previousTopRunId = runsBefore.firstOrNull()?.id`.
  2. Check `if (dispatchRes.isFailure)` IMMEDIATELY and return `success = false` with the exact error — never read an old run!
  3. After dispatch, wait/poll for a run with `run.id != previousTopRunId` (never blindly take `runs.firstOrNull()`!).
  4. In `action == "status" | "logs"`, treat ALL non-success terminal conclusions (`failure`, `cancelled`, `timed_out`, `action_required`, `startup_failure`, `stale`) as `success = false, syntaxOk = false` with the exact conclusion string!
  5. When a run succeeds (`conclusion == "success"`), add an artifact download step (`action == "download"` or automatic download) that fetches the GitHub Actions `.apk` zip artifact, extracts `*.apk` into app-private `filesDir/builds/<projectId>/`, verifies zip/APK integrity, and returns the local path + byte size for installation/export!
- **DO NOT:** Never keep `if-no-files-found: warn`. Never keep both `push:` and explicit `triggerWorkflow(...)`.

---

### Ticket `T3.6` — Fix `OffloadSyncWorker` Retry & Canonical Workspace ID (`CI2`)
- **Severity:** MEDIUM
- **File:** `app/src/main/java/com/example/engine/OffloadSyncWorker.kt` (lines `49–65`, `95–119`, `148`, `158`, `163`)
- **Exact fix:**
  1. Replace inconsistent fallbacks (`"ws_ark_studio"`, `"default_project"`) with a single shared constant `AioDefaults.DEFAULT_WORKSPACE_ID = "ws_aio_dev"` (read actual `workspaceId`/`projectId` from `OffloadedTaskEntity` first).
  2. In `doWork()` for both `OffloadSyncWorker` (`148`) and `CloudSyncWorker` (`163`):
     - Return `Result.retry()` on transient network/5xx/429 errors (letting WorkManager apply exponential backoff).
     - Return `Result.failure()` (and mark the task `FAILED` with error message) after terminal `401/403/404` errors or `runAttemptCount >= 5` — stop polling forever every `4.5s`/`18s`!
  3. When registering a verified artifact in Creations, also upsert its `FileCacheEntity` (`projectId`, `path`) and sync to VFS so Dusk sees the finished file.

---

### Ticket `T3.7` — Truthful `preview_verify`, `OffscreenCreationInspector` & APK Builder (`H3`, `DT6`, `DT7`)
- **Severity:** HIGH
- **Files:**
  1. `app/src/main/java/com/example/engine/AioToolExecutor.kt` (lines `1006–1012`)
  2. `app/src/main/java/com/example/engine/OffscreenCreationInspector.kt` (lines `62`, `169`, `192`, `205`, `264–273`)
  3. `app/src/main/java/com/example/engine/AioApkBuilderAndSigner.kt` (lines `48–219`)
- **Exact fix:**
  1. **`preview_verify` (`AioToolExecutor.kt:1006–1012`):**
     - If `inspectReport == null`, return `success = false` (or `warning`), `runtime_verified = false`, summary `"Static checks passed, but runtime WebView verification did NOT run (unavailable/timed out)."`. Never report `"Preview verified clean"` when `inspectReport == null`!
  2. **`OffscreenCreationInspector.kt`:**
     - Line `192`: Use `View.LAYER_TYPE_HARDWARE` when hardware acceleration / WebGL is detected (or clearly mark `webgl_skipped_software_layer = true` instead of falsely reporting a blank canvas bug!).
     - Line `169` & `AioApkBuilderAndSigner.kt:121–122`: Replace brittle `contains("THREE", ignoreCase = false)` with a real JS import/global regex (e.g., `Regex("""\bTHREE\s*\.\s*(Scene|WebGLRenderer|PerspectiveCamera)|from\s+['"]three['"]|three(\.min)?\.js""")`).
     - Line `205`: Set `settings.safeBrowsingEnabled = true`.
     - Lines `264–273`: Do **NOT** return fake empty HTTP `200` for blocked external CDN fetches! Collect the blocked URLs into `missingExternalDependencies: List<String>` and return `404`/blocked so missing dependencies are honestly surfaced.
     - Line `62`: Only flag `emojiUiCount > 0` as a warning (NOT `hasIssues = true` failure) when the user prompt did **not** request emojis.
  3. **`AioApkBuilderAndSigner.kt`:**
     - Clearly label local wrapper APK output as `"WebView Wrapper APK (HTML/JS only — use Cloud CI for Kotlin/Compose)"` in UI & tool output.
     - Line `62`: Replace hardcoded `KEYSTORE_PASS = "aio-signer-key-v1"` with a per-install random password generated via `SecureRandom` and stored in `EncryptedKeyVault` (migrating/keeping existing keystore compatibility only if an old keystore already exists on disk).
     - Lines `166–219`: Strip JS/HTML comments before permission-keyword scanning so comments don't inject unused Android permissions into `AndroidManifest.xml`.

---

### Ticket `T3.8` — Honest Creative Media Labeling & Clean Automatic Memory Capture (`CR1`, `MEM1`)
- **Severity:** HIGH (Honesty & memory hygiene)
- **Files:**
  1. `app/src/main/java/com/example/engine/AioToolExecutor.kt` (lines `1312–1545`)
  2. `app/src/main/java/com/example/ai/WorkspacePreferenceMemorySynthesizer.kt` (lines `19–50`, `88`)
  3. `app/src/main/java/com/example/engine/DreamingConsolidationWorker.kt` (lines `109–117`)
- **Exact fix:**
  1. **`generate_image` (`1312–1408`):**
     - Do **NOT** silently route Gemini image requests to Pollinations.ai!
     - Use the account's live-discovered image model (via Gemini API `responseModalities: ["TEXT", "IMAGE"]` + `imageConfig` — e.g., `gemini-3-pro-image` / `gemini-3.1-flash-image` / account-listed image model) when configured.
     - If no cloud image model is available, either return an explicit error explaining no image provider is configured, OR only call Pollinations.ai when the user explicitly toggles `"Allow free third-party Pollinations.ai fallback"`, and record `"provider": "pollinations.ai"` honestly in metadata + UI caption.
  2. **`generate_voice_audio` (`1410–1479`):**
     - Do **NOT** silently substitute on-device Android TTS while storing `{"voice": "$requestedGeminiVoice"}` in metadata!
     - Write the **actual** engine & voice used (`"engine": "android_local_tts"` vs `"gemini_tts"`) and tell the user clearly when local TTS fallback was used.
  3. **`generate_music_track` (`1481–1545`):**
     - Rename/label honestly in tool schema, UI card, and returned summary as `"procedural_synth_wav"` (`AioSongSynthesizer` — offline chords/bass/drums synth, **NOT** AI/Lyria music generation) until a real music API is integrated.
  4. **`WorkspacePreferenceMemorySynthesizer.kt` (`19–50`, `88`):**
     - Delete hardcoded developer-complaint regexes (`"no_ark_engine"`, `"sudnt"`, `"yapping"`, `"yap"`, `"no one-shot html"`).
     - Stop injecting raw `priorUserPrompts` across unrelated chats/projects into global `<user_memory>`.
  5. **`DreamingConsolidationWorker.kt` (`109–117`):**
     - Stop promoting any casual message containing `"always "`, `"never "`, `"use "`, `"prefer "`, `"theme"`, `"palette"`, or `"architecture"` into a persistent project `"decision"`. Only extract explicit preference statements from `PROJECT_BUILD` / `PLAN_MODE` conversations OR require user confirmation / explicit `save_memory` tool call.

---

## 6. Phase 4 — Wire Existing Orphans, Warning Cleanup & Contract Tests

### Ticket `T4.1` — Wire Orphaned `WorkSummarySheet` (`U1`)
- **Files:** `app/src/main/java/com/example/ui/screens/ChatScreen.kt` (lines `1540`, `1773`), `app/src/main/java/com/example/ui/components/WorkSummarySheet.kt` (line `50`)
- **Fix:** Wire the existing 4-tab **Steps | Files | Checks | Thinking** `WorkSummarySheet` fed from Room `AgentEvent` rows (`agentEventCoordinator`) in place of (or unified with) the legacy `SummarySheetConfig` sheet. Ensure empty states are clear for each tab.

### Ticket `T4.2` — Start `GeminiForegroundTurnService` for Long Builds (`U2`)
- **Files:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt`, `app/src/main/java/com/example/gemini/android/GeminiForegroundTurnService.kt`
- **Fix:** Start the foreground service when a `PROJECT_BUILD` / multi-round tool loop begins (checking `POST_NOTIFICATIONS` gracefully on API 33+), update notification progress per tool round, and stop it cleanly in `finally`.

### Ticket `T4.3` — Invoke `CrashRecoveryCoordinator.findInterruptedRuns()` on Launch (`U3`)
- **Files:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt` (or `MainActivity`), `app/src/main/java/com/example/ui/AioAppShell.kt`
- **Fix:** Query `findInterruptedRuns()` once on startup. If any `RUNNING` runs remain from a prior crash/kill, display a non-blocking banner with `[Resume]` / `[Dismiss]` actions (marking dismissed runs `CANCELLED` in Room so the banner never reappears).

### Ticket `T4.4` — Unreachable Branch & Compiler Warning Cleanup (`U4`, `U5`)
- **Files:**
  - `ChatViewModel.kt:3570` — remove unreachable branch warned by Kotlin compiler.
  - `GeminiFirebaseAdapter.kt:1814` — wrap `FirebaseApp.getInstance()` in `try { FirebaseApp.getInstance(); true } catch (_: IllegalStateException) { false }` (currently always `true` or throws!).
  - `WebViewBridgeSecurity.kt:49` — add `else -> false` to make `when` exhaustive.
  - `AioLocalShellEngine.kt:952–955` — remove unnecessary `?.` on non-null `VfsManifest`.
  - `UniversalVoiceEngine.kt:508` — add `@OptIn(ExperimentalCoroutinesApi::class)`.

### Ticket `T4.5` — Automated Contract & Regression Test Suite (`P16`)
Create focused local JVM/Robolectric tests under `app/src/test/java/com/example/` (no emulator/ADB required):

1. **`ProviderWireContractTest.kt`** (chunk-chopped SSE/framed-stream fixtures):
   - **Gemini REST/SDK:** `thoughtSignature` captured and replayed verbatim; `google_search` + `functionDeclarations` coexist; nested `required` preserved; dedupe by `id` (not content).
   - **OpenAI/OpenRouter:** `stream_options.include_usage = true`; final chunk `choices: []` + `usage` parsed without crash; fragmented `delta.tool_calls` accumulated by `index`; `reasoning_details` preserved; `400` does NOT silently strip tools.
   - **Anthropic:** `content_block_start/delta/stop` by index; `thinking` + `signature` + `redacted_thinking` preserved; `tool_result` + `is_error: true` paired in next `user` message; `stop_reason` mapped.
   - **FramedStreamParser / WebSession:** truncated trailing `frameAccumulator` emits `ProtocolError`; `TOKEN_STALE` breaks reader loop; timeout with 200-char buffer emits `Error(isTimeout = true)` (NOT `Done`); `Status` event does not reset stall watchdog.
2. **`ToolLoopAndPlanRegressionTest.kt`:**
   - 10 write calls in one round: calls 7–10 NOT poisoned.
   - Round 2 provider error: surfaced explicitly in output, never masked as success.
   - `dismissPlanProposal()`, `selectConversation()`, `startNewConversation()`, `regenerateLastResponse()`, `editAndResend()` all clear `_pendingPlanProposal`.
   - `proceedWithPlan()` contains zero `"do not emit raw XML tool calls"` text.
   - `finally` preserves `_roadmapState` when `blockedPoint != null`.
   - `write_files_batch` and mutating `shell` commands blocked in `PLAN` phase and checked against later points' deliverables.
   - `PlanRoadmapManager`: `;` in `checkHint`/`deliverable` round-trips cleanly; `retryCount` persists across rehydrate; concurrent updates don't lose writes.
3. **`DuskAndSecurityRegressionTest.kt`:**
   - `DuskProjectCompilerLexerTest`: Kotlin nested string interpolation, `""""`, nested `/* /* */ */`, backtick identifiers, unclosed JS `'...'`.
   - `AioToolExecutor`: malformed JSON returns `isError = true` (not `{}`); `"type": "shell"` arg on `read_file` rejected/ignored; `preview_verify` with `inspectReport == null` returns `runtime_verified = false`.
   - `AioPatchEngine`: patching `src/index.html` in Project B never overwrites Project A.
   - `DuskDependencyFetcher`: HTTP 302 redirect to non-allowlisted host is blocked.
   - `WebSessionVault`: Keystore failure fails closed (zero plaintext written, corrupted ciphertext purged).
   - `LocalMediaStreamingProxy`: suffix `Range: bytes=-500`, malformed `Range` -> `416`, account-scoped cache keys, oversized `data:` -> `413`.
   - `RoomMigration12To13Test`: two projects store `src/index.html` in `file_cache` simultaneously; two providers store same `modelId` in `recent_models` simultaneously.
   - `TurnIntentRouterTest` & `DeviceIntentRouter`: casual chat/story/music prompts stay out of coding pipeline; `"start an article"` does not trigger artwork card; `"build a web app to play music and check storage"` returns `null` from `DeviceIntentRouter`.

---

## 7. Incremental Decomposition Guide (Do ONLY Alongside Active Tickets — No Big-Bang Rewrite)

Once Phases 0–4 are green, split the overloaded god-files gradually to prevent regressions:
1. **`ChatViewModel.kt` (6,545 lines):**
   - Extract `ToolLoopRunner.kt` (signature tracking, round loop, budget/watchdog, unified `recordExecutedToolResult`)
   - Extract `PlanSessionCoordinator.kt` (proposal lifecycle, conversation scoping, `proceedWithPlan`/`revisePlan`/`dismissPlanProposal`)
   - Extract `StreamExecutionCoordinator.kt` (single-pass compaction, `TurnIntentRouter`, failover policy, error classification)
2. **`AioToolExecutor.kt` (2,945 lines):**
   - Split into `WorkspaceFileToolHandler.kt`, `DuskBuildToolHandler.kt`, `MediaToolHandler.kt`, `CloudToolHandler.kt`, `PlanToolHandler.kt` behind one shared `authorizeAndGuard(...)` dispatcher.
3. **`ChatScreen.kt` (4,228 lines):**
   - Extract `PlanProposalBanner.kt`, `MessageListContent.kt`, `ComposerFooterBar.kt`.

---

## 8. Master Release-Readiness Checklist (Sign-Off Gate)

Do **NOT** declare AIO Mobile v0.1.x mature or ready until every box below is verified:

- [ ] Codespace daemon rejects missing/invalid Bearer tokens with `401` and unset token with `503` (`T0.1`).
- [ ] Cross-project `https://p-other.aio.local/` request returns `403`, CORS is origin-scoped, WebView `onPermissionRequest` validates origin + manifest + user prompt (`T0.2`).
- [ ] Zero references to `_jvm_fb_key` remain anywhere in `app/src/main/` (`T0.3`).
- [ ] `AioDatabase` is at version `13` with exported `13.json` schema and composite PKs on `file_cache` and `recent_models` (`T0.4`).
- [ ] Zero mutating/shell/media tools execute inside `executeReadTool`; malformed JSON returns `isError = true` (`T0.5`).
- [ ] All 10+ multi-file writes in a single turn execute or defer cleanly without poisoning (`T1.1`).
- [ ] Mid-loop provider errors are displayed explicitly and never masked as completed summaries (`T1.2`).
- [ ] Clicking `X` on the Plan Proposal card actually dismisses it immediately and persists dismissal; switching/new chats clear it; mode chips stay visible (`T1.5`).
- [ ] `proceedWithPlan()` has zero `"do not emit raw XML tool calls"` contradiction (`T1.6`).
- [ ] Casual chat & creative text send minimal non-coding prompts; `"start an article"` does not show `"Creating Artwork"` (`T1.9`).
- [ ] Gemini `thoughtSignature`, Anthropic `thinking`+`signature`+`redacted_thinking`, OpenRouter `reasoning_details`+`stream_options` all pass contract tests (`T2.1`–`T2.4`).
- [ ] Web Session receives compact active tool schemas, never promotes timeouts to `Done`, and breaks reader loop on `TOKEN_STALE` (`T2.5`).
- [ ] Single-pass compaction runs once per turn across all providers; `allowAutoFallback` respects user settings (`T2.6`).
- [ ] `DuskProjectCompiler` passes all 5 Kotlin/JS lexer edge-case tests (`T3.1`).
- [ ] `dusk_build_apk` triggers exactly ONE workflow run, uses `setup-android@v3` + `if-no-files-found: error`, checks `previousTopRunId`, catches non-success conclusions, and downloads the `.apk` (`T3.5`).
- [ ] `preview_verify` returns `runtime_verified = false` when `inspectReport == null` (`T3.7`).
- [ ] Image/voice/music tools honestly report their real engine/provider with zero silent third-party/local masquerading (`T3.8`).
- [ ] `WorkSummarySheet`, `GeminiForegroundTurnService`, and `findInterruptedRuns()` are wired (`T4.1`–`T4.3`).
- [ ] `./gradlew :app:testDebugUnitTest --console=plain` passes ALL new tests with zero new regressions (only the 4 pre-existing `StudioFixesAndFallbacksTest` failures tracked separately unless fixed).
