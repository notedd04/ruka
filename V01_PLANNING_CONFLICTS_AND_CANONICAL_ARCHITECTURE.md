# AIO Mobile v0.1.0 — Planning Engine Conflicts & Canonical Architecture Specification

> **Purpose:** Exhaustive forensic audit of why AIO gets confused, overstates progress, oscillates, and breaks during planning and execution, paired with an industry-benchmark canonical architecture for the assigned agent.
> **Scope:** Grounded in line-by-line inspection of `PlanRoadmapManager.kt`, `ChatViewModel.kt`, `AioToolExecutor.kt`, `AioLocalShellEngine.kt`, `UnifiedGeminiProviderAdapter.kt`, `PromptInjectionBuilder.kt`, and benchmarked against **Cursor Plan Mode**, **Cognition Devin**, and **OpenHands / SWE-agent**.
> **Companion Step-Skipping Specification:** `/V01_STEP_SKIPPING_AND_UNPLANNED_ENFORCEMENT.md` (Forensic trace of premature answer dumping, roadmap wiping in `finally`, 4-step generic filler fabrication, and LangGraph/OpenHands deterministic step sequencer).
> **Status:** Forensic audit & canonical architectural specification only — **zero app source code has been modified**.

---

## 1. Executive Summary: Why AIO Gets Confused & Overstates Progress

When users interact with AIO Mobile in Planning Mode, they experience four persistent failure modes:
1. **The Model Gets Confused / Oscillates:** It proposes a plan, but when approved, it dumps broken HTML into chat and stops calling tools, or flips back and forth between claiming it is planning and claiming it is coding.
2. **The App Overstates Progress:** It marks milestones `DONE` (`[x]`) when the underlying code files were never written, never compiled, or failed tests.
3. **The State Machine Gets Stuck or Resets:** The user is trapped in an infinite retry loop on step P1, or a completed project suddenly locks down in `PlanPhase.PLAN` refusing edits.
4. **The UI Hallucinates Steps:** Generic boilerplate milestones (`"Confirm requirements & architecture scope"`, `"Structure files & state management"`) appear on screen that the model never wrote and the user never approved.

The root cause is not model intelligence. The root cause is **systemic architectural conflicts across both ends of the pipeline**:
- **On the Client End (`ChatViewModel` & `PlanRoadmapManager`):** Six parallel, un-synchronized state representations compete; generic fallback steps are fabricated when the model outputs concise plans; verification checks accept self-attestation strings as proof of completion; and failure counters reset erroneously.
- **On the Provider/Wire End (`UnifiedGeminiProviderAdapter` & `PromptInjectionBuilder`):** Two diametrically opposed system instructions are injected simultaneously—one demanding tool calls, the other explicitly commanding the model *not* to emit tool calls.

---

## 2. Deep Forensic Trace: The 7 Core Planning Conflicts

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        THE 7 ROOT CONFLICTS IN AIO PLANNING                            │
│                                                                                        │
│   CLIENT / RUNTIME END                             PROVIDER / WIRE PROMPT END          │
│   ┌─────────────────────────────────────┐          ┌────────────────────────────────┐  │
│   │ Conflict 1: Two Competing Creators  │ ◄──────► │ Conflict 2: Dual Contradiction │  │
│   │ `plan_create` vs `<aio_plan>` regex │          │ "Call tools" vs "No XML calls" │  │
│   ├─────────────────────────────────────┤          ├────────────────────────────────┤  │
│   │ Conflict 3: Six Desynced States     │ ◄──────► │ Conflict 6: Serialized Meta    │  │
│   │ VFS vs Room vs Memory vs UI State   │          │ `split(';')` corrupts ROADMAP  │  │
│   ├─────────────────────────────────────┤          ├────────────────────────────────┤  │
│   │ Conflict 4: Verification Bypass     │ ◄──────► │ Conflict 7: Ghost ROADMAP.md   │  │
│   │ Self-attested text accepted as DONE │          │ Single file saves lock project │  │
│   ├─────────────────────────────────────┤                                              │
│   │ Conflict 5: Retry Reset Glitch      │                                              │
│   │ Passing check clears write retries  │                                              │
│   └─────────────────────────────────────┘                                              │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

