# AIO Mobile v0.1.0 — UI Cleanliness, Menus, Voice Call & Creation Flow Specification

> **Purpose:** Comprehensive visual design, layout arrangement, menu ergonomics, voice call (VC), and end-to-end creation lifecycle specification for `com.aistudio.aiomobile.vxqrtn`.
> **Audience:** Senior UI/UX designers, assigned Android engineers, and coding agents executing the stabilization roadmap.
> **Design Standards:** Strictly complies with Material Design 3 (M3), Jetpack Compose edge-to-edge guidelines, 48dp minimum touch targets, Space Grotesk / JetBrains Mono typography, and the platform's `design-guidelines`.
> **Scope:** Grounded in live codebase inspection (`ChatScreen.kt`, `AioAppShell.kt`, `ChatDialogsAndSheets.kt`, `CreationsScreen.kt`, `DotMatrixDraftCard.kt`, `DuskWorkspaceSheet.kt`, `WorkSummarySheet.kt`). Zero app source code modified in this turn.

---

## 1. Executive Design Principles & Visual Hierarchy

Today, AIO Mobile suffers from **Layer Stack Explosion**: on a single 400×850dp mobile viewport, the user is bombarded with an animated aurora background, blooming overlays, floating mode pills, reasoning expansion headers, citations chips, media player cards, tool approval cards, dot-matrix draft spinners, rate-limit dialogs, storage backend prompts, floating voice trays, and a permanently stuck 350dp Plan Proposal Card docked over the composer.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        THE LAYER STACK EXPLOSION (CURRENT V0.1)                        │
│                                                                                        │
│   ┌────────────────────────────────────────────────────────────────────────────────┐   │
│   │ Top Bar: Menu [=] · Floating Pill [Gemini 4 Hydrogen ▾] · Quick Tools [+]       │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Chat LazyColumn:                                                               │   │
│   │   [User Bubble] "Create a 3D Solar System game"                                │   │
│   │   [Assistant Header] Orbital Emblem · Model Label · Switch Notice              │   │
│   │   [Reasoning Header] "Thinking process (42s) [Expand]"                         │   │
│   │   [Markdown Body] (Plan stripped out -> almost empty!)                         │   │
│   │   [DotMatrixDraftCard] Spinning 54% "Creating Artwork" (False Positive!)       │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ STUCK PLAN PROPOSAL CARD (Consumes 50-65% of screen height!):                  │   │
│   │   "Implementation Plan · 5 milestones · [X Dismiss (DEAD!)]"                   │   │
│   │   Milestones list (scrollable)                                                 │   │
│   │   [Revise CTA]  [Proceed CTA]                                                  │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ HIDDEN MODE CHIPS: [Plan] [Deep Think] [Web Search] (Hidden by 'else if'!)     │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Composer Bar: [+] [Text Input Area (Squished)] [Mic] [Send]                    │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ FLOATING VOICE TRAY: (If VC active: floats at hardcoded 150dp, covers input!)  │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Bottom Navigation Bar: [Chat] [Creations] [Studios] [Settings]                 │   │
│   └────────────────────────────────────────────────────────────────────────────────┘   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 1.1 The Four Core Design Tenets
1. **The "One Primary Surface" Rule:** At any given moment, the user should be interacting with exactly *one* primary focused surface. If a plan is being proposed, it belongs **in-stream** in the conversation, not pinned permanently as an un-dismissible footer covering the chat box.
2. **Deterministic Information Density:**
   - **Casual Mode:** Pure conversation, zero code clutter, minimal system prompt, zero false draft cards.
   - **Studio / Engineering Mode:** Clean step progress, file diff badges, verified compiler output, all accessible via a structured 4-tab sheet (`WorkSummarySheet`) rather than cluttering the main conversation feed.
