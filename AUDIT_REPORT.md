# AIO v6 Codebase Audit Report

Every entry below records concrete findings observed in source code, screenshots, or automated tests, along with the exact fix applied in AIO v6.

## Summary of Fixes by Severity

### Critical — Security & Privacy
1. **Bearer token left exposed after redaction ordering bug**
   - **File:** `app/src/main/java/com/example/core/stability/AioDiagnosticsLogger.kt` (lines 61–69)
   - **Evidence:** Discovered by `AioV6ProtocolAndStabilityTest` (`redacts cookies auth headers and api keys in diagnostics`). Matching `authorization:` before `Bearer <token>` replaced the word `Bearer` and left the token payload intact.
   - **Fix:** Reordered `Bearer\s+...` redaction ahead of generic header redaction. Re-verified in JVM unit test (`PASS`).

2. **Sensitive vault & diagnostic stores eligible for Android backup**
   - **Files:** `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
   - **Fix:** Excluded `aio_gemini_web_vault.xml`, `aio_stability_state.xml`, `request_journals`, and `diagnostics` from cloud backup and device transfer.

3. **WebView sign-in isolation**
   - **File:** `app/src/main/java/com/example/gemini/android/GeminiWebSignInDialog.kt`
   - **Fix:** Zero JavaScript interfaces exposed; host-restricted to Google/Gemini domains; cookie jar cleared before and after capture to prevent multi-account bleed.

### High — Reliability, Failover & Data Safety
4. **Silent cross-provider failover on rate limit / failure**
   - **Files:** `app/src/main/java/com/example/viewmodel/ChatViewModel.kt`, `app/src/main/java/com/example/ai/ModelRouter.kt`, `app/src/main/java/com/example/engine/AioModelCapabilityRouter.kt`
   - **Fix:** Removed silent cross-provider failover loop. Pause card (`HighDemandPauseState`) now displays explicit user choices (`Retry`, `Switch account`, `Choose another model`) in both casual and Developer modes.

5. **Pollinations HTTP 402 retry storm**
   - **File:** `app/src/main/java/com/example/ai/PollinationsAdapter.kt`
   - **Fix:** Added `PollinationsRequestCoordinator.recordPaymentRequired()` (15-minute block) and short-circuit check prior to routing. Verified in JVM unit test (`PASS`).

6. **Escaped quotes dropping Gemini remote chat IDs**
   - **File:** `app/src/main/java/com/example/gemini/protocol/GeminiWebProtocol.kt` (lines 238–252)
   - **Evidence:** Discovered by `AioV6ProtocolAndStabilityTest` (`stream frame parser diffs cumulative text deltas and extracts remote ids`). Inside `wrb.fr` JSON envelopes, `c_`/`r_`/`rc_` IDs are escaped (`\"c_...\"`), so scanning only the raw chunk missed them.
   - **Fix:** Unescape the inner payload first and search both `inner` and `chunk`. Re-verified in JVM unit test (`PASS`).

7. **Dusk cleanup deleting file caches / patch journals / project memory**
   - **File:** `app/src/main/java/com/example/data/local/AioDatabase.kt`
   - **Fix:** `wipeUnstarredCreationsAndAssets()` no longer clears `fileCacheDao`, `patchJournalDao`, or `projectMemoryDao`.

8. **Deleted Dusk projects lingering across ViewModels**
   - **File:** `app/src/main/java/com/example/ui/AioAppShell.kt` (lines 924–934)
   - **Fix:** Both `onDeleteDevFile` and `onDeleteHistoricalCreation` now call `mainViewModel.refreshDuskWorkspace()` after deletion.

9. **Crash-loop and main-thread ANR blind spots**
   - **Files:** `MainThreadWatchdog.kt`, `CrashLoopGuard.kt`, `RequestJournal.kt`, `AioApplication.kt`
   - **Fix:** Wired 1 Hz main-thread stall detector (`>= 2s`), 2-crashes-in-60s safe-mode guard (skips auto-bootstrap), 50-item breadcrumb ring, and cookie-free per-turn request journals.

### Medium — Chat Integrity, Dusk Compiler & UI Standard
10. **Empty/degenerate replies (`"``"`) and raw HTML source dumps**
    - **Files:** `IntentAndSpeechRouter.kt`, `ChatViewModel.kt` (lines 4547–4564, 4651–4672)
    - **Fix:** Added `isEffectivelyEmptyResponse()` guard showing `"No answer came back"` with explicit actions; replaced raw HTML paste-back with `[[AIO_ATTACH:aio://project/.../project.aio|...]]` artifact link; stripped leading machine tags.

11. **Placeholder previews & vague Dusk check retries**
    - **Files:** `DuskProjectCompiler.kt`, `AioSandboxVfs.kt`, `DuskDependencyFetcher.kt`, `DuskBackgroundBuildManager.kt`
    - **Fix:** Structured `DuskCheckFinding(file, line, message, severity)`, automatic rejection of `"Clean Architecture Dusk Workspace ready."` stubs, brace balance line numbers, retry-requires-hash-change cap (`max 3`), HTTPS allowlisted dependency fetcher with 5 MB cap & SHA-256 verification, and rich Stone-Indigo interactive template.

12. **Elapsed timer ghosting & undersized controls**
    - **Files:** `ReasoningStatusHeader.kt`, `ChatScreen.kt`, `SettingsScreen.kt`, `SettingsSubScreens.kt`, `FloatingCallTray.kt`
    - **Fix:** Separated live tabular timer (`fontFeatureSettings = "tnum"`) from `AnimatedContent`; converted `SummaryTimelineSheet` to `.fillMaxHeight(0.85f)`; replaced bloated 3-tab Settings with calm grouped Stone Neutral + Deep Slate-Indigo hierarchy (`>= 56.dp` rows, `>= 48.dp` touch targets); upgraded minimized call orb to 4-form `FloatingCallTray`.

13. **Voice speech reading code/markdown aloud**
    - **File:** `UniversalVoiceEngine.kt` (lines 868–875)
    - **Fix:** Delegated `sanitizeSpeechText` to `IntentAndSpeechRouter.cleanTextForSpeech`, converting code fences to `"I put the code in the chat."` and stripping links, markdown, and symbols.

## Items Requiring Physical Android 8.1 Verification
- Real-device heap dump / LeakCanary 30-minute session capture.
- StrictMode disk/network check on Android 8.1 Chrome 101 WebView.
- Live `StreamGenerate` / `RotateCookies` / usage-page frame captures from a signed-in Google account.
- First-audio latency benchmark across 20 voice turns and barge-in `< 200 ms` measurement.