### Conflict 1: Two Competing Plan Creation Pathways Fighting Each Other
- **Code Locations:**
  - Pathway A: `AioToolExecutor.kt:1027–1043` (`plan_create` / `plan.create` tool dispatch)
  - Pathway B: `ChatViewModel.kt:6441–6537` (`publishPlanProposalIfNeeded` post-stream hook)
- **What Happens:**
  1. In `PromptInjectionBuilder.kt:177–178`, the model is commanded to BOTH invoke `plan.create` AND output `<aio_plan>...</aio_plan>`.
  2. When the model runs `plan_create`, **Pathway A** executes immediately: `container.planRoadmapManager.createPlan(...)` creates real points (`P1`, `P2`, `P3`) and writes `docs/ROADMAP.md` and `docs/PLAN.md`.
  3. When the streaming turn concludes, `ChatViewModel.kt:5631` triggers **Pathway B** (`publishPlanProposalIfNeeded`). It scans the generated text with regex. If the model produced 1 to 3 steps, lines `6471–6481` **fabricate fake generic filler steps**:
     ```kotlin
     // ChatViewModel.kt:6471-6481
     val extras = listOf(
         "Structure modules & data flow",
         "Integrate UI & error handling",
         "Verify build, layout & edge cases"
     )
     for (ex in extras) {
         if (size >= 4) break
         if (none { it.equals(ex, ignoreCase = true) }) add(ex)
     }
     ```
  4. On line `6497`, Pathway B calls `container.planRoadmapManager.createPlan(...)` a **second time**, overwriting Pathway A's tailored plan with generic boilerplate!
- **Consequence:** The tailored architecture designed by the model is clobbered by hardcoded client strings. The user sees generic filler that doesn't match their domain.

---

### Conflict 2: Prompt Contradictions on Tool Calling During Planning & Proceeding
- **Code Locations:**
  - Contradiction A: `PromptInjectionBuilder.kt:177` vs `UnifiedGeminiProviderAdapter.kt:482`
  - Contradiction B: `ChatViewModel.kt:1642` vs `UnifiedGeminiProviderAdapter.kt:485–487`
- **What Happens:**
  - **During Plan Mode:**
    - `PromptInjectionBuilder.kt:177`: *"3. Call plan.create with clear unticked steps tailored to the user's request..."*
    - `UnifiedGeminiProviderAdapter.kt:482` (Gemini Web Session): *"Do NOT write full application code yet, do NOT emit JSON/XML tool calls, and do NOT emit raw Google search URLs or [cite:] markers."*
    - The model receives two contradictory instructions in the same prompt: one says *call `plan.create`*, the other says *do NOT emit XML/JSON tool calls*.
  - **Upon Plan Approval (`proceedWithPlan`):**
    - `ChatViewModel.kt:1642`:
      ```kotlin
      val proceedPrompt = if (isWebMode) {
          "Proceed with the approved implementation plan$planRef. Start with P1 and deliver clean, complete modular code or runnable files directly (use markdown code blocks or ```aio / ```html deliverables; do not emit raw XML tool calls)."
      } else ...
      ```
    - The user prompt explicitly commands: **`do not emit raw XML tool calls`**!
    - Simultaneously, the system prompt in `UnifiedGeminiProviderAdapter.kt:486` commands:
      `"To read, edit, run, or verify project files, emit concise XML calls: <tool_call name=\"TOOL_NAME\">{\"arg\":\"value\"}</tool_call>"`
- **Consequence:** The model gets completely paralyzed. On Gemini Web Session, the model obeys the user prompt (`do not emit raw XML tool calls`), stops using workspace tools, and dumps a massive, broken single-file HTML blob directly into the chat transcript.

---

### Conflict 3: Six Parallel, Desynchronized State Representations
- **The Six Independent Plan Stores:**
  1. `PlanState` in `PlanRoadmapManager.kt` (in-memory `_cachedPlanByProject`).
  2. `AgenticRoadmapState` / `_roadmapState` in `ChatViewModel.kt` (Compose UI state).
  3. `PlanProposalUi` / `_pendingPlanProposal` in `ChatViewModel.kt` (floating proposal card).
  4. Disk files in VFS: `docs/ROADMAP.md`, `docs/PLAN.md`, `.aio/work/P1.md`.
  5. SQLite Room database table `work_logs` via `WorkLogDao`.
  6. SQLite Room database table `agent_runs` / `agent_step_checkpoints` via `AgentPersistenceDao`.