3. **Strict Touch Target Ergonomics:** Every tappable element (including dismiss buttons `X`, mode chips, tool tiles, audio controls, and menu items) **MUST** reserve a `48.dp x 48.dp` interactive touch target. No clickable surface may use `.size(< 48.dp)`.
4. **Calm Editorial Aesthetic:** Eliminate "AI slop" (harsh purple gradients, jittery un-synced spinners, generic gray cards). Use intentional surface tonal elevations (`surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`), clean borders (`1.dp` outlineVariant at `0.5f` alpha), and typography pairing:
   - **Display & Headings:** `SpaceGroteskFamily` (modern, geometric, authoritative).
   - **Code, Paths & Checkpoints:** `JetBrainsMonoFamily` (crisp, monospaced readability).
   - **Body & Captions:** Clean system sans-serif with accessible `sp` scaling.

---

## 2. The Chat Interface (Cleanliness, Calm Focus & Zero Jitter)

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        TARGET V0.1.X CLEAN CHAT INTERFACE                              │
│                                                                                        │
│   ┌────────────────────────────────────────────────────────────────────────────────┐   │
│   │ [≡ History]            [ ✨ Gemini 2.5 Flash ▾ ]                [ ⚙ Workspace ]│   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Conversation Feed (Scrolls naturally, zero fixed obstruction):                 │   │
│   │                                                                                │   │
│   │   [User Bubble] "Build an interactive 3D solar system game"                    │   │
│   │                                                                                │   │
│   │   [Assistant Message]                                                          │   │
│   │   "Here is the architectural blueprint for the solar system simulation:"       │   │
│   │                                                                                │   │
│   │   ┌────────────────────────────────────────────────────────────────────────┐   │
│   │   │ 📋 Solar System Simulation Blueprint                  [ ▾ Collapse ]   │   │
│   │   │ 5 Milestones · Clean Architecture                                      │   │
│   │   │ ────────────────────────────────────────────────────────────────────── │   │
│   │   │  ✓ P1: Scaffold Three.js scene & responsive canvas                     │   │
│   │   │  ○ P2: Orbital physics engine & Kepler calculations                   │   │
│   │   │  ○ P3: Procedural planet textures & lighting                           │   │
│   │   │  ○ P4: Touch controls, zoom & planet camera tracking                   │   │
│   │   │  ○ P5: Sound synthesis & verification checks                           │   │
│   │   │ ────────────────────────────────────────────────────────────────────── │   │
│   │   │ [ ✎ Revise ]                                         [ Proceed ➔ ]     │   │
│   │   └────────────────────────────────────────────────────────────────────────┘   │
│   │                                                                                │   │
│   │   (No sticky cards covering the bottom! User can read, scroll, or type)       │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Mode Chips Row:  [ ◉ Plan ]   [ ◉ Deep Think ]   [ 🌐 Search ]                 │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Composer Box:                                                                  │   │
│   │ ┌────────────────────────────────────────────────────────────────────────────┐ │   │
│   │ │ [+] Message AIO or describe what to build...                       [🎤] [➔]│ │   │
│   │ └────────────────────────────────────────────────────────────────────────────┘ │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Bottom Navigation Bar (Respects WindowInsets.navigationBars):                  │   │
│   │        [ 💬 Chat ]      [ 🎨 Creations ]      [ 🛠 Studios ]      [ ⚙ Settings ]│   │
│   └────────────────────────────────────────────────────────────────────────────────┘   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 2.1 The Top Bar & Model Switcher
- **Current Defect:**
  - In `ChatScreen.kt:726–802`, the top bar renders an ambiguous pill that toggles between an opaque "Tier" (`Nano`, `Flash`, `Pro`, `Ultra`) and a model name (`gemini-4-hydrogen`) based on `developerMode`.
  - Tapping it opens either `showModelPicker` or `showTierPicker`, which shows hardcoded non-existent models (`gemini-4-argon`, `gemini-4-neon`) with fabricated `"Usage-billed"` price tags (`C6`).
- **Clean Redesign:**
  1. **Unified Header Pill:** Always display the actual active model name (e.g., `Gemini 2.5 Flash`, `Claude 3.7 Sonnet`, `Gemini 2.5 Pro`) with its provider emblem icon (`Google`, `Anthropic`, `OpenAI`).
  2. **Single Clean Model Picker Sheet:**
     - Group models by connected provider (`Google AI Studio / Web`, `Anthropic`, `OpenRouter`, `OpenAI`).
     - Display live connection status: `Connected (Free)`, `Connected (Tier / BYOK)`, or `Not Connected [Connect]`.
     - Remove fictional pricing strings: show only official returned pricing or `Free / Included in Tier`.
  3. **Touch Targets:** The History menu button (`Icons.Outlined.Menu`) and Workspace selector must use full `48.dp x 48.dp` clickable surfaces with centered `22.dp` icons.

