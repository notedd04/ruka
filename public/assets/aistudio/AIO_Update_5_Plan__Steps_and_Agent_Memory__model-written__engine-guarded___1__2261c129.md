# AIO Update 5: Plan, Steps and Agent Memory (model-written, engine-guarded)

**Audience:** every agent that edits AIO. **Status:** binding. It **corrects** earlier wording in *Update 2* (requirements RE1 to RE3 and RE7) and *Update 3* (AP1 and AP10) that said the engine alone writes the steps. **Why:** the owner pointed out that the steps should be **internal steps the model itself reads and uses to direct itself** (make a roadmap, think, then work through it), and asked for research on how Claude, Google AI Studio and other agents do it. The owner was right. Claims are labelled **Documented** (official docs), **Reported** (third-party analysis or open-source implementations) or **Inference**.

## 1. Three different things that were mixed together

The earlier docs used the word “steps” for all three. They are different, and each needs a different owner.

- **A. The plan (the task list or roadmap).** The model’s **working memory**. **The model writes it, re-reads it every turn, and updates it as it works.** The user sees it as a checklist and can edit it.
- **B. The activity log.** The factual record of what actually ran (files read, patches applied, checks run, results, durations). The **engine records it automatically** from tool calls, so it cannot be faked or forgotten. This is what the Steps tab shows.
- **C. Reasoning.** Optional model-provided summaries (Gemini thought summaries). Display only.

The earlier requirement “the model may not tick, untick or reorder points” and “steps come from the engine” was right for **B** and wrong for **A**. This update fixes **A** and links it to **B**.

## 2. What the references actually do (research)

- **Claude Code (Documented).** Claude keeps a **written todo list and updates each item’s status as it works**; the user sees every change as a structured tool call. The model sets an item to `in_progress` when it starts the work and `completed` when it finishes successfully, and it can read the list back with list and get tools. The tool result the model receives is plain text, while the structured data goes to the interface: two separate representations. An open-source agent that copies this schema (Reported) persists the list so it survives context compaction and **injects it into the prompt on every turn, “so the model always has its plan in view”**, and states the rule “mark in\_progress before starting, completed immediately after, only one in progress at a time”.
- **Google Antigravity, the harness behind AI Studio Build (Documented plus Reported).** The agent produces **`implementation_plan.md`** for the user to review, a **`task.md`** checklist (`[ ]` pending, `[/]` in progress, `[x]` done) that **it updates as it works**, and a **`walkthrough.md`** at the end. Google’s codelab notes that when you add functionality the agent first **modifies the task list, then the plan**. Analyses of its prompts (Reported) describe distinct **PLANNING, EXECUTION and VERIFICATION** phases, with planning requiring user approval, and execution returning to planning when it hits a problem. Plans and task lists persist as artifacts, so **chat history is not the memory**.
- **Manus (Reported).** The agent keeps a `todo.md` and **rewrites it at the end of the context on every step**, a deliberate “recitation” that pushes the global plan into the model’s recent attention across tasks of around 50 tool calls, which reduces goal drift. **Warning:** when the main executor maintained the list itself, roughly **one third of all actions went to updating the list** rather than doing work; the fix was a **dedicated planner** that handles decomposition and list management while the executor acts.
- **Common lesson.** Everyone agrees on the first half (a written plan the model reads and updates). The cost lesson from Manus matters a great deal for AIO, which runs weak and rate-limited models: bookkeeping must be cheap.

## 3. The design: model-written, engine-guarded

**The model owns the plan’s content. The engine owns the proof.**

### 3.1 The plan is a file the model writes and reads

- **PS1. Files.** `docs/ROADMAP.md` (the task list) and `docs/PLAN.md` (approach, files, risks, verification) inside the project folder. They are ordinary files, versioned with the project, visible in the Files tab, and editable by the owner.
- **PS2. Format.** One line per point, stable ids, status in a checkbox: `- [ ] P1 Foundation: tokens, shell, nav (check: aio check; deliverable: runs and navigates)`. Statuses: `[ ]` pending, `[/]` in progress, `[x]` done, `[!]` blocked, `[-]` skipped (with a reason).
- **PS3. Tools.** `plan.create(points)`, `plan.update(id, ...)` (status, text, add, remove, reorder, each with a reason), `plan.show()`, with `aio plan ...` equivalents in the shell. In Plan mode `plan.create` requires **at least 4 points** and a `PLAN.md` of real content.