- **The Desynchronization Points:**
  - When the user edits a point in the UI (`handleOwnerEditPoint`), it updates Store 1 and Store 4. Store 2 is only updated if `syncRoadmapUiFromPlanState` is called. Store 3 is untouched.
  - In `ChatViewModel.kt`'s `finally` block (`lines 4570–4610`), `_roadmapState.value` is cleared. If the active milestone reached 3 failures and became `PlanPointStatus.BLOCKED` (PS13), clearing `_roadmapState` **destroys the recovery UI**, hiding the `[Retry]`, `[Skip]`, and `[Edit]` buttons from the user!
  - When a user starts a new conversation (`startNewConversation`), Store 3 (`_pendingPlanProposal`) is not cleared, so the old conversation's plan proposal card stays pinned above the composer in the new conversation!

---

### Conflict 4: Verification Check Hallucination & Self-Attestation Overstatement
- **Code Locations:** `AioToolExecutor.kt:1077–1086`, `PlanRoadmapManager.kt:759–767`
- **What Happens:**
  1. In `PlanRoadmapManager.kt:765`, if no automated verification runner is attached:
     ```kotlin
     // Require explicit non-blank evidence if no runner was attached
     if (evidence.isNotBlank()) true to evidence.trim()
     else false to "Missing verification evidence or passing check for ${target.id} (${target.checkHint})."
     ```
     If the model passes any non-blank string in `evidence` (e.g., `"evidence": "verified clean"`), the point is marked **`DONE`** with zero external validation!
  2. In `AioToolExecutor.kt:1077–1086`, when `verificationCheck` is attached:
     ```kotlin
     verificationCheck = { pt ->
         val cmdToRun = pt.checkHint.trim().ifBlank { "aio check" }
         val shellCheck = container.aioLocalShellEngine.execute(projectId, cmdToRun)
         if (shellCheck.exitCode == 0 && (evidence.isNotBlank() || shellCheck.output.isNotBlank())) {
             true to (evidence.ifBlank { "${cmdToRun}: ${shellCheck.summary}" })
         } ...
     }
     ```
     The command runs inside `AioLocalShellEngine`—a virtual command emulator. If `checkHint` is `"echo ok"`, `"ls"`, `"cat file.txt"`, or any basic command, it exits with code 0!
- **Consequence:** The engine marks the milestone `DONE` without ever checking whether the deliverable file exists on disk, whether it has syntax errors, or whether it passes tests. AIO overstates that the project is built when nothing runs.

---

### Conflict 5: Failure Counter Reset Glitch & Infinite Retry Trap
- **Code Location:** `PlanRoadmapManager.kt:941–958`
- **What Happens:**
  ```kotlin
  // PS13: Track consecutive failures on the active point during EXECUTE; reset on success
  if (!isPlanBookkeeping && activePt != null && (normTool in WORK_MUTATION_TOOLS || normTool == "dusk_check" || normTool == "preview_verify")) {
      val ptIdx = updatedPoints.indexOfFirst { it.id == activePt.id }
      if (ptIdx >= 0) {
          val curPt = updatedPoints[ptIdx]
          if (!ok || !syntaxOk) {
              if (normTool in WORK_MUTATION_TOOLS) { // <--- BUG! dusk_check & preview_verify are NOT in WORK_MUTATION_TOOLS!
                  val nextRetries = curPt.retryCount + 1
                  val nextStatus = if (nextRetries >= 3) PlanPointStatus.BLOCKED else curPt.status
                  updatedPoints[ptIdx] = curPt.copy(...)
              }
          } else if (curPt.retryCount > 0 && curPt.status != PlanPointStatus.BLOCKED) {
              updatedPoints[ptIdx] = curPt.copy(retryCount = 0, reason = "") // <--- BUG! Resets counter on superficial check!
          }
      }
  }
  ```