### 2.2 The Message Stream & In-Stream Blueprint Card
- **The "Vanishing Plan" Bug Solved:**
  - In `ChatScreen.kt:1551–1558`, the assistant message runs `stripPlanBlocks(msg.content)`, deleting the plan text from the message body so the conversation looks empty.
  - **Clean Redesign:** Render the `PlanProposalCard` **directly inside the message column as an attached rich artifact card** (just like code blocks or media player cards).
  - The card features:
    - Calm header with title, milestone count, and a `[▾ Collapse / Expand]` toggle.
    - Checkbox step list showing step IDs (`P1`, `P2`, `P3`), titles, and deliverable targets.
    - Two balanced action buttons: `[ ✎ Revise ]` and `[ Proceed ➔ ]` (with `48.dp` height).
    - If the user prefers not to proceed, they simply continue typing in the chat or tap a clean `Dismiss` action that marks the proposal dismissed **without leaving sticky UI artifacts**.
- **Reasoning Header (`ReasoningStatusHeader.kt`):**
  - Displays a calm monospaced timer: `Thinking (14s) · 1,240 tokens`.
  - Tapping expands an accordion showing the raw reasoning trace formatted in clean Markdown with syntax-highlighted code fences.
  - Never auto-expand if the reasoning trace exceeds 500 characters; preserve the user's scroll position.

### 2.3 The Composer & Mode Chips
- **Mode Chips Row (`Plan`, `Deep Think`, `Web Search`):**
  - **Current Defect:** In `ChatScreen.kt:2643`, `else if (planModeEnabled || ...)` hides the mode chips whenever `activeProposal != null`.
  - **Clean Redesign:** The mode chips row must **always remain visible and accessible** above the composer whenever one or more modes are active or available:
    - Each chip has an active state dot (`6.dp` colored circle), label, and a `14.dp` dismiss `X` icon.
    - Touch targets must be `48.dp` high via `Modifier.minimumInteractiveComponentSize()`.
    - Tapping the chip toggles the mode immediately with subtle haptic feedback (`HapticFeedbackType.TextHandleMove`).
- **Composer Box:**
  - Retain draft text across all navigation, sheet opens, and permission dialogs (`S1`).
  - Rounded container (`RoundedCornerShape(24.dp)`), subtle outline border (`1.dp` `outlineVariant`).
  - Left icon: `[+]` Expandable tool tray (Photo, Document, Dusk Terminal, Prompt Enhancer).
  - Right icons: Microphone `[🎤]` (voice/audio) and Send `[➔]` (active only when text or attachments are present).

### 2.4 Eliminating Streaming Jitter & False Cards
- **Kicking the False "Creating Artwork" Card (`S6`):**
  - Delete `("image" in lower || "art" in lower || ...)` in `ChatScreen.kt:1784`.
  - Trigger media creation cards **only when an actual media tool (`generate_image`, `generate_music_track`) is actively executing**.
- **Stable Progress Reporting:**
  - Replace the jumpy `sqrt(bodyLength)` progress estimation in `estimateDraftProgressPercent` with a smooth, deterministic step indicator driven directly by roadmap milestones or streaming status deltas.

---

## 3. Menus, Navigation & Workspace Ergonomics

### 3.1 App Shell Navigation (`AioAppShell.kt`)
The bottom navigation bar currently competes with custom bottom sheets and the floating call tray.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        NAVIGATION ERGONOMICS & SAFE INSETS                             │
│                                                                                        │
│   ┌────────────────────────────────────────────────────────────────────────────────┐   │
│   │ Content Viewport (full bleed, pad statusBars at top)                           │   │
│   │                                                                                │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Docked Input / Active Action Area                                              │   │
│   ├────────────────────────────────────────────────────────────────────────────────┤   │
│   │ Standard M3 NavigationBar:                                                     │   │
│   │   .windowInsetsPadding(WindowInsets.navigationBars)                            │   │
│   │   [ 💬 Chat ]      [ 🎨 Creations ]      [ 🛠 Studios ]      [ ⚙ Settings ]     │   │
│   │   (Gesture pill is completely clear; zero overlap with bottom icons!)          │   │
│   └────────────────────────────────────────────────────────────────────────────────┘   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

