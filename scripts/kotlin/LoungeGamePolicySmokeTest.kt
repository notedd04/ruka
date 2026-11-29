package com.example.ui.screens

fun main() {
    // Every winning RPS cycle and all three draws.
    check(LoungeGamePolicy.rockPaperScissors(1, 0) == LoungeGamePolicy.DuelResult.WIN) // paper beats rock
    check(LoungeGamePolicy.rockPaperScissors(2, 1) == LoungeGamePolicy.DuelResult.WIN) // scissors beats paper
    check(LoungeGamePolicy.rockPaperScissors(0, 2) == LoungeGamePolicy.DuelResult.WIN) // rock beats scissors
    check(LoungeGamePolicy.rockPaperScissors(0, 1) == LoungeGamePolicy.DuelResult.LOSS)
    check(LoungeGamePolicy.rockPaperScissors(1, 1) == LoungeGamePolicy.DuelResult.DRAW)
    check(LoungeGamePolicy.rockPaperScissors(2, 0) == LoungeGamePolicy.DuelResult.LOSS)

    check(LoungeGamePolicy.matchesAnswer("Spider-Man", "spider man", listOf("spiderman")))
    check(LoungeGamePolicy.matchesAnswer("  FINDING   NEMO! ", "finding nemo"))
    check(!LoungeGamePolicy.matchesAnswer("finding Dory", "finding nemo"))
    check(!LoungeGamePolicy.matchesAnswer("   ", "finding nemo"))

    println("Lounge game policy assertions passed")
}
