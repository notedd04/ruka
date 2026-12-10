package com.example.engine

data class ProjectVersionRecord(
    val versionNumber: Int,
    val title: String,
    val timestamp: Long,
    val changeSummary: String
)

data class ContinuityCheck(
    val valid: Boolean,
    val reason: String? = null
)

/**
 * Manages project source versioning, atomic checkpoints, and rollback capabilities
 * for iterative modifications ("add weapons", "fix layout").
 */
object AioProjectVersionManager {

    fun createVersionRecord(
        version: Int,
        title: String,
        source: String,
        note: String
    ): ProjectVersionRecord = ProjectVersionRecord(
        versionNumber = version,
        title = title,
        timestamp = System.currentTimeMillis(),
        changeSummary = "Version $version (${source.length} chars) — $note"
    )

    fun assessContinuity(previousSource: String, newSource: String): ContinuityCheck {
        if (newSource.isBlank() || newSource.length < 50) {
            return ContinuityCheck(false, "New source is too short (${newSource.length} chars) — possible truncation.")
        }
        if (previousSource.isBlank()) {
            return ContinuityCheck(true, null)
        }
        val prevHasCore = previousSource.contains("<html", true) ||
            previousSource.contains("<logic", true) ||
            previousSource.contains("function ", true)
        val newHasCore = newSource.contains("<html", true) ||
            newSource.contains("<logic", true) ||
            newSource.contains("function ", true)
        if (prevHasCore != newHasCore) {
            return ContinuityCheck(false, "Core runtime block changed unexpectedly between revisions.")
        }
        // Catch sudden >72% shrink when previous file was substantial (>1.2 KB)
        if (previousSource.length >= 1_200 && newSource.length < (previousSource.length * 0.28f).toInt()) {
            return ContinuityCheck(
                false,
                "Source shrank from ${previousSource.length} to ${newSource.length} chars — safeguarding previous checkpoint."
            )
        }
        return ContinuityCheck(true, null)
    }

    fun validateContinuity(previousSource: String, newSource: String): Boolean =
        assessContinuity(previousSource, newSource).valid
}
