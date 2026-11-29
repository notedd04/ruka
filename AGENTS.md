# Ruka project agent instructions

This file is the durable instruction source for any assistant or coding agent that continues this repository.

## Product direction

Ruka is an Android-native Discord bot command centre. Preserve its Kotlin, Jetpack Compose, Room, DataStore, OkHttp and coroutine architecture unless an inspected constraint makes a change necessary. Improve the complete product, not just one screen. Prioritize working behavior, security, reliability, accessibility, data integrity and a coherent interface over feature count.

## Working preferences

- Inspect the current repository, status files, recent changes and existing implementation before editing. Do not ask the user to repeat information already present here.
- Execute useful work directly. Do not answer a build request with only a plan, and do not hand routine decisions back to the user.
- Work in focused, testable passes. Explore the next adjacent subsystem after finishing one; continue across the planned upgrade queue until a real blocker or context limit is reached.
- Avoid unnecessary clarification. Make reversible, evidence-based decisions; ask only when an external decision is genuinely required.
- Preserve existing features, architecture and user data. Never delete or replace source to make a task easier. Keep secrets and signing keys out of version control and release archives.
- Do not use placeholder implementations, fake integrations, invented test results or claims that a build succeeded when it was not run.
- Before large or destructive edits, preserve a rollback copy. Prefer complete, internally consistent changes over scattered snippets.
- Keep the UI deliberate and finished. Do not add decorative cards, accent colors, screens or settings without a product reason. Preserve the current Ruka/Discord visual identity unless the design audit supports a better direction.

## Required cycle for every pass

1. Recover context from `PROJECT_STATUS.md`, `CONTINUATION.md`, `UPGRADE_ROADMAP.md` and `CHANGELOG.md`.
2. Inspect the relevant source and identify concrete defects or high-value improvements.
3. Implement the smallest complete improvement that moves the product forward.
4. Review the diff for regressions, nullability, lifecycle behavior, security and Android-version compatibility.
5. Run `python scripts/verify_project.py`. Run Gradle unit tests and build tasks whenever a configured Android SDK and Gradle installation are available.
6. Update `CHANGELOG.md`, `PROJECT_STATUS.md`, `CONTINUATION.md` and the roadmap statuses.
7. Create a full-project, versioned ZIP checkpoint. Upload the ZIP to the established Ruka Dropbox destination after each pass when the connected Dropbox workflow provides a confirmed destination and the user-visible file upload is supported. Never claim an upload until Dropbox confirms it. If the destination is unavailable or requires a user decision, still create the local checkpoint and record the exact blocker.

## Context-cutoff recovery

A context limit is not a reason to restart the project or provide a premature final answer. Before stopping, write a checkpoint containing:

- exact completed work and files changed;
- validation actually run and its results;
- known defects, risks and unavailable tools;
- remaining upgrade queue in priority order;
- the single next action to execute.

On resume, read the checkpoint and continue at that next action. Do not repeat completed work, regenerate the project from scratch, or claim an incomplete pass is complete.

## Validation rules

- Distinguish static inspection from compilation, unit tests, instrumentation tests, emulator tests and real-device tests.
- Verify Android foreground-service rules against current Android documentation before changing service types or lifecycle behavior.
- Treat Discord Gateway close codes, intents, rate limits and resume semantics as protocol constraints, not assumptions.
- Never log or expose bot tokens, provider API keys, webhook secrets or authorization headers.
- AES-GCM encryption must fail closed. Base64 is not encryption. Do not reintroduce plaintext fallback behavior.
