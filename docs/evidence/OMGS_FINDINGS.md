# Findings from `omgs.zip`

## Product direction

The evidence points to one coherent product identity: **Ruka is a personality-rich Discord companion and server operator with reliable awareness of the communities she is operating in.** She should feel like the same character in private chat and Discord. The app should make her more aware, accurate and capable, not turn her into a stiff command executor.

No per-action approval workflow is being introduced. Existing app-level Auto-Run behavior remains the control surface. Normal instructions should execute naturally when Auto-Run is enabled; this pass is about understanding intent and state correctly, not adding confirmation friction.

## Confirmed failure classes

| Failure class | Screenshot evidence | Required behavior |
|---|---|---|
| Acknowledgements replay destructive actions | `06-32-00-08`, `06-32-54-35`, `06-33-52-33`, `06-34-09-98` | Classify bare acknowledgements locally and return a contextual response without generating or executing actions. |
| Structure command becomes message purge | `06-35-33-55` | Channel/category language must map only to structure actions; message purge is available only for explicit message deletion requests. |
| Category/channel target confusion | `06-32-00-08`, `06-32-54-35`, `06-34-00-21` | Use distinct action types and real Discord IDs; do not treat category containers as text channels. |
| Partial/guessed batch cleanup | `06-34-25-23`, `06-34-52-55`, `06-35-14-61`, `06-36-20-92` | Resolve the live server structure and full target state before producing the action list; preserve “leave one” constraints. |
| False action narration | `06-34-30-75`, `06-36-20-92` | Show real target names and report API success/failure accurately. |
| Server awareness bluff | `06-36-39-97`, `06-36-46-42`, `06-38-00-71` | Use the actual trigger channel plus persisted event history and recent messages from the requested channel(s). Name coverage limits. |
| Contradictory send memory | `06-36-30-90`, `06-37-25-15`, `06-38-00-71` | Treat durable operation history as the source of truth; do not describe a completed send as unsent. |
| Preference split between modes | `06-25-25-73`, `06-25-35-21`, `06-37-06-74` | Load saved server memories into ordinary Discord replies as well as the private agent. |
| Nickname preference ignored/contradicted | `06-37-06-74` | Preserve Ruka's character; use `echo`/`EDD` for the creator in public while he is present, and keep extra affectionate nicknames for private banter or teasing others. |
| Provider errors exposed literally | `06-23-05-28`, `06-37-35-81`, `06-37-45-39`, `06-37-54-67` | Filter voice-only model IDs from chat selection, provide an understandable failure response, and preserve technical detail in logs rather than user-facing chat. |
| Null output sent | `06-23-05-28` | Sanitize empty, `null` and `undefined` output before rendering or sending. |
| Ping-only preference uncertain | `06-24-12-26` | Keep mention/reply trigger behavior explicit and persistent. A reply directly to Ruka is still an addressed interaction; an unrelated unaddressed message should not wake her when ping-only mode is enabled. |

## Implementation delivered in Pass 02

1. **Persistent Discord awareness timeline.** Gateway events are stored in Room, including messages and edits/deletions, reactions, member changes, channel/thread changes, voice state and scheduled-event changes.
2. **Visible awareness panel.** The Ruka screen exposes the recent event feed and channel coverage rather than keeping all awareness hidden inside prompts.
3. **Request-scoped channel context.** A Discord mention/reply passes its actual channel ID and trigger message into the agent; the trigger message is excluded from history to avoid duplicate context.
4. **Cross-channel server questions.** Server-wide prompts use recent persisted message-event channels and watched channels, then fetch current messages from a small bounded set of those channels.
5. **Durable action memory.** Completed operations and per-step results are stored in Room and supplied to follow-up turns so Ruka can distinguish an already-sent message from an unsent one.
6. **Acknowledgement guard.** Bare `mhm`, `yep`, `yrp`, and related acknowledgements return without re-running actions. Imperative phrases such as “mhmhh do it rn” are not treated as acknowledgements.
7. **Structure-aware cleanup.** Channel deletion and category deletion are separate action types. Bulk structural intent is normalized to live Discord IDs and cannot silently become `purge_messages`.
8. **Ambiguous target handling.** Duplicate entity names do not resolve to an arbitrary first match.
9. **Shared preferences across chat modes.** Ordinary Discord replies now load saved guild/global memories and recent persisted server events, matching the private agent's context path.
10. **Consistent nickname preference.** Both prompt paths preserve Ruka's playful identity while honoring the public/private creator nickname distinction.
11. **Human-readable provider failure behavior.** Voice-only model families are excluded from chat auto-selection; ordinary Discord replies explain rate limits, audio/chat model mismatches and network/provider failures in Ruka's voice. The actual technical error remains in activity logs.

These are capability improvements and user-visible behavior changes. Lower-level vault, Gateway reconnect, migration and concurrency work from Pass 01 is categorized separately as reliability/security foundation, not counted as product upgrades.

## Known limitations after this pass

- The supplied source export still has no Gradle wrapper JAR/scripts, and the environment has no Android SDK or installed Gradle. Full Android compilation, Room schema generation, emulator tests and device tests are not available here.
- Discord message content awareness depends on enabling the privileged Message Content Intent in the Discord Developer Portal. Gateway event persistence alone cannot recover content that Discord does not provide to the bot. The relevant gateway intent and event requirements are documented by Discord's [Gateway reference](https://discord.com/developers/docs/events/gateway).
- Channel snapshots and recent-message REST reads are bounded. This is not yet a full searchable server archive or a semantic long-term memory store.
- Voice-state events capture activity metadata; Ruka does not transcribe voice conversations.
- The local event timeline is retained with bounded cleanup; the current UI is an awareness feed, not yet an analytics/search workbench.
