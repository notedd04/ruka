# AIO Update 4: Manifest-Driven Projects (project.aio) and the Project Loader

**Audience:** every agent that edits AIO or Dusk. **Status:** binding. It **supersedes the “house and rooms” wording of Update 3** and the single-file creation model of every earlier doc. **Source:** the owner’s clarification of 16 Dec 2026 plus the failures seen in the screenshots. Claims are labelled **Owner-reported**, **Documented**, or **Inference** (our reasoning, to be confirmed in code).

## 0. Correction: industrial terms, not a metaphor

Update 3 took “house and rooms” literally. That was wrong. The owner wants an **industrial-ready system**, not a theme. From now on:

- **Rooms are called projects.** `/rooms/<slug>` becomes `/projects/<slug>`, `room.json` becomes **`project.aio`**, and the `room` commands become `project` commands (`dusk project ...` already exists).
- **The house is the workspace:** the folder `/projects` plus the mounted backends. Dusk keeps its full OS structure (standard folder hierarchy, services, permissions, scripts, hooks, logs, packages, recovery), described in Update 3, with the names above.
- **“Doors” are dropped.** Access rules are simple and standard (section 2).

The owner’s picture, in one paragraph: *every project has its own folder; AIO is told which folder she edited last, and her shell starts at that folder as its root, but she can still leave it, create new files anywhere she is allowed, and offer a file or the whole project as an attachment; the app presents the attachment properly. One main file defines the whole artifact (name, type, details, icon, thumbnail, favourite), like `project.godot`, so the app can read only that file to know everything about a project, and when the user taps it, the app runs the main script and everything is called from there.*

## 1. Why the old AIO could not do this (explicit)

**Owner-reported:** when the old AIO created multiple files, such as CSS and JS files, **the app failed to load the project**. Big projects failed, and **even small ones did not load**. The old system could only run a creation reliably when it was **one text blob**.

**Likely causes (Inference, to be confirmed in code):**

- **A creation was a string, not a folder.** The app handed one block of text to the WebView. A page that says `<link href="styles.css">` or `<script src="app.js">` has nothing to resolve those names against, so the page rendered without its CSS and JS, or not at all. This is why even a three-file project failed.
- **No real origin for the files.** Earlier console traces show every creation running under one shared origin (`https://aio.ark.local`). With no per-project file serving, relative URLs, `import` statements, `fetch('data.json')`, fonts, images and audio had no place to load from. Browser storage was also shared across creations.
- **Big projects were pushed through the bridge as one huge string,** which hits memory and message-size limits and makes every open slow.
- **No manifest.** To show a project in the list, or to know how to run it, the app had to open and parse the project itself. That is why cards had no reliable name, type or thumbnail (black thumbnails, no titles, 18 near-identical items).
- **The agent worked around the loader.** Because the loader only understood one blob, agents were forced to write one giant file, which is the weak-model failure mode that Update 2 already described.

**Consequence for this spec:** multi-file loading is not a feature to add later. It is the **foundation**. Nothing else in the project system works until a folder of ordinary files loads correctly from a tap.

## 2. Project folders and the working directory

- **PF1. One folder per project:** `/projects/<slug>/`, containing `project.aio` and the project’s files in ordinary folders.
- **PF2. Active project.** AIO tracks the **last project edited** (or the one bound to the current chat). When the agent runs a command, **her working directory starts at that project’s root**, and `$PROJECT`, `$PROJECT_DIR` and `$PWD` say so. Relative paths resolve from the project root, so `ls`, `cat src/main.js` and `aio check` need no prefix.
- **PF3. She is told.** The context capsule (and `aio env`) always states: the active project, its root, that she may `cd` elsewhere, and the standard folders she can reach. Example: “Active project: Local Music Player at /projects/music-player. Your shell starts there. You may leave it.”
- **PF4. She can leave.** `cd ..`, `ls /projects`, `cat /projects/other/project.aio` all work. Reading is allowed across the whole workspace and `/usr/share/dusk`.
- **PF5. Writing rules (simple and standard):** writes are allowed under `/projects/**`, `/home/dusk/**` and `/tmp/**`. System paths (`/etc`, `/usr`, `/boot`) need an elevation prompt that names the action. When she writes into **another** project, the engine switches the active project (shown in the timeline: “Now working in: Notes App”) and lists every project touched on the result card.
- **PF6. She can create anywhere allowed:** new files, new folders, new projects (`aio project new`), scripts, notes. A duplicate guard asks “reuse, fork or create new?” before creating a project similar to an existing one.
- **PF7. Stable identity.** The folder name (`slug`) never changes. Display names can. Variants like “Ultra” or “Pro” are revisions of the same project (Update 2, section 10).