1. **System Insets Compliance:**
   - The root navigation bar MUST apply `.windowInsetsPadding(WindowInsets.navigationBars)` or `.navigationBarsPadding()` so the Android system gesture pill / 3-button bar never covers icon labels.
2. **Four Clear App Routes:**
   - **`chat`:** Interactive conversation, agentic coding loop, planning, and real-time execution.
   - **`creations`:** The library of generated apps, games, visual assets, audio clips, and documents.
   - **`studios`:** Dedicated creative and technical studios (Dusk IDE, Prompt Lab, Voice Studio).
   - **`settings`:** Account connections (Gemini Web, Firebase, API keys), storage backend, and app preferences.
3. **Modal Sheets Consistency:**
   - Replace conflicting dialog implementations (`Dialog`, `AlertDialog`, custom `Surface` overlays) with standard M3 `ModalBottomSheet` for all secondary panels (`DuskWorkspaceSheet`, `WorkSummarySheet`, `ProjectMemorySheet`, `GoogleSignInOnboardingSheet`).
   - Every bottom sheet must feature a visible drag handle (`BottomSheetDefaults.DragHandle()`), support edge-to-edge content, and dismiss cleanly on swipe down or Android system back gesture (`BackHandler`).

---

## 4. Voice Call (VC) & Audio Experience

AIO Mobile includes an ambitious real-time voice pipeline (`UniversalVoiceCallOverlay` and `FloatingCallTray`). However, its current UI suffers from abrupt layout jumps, confusing audio route toggles, and screen-blocking overlays.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        VOICE CALL (VC) DUAL-STAGE ARCHITECTURE                         │
│                                                                                        │
│   STAGE 1: FULL CINEMATIC OVERLAY             STAGE 2: MINIMIZED FLOATING TRAY         │
│   ┌──────────────────────────────────────┐    ┌────────────────────────────────────┐   │
│   │ [Minimize ▾]     AIO Voice    [⚙ ✕] │    │ Chatting with Gemini...            │   │
│   │                                      │    │                                    │   │
│   │                ╭───╮                 │    │ ┌────────────────────────────────┐ │   │
│   │               │  ●  │                │    │ │ 🔴 02:41 · [Orb] · Listening.. │ │   │
│   │                ╰───╯                 │    │ │ [🎤 Mute]  [🔊 Route]  [End ✕] │ │   │
│   │       (Fluid Ambient Waveform)       │    │ └────────────────────────────────┘ │   │
│   │                                      │    │ (Anchored smoothly above composer) │   │
│   │  "Listening... Speak naturally"      │    └────────────────────────────────────┘   │
│   │                                      │                                             │
│   │  [ 🔇 Mute ]  [ 🔊 Speaker ]  [ ✕ End]│                                             │
│   └──────────────────────────────────────┘                                             │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 4.1 Stage 1: Full Cinematic Overlay (`UniversalVoiceCallOverlay`)
- **Visual Centerpiece (The Living Orb):**
  - Render an organic, fluid orb driven by real-time microphone and speaker amplitude (`animatedAmp`).
  - Use smooth spring physics (`spring(stiffness = Spring.StiffnessMediumLow)`) so the orb expands dynamically when either user or assistant speaks.
  - Three distinct breathing states:
    - **Listening:** Soft pulsing emerald/cyan glow (`2400ms` period).
    - **Thinking:** Focused orbital swirl (`1400ms` period).
    - **Speaking:** Harmonic ripple reacting directly to synthetic audio frequencies.