### 3.2 Recitation: the model always has its plan in view

- **PS4. Injected at the end of the context, every turn.** The engine appends a compact roadmap (the in-progress point in full, pending points as one line each, done points collapsed) plus one line: “You are on P3: Search. Your next action must advance P3. Do not start P4.” This is the Manus lesson, and it is what stops the model from forgetting items 3 to 6.
- **PS5. Survives everything.** Because the plan lives in files, it survives restarts, model switches, provider outages and context compaction. A new model receives the plan and the current point brief and continues.

### 3.3 Phases: the internal steps that direct the model

The engine tells the model which **phase** it is in, with short phase-specific instructions and tool permissions (the Antigravity pattern):

- **PLAN:** research the project, write the plan, ask at most one clarifying question, then **stop for approval**. Tools: read-only tools and `plan.*`.
- **EXECUTE:** work **only the in-progress point**, in small patches. Tools: edit and shell tools. If the plan is wrong, call `plan.update` with a reason and return to PLAN for that point.
- **VERIFY:** run checks, tests and screenshots; collect evidence; **no new features**. Tools: run, test, screenshot (read-only on source).
- **REPORT:** finish with the report and attachments.

Phase changes are made by the engine, not by the model, and the user sees the phase in the live line. This replaces the unclear “Think Deeper” ritual: thinking is built into the phases.

### 3.4 A point brief: the “think” step

- **PS6.** Before executing a point, the model writes a **point brief** of 3 to 6 lines to `.aio/work/P3.md`: files to touch, approach, risk, and the check. It is cheap, it improves weak models noticeably (they decide before they edit), and it is re-read after any context loss. After the point the engine appends the result summary and the evidence.
- **PS7. Scratchpad.** `.aio/work/` also holds `findings.md` and `decisions.md` for notes the model wants to keep. The file system is the memory, not the chat. (Local only; excluded from exports.)

### 3.5 What the engine guards (validation, not authorship)

The model may write and update the plan freely, but the engine **rejects invalid transitions** with a one-line reason the model sees in the tool result.

- **PS8. Creation rule (ends the pre-ticked first item).** A plan cannot be created with any item `[x]`. After approval the engine itself sets **P1 to `[/]`**. No other item may start as `[/]`.
- **PS9. One at a time.** At most one `[/]` exists. Work tool calls that belong to a later point are refused: “You are on P3. Finish or block it first.”
- **PS10. Done needs evidence.** `plan.update(Pn, done)` triggers the point’s check automatically. The engine shows the point as **verifying** (a distinct state with a spinner, not a jump to a global Check stage), runs `aio check`, `aio run`, `aio test` or a screenshot as declared, and accepts `[x]` only with attached evidence (output id, screenshot, revision). If it fails, the model gets: “P2 not done: check failed at src/app/search.js:41” and the point stays `[/]`.
- **PS11. Order.** P(n+1) cannot start until P(n) is `[x]` or `[-]` with a reason.
- **PS12. Plan edits are visible.** Adding, removing, rewording or reordering shows in chat as “Plan changed: added P7 Rescan button”. Removing or reordering a point that already started needs a reason. The owner can approve or revert a change with one tap.
- **PS13. Retry budget.** Three repair attempts on one point; then the engine sets `[!]` blocked, with a plain reason and options (Retry, Skip, Edit plan, Ask me).

### 3.6 Keeping bookkeeping cheap (the Manus lesson)

- **PS14. The engine does the routine status changes.** It sets a point to `[/]` when the first work call targets it, and **proposes** `[x]` when that point’s check passes. The model only calls `plan.update` for **plan changes** (add, remove, reword, block), not for routine ticking.
- **PS15. Budget.** Plan bookkeeping must stay under **10% of all tool calls** in a task. Diagnostics reports the actual share; above 15% is a defect.
- **PS16. Planner and executor.** For weak or rate-limited models, planning runs on the strongest allowed model (or the same model at a higher thinking level), execution on the cheaper tier. The plan file is the contract between them. Planning is one pass, not one call per step.

