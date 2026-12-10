package com.example.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect

/**
 * Logical chunk of a large pasted code block, document, or existing creation source
 * produced for models with tighter context windows (e.g. Pollinations / DeepSeek public tier).
 */
data class TextSection(
    val index: Int,          // 1-based
    val total: Int,
    val sourceName: String,
    val startLine: Int,      // 1-based
    val endLine: Int,        // 1-based inclusive
    val headingHint: String, // e.g. "<style>", "function update()", "Lines 1-140"
    val content: String
)

data class ProgressiveReadOutcome(
    val accumulatedNotes: String,
    val sectionsRead: Int,
    val totalCharsRead: Int,
    val compactExcerptForFinalPass: String,
    val totalSections: Int = sectionsRead,
    val omittedSections: List<TextSection> = emptyList(),
    val manifestLedger: String = ""
)

/**
 * Detects limited-context models & large pasted inputs, splits code/documents along natural
 * structural boundaries (functions, tags, headings), and runs slow, section-by-section
 * reasoning passes so low-context models (like Pollinations DeepSeek) can understand and
 * modify massive files without triggering provider context-length errors.
 *
 * Large-context models (e.g. Gemini 1M, Claude 200K) bypass chunked reading and receive the
 * full text directly in a single fast request.
 */
object ProgressiveContextReader {

    /** Auto-convert pasted text in Chat composer into an attachment pill at/above these sizes. */
    const val AUTO_ATTACH_PASTE_MIN_CHARS = 1_200
    const val AUTO_ATTACH_PASTE_MIN_LINES = 26

    /** True when the model has a small effective input window and benefits from section reading. */
    fun isLowContextModel(model: CatalogModel): Boolean {
        if (model.providerId == ProviderId.POLLINATIONS) return true
        if (model.contextLength <= 32_000) return true
        if (model.providerId == ProviderId.OPENROUTER && model.isFree && model.contextLength <= 48_000) return true
        return false
    }

    /** Safe total input character budget (user prompt + attachments + active creation source). */
    fun effectiveSafeInputChars(model: CatalogModel): Int = when {
        model.providerId == ProviderId.POLLINATIONS &&
            (model.id.contains("deepseek", true) || model.id.contains("reason", true)) -> 7_200
        model.providerId == ProviderId.POLLINATIONS -> 9_500
        model.providerId == ProviderId.OPENROUTER && model.isFree ->
            (model.contextLength * 1.35).toInt().coerceIn(8_000, 26_000)
        model.contextLength <= 32_000 ->
            (model.contextLength * 1.5).toInt().coerceIn(7_000, 32_000)
        else ->
            (model.contextLength * 2.2).toInt().coerceIn(40_000, 320_000)
    }

    /** Per-section character size during progressive slow-reading passes. */
    fun sectionSizeChars(model: CatalogModel): Int = when {
        model.providerId == ProviderId.POLLINATIONS -> 3_400
        model.contextLength <= 16_000 -> 3_800
        model.contextLength <= 32_000 -> 5_500
        else -> 9_000
    }

    fun shouldUseProgressiveReading(
        model: CatalogModel,
        combinedInputChars: Int,
        forceOnOverflow: Boolean = false
    ): Boolean {
        if (forceOnOverflow && combinedInputChars > 3_600) return true
        if (!isLowContextModel(model)) return false
        return combinedInputChars > effectiveSafeInputChars(model)
    }

    fun looksLikeContextOverflow(errorMessage: String): Boolean {
        val lower = errorMessage.lowercase()
        return lower.contains("context length") ||
            lower.contains("maximum context") ||
            lower.contains("context window") ||
            lower.contains("too many tokens") ||
            lower.contains("token limit") ||
            lower.contains("prompt is too long") ||
            lower.contains("input too long") ||
            lower.contains("maxinputchars") ||
            lower.contains("payload too large") ||
            lower.contains("exceeds the limit") ||
            lower.contains("request entity too large") ||
            lower.contains("http 413")
    }

