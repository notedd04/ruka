# Planning & Workflow — Research Diagnosis and Lean Architecture

**Status:** Research + targeted fixes (not a full rewrite).  
**Goal:** Make planning efficient and professional without making the system worse.

---

## 1. Diagnosis (what is immature / inefficient)

### 1.1 Planning stack is over-structured for mobile AIO

| Layer | Current cost | Problem |
|-------|--------------|---------|
| `PlanRoadmapManager` (~1.5k LOC) | High | Dual persistence (markdown ROADMAP + JSON state), phase machine (PLAN/EXECUTE/VERIFY/REPORT), bookkeeping counters, mutexes — correct for IDE agents, heavy for single-file games |
| UI `_roadmapState` + manager cache + `docs/ROADMAP.md` + `docs/PLAN.md` + `.aio/work/Pn.md` | **5+ stores** | Desync risk; UI can show steps the model never wrote |
| Forced `>=4` plan points (was PS3) | High | **Filler milestones** ("Confirm requirements", "Structure files") for tasks that need 2 steps |
| Tool-loop completion hint | High | Invited *"fulfill the user's request directly now"* mid-plan → step skip / dump answer |
| Prompt contradictions (historical) | High | Plan mode said `plan.create` while Web Session said "do not emit XML tool calls" |

### 1.2 Dusk is not "unnecessary" — but over-applied

**Keep (efficient):**
- `dusk_check` / `DuskProjectCompiler` — real syntax & structure verification
- `preview_verify` + offscreen inspect — playability evidence
- Targeted `write_file` / `patch_*` on existing projects

**Over-applied (inefficient for most AIO creations):**
- Full **Clean Architecture** scaffolding for a casual HTML5 game
- `dusk_scaffold` as a default path (prompts already say "only when clean-slate helps" — enforce that in routing, not more scaffolding code)
- Treating every creation as a multi-module Android workspace

**Industry rule:** scaffolding is for *greenfield multi-file* work; single-artifact creations should bypass Dusk workspace ceremony.

### 1.3 What mature systems actually do

From **Cursor Plan Mode**, **LangGraph Plan-and-Execute**, and **OpenHands-style** agents:

1. **Plan is optional and short** — research → 2–8 editable steps → user approves → execute. Not mandatory for every chat turn.
2. **One source of truth** for the plan (usually one markdown file or one structured object) — not five mirrors.
3. **Executor stays on the active step** — no "fulfill the whole request now" mid-plan.
4. **Evidence-based checkoff** — mark DONE only after tool evidence (compile, test, file hash), never self-attestation.
5. **Replan is cheap** — failed step → revise plan → continue; no phase lock death spirals.
6. **Mode separation** — Plan mode does not edit; Agent mode does not invent unsolicited 12-step roadmaps for "make a flappy bird".

---

## 2. Recommended architecture (lean, not a rewrite in one PR)

### 2.1 Target state machine (single plan object)

```kotlin
/** Single source of truth — persist once (Room or one markdown file), UI reads this only. */
data class WorkPlan(
    val projectId: String,
    val title: String,
    val steps: List<WorkStep>,          // 2–8
    val phase: Phase,                   // DRAFT | ACTIVE | DONE
    val activeIndex: Int,               // single pointer
    val approved: Boolean
)

data class WorkStep(
    val id: String,                     // "P1"
    val title: String,                  // user-visible, domain-specific
    val status: Status,                 // PENDING | ACTIVE | DONE | BLOCKED | SKIPPED
    val evidence: String = "",          // last tool summary that justified DONE
    val deliverable: String = ""        // optional path or artifact id
)

enum class Phase { DRAFT, ACTIVE, DONE }
enum class Status { PENDING, ACTIVE, DONE, BLOCKED, SKIPPED }
```

**Delete over time (not all at once):** duplicate `_roadmapState` fabrication, `.aio/work/Pn.md` requirement for simple HTML, mandatory VERIFY phase that only re-reads the same files.

### 2.2 Routing: when to plan vs execute vs single-shot

```kotlin
enum class WorkMode {
    CHAT,           // no tools / no plan
    SINGLE_SHOT,    // one ```aio/html artifact (games, motion, mini apps)
    PLAN_DRAFT,     // read-only tools + plan.create only
    PLAN_EXECUTE    // sequential active step + tools
}

fun resolveWorkMode(
    userText: String,
    planModeEnabled: Boolean,
    planApproved: Boolean,
    hasMultiFileSignals: Boolean
): WorkMode = when {
    planModeEnabled && !planApproved -> WorkMode.PLAN_DRAFT
    planApproved -> WorkMode.PLAN_EXECUTE
    hasMultiFileSignals -> WorkMode.PLAN_EXECUTE  // or PLAN_DRAFT if user asked to plan first
    TurnIntentRouter.prefersSingleHtmlOutput(userText) -> WorkMode.SINGLE_SHOT
    IntentClassifier.classify(userText).isCasual -> WorkMode.CHAT
    else -> WorkMode.SINGLE_SHOT  // default for AIO mobile creations — not Dusk scaffold
}
```

**Key efficiency win:** default mobile creation path is **SINGLE_SHOT** (staged creation + quality gate + preview_verify), not plan+Dusk.

### 2.3 Tool-loop guidance (Plan-and-Execute pattern)

```kotlin
fun completionHint(
    mode: WorkMode,
    hasSyntaxError: Boolean,
    patchedFiles: Set<String>
): String = when (mode) {
    WorkMode.PLAN_EXECUTE, WorkMode.PLAN_DRAFT -> when {
        hasSyntaxError ->
            "Fix the active step error, then continue tools for this step only. Do not skip steps or dump a full solution."
        else ->
            "Stay on the active step. Next tool for this step, or plan_update with real evidence only."
    }
    else -> when {
        patchedFiles.isNotEmpty() ->
            "Summarize changes; do not rewrite whole files."
        else ->
            "Finish this narrow task if evidence is enough; otherwise the next necessary tool."
    }
}
```

*(Applied in `ChatViewModel.runAgenticToolLoop` in this pass.)*

### 2.4 Dusk policy (keep compiler, drop ceremony by default)

```kotlin
fun shouldUseDuskScaffold(userText: String, projectEmpty: Boolean): Boolean {
    if (!projectEmpty) return false
    val multi = listOf("android", "kotlin", "gradle", "multi-file", "compose", "backend", "server")
        .any { userText.contains(it, ignoreCase = true) }
    return multi
}