- **Controls & Ergnomics:**
  - Top bar: Left `[▾ Minimize]` (drops to floating tray), Center state badge (`Listening` / `Speaking` / `Muted`), Right `[⚙ Settings]`.
  - Bottom controls (Centered `Row`, `56.dp` touch targets):
    1. **Mute Toggle:** Clear visual indication (`Mic` vs `MicOff`, tinted container when muted).
    2. **Audio Route Selector:** Explicit label badge (`🔊 Speaker`, `👂 Earpiece`, `🎧 Bluetooth`) instead of a cryptic cycling icon.
    3. **Interrupt Button:** Tap anywhere on the orb or tap `[✋ Interrupt]` to instantly silence the AI and start listening.
    4. **End Call:** Distinct high-contrast red container (`MaterialTheme.colorScheme.errorContainer`).
- **Live Transcript Sheet:**
  - Slides up from the bottom with a semi-transparent scrim (`0.6f` opacity).
  - Renders user turns and assistant voice turns in crisp typography with timestamps.

### 4.2 Stage 2: Minimized Floating Call Tray (`FloatingCallTray`)
- **Fixing the Layout Jump Defect:**
  - Currently in `AioAppShell.kt:1259`, the tray floats at `padding(bottom = if (currentRoute == "chat") 150.dp else 86.dp)`. This hardcoded number breaks on different screen densities, keyboard open states, or when the composer expands.
  - **Clean Redesign:**
    - Anchor the `FloatingCallTray` directly into the chat screen layout as a docked sub-header or place it directly above the composer with an animated transition (`AnimatedVisibility(slideInVertically)`).
    - Compact horizontal bar (~`52.dp` height, `RoundedCornerShape(26.dp)`):
      - Left: Mini pulsating voice orb (`24.dp`) + state label (`"Listening..."`).
      - Center: Live audio waveform dots.
      - Right: `[🎤 Mute]` · `[🔊 Route]` · `[✕ End]`.
    - Tapping the tray body expands back to the Full Cinematic Overlay with a smooth shared-axis transition.

---

## 5. Arrangement & Categorization of Creations & Files

Today, the app scatters user creations and files across multiple conflicting concepts: `ArtifactCategory`, `CreationCategory`, `StudioTier`, `AioFormat`, `DevFileEntity`, `CreativeAssetEntity`, `DraftBuildEntity`, and raw Dusk workspace files (`src/`). Users cannot tell where their work lives or how to access it.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        UNIFIED CREATIONS TAXONOMY (THE 5 BUCKETS)                      │
│                                                                                        │
│   [ ALL (42) ]  [ 🎮 Apps & Games ]  [ 🎨 Visual Art ]  [ 🎵 Audio ]  [ 📄 Documents ] │
│   ───────────────────────────────────────────────────────────────────────────────────  │
│   ┌───────────────────────────┐  ┌───────────────────────────┐                         │
│   │ 🎮 Solar System 3D        │  │ 🎨 Cyberpunk Horizon      │                         │
│   │ WebGL Interactive · 1.4 MB│  │ PNG Artwork · 1024x1024   │                         │
│   │ [▶ Play]  [Export APK]    │  │ [🔍 View]  [Share]        │                         │
│   └───────────────────────────┘  └───────────────────────────┘                         │
│   ┌───────────────────────────┐  ┌───────────────────────────┐                         │
│   │ 🎵 Dusk Ambient Track     │  │ 📄 E-Commerce Schema      │                         │
│   │ WAV Audio · 03:12         │  │ Markdown Spec · 14 KB     │                         │
│   │ [▶ Listen]  [Download]    │  │ [📖 Read]  [Edit in Dusk] │                         │
│   └───────────────────────────┘  └───────────────────────────┘                         │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 5.1 The Five User-Facing Creation Categories
Consolidate all underlying entities (`dev_files`, `creative_assets`, `tasks/dist`) into five clean, distinct categories:

| Category | Typical Formats | User Actions | Primary Viewer / Runtime |
|---|---|---|---|
| **1. Apps & Games** | HTML5, Three.js, Canvas, React/Vite, APKs | `Play / Run`, `Inspect Code`, `Export APK`, `Share Web Link` | `GameWindowActivity` (Hardware WebGL), APK Installer |
| **2. Visual Art & Design** | PNG, JPEG, SVG, WebP, UI Mockups | `Full-Screen Lightbox`, `Save to Photos`, `Edit Prompt` | Async Image Lightbox with zoom/pan |
| **3. Audio & Music** | WAV, MP3, Voice Clips, Songs | `Play / Pause`, `Seek`, `Export Audio`, `View Stem Track` | `GeminiMediaPlayerCard` / System Audio Player |
| **4. Documents & Knowledge** | Markdown, PDF, Roadmaps, Prompts | `Read Book View`, `Copy Markdown`, `Convert to App` | `CommonMarkRenderer` with syntax highlighting |
| **5. Code & Workspaces** | Kotlin, Compose, Python, TypeScript | `Open in Dusk IDE`, `Run Checks`, `Push to GitHub` | `DuskWorkspaceSheet` / Virtual File Tree |

### 5.2 Creations Screen Ergonomics (`CreationsScreen.kt`)
1. **Top Filter Strip:** Horizontal scrollable `FilterChip` row with counts: `All`, `Apps & Games`, `Visual Art`, `Audio & Music`, `Documents`.
2. **View Mode Toggle:** Instant toggle between **Dual-Column Visual Grid** (rich thumbnail cards with cover art) and **Compact List** (optimized for developers inspecting file sizes, updated dates, and formats).
3. **Card Architecture:**
   - Real thumbnail previews (rendered asynchronously via `CreationThumbnailStore` without blocking the main UI thread).
   - Tonal card background (`surfaceContainerLow`), rounded corners (`16.dp`), subtle shine border (`subtleCardShine`).
   - Quick Action Row: `[Play / View]` primary action + `[··· More]` overflow (Rename, Star, Export, Delete).

---

## 6. The Complete Planning & Creation Journey (End-to-End Overhaul)

The Planning and Creation process is the flagship capability of AIO Mobile. Below is the exact step-by-step lifecycle from initial prompt to running application, detailing how every screen and component must behave.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        THE 5-STAGE CREATION LIFECYCLE                                  │
│                                                                                        │
│   STAGE 1: PROMPT & INTENT ROUTING                                                     │
│     User types idea ➔ TurnIntentRouter classifies: CREATIVE, CODING, or PLAN_MODE      │
│     Prompt is preserved safely ➔ Mode chips confirm active capabilities                │
│                                │                                                       │
│                                ▼                                                       │
│   STAGE 2: THE BLUEPRINT PROPOSAL                                                      │
│     Model outputs structured `<aio_plan>` ➔ Rendered IN-STREAM as an interactive card   │
│     Milestones, deliverables & check hints visible ➔ Working [Dismiss X] & [Revise]   │
│                                │                                                       │
│                                ▼ (User taps Proceed)                                   │
│   STAGE 3: WORKSPACE BOOTSTRAP                                                         │
│     Plan approved ➔ Phase flips to WORK ➔ Brief written to `.aio/work/P1.md`           │
│     Clean execution prompt sent WITH active tool parameter schemas                     │
│                                │                                                       │
│                                ▼                                                       │
│   STAGE 4: AGENTIC MULTI-FILE EXECUTION                                                │
│     Tool loop runs safely (no .take(6) poisoning) ➔ Files written to VFS & Room        │
│     Live status in 4-tab WorkSummarySheet: [ Steps | Files | Checks | Thinking ]       │
│                                │                                                       │
│                                ▼                                                       │
│   STAGE 5: VERIFICATION & INTERACTIVE DELIVERY                                         │
│     Offscreen inspector runs in HARDWARE mode (WebGL clean)                            │
│     Output delivered as interactive card: [ ▶ Play Live ] [ 📦 Install APK ]           │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

### Stage 1: Prompt & Intent Routing
- **What the user experiences:**
  - The user enters: *"I want to create an isometric farming simulator game with tile placement, crop timers, and relaxing ambient music."*
  - The composer text is **never cleared prematurely**; it stays safely buffered until network transmission succeeds.
  - `TurnIntentRouter` classifies this as `PROJECT_BUILD` with `PLAN_MODE = true`.
  - The mode chips confirm: `[ ◉ Plan ]` and `[ 🛠 Dusk Tools ]` are active.

---