    /** Infers a helpful filename extension for large auto-attached pasted text/code. */
    fun detectPasteFilename(text: String, index: Int): String {
        val sample = text.trimStart().take(1200)
        val lower = sample.lowercase()
        val ext = when {
            lower.contains("@kind ") && (lower.contains("<ui>") || lower.contains("<logic>")) -> "aio"
            lower.startsWith("<!doctype html") || lower.contains("<html") || (lower.contains("<div") && lower.contains("<style")) -> "html"
            lower.startsWith("{") || lower.startsWith("[") -> if (sample.contains("\"") && sample.contains(":")) "json" else "txt"
            Regex("""\b(package\s+\w+|fun\s+\w+\(|@Composable|data\s+class)\b""").containsMatchIn(sample) -> "kt"
            Regex("""\b(def\s+\w+\(|import\s+\w+|from\s+\w+\s+import|if\s+__name__\s*==)\b""").containsMatchIn(sample) -> "py"
            Regex("""\b(interface\s+\w+|type\s+\w+\s*=|:\s*(string|number|boolean))\b""").containsMatchIn(sample) -> "ts"
            Regex("""\b(function\s+\w+|const\s+\w+\s*=|document\.|window\.|=>\s*\{)\b""").containsMatchIn(sample) -> "js"
            Regex("""(^|\n)\s*[.#a-zA-Z][\w\s,.:>+~-]*\{[^}]*:[^}]*\}""").containsMatchIn(sample) -> "css"
            lower.contains("<svg") -> "svg"
            sample.startsWith("# ") || sample.contains("\n## ") -> "md"
            else -> "txt"
        }
        val label = if (ext == "txt") "pasted_text" else "pasted_code"
        return "${label}_$index.$ext"
    }

    /**
     * Splits [text] along natural line / block boundaries (HTML/AIO tags, function/class declarations,
     * markdown headings, or blank lines) so each section stays within [maxSectionChars].
     */
    fun splitIntoLogicalSections(
        text: String,
        sourceName: String = "input",
        maxSectionChars: Int = 3_400
    ): List<TextSection> {
        val normalized = text.replace("\r\n", "\n")
        if (normalized.isBlank()) return emptyList()
        val safeMax = maxSectionChars.coerceAtLeast(800)
        val lines = normalized.lines()
        val chunks = mutableListOf<Triple<Int, Int, String>>() // startLine, endLine, body

        val boundaryRegex = Regex(
            """^\s*(<(?:ui|style|logic|script|data|section|header|main|footer|nav|body|head)\b|</(?:style|script|ui|logic)>|#{1,3}\s+|(?:export\s+)?(?:async\s+)?function\s+\w+|(?:public\s+|private\s+|internal\s+)?(?:data\s+|sealed\s+)?(?:class|interface|object|fun|def)\s+\w+|@[a-z]+\s)""",
            RegexOption.IGNORE_CASE
        )

        var startIdx = 0
        while (startIdx < lines.size) {
            var charCount = 0
            var endIdx = startIdx
            var bestBreakIdx = -1

            while (endIdx < lines.size) {
                val line = lines[endIdx]
                val nextLen = charCount + line.length + if (endIdx > startIdx) 1 else 0
                if (nextLen > safeMax && endIdx > startIdx) {
                    break
                }
                // Remember clean structural boundary in the second half of the section window
                if (endIdx > startIdx && charCount >= (safeMax * 0.48f).toInt()) {
                    if (line.isBlank() || boundaryRegex.containsMatchIn(line)) {
                        bestBreakIdx = endIdx - 1
                    }
                }
                charCount = nextLen
                endIdx++
            }

            // If a single line alone exceeds safeMax (minified JS/CSS), slice it safely
            if (endIdx == startIdx + 1 && lines[startIdx].length > safeMax) {
                val giant = lines[startIdx]
                var pos = 0
                while (pos < giant.length) {
                    val sliceEnd = (pos + safeMax).coerceAtMost(giant.length)
                    chunks += Triple(startIdx + 1, startIdx + 1, giant.substring(pos, sliceEnd))
                    pos = sliceEnd
                }
                startIdx = endIdx
                continue
            }

            val chosenEndInclusive = if (endIdx < lines.size && bestBreakIdx >= startIdx) {
                bestBreakIdx
            } else {
                (endIdx - 1).coerceAtLeast(startIdx)
            }
            val body = lines.subList(startIdx, chosenEndInclusive + 1).joinToString("\n")
            chunks += Triple(startIdx + 1, chosenEndInclusive + 1, body)
            startIdx = chosenEndInclusive + 1
        }

        val total = chunks.size
        return chunks.mapIndexed { i, (sLine, eLine, body) ->
            val hint = detectHeadingHint(body, sLine, eLine)
            TextSection(
                index = i + 1,
                total = total,
                sourceName = sourceName,
                startLine = sLine,
                endLine = eLine,
                headingHint = hint,
                content = body
            )
        }
    }

