package com.example.ui.screens

/** Pure rules for quick Lounge party games, kept independent from Compose state. */
object LoungeGamePolicy {
    enum class DuelResult { WIN, LOSS, DRAW }

    fun rockPaperScissors(playerMove: Int, rukaMove: Int): DuelResult {
        require(playerMove in 0..2) { "Player move must be rock(0), paper(1) or scissors(2)." }
        require(rukaMove in 0..2) { "Ruka move must be rock(0), paper(1) or scissors(2)." }
        return when ((playerMove - rukaMove + 3) % 3) {
            0 -> DuelResult.DRAW
            1 -> DuelResult.WIN
            else -> DuelResult.LOSS
        }
    }

    fun matchesAnswer(guess: String, answer: String, aliases: List<String> = emptyList()): Boolean {
        val normalizedGuess = normalize(guess)
        if (normalizedGuess.isBlank()) return false
        return (listOf(answer) + aliases).any { normalize(it) == normalizedGuess }
    }

    private fun normalize(value: String): String = value
        .lowercase()
        .filter(Char::isLetterOrDigit)
}