### Stage 2: The Blueprint Proposal
- **What the user experiences:**
  - The model streams its response. The conversational intro appears first: *"Here is a 5-step implementation plan for your isometric farming simulator:"*
  - Immediately following the text, the **In-Stream Blueprint Card** renders:
    ```
    ┌────────────────────────────────────────────────────────────────────────────┐
    │ 📋 Isometric Farming Simulator Blueprint                  [ ▾ Collapse ]   │
    │ 5 Milestones · Clean Architecture · Local Storage                          │
    │ ────────────────────────────────────────────────────────────────────────── │
    │  ○ P1: Isometric grid renderer & tile coordinate math                      │
    │        deliverable: src/grid/IsoGrid.js (check: dusk_check)                │
    │  ○ P2: Tile interaction engine: plow, plant seeds, water                   │
    │        deliverable: src/engine/TileEngine.js (check: dusk_check)           │
    │  ○ P3: Crop growth state machine & tick timers                             │
    │        deliverable: src/engine/CropTimer.js (check: dusk_check)            │
    │  ○ P4: UI HUD: inventory drawer, tool selector & day cycle                 │
    │        deliverable: src/ui/HudOverlay.js (check: dusk_check)               │
    │  ○ P5: Sound effects, ambient synth music & save persistence               │
    │        deliverable: src/audio/FarmAudio.js (check: preview_verify)         │
    │ ────────────────────────────────────────────────────────────────────────── │
    │ [ ✎ Revise Plan ]                                        [ Proceed ➔ ]     │
    └────────────────────────────────────────────────────────────────────────────┘
    ```
  - **Ergonomics & Freedom:**
    - The user can tap **`[ ✎ Revise Plan ]`**: opens a clean inline revision input (`"Add inventory storage for harvested crops before P4"`), which triggers `revisePlan()` and regenerates the blueprint.
    - The user can tap **Dismiss**: closes the proposal card cleanly without leaving sticky artifacts above the chat box.
    - The composer below remains **100% visible and unblocked**.

---

### Stage 3: Workspace Bootstrap
- **What the user experiences:**
  - The user taps **`[ Proceed ➔ ]`**.
  - With Ticket `T1.6` applied, the app does **NOT** append `"do not emit raw XML tool calls"`.
  - Instead, the app sends:
    `"Proceed with the approved implementation plan (Isometric Farming Simulator). Start with P1 and deliver clean, modular code using workspace tools."`
  - The roadmap phase flips to `PlanPhase.WORK`. Step `P1` transitions to `IN_PROGRESS` with a blue active indicator.

---

### Stage 4: Agentic Multi-File Execution
- **What the user experiences:**
  - The model executes its tool calls. Because Ticket `T1.1` fixed `.take(6)` poisoning, all required files (even if 8–12 are scaffolded) execute cleanly.
  - Instead of a chaotic flood of raw tool output text, the chat shows a clean, calm **Execution Header**:
    ```
    ┌────────────────────────────────────────────────────────────────────────────┐
    │ ⚙ Executing Step P1: Isometric grid renderer...                            │
    │ Running write_files_batch · 4 files written · Checks passed               │
    │ [ 📋 View Work Summary: 4 Steps · 6 Files · 2 Checks · Thinking (18s) ]    │
    └────────────────────────────────────────────────────────────────────────────┘
    ```
  - Tapping **`[ View Work Summary ]`** opens the wired 4-tab `WorkSummarySheet`:
    - **Tab 1 (Steps):** Real-time progress through milestones P1 to P5.
    - **Tab 2 (Files):** Exact list of created/modified files with size badges and diff viewer.
    - **Tab 3 (Checks):** Static analysis reports (`dusk_check`), syntax checks, and test outputs.
    - **Tab 4 (Thinking):** Complete reasoning trace streamed from the model.

---

