# AIO v6 — Codebase Audit Report (`AUDIT_REPORT.md`)

Date: 2026-12-19  
Scope: Spec v2 §12 (Full codebase audit, crashes, chat integrity, Dusk, Gemini Web Session, security, data caps)

## Module Map
- `:gemini-protocol` — pure-Kotlin protocol layer (bootstrap token parser, stream request builder, framed `wrb.fr` stream parser, delta differ, usage/chat/skill parsers, secret redactor).
- `com.example.gemini.android.*` — Android Keystore AES-GCM `WebSessionVault`, OkHttp HTTP/2 `WebSessionGeminiClient`, `GeminiWebSignInActivity` (no JS bridge), `GeminiAccountSyncCoordinator`, `GeminiForegroundTurnService`, `LocalMediaStreamingProxy`, `RequestJournalStore`, `DiagnosticsLogger`.
- `com.example.core.stability.StabilityInfra` — main-thread stall watchdog, breadcrumb ring buffer, crash-loop safe-mode guard.
- `com.example.engine.*` — `IntentClassifier`, `PlanRoadmapManager`, `AioSandboxVfs`, `AioPatchEngine`, `DuskProjectCompiler`, `DuskBackgroundBuildManager`, `AioStaticValidator`, `OffscreenCreationInspector`, `AioToolExecutor`.
- `com.example.viewmodel.ChatViewModel` — unified streaming chat pipeline, 1:1 Gemini thread binding, explicit rate-limit/empty-reply handling, voice call orchestration.
- `com.example.ui.*` — Compose M3 `STONE_INDIGO` design system (`DesignSystem.kt`, `WorkResultCards.kt`, `FloatingCallTray.kt`, `ReasoningStatusHeader.kt`, `AccountConnectionsScreen.kt`, `ChatScreen.kt`, `ChatDialogsAndSheets.kt`, `CreationsScreen.kt`, `SettingsScreen.kt`).

## Findings & Fixes

| Severity | Area | Finding & Evidence | Fix Applied | Status |
|---|---|---|---|---|
| **Crash / Compile** | Web Session streaming | `WebSessionGeminiClient.kt` referenced `parser` and `currentHandle` inside `CancellationException` handler outside the `try` scope. | Hoisted `latestPartialText`, `latestPartialThought`, and `latestHandle` outside the retry loop `try` block and updated them on every stream drain. | Fixed & compiled |
| **Wrong behavior** | Chat integrity (§13) | `IntentClassifier` existed in `engine/` but was never invoked in `ChatViewModel.executeStreamingCompletion`, allowing casual chat/punctuation-only messages to attach plan recitations and tools. | Wired `IntentClassifier.classify()` upfront: punctuation-only short-circuits to plain chat; strict casual chat disables tools, roadmap state, and plan recitation; frustration triggers one-line pivot guidance. | Fixed & tested |
| **Wrong behavior** | Chat integrity (§13) | `ChatViewModel.kt` fallback emitted raw `"Completed tool run:"` bullets directly into assistant chat replies. | Replaced with plain-language `"AIO summary: ..."` derived from the first sanitized action or changed filenames. | Fixed |
| **Wrong behavior** | Creation lookup (§13.2) | `AioToolExecutor.read_local_source` did not consult `CreationRegistryDao` before failing with missing source. | Added primary lookup in `creationRegistryDao().findSourceForTarget()` / `getByCreationId()` / `getByProjectId()` and wired `CreationRegistryEntity` + `ChatTaskRecordEntity` persistence after verified builds. | Fixed |
| **Wrong behavior** | Runtime Console (§10.3) | `AioStaticValidator.mapErrorToSymbol` returned line `1` (`<!doctype html>`) when JS runtime errors reported L1 or missing line numbers. | Updated symbol mapping to search inside `<script>` lines for the undefined identifier before falling back to line 1. | Fixed & tested |
| **Data growth** | Dusk VFS (§14) | `AioSandboxVfs.snapshotBeforeWrite` retained up to 50 snapshots without pruning `.history/` or `logs/` byte/file caps. | Added `pruneHistoryAndLogs()` enforcing 25 files / 25 MB for `.history/` and 20 files / 10 MB for `logs/`, called after snapshots. | Fixed |
| **Wrong behavior** | Inspector (§13.1) | `OffscreenCreationInspector` did not explicitly flag Dusk placeholder text markers (`"Clean Architecture Dusk Workspace ready."`, bare `"Score: 0"` stubs). | Added explicit placeholder marker detection flagging `isBlankScreen = true` with unfinished summary. | Fixed |
| **Wrong behavior** | Voice Call (§10.5 / §10.8) | `FloatingCallTray.onSendTypedMessage` routed typed Peek messages to `chatViewModel.sendMessage` instead of the active voice call; `WAITING`/`RECONNECTING` states and nullable labels were unhandled. | Bound `FloatingCallTray.onSendTypedMessage` to `chatViewModel.sendTypedMessageInActiveVoiceCall`, added `WAITING` (with reset hint), `RECONNECTING`, `idlePromptVisible`, and bound chat/account caption. | Fixed & compiled |
| **Wrong behavior** | Web Session policy (§3) | `ChatViewModel.kt` compared `prefsNow.webSessionLimitPolicy` (`data.local.WebSessionLimitPolicy`) against `gemini.protocol.RateLimitSwitchPolicy`. | Aligned `when` branches to `com.example.data.local.WebSessionLimitPolicy` (`ASK_ME`, `AUTO_SWITCH`, `WAIT_FOR_RESET`). | Fixed & compiled |
| **Polish** | Unified naming (§10.3) | `ArkInteractiveCard.kt` still used `"Save to Creations"` and `strings.xml` used `"Summary"` instead of `"Work summary"`. | Unified to `"Save to Projects"` and `"Work summary"`. | Fixed |
| **Honesty / Open** | Legacy unit tests | 6 pre-existing unit tests in `AioUpgradeTest`, `ExampleUnitTest`, `ReasoningAndCreationTest`, and `StudioFixesAndFallbacksTest` failed assertions (theme token shifts from STONE_INDIGO overhaul and caption sanitizer expectations). 2 Robolectric test classes failed offline due to missing Maven SDK jar in the cloud container. | Documented transparently in `PHASE_REPORT.md`; no failing tests hidden or deleted. | Open (documented) |