- **Consequence:**
  - If `dusk_check` or `preview_verify` fails, `nextRetries` is **never incremented** because they are not in `WORK_MUTATION_TOOLS`.
  - If a file write fails and increments `retryCount = 2`, and then a superficial check runs and returns `ok = true`, line 956 immediately **resets `retryCount = 0`**!
  - The milestone never reaches 3 failures to trigger `BLOCKED` status. The agent loops endlessly until the hard watchdog kills the turn.

---

### Conflict 6: Metadata Serialization Breakage (`split(';')`)
- **Code Locations:** `PlanRoadmapManager.kt:165–180`, `194–205`
- **What Happens:**
  - In `serializeRoadmapMarkdown`, point metadata is appended as:
    `- [ ] P1 Title (check: cmd; deliverable: path; reason: ...; evidence: ...)`
  - In `parseRoadmapMarkdown`, the line is split by semicolons:
    `metaStr.split(';').forEach { part -> val kv = part.split(':', limit = 2) ... }`
  - While `reason` and `evidence` replace `;` with `,`, **`checkHint` and `deliverable` do NOT**.
  - If a check command contains a semicolon (e.g., `check: dusk_check; preview_verify`), or a deliverable path has special characters, the split produces malformed key-value pairs.
- **Consequence:** Point IDs and titles become corrupted upon rehydration from disk. The model reads a corrupted `ROADMAP.md` in `tailRecitation`, believes it is on the wrong step, and triggers PS9 deliverable path guard violations.

---

### Conflict 7: Ghost `ROADMAP.md` Phase Hijacking
- **Code Location:** `ChatViewModel.kt:4720–4725`, `PlanRoadmapManager.kt:918–925`
- **What Happens:**
  - When a user saves or edits a single file in a project that never used Plan Mode, `ChatViewModel` auto-creates a default `ROADMAP.md`.
  - Auto-creating `ROADMAP.md` initializes `PlanState(phase = PlanPhase.PLAN, awaitingApproval = true)`.
  - When the user subsequently asks to edit or refactor a file, `guardToolExecution` inspects the state:
    `if ((state.points.isNotEmpty() && state.phase == PlanPhase.PLAN && state.awaitingApproval)) ... return Result.failure("Phase is PLAN. Tool is blocked until user approves the plan.")`
- **Consequence:** Normal coding requests are blocked because an unsolicited ghost plan was auto-created in the background.

---

## 3. World-Class Architecture Benchmark: How Industry Leaders Solve Planning

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        HOW TOP AGENT ENGINES HANDLE PLANNING                           │
│                                                                                        │
│   FEATURE              CURSOR PLAN MODE         COGNITION DEVIN        AIO TARGET V1   │
│   ──────────────────────────────────────────────────────────────────────────────────   │
│   Plan Representation  Structured Markdown     DAG State Machine      JSON State       │
│                        artifact (.cursor/plans) (isolated from chat)   (.aio/plan.json)│
│                                                                                        │
│   Tool Permissions     Gated State Machine:     Sandboxed Actor        Central Guard:   │
│                        Read-Only in Plan Mode   Contexts               Read vs Write    │
│                                                                                        │
│   Verification         Real Linter / LSP / Tests Deterministic signals  Real compiler & │
│                        (no self-attestation)    (Exit codes/status)    disk check gate │
│                                                                                        │
│   Approval UX          Human-in-the-loop        User-editable DAG      In-stream card  │
│                        interactive editor       with pause/resume      with working X  │
│                                                                                        │
│   Prompt Strategy      Planner/Actor split      Planner/Actor split    Unified clean   │
│                        (no conflicting rules)   (no conflicting rules) execution brief │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 1. Cursor Plan Mode Pattern
- **Strict Decoupling:** Thinking and planning are fully separated from execution. In Plan Mode, the model has access *only* to read-only indexing tools (`grep`, `file_search`, `read_file`).
- **Human-in-the-Loop Barrier:** The plan is an interactive markdown artifact. The model cannot mutate code until the user clicks "Build". When "Build" is clicked, the mode switches to *Agent Mode*, where write tools are unlocked.