    private fun detectHeadingHint(body: String, startLine: Int, endLine: Int): String {
        val firstInteresting = body.lines().firstOrNull { line ->
            val t = line.trim()
            t.startsWith("<style", true) ||
                t.startsWith("<script", true) ||
                t.startsWith("<ui", true) ||
                t.startsWith("<logic", true) ||
                t.startsWith("<data", true) ||
                t.startsWith("function ") ||
                t.startsWith("class ") ||
                t.startsWith("fun ") ||
                t.startsWith("def ") ||
                t.startsWith("# ") ||
                t.startsWith("## ")
        }?.trim()?.take(36)
        return if (!firstInteresting.isNullOrBlank()) {
            "$firstInteresting · L$startLine–$endLine"
        } else {
            "Lines $startLine–$endLine"
        }
    }

    data class SectionSelectionPlan(
        val selected: List<TextSection>,
        val omitted: List<TextSection>,
        val manifestLedger: String
    )

    fun selectSectionsAndBuildLedger(
        sections: List<TextSection>,
        maxSectionsToRead: Int = 8,
        userGoal: String = ""
    ): SectionSelectionPlan {
        if (sections.isEmpty()) {
            return SectionSelectionPlan(emptyList(), emptyList(), "")
        }
        val safeMax = maxSectionsToRead.coerceAtLeast(1)
        val capped = if (sections.size > safeMax) {
            val goalKeywords = extractGoalKeywords(userGoal)
            val picked = linkedSetOf<Int>()
            picked += 0
            if (sections.size > 1 && (safeMax >= 3 || goalKeywords.isEmpty())) picked += sections.lastIndex

            // Prioritize highest goal-relevant sections first (up to half of remaining budget),
            // then fill remaining slots evenly across the file for structural breadth.
            if (goalKeywords.isNotEmpty() && picked.size < safeMax) {
                val relevanceBudget = ((safeMax - picked.size) + 1) / 2
                val ranked = sections.indices
                    .filter { it !in picked }
                    .map { idx -> idx to scoreSectionRelevance(sections[idx], goalKeywords) }
                    .filter { it.second > 0 }
                    .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })
                    .take(relevanceBudget)
                ranked.forEach { picked += it.first }
            }

            if (picked.size < safeMax) {
                if (sections.size > 2 && 1 !in picked && picked.size < safeMax) picked += 1
                val step = (sections.size - 1).toDouble() / (safeMax - 1).coerceAtLeast(1)
                for (k in 0 until safeMax) {
                    if (picked.size >= safeMax) break
                    picked += kotlin.math.round(k * step).toInt().coerceIn(0, sections.lastIndex)
                }
                for (idx in sections.indices) {
                    if (picked.size >= safeMax) break
                    picked += idx
                }
            }

