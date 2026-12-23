# Why AIO struggles to match pages like ɘxo from one prompt

## Honest answer

It is **not impossible** for a strong model (Gemini Helium class) to emit that quality of HTML.  
What makes it *rare in this app* is that the **harness fights craft**:

1. **Prompt bulk & contradiction** — System text historically demanded nav bars, FAQs, forms, SVG icons on every control, multi-screen apps, and `window.AIO` even for a quiet personal bio.
2. **Wrong completeness brief for “website”** — Treated every site as a marketing landing (tabs, pricing, FAQ, form) instead of allowing personal/editorial pages.
3. **Quality gates optimized for apps/games** — Penalized “sparse CSS”, missing SVG icons, thin JS — all of which a deliberate minimal page may correctly have.
4. **Workflow noise** — Plan mode, Dusk scaffold, tool loops, and “fulfill the request” hints steal turns that should be **one fence, zero tools**.
5. **Bloat surface** — Large tool manifests and dual planning stacks increase token pressure and dilute art direction tokens.

The ɘxo page succeeds because it has **one mood, limited palette, signature motion, real voice, almost no chrome**. AIO’s default pressure was the opposite: feature checklists.

## What changed this pass

| Area | Change |
|------|--------|
| Website kind | Personal/bio/portfolio: art direction first; **no forced FAQ/nav/pricing** |
| Single-shot system rules | **Craft over checklist**; one fence; no scaffold/plan |
| Quality engine | Editorial categories: softer CSS/SVG/JS minima |
| Catalog global brief | Personal pages carved out from “production app” requirements |

## What still limits quality (model + product)

- Model still needs a **specific** user prompt (mood, content, constraints). One vague “make a bio” will be mediocre anywhere.
- Embedded photos (data-URI portraits) require the user to attach/provide image bytes — the model cannot invent a real personal photo.
- Fonts from Google Fonts need network at runtime (or self-host) — offline WebView may fall back.
- Residual system prompt size still competes with creative tokens — further **prompt diet** is recommended (strip tool manifesto entirely on SINGLE_SHOT + Web Session).

## Recommended next (professional, not more features)

1. **Hard prompt diet on SINGLE_SHOT**: system prompt ≤ ~1.5–2k tokens; no tool list; no Dusk/plan language.
2. **Few-shot craft exemplar** (optional, short): 15–20 lines describing “quiet dark editorial personal page” patterns — not a full HTML dump.
3. **User attachment path**: if image attached, inject as data URI or blob URL into the single-shot instruction.
4. Keep verifying with `preview_verify` only (already preferred on single-shot).

## Bottom line

Suspicion that the app is **over-structured for the job** is partly correct: for personal/editorial HTML, most of Plan/Dusk/tooling is **unnecessary**.  
The model can do the work when the harness **gets out of the way** and asks for **art direction**, not a feature matrix.
