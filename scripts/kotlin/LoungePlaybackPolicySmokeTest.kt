package com.example.ui.screens

fun main() {
    check(LoungePlaybackPolicy.nextIndex(0, 3, shuffle = false, repeatQueue = false) == 1)
    check(LoungePlaybackPolicy.nextIndex(2, 3, shuffle = false, repeatQueue = false) == -1)
    check(LoungePlaybackPolicy.nextIndex(2, 3, shuffle = false, repeatQueue = true) == 0)
    check(LoungePlaybackPolicy.nextIndex(1, 3, shuffle = true, repeatQueue = false, shuffledCandidate = 2) == 2)
    check(LoungePlaybackPolicy.nextIndex(1, 3, shuffle = true, repeatQueue = false, shuffledCandidate = 1) == -1)
    check(LoungePlaybackPolicy.nextIndex(0, 0, shuffle = false, repeatQueue = true) == -1)
    println("Lounge playback policy assertions passed")
}
