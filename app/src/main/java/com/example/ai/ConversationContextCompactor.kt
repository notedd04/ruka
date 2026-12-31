package com.example.ai

/**
 * Keeps multi-turn conversations coherent beyond strict free-tier context ceilings
 * (especially OpenRouter :free endpoints that enforce smaller combined input + output budgets).
 *
 * Strategy:
 * 1. Keep the most recent turns verbatim (default up to [maxRecentTurns] turns).
 * 2. Condense all earlier turns into a structured rolling summary block.
 * 3. Enforce a safe character/token budget relative to the model's context length so
 *    input + output reservation never triggers provider length-limit errors.
 */
object ConversationContextCompactor {

    data class CompactedHistory(
        val turns: List<ChatTurn>,
        val summarizedTurnCount: Int,
        val estimatedInputTokens: Int
    )

    fun compactForRequest(
        messages: List<ChatTurn>,
        systemPrompt: String,
        model: CatalogModel,
        maxRecentTurns: Int = 8,
        ultraCompact: Boolean = false,
        preserveLatestCreationSource: Boolean = true,
        allowWorkspaceHints: Boolean = false
    ): CompactedHistory {
        if (messages.isEmpty()) {
            return CompactedHistory(
                turns = emptyList(),
                summarizedTurnCount = 0,
                estimatedInputTokens = estimateTokens(systemPrompt)
            )
        }

        // Conservative effective input budget so output tokens always have breathing room
        val isSmallContext = ProgressiveContextReader.isLowContextModel(model)
        val rawBudgetCeiling = (model.contextLength * 0.75).toInt()
        val maxWindowTokens = when {
            ultraCompact -> 3_600
            isSmallContext -> (model.contextLength * 0.45).toInt().coerceIn(3_600, 12_000)
            model.providerId == ProviderId.OPENROUTER && model.isFree ->
                (model.contextLength * 0.45).toInt().coerceIn(4_800, 18_000)
            else ->
                rawBudgetCeiling.coerceIn(12_000, 96_000)
        }

        val systemTokens = estimateTokens(systemPrompt)
        val rawTotalTokens = systemTokens + estimateListTokens(messages)
        val overSeventyFivePercent = rawTotalTokens > (model.contextLength * 0.75).toInt() ||
            rawTotalTokens > maxWindowTokens
        val remainingTokenBudget = (maxWindowTokens - systemTokens - 600).coerceAtLeast(1_800)
        val keepWindow = if (ultraCompact || overSeventyFivePercent) minOf(maxRecentTurns, 6) else maxRecentTurns

        val keepCreationVerbatim = preserveLatestCreationSource && !ultraCompact && !isSmallContext && !overSeventyFivePercent
        val latestCreationIdx = if (keepCreationVerbatim) {
            messages.indexOfLast { turn ->
                turn.role == "assistant" && CREATION_FENCE_REGEX.containsMatchIn(turn.content)
            }
        } else {
            -1
        }

        // Clean oversized tool/code fences inside older turns while keeping the very latest 2 turns,
        // any explicit [ACTIVE CREATION SOURCE] block, and the newest creation turn intact.
        val sanitizedMessages = messages.mapIndexed { idx, turn ->
            val isVeryRecent = idx >= messages.lastIndex - 1
            val isExplicitSource = turn.content.contains("[ACTIVE CREATION SOURCE", ignoreCase = true)
            val isProtectedCreation = idx == latestCreationIdx && estimateTokens(turn.content) < (remainingTokenBudget * 0.55).toInt()
            if (isVeryRecent || isExplicitSource || isProtectedCreation) {
                turn
            } else {
                turn.copy(
                    content = condenseVerboseBlocks(
                        text = turn.content,
                        maxChars = if (ultraCompact) 650 else 1_400,
                        allowWorkspaceHints = allowWorkspaceHints
                    )
                )
            }
        }

        // Always keep at least the latest user turn verbatim
        val recentSliceStart = (sanitizedMessages.size - keepWindow).coerceAtLeast(0)
        val olderTurns = sanitizedMessages.subList(0, recentSliceStart).toMutableList()
        val recentTurns = sanitizedMessages.subList(recentSliceStart, sanitizedMessages.size).toMutableList()

        // Trim recentTurns from the front if recent turns alone exceed budget (never drop the last turn)
        while (recentTurns.size > 2 && estimateListTokens(recentTurns) > remainingTokenBudget) {
            val evicted = recentTurns.removeAt(0)
            olderTurns.add(evicted)
        }

        val allEarlier = olderTurns.toList()

        val finalTurns = mutableListOf<ChatTurn>()
        if (allEarlier.isNotEmpty()) {
            val summaryBudgetChars = if (ultraCompact) 900 else 1_800
            val summaryText = buildRollingSummary(allEarlier, summaryBudgetChars, allowWorkspaceHints)
            if (summaryText.isNotBlank()) {
                // Inject as a lightweight leading user/assistant recap pair so strict role-alternation APIs stay valid
                finalTurns.add(
                    ChatTurn(
                        role = "user",
                        content = "[Earlier conversation recap (${allEarlier.size} earlier messages)]:\n$summaryText"
                    )
                )
                finalTurns.add(
                    ChatTurn(
                        role = "assistant",
                        content = "Understood — I have the context from those earlier turns."
                    )
                )
            }
        }

        // Guarantee recentTurns fit strictly within remaining budget
        while (recentTurns.size > 1 && (estimateListTokens(finalTurns) + estimateListTokens(recentTurns)) > remainingTokenBudget) {
            // Prefer evicting non-source turns before dropping an explicit [ACTIVE CREATION SOURCE] turn
            val dropIdx = recentTurns.indexOfFirst {
                !it.content.contains("[ACTIVE CREATION SOURCE", ignoreCase = true)
            }.takeIf { it in 0 until recentTurns.lastIndex } ?: 0
            recentTurns.removeAt(dropIdx)
        }

        // Safety clamp on single giant final prompt only when exceeding the model's real budget
        if (recentTurns.isNotEmpty()) {
            val last = recentTurns.last()
            val maxSingleChars = (remainingTokenBudget * 3.2).toInt()
            if (last.content.length > maxSingleChars) {
                recentTurns[recentTurns.lastIndex] = last.copy(
                    content = last.content.take(maxSingleChars) + "\n...[truncated for context limit]"
                )
            }
        }

        finalTurns.addAll(recentTurns)

        val totalEstTokens = systemTokens + estimateListTokens(finalTurns)
        return CompactedHistory(
            turns = finalTurns,
            summarizedTurnCount = allEarlier.size,
            estimatedInputTokens = totalEstTokens
        )
    }

