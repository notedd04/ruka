package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * A curated, verified external web library that can be pulled into an AIO creation via
 * `@lib <name>` (e.g. `@lib gsap,flubber,rough`). Never includes paid-gated or unverified URLs.
 */
data class AioExternalLib(
    val id: String,
    val displayName: String,
    val category: String,
    val urls: List<String>,
    val isModule: Boolean,
    val usageHint: String,
    val globalHint: String = "",
    val aliases: Set<String> = emptySet(),
    val registerHint: String = ""
)

/**
 * Curated `@lib` CDN registry for vector animation, morphing, kinetic typography,
 * hand-drawn canvas illustration, interactive state machines, and high-FPS 2D WebGL rendering.
 * Pair with AIO's 100% offline `aio.vector`, `aio.spatial`, and `aio.stage3d` modules so
 * creations stay resilient offline and unlock industry-standard libraries when online.
 */
object AioLibraryCatalog {

    val LIBRARIES: List<AioExternalLib> = listOf(
        AioExternalLib(
            id = "gsap",
            displayName = "GSAP 3.13 + Free Plugins",
            category = "vector_motion",
            urls = listOf(
                "https://cdn.jsdelivr.net/npm/gsap@3.13.0/dist/gsap.min.js",
                "https://cdn.jsdelivr.net/npm/gsap@3.13.0/dist/ScrollTrigger.min.js",
                "https://cdn.jsdelivr.net/npm/gsap@3.13.0/dist/MorphSVGPlugin.min.js",
                "https://cdn.jsdelivr.net/npm/gsap@3.13.0/dist/DrawSVGPlugin.min.js",
                "https://cdn.jsdelivr.net/npm/gsap@3.13.0/dist/SplitText.min.js"
            ),
            isModule = false,
            globalHint = "window.gsap",
            usageHint = "Timelines, MorphSVG, DrawSVG stroke reveals, SplitText kinetic typography, ScrollTrigger.",
            aliases = setOf("gsap3", "greensock", "morphsvg", "drawsvg", "splittext"),
            registerHint = "if (window.gsap) { var _gp = [window.ScrollTrigger, window.MorphSVGPlugin, window.DrawSVGPlugin, window.SplitText].filter(Boolean); if (_gp.length) gsap.registerPlugin.apply(gsap, _gp); }"
        ),
        AioExternalLib(
            id = "anime",
            displayName = "Anime.js v4",
            category = "vector_motion",
            urls = listOf("https://cdn.jsdelivr.net/npm/animejs@4/dist/bundles/anime.umd.min.js"),
            isModule = false,
            globalHint = "window.anime",
            usageHint = "Lightweight stagger, keyframe, CSS/SVG/DOM/Canvas/Three timelines (`const { animate } = anime`).",
            aliases = setOf("animejs", "anime.js")
        ),
        AioExternalLib(
            id = "flubber",
            displayName = "Flubber 0.4",
            category = "vector_motion",
            urls = listOf("https://cdn.jsdelivr.net/npm/flubber@0.4.2/build/flubber.min.js"),
            isModule = false,
            globalHint = "window.flubber",
            usageHint = "Best-fit smooth SVG path morphing between arbitrary shapes with different point counts.",
            aliases = setOf("flubberjs")
        ),
        AioExternalLib(
            id = "rive",
            displayName = "Rive Web Runtime",
            category = "vector_motion",
            urls = listOf("https://esm.sh/@rive-app/canvas"),
            isModule = true,
            usageHint = "State-machine-driven interactive .riv vector animations (`import { Rive } from 'https://esm.sh/@rive-app/canvas'`).",
            aliases = setOf("riveapp")
        ),
        AioExternalLib(
            id = "dotlottie",
            displayName = "DotLottie Web",
            category = "vector_motion",
            urls = listOf("https://esm.sh/@lottiefiles/dotlottie-web"),
            isModule = true,
            usageHint = "Compact .lottie and Lottie JSON vector animations (`import { DotLottie } from 'https://esm.sh/@lottiefiles/dotlottie-web'`).",
            aliases = setOf("lottie", "lottiefiles")
        ),
        AioExternalLib(
            id = "rough",
            displayName = "Rough.js",
            category = "vector_art",
            urls = listOf("https://esm.sh/roughjs"),
            isModule = true,
            usageHint = "Hand-drawn sketchy/hachure vector shapes on Canvas2D or SVG (`import rough from 'https://esm.sh/roughjs'`).",
            aliases = setOf("roughjs")
        ),
        AioExternalLib(
            id = "paper",
            displayName = "Paper.js",
            category = "vector_art",
            urls = listOf("https://esm.sh/paper"),
            isModule = true,
            usageHint = "Boolean path ops, bezier vector geometry, and organic curves (`import paper from 'https://esm.sh/paper'`).",
            aliases = setOf("paperjs")
        ),
        AioExternalLib(
            id = "two",
            displayName = "Two.js",
            category = "vector_art",
            urls = listOf("https://esm.sh/two.js"),
            isModule = true,
            usageHint = "Renderer-agnostic 2D vector scene graph across SVG, Canvas2D, and WebGL (`import Two from 'https://esm.sh/two.js'`).",
            aliases = setOf("twojs")
        ),
        AioExternalLib(
            id = "pixi",
            displayName = "PixiJS v8",
            category = "game_2d",
            urls = listOf("https://esm.sh/pixi.js"),
            isModule = true,
            usageHint = "Hardware-accelerated WebGL/WebGPU 2D sprite & particle engine (`import { Application, Sprite } from 'https://esm.sh/pixi.js'`).",
            aliases = setOf("pixijs", "pixi8")
        ),
        AioExternalLib(
            id = "muse-vector",
            displayName = "Muse Vector Engine",
            category = "vector_motion",
            urls = emptyList(),
            isModule = false,
            globalHint = "window.aio.vector",
            usageHint = "Deterministic polyline vector morphing, 4x6 stroke alphabet, parametric shapes & spring physics (built-in offline `aio.vector`).",
            aliases = setOf("musevector", "vector-morph")
        ),
        AioExternalLib(
            id = "muse-motion",
            displayName = "Muse Motion 3.0 (Living Ink)",
            category = "vector_motion",
            urls = listOf("https://aio.ark.local/vendor/muse-motion.global.js"),
            isModule = false,
            globalHint = "window.Muse",
            usageHint = "Zero-dependency living-ink vector & 3D-solid motion engine (offline `window.Muse` or ESM `'muse-motion'`): shapes, SVG path, text (lowercase/slant/stretch/tall), 3D solids (torus/knot/sphere/ribbon/wave/vase with cel/wire/dots + turn/spin3d/depth), cross-scene id morphing + seamless loop, keys + along/orient + exit, brushes (solid/ink/sketch/dots), fills (flat/halftone/hatch/cross/scribble/echo), misprint, fx (boil/squish/bend/wave/twist/glitch/explode/spin/trim/pulse), transitions, touch ('push'|'pinch'|'swirl'), direct, seedBlock, defineSeed, seedOptions, loadImage + warpGL, validate, compile, drawCanvas, toSVG, createPlayer (seek/svg/record).",
            aliases = setOf("musemotion", "muse-motion-3", "motion-stage", "living-ink")
        )
    )