## 3. The manifest: `project.aio`

`project.aio` is the **single file that defines the whole artifact**. Like Godot’s `project.godot`, it sits at the project root and says what the project is, how to present it and how to run it. **The app reads only this file to list, search, sort, present and launch a project.**

```json
{
  "format": 1,
  "id": "9b2f6c1e-5a47-4e0c-8d1b-3f0a7c2d4e11",
  "slug": "music-player",
  "name": "Local Music Player",
  "description": "Plays the songs in your Music folder with lock-screen controls.",
  "type": "web-app",
  "version": { "revision": 7, "updated": "2026-12-16T12:53:00Z" },
  "icon": "assets/icon.png",
  "thumbnail": ".aio/thumb.jpg",
  "tags": ["music", "local"],
  "favorite": true,
  "run": {
    "runtime": "webview",
    "main": "src/index.html",
    "orientation": "portrait",
    "theme_color": "#121212"
  },
  "requires": {
    "bridge": ">=1.0",
    "permissions": ["audio.read", "notifications"],
    "webview": ">=90"
  },
  "scripts": { "check": "scripts/check.dsh", "test": "scripts/test.dsh" },
  "origin": { "backend": "github", "parent": null },
  "status": "active"
}
```

**Fields and who uses them**

- **Identity:** `format` (schema version, for migrations), `id` (UUID, never changes), `slug`, `name`, `description`, `type` (`web-app`, `game`, `site`, `android-app`, `docs`, `scripts`, `library`).
- **Presentation:** `icon` (an authored asset), `thumbnail` (generated from the last verified screenshot and cached; if missing, the app draws a gradient with initials, never black), `tags`, `favorite`, `starred`, `theme_color`. These drive the Projects screen, search, filters (type, favourites, tags) and attachment cards.
- **Run:** `run.runtime` (`webview`, `android`, `script`), **`run.main`** (the entry the app executes), orientation, theme colour. Everything else in the project is reached from `main`.
- **Requirements:** `requires.bridge`, `requires.permissions`, `requires.webview`. The loader checks these **before** starting and asks for permissions through the host (never inside the project).
- **Automation:** `scripts` and `hooks` (names mapped to files), used by `aio` and Update 3’s script system.
- **Provenance and state:** `version.revision`, `origin` (backend, remote, parent for forks), `status` (`active`, `moved-on`, `archived`).
- **Android and shipping:** an `android` block (package id, versionCode, minSdk, signing alias) read by the APK builder; the name, icon and permissions in the APK come from this file.

**Rules (industrial):**

- **PM1. Small and cheap.** Hard cap of 8 KB. Reading it must be near-instant, because the list reads hundreds of them.
- **PM2. Written by tools, not by hand.** Agents use `aio project set <key> <value>` and `aio project new`. They never hand-edit the JSON, so weak models cannot break it with a stray comma. The tool validates against a published JSON Schema (`/usr/share/dusk/schema/project.schema.json`) and writes atomically (temp file, validate, rename).
- **PM3. Forward compatible.** Unknown keys are preserved. `format` triggers a migration with a backup.
- **PM4. Paths are relative to the project root** and may be written as `res://src/index.html` (the Godot-style alias), which the loader understands.
- **PM5. Local caches stay out of it.** Thumbnails cache, search index, activity logs and revision history live in `.aio/` (excluded from exports and from the repository by default), like Godot’s `.godot/` folder.
- **PM6. Single source of truth.** If the folder and the manifest disagree (for example `main` points at a missing file), `aio project validate` reports it, `dusk doctor` flags it, and the loader shows a plain error, not a blank screen.

**Godot parallels, for agents who know it:** `project.godot` is `project.aio`; `config/name`, `config/description` and `config/icon` are `name`, `description`, `icon`; `run/main_scene` is `run.main`; `res://` paths are accepted; the `.godot/` cache is `.aio/`; the Project Manager’s cards with icon, name and favourites are the Projects screen.

## 4. The Project Loader (tap, then it runs)

When the user taps a project, the loader does exactly this:

1. **Read `project.aio`.** Validate against the schema. Fail with a plain message if invalid.
2. **Check requirements:** bridge version, WebView version, permissions. Missing permissions show the host’s rationale and the real system dialog (Update 2, section 6).
3. **Mount the project as a virtual website.** Each project gets its **own origin**, for example `https://p-9b2f6c1e.aio.local/`, served from the project folder. The app intercepts every request from that origin and answers from the folder (Android’s `WebViewAssetLoader` with a path handler, or a `shouldInterceptRequest` implementation, either is fine if it meets the rules below).
4. **Inject the bridge** (`window.AIO`) at document start, scoped to this project’s granted capabilities.
5. **Load `run.main`.** The page’s `<link>`, `<script src>`, `import`, `fetch()`, images, fonts and audio now resolve normally against the folder. Everything in the project is called from the main file, exactly as on a real web server.
6. **Watch the boot.** The project must signal `app.ready` within 5 seconds; otherwise the loader shows “Restore last working revision” (Update 2, PA8).
7. **Collect errors against real files.** Because files are real, console errors map to `path:line` in the actual source file.

**Serving rules (what “loads properly” means):**

- **LD1. Correct MIME types** for `.html`, `.css`, `.js`, `.mjs` (as `text/javascript`), `.json`, `.svg`, `.png`, `.jpg`, `.webp`, `.woff2`, `.mp3`, `.m4a`, `.ogg`, `.wav`, `.mp4`, `.wasm`.
- **LD2. Range requests** for audio and video (seeking), correct `Content-Length`, and streaming from disk, so a 50 MB file never goes through a JavaScript string.
- **LD3. Relative paths, `../`, subfolders, spaces and Unicode** in names, and clear rules for case sensitivity (the loader matches exactly and reports near-misses: “you wrote `Styles.css`, the file is `styles.css`”).
- **LD4. ES modules** (`type="module"`, `import`) work from the project origin on the target WebView. For older WebViews the loader falls back to the generated `dist/` bundle.
- **LD5. Isolation.** A separate origin per project gives separate `localStorage`, `IndexedDB` and cookies. A project cannot read another project’s data. Deleting a project clears its origin data.
- **LD6. Caching.** Sensible `ETag` and `Cache-Control` for unchanged files, and cache busting by revision so the preview always shows the latest edit after a patch.
- **LD7. Large projects.** No whole-project string is ever built. Files are read on request, lazily. A project with thousands of files opens as fast as one with three.
- **LD8. Security.** Requests outside the project folder are refused (no `..` escape). The bridge exposes only the capabilities listed in `requires`, and only after the host has granted them.
- **LD9. Same loader everywhere.** Preview in chat, `aio run`, `aio shot`, the Projects screen and “Install App” all use this loader, so what the agent verifies is what the user gets.

## 5. Attachments and presentation

The agent “offers the link as an attachment”, and the app **presents it properly** by type.

- **AT1. `aio attach <path> [--title ...]`** (and the `attachments` list in `aio finish`) creates an attachment in the chat. It **references** the file or folder, it does not copy it. The link form is `aio://project/<id>/<path>@r<n>`.
- **AT2. Card by kind.**
  - **Project:** built **only from `project.aio`**: icon or thumbnail, name, type, short description, revision, favourite star, and buttons **Open** (runs it), **Files**, **Share**, **Revert**. It renders in milliseconds, because nothing else is loaded.
  - **File:** name, size, and a proper viewer (syntax-highlighted text with line numbers, rendered Markdown, image viewer, audio player, JSON tree), with Copy and Open in editor.
  - **Folder or archive:** a tree view, with Export as zip.
- **AT3. “Moved on” behaviour** (Update 2, LC3). Old cards read the project’s current state from its manifest, so a superseded revision shows “This version has moved on to r8. Open latest”.
- **AT4. Portable package.** `aio export` creates a `.aiop` file (a zip with `project.aio` first, the folder, no `.aio/` caches). `aio import` restores it, validates it and mounts it. This is also the format shared to Drive, GitHub or other phones.
- **AT5. Share links** follow the chosen backend (GitHub, Drive, device) as in Update 2, section 9.

## 6. Commands (add to the Dusk catalogue)