### Stage 5: Verification & Interactive Delivery
- **What the user experiences:**
  - Once all steps finish, the agent runs `preview_verify`. Because Ticket `T3.7` enabled hardware acceleration for WebGL, the 3D isometric tiles render cleanly with zero false blank-canvas warnings.
  - The final message delivers an interactive **Playable Creation Card**:
    ```
    ┌────────────────────────────────────────────────────────────────────────────┐
    │ 🎮 Isometric Farming Simulator                              v1.0 · Ready   │
    │ ────────────────────────────────────────────────────────────────────────── │
    │ [ Live Interactive Preview Thumbnail ]                                     │
    │ ────────────────────────────────────────────────────────────────────────── │
    │ 5/5 Milestones Verified Clean · Three.js Engine · Offline Audio Synth       │
    │                                                                            │
    │  [ ▶ Play Game in Studio ]               [ 📦 Export APK / ZIP ▾ ]          │
    └────────────────────────────────────────────────────────────────────────────┘
    ```
  - Tapping **`[ ▶ Play Game in Studio ]`** launches `GameWindowActivity` in full-screen immersive mode with touch controls and audio active.
  - Tapping **`[ 📦 Export APK / ZIP ]`** offers instant export options: download standalone HTML/JS bundle, push clean Git commit, or trigger Cloud CI APK build.

---

## 7. Master Design System Specs (Jetpack Compose Guidelines Compliance)

| UI Component | Standard Specs | Minimum Touch Target | Typography & Color Tokens |
|---|---|---|---|
| **Top Bar Header** | Height `56.dp`, edge-to-edge status bar padding | `48.dp x 48.dp` for all icon buttons | `SpaceGroteskFamily` medium `14.sp`, `onSurface` |
| **Model Switcher Pill** | Height `36.dp`, `RoundedCornerShape(8.dp)`, border `1.dp` | Wrapped in `minimumInteractiveComponentSize()` (`48.dp`) | `LabelLarge` `12.sp`, `surfaceContainerLow` |
| **Blueprint Card** | Margin `horizontal = 14.dp`, `RoundedCornerShape(16.dp)` | CTAs: `heightIn(min = 48.dp)` | `TitleSmall` `15.sp`, `surfaceContainerLow`, `outlineVariant` border |
| **Mode Chips** | Height `32.dp`, `RoundedCornerShape(8.dp)`, border `1.dp` | Wrapped in `minimumInteractiveComponentSize()` (`48.dp`) | `LabelMedium` `12.sp`, `primaryContainer` / `surfaceVariant` |
| **Composer Input Box** | Min height `52.dp`, `RoundedCornerShape(24.dp)` | Send & Mic: `48.dp x 48.dp` | `BodyLarge` `15.sp`, `surfaceContainerHigh` |
| **Floating Call Tray** | Height `52.dp`, `RoundedCornerShape(26.dp)`, shadow `4.dp` | Buttons: `48.dp x 48.dp` | `LabelMedium` `12.sp`, `surfaceContainerHigh` |
| **Creation Grid Card** | Aspect ratio `1:1` or `4:3`, `RoundedCornerShape(16.dp)` | Card body: `fillMaxWidth()` | `TitleSmall` `14.sp`, `JetBrainsMonoFamily` for meta |
| **Bottom Navigation** | Standard M3 `NavigationBar`, respects `WindowInsets.navigationBars` | `48.dp` per navigation item | `LabelMedium` `12.sp`, standard M3 active pill indicator |

---

## 8. Summary Checklist for Implementation

- [ ] Eliminate sticky composer docking: render `PlanProposalCard` **in-stream** attached to the assistant message column.
- [ ] Connect `onDismissPlanProposal = { chatViewModel.dismissPlanProposal() }` in `AioAppShell.kt` and ensure the dismiss `X` button works immediately.
- [ ] Remove `else if` before mode chips in `ChatScreen.kt:2643` so `Plan`, `Deep Think`, and `Web Search` chips stay visible at all times.
- [ ] Anchor `FloatingCallTray` dynamically above the composer without hardcoded `150.dp` / `86.dp` layout jumps.
- [ ] Replace `("image" in lower || "art" in lower || ...)` in `ChatScreen.kt:1784` with exact active tool checking to eliminate false-positive artwork cards.
- [ ] Consolidate creations into the 5 unified buckets (`Apps & Games`, `Visual Art`, `Audio & Music`, `Documents`, `Code & Workspaces`).
- [ ] Ensure every button, icon, chip, and dismiss trigger satisfies the `48.dp x 48.dp` minimum touch target rule.
