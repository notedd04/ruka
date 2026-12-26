package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

/** A Kotlin or Java block from an AIO Script file. Kept for Android export; never run on-device. */
data class AioNativeSource(val lang: String, val fileName: String, val code: String)

/** The result of compiling one AIO Script (.aio) file to a runnable page. */
data class AioCompiled(
    val kind: String?,
    val title: String?,
    val subtitle: String?,
    val html: String,
    val natives: List<AioNativeSource>,
    val diagnostics: List<String>,
    /** Problems that stop the creation working (ERROR) or merely weaken it (NOTE), errors first. */
    val lint: List<AioLintFinding> = emptyList(),
    /** Optional preferred screen orientation declared via `@orientation landscape|portrait|auto`. */
    val orientation: String? = null,
    /** Optional multiplayer mode declared via `@multiplayer local|room|p2p|colyseus|off`. */
    val multiplayer: String? = null,
    /** Optional distribution target declared via `@target web|itch|crazygames|poki|android|apk`. */
    val target: String? = null,
    /** Optional aspect ratio hint declared via `@aspect 16:9|9:16|auto`. */
    val aspect: String? = null,
    /** Optional target FPS declared via `@fps 30|60|120`. */
    val fps: Int? = null,
    /** Optional export preset declared via `@export html|zip|apk|kotlin`. */
    val exportFormat: String? = null,
    /** Optional curated external libraries declared via `@lib gsap,flubber,rough,...`. */
    val libs: List<String> = emptyList()
)

/**
 * AIO Script: one file, three languages people already know.
 *
 *     @kind website
 *     @title Launch Page
 *     @subtitle Pricing and sign-up
 *     <ui>      ...HTML...                      </ui>
 *     <style>   ...CSS...                       </style>
 *     <logic>   ...JavaScript...                </logic>      (lang="ts" for TypeScript)
 *     <data name="PRICES"> {"free": 0}          </data>       (becomes: const PRICES = {...})
 *     <native lang="kotlin" file="Pricing.kt"> ... </native>  (kept for Android export)
 *
 * The AIO design tokens (colours, light/dark, safe areas, 44px controls) are loaded first so
 * `var(--cobalt)`, `var(--surface)` and friends just work. `@base off` turns them off.
 * `@palette #FF5A36 [#FFC857] dark|light warm|cool|neutral` generates a full accessible palette from one
 * accent; `@theme obsidian|paper|neon|sunset|forest|mono` and `@font serif|mono|rounded` are quick presets.
 * `@use store,ui,sfx` (or just calling `aio.store(...)`) loads the offline AIO Kit.
 */
object AioFormat {

