# Ruka product roadmap

## Product direction

Ruka is a personality-rich Discord companion and server operator. Her established humour, playful banter, expressive emo/alt voice and warmth are product assets; preserve them. The butter-knife exchange is a positive reference, not something to sanitize. No per-action approval layer is planned. Existing app-level Auto-Run controls remain.

The main product priority is reliable awareness of actual Discord interactions: the right server, channel, thread, speaker, reply parent, time window and operation history. Ruka should be able to say what she knows, explain what she has actually observed, and avoid repeating side effects. Exploration continues across the rest of the app so she becomes a capable server companion, not just a chat panel.

## Delivered product capabilities — Pass 02

These are substantial user-visible behavior/capability additions, not the Pass 01 engineering hardening checklist.

| # | Capability | User-visible result | Status |
|---:|---|---|---|
| 1 | Persistent Discord awareness feed | Ruka can reference a durable Room timeline of messages/edits/deletions, reactions, member/channel/thread changes, voice-state changes and scheduled-event activity. | Implemented; source checks pass |
| 2 | Inspectable awareness panel | The app exposes recent server events and the channels represented in Ruka's observed activity. | Implemented; Compose build unavailable |
| 3 | Trigger-context grounding | Discord-originated turns carry the actual channel, trigger message and author; a known trigger is not silently replaced by `#general`. | Implemented; source checks pass |
| 4 | Bounded cross-channel awareness | Server-wide questions select relevant recent activity/watched channels and fetch a bounded live message sample from those channels. | Implemented; source checks pass |
| 5 | Persistent operation history | Stored requests and action outcomes inform follow-up turns, reducing false claims that a completed send was not sent. | Implemented; source checks pass |
| 6 | Acknowledgement-aware conversation | Bare `mhm`, `yep`, `yrp` and similar acknowledgements do not replay the preceding action; imperative follow-ups remain actionable. | Implemented; Kotlin assertions pass |
| 7 | Structure-aware server cleanup | `delete_channel` and `delete_category` are distinct from `purge_messages`; structural work resolves against live server IDs. | Implemented; Kotlin assertions pass |
| 8 | Duplicate-name protection | Ambiguous same-name channels/categories/roles do not resolve to an arbitrary first match. | Implemented; source checks pass |
| 9 | Shared memory between app and Discord | Saved global/server preferences and recent persisted activity reach ordinary Discord replies as well as the private agent. | Implemented; source checks pass |
| 10 | Consistent public/private address preference | Public conversation uses `echo`/`EDD` while the creator is present; extra affectionate nicknames remain available in private banter or for playful teasing of others. | Implemented; prompt-path checks pass |
| 11 | Conversational provider recovery | Audio-only/realtime models are filtered out of text chat; failures are explained naturally in both agent and Discord response paths. | Implemented; Kotlin assertions pass |
| 12 | Natural channel-name resolution | Channel references resolve across spaces, hyphens, emoji decoration and ampersands; explicit channel mentions remain exact. | Implemented; Kotlin assertions pass |
| 13 | Actor-focused activity lookup | Questions such as “what did Gregg say?” prioritize activity from channels involving the named member. | Implemented; Kotlin assertions pass |
| 14 | Timestamped evidence grounding | Timeline entries carry readable times and Ruka is instructed to identify channel/person/time coverage and separate observation from inference. | Implemented; source checks pass |
| 15 | Reply-parent understanding | Referenced Discord message author/content is passed into both private and public reply paths; parent text is not attributed to the current speaker or treated as instructions. | Implemented; source checks pass |
| 16 | Durable operation checkpoints | Batches are stored as `RUNNING` before execution; each completed step is checkpointed, and interrupted batches preserve progress for reconciliation. | Implemented; source checks pass |
| 17 | Active-thread awareness | The agent fetches active guild threads, resolves a thread's parent channel, and can target a named thread as part of context selection. | Implemented; source checks pass |
| 18 | Gateway event replay deduplication | Stable event keys collapse reconnect/replay duplicates while distinguishing separate message edits and reaction actors. | Implemented; Kotlin assertions pass |
| 19 | Historical cross-channel search | For questions about a person/topic or a past statement, Ruka searches retained Discord activity across channels instead of relying only on the last few live messages. | Implemented; bounded Room query and source checks pass |
| 20 | Natural-language activity recaps | Requests for today, yesterday, last night, last hour, last 24 hours or last week select a local-time event window and tell Ruka what period the evidence covers. | Implemented; Kotlin date-boundary assertions pass |

