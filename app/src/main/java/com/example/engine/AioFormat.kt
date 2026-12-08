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
    val orientation: String? = null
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

    private val HEADER = Regex("^@(\\w+)[ \\t]+(.+)$")
    private val START = Regex("^@(kind|title|subtitle|base|use|theme|palette|font|orientation)\\b", RegexOption.IGNORE_CASE)
    private val OPEN = Regex("<(ui|style|logic|data|native)\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("""(\w+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")
    private val IDENT = Regex("[A-Za-z_][A-Za-z0-9_]*")

    fun isAioSource(text: String): Boolean {
        val t = text.trimStart()
        if (START.containsMatchIn(t)) return true
        return t.startsWith("<ui", ignoreCase = true) && t.contains("</ui>", ignoreCase = true)
    }

    fun compile(source: String): AioCompiled {
        val text = source.replace("\r\n", "\n")
        val diagnostics = mutableListOf<String>()
        val meta = mutableMapOf<String, String>()

        var cursor = 0
        while (cursor < text.length) {
            val eol = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
            val line = text.substring(cursor, eol).trim()
            if (line.isEmpty()) { cursor = eol + 1; continue }
            val m = HEADER.matchEntire(line) ?: break
            meta[m.groupValues[1].lowercase()] = m.groupValues[2].trim()
            cursor = eol + 1
        }
        cursor = cursor.coerceAtMost(text.length)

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
            val closeIdx = text.indexOf("</" + tag + ">", bodyStart, ignoreCase = true)
            val body: String
            if (closeIdx < 0) {
                diagnostics += "A <" + tag + "> block is not closed."
                body = text.substring(bodyStart)
                i = text.length
            } else {
                body = text.substring(bodyStart, closeIdx)
                i = closeIdx + tag.length + 3
            }
            when (tag) {
                "ui" -> ui.append(body.trim()).append('\n')
                "style" -> css.append(body.trim()).append('\n')
                "logic" -> {
                    val code = unwrapScriptTag(body).trim()
                    val lang = attrs["lang"]?.lowercase().orEmpty()
                    scripts += if (lang == "ts" || lang == "typescript") ArkAuditEngine.transpileTypeScriptToJs(code) else code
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
        val kit = AioKit.bundleFor(declaredUse, uiHtml + "\n" + scripts.joinToString("\n"))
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
        val html = buildString {
            append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover\">\n")
            if (declaredOrientation != null) {
                append("<meta name=\"aio-orientation\" content=\"").append(declaredOrientation).append("\">\n")
            }
            append("<title>").append(escapeHtml(title ?: "AIO Creation")).append("</title>\n")
            if (!meta["base"].equals("off", ignoreCase = true)) {
                append("<style>\n").append(BASE_CSS)
                if (isFullscreenInteractive) {
                    append("html,body{height:100%;height:var(--aio-vh,100dvh);max-height:var(--aio-vh,100dvh);overflow:hidden;padding:0}\n")
                }
                append("</style>\n")
            }
            val overrides = listOfNotNull(paletteCss ?: meta["theme"]?.lowercase()?.let { THEMES[it] }, meta["font"]?.lowercase()?.let { FONTS[it] }).joinToString(";")
            if (overrides.isNotEmpty()) append("<style>\n:root{").append(overrides).append("}\n</style>\n")
            if (css.isNotBlank()) append("<style>\n").append(css.toString().trim()).append("\n</style>\n")
            append("</head>\n<body>\n").append(uiHtml).append('\n')
            if (kit.isNotEmpty()) append("<script>\n").append(kit.replace("</script", "<\\/script")).append("\n</script>\n")
            val all = (if (dataDecls.isEmpty()) emptyList() else listOf(dataDecls.joinToString("\n"))) + scripts
            all.forEach { append("<script>\n").append(it.replace("</script", "<\\/script")).append("\n</script>\n") }
            append("</body>\n</html>\n")
        }
        return AioCompiled(meta["kind"], title, meta["subtitle"], html, natives, lint.map { it.message }, lint, declaredOrientation)
    }

    private val THEMES: Map<String, String> = mapOf(
        "paper" to "color-scheme:light;--bg:#F7F5EF;--surface:#FFFFFF;--surface2:#EFEBE1;--line:#DDD6C6;--text:#1B1A17;--muted:#6B6558;--cobalt:#C2410C;--ice:#B45309",
        "neon" to "color-scheme:dark;--bg:#05020F;--surface:#0E0620;--surface2:#170A33;--line:#2B1259;--text:#F5EEFF;--muted:#A78BCB;--cobalt:#D6157B;--ice:#00F0FF",
        "sunset" to "color-scheme:dark;--bg:#1A0B14;--surface:#261120;--surface2:#34172B;--line:#4A2339;--text:#FFF1EA;--muted:#D3A89E;--cobalt:#D9480F;--ice:#FFC857",
        "forest" to "color-scheme:dark;--bg:#07130E;--surface:#0D1F17;--surface2:#143023;--line:#1F4533;--text:#EAF7EE;--muted:#8DB8A0;--cobalt:#15803D;--ice:#BEF264",
        "mono" to "color-scheme:dark;--bg:#0A0A0A;--surface:#141414;--surface2:#1E1E1E;--line:#2C2C2C;--text:#F5F5F5;--muted:#9A9A9A;--cobalt:#6B7280;--ice:#D4D4D4"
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

    /** AIO design tokens: palette, light/dark, safe areas, 44px controls, reduced motion. */
    val BASE_CSS: String = """:root{color-scheme:dark light;--bg:#070A12;--surface:#0E1424;--surface2:#141C33;--line:#1F2A48;--text:#F4F7FF;--muted:#93A3C7;--cobalt:#3D6BFF;--ice:#9FE8FF;--ok:#4ADE80;--warn:#FBBF24;--bad:#F87171;--font:Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;--disp:"Space Grotesk",Inter,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
@media (prefers-color-scheme:light){:root{--bg:#F5F7FD;--surface:#FFFFFF;--surface2:#EEF2FC;--line:#D9E0F2;--text:#0B1020;--muted:#55648A;--cobalt:#2F5BFF;--ice:#0A7FA8}}
*,*::before,*::after{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
html{margin:0;width:100%;height:100%;overflow-x:hidden}
body{margin:0;width:100%;max-width:100vw;min-height:100%;min-height:var(--aio-vh,100dvh);overflow-x:hidden;background:var(--bg);color:var(--text);font-family:var(--font);line-height:1.5;-webkit-text-size-adjust:100%;padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
img,svg,video,canvas{max-width:100%}
canvas#gameCanvas{display:block;width:100%;height:100%}
h1,h2,h3{font-family:var(--disp);line-height:1.15;margin:0;letter-spacing:-.02em}
button{font:inherit;color:inherit;min-height:44px;min-width:44px;border:1px solid var(--line);background:var(--surface2);border-radius:12px;padding:0 16px;cursor:pointer;transition:transform .12s ease,background .2s ease,border-color .2s ease}
button:active{transform:scale(.96)}
button.primary{background:var(--cobalt);border-color:transparent;color:var(--on-accent,#fff);font-weight:600}
:focus-visible{outline:2px solid var(--ice);outline-offset:2px}
@media (prefers-reduced-motion:reduce){*{animation-duration:.001s!important;transition-duration:.001s!important;scroll-behavior:auto!important}}
"""
}
