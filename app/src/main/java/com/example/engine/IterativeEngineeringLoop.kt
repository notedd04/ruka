package com.example.engine

/**
 * Explicit iterative engineering loop enforcing verification before shipping:
 * SPECIFY -> CREATE_PATCH -> COMPILE_CHECK -> RUN_TELEMETRY -> INSPECT -> REPAIR -> VERIFY -> SHIP.
 */
enum class EngineeringStage(val label: String) {
    SPECIFY("Specify"),
    CREATE_PATCH("Create / Patch"),
    COMPILE_CHECK("Compile / Check"),
    RUN_TELEMETRY("Run / Telemetry"),
    INSPECT("Inspect"),
    REPAIR("Repair"),
    VERIFY("Verify"),
    SHIP("Ship")
}

data class EngineeringLoopCheck(
    val name: String,
    val passed: Boolean,
    val exitCode: Int,
    val detail: String = ""
)

data class EngineeringLoopState(
    val runId: String,
    val projectId: String,
    val stage: EngineeringStage = EngineeringStage.SPECIFY,
    val iteration: Int = 1,
    val maxIterations: Int = 4,
    val checks: List<EngineeringLoopCheck> = emptyList(),
    val shipAllowed: Boolean = false,
    val blockingReason: String = ""
)

object IterativeEngineeringLoop {

    /**
     * Truthfulness gate: a creation can ONLY transition to SHIP when every required check
     * passed with exitCode == 0 and zero NOT_FOUND/syntax errors remain.
     */
    fun evaluateNextStage(current: EngineeringLoopState): EngineeringLoopState {
        val failing = current.checks.filter { !it.passed || it.exitCode != 0 }
        return when (current.stage) {
            EngineeringStage.SPECIFY -> current.copy(stage = EngineeringStage.CREATE_PATCH)
            EngineeringStage.CREATE_PATCH -> current.copy(stage = EngineeringStage.COMPILE_CHECK)
            EngineeringStage.COMPILE_CHECK -> {
                if (failing.isNotEmpty()) {
                    current.copy(
                        stage = if (current.iteration < current.maxIterations) EngineeringStage.REPAIR else EngineeringStage.INSPECT,
                        shipAllowed = false,
                        blockingReason = failing.joinToString("; ") { "${it.name}: ${it.detail.ifBlank { "exit=${it.exitCode}" }}" }
                    )
                } else {
                    current.copy(stage = EngineeringStage.RUN_TELEMETRY, blockingReason = "")
                }
            }
            EngineeringStage.RUN_TELEMETRY -> current.copy(stage = EngineeringStage.INSPECT)
            EngineeringStage.INSPECT -> {
                if (failing.isNotEmpty() && current.iteration < current.maxIterations) {
                    current.copy(
                        stage = EngineeringStage.REPAIR,
                        shipAllowed = false,
                        blockingReason = failing.first().detail.ifBlank { failing.first().name }
                    )
                } else if (failing.isEmpty()) {
                    current.copy(stage = EngineeringStage.VERIFY, blockingReason = "")
                } else {
                    current.copy(
                        stage = EngineeringStage.VERIFY,
                        shipAllowed = false,
                        blockingReason = "Max repair iterations reached with failing checks."
                    )
                }
            }
            EngineeringStage.REPAIR -> current.copy(
                stage = EngineeringStage.COMPILE_CHECK,
                iteration = current.iteration + 1,
                blockingReason = ""
            )
            EngineeringStage.VERIFY -> {
                val allPassed = current.checks.isNotEmpty() && failing.isEmpty()
                if (allPassed) {
                    current.copy(stage = EngineeringStage.SHIP, shipAllowed = true, blockingReason = "")
                } else {
                    current.copy(
                        shipAllowed = false,
                        blockingReason = if (current.checks.isEmpty()) "No verification checks recorded"
                        else failing.first().detail.ifBlank { "${failing.first().name} failed" }
                    )
                }
            }
            EngineeringStage.SHIP -> current
        }
    }
}