### 2. Cognition Devin Pattern
- **Structured Plan over Chat History:** Devin never relies on unstructured conversational chat logs to know what step it is on. The plan is an explicit state machine object (DAG).
- **Deterministic External Signals:** Devin rejects "Critic LLMs" or self-attestation strings for verification. A milestone is verified *only* when real compilers, linters, or test suites return exit code 0.
- **Context Pruning:** When moving between steps, old verbose tool outputs are pruned; only the hard error signals or verified diffs are preserved.

### 3. OpenHands / SWE-agent Pattern
- **Single Source of Truth:** An append-only event stream governs state ($\text{State}_t = \text{EventLog}_t$). The roadmap is an active state machine overlay that constrains which sub-agents and tools can be called.

---

## 4. The Canonical Planning Architecture for AIO Mobile

To permanently eliminate confusion and overstatement, AIO Mobile must adopt a unified **Single Source of Truth** planning engine:

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        CANONICAL AIO PLANNING ARCHITECTURE                             │
│                                                                                        │
│   ┌────────────────────────────────────────────────────────────────────────────────┐   │
│   │ SINGLE SOURCE OF TRUTH: `.aio/plan_state.json` (Structured JSON State Machine) │   │
│   │   - points: List<PlanPoint> (id, title, status, deliverable, checkCommand)     │   │
│   │   - phase: IDLE | RESEARCH | AWAITING_APPROVAL | EXECUTE | VERIFY | DONE       │   │
│   │   - activePointId, retryCount, ownerEdited, blockedReason                      │   │
│   └──────────────────────────────────────┬─────────────────────────────────────────┘   │
│                                          │                                             │
│                 ┌────────────────────────┴────────────────────────┐                    │
│                 ▼                                                 ▼                    │
│   ┌───────────────────────────┐                     ┌───────────────────────────┐      │
│   │ HUMAN-READABLE PROJECTION │                     │ DETERMINISTIC GATE ENGINE │      │
│   │ `docs/ROADMAP.md`         │                     │ Hard disk check + Linter  │      │
│   │ (Generated on write only; │                     │ (No self-attested proof!) │      │
│   │ never parsed as source!)  │                     │                           │      │
│   └───────────────────────────┘                     └───────────────────────────┘      │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### Principle 1: Single Source of Truth (`.aio/plan_state.json`)
- Stop parsing `docs/ROADMAP.md` with brittle semicolon regexes.
- The canonical state of a plan lives in `.aio/plan_state.json` as a strictly typed JSON object:
  ```json
  {
    "projectId": "solar-system-3d",
    "planTitle": "3D Solar System Simulation",
    "phase": "EXECUTE",
    "activePointId": "P2",
    "awaitingApproval": false,
    "points": [
      {
        "id": "P1",
        "title": "Scaffold Three.js scene and canvas",
        "status": "DONE",
        "deliverable": "src/scene/SceneManager.js",
        "checkCommand": "dusk_check",
        "retryCount": 0,
        "evidence": "dusk_check: 0 errors in 3 files"
      },
      {
        "id": "P2",
        "title": "Orbital mechanics and physics calculation",
        "status": "IN_PROGRESS",
        "deliverable": "src/physics/OrbitEngine.js",
        "checkCommand": "dusk_check",
        "retryCount": 1,
        "evidence": ""
      }
    ]
  }
  ```
- `docs/ROADMAP.md` is generated strictly as a read-only human export view whenever the JSON updates.

### Principle 2: Single Creation Pathway (Unified Parser)
- Delete generic fallback step fabrication (`ChatViewModel.kt:6466–6481`). If the model outputs 2 steps, keep 2 steps. If it outputs 6 steps, keep 6 steps. Never invent `"Confirm requirements & architecture scope"`.
- If the model emits `<aio_plan>`, parse it once. If the model invokes `plan_create`, handle it once. Never run both in parallel.

### Principle 3: Clean, Non-Contradictory Prompt Brief
- When a plan is approved (`proceedWithPlan`), send ONE unified execution prompt:
  `"Proceed with the approved implementation plan ($planTitle). Start with P1 ($activeStepTitle), deliver clean modular code using workspace tools (write_file, apply_patch), and verify with dusk_check."`