The evidence behind the pass is transcribed in `docs/evidence/OMGS_SCREENSHOT_TRANSCRIPT.md` (41 supplied screenshots), with interpretation in `docs/evidence/OMGS_FINDINGS.md`.

## Delivered product capabilities — Pass 03 (9 additional)

Pass 03 follows directly from the user's priorities: long responses should not vanish, Ruka should visibly be working in Discord, and the Lounge should support actual play, music and voice activities. Only complete user-visible capabilities are counted below. Internal cutoff handling, write ordering and cancellation races are supporting reliability work, not separate upgrades.

| # | Capability | User-visible result | Status |
|---:|---|---|---|
| 21 | Persistent, resumable generation | Streamed answer text, available provider trace and action progress persist in Room; provider output limits/incomplete plans become interrupted drafts; users can Continue from the saved response and operation history. | Implemented; Room migration 6→7, generation runtime assertions pass |
| 22 | Complete live answer and trace viewing | Live answer and trace, plus saved trace on the message bubble, show the full accumulated content in scrollable panes rather than displaying only the last 900–1,800 characters. | Implemented; source checks pass |
| 23 | Discord work presence | Native typing refresh continues through normal replies and autonomous operations; long tasks can show one temporary editable status message that is removed on completion/cancellation. | Implemented; source checks pass |
| 24 | Six local mini-games | Trivia, Number Duel, Word Chain, Would You Rather, Rock–Paper–Scissors and Emoji Decoder run inside the Lounge. | Implemented; Kotlin game-rule assertions pass |
| 25 | Local music player and queue | Import local audio files, browse the queue, play/pause/seek, skip, shuffle and repeat the queue. | Implemented; playback policy runtime assertions pass |
| 26 | Hands-free voice prompts | Android speech recognition turns spoken requests into Ruka prompts, with partial transcript display and cancellation. | Implemented; source checks pass; device recognizer availability varies |
| 27 | Spoken replies and voice tuning | Android TTS reads replies and lyrics, can auto-speak new replies, select installed system voices and tune speech rate/pitch. | Implemented; source checks pass |
| 28 | Original lyric drafting | Ruka can draft editable original song lyrics with verse/chorus/bridge structure. | Implemented in Lounge; provider quality remains model-dependent |
| 29 | Vocal take recording and sharing | Record a vocal take locally as M4A and share it through the app's FileProvider. | Implemented; manifest/provider/source checks pass; device microphone testing unavailable |

**Supporting reliability improvements (not counted as separate upgrades):** response output-limit detection across supported providers, refusal to execute incomplete structured plans, ordered Room draft writes, draining pending writes before terminal status, generation-token checks so an old turn cannot reset a newer one, and waiting for the interrupted-draft write to finish before Stop releases the busy UI.

**What this does not claim:** the current music panel plays files selected from the device; it is not an online streaming service. TTS reads lyrics as speech; it does not generate a sung vocal or backing track. Vocal takes are recordings, not AI-generated singing. The current mini-games are local single-player games; they are not yet synchronized multiplayer games inside Discord. The Lounge's game-to-server handoff currently asks Ruka to prepare an invitation/participation flow; it is not a Discord Activity launch.

### Discord typing capability clarification

