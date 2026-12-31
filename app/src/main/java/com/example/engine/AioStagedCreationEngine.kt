package com.example.engine

import com.example.ui.components.ArtifactCategory
import kotlin.math.roundToInt

data class StageDraft(
    val stageName: String,
    val content: String,
    val isClosed: Boolean = true
)

data class StagedProgressSnapshot(
    val category: ArtifactCategory,
    val stages: List<String>,
    val currentStageIndex: Int,
    val currentStageLabel: String,
    val progressPercent: Int,
    val draftCount: Int,
    val harvestedDraftChars: Int,
    val hasActiveDrafting: Boolean
)

data class StageExecutionAudit(
    val category: ArtifactCategory,
    val expectedStages: List<String>,
    val coveredStages: List<String>,
    val missingStages: List<String>,
    val verifiedStagesCount: Int,
    val draftsCount: Int,
    val totalDraftChars: Int,
    val finalCodeChars: Int,
    val draftFidelityRatio: Float,
    val anchorOverlapRatio: Float,
    val emojiUiCount: Int,
    val requiresEnforcementPass: Boolean,
    val failureReasons: List<String>
) {
    val stageCoverageSummary: String
        get() = "${coveredStages.size}/${expectedStages.size} stages · $draftsCount draft(s) · ${verifiedStagesCount}/${expectedStages.size} verified"
}

/**
 * Category-matched staged reasoning & draft-harvesting engine.
 *
 * Mirrors the exact 4 stages of each thumbnail category from the Creations gallery spec,
 * injects those stage headings + draft blocks into model reasoning so UI thinking status
 * stays grounded, harvests concrete `[[STAGE_DRAFT: ...]]` blocks produced while thinking,
 * and safeguards heavy reasoning models against losing fidelity when emitting the final answer.
 */
object AioStagedCreationEngine {

    private val CAMERA_PHOTO_HINTS = Regex(
        "\\b(?:camera|photo|photograph|snapshot|polaroid|portrait|shutter|lens|gallery)\\b",
        RegexOption.IGNORE_CASE
    )