- **`aio project new <name> --type <t> [--template <t>]`**: creates the folder, `project.aio`, the standard layout, a first revision; runs the duplicate guard.
- **`aio project info [--json]`**: prints the manifest summary in a few lines (the cheapest way for a weak model to understand a project).
- **`aio project set <key> <value>`**, **`aio project validate`**, **`aio project icon <file>`**, **`aio project favorite on|off`**, **`aio project tag add|remove`**.
- **`aio project run`** (full loader), **`aio project open`** (preview in chat), **`aio project export|import`**, **`aio project list [--json] [--type] [--favorites]`**.
- **`aio attach <path>`**, **`aio finish ... --attachments <list>`**.
- **`dusk project`** keeps its lifecycle verbs (`move`, `fork`, `archive`, `delete`, `restore`, `audit`, `merge-duplicates`).

## 7. Standard layout (replaces the `aio.json` layout in Update 2)

```
/projects/<slug>/
  project.aio          the manifest (this spec)
  src/                 index.html, main.js, app/, styles/
  assets/              icon.png, images, fonts, audio
  scripts/             check, test, verify, release (Update 3)
  tests/               smoke.json, checks
  docs/                spec.md, PLAN.md, ROADMAP.md, WALKTHROUGH.md
  dist/                generated bundle (cache)
  .aio/                local cache: thumb.jpg, index, activity, history
```

The file limits from Update 2 stay: files over 300 lines are refused, one screen per file, no inline handlers.

## 8. Migration

- **MG1. Legacy single-file creations** (the old `.aio` blobs) are converted by the “Modularize” job into a project folder with a generated `project.aio`, split into `index.html`, `styles/` and `app/` files, with the original kept as revision 1. The owner sees a diff and can undo.
- **MG2. Renames.** `/rooms` to `/projects`, `room.json` to `project.aio`, and any `aio.json` to `project.aio`, done by a one-time migration with a backup.
- **MG3. Index.** After migration the app builds the project list index from manifests only (`/var/cache/dusk/projects.idx`), keyed by manifest hash, so the list opens instantly even with hundreds of projects.

## 9. Loader conformance suite (release gate)

The loader is the foundation, so it gets its own automated tests, run on the owner’s baseline phone class and in CI. **A release cannot ship if any fails.**

1. **Tiny three-file project** (`index.html`, `styles.css`, `app.js`): loads with styling and behaviour.
2. **Forty-file ES-module project** with nested folders and `../` imports: loads and runs.
3. **Assets:** images, a web font, an `.mp3` with seeking (range requests), a `.json` fetched at runtime.
4. **Large project:** 1,000 files and a 20 MB asset set: opens in under 2 seconds to first paint, memory stays flat.
5. **Awkward names:** spaces, Unicode, mixed case: loads, or fails with the near-miss message.
6. **Isolation:** two projects write the same `localStorage` key; neither sees the other; deleting one clears only its data.
7. **Escape attempt:** `fetch('../other/project.aio')` is refused.
8. **Missing main or invalid manifest:** a plain error naming the problem, never a blank screen.
9. **Old WebView fallback:** the same project runs from `dist/` on the oldest supported WebView.
10. **List speed:** 300 projects list in under 100 ms from manifests alone, with no project file opened.

## 10. Priority and acceptance

1. **The loader and the manifest (sections 3 and 4).** Nothing else works without them.
2. **Active-project working directory and tools (section 2, `aio project ...`).**
3. **Attachments and presentation (section 5).**
4. **Migration of existing creations (section 8).**
5. Everything in Updates 2 and 3 that depends on these.

**End-to-end test:** ask “build a small timer app”. AIO creates `/projects/timer/` with `project.aio`, `src/index.html`, `src/styles/main.css`, `src/app/main.js` and an icon, through tools only. Her shell started in that folder. The result card is built from the manifest (name, type, thumbnail, revision) and offers Open and Files. Tapping Open runs `src/index.html` from the project origin; the CSS and JS load. She then `cd`s to `/projects`, creates a notes file elsewhere, and attaches it; it opens in a proper viewer. The Projects screen shows one card with a favourite star and a real thumbnail, built without opening any project. Force-stop and reopen: everything is as left.

**Definition of done:** the conformance suite passes, the manifest validates, the owner’s real multi-file projects (CSS, JS, assets) load on the phone, and the agent states plainly what is still not done.

### Sources and background

- Godot project file and project manager (the model for `project.aio`): https://docs.godotengine.org/en/stable/tutorials/editor/project\_manager.html
- Android `WebViewAssetLoader` and intercepting requests for local content: https://developer.android.com/reference/androidx/webkit/WebViewAssetLoader
- Earlier research and the failures this builds on are in AIO Update 2 and Update 3.