    private val BY_KEY: Map<String, AioExternalLib> = buildMap {
        LIBRARIES.forEach { lib ->
            put(lib.id.lowercase(), lib)
            lib.aliases.forEach { put(it.lowercase(), lib) }
        }
    }

    /** Resolves a `@lib` token (case-insensitive, alias-aware) to a verified catalog entry. */
    fun resolve(token: String): AioExternalLib? = BY_KEY[token.trim().lowercase()]

    /** Returns unknown `@lib` tokens so the compiler can report notes without crashing. */
    fun unknown(declared: Collection<String>): List<String> =
        declared.map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it != "three" && it != "3d" && it !in BY_KEY }
            .distinct()

    /** Resolves all valid `@lib` entries in declaration order, deduplicated. */
    fun resolveAll(declared: Collection<String>): List<AioExternalLib> {
        val seen = linkedSetOf<String>()
        val out = mutableListOf<AioExternalLib>()
        declared.forEach { raw ->
            val lib = resolve(raw) ?: return@forEach
            if (seen.add(lib.id)) out += lib
        }
        return out
    }

    /**
     * Emits `<script>` tags for classic CDN libraries and an ES import map fragment for module libs
     * so creations can load curated vector/game packages cleanly without hand-typed broken URLs.
     * Note: Skips external URLs when [offlineStrict] is true (e.g. Poki export hygiene).
     */
    fun buildHeadTags(
        declared: Collection<String>,
        existingMarkup: String,
        offlineStrict: Boolean = false
    ): String {
        if (offlineStrict) return ""
        val libs = resolveAll(declared)
        if (libs.isEmpty()) return ""
        return buildString {
            val classic = libs.filter { !it.isModule }
            classic.forEach { lib ->
                lib.urls.forEach { url ->
                    if (!existingMarkup.contains(url, ignoreCase = true)) {
                        append("<script src=\"").append(url).append("\" crossorigin=\"anonymous\"></script>\n")
                    }
                }
                if (lib.registerHint.isNotEmpty()) {
                    append("<script>try{").append(lib.registerHint).append("}catch(_e){}</script>\n")
                }
            }
            val moduleLibs = libs.filter { it.isModule }
            if (moduleLibs.isNotEmpty()) {
                val entries = moduleLibs.mapNotNull { lib ->
                    val url = lib.urls.firstOrNull() ?: return@mapNotNull null
                    val pkgName = when (lib.id) {
                        "rive" -> "@rive-app/canvas"
                        "dotlottie" -> "@lottiefiles/dotlottie-web"
                        "rough" -> "roughjs"
                        "paper" -> "paper"
                        "two" -> "two.js"
                        "pixi" -> "pixi.js"
                        else -> lib.id
                    }
                    pkgName to url
                }.toMap()
                if (entries.isNotEmpty() && !existingMarkup.contains("type=\"importmap\"", ignoreCase = true)) {
                    val importsJson = entries.entries.joinToString(",") { (k, v) -> "\"$k\":\"$v\"" }
                    append("<script type=\"importmap\">{\"imports\":{").append(importsJson).append("}}</script>\n")
                }
            }
        }
    }

    /** Detects whether any declared `@lib` requires network access (for Poki readiness checks). */
    fun hasExternalLibs(declared: Collection<String>): Boolean = resolveAll(declared).isNotEmpty()

    /** Concise JSON catalog suitable for tooling or publish manifests. */
    fun toManifestJson(): String = JSONArray().apply {
        LIBRARIES.forEach { lib ->
            put(
                JSONObject()
                    .put("id", lib.id)
                    .put("name", lib.displayName)
                    .put("category", lib.category)
                    .put("module", lib.isModule)
                    .put("urls", JSONArray(lib.urls))
                    .put("usage", lib.usageHint)
            )
        }
    }.toString(2)

    /** Compact prompt summary teaching AIO which verified `@lib` options exist. */
    val PROMPT_SUMMARY: String = "CURATED @lib CDN LIBRARIES (optional when online; always keep offline aio.vector/aio.spatial/aio.stage3d fallback; omit for strict Poki builds): " +
        LIBRARIES.joinToString("; ") { "${it.id} (${it.usageHint.substringBefore('.')})" } +
        ". Example: `@lib gsap,flubber` or `@lib rough,paper` or `@lib pixi`."
}
