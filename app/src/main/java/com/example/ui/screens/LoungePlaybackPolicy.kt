package com.example.ui.screens

/** Deterministic queue transition policy; randomness is injected by the caller for testing. */
object LoungePlaybackPolicy {
    fun nextIndex(
        currentIndex: Int,
        playlistSize: Int,
        shuffle: Boolean,
        repeatQueue: Boolean,
        shuffledCandidate: Int? = null
    ): Int {
        if (playlistSize <= 0 || currentIndex !in 0 until playlistSize) return -1
        if (shuffle && playlistSize > 1) {
            return shuffledCandidate?.takeIf { it in 0 until playlistSize && it != currentIndex } ?: -1
        }
        if (currentIndex + 1 < playlistSize) return currentIndex + 1
        return if (repeatQueue) 0 else -1
    }
}