            picked.take(safeMax).sorted().map { sections[it] }
        } else {
            sections
        }
        val selectedKeys = capped.map { it.sourceName to it.index }.toSet()
        val omitted = sections.filter { (it.sourceName to it.index) !in selectedKeys }
        val ledger = buildString {
            append("CONTEXT MANIFEST (${capped.size}/${sections.size} sections supplied):\n")
            capped.forEach { s ->
                append("- READ [${s.sourceName} #${s.index}/${s.total} · ${s.headingHint} · ${s.content.length} chars]\n")
            }
            if (omitted.isNotEmpty()) {
                append("OMITTED SECTIONS (${omitted.size} skipped to stay within compact model section cap of $safeMax; do not invent unobserved details from these ranges):\n")
                omitted.take(12).forEach { s ->
                    append("- OMITTED [${s.sourceName} #${s.index}/${s.total} · L${s.startLine}–${s.endLine} · ${s.headingHint}]\n")
                }
                if (omitted.size > 12) {
                    append("- ...plus ${omitted.size - 12} more omitted section(s)\n")
                }
            }
            val symbolLines = sections.mapNotNull { s ->
                val syms = extractSectionSymbols(s.content).take(6)
                if (syms.isEmpty()) null else "- #${s.index} (L${s.startLine}–${s.endLine}): ${syms.joinToString(", ")}"
            }.take(16)
            if (symbolLines.isNotEmpty()) {
                append("SYMBOL DIRECTORY:\n")
                symbolLines.forEach { append(it).append('\n') }
            }
        }.trim()
        return SectionSelectionPlan(selected = capped, omitted = omitted, manifestLedger = ledger)
    }

    private val GOAL_STOPWORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "your", "have",
        "make", "create", "build", "update", "modify", "change", "please", "want", "need",
        "file", "code", "game", "app", "screen", "button", "section", "all", "more"
    )

    private fun extractGoalKeywords(goal: String): List<String> =
        Regex("[A-Za-z0-9_]{3,}")
            .findAll(goal.lowercase())
            .map { it.value }
            .filter { it !in GOAL_STOPWORDS }
            .distinct()
            .take(16)
            .toList()

    private fun scoreSectionRelevance(section: TextSection, keywords: List<String>): Int {
        val hay = (section.headingHint + "\n" + section.content).lowercase()
        var score = 0
        for (kw in keywords) {
            if (hay.contains(kw)) {
                score += if (section.headingHint.lowercase().contains(kw)) 4 else 2
            }
        }
        return score
    }

    private fun extractSectionSymbols(content: String): List<String> {
        val found = linkedSetOf<String>()
        val fnRegex = Regex("""(?:function|class|fun|def|const|let)\s+([A-Za-z_][A-Za-z0-9_]{2,})""")
        fnRegex.findAll(content).take(8).forEach { found += it.groupValues[1] }
        val idRegex = Regex("""id\s*=\s*["']([A-Za-z_][A-Za-z0-9_-]{2,})["']""")
        idRegex.findAll(content).take(4).forEach { found += "#${it.groupValues[1]}" }
        return found.toList()
    }

    /**
     * Feeds [sections] one by one to [adapter] so a limited-context / reasoning model can
     * inspect large code or documents progressively, maintaining a bounded structured notebook
     * and emitting live activity headings via [onStatusHeading].
     */
    suspend fun readSectionsProgressively(
        adapter: ProviderAdapter,
        model: CatalogModel,
        userGoal: String,
        sections: List<TextSection>,
        maxSectionsToRead: Int = 8,
        onStatusHeading: (heading: String, detail: String) -> Unit
    ): ProgressiveReadOutcome {
        val plan = selectSectionsAndBuildLedger(sections, maxSectionsToRead, userGoal = userGoal)
        val capped = plan.selected

        val notebook = StringBuilder()
        var totalChars = 0

        for ((stepIdx, section) in capped.withIndex()) {
            currentCoroutineContext().ensureActive()
            totalChars += section.content.length
            val displayIdx = stepIdx + 1
            val displayTotal = capped.size
            onStatusHeading(
                "Reading section $displayIdx of $displayTotal",
                "${section.sourceName} (${section.headingHint})"
            )

            val priorNotes = notebook.toString().takeLast(2_200).ifBlank { "(none yet — first section)" }
            val stepPrompt = buildString {
                append("USER GOAL: ").append(userGoal.take(400)).append("\n\n")
                append("NOTES FROM EARLIER SECTIONS:\n").append(priorNotes).append("\n\n")
                append("NOW READING SECTION ${section.index}/${section.total} of `${section.sourceName}` (${section.headingHint}):\n")
                append("```\n").append(section.content).append("\n```\n\n")
                append("Extract ONLY concise, exact technical notes from THIS section that are needed to satisfy the user's goal: ")
                append("key functions/classes, DOM element IDs, CSS variables/palette, state variables, game loop/data structures, bugs, and exact lines to modify or keep. ")
                append("Max 8 bullet points. Do NOT output the full rewritten file yet — only reading notes.")
            }

            val acc = StringBuilder()
            var completed = ""
            try {
                adapter.streamChat(
                    NormalizedChatRequest(
                        model = model,
                        messages = listOf(ChatTurn("user", stepPrompt)),
                        systemPrompt = "You are reading a large file section by section because of a compact context window. Be exact, factual, and concise. Preserve real identifier names and line numbers.",
                        enableSearchGrounding = false,
                        enableHighThinking = false,
                        allowPaidFallback = false
                    )
                ).collect { ev ->
                    when (ev) {
                        is NormalizedStreamEvent.Delta -> if (ev.textDelta.isNotEmpty()) acc.append(ev.textDelta)
                        is NormalizedStreamEvent.Completed -> completed = ev.fullText.ifBlank { acc.toString() }
                        is NormalizedStreamEvent.Error -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep heuristic fallback notes if a single section call drops
            }

            val noteBody = completed.ifBlank { acc.toString() }.trim()
                .ifBlank { fallbackHeuristicSummary(section) }
                .take(700)
            notebook.append("### [${section.sourceName} · Section ${section.index}/${section.total} · ${section.headingHint}]\n")
            notebook.append(noteBody).append("\n\n")
        }

        // Keep head + tail structural anchor snippet for the final pass so syntax & style stay faithful
        val excerpt = buildString {
            val first = sections.firstOrNull()
            val last = sections.lastOrNull()?.takeIf { it.index != first?.index }
            if (first != null) {
                append("--- Opening anchor (${first.sourceName}, ${first.headingHint}) ---\n")
                append(first.content.take(1_100)).append("\n")
            }
            if (last != null) {
                append("--- Closing anchor (${last.sourceName}, ${last.headingHint}) ---\n")
                append(last.content.takeLast(900)).append("\n")
            }
        }

        return ProgressiveReadOutcome(
            accumulatedNotes = notebook.toString().take(4_800).trim(),
            sectionsRead = capped.size,
            totalCharsRead = totalChars,
            compactExcerptForFinalPass = excerpt,
            totalSections = sections.size,
            omittedSections = plan.omitted,
            manifestLedger = plan.manifestLedger
        )
    }

    private fun fallbackHeuristicSummary(section: TextSection): String {
        val defs = section.content.lines()
            .map { it.trim() }
            .filter { l ->
                l.startsWith("function ") || l.startsWith("const ") || l.startsWith("class ") ||
                    l.startsWith("fun ") || l.startsWith("def ") || l.startsWith("<style") ||
                    l.startsWith("<script") || l.startsWith("<canvas") || l.startsWith("@")
            }
            .take(8)
        return if (defs.isNotEmpty()) {
            defs.joinToString("\n") { "- ${it.take(90)}" }
        } else {
            "- ${section.content.length} chars (${section.headingHint})"
        }
    }
}