    private const val DIRECTIVE_NAMES = "kind|title|subtitle|base|use|lib|theme|palette|font|orientation|multiplayer|target|aspect|fps|export"
    private val START = Regex("(?:^|\\n)[ \\t]*@(?:$DIRECTIVE_NAMES)(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
    private val EARLY_DIRECTIVE = Regex("@(?:$DIRECTIVE_NAMES)(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
    private val INLINE_KIND_WITH_TAGS = Regex("@kind[ \\t]+[^\\n@<>]+(?=.*<(?:ui|style|logic|data|native)\\b)", RegexOption.IGNORE_CASE)
    private val DIRECTIVE_TOKEN = Regex("@($DIRECTIVE_NAMES)(?![A-Za-z0-9_-])[ \\t]*", RegexOption.IGNORE_CASE)
    private val OPEN = Regex("<(ui|style|logic|data|native)\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val AIO_ONLY_OPEN = Regex("<(?:ui|logic|native)\\b|<data\\s+name\\s*=", RegexOption.IGNORE_CASE)
    private val HTML_COMMENT = Regex("<!--[\\s\\S]*?-->")
    private val SCRIPT_OR_STYLE_BLOCK = Regex("<(script|style)\\b[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val FULL_HTML_DOC = Regex("^\\s*<!doctype\\s+html\\b|<(?:html|head|body)\\b", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("""(\w+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val IDENT = Regex("[A-Za-z_][A-Za-z0-9_]*")

    private val DARK_DEFAULT_CATEGORIES = setOf(
        CreationCategory.GAME,
        CreationCategory.OPEN_WORLD,
        CreationCategory.MOTION_GRAPHIC,
        CreationCategory.MUSIC_PLAYER,
        CreationCategory.AI_PLAYGROUND,
        CreationCategory.SIMULATION,
        CreationCategory.VISUAL_NOVEL
    )

    fun isAioSource(text: String): Boolean {
        val t = text.trimStart()
        // Strip HTML comments before directive matching so full HTML5 docs with
        // `<!-- @kind motion -->` + `<style>` are never miscompiled (which strips <body>/<canvas>/<script>).
        val withoutComments = HTML_COMMENT.replace(t, "")
        val markupOnly = SCRIPT_OR_STYLE_BLOCK.replace(withoutComments, "")
        val hasAioOnlyTag = AIO_ONLY_OPEN.containsMatchIn(markupOnly)
        val isHtmlDoc = FULL_HTML_DOC.containsMatchIn(markupOnly)
        if (isHtmlDoc && !hasAioOnlyTag) return false

        if (START.containsMatchIn(withoutComments)) return true
        val head = withoutComments.take(1000)
        if (EARLY_DIRECTIVE.containsMatchIn(head) && (hasAioOnlyTag || OPEN.containsMatchIn(withoutComments))) return true
        if (INLINE_KIND_WITH_TAGS.containsMatchIn(head)) return true
        return withoutComments.trimStart().startsWith("<ui", ignoreCase = true) &&
            withoutComments.contains("</ui>", ignoreCase = true)
    }

    fun compile(source: String): AioCompiled {
        val text = source.replace("\r\n", "\n")
        val diagnostics = mutableListOf<String>()
        val meta = mutableMapOf<String, String>()

        // Parse header directives before the first real block tag (<ui>/<style>/etc.),
        // finding EARLY_DIRECTIVE first so tag names mentioned in leaked prose before `@kind` don't truncate headers.
        val firstDirective = EARLY_DIRECTIVE.find(text.take(1500))
        val tagSearchStart = firstDirective?.range?.first ?: 0
        val firstTag = OPEN.find(text, tagSearchStart)
        val headerLimit = firstTag?.range?.first ?: text.length
        val cursor = if (firstDirective != null && firstDirective.range.first < headerLimit) {
            val directiveSlice = text.substring(firstDirective.range.first, headerLimit)
            val tokens = DIRECTIVE_TOKEN.findAll(directiveSlice).toList()
            tokens.forEachIndexed { idx, match ->
                val key = match.groupValues[1].lowercase()
                val valStart = match.range.last + 1
                val valEnd = if (idx + 1 < tokens.size) tokens[idx + 1].range.first else directiveSlice.length
                val rawVal = directiveSlice.substring(valStart, valEnd).trim()
                val cleanVal = rawVal.lineSequence().firstOrNull()?.trim().orEmpty()
                if (cleanVal.isNotEmpty()) meta[key] = cleanVal
            }
            headerLimit
        } else {
            firstTag?.range?.first ?: 0
        }

        val ui = StringBuilder()
        val css = StringBuilder()
        val scripts = mutableListOf<String>()
        val dataDecls = mutableListOf<String>()
        val natives = mutableListOf<AioNativeSource>()

        var i = cursor
        while (i < text.length) {
            val open = OPEN.find(text, i) ?: break
            val tag = open.groupValues[1].lowercase()
            val attrs = ATTR.findAll(open.groupValues[2]).associate { match ->
                val value = match.groups[2]?.value ?: match.groups[3]?.value.orEmpty()
                match.groupValues[1].lowercase() to value
            }
            val bodyStart = open.range.last + 1
            val closeIdx = text.indexOf("</$tag>", bodyStart, ignoreCase = true)
            // Only let a nested open tag bound an unclosed block if it is the same tag starting on a new line
            // (so <style> inside <ui> or JS template strings inside <logic> never truncate the enclosing block).
            val nextSameLineStart = Regex("""(?:^|\n)[ \t]*<$tag\b[^>]*>""", RegexOption.IGNORE_CASE)
                .find(text, bodyStart)
            val nextTopLevel = if (closeIdx < 0) {
                Regex("""(?:^|\n)[ \t]*<(ui|style|logic|data|native)\b[^>]*>""", RegexOption.IGNORE_CASE)
                    .find(text, bodyStart)
            } else null
            val body: String
            if (closeIdx >= 0 && (nextSameLineStart == null || closeIdx < nextSameLineStart.range.first)) {
                body = text.substring(bodyStart, closeIdx)
                i = closeIdx + tag.length + 3
            } else if (closeIdx >= 0 && nextSameLineStart != null) {
                diagnostics += "A <$tag> block is not closed."
                body = text.substring(bodyStart, nextSameLineStart.range.first)
                i = nextSameLineStart.range.first
            } else if (nextTopLevel != null) {
                // Bound unclosed block before the next top-level tag so <ui>/<logic> blocks are never swallowed
                diagnostics += "A <$tag> block is not closed."
                body = text.substring(bodyStart, nextTopLevel.range.first)
                i = nextTopLevel.range.first
            } else {
                diagnostics += "A <$tag> block is not closed."
                body = text.substring(bodyStart)
                i = text.length
            }
            when (tag) {
                "ui" -> ui.append(body.trim()).append('\n')
                "style" -> css.append(body.trim()).append('\n')
                "logic" -> {
                    val code = unwrapScriptTag(body).trim()
                    val lang = attrs["lang"]?.lowercase().orEmpty()
                    scripts += if (lang == "ts" || lang == "typescript") CodeSyntaxAuditor.transpileTypeScriptToJs(code) else code
                }
                "data" -> {
                    val name = attrs["name"]
                    val json = body.trim()
                    if (name == null || !IDENT.matches(name)) {
                        diagnostics += "A <data> block needs a name, e.g. <data name=\"ITEMS\">."
                    } else {
                        val valid = runCatching { if (json.startsWith("[")) JSONArray(json) else JSONObject(json) }.isSuccess
                        if (valid) dataDecls += "const " + name + " = " + json.replace("</", "<\\/") + ";"
                        else diagnostics += "Data block " + name + " is not valid JSON."
                    }
                }
                "native" -> {
                    val lang = attrs["lang"]?.lowercase().orEmpty().ifBlank { "kotlin" }
                    val ext = if (lang == "java") "java" else "kt"
                    val fileName = (attrs["file"] ?: ("Native" + (natives.size + 1) + "." + ext)).replace(Regex("[^A-Za-z0-9_.\\-]"), "_")
                    natives += AioNativeSource(lang, fileName, body.trim())
                }
            }
        }

        val category = meta["kind"]?.let { AioCreationCatalog.resolve(it) }
        var uiHtml = ui.toString().trim()
        if (uiHtml.isEmpty()) {
            if (category != null && AioCreationCatalog.kindFor(category)?.interactive == true) {
                uiHtml = "<canvas id=\"gameCanvas\"></canvas>"
            } else {
                diagnostics += "No <ui> block, so the page is empty."
            }
        }

        val title = meta["title"]?.takeIf { it.isNotBlank() }
        val declaredUse = (meta["use"] ?: "").split(',', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        AioKit.unknown(declaredUse).forEach { diagnostics += "Unknown @use module: " + it + "." }
        val paletteCss = meta["palette"]?.let { spec ->
            AioPalette.fromSpec(spec).also { if (it == null) diagnostics += "@palette needs a hex colour, e.g. @palette #FF5A36 dark warm." }
        }
        meta["theme"]?.lowercase()?.let { if (it != "obsidian" && it !in THEMES) diagnostics += "Unknown @theme: " + it + "." }
        meta["font"]?.lowercase()?.let { if (it !in FONTS) diagnostics += "Unknown @font: " + it + "." }
        val declaredOrientation = meta["orientation"]?.lowercase()?.takeIf { it.isNotBlank() }?.also {
            if (it !in setOf("landscape", "portrait", "auto")) {
                diagnostics += "Unknown @orientation: $it (expected landscape, portrait, or auto)."
            }
        }?.takeIf { it in setOf("landscape", "portrait", "auto") }
        val declaredMultiplayer = meta["multiplayer"]?.lowercase()?.takeIf { it.isNotBlank() }?.also {
            if (it !in setOf("local", "room", "p2p", "colyseus", "off")) {
                diagnostics += "Unknown @multiplayer: $it (expected local, room, p2p, colyseus, or off)."
            }
        }?.takeIf { it in setOf("local", "room", "p2p", "colyseus", "off") }
        val declaredTarget = meta["target"]?.lowercase()?.takeIf { it.isNotBlank() }
        val declaredAspect = meta["aspect"]?.lowercase()?.takeIf { it.isNotBlank() }
        val declaredFps = meta["fps"]?.trim()?.toIntOrNull()?.coerceIn(24, 120)
        val declaredExport = meta["export"]?.lowercase()?.takeIf { it.isNotBlank() }
        val declaredLibs = (meta["lib"] ?: "").split(',', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        AioLibraryCatalog.unknown(declaredLibs).forEach { diagnostics += "Unknown @lib entry: " + it + "." }
        val isPokiTarget = declaredTarget == "poki"
        if (isPokiTarget && AioLibraryCatalog.hasExternalLibs(declaredLibs)) {
            diagnostics += "Target 'poki' skips external @lib CDN scripts; keep animations on offline aio.vector / aio.spatial / aio.stage3d."
        }
        val effectiveUse = buildList {
            addAll(declaredUse)
            if (declaredMultiplayer != null && declaredMultiplayer != "off") add("net")
            if ("three" in declaredLibs || "3d" in declaredLibs) add("three")
        }.distinct()
        val kit = AioKit.bundleFor(effectiveUse, uiHtml + "\n" + scripts.joinToString("\n"))
        val parseFindings = diagnostics.map {
            val fatal = it.contains("not closed") || it.contains("not valid JSON") || it.contains("No <ui>") || it.contains("needs a name")
            AioLintFinding(if (fatal) LintSeverity.ERROR else LintSeverity.NOTE, it)
        }
        val lint = (parseFindings + AioLint.check(uiHtml, scripts.joinToString("\n"))).sortedBy { it.severity.ordinal }
        val isFullscreenInteractive = category != null &&
            AioCreationCatalog.kindFor(category)?.interactive == true &&
            !uiHtml.contains("<article", ignoreCase = true) &&
            !uiHtml.contains("<form", ignoreCase = true) &&
            Regex("<section\\b", RegexOption.IGNORE_CASE).findAll(uiHtml).count() < 2
        val explicitLight = meta["theme"].equals("paper", ignoreCase = true) ||
            (meta["palette"]?.lowercase()?.contains("light") == true)
        val allowAutoLightMode = explicitLight || (category != null && category !in DARK_DEFAULT_CATEGORIES)

        val html = buildString {
            append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover\">\n")
            if (declaredOrientation != null) {
                append("<meta name=\"aio-orientation\" content=\"").append(declaredOrientation).append("\">\n")
            }
            if (declaredMultiplayer != null) {
                append("<meta name=\"aio-multiplayer\" content=\"").append(escapeHtml(declaredMultiplayer)).append("\">\n")
            }
            if (declaredTarget != null) {
                append("<meta name=\"aio-target\" content=\"").append(escapeHtml(declaredTarget)).append("\">\n")
            }
            if (declaredAspect != null) {
                append("<meta name=\"aio-aspect\" content=\"").append(escapeHtml(declaredAspect)).append("\">\n")
            }
            if (declaredFps != null) {
                append("<meta name=\"aio-fps\" content=\"").append(declaredFps).append("\">\n")
            }
            if (declaredLibs.isNotEmpty()) {
                append("<meta name=\"aio-libs\" content=\"").append(escapeHtml(declaredLibs.joinToString(","))).append("\">\n")
            }
            append("<title>").append(escapeHtml(title ?: "AIO Creation")).append("</title>\n")
            if (!meta["base"].equals("off", ignoreCase = true)) {
                append("<style>\n").append(BASE_CSS)
                if (allowAutoLightMode) {
                    append(ADAPTIVE_LIGHT_CSS)
                }
                if (isFullscreenInteractive) {
                    append("html,body{height:100%;height:var(--aio-vh,100dvh);max-height:var(--aio-vh,100dvh);overflow:hidden;padding:0}\n")
                }
                append("</style>\n")
            }
            val overrides = listOfNotNull(paletteCss ?: meta["theme"]?.lowercase()?.let { THEMES[it] }, meta["font"]?.lowercase()?.let { FONTS[it] }).joinToString(";")
            if (overrides.isNotEmpty()) append("<style>\n:root{").append(overrides).append("}\n</style>\n")
            if (css.isNotBlank()) {
                val safeCss = css.toString().trim().replace(Regex("</style", RegexOption.IGNORE_CASE), "<\\/style")
                append("<style>\n").append(safeCss).append("\n</style>\n")
            }
            val libHeadTags = AioLibraryCatalog.buildHeadTags(declaredLibs, uiHtml, offlineStrict = isPokiTarget)
            if (libHeadTags.isNotEmpty()) append(libHeadTags)
            val wantsThreeCdn = ("three" in effectiveUse || "3d" in effectiveUse) &&
                !uiHtml.contains("three.min.js", ignoreCase = true) &&
                !uiHtml.contains("three@", ignoreCase = true) &&
                !libHeadTags.contains("\"three\"", ignoreCase = true)
            if (wantsThreeCdn && !isPokiTarget) {
                append("<script src=\"https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.min.js\" crossorigin=\"anonymous\"></script>\n")
            }
            append("</head>\n<body>\n").append(uiHtml).append('\n')
            if (kit.isNotEmpty()) append("<script>\n").append(kit.replace("</script", "<\\/script")).append("\n</script>\n")
            val all = (if (dataDecls.isEmpty()) emptyList() else listOf(dataDecls.joinToString("\n"))) + scripts
            val esmDetector = Regex("""(?:^|\n)\s*(?:import\s+(?:[\w*{}\s,]+\s+from\s+)?["']|export\s+(?:default|const|let|var|function|class|\{))""")
            all.forEach { scriptBody ->
                val isModule = esmDetector.containsMatchIn(scriptBody)
                val openTag = if (isModule) "<script type=\"module\">\n" else "<script>\n"
                append(openTag).append(scriptBody.replace("</script", "<\\/script")).append("\n</script>\n")
            }
            append("</body>\n</html>\n")
        }
        return AioCompiled(
            kind = meta["kind"],
            title = title,
            subtitle = meta["subtitle"],
            html = html,
            natives = natives,
            diagnostics = lint.map { it.message },
            lint = lint,
            orientation = declaredOrientation,
            multiplayer = declaredMultiplayer,
            target = declaredTarget,
            aspect = declaredAspect,
            fps = declaredFps,
            exportFormat = declaredExport,
            libs = declaredLibs
        )
    }

    private val THEMES: Map<String, String> = mapOf(
        "paper" to "color-scheme:light;--bg:#F7F5EF;--surface:#FFFFFF;--surface2:#EFEBE1;--line:#DDD6C6;--text:#1B1A17;--muted:#6B6558;--cobalt:#C2410C;--accent:#C2410C;--ice:#B45309;--on-accent:#FFFFFF",
        "neon" to "color-scheme:dark;--bg:#05020F;--surface:#0E0620;--surface2:#170A33;--line:#2B1259;--text:#F5EEFF;--muted:#A78BCB;--cobalt:#D6157B;--accent:#D6157B;--ice:#00F0FF;--on-accent:#FFFFFF",
        "sunset" to "color-scheme:dark;--bg:#1A0B14;--surface:#261120;--surface2:#34172B;--line:#4A2339;--text:#FFF1EA;--muted:#D3A89E;--cobalt:#D9480F;--accent:#D9480F;--ice:#FFC857;--on-accent:#FFFFFF",
        "forest" to "color-scheme:dark;--bg:#07130E;--surface:#0D1F17;--surface2:#143023;--line:#1F4533;--text:#EAF7EE;--muted:#8DB8A0;--cobalt:#15803D;--accent:#15803D;--ice:#BEF264;--on-accent:#FFFFFF",
        "mono" to "color-scheme:dark;--bg:#0A0A0A;--surface:#141414;--surface2:#1E1E1E;--line:#2C2C2C;--text:#F5F5F5;--muted:#9A9A9A;--cobalt:#6B7280;--accent:#6B7280;--ice:#D4D4D4;--on-accent:#FFFFFF"
    )

    private val FONTS: Map<String, String> = mapOf(
        "serif" to "--font:Georgia,\"Times New Roman\",serif;--disp:Georgia,\"Times New Roman\",serif",
        "mono" to "--font:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;--disp:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace",
        "rounded" to "--font:ui-rounded,\"SF Pro Rounded\",Nunito,\"Segoe UI\",system-ui,sans-serif;--disp:ui-rounded,\"SF Pro Rounded\",Nunito,\"Segoe UI\",system-ui,sans-serif"
    )

    private fun unwrapScriptTag(body: String): String {
        val t = body.trim()
        val m = Regex("^<script[^>]*>([\\s\\S]*?)</script>$", RegexOption.IGNORE_CASE).matchEntire(t)
        return m?.groupValues?.get(1) ?: t
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val ADAPTIVE_LIGHT_CSS: String =
        "@media (prefers-color-scheme:light){:root{color-scheme:light;--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--accent:#2F5BFF;--ice:#0A7FA8;--on-accent:#FFFFFF}}\n"

    /** AIO design tokens: dark-safe palette, safe areas, 44px controls, reduced motion. */
    val BASE_CSS: String = """:root{color-scheme:dark;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--accent:#3D6BFF;--ice:#9FE8FF;--on-accent:#FFFFFF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
*,*::before,*::after{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html{margin:0;width:100%;height:100%;overflow-x:hidden}
body{margin:0;width:100%;max-width:100vw;min-height:100%;min-height:var(--aio-vh,100dvh);overflow-x:hidden;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%;padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
img,svg,video,canvas{max-width:100%}
canvas#gameCanvas{display:block;width:100%;height:100%}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:var(--text);min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;white-space:nowrap;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease,box-shadow .2s ease}
button:active{transform:scale(.96)}
button.primary,button.active,button[aria-pressed="true"]{background:var(--cobalt);border-color:rgba(159,232,255,.42);color:var(--on-accent,#fff);font-weight:600;box-shadow:0 0 18px rgba(61,107,255,.28)}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
.aio-stage{position:relative;width:100%;height:100%;height:var(--aio-vh,100dvh);overflow:hidden;touch-action:none}
.aio-hud-top{position:fixed;top:0;left:0;right:0;z-index:20;display:flex;align-items:center;justify-content:space-between;gap:8px;padding:max(12px,var(--aio-safe-top,env(safe-area-inset-top,12px))) 14px 8px;pointer-events:none}
.aio-hud-bottom{position:fixed;bottom:0;left:0;right:0;z-index:20;display:flex;align-items:center;justify-content:space-between;gap:10px;padding:8px 14px max(12px,var(--aio-safe-bottom,env(safe-area-inset-bottom,12px)));pointer-events:none}
.aio-hud-top>*,.aio-hud-bottom>*{pointer-events:auto}
.aio-btn-touch{min-width:48px;min-height:48px;display:inline-flex;align-items:center;justify-content:center;touch-action:manipulation;user-select:none}
.aio-glass{background:rgba(14,20,36,.72);backdrop-filter:blur(12px);-webkit-backdrop-filter:blur(12px);border:1px solid rgba(255,255,255,.12);border-radius:16px}
.aio-pixel{image-rendering:pixelated;image-rendering:crisp-edges}
.aio-tabular{font-variant-numeric:tabular-nums}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
"""
}