## 4. What the user sees

- **One checklist, two sources.** The roadmap card and the sticky header (“Point 3 of 6 · Search”) are drawn from `ROADMAP.md`. The **Steps tab** (activity log) is recorded by the engine and **grouped under the plan point it belongs to**, so tapping P3 shows exactly what happened for P3.
- **The live line** is derived from the in-progress point and the current tool call (“P3 Search · patching search bar”), never from model prose.
- **The owner can edit the plan.** The engine tells the model on its next turn: “The owner edited P3: ...”. The model must follow the edit.
- **Reasoning** stays optional and separate (Update 3, section 4).

## 5. Which screenshot failures this fixes

- **First item already ticked** (11:48, 11:56): PS8.
- **Only item 2 gets attention, items 3 to 6 never run:** PS4 (recitation), PS9 (one at a time), PS11 (order).
- **Jumps to verifying:** PS10 (a point-level verifying state with real checks).
- **Stale “Focusing on” text:** derived from the in-progress item and current tool call (section 4).
- **Turn ends on “Let me read...”:** phases give the model a defined next action, and Update 2’s AL1 (`finish` only when done, blocked or needs\_user) applies.
- **“Replace your `<logic>` block with this”:** EXECUTE has edit tools and no instruction to hand work to the user.
- **Plan only 54 bytes:** PS3 requires a real `PLAN.md` and at least 4 points.

## 6. Exact changes to earlier requirements

- **Update 2, RE1 (“only the engine changes state”)** is replaced by PS3 to PS13: the model writes, the engine validates.
- **RE2 (no pre-ticking)** stays and is implemented by PS8.
- **RE3 (strictly sequential)** stays and is implemented by PS9 and PS11.
- **RE4 (verifying is its own state)** stays and is implemented by PS10.
- **RE7 (focus text from the engine)** stays: it is derived from the `[/]` item plus the current tool call.
- **Update 3, AP1 (Steps tab from engine events)** stays **for the activity log**, now explicitly linked to plan points; AP2 (no “Thinking” step, no empty “Sandbox Shell”) stays.

## 7. Acceptance tests

1. **Create:** ask for a build in Plan mode. The model writes a plan with at least 5 points; none is ticked; nothing builds until Approve; after Approve, P1 is in progress.
2. **Recitation:** over a 40-call task, every model request ends with the compact roadmap and the current-point line (inspect the request log).
3. **Guarding:** make the model try to mark P2 done without a passing check. The engine rejects it with a one-line reason; the model repairs; the point ticks only after evidence.
4. **Order:** make the model try a work call for P4 while on P3. It is refused.
5. **Cost:** over a 60-call task, `plan.*` calls are under 10% of the total.
6. **Resilience:** force-stop mid-P3, switch to another model, reopen: the plan, the point brief and the progress are intact and work resumes at P3.
7. **Owner edit:** change the text of P4 by hand; the next model turn acknowledges and follows it.

**Definition of done:** the acceptance tests pass, the plan files are visible in Files, and the activity log and roadmap agree for every point.

### Sources (accessed 17 Dec 2026)

- Claude Code todo tracking: structured task list, `in_progress` and `completed` updates, list and get tools: https://code.claude.com/docs/en/agent-sdk/todo-tracking
- Open-source TodoWrite implementation matching Claude Code’s schema, with prompt injection and persistence: https://docs.rs/crate/koda-core/latest/source/src/tools/todo.rs
- Google Antigravity artifacts (task list, implementation plan, walkthrough) and plan review: https://www.antigravity.google/docs/implementation-plan and https://codelabs.developers.google.com/building-with-google-antigravity
- Analysis of Antigravity prompts (phases, `task.md` checklist format): https://github.com/tfriedel/antigravity\_prompts
- Manus on context engineering (recitation through `todo.md`): https://manus.im/blog/Context-Engineering-for-AI-Agents-Lessons-from-Building-Manus
- Analysis of the Manus bookkeeping cost and planner sub-agent: https://tianpan.co/blog/2026/03/02/context-engineering-lessons-from-manus
- Earlier research on AI Studio Build, Antigravity and agent interfaces is listed in Updates 2 and 3.
