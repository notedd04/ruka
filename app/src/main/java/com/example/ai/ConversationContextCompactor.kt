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
        ultraCompact: Boolean = false
    ): CompactedHistory {
        if (messages.isEmpty()) {
            return CompactedHistory(
                turns = emptyList(),
                summarizedTurnCount = 0,
                estimatedInputTokens = estimateTokens(systemPrompt)
            )
        }

        // Conservative effective input budget so output tokens always have breathing room
        val isSmallContext = model.id.contains("deepseek") || model.id.contains("r1") || model.providerId == ProviderId.POLLINATIONS
        val maxWindowTokens = when {
            ultraCompact || isSmallContext -> 4_000
            model.providerId == ProviderId.OPENROUTER && model.isFree ->
                (model.contextLength * 0.45).toInt().coerceIn(3_200, 10_000)
            else ->
                (model.contextLength * 0.65).toInt().coerceIn(6_000, 48_000)
        }

        val systemTokens = estimateTokens(systemPrompt)
        val remainingTokenBudget = (maxWindowTokens - systemTokens - 600).coerceAtLeast(1_600)
        val keepWindow = if (ultraCompact) 4 else maxRecentTurns

        // Clean oversized tool/code fences inside older turns while keeping the very latest 2 turns untouched
        val sanitizedMessages = messages.mapIndexed { idx, turn ->
            val isVeryRecent = idx >= messages.lastIndex - 1
            if (isVeryRecent) turn
            else turn.copy(content = condenseVerboseBlocks(turn.content, maxChars = if (ultraCompact) 650 else 1_400))
        }

        // Always keep at least the latest user turn verbatim
        val recentSliceStart = (sanitizedMessages.size - keepWindow).coerceAtLeast(0)
        val olderTurns = sanitizedMessages.subList(0, recentSliceStart)
        val recentTurns = sanitizedMessages.subList(recentSliceStart, sanitizedMessages.size).toMutableList()

        // Trim recentTurns from the front if recent turns alone exceed budget (never drop the last turn)
        var droppedFromRecent = 0
        while (recentTurns.size > 2 && estimateListTokens(recentTurns) > remainingTokenBudget) {
            val evicted = recentTurns.removeAt(0)
            droppedFromRecent++
            // Fold evicted turn into olderTurns logically by rebuilding below
            if (olderTurns is MutableList) {
                olderTurns.add(evicted)
            }
        }

        val allEarlier = if (droppedFromRecent > 0) {
            sanitizedMessages.subList(0, recentSliceStart + droppedFromRecent)
        } else {
            olderTurns
        }

        val finalTurns = mutableListOf<ChatTurn>()
        if (allEarlier.isNotEmpty()) {
            val summaryBudgetChars = if (ultraCompact) 900 else 1_800
            val summaryText = buildRollingSummary(allEarlier, summaryBudgetChars)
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
            recentTurns.removeAt(0)
        }

        // Safety clamp on single giant final prompt if ultraCompact
        if (recentTurns.isNotEmpty()) {
            val last = recentTurns.last()
            val maxSingleChars = remainingTokenBudget * 3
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

    fun recommendedMaxOutputTokens(model: CatalogModel, estimatedInputTokens: Int): Int {
        val rawCeiling = (model.contextLength - estimatedInputTokens - 256).coerceAtLeast(1_024)
        val tierCap = when {
            ModelCapability.REASONING in model.capabilities -> 32_768
            model.providerId == ProviderId.OPENROUTER && model.isFree -> 16_384
            else -> 16_384
        }
        return minOf(rawCeiling, tierCap).coerceAtLeast(1_024)
    }

    private fun buildRollingSummary(earlier: List<ChatTurn>, maxChars: Int): String {
        val userTopics = mutableListOf<String>()
        val keyOutcomes = mutableListOf<String>()
        earlier.forEach { turn ->
            val cleaned = condenseVerboseBlocks(turn.content, maxChars = 140)
                .replace('\n', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.isNotBlank()) {
                if (turn.role == "user") {
                    userTopics.add("• User: $cleaned")
                } else {
                    keyOutcomes.add("• Assistant: $cleaned")
                }
            }
        }

        // Balance oldest anchor + most recent compacted points
        val combined = buildString {
            val interleaved = mutableListOf<String>()
            val totalPairs = maxOf(userTopics.size, keyOutcomes.size)
            for (i in 0 until totalPairs) {
                if (i < userTopics.size) interleaved.add(userTopics[i])
                if (i < keyOutcomes.size) interleaved.add(keyOutcomes[i])
            }
            // Keep first 2 items for thread anchor + newest items fitting budget
            val tailBudget = (maxChars - 280).coerceAtLeast(300)
            val anchor = interleaved.take(2).joinToString("\n")
            val tailLines = mutableListOf<String>()
            var acc = 0
            for (line in interleaved.drop(2).asReversed()) {
                if (acc + line.length + 1 > tailBudget) break
                tailLines.add(0, line)
                acc += line.length + 1
            }
            if (anchor.isNotBlank()) append(anchor)
            if (tailLines.isNotEmpty()) {
                if (isNotEmpty()) append("\n...\n")
                append(tailLines.joinToString("\n"))
            }
        }
        return combined.take(maxChars)
    }

    private fun condenseVerboseBlocks(text: String, maxChars: Int): String {
        val stripped = text
            .replace(Regex("```aio-(?:action|widget)[\\s\\S]*?```"), "[Interactive card attached]")
            .replace(Regex("```[\\s\\S]{300,}?```"), "[Code block omitted]")
            .trim()
        return if (stripped.length <= maxChars) stripped else stripped.take(maxChars) + "…"
    }

    private fun estimateListTokens(turns: List<ChatTurn>): Int =
        turns.sumOf { estimateTokens(it.content) + 6 }

    fun estimateTokens(text: String): Int =
        ((text.length / 3.4).toInt() + 1).coerceAtLeast(1)
}