    private val CREATION_FENCE_REGEX = Regex(
        "```(?:aio|aio-ark|html|htm)\\b[\\s\\S]{120,}?```",
        RegexOption.IGNORE_CASE
    )

    fun recommendedMaxOutputTokens(model: CatalogModel, estimatedInputTokens: Int): Int {
        val rawCeiling = (model.contextLength - estimatedInputTokens - 256).coerceAtLeast(1_024)
        val tierCap = when {
            ModelCapability.REASONING in model.capabilities -> 65_536
            model.providerId == ProviderId.GEMINI ||
                model.providerId == ProviderId.ANTHROPIC ||
                model.providerId == ProviderId.OPENAI -> 65_536
            model.providerId == ProviderId.OPENROUTER && model.isFree -> 32_768
            else -> 32_768
        }
        val providerCap = model.maxCompletionTokens?.takeIf { it > 0 } ?: Int.MAX_VALUE
        val targetCap = minOf(rawCeiling, tierCap, providerCap)
        return targetCap.coerceAtLeast(minOf(1_024, providerCap))
    }

    private val PINNED_SPEC_REGEX = Regex(
        """\b(?:always|never|preserve|invariant|must|architecture|schema|save\s*system|inventory|combat|physics|controls?|lore|canon|boss|quest|biome|shader|tick\s*rate|module|file\s+structure|contract|decision|rule)\b""",
        RegexOption.IGNORE_CASE
    )

