# Dusk Subsystem — Research Diagnosis & Rewrite Proposals

**Status:** Research + targeted safe gates (not a full rewrite).  
**Companion:** `ARCHITECTURE_PLANNING_AND_WORKFLOW.md`, `WorkModeResolver.kt`

---

## 1. What Dusk actually is (vs what prompts claim)

| Claim in tool text (old) | Reality in code |
|--------------------------|-----------------|
| “4 GB Virtual OS” | In-app **VFS** under `/projects/<slug>/` + emulated shell commands (`AioSandboxVfs`, `AioLocalShellEngine`) |
| “Clean Architecture scaffold” | Template files (`buildAndroidCleanArchTemplate`, `buildGameEngineTemplate`, `buildModularWebAppTemplate`) |
| Full Kotlin compile | **Static** syntax/structure checks only; full APK needs `dusk_build_apk` / CI |
| Required for every creation | Optional; most AIO creations are single HTML/Three.js in WebView |

**Keep (high value):**
- `DuskProjectCompiler` / `dusk_check` — file:line findings, placeholder rejection, hash retry guard
- `preview_verify` — offscreen WebView playtest (the real quality signal for games)
- VFS + `write_file` / `patch_*` / history snapshots
- `dusk_sync` / `dusk_build_apk` for users who genuinely need multi-file + CI

**Reduce / gate (efficiency):**
- Defaulting `dusk_scaffold` to **android** Clean Architecture
- Model-facing “Virtual OS / Clean Architecture” language that steers every game into scaffolding
- Using scaffold on non-empty projects
- Using scaffold for single-shot playable artifacts

---

## 2. Industry research (agent sandboxes, 2025–2026)

Relevant patterns from agent sandbox literature:

1. **Brain outside, hands inside** — model loop stays outside; sandbox is a tool surface, not the whole product identity.
2. **Many agents only need a VFS** — if the task is read/write/search files, an in-process virtual filesystem is enough; full OS emulation is overhead ([Taskade / Rivet-style analyses](https://www.taskade.com/blog/ai-agent-sandboxes)).
3. **Escalate isolation only when needed** — default light workspace; mount heavier sandbox for compile/network when required.
4. **Workspace ≠ execution isolation** — git worktrees / project dirs isolate *files*; they are not a reason to force Clean Architecture templates.

**Implication for AIO:** Dusk-as-VFS+verifier is the right *substrate*. Dusk-as-mandatory-OS-narrative is the wrong *product default*.

---

## 3. Recommended target architecture

```
                    ┌─────────────────────────────┐
                    │  WorkModeResolver           │
                    │  SINGLE_SHOT | TARGETED |…  │
                    └─────────────┬───────────────┘
                                  │
          ┌───────────────────────┼───────────────────────┐
          ▼                       ▼                       ▼
   SINGLE_SHOT              TARGETED_EDIT           MULTI_FILE / ANDROID
   one ```aio/html          patch existing          optional scaffold
   preview_verify           dusk_check / preview    dusk_check
                                                    dusk_build_apk (CI)
          │                       │                       │
          └───────────────────────┴───────────────────────┘
                                  │
                    ┌─────────────▼───────────────┐
                    │  ProjectWorkspace (VFS)     │  ← rename concept from "Virtual OS"
                    │  compile · history · sync   │
                    └─────────────────────────────┘
```

### Proposed naming (gradual, non-breaking)

| Current | Prefer in prompts / UI |
|---------|-------------------------|
| Dusk Virtual OS | **Project workspace** |
| dusk_scaffold | **project_init** (alias) — multi-file only |
| dusk_check | **project_check** (alias) — keep `dusk_check` as canonical tool id for compatibility |
| Clean Architecture | Only in android template description |

Tool **ids** can stay `dusk_*` to avoid breaking tests and transcripts; **descriptions** should stop selling OS ceremony.

---

## 4. Concrete rewrite proposals (snippets)

### 4.1 Scaffold policy (implemented)

```kotlin
// In dusk_scaffold handler:
// 1) Infer template from title (game|android|web) — never hard-default android
// 2) Refuse if workspace already has real files (unless force=true)
// 3) Skip if prefersSingleShotCreation(title) unless force or explicit android template
```

### 4.2 Unified verify helper (recommended next)

```kotlin
object ProjectVerify {
    suspend fun verify(projectId: String, htmlBundle: String?, mode: WorkMode): VerifyResult {
        val static = DuskProjectCompiler.compileAndCheck(projectId, files, …)
        if (mode == WorkMode.SINGLE_SHOT || !htmlBundle.isNullOrBlank()) {
            val runtime = OffscreenCreationInspector.inspectAndCapture(…)
            val quality = AioAutonomousQualityEngine.auditArtifact(htmlBundle.orEmpty(), …)
            return VerifyResult(static, runtime, quality)
        }
        return VerifyResult(static, runtime = null, quality = null)
    }
}
```

Today `preview_verify` already combines compile + inspect + quality (after earlier passes). Prefer **one** verify path in prompts for single-shot; reserve bare `dusk_check` for multi-file static only.

### 4.3 Template slim-down (future PR)

| Template | Current | Proposal |
|----------|---------|----------|
| `game` | Multi-file engine skeleton | Optional **minimal** `src/index.html` only, or skip scaffold entirely |
| `web` | Modular multi-file | Same — prefer single entry for AIO gallery creations |
| `android` | Clean Architecture tree | Keep — this is the only template that *needs* scaffold |

### 4.4 Shell surface (future)

Prefer `list_files` / `grep_project` / `read_file` in the tool manifesto order **before** `shell`. Shell remains for power users; do not open the manifesto with “Virtual OS shell”.

---

## 5. Safe changes applied this pass

1. **`dusk_scaffold` gated** in `AioToolExecutor`:
   - Refused on non-empty workspace (unless `force=true`)
   - Skipped for single-shot game/web titles (unless android template or `force=true`)
   - Template inferred from title when omitted (no silent `android` default)
2. **Tool registry copy** de-emphasizes “4 GB Virtual OS / Clean Architecture”; documents skip policy
3. **`template` no longer required** in schema (inferred); `force` documented

---

## 6. What not to do

- Delete `DuskProjectCompiler`, VFS, or `preview_verify`
- Rename all `dusk_*` tool ids in one PR (breaks transcripts/tests)
- Replace VFS with a real Linux VM on-device (wrong cost profile for mobile)
- Force every creation through `dusk_scaffold`

---

## 7. Implementation order

| Phase | Change | Risk |
|-------|--------|------|
| **D1** (done) | Scaffold gates + soft descriptions + smart template default | Low |
| **D2** | Minimal game/web templates or “scaffold optional” path | Low–Med |
| **D3** | `ProjectVerify` facade; prompts always cite one verify tool per mode | Low |
| **D4** | UI: “Workspace” label instead of “Virtual OS” in DuskWorkspaceSheet | Low |
| **D5** | Optional `project_check` alias id → same handler as `dusk_check` | Med (registry) |

---

## 8. Bottom line

Dusk’s **compiler + VFS + preview** are professional and worth keeping. The immaturity is **product framing and defaults**: android Clean Architecture scaffold as the path of least resistance for games.  

Professional direction: **workspace, not OS**; **verify, not scaffold**; **scaffold only for empty multi-file native work**.
