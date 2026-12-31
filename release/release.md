# Release Process & Directory Guide

Starting with **v0.3.0**, AIO Mobile distributes standard signed Android **`.apk`** binaries directly instead of `.apk.txt` workarounds.

---

## Directory Structure

- **`temporal/`** (Staging Folder)
  - Temporary export destination used right after building a signed release binary.
  - Artifacts placed here undergo pre-release checks before promotion:
    1. Confirm single-DEX packaging (`classes.dex` only, R8 minification & resource shrinking enabled).
    2. Verify APK Signature Scheme v2 (`apksigner verify --verbose`).
    3. Compute and record the SHA-256 checksum.
  - After promotion into `release/`, `temporal/` should remain empty until the next release build.

- **`release/`** (Verified Release Folder)
  - Holds the verified, distributable `.apk` (`aiov0.3.0.apk`) and its release documentation:
    - `release/aiov0.3.0.apk` — Promoted signed release APK moved from `temporal/`.
    - `release/versionrelease.md` — Detailed changelog, build metadata, and verification report for the current release version.
    - `release/release.md` — This workflow specification explaining `temporal/` -> `release/` promotion.

*(Legacy files inside `safebuilds/` such as `aiov0.3.apk.txt` and `assembly/` remain archived untouched, and no new `.apk.txt` exports are produced.)*

---

## Standard Release Workflow

1. **Verify Code & Tests:**
   - Run `:gemini-protocol:test`, `:app:testDebugUnitTest`, and `compile_applet`.
2. **Build Signed Release APK:**
   - Run `./gradlew :app:assembleRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease -x lintVitalRelease --max-workers=2`.
3. **Export to `temporal/` & Verify:**
   - Copy `app/build/outputs/apk/release/app-release.apk` into `temporal/aio<version>.apk` (e.g., `temporal/aiov0.3.0.apk`).
   - Verify single `classes.dex` with `unzip -l`, verify V2 signing with `apksigner verify --verbose`, and record `sha256sum`.
4. **Promote to `release/`:**
   - Move the verified `.apk` from `temporal/` into `release/` (`mv temporal/<apk> release/<apk>`).
   - Re-verify `apksigner verify --verbose` and `sha256sum` on `release/<apk>`, and confirm `temporal/` is clean.
5. **Update Release Documentation & Sync Workspace:**
   - Update `release/versionrelease.md` and `release/release.md`.
   - Sync changes to the connected GitHub repository using the AI Studio GitHub sync action.
