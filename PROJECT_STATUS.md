# AIO Mobile — Platform v0.3.0 Status

## Current Release: v0.3.0 (2026-12-23)
- **Vector Motion & Animation Engines**: Full offline integration of Muse Vector (`aio.vector` with `shapes`, `word`, `springProgress`, and `createMotion`) and Muse Motion 2 (`aio.motionStage` with JSON scene layers, spline ribbons, validation, and player stage).
- **Motion & Timeline Hardening**: Timeline rewind on seek/restart, minimum-cost cyclic alignment (`alignPts`) preventing twisted morphs.
- **Lead Engineering Architecture**: `WorkModeResolver` single-shot vs Dusk routing, `WorkPlanModels`, autonomous quality gate enforcement, and gallery play affordances.
- **Legacy Deep Dive**: Zero crashes across legacy HTML normalizers, syntax auditors, asset packagers, and WebSession vault.

## Dusk Research & Clean Architecture Gates
See **`ARCHITECTURE_DUSK.md`**.

### Findings
- Dusk is a **VFS + static compiler + shell**, not a real OS; “Clean Architecture” scaffold was over-defaulted to **android**.
- **Keep:** `dusk_check`, `preview_verify`, VFS, sync/APK for real multi-file work.
- **Gate:** scaffold on empty multi-file only; skip for single-shot games/web.

### Applied
- `dusk_scaffold` refuses non-empty projects; skips single-shot titles; infers template from title (game|web|android).
- Tool registry text no longer pushes “4 GB Virtual OS / Clean Architecture” as the default path.

## Planning (prior)
- `WorkModeResolver` SINGLE_SHOT default for games/motion
- `WorkPlanFacade` + evidence-gated DONE
- Plan min 2 steps; plan-aware tool-loop hints
- See `ARCHITECTURE_PLANNING_AND_WORKFLOW.md`

## Creation quality (prior)
- Quality gates on stage audit + preview_verify
- Game/animation briefs, gallery Play badge

## Next optional
- D2: minimal game/web scaffold templates
- D4: UI rename Virtual OS → Workspace
- Bind roadmap UI to WorkPlanFacade only