- **Never include** `"do not emit raw XML tool calls"`.
- Ensure tool parameter schemas are included on Web Session so the model knows exact argument shapes (`path`, `content`).

### Principle 4: Deterministic Verification Gate (No Self-Attestation)
- To mark a point `DONE` in `updatePlanPoint`:
  1. **Deliverable Existence Check:** The file named in `pt.deliverable` MUST actually exist on disk in the project directory. If the file is missing, immediately fail with:
     `"Cannot mark ${pt.id} DONE: deliverable '${pt.deliverable}' does not exist on disk."`
  2. **Syntax & Compiler Check:** Run `dusk_check` on the deliverable. If delimiter or syntax errors exist, fail.
  3. **Self-attested text alone is strictly rejected:** An `evidence` string without a passing check command or existing deliverable file is rejected with `ok = false`.

### Principle 5: Correct Failure Counting (Stop Infinite Loops)
- In `PlanRoadmapManager.recordToolOutcome`:
  1. Increment `retryCount` whenever ANY tool fails on the active point (including `write_file`, `apply_patch`, `dusk_check`, and `preview_verify`).
  2. Reset `retryCount = 0` ONLY when the deliverable successfully passes a real verification check—never on superficial tool calls.
  3. When `retryCount >= 3`, transition the point to `PlanPointStatus.BLOCKED` and preserve `_roadmapState` in the UI so the user can tap `[Retry]`, `[Skip]`, or `[Edit]`.

---

## 5. Prioritized Action Plan for Planning Stabilization

Below is the definitive, ranked implementation plan for the assigned agent to eliminate all planning confusion:

| Priority | Ticket | Exact Action Required | Files to Modify |
|---|---|---|---|
| **P0** | **Unblock Plan Approval** | Delete `"do not emit raw XML tool calls"` in `proceedWithPlan()`; unify execution prompt across all providers. | `ChatViewModel.kt:1641–1645` |
| **P0** | **Unstick Plan UI** | Pass `onDismissPlanProposal = { chatViewModel.dismissPlanProposal() }` in `AioAppShell.kt`; render proposal in-stream. | `AioAppShell.kt:805`, `ChatScreen.kt:2290` |
| **P0** | **Delete Step Fabrication** | Remove lines 6466–6481 in `ChatViewModel.kt`; stop fabricating fake generic milestones. | `ChatViewModel.kt:6466–6481` |
| **P1** | **Deterministic Verification Gate** | Verify deliverable file exists on disk and compiler passes before allowing `DONE` status; reject raw text self-attestation. | `PlanRoadmapManager.kt:759–795`, `AioToolExecutor.kt:1077–1086` |
| **P1** | **Correct Failure Counting** | Increment `retryCount` on `dusk_check`/`preview_verify` failures; stop resetting counter on superficial checks. | `PlanRoadmapManager.kt:941–958` |
| **P1** | **Stop State Wiping** | In `executeStreamingCompletion`'s `finally` block, do NOT wipe `_roadmapState` when a point is `BLOCKED`. | `ChatViewModel.kt:4570–4610` |
| **P2** | **JSON State Machine Migration** | Make `.aio/plan_state.json` the canonical state; generate `ROADMAP.md` strictly as an export projection; escape `;`. | `PlanRoadmapManager.kt:165–205` |
| **P2** | **Prevent Ghost Roadmaps** | Stop auto-creating default `ROADMAP.md` on single-file saves; keep completed projects in `COMPLETED` phase. | `ChatViewModel.kt:4720`, `PlanRoadmapManager.kt:918` |

---

## 6. Summary for the Assigned Agent

When you start work on the planning engine:
1. Refer to this document (`/V01_PLANNING_CONFLICTS_AND_CANONICAL_ARCHITECTURE.md`) for the exact root causes of model confusion and overstatement.
2. Execute the P0 tickets first (remove prompt contradiction in `proceedWithPlan`, wire dismiss action, and delete generic step fabrication).
3. Enforce the Deterministic Verification Gate in `PlanRoadmapManager.kt` so AIO never claims a step is done unless the file exists on disk and passes syntax checks.
4. Verify all tests pass with `./gradlew :app:testDebugUnitTest --console=plain`.