fun verifyToolFor(mode: WorkMode, isWebArtifact: Boolean): String = when {
    isWebArtifact -> "preview_verify"   // HTML/Three/game
    else -> "dusk_check"                // Kotlin/Android workspace
}
```

Do **not** remove `DuskProjectCompiler`. Remove the *habit* of scaffolding Clean Architecture for arcade games.

### 2.5 Mark step DONE only with evidence

```kotlin
suspend fun markDone(projectId: String, stepId: String, evidence: String): Result<Unit> {
    if (evidence.isBlank() || evidence.length < 24) {
        return Result.failure(IllegalStateException("Refusing DONE without tool evidence"))
    }
    // reject pure self-attestation
    val banned = listOf("done", "completed", "looks good", "should work")
    if (banned.any { evidence.equals(it, true) }) {
        return Result.failure(IllegalStateException("Evidence must cite tool output, not attestation"))
    }
    // ... update single WorkPlan store
    return Result.success(Unit)
}
```

---

## 3. What was fixed in-code this pass (safe, not a rewrite)

1. **Tool-loop completion hint** — no longer says "fulfill the user's request directly now" when a roadmap/plan is active; stays on the active step (Cursor / Plan-and-Execute pattern).
2. **Plan minimum points** — `>=4` → `>=2` with explicit "no filler milestones" messaging (stops forced four-step boilerplate).
3. **Prompt + tool registry copy** — plan.create described as 2–8 concrete steps; bans classic filler titles in plan-mode instructions.

---

## 4. What not to do next (would make it worse)

- Big-bang rewrite of `PlanRoadmapManager` + `ChatViewModel` in one change
- Deleting Dusk compiler / `preview_verify` (those are the *efficient* verification path)
- Adding another parallel plan store or another phase enum
- Forcing plan mode on every creation request

---

## 5. Recommended implementation order (professional)

| Phase | Change | Risk | Efficiency gain |
|-------|--------|------|-----------------|
| **A** (done) | Plan-aware loop hints; min 2 steps; anti-filler prompt | Low | Less skip + less filler |
| **B** | Single `WorkPlan` Room entity; UI binds only to it; stop writing `.aio/work/Pn.md` for SINGLE_SHOT | Medium | Fewer desync bugs |
| **C** | `resolveWorkMode()` as the only mode switch; SINGLE_SHOT default for games/motion | Medium | Less Dusk ceremony |
| **D** | Evidence-gated `plan_update` DONE; drop self-attestation | Low–Med | Honest progress |
| **E** | Split plan tools to a small `PlanService` (~300 LOC) extracting from `PlanRoadmapManager` | Medium | Maintainability |

---

## 6. References (research)

- LangChain / LangGraph: Plan-and-Execute agents (planner once, executor per step, replan on failure)
- Cursor Plan Mode: research → editable plan → approve → execute; plan stays alive for revise
- Cursor multi-agent lessons: too much structure creates fragility; prompts matter as much as harness
- OpenHands / SWE-agent style: tool evidence over narration for task completion

---

## 7. Bottom line

Planning and Dusk are **not** inherently wrong. The immaturity is **over-application**: five plan mirrors, mandatory four filler steps, tool-loop text that invites abandoning the plan, and Clean Architecture scaffolding on simple playable artifacts.

Professional direction: **short optional plans, one store, step-locked execution, evidence-based DONE, SINGLE_SHOT default for AIO creations, Dusk check only when the workspace is real multi-file work.**

---

## 8. Implementation progress (Phase B/C)

### Phase C — done
- Added `WorkModeResolver` (`CHAT | SINGLE_SHOT | PLAN_DRAFT | PLAN_EXECUTE | TARGETED_EDIT | DEVICE`).
- Games, motion, 3D web, arcade, synth, etc. resolve to **SINGLE_SHOT** unless Android/Kotlin/multi-file signals are present.
- `TurnIntentRouter.prefersSingleHtmlOutput` delegates to `prefersSingleShotCreation`.
- `ChatViewModel` uses `WorkModeResolver.resolve` for `preferSingleRunnableOutput`.
- `dusk_scaffold` policy helper: only empty + multi-file prompts.
- Prompt build path prefers `preview_verify` for single-shot vs `dusk_check` for multi-file.

### Phase B — pragmatic facade (done)
- `WorkPlan` / `WorkStep` / `WorkPlanFacade` adapt `PlanState` without replacing persistence.
- DONE evidence rejects pure attestation via `WorkPlanFacade.isAcceptableDoneEvidence` in `PlanRoadmapManager`.
- `sanitizeSteps` drops classic filler milestone titles.
- Unit tests: `WorkModeResolverTest`.

### Still deferred (Phase D/E)
- Migrate UI `_roadmapState` to bind only through `WorkPlanFacade`.
- Extract `PlanService` from `PlanRoadmapManager`.
- Room entity for WorkPlan if markdown dual-write is retired.