    private fun buildRollingSummary(
        earlier: List<ChatTurn>,
        maxChars: Int,
        allowWorkspaceHints: Boolean = false
    ): String {
        val allLines = mutableListOf<String>()
        val pinnedDecisions = mutableListOf<String>()
        earlier.forEach { turn ->
            val cleaned = condenseVerboseBlocks(turn.content, maxChars = 180, allowWorkspaceHints = allowWorkspaceHints)
                .replace('\n', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isNotBlank()) {
                val prefix = if (turn.role == "user") "• User: " else "• Assistant: "
                val line = "$prefix$cleaned"
                allLines.add(line)
                if (PINNED_SPEC_REGEX.containsMatchIn(cleaned)) {
                    pinnedDecisions.add(line)
                }
            }
        }

        if (allLines.isEmpty()) return ""
        val anchor = allLines.take(2).joinToString("\n")
        val remaining = allLines.drop(2)
        val memoryPointer = if (allowWorkspaceHints) {
            "(Check <memory_index>, <repo_map>, or read_memory/search_memory for full saved specs.)"
        } else {
            "(Earlier turn decisions preserved above.)"
        }

        // Reserve space for anchor + pointer + pinned mid-thread specs + newest pre-window tail
        val totalBudget = maxChars.coerceAtLeast(360)
        val pinnedBudget = ((totalBudget - anchor.length - memoryPointer.length) * 0.42).toInt().coerceIn(140, 620)
        val pinnedSelected = mutableListOf<String>()
        var pinnedAcc = 0
        for (spec in pinnedDecisions.distinct()) {
            if (spec in allLines.take(2)) continue
            val clipped = spec.take(160)
            if (pinnedAcc + clipped.length + 1 > pinnedBudget) break
            pinnedSelected.add(clipped)
            pinnedAcc += clipped.length + 1
        }

        val tailBudget = (totalBudget - anchor.length - pinnedAcc - memoryPointer.length - 48).coerceAtLeast(180)
        val tailLines = mutableListOf<String>()
        var tailAcc = 0
        for (line in remaining.asReversed()) {
            if (line in pinnedSelected) continue
            if (tailAcc + line.length + 1 > tailBudget) break
            tailLines.add(0, line)
            tailAcc += line.length + 1
        }

        return buildString {
            if (anchor.isNotBlank()) append(anchor)
            if (pinnedSelected.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("Pinned specs & decisions:\n")
                append(pinnedSelected.joinToString("\n"))
            }
            if (tailLines.isNotEmpty()) {
                if (isNotEmpty()) append("\n...\n")
                append(tailLines.joinToString("\n"))
            }
            if (length + memoryPointer.length + 2 <= maxChars) {
                if (isNotEmpty()) append("\n")
                append(memoryPointer)
            }
        }.take(maxChars)
    }

    private fun condenseVerboseBlocks(
        text: String,
        maxChars: Int,
        allowWorkspaceHints: Boolean = false
    ): String {
        val stripped = text
            .replace(Regex("```aio-(?:action|widget)[\\s\\S]*?```"), "[Interactive card attached]")
            .replace(Regex("```(?:aio|aio-ark|html|htm|js|css|kt|py)?\\b([\\s\\S]{300,}?)```")) { match ->
                val payload = match.groupValues[1].trim()
                val hash = payload.hashCode().toUInt().toString(16)
                val lineCount = payload.lines().size
                if (allowWorkspaceHints) {
                    "[Code omitted ($lineCount lines, sig=$hash) — inspect via read_file or patch via apply_patch]"
                } else {
                    "[Earlier creation omitted ($lineCount lines, sig=$hash)]"
                }
            }
            .trim()
        return if (stripped.length <= maxChars) stripped else stripped.take(maxChars) + "…"
    }

    private fun estimateListTokens(turns: List<ChatTurn>): Int =
        turns.sumOf { estimateTokens(it.content) + 6 }

    fun estimateTokens(text: String): Int =
        ((text.length / 3.4).toInt() + 1).coerceAtLeast(1)
}