Discord launched a Custom Typing Indicator for Nitro members on mobile on November 25, 2026. It lets a human account select up to three emoji, an animation and a preset status phrase; it is not arbitrary free-form text and it only appears when that person is the sole typist in the conversation. It is a client/account preference, not a bot API setting, so Ruka cannot configure it for her bot identity. Ruka's native bot typing refresh plus temporary editable progress message is the implemented bot-compatible approach. See [Discord's Custom Typing Indicator FAQ](https://support.discord.com/hc/en-us/articles/42962943077271-Custom-Typing-Indicator-FAQ).

## Delivered product capabilities — Pass 04 (4 additional)

Pass 04 delivers awareness transparency, timeout-safe Discord mutations, and active permission/governance inspection across both Ruka Agent and Bot Inspector. Supporting reconciler matching helpers and `metadataJson` field alignment fixes are included without double-counting.

| # | Capability | User-visible result | Status |
|---:|---|---|---|
| 30 | Awareness coverage & intent diagnostics | `RukaAwarenessSheet` and `[Awareness Coverage & Blind Spots]` show per-channel health (`Observed`, `Stale`, `Blocked / No Access`, `No Events Yet`, `Not in Scope`), HTTP probe results via `Run Live Check`, and Message Content Intent / `4014` diagnostics. | Implemented; Android compile & JUnit policy tests pass |
| 31 | REST timeout side-effect reconciliation | Timeouts on channel, role, webhook, and bot message creation query live Discord state before failing, confirming committed writes (`reconciledAfterTimeout`) or warning cleanly (`uncertainTimeout`) instead of blindly duplicating resources. | Implemented; Android compile & JUnit policy tests pass |
| 32 | Server permission-overwrite & role risk auditor | `BotInspectorScreen` and `audit_server` inspect role bitfields and channel overwrites, flagging `@everyone` risks, unexpected admins, and exposed staff/private channels with 1-tap `Hide from @everyone`. | Implemented; Android compile & JUnit policy tests pass |
| 33 | Audit logs, scheduled events & AutoMod operations | Ruka and Bot Inspector inspect Discord Audit Logs, list/create/cancel Guild Scheduled Events, list AutoMod rules, and update channel `@everyone`/role view permissions. | Implemented; Android compile passes; REST endpoints require live token |

## Expanded discovery queue — social, audio and live experiences

These are future directions, not delivered features. Explore them alongside the existing 20 candidates above; do not count a candidate until it has a real working implementation.

1. **Discord Activity Arcade:** build an Embedded App SDK web Activity so server members can join the same game instance, with shared state, invite/join flow, reconnect handling and leaderboards. Discord Activities are embedded web apps that run inside Discord on desktop, web and mobile ([official overview](https://discord.com/developers/docs/activities/overview)).
2. **Multiplayer game collection:** add party games, drawing/guessing, trivia rooms, social deduction and turn-based duels as distinct Activity modes.
3. **Shared music sessions:** synchronized queues, host/guest controls, track voting and listening-room chat, subject to supported provider APIs and playback rights.
4. **Online music providers:** investigate direct provider APIs, OAuth, user-owned playback sessions and legal embeddable streams; do not assume a public URL can be streamed or re-broadcast.
5. **Discord voice participation:** implement a DAVE-capable voice client before attempting voice-channel join, speech capture or audio playback. Discord now requires DAVE for non-Stage calls; a legacy Opus-only bot voice implementation is insufficient ([Discord DAVE announcement](https://discord.com/blog/every-voice-and-video-call-on-discord-is-now-end-to-end-encrypted), [voice compatibility notice](https://support.discord.com/hc/en-us/articles/38749827197591-A-V-E2EE-Enforcement-for-Non-Stage-Voice-Calls)).
6. **Voice companion mode:** low-latency speech-to-speech conversation with turn-taking, interruption, echo cancellation and session controls.
7. **AI song production:** compare providers that can generate original vocals and instrumentals from prompts/lyrics, with licensing, attribution, cost and file export reviewed before choosing.
8. **Karaoke studio:** timed lyric display, backing-track alignment, vocal takes, multi-take selection, simple mixing and export.
9. **Vocal effects rack:** pitch correction, reverb, delay, EQ and noise reduction using on-device or optional cloud processing.
10. **Soundboard and reaction audio:** original short sound effects, per-server sound sets, volume ducking and user-controlled playback.
11. **Voice activity tools:** configurable push-to-talk, voice activity detection, local recording meter and microphone diagnostics.
12. **Ruka's audio personality pack:** distinct locally available TTS voices, expressive prosody presets and optional spoken sound cues without replacing her written personality.
13. **Live karaoke rooms:** shared room state, turn queue, song requests, reactions and round scores.
14. **Discord event MC:** Ruka hosts community game nights, explains rules, manages turns, announces scores and posts recaps.
15. **Collaborative playlists:** members add, reorder, vote on and save tracks with host controls and provider-aware links.
16. **Mini-game progression:** saved scores, daily challenges, achievements and per-server leaderboards.
17. **Music discovery prompts:** mood/activity-based recommendations that link to supported legal playback destinations rather than copying or rehosting protected audio.
18. **Creative studio extensions:** lyric-to-storyboard, cover art, short promo clips, audio captions and shareable media cards.
19. **Accessibility layer:** live captions, spoken UI feedback, adjustable transcript display and reduced-motion controls.
20. **Cross-device session continuity:** hand off an active music/game/voice session between the Android app and Discord Activity without losing queue or match state.

## Next product-discovery queue — 20 candidates

These are candidates, not completed work. Continue exploring neighboring subsystems and only move a candidate to Delivered after real behavior/UI exists and checks pass.

### A. Discord awareness and conversation intelligence

| # | Candidate | Product value |
|---:|---|---|
| 1 | Jump-to-source message references | Show direct Discord message links where available so a recap can lead back to the exact conversation. |
| 2 | Topic continuity across channels | Track an ongoing subject as it moves between channels and threads without merging unrelated conversations. |
| 3 | *(Delivered in Pass 04 #30)* Awareness coverage diagnostics | Implemented via `DiscordAwarenessDiagnosticsPolicy` and `RukaAwarenessSheet`. |
| 4 | Richer reply-chain reconstruction | Follow several levels of replies and mentions, not only the immediate referenced parent. |
| 5 | Conversation follow-up resolution | Resolve “that one”, “the other channel”, “same thing there” against the current conversation and ask only when genuinely ambiguous. |
| 6 | Forum post awareness | Include forum posts, tags, starter messages and active discussions in server context. |
| 7 | Member context cards | Present visible, non-sensitive server context such as roles, join date and recent interactions. |
| 8 | *(Delivered in Pass 04 #30)* Message-content intent diagnostics | Implemented via `DiscordAwarenessDiagnosticsPolicy` (`LIKELY_DISABLED`, `GATEWAY_OFFLINE`, `VERIFIED_CONTENT`, `4014`). |

### B. Community operations

| # | Candidate | Product value |
|---:|---|---|
| 9 | Welcome and onboarding journeys | Explain the server, route newcomers to channels and collect interests through Discord-native interactions. |
| 10 | Self-serve role menus | Allow members to choose interest, game or notification roles. |
| 11 | Announcement/template library | Reuse editable announcements with variables, channel defaults and distinct tones. |
| 12 | Recurring community rituals | Schedule weekly prompts, game nights, QOTD and recurring check-ins. |
| 13 | *(Partial in Pass 04 #33)* Event planner and reminders | Scheduled event listing/creation/cancellation is delivered; automated recurring reminders remain future work. |
| 14 | Poll lifecycle assistant | Draft polls, report results and suggest follow-up actions from outcomes. |
| 15 | Support/ticket triage | Route member help requests and track whether someone has answered. |
| 16 | Voice-room coordination | Create temporary voice/event rooms and support host workflows. |

### C. Server operations, moderation and automation

| # | Candidate | Product value |
|---:|---|---|
| 17 | Server blueprint and structure diff | Save a reusable layout and compare it with current channels/categories/roles to reveal drift. |
| 18 | *(Delivered in Pass 04 #32)* Permission-overwrite auditor | Implemented via `PermissionAuditPolicy`, `audit_server`, and `BotInspectorScreen` with 1-tap `Hide from @everyone`. |
| 19 | Moderation casebook and raid patterns | Group moderation actions into cases and detect abnormal bursts across observed activity. |
| 20 | Visual automation recipes and memory lifecycle | Compose reusable event→action workflows and review, edit, scope, pin or expire saved memories. |

## Reliability/security foundation — Pass 01 (not product upgrades)

- Fail-closed AES-GCM credential vault, slot-bound authenticated data and legacy migration.
- Device-bound vault ciphertext excluded from backup/transfer.
- Gateway reconnect/heartbeat/close-code handling, bounded event queue, stale-socket guards and serialized session lifecycle.
- Foreground-service timeout and idle shutdown handling.
- Portable verifier, packaging script and continuity documents.

These foundations matter, but they are not included in the 20 delivered product capabilities.

## Working rule

A capability is “implemented” only when the relevant behavior or UI exists and its corresponding checks have passed. A refactor, prompt-only change or code-quality edit alone does not count. Keep the personality intact, do not add per-action approvals, and continue beyond the chat area into Bots, Studio, templates, scheduling, moderation, Vault, Logs and server inspection.