    private val CLOSED_STAGE_DRAFT_REGEX = Regex(
        """\[\[STAGE_DRAFT\s*:\s*([^\]]+)\]\]([\s\S]*?)\[\[/STAGE_DRAFT\]\]""",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_STAGE_DRAFT_REGEX = Regex(
        """\[\[STAGE_DRAFT\s*:\s*([^\]]+)\]\]([\s\S]*)$""",
        RegexOption.IGNORE_CASE
    )

    private val REASONING_CODE_FENCE_REGEX = Regex(
        """```(?:html|htm|aio|aio-ark|javascript|js|css|svg)\s*\n([\s\S]*?)```""",
        RegexOption.IGNORE_CASE
    )

    private val LAZY_TRUNCATION_REGEX = Regex(
        """(?://|/\*|<!--)\s*(?:\.\.\.|rest of|remaining|omitted|same as above|insert here|TODO)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns the exact 4 ordered creation stages for [category], matching `AIO — Creations`.
     */
    fun stagesFor(category: ArtifactCategory, promptHint: String = ""): List<String> = when (category) {
        ArtifactCategory.GAME -> if (AioSkillRegistry.isGameEnginePrompt(promptHint)) {
            listOf(
                "Core loop & timing",
                "Scene, entities & physics",
                "Touch controls & juice",
                "Title, HUD & playtest"
            )
        } else {
            listOf(
                "Sketching the world",
                "Painting layers",
                "Lighting the scene",
                "Adding the HUD"
            )
        }
        ArtifactCategory.THREE_D_MODEL -> if (AioSkillRegistry.isCosmicPrompt(promptHint)) {
            listOf(
                "Mapping the cosmos",
                "Sculpting celestial bodies",
                "Lighting & shaders",
                "Orbit controls & HUD"
            )
        } else {
            listOf(
                "World & first painted frame",
                "Geometry & materials",
                "Lighting, fog & shaders",
                "Touch orbit & HUD"
            )
        }
        ArtifactCategory.ART_IMAGE -> if (CAMERA_PHOTO_HINTS.containsMatchIn(promptHint)) {
            listOf(
                "Framing shot",
                "Tuning exposure",
                "Developing image",
                "Sharpening details"
            )
        } else {
            listOf(
                "Composing palette",
                "Painting backdrop",
                "Layering brushwork",
                "Finishing details"
            )
        }
        ArtifactCategory.VIDEO -> listOf(
            "Framing shots",
            "Grading colour",
            "Composing the frame",
            "Rendering"
        )
        ArtifactCategory.WEBSITE -> listOf(
            "Laying out",
            "Setting type",
            "Styling",
            "Polishing"
        )
        ArtifactCategory.APP_SOFTWARE -> listOf(
            "Architecting layout",
            "Wiring state & data",
            "Styling surfaces",
            "Polishing controls"
        )
        ArtifactCategory.DOCUMENT -> listOf(
            "Outlining",
            "Drafting",
            "Typesetting",
            "Proofing"
        )
        ArtifactCategory.MUSIC_AUDIO -> listOf(
            "Finding the mood",
            "Cover artwork",
            "Lettering & pads",
            "Mastering"
        )
        ArtifactCategory.STUDY_MATERIAL -> listOf(
            "Outlining curriculum",
            "Drafting cards & quiz",
            "Tuning feedback",
            "Proofing accuracy"
        )
        ArtifactCategory.COMIC -> listOf(
            "Paneling layout",
            "Inking speech",
            "Coloring panels",
            "Lettering SFX"
        )
        ArtifactCategory.ANIMATION_MOTION -> listOf(
            "Motion concept & first frame",
            "Keyframes & easing",
            "Touch response & palette",
            "Loop polish & export"
        )
        ArtifactCategory.DIAGRAM -> listOf(
            "Mapping topology",
            "Placing nodes",
            "Routing connectors",
            "Polishing labels"
        )
        ArtifactCategory.GENERAL_AIO,
        ArtifactCategory.EXTERNAL_UNCLASSIFIED -> listOf(
            "Sketching",
            "Building",
            "Refining",
            "Finishing"
        )
    }

    /**
     * Infers the target [ArtifactCategory] from the user's creation prompt, or null when the prompt
     * is clearly a conversational question / device action rather than building an artifact.
     */
    fun detectIntendedCategory(prompt: String): ArtifactCategory? {
        val lower = prompt.lowercase().trim()
        if (lower.isBlank()) return null
        if (CreationSourceTracker.isStopOrCancelPrompt(lower) || CreationSourceTracker.isCasualChatOrApproval(lower)) {
            return null
        }

        val creationVerbs = Regex(
            "\\b(?:make|build|create|design|generate|code|write|craft|develop|turn|upgrade|redesign|animate|compose|draw|paint|draft|remake|recreate|rebuild|clone|prototype|scaffold)\\b"
        )
        val mediumNouns = Regex(
            "\\b(?:game|game\\s*engine|engine|platformer|shooter|rpg|arcade|voxel|3d|three\\.?js|minecraft|gta|world|universe|cosmos|solar\\s*system|galaxy|planet|nebula|black\\s*hole|orbit|simulation|sim|ecosystem|app|tool|calculator|tracker|timer|dashboard|website|webpage|landing|portfolio|site|document|report|resume|cv|proposal|essay|handbook|invoice|letter|music|music\\s*player|audio\\s*player|player|spotify|playlist|synth|beat|sequencer|daw|drum|quiz|flashcard|study|course|comic|manga|storyboard|video|trailer|animation|motion|diagram|flowchart|mindmap|architecture|poster|artwork|painting|camera|polaroid|slides|deck|pitch|editor|studio|operating\\s*system|os)\\b"
        )
        val conversationalQuestionOnly = Regex(
            "^\\s*(?:what|why|how|who|when|where|which|explain|tell\\s+me|describe|recommend|suggest|do\\s+you|can\\s+we|is\\s+(?:this|that|it)|did\\s+you|why\\s+is)\\b"
        )
        val hasVerb = creationVerbs.containsMatchIn(lower)
        val hasNoun = mediumNouns.containsMatchIn(lower)
        if (!hasVerb && !hasNoun) return null
        // Never treat pure questions/opinions (e.g. "what is your favorite game?", "why is the game slow?") as new builds unless paired with a creation verb
        if (!hasVerb && (conversationalQuestionOnly.containsMatchIn(lower) || lower.endsWith("?") || lower.length > 72)) {
            return null
        }

        return when {
            AioSkillRegistry.isCosmicPrompt(lower) ->
                ArtifactCategory.THREE_D_MODEL
            Regex("\\b(?:3d|voxel|minecraft|blender|three\\.?js|webgl|open\\s*world|gta|sandbox)\\b").containsMatchIn(lower) ->
                ArtifactCategory.THREE_D_MODEL
            AioSkillRegistry.isGameEnginePrompt(lower) ->
                ArtifactCategory.GAME
            Regex("\\b(?:game|arcade|platformer|shooter|racer|puzzle|snake|tetris|mario|flappy|roguelike|rpg|boss|chess|pong|genshin|p\\.t\\.|survivor|runner|tower\\s*defense)\\b").containsMatchIn(lower) ->
                ArtifactCategory.GAME
            Regex("\\b(?:comic|manga|graphic novel|speech bubble|panel strip)\\b").containsMatchIn(lower) ->
                ArtifactCategory.COMIC
            AioSkillRegistry.isMusicStudioPrompt(lower) ->
                ArtifactCategory.MUSIC_AUDIO
            Regex("\\b(?:music|synth|sequencer|drum\\s*machine|beat\\s*maker|daw|audio\\s*player|music\\s*player|piano|sampler|chords|turntable|equalizer|mixer)\\b").containsMatchIn(lower) ->
                ArtifactCategory.MUSIC_AUDIO
            Regex("\\b(?:study|flashcard|quiz|trivia|exam|curriculum|worksheet|spaced repetition)\\b").containsMatchIn(lower) ->
                ArtifactCategory.STUDY_MATERIAL
            Regex("\\b(?:document|report|resume|cv|proposal|handbook|invoice|brief|whitepaper|letter|essay|article|pdf|slides|pitch deck|presentation)\\b").containsMatchIn(lower) ->
                ArtifactCategory.DOCUMENT
            Regex("\\b(?:diagram|flowchart|mind\\s*map|org\\s*chart|architecture diagram|topology|er diagram|sequence diagram|timeline)\\b").containsMatchIn(lower) ->
                ArtifactCategory.DIAGRAM
            Regex("\\b(?:animat(?:e|ed|ion|ions)|motion\\s*(?:graphic|graphics|design|piece|loop)|muse(?:\\s*motion)?|living\\s*ink|kinetic\\s*(?:type|typography|poster|title|reel)|showreel|title\\s*sequence|logo\\s*(?:reveal|anim(?:ation)?)|svg\\s*(?:morph|anim(?:ation)?)|vector\\s*(?:motion|anim(?:ation)?)|lottie|tween|keyframe|animated\\s*loop|animated\\s*poster|looping\\s*poster|opener|bumper)\\b").containsMatchIn(lower) ->
                ArtifactCategory.ANIMATION_MOTION
            Regex("\\b(?:video|trailer|commercial|teaser|reel|cutscene|cinema|film)\\b").containsMatchIn(lower) ->
                ArtifactCategory.VIDEO
            Regex("\\b(?:artwork|painting|easel|illustration|poster|portrait|camera|polaroid|snapshot|svg art)\\b").containsMatchIn(lower) ->
                ArtifactCategory.ART_IMAGE
            Regex("\\b(?:website|landing page|portfolio|web page|homepage|storefront|menu page|invitation)\\b").containsMatchIn(lower) ->
                ArtifactCategory.WEBSITE
            Regex("\\b(?:app|dashboard|tracker|calculator|timer|planner|notes|todo|kanban|calendar|editor|utility|operating\\s*system|browser|file\\s*manager|finance|budget|habit|workout|weather|alarm|clock|studio|simulation|sim)\\b").containsMatchIn(lower) ->
                ArtifactCategory.APP_SOFTWARE
            else -> ArtifactCategory.GENERAL_AIO
        }
    }

    /**
     * Builds structured staged-reasoning instructions tailored to [category] so the model plans
     * sub-steps, drafts working pieces inside `[[STAGE_DRAFT: ...]]`, verifies each stage, and
     * synthesizes the final response directly from its verified drafts.
     */
    fun buildStageReasoningPrompt(
        prompt: String,
        category: ArtifactCategory?,
        isWorkspaceMode: Boolean = false
    ): String {
        val cat = category ?: return ""
        return when (cat) {
            ArtifactCategory.ANIMATION_MOTION -> buildString {
                append("\n\nCREATIVE DIRECTION (MOTION & ANIMATION):\n")
                append("- Build ONE self-contained runnable ```html file with `<!-- @kind motion -->` or `<meta name=\"aio-kind\" content=\"motion\">` (no project folders, no scaffold, no plan pause).\n")
                append("- Pick the RIGHT real offline engine: use **pure HTML5 `<canvas>` 2D** (`requestAnimationFrame` beat-by-beat timeline, DPR-scaled) for custom narrative stories, characters, animals, props, bending/stretching/launching physics, or camera travel; use **zero-import `window.Muse`** (pre-bundled offline, NO `import`/`require`/`<script src>`) for living-ink graphic posters, kinetic typography, geometric SVG morph loops, or 3D solids (`torus|knot|sphere|ribbon|wave|vase`).\n")
                append("- Choreograph EVERY beat, object, and visual gag in the user's prompt in exact order; listen to `aio:motion-play`/`aio:motion-pause`/`aio:motion-restart` (or mount `Muse.createPlayer`) and skip fake app headers/nav bars.\n")
                append("- NEVER mention nonexistent engines or unbundled libraries, and NEVER tell the user to copy/paste HTML — AIO runs the ```html fence directly in its Motion Stage viewer.\n")
                append("- Reply with one concise sentence introducing the piece and ONE complete runnable ```html fence.")
            }
            ArtifactCategory.GAME, ArtifactCategory.THREE_D_MODEL -> buildString {
                append("\n\nCREATIVE DIRECTION (${cat.label.uppercase()}):\n")
                if (isWorkspaceMode) {
                    append("- Structure clean modular files inside the active `/projects/<slug>/` workspace (`src/index.html`, styles, modules) via `write_files_batch` / `apply_patch`, then verify with `dusk_check` / `preview_verify`.\n")
                } else {
                    append("- Ship ONE complete playable ```aio or ```html file (no project folders, no scaffold).\n")
                }
                append("- First painted frame renders immediately; wire responsive touch/pointer controls, retry/reset, and cohesive visual craft.\n")
                append("- Use crisp inline `<svg>` icons if needed (no raw Unicode emoji icons) and valid ES6 JS.\n")
                if (!isWorkspaceMode) {
                    append("- Reply with one short intro sentence, ONE complete runnable ```aio (or ```html) fence, and a brief control note.")
                }
            }
            else -> buildString {
                append("\n\nCREATIVE DIRECTION (${cat.label.uppercase()}):\n")
                if (isWorkspaceMode) {
                    append("- Architect clean modular screens, state stores, styles, and utilities inside the active `/projects/<slug>/` workspace via `write_files_batch` / `apply_patch`, and verify with `dusk_check` / `preview_verify`.\n")
                } else {
                    append("- Focus on authentic typography, cohesive surface contrast, and complete real interactivity in ONE ```aio or ```html fence.\n")
                }
                append("- Respect mobile safe-areas (`var(--aio-safe-top, env(safe-area-inset-top))`) and responsive sizing with zero horizontal overflow.\n")
                if (!isWorkspaceMode) {
                    append("- Reply with one short intro sentence, ONE complete runnable ```aio (or ```html) fence, and no workflow/checklist chatter.")
                }
            }
        }
    }

    /**
     * Extracts closed and in-flight `[[STAGE_DRAFT: Stage]]...[[/STAGE_DRAFT]]` blocks, plus any
     * substantial code blocks written directly inside a model's reasoning trace.
     */
    fun extractStageDrafts(text: String): List<StageDraft> {
        if (text.isBlank()) return emptyList()
        val out = mutableListOf<StageDraft>()
        val coveredRanges = mutableListOf<IntRange>()

        CLOSED_STAGE_DRAFT_REGEX.findAll(text).forEach { m ->
            val name = m.groupValues[1].trim().ifBlank { "Draft" }
            val body = m.groupValues[2].trim()
            if (body.isNotEmpty()) {
                out += StageDraft(stageName = name, content = body, isClosed = true)
                coveredRanges += m.range
            }
        }

        // Capture any currently streaming unclosed [[STAGE_DRAFT: ...]] tail
        val tailSearchStart = coveredRanges.maxOfOrNull { it.last + 1 } ?: 0
        if (tailSearchStart < text.length) {
            val tail = text.substring(tailSearchStart)
            OPEN_STAGE_DRAFT_REGEX.find(tail)?.let { openMatch ->
                val name = openMatch.groupValues[1].trim().ifBlank { "Draft" }
                val body = openMatch.groupValues[2].trim()
                if (body.isNotEmpty()) {
                    out += StageDraft(stageName = name, content = body, isClosed = false)
                }
            }
        }

        // Also harvest substantial code fences inside reasoning if model didn't use STAGE_DRAFT tags
        if (out.isEmpty()) {
            REASONING_CODE_FENCE_REGEX.findAll(text).forEachIndexed { idx, m ->
                val body = m.groupValues[1].trim()
                if (body.length >= 120) {
                    out += StageDraft(
                        stageName = "Reasoning Draft ${idx + 1}",
                        content = body,
                        isClosed = true
                    )
                }
            }
        }
        return out
    }

    private val STRAY_STAGE_TAG_REGEX = Regex("""\[\[\s*/?\s*STAGE_DRAFT[^\n\]]*\]?\]?""", RegexOption.IGNORE_CASE)
    private val PARTIAL_STAGE_OPEN_TAIL_REGEX = Regex("""\[\[\s*(?:/\s*)?(?:S(?:T(?:A(?:G(?:E(?:_(?:D(?:R(?:A(?:F(?:T(?::[^\n\]]*)?)?)?)?)?)?)?)?)?)?)?)?$""")
    private val STANDALONE_STAGE_HEADING_REGEX = Regex(
        """^\s*(?:#{1,4}\s*|\*{1,2})?(?:Laying out|Setting type|Styling|Polishing|Concept & World|Mechanics|3D & Audio|HUD & Polish|Architecture|Core Logic|Interactive UI|Verification|Visual Concept|Style & Motion|Components|Visual Polish)\*{0,2}\s*$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    /**
     * Strips `[[STAGE_DRAFT: ...]]` markers and orphaned stage-label headings from visible
     * assistant prose outside triple-backtick code fences.
     */
    fun stripStageDraftMarkers(text: String): String {
        if (text.isBlank()) return text
        val parts = text.split("```")
        val cleaned = StringBuilder()
        parts.forEachIndexed { idx, segment ->
            if (idx > 0) cleaned.append("```")
            if (idx % 2 == 1) {
                // Inside code fence — preserve verbatim
                cleaned.append(segment)
            } else {
                var prose = CLOSED_STAGE_DRAFT_REGEX.replace(segment, "")
                prose = OPEN_STAGE_DRAFT_REGEX.replace(prose, "")
                prose = STRAY_STAGE_TAG_REGEX.replace(prose, "")
                prose = PARTIAL_STAGE_OPEN_TAIL_REGEX.replace(prose, "")
                prose = STANDALONE_STAGE_HEADING_REGEX.replace(prose, "")
                cleaned.append(prose)
            }
        }
        return cleaned.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /**
     * Computes live stage progress across reasoning + content so the UI can show clean percentage
     * on the thumbnail while keeping exact stage labels inside `ReasoningStatusHeader`.
     */
    fun assessLiveProgress(
        reasoningTrace: String,
        streamingContent: String,
        category: ArtifactCategory,
        promptHint: String = ""
    ): StagedProgressSnapshot {
        val stages = stagesFor(category, promptHint)
        val combined = buildString {
            append(reasoningTrace)
            if (streamingContent.isNotBlank()) {
                append('\n')
                append(streamingContent)
            }
        }
        val lower = combined.lowercase()

        var highestStageIdx = 0
        stages.forEachIndexed { idx, stage ->
            if (lower.contains(stage.lowercase())) {
                highestStageIdx = idx
            }
        }

        val drafts = extractStageDrafts(reasoningTrace)
        val draftChars = drafts.sumOf { it.content.length }
        val completedStages = (highestStageIdx + if (drafts.size > highestStageIdx && drafts.lastOrNull()?.isClosed == true) 1 else 0)
            .coerceIn(0, stages.size)

        // Smooth stage + draft byte curve: ~10-28% stage 1, ~30-52% stage 2, ~54-76% stage 3, ~78-96% stage 4
        val stageBasePct = when (highestStageIdx) {
            0 -> 12
            1 -> 34
            2 -> 56
            else -> 78
        }
        val draftBoost = ((draftChars.coerceAtMost(3_600) / 3_600f) * 18f).roundToInt()
        val contentBoost = ((streamingContent.length.coerceAtMost(2_400) / 2_400f) * 12f).roundToInt()
        val pct = (stageBasePct + draftBoost + contentBoost).coerceIn(8, 97)

        return StagedProgressSnapshot(
            category = category,
            stages = stages,
            currentStageIndex = if (completedStages >= stages.size) stages.lastIndex else highestStageIdx,
            currentStageLabel = stages.getOrElse(highestStageIdx) { stages.last() },
            progressPercent = pct,
            draftCount = drafts.size,
            harvestedDraftChars = draftChars,
            hasActiveDrafting = drafts.isNotEmpty() || highestStageIdx > 0
        )
    }

    /**
     * Extracts technical symbols (JS functions, classes, const names, DOM/CSS IDs) from drafts so
     * we can verify that the final assembled creation actually preserved the drafted architecture.
     */
    fun extractDraftAnchorSymbols(drafts: List<StageDraft>, limit: Int = 24): List<String> {
        if (drafts.isEmpty()) return emptyList()
        val combined = drafts.joinToString("\n") { it.content }
        val symbols = LinkedHashSet<String>()
        val fnRegex = Regex("""\b(?:function|class|async\s+function)\s+([A-Za-z_][A-Za-z0-9_]{2,32})""")
        val idRegex = Regex("""\bid\s*=\s*["']([A-Za-z_][A-Za-z0-9_-]{2,32})["']""")
        val constFnRegex = Regex("""\b(?:const|let)\s+([A-Za-z_][A-Za-z0-9_]{3,28})\s*=\s*(?:async\s*)?(?:\([^)]*\)|[A-Za-z_][A-Za-z0-9_]*)\s*=>""")

        fnRegex.findAll(combined).forEach { m ->
            symbols.add(m.groupValues[1])
            if (symbols.size >= limit) return symbols.toList()
        }
        constFnRegex.findAll(combined).forEach { m ->
            symbols.add(m.groupValues[1])
            if (symbols.size >= limit) return symbols.toList()
        }
        idRegex.findAll(combined).forEach { m ->
            symbols.add(m.groupValues[1])
            if (symbols.size >= limit) return symbols.toList()
        }
        return symbols.toList()
    }

    /**
     * Audits whether the model actually planned/verified the 4 category stages, drafted working modules,
     * avoided emoji UI chrome, and compiled its final response faithfully from those drafts.
     */
    fun auditStageExecution(
        reasoningTrace: String,
        finalContent: String,
        category: ArtifactCategory,
        drafts: List<StageDraft> = extractStageDrafts("$reasoningTrace\n$finalContent"),
        promptHint: String = ""
    ): StageExecutionAudit {
        val expected = stagesFor(category, promptHint)
        val combinedThinking = "$reasoningTrace\n$finalContent"
        val lowerThinking = combinedThinking.lowercase()

        val covered = mutableListOf<String>()
        val missing = mutableListOf<String>()
        expected.forEach { stage ->
            val inTrace = lowerThinking.contains(stage.lowercase())
            val inDraftName = drafts.any { it.stageName.contains(stage, ignoreCase = true) }
            if (inTrace || inDraftName) covered += stage else missing += stage
        }

        val verifyKeywords = Regex(
            """\b(?:verify|verified|check|checked|edge case|responsive|360px|touch|fit|confirm|confirmed|svg)\b""",
            RegexOption.IGNORE_CASE
        )
        val verifiedCount = expected.count { stage ->
            val idx = lowerThinking.indexOf(stage.lowercase())
            val hasStageDraft = drafts.any { it.stageName.contains(stage, ignoreCase = true) }
            val hasVerifyNearby = idx >= 0 && verifyKeywords.containsMatchIn(
                combinedThinking.substring(idx, minOf(combinedThinking.length, idx + 1_200))
            )
            hasStageDraft || hasVerifyNearby
        }

        val totalDraftChars = drafts.sumOf { it.content.length }
        val extractedCreations = CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        val primary = extractedCreations.firstOrNull()
        val finalCodeChars = primary?.rawSource?.length ?: 0
        val fidelityRatio = if (totalDraftChars > 0) {
            (finalCodeChars.toFloat() / totalDraftChars.toFloat()).coerceIn(0f, 3f)
        } else 1f

        val anchors = extractDraftAnchorSymbols(drafts)
        val finalSourceLower = primary?.rawSource?.lowercase().orEmpty()
        val matchedAnchors = if (anchors.isEmpty() || finalSourceLower.isBlank()) {
            anchors.size
        } else {
            anchors.count { sym -> finalSourceLower.contains(sym.lowercase()) }
        }
        val anchorOverlap = if (anchors.isEmpty()) 1f else matchedAnchors.toFloat() / anchors.size.toFloat()

        val htmlForAudit = primary?.project?.htmlContent.orEmpty()
        val emojiCount = if (htmlForAudit.isNotBlank()) {
            AioAutonomousQualityEngine.detectUiEmojis(htmlForAudit).size
        } else 0
        val qualityReport = if (htmlForAudit.isNotBlank()) {
            AioAutonomousQualityEngine.auditArtifact(
                htmlContent = htmlForAudit,
                category = category.name.lowercase()
            )
        } else null
        val hasLazyTruncation = primary != null && (primary.isTruncatedFence || LAZY_TRUNCATION_REGEX.containsMatchIn(primary.rawSource))

        val reasons = mutableListOf<String>()
        val expectsRunnableArtifact = (category != ArtifactCategory.GENERAL_AIO &&
            category != ArtifactCategory.EXTERNAL_UNCLASSIFIED) ||
            drafts.isNotEmpty()
        if (extractedCreations.isEmpty() && expectsRunnableArtifact) {
            reasons += "No runnable ```aio/html creation emitted in final output"
        }
        if (needsDraftConsolidation(reasoningTrace, finalContent, drafts)) {
            reasons += "Final creation drifted or shrank from harvested reasoning drafts"
        }
        if (extractedCreations.isEmpty() && expectsRunnableArtifact && missing.size >= 2 && totalDraftChars < 400) {
            reasons += "Skipped required creation stages (${missing.joinToString()})"
        }
        if (anchors.size >= 3 && anchorOverlap < 0.35f) {
            reasons += "Final code dropped core drafted symbols (${matchedAnchors}/${anchors.size} kept)"
        }
        if (hasLazyTruncation) {
            reasons += "Creation is truncated or contains TODO/omitted placeholder comments"
        }
        if (emojiCount >= 3) {
            reasons += "Contains $emojiCount raw Unicode emoji UI icons instead of crisp inline SVG"
        }
        // Enforce structural/critical quality gates without rejecting compact faithful @kind AIO DSL outputs
        qualityReport?.let { report ->
            val criticalIssues = report.issuesFound.filter { issue ->
                issue.contains("placeholder", true) ||
                    issue.contains("blocking alert", true) ||
                    issue.contains("syntax", true) ||
                    issue.contains("broken", true) ||
                    issue.contains("Missing standard HTML5", true) ||
                    issue.contains("viewport", true) ||
                    issue.contains("default geometry", true)
            }
            criticalIssues.take(6).forEach { issue ->
                if (issue !in reasons) reasons += issue
            }
            if (report.brokenHandlerCount > 0) {
                val brokenMsg = report.issuesFound.firstOrNull { it.contains("handler", true) || it.contains("button", true) }
                    ?: "Contains ${report.brokenHandlerCount} unwired or dead UI handler(s)"
                if (brokenMsg !in reasons) reasons += brokenMsg
            }
            val isFaithfulAioDslOutput = primary?.rawSource?.contains("@kind", ignoreCase = true) == true &&
                anchors.isNotEmpty() && anchorOverlap >= 0.85f && emojiCount == 0
            if (!report.passesAllGates && !isFaithfulAioDslOutput) {
                report.issuesFound.take(6).forEach { issue ->
                    if (issue !in reasons) reasons += issue
                }
                if (report.visualScore < 3.8f) {
                    reasons += "Visual craft score ${"%.1f".format(report.visualScore)}/5 — raise first-frame density, SVG icons, and domain-authentic art direction"
                }
                if (report.structuralScore < 4.0f) {
                    reasons += "Structural score ${"%.1f".format(report.structuralScore)}/5 — wire game loop, touch input, and sufficient JS behaviour"
                }
            }
        }

        return StageExecutionAudit(
            category = category,
            expectedStages = expected,
            coveredStages = covered,
            missingStages = missing,
            verifiedStagesCount = verifiedCount,
            draftsCount = drafts.size,
            totalDraftChars = totalDraftChars,
            finalCodeChars = finalCodeChars,
            draftFidelityRatio = fidelityRatio,
            anchorOverlapRatio = anchorOverlap,
            emojiUiCount = emojiCount,
            requiresEnforcementPass = reasons.isNotEmpty(),
            failureReasons = reasons
        )
    }

    /**
     * Detects when a deep-reasoning model produced strong implementation drafts in reasoning,
     * yet emitted a watered-down, truncated, or mismatched final output.
     */
    fun needsDraftConsolidation(
        reasoningTrace: String,
        finalContent: String,
        drafts: List<StageDraft>
    ): Boolean {
        if (drafts.isEmpty()) return false
        val substantialDraftChars = drafts.sumOf { it.content.length }
        if (substantialDraftChars < 320) return false

        val finalTrimmed = finalContent.trim()
        if (finalTrimmed.length < 180) return true

        val extractedCreations = CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        if (extractedCreations.isEmpty()) {
            // Model drafted code/markup while reasoning, then replied without shipping an executable creation
            val draftsContainBuildArtifact = drafts.any { d ->
                val l = d.content.lowercase()
                l.contains("<canvas") || l.contains("<ui>") || l.contains("<html") ||
                    l.contains("<style") || l.contains("<script") || l.contains("function ")
            }
            if (draftsContainBuildArtifact && substantialDraftChars >= 450) return true
        } else {
            val primary = extractedCreations.first()
            val finalCodeLen = primary.rawSource.length
            if (LAZY_TRUNCATION_REGEX.containsMatchIn(primary.rawSource)) return true
            if (substantialDraftChars >= 900 && finalCodeLen < (substantialDraftChars * 0.45f).toInt()) {
                return true
            }
        }
        return false
    }

    /**
     * Builds a surgical consolidation request feeding the model its own harvested stage drafts so
     * it compiles them faithfully instead of re-deriving a weaker version.
     */
    fun buildConsolidationPrompt(
        userPrompt: String,
        titleHint: String,
        category: ArtifactCategory,
        drafts: List<StageDraft>,
        partialFinalContent: String
    ): String = buildStrictEnforcementPrompt(
        userPrompt = userPrompt,
        titleHint = titleHint,
        category = category,
        audit = auditStageExecution(
            reasoningTrace = drafts.joinToString("\n") { "**${it.stageName}**\n${it.content}" },
            finalContent = partialFinalContent,
            category = category,
            drafts = drafts,
            promptHint = userPrompt
        ),
        drafts = drafts,
        partialFinalContent = partialFinalContent
    )

    fun buildStrictEnforcementPrompt(
        userPrompt: String,
        titleHint: String,
        category: ArtifactCategory,
        audit: StageExecutionAudit,
        drafts: List<StageDraft>,
        partialFinalContent: String
    ): String = buildString {
        append("FINAL STRICT ASSEMBLY & STAGE VERIFICATION (${category.label.uppercase()})\n")
        append("User Goal: ").append(userPrompt.take(700)).append("\n")
        if (titleHint.isNotBlank()) append("Title: ").append(titleHint).append("\n")
        if (audit.failureReasons.isNotEmpty()) {
            append("\nAudit findings to fix right now:\n")
            audit.failureReasons.forEach { append("- ").append(it).append("\n") }
        }
        if (audit.missingStages.isNotEmpty()) {
            append("\nIncomplete creation stages (complete & verify these before outputting):\n")
            audit.missingStages.forEachIndexed { i, stage ->
                append("${i + 1}. $stage — break down sub-steps, implement, and verify mobile 360px fit + controls.\n")
            }
        }
        // Category-specific hard requirements so enforcement is actionable, not vague
        when (category) {
            ArtifactCategory.GAME, ArtifactCategory.THREE_D_MODEL -> {
                append("\nHARD PLAYABILITY REQUIREMENTS (must all be true in the final artifact):\n")
                append("1. First painted frame shows a live title screen or playable scene — never a blank/solid/loading stub.\n")
                append("2. requestAnimationFrame (or Three.js setAnimationLoop) drives the main loop at a 60fps target.\n")
                append("3. Touch/pointer handlers work on a phone (dual-thumb or single-tap); include an on-screen control legend if needed.\n")
                append("4. Pause, retry/game-over (or equivalent), and at least one juice effect (shake, particles, hit flash, or floating text).\n")
                append("5. Safe-area HUD padding; crisp inline <svg> icons only (zero emoji UI).\n")
            }
            ArtifactCategory.ANIMATION_MOTION -> {
                append("\nHARD MOTION REQUIREMENTS:\n")
                append("1. Auto-plays smoothly on frame 1 using a real offline engine: pure DPR-scaled HTML5 `<canvas>` 2D (`requestAnimationFrame` timeline) for custom narrative/character/physics/camera scenes, OR zero-import `window.Muse` (`Muse.validate(doc)` + `Muse.createPlayer`) for living-ink graphic/kinetic-type/geometric-morph loops.\n")
                append("2. Executes EVERY specific beat, object, and action requested by the user — never substitute unrelated blobs, knots, or demo presets, and never reference nonexistent engines or ask the user to copy HTML.\n")
                append("3. Clean full-bleed motion stage (`<!-- @kind motion -->`, zero fake app headers/nav chrome) wired to `aio:motion-play`/`aio:motion-pause`/`aio:motion-restart` (or `window.__aioMusePlayer`).\n")
                append("4. Never ship a static image labeled as animation.\n")
            }
            else -> Unit
        }
        val anchors = extractDraftAnchorSymbols(drafts)
        if (anchors.isNotEmpty()) {
            append("\nPRESERVE THESE DRAFTED SYMBOLS / IDs VERBATIM: ")
            append(anchors.joinToString(", ")).append("\n")
        }
        if (drafts.isNotEmpty()) {
            append("\nYour staged reasoning already designed and verified these concrete modules. Compile ALL of them directly into ONE complete, runnable, cohesive ```aio creation with ZERO placeholders, ZERO truncation, and crisp inline `<svg>` UI icons (no raw emojis):\n\n")
            drafts.take(6).forEachIndexed { idx, draft ->
                append("--- DRAFT ${idx + 1}: ${draft.stageName} ---\n")
                append(draft.content.take(4_500)).append("\n\n")
            }
        } else {
            append("\nComplete all 4 stages (${audit.expectedStages.joinToString(" -> ")}) and emit ONE complete, runnable, cohesive ```aio creation with crisp inline `<svg>` UI icons (no raw emojis).\n\n")
        }
        if (partialFinalContent.isNotBlank()) {
            append("--- PREVIOUS OUTPUT (preserve working structure, fix every gap above) ---\n")
            append(partialFinalContent.take(2_500)).append("\n\n")
        }
        append("Return one short intro sentence, then the COMPLETE assembled ```aio fence, then one short sentence on how to use it.")
    }
}
