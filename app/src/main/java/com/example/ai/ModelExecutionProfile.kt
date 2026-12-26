package com.example.ai

/**
 * Adaptive execution tier derived from the selected model's effective context capacity,
 * reasoning capability, and stability traits.
 *
 * Ensures both frontier models and compact/fast models produce reliable, usable first-pass
 * creations and clean incremental edits without context collapse or malformed diffs.
 */
enum class ModelExecutionTier(val label: String) {
    FRONTIER_REASONING("Frontier Reasoning"),
    STANDARD_BALANCED("Standard Balanced"),
    COMPACT_GUIDED("Compact Guided")
}

data class ModelExecutionProfile(
    val tier: ModelExecutionTier,
    val repoMapTokenBudget: Int,
    val constitutionMaxChars: Int,
    val maxSecondaryModules: Int,
    val focusFileSmallLineThreshold: Int,
    val secondaryFileSmallLineThreshold: Int,
    val focusSliceMaxLines: Int,
    val secondarySliceMaxLines: Int,
    val maxCriticRepairPasses: Int,
    val allowWhitespacePatchFallback: Boolean = true
) {
    fun buildCraftContract(
        preferSingleRunnableOutput: Boolean,
        hasCachedActiveTarget: Boolean,
        isBrowserGameOrMotion: Boolean = true
    ): String = buildString {
        append("[EXECUTION PROFILE: ").append(tier.label.uppercase()).append("]\n")
        when (tier) {
            ModelExecutionTier.FRONTIER_REASONING -> {
                append("- ENGINEERING BAR: Deliver cohesive, production-grade execution on the first pass — zero placeholders, zero `TODO` stubs, zero half-wired HUD controls.\n")
                if (isBrowserGameOrMotion) {
                    append("- WEBGL / CANVAS / THREE.JS CONTRACT: Cap DPR (`Math.min(window.devicePixelRatio || 1, 2)`), bind `ResizeObserver` to maintain crisp aspect ratio, use fixed/clamped timestep simulation (`Math.min(dt, 0.05)`), dispose unused Three.js geometries/materials/textures on reset, provide deliberate lighting & readable silhouette contrast on frame 1 before any start overlay, and bind 48px-safe mobile touch/pointer controls.\n")
                }
                if (hasCachedActiveTarget) {
                    append("- SURGICAL DISCIPLINE: Inspect `<repo_map>` + `<active_files>` hashes before editing; keep working mechanics, IDs, shaders, and UI grammar intact unless changing them directly serves the goal.")
                } else if (!preferSingleRunnableOutput) {
                    append("- MODULAR ARCHITECTURE: Separate `src/index.html`, styles, and clean ES modules (`src/game/...`, `src/engine/...`, `src/render/...`) with verified relative imports and zero unbundled CDN runtime failures.")
                }
            }

            ModelExecutionTier.STANDARD_BALANCED -> {
                append("- RELIABLE ARCHITECTURE: Keep game state, input handling, and rendering cleanly structured; verify every DOM selector, ES import path, and button click handler actually matches.\n")
                if (isBrowserGameOrMotion) {
                    append("- WEBGL / CANVAS / THREE.JS CONTRACT: Ensure the `<canvas>` fills the viewport (`width: 100%; height: 100vh; height: var(--aio-vh, 100vh);`) via `ResizeObserver`, clamp `dt <= 0.05`, avoid grey-box unlit meshes, and paint a rich animated first frame right away.")
                }
                if (hasCachedActiveTarget) {
                    append("\n- CLEAN PATCHES: Use `apply_patch` / `patch_symbol` with exact line context; never omit functions or replace code with `// ... existing code ...`.")
                }
            }

            ModelExecutionTier.COMPACT_GUIDED -> {
                append("- SCOPED PRECISION (CRITICAL): Work step-by-step on one clean module or concern at a time. NEVER abbreviate code with `// ...`, `/* rest unchanged */`, or truncated tags.\n")
                append("- SELF-CONTAINED & COMPLETE: Keep functions concise and complete, verify every `{`/`}` and `<tag>` is balanced, and preserve all existing IDs, state variables, and UI hooks.\n")
                if (isBrowserGameOrMotion) {
                    append("- BROWSER GAME ESSENTIALS: Keep `<canvas>` full-viewport (`var(--aio-vh, 100vh)`), draw a lit interactive frame immediately on boot, wire pointer/touch + keyboard input safely, and avoid heavy multi-file splits unless already scaffolded.")
                }
                if (hasCachedActiveTarget) {
                    append("\n- EDIT RULE: Match exact lines from `<active_files>` or `read_file` before calling `apply_patch` or `patch_region`; do not rewrite working files whole.")
                }
            }
        }
    }.trim()

    companion object {
        fun resolve(model: CatalogModel): ModelExecutionProfile {
            val lowerId = model.id.lowercase()
            val lowerName = model.displayName.lowercase()
            val combined = "$lowerId $lowerName"

            val looksCompact = ProgressiveContextReader.isLowContextModel(model) ||
                model.contextLength <= 48_000 ||
                Regex("""\b(?:mini|nano|lite|8b|7b|4b|3b|haiku)\b""").containsMatchIn(combined)

            val looksFrontier = !looksCompact && (
                model.contextLength >= 100_000 && (
                    ModelCapability.REASONING in model.capabilities ||
                        Regex("""\b(?:opus|sonnet|gpt-5|gpt-4\.1|gpt-4o|o3|o4|gemini-2\.5-pro|gemini-3|deepseek-reasoner|r1|grok-3|grok-4)\b""")
                            .containsMatchIn(combined)
                    )
                )

            return when {
                looksFrontier -> ModelExecutionProfile(
                    tier = ModelExecutionTier.FRONTIER_REASONING,
                    repoMapTokenBudget = 1_650,
                    constitutionMaxChars = 2_800,
                    maxSecondaryModules = 3,
                    focusFileSmallLineThreshold = 160,
                    secondaryFileSmallLineThreshold = 70,
                    focusSliceMaxLines = 105,
                    secondarySliceMaxLines = 52,
                    maxCriticRepairPasses = 2,
                    allowWhitespacePatchFallback = true
                )
                looksCompact -> ModelExecutionProfile(
                    tier = ModelExecutionTier.COMPACT_GUIDED,
                    repoMapTokenBudget = 820,
                    constitutionMaxChars = 1_200,
                    maxSecondaryModules = 1,
                    focusFileSmallLineThreshold = 85,
                    secondaryFileSmallLineThreshold = 32,
                    focusSliceMaxLines = 52,
                    secondarySliceMaxLines = 28,
                    maxCriticRepairPasses = 1,
                    allowWhitespacePatchFallback = true
                )
                else -> ModelExecutionProfile(
                    tier = ModelExecutionTier.STANDARD_BALANCED,
                    repoMapTokenBudget = 1_280,
                    constitutionMaxChars = 2_000,
                    maxSecondaryModules = 2,
                    focusFileSmallLineThreshold = 120,
                    secondaryFileSmallLineThreshold = 45,
                    focusSliceMaxLines = 75,
                    secondarySliceMaxLines = 38,
                    maxCriticRepairPasses = 2,
                    allowWhitespacePatchFallback = true
                )
            }
        }
    }
}
