package com.example.engine

/**
 * Neutral creation category taxonomy used by library indexing, viewer routing, and quality gates.
 */
enum class CreationCategory(val label: String) {
    GAME("Game"),
    OPEN_WORLD("Open World"),
    MINI_APP("App"),
    PRODUCTION_APP("Production App"),
    WEBSITE("Website"),
    DOCUMENT("Document"),
    PRESENTATION("Presentation"),
    DATA_VISUAL("Data Visual"),
    DIAGRAM("Diagram"),
    UTILITY_DASHBOARD("Dashboard"),
    GEOMETRY("Geometry"),
    MOTION_GRAPHIC("Motion Graphic"),
    AI_PLAYGROUND("Playground"),
    SIMULATION("Simulation"),
    VISUAL_NOVEL("Story"),
    MUSIC_PLAYER("Music"),
    QUIZ_FORM("Quiz")
}

/**
 * Normalized bundle record for saved interactive web/HTML creations and legacy viewers.
 */
data class CreationProject(
    val category: CreationCategory,
    val title: String,
    val subtitle: String = "",
    val htmlContent: String,
    val repairPrompt: String? = null,
    val studioBar: StudioBarReport? = null,
    val nativeFiles: Map<String, String> = emptyMap()
)

/**
 * Minimal, Ark-free normalizer for HTML/AIO creations opened read-only or previewed.
 * Unwraps envelopes, compiles `.aio` scripts, strips accidental TypeScript, promotes
 * bare Three.js ES imports to local offline import maps, injects safe-area & layout
 * auto-heal shims, and reports lint repair prompts honestly without fake placeholders.
 */
object LegacyHtmlNormalizer {
    const val LEGACY_ORIGIN_BASE_URL = "https://aio.ark.local/"

    private const val THREE_MODULE_VENDOR_URL = "https://aio.ark.local/vendor/three/three.module.min.js"
    private const val THREE_ADDONS_VENDOR_URL = "https://aio.ark.local/vendor/three/jsm/"
    private const val MUSE_MOTION_VENDOR_URL = "https://aio.ark.local/vendor/muse-motion.global.js"
    private const val MUSE_MOTION_MODULE_VENDOR_URL = "https://aio.ark.local/vendor/muse-motion.js"

    private val GENERIC_TITLES = setOf("aio creation", "interactive app", "untitled", "typescript app")
    private val MUSE_USAGE_REGEX = Regex(
        """\b(?:window\.)?Muse\s*\.\s*(?:createPlayer|compile|validate|drawCanvas|toSVG|direct|seedBlock|fromBlock|defineSeed|seedOptions|shapes|solids|shadeSolid|project|modifiers|brushes|fills|transitions|parsePath|textContours|supported|morph|pair|POINTS|warpGL|riot|posters|swatches|deform|imageSource|loadImage|keyframes|route|KEYED|ease|clamp|lerp|mix|hash|noise|length|resample|bounds|TAU)\b|muse-motion(?:\.global)?\.js""",
        RegexOption.IGNORE_CASE
    )
    private val BARE_THREE_IMPORT_REGEX = Regex(
        """(?:import|export)\s*(?:[\w*{}\s,]+\bfrom\s*)?['"]three(?:/(?:addons|examples/jsm)/[^'"]*)?['"]|import\s*\(\s*['"]three(?:/(?:addons|examples/jsm)/[^'"]*)?['"]\s*\)"""
    )
    private val MUSE_SPECIFIER_PATTERN =
        """(?:https?://(?:cdn\.jsdelivr\.net|unpkg\.com|esm\.sh|cdn\.skypack\.dev)/[^'"]*muse-motion[^'"]*|\.{0,2}/(?:[^'"\s]*/)?(?:muse-motion(?:\.global)?(?:\.min)?\.m?js|muse(?:-motion)?/(?:src/)?engine\.m?js)|muse-motion(?:/(?:engine|react|global|dist/[^'"]*|src/[^'"]*))?)"""
    private val BARE_MUSE_IMPORT_REGEX = Regex(
        """(?:import|export)\s*(?:[\w*{}\s,]+\bfrom\s*)?['"]$MUSE_SPECIFIER_PATTERN['"]|import\s*\(\s*['"]$MUSE_SPECIFIER_PATTERN['"]\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val MUSE_FROM_SPECIFIER_REGEX = Regex(
        """(\bfrom\s*|\bimport\s*\(\s*|\bimport\s+)(['"])$MUSE_SPECIFIER_PATTERN(['"])""",
        RegexOption.IGNORE_CASE
    )
    private val MUSE_REQUIRE_REGEX = Regex(
        """\brequire\s*\(\s*['"]$MUSE_SPECIFIER_PATTERN['"]\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val MUSE_SCRIPT_SRC_TAG_REGEX = Regex(
        """(<script\b[^>]*\bsrc\s*=\s*)(['"])[^'"]*muse-motion[^'"]*\2([^>]*>)""",
        RegexOption.IGNORE_CASE
    )
    private val SCRIPT_BLOCK_REGEX = Regex(
        """<script(\b[^>]*)>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val NON_JS_SCRIPT_TYPE_REGEX = Regex(
        """\btype\s*=\s*["']\s*(?:application/(?:aio-index\+json|ld\+json|json|[a-z0-9.+-]+\+json)|importmap|speculationrules|text/(?:plain|html|template|x-template))\s*["']""",
        RegexOption.IGNORE_CASE
    )
    private val HTML_STRUCTURE_REGEX = Regex(
        """<(?:html|head|body|main|section|article|header|footer|div|span|p|h[1-6]|canvas|svg|button|form|nav|table|ul|ol|style|script)\b""",
        RegexOption.IGNORE_CASE
    )
    private val RAW_JS_HINT_REGEX = Regex(
        """\b(?:const|let|var|function|class|import|export|document\.|window\.|console\.|requestAnimationFrame|new\s+THREE\b)\b"""
    )
    private val SDK_IMPORT_REGEX = Regex("""['"]@aio/(?:game|world|ui|audio|core)['"]""")

    fun parseCategory(raw: String, fallbackHtml: String = ""): CreationCategory {
        val clean = raw.trim()
        if (clean.isNotEmpty() && !clean.equals("auto", ignoreCase = true)) {
            AioCreationCatalog.resolve(clean)?.let { return it }
            return inferCategory(clean, clean, fallbackHtml)
        }
        return inferCategory(clean, clean, fallbackHtml)
    }

    fun buildTypeScriptBundle(
        kindRaw: String = "auto",
        title: String = "TypeScript App",
        tsCode: String,
        subtitle: String = ""
    ): CreationProject = buildLegacyBundle(
        kindRaw = kindRaw,
        title = title,
        subtitle = subtitle,
        rawCode = tsCode,
        langHint = "ts"
    )

    fun ensurePlayableHtml(rawHtml: String): String {
        val trimmed = rawHtml.trim()
        if (trimmed.isEmpty()) {
            return buildEmptyShell("AIO Creation")
        }
        val unwrapped = AioCreationCatalog.parseEnvelope(trimmed)?.code?.trim().takeUnless { it.isNullOrBlank() } ?: trimmed
        val baseDoc = if (unwrapped.contains("<html", ignoreCase = true) || unwrapped.startsWith("<!doctype", ignoreCase = true)) {
            unwrapped
        } else {
            """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                <title>AIO Creation</title>
                </head>
                <body>
                $unwrapped
                </body>
                </html>
            """.trimIndent()
        }
        val upgraded = detectAndInjectThreeImportMap(baseDoc)
        val cat = inferCategory("", "", upgraded)
        return instrumentHtml(upgraded, cat)
    }

    /** Returns true when HTML represents a Muse Motion / vector / canvas animation stage rather than an app or website. */
    fun isMotionStageHtml(html: String, category: CreationCategory? = null): Boolean {
        if (category == CreationCategory.MOTION_GRAPHIC) return true
        val lower = html.lowercase()
        return lower.contains("muse-motion") ||
            lower.contains("window.muse") ||
            lower.contains("muse.createplayer") ||
            lower.contains("muse.direct") ||
            lower.contains("muse.drawcanvas") ||
            lower.contains("aio.motionstage") ||
            lower.contains("aio.vector.createmotion") ||
            lower.contains("aio:motion-play") ||
            lower.contains("aio:motion-restart") ||
            Regex("""@kind\s+motion\b|name=["']aio-kind["'][^>]*content=["']motion["']""").containsMatchIn(lower)
    }

    fun buildLegacyBundle(
        kindRaw: String = "auto",
        title: String = "AIO Creation",
        subtitle: String = "",
        rawCode: String,
        langHint: String = ""
    ): CreationProject {
        val trimmed = rawCode.trim()
        val envelope = if (trimmed.isNotEmpty()) AioCreationCatalog.parseEnvelope(trimmed) else null

        val effectiveKindRaw = when {
            kindRaw.isNotBlank() && !kindRaw.equals("auto", ignoreCase = true) -> kindRaw
            !envelope?.kind.isNullOrBlank() -> envelope.kind
            else -> kindRaw
        }
        val callerTitleClean = title.trim()
        val effectiveTitleHint = when {
            callerTitleClean.isNotBlank() && callerTitleClean.lowercase() !in GENERIC_TITLES -> callerTitleClean
            !envelope?.title.isNullOrBlank() -> envelope.title.trim()
            else -> callerTitleClean
        }
        val effectiveSubtitle = subtitle.ifBlank { envelope?.subtitle.orEmpty() }
        val effectiveLang = langHint.trim().ifBlank { envelope?.lang.orEmpty() }.lowercase()
        val code = (envelope?.code ?: trimmed).trim()

        if (code.isEmpty()) {
            val emptyCat = parseCategory(effectiveKindRaw, "")
            val emptyTitle = effectiveTitleHint.ifBlank { emptyCat.label }
            return CreationProject(
                category = emptyCat,
                title = emptyTitle,
                subtitle = effectiveSubtitle,
                htmlContent = buildEmptyShell(emptyTitle),
                repairPrompt = "No runnable code was generated for \"$emptyTitle\". Return a COMPLETE corrected file with full working HTML, CSS, and JavaScript."
            )
        }

        val aioCompiled = if (AioFormat.isAioSource(code)) {
            runCatching { AioFormat.compile(code) }.getOrNull()
        } else null

        val hasHtmlMarkup = HTML_STRUCTURE_REGEX.containsMatchIn(code)
        val isExplicitTs = effectiveLang == "ts" || effectiveLang == "typescript"
        val isRawJsLike = !hasHtmlMarkup && (effectiveLang == "js" || effectiveLang == "javascript" || RAW_JS_HINT_REGEX.containsMatchIn(code))
        val isSvg = effectiveLang == "svg" || (code.startsWith("<svg", ignoreCase = true) && code.endsWith("</svg>", ignoreCase = true))

        val kindCandidate = when {
            effectiveKindRaw.isNotBlank() && !effectiveKindRaw.equals("auto", ignoreCase = true) -> effectiveKindRaw
            !aioCompiled?.kind.isNullOrBlank() -> aioCompiled.kind
            else -> effectiveKindRaw
        }

        val rawCompiledHtml = when {
            aioCompiled != null -> detectAndInjectThreeImportMap(aioCompiled.html)
            isSvg -> ensurePlayableHtml(
                "<div style=\"display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;\">$code</div>"
            )
            isExplicitTs || (!hasHtmlMarkup && CodeSyntaxAuditor.looksLikeTypeScript(code)) -> {
                val js = CodeSyntaxAuditor.transpileTypeScriptToJs(code)
                val safeTitle = escapeHtml(effectiveTitleHint.ifBlank { "TypeScript App" })
                val sdkComment = if (SDK_IMPORT_REGEX.containsMatchIn(code)) {
                    val matchedImport = SDK_IMPORT_REGEX.find(code)?.value ?: "'@aio/game'"
                    "\n/* legacy-sdk-ref: $matchedImport */"
                } else ""
                val wrapped = """
                    <!doctype html>
                    <html lang="en">
                    <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                    <title>$safeTitle</title>
                    </head>
                    <body>
                    <div id="stage" style="width:100%;height:100%;display:flex;align-items:center;justify-content:center;"></div>
                    <canvas id="app" style="width:100vw;height:100vh;display:block;"></canvas>
                    <script>
                    ${js.replace(Regex("</script", RegexOption.IGNORE_CASE), "<\\/script")}$sdkComment
                    </script>
                    </body>
                    </html>
                """.trimIndent()
                detectAndInjectThreeImportMap(wrapped)
            }
            isRawJsLike -> {
                val js = CodeSyntaxAuditor.transpileTypeScriptToJs(code)
                val safeTitle = escapeHtml(effectiveTitleHint.ifBlank { "AIO Creation" })
                val isRawMuse = BARE_MUSE_IMPORT_REGEX.containsMatchIn(js) ||
                    MUSE_USAGE_REGEX.containsMatchIn(js) ||
                    MUSE_REQUIRE_REGEX.containsMatchIn(js)
                val canvasTag = if (isRawMuse) "" else """<canvas id="app" style="width:100vw;height:100vh;display:block;"></canvas>"""
                val wrapped = """
                    <!doctype html>
                    <html lang="en">
                    <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                    <title>$safeTitle</title>
                    </head>
                    <body>
                    <div id="stage" style="width:100%;height:100%;display:flex;align-items:center;justify-content:center;"></div>
                    $canvasTag
                    <script>
                    ${js.replace(Regex("</script", RegexOption.IGNORE_CASE), "<\\/script")}
                    </script>
                    </body>
                    </html>
                """.trimIndent()
                detectAndInjectThreeImportMap(wrapped)
            }
            else -> {
                val doc = if (code.contains("<html", ignoreCase = true) || code.startsWith("<!doctype", ignoreCase = true)) {
                    code
                } else {
                    val safeTitle = escapeHtml(effectiveTitleHint.ifBlank { "AIO Creation" })
                    """
                        <!doctype html>
                        <html lang="en">
                        <head>
                        <meta charset="utf-8">
                        <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                        <title>$safeTitle</title>
                        </head>
                        <body>
                        $code
                        </body>
                        </html>
                    """.trimIndent()
                }
                detectAndInjectThreeImportMap(doc)
            }
        }

        val category = parseCategory(kindCandidate, rawCompiledHtml)
        val htmlContent = instrumentHtml(rawCompiledHtml, category)

        val cleanTitle = when {
            !aioCompiled?.title.isNullOrBlank() && (callerTitleClean.isBlank() || callerTitleClean.lowercase() in GENERIC_TITLES) ->
                aioCompiled.title.trim()
            effectiveTitleHint.isNotBlank() && effectiveTitleHint.lowercase() !in GENERIC_TITLES ->
                effectiveTitleHint
            else -> Regex("<title>([^<]+)</title>", RegexOption.IGNORE_CASE)
                .find(htmlContent)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                .takeIf { it.isNotBlank() && it.lowercase() !in GENERIC_TITLES }
                ?: callerTitleClean.ifBlank { category.label }
        }

        val repairPrompt = when {
            aioCompiled != null -> {
                val errors = aioCompiled.lint.filter { it.severity == LintSeverity.ERROR }
                if (errors.isNotEmpty()) {
                    "Fix these issues in \"$cleanTitle\" and return the COMPLETE corrected file:\n" +
                        errors.joinToString("\n") { "- ${it.message}" }
                } else null
            }
            !isExplicitTs && !isRawJsLike && !isSvg -> {
                val errors = AioLint.checkHtml(code).filter { it.severity == LintSeverity.ERROR }
                if (errors.isNotEmpty()) {
                    "Fix these issues in \"$cleanTitle\" and return the COMPLETE corrected creation:\n" +
                        errors.joinToString("\n") { "- ${it.message}" }
                } else null
            }
            else -> null
        }

        val studioBar = runCatching { AioStudioBar.evaluate(htmlContent, category) }.getOrNull()
        val nativeFiles = if (aioCompiled != null) {
            buildMap {
                putAll(
                    runCatching {
                        AioNativeLibraryGenerator.generateFlatMap(aioCompiled, rawSource = code)
                    }.getOrDefault(emptyMap())
                )
                aioCompiled.natives.forEach { put(it.fileName, it.code) }
            }
        } else {
            emptyMap()
        }
        return CreationProject(
            category = category,
            title = cleanTitle,
            subtitle = effectiveSubtitle,
            htmlContent = htmlContent,
            repairPrompt = repairPrompt,
            studioBar = studioBar,
            nativeFiles = nativeFiles
        )
    }

    fun mapRuntimeLineToUserLine(rawHtml: String, preparedHtml: String, runtimeLine: Int): Int {
        if (runtimeLine <= 1) return runtimeLine.coerceAtLeast(1)
        val rawLines = rawHtml.lines().size.coerceAtLeast(1)
        val prepLines = preparedHtml.lines().size.coerceAtLeast(1)
        val offset = (prepLines - rawLines).coerceAtLeast(0)
        return (runtimeLine - offset).coerceIn(1, rawLines)
    }

    private fun buildEmptyShell(title: String): String {
        val escapedTitle = escapeHtml(title.ifBlank { "AIO Creation" })
        return """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>$escapedTitle</title>
            <style>
            html,body{margin:0;height:100%;font-family:system-ui,-apple-system,sans-serif;background:#141413;color:#F6F5F0;display:flex;align-items:center;justify-content:center;padding:24px;box-sizing:border-box;}
            .empty{max-width:420px;text-align:center;border:1px solid #2F2F2B;border-radius:16px;padding:24px;background:#1C1C1A;}
            h1{font-size:20px;margin:0 0 8px;}
            p{margin:0;color:#A8A59C;font-size:14px;line-height:1.5;}
            </style>
            </head>
            <body>
            <main class="empty">
            <h1>$escapedTitle</h1>
            <p>No runnable code was generated yet. Retry generation to produce a complete build.</p>
            </main>
            </body>
            </html>
        """.trimIndent()
    }

    private fun detectAndInjectThreeImportMap(html: String): String {
        var needsThreeImportMap = false
        var needsMuseImportMap = false
        var needsMuseGlobalFromRequire = false
        // Rewrite any external/relative <script src="...muse-motion..."> directly to the offline bundled asset.
        val normalizedSrcHtml = MUSE_SCRIPT_SRC_TAG_REGEX.replace(html) { m ->
            val prefix = m.groupValues[1]
            val quote = m.groupValues[2]
            val rest = m.groupValues[3]
            val isModule = prefix.contains("type=", ignoreCase = true) && prefix.contains("module", ignoreCase = true) ||
                rest.contains("type=", ignoreCase = true) && rest.contains("module", ignoreCase = true)
            val targetUrl = if (isModule) MUSE_MOTION_MODULE_VENDOR_URL else MUSE_MOTION_VENDOR_URL
            "$prefix$quote$targetUrl$quote$rest"
        }
        val rewritten = SCRIPT_BLOCK_REGEX.replace(normalizedSrcHtml) { m ->
            val attrs = m.groupValues[1]
            val body = m.groupValues[2]
            if (attrs.contains("importmap", ignoreCase = true) ||
                attrs.contains("src=", ignoreCase = true) ||
                NON_JS_SCRIPT_TYPE_REGEX.containsMatchIn(attrs)
            ) {
                return@replace m.value
            }
            var cleanBody = body
            if (CodeSyntaxAuditor.looksLikeTypeScript(cleanBody)) {
                cleanBody = CodeSyntaxAuditor.transpileTypeScriptToJs(cleanBody)
            }
            if (MUSE_REQUIRE_REGEX.containsMatchIn(cleanBody)) {
                cleanBody = MUSE_REQUIRE_REGEX.replace(cleanBody, "(window.Muse)")
                needsMuseGlobalFromRequire = true
            }
            val hasBareThree = BARE_THREE_IMPORT_REGEX.containsMatchIn(cleanBody)
            val hasBareMuse = BARE_MUSE_IMPORT_REGEX.containsMatchIn(cleanBody)
            if (hasBareMuse) {
                // Canonicalize relative/CDN/subpath Muse imports to bare 'muse-motion' resolved by our importmap.
                cleanBody = MUSE_FROM_SPECIFIER_REGEX.replace(cleanBody) { sm ->
                    "${sm.groupValues[1]}${sm.groupValues[2]}muse-motion${sm.groupValues[3]}"
                }
            }
            if (hasBareThree) needsThreeImportMap = true
            if (hasBareMuse) needsMuseImportMap = true
            if (hasBareThree || hasBareMuse) {
                val newAttrs = if (attrs.contains("type=", ignoreCase = true)) {
                    attrs
                } else {
                    "$attrs type=\"module\""
                }
                "<script$newAttrs>$cleanBody</script>"
            } else {
                "<script$attrs>$cleanBody</script>"
            }
        }
        val needsMuseGlobal = (needsMuseGlobalFromRequire || MUSE_USAGE_REGEX.containsMatchIn(rewritten)) &&
            !rewritten.contains("muse-motion.global.js", ignoreCase = true)
        val musePlayerHook = """<script data-aio-shim="muse-hook">(function(){var FILLS={flat:1,halftone:1,hatch:1,cross:1,scribble:1,echo:1,solid:1};var EASES={easein:'in',easeout:'out',easeinout:'inOut','ease-in':'in','ease-out':'out','ease-in-out':'inOut',linear:1,in:1,out:1,inOut:1,snap:1,spring:1,back:1,steps:1};function normEase(v){if(typeof v!=='string')return 'inOut';if(EASES[v]===1)return v;var k=v.toLowerCase();return typeof EASES[k]==='string'?EASES[k]:'inOut';}function normDoc(doc){if(!doc||typeof doc!=='object'||!Array.isArray(doc.scenes))return doc;var scenes=doc.scenes.map(function(s){if(!s||typeof s!=='object'||!Array.isArray(s.layers))return s;var layers=s.layers.map(function(l){if(!l||typeof l!=='object')return l;var o=Object.assign({},l);if(typeof o.turn==='number')o.turn=[0,o.turn];if(typeof o.spin3d==='number')o.spin3d=[0,o.spin3d];if(typeof o.tall==='boolean')o.tall=o.tall?1.45:1;if(o.misprint!==undefined&&!Array.isArray(o.misprint))delete o.misprint;if(typeof o.fill==='string'&&FILLS[o.fill.toLowerCase()])o.fill={type:o.fill.toLowerCase(),color:o.color||'#ffffff'};if(Array.isArray(o.keys)){var last=0;o.keys=o.keys.map(function(k){if(!k||typeof k!=='object')return k;var nk=Object.assign({},k);if(typeof nk.at==='number'){if(nk.at<last)nk.at=last;last=nk.at;}if(nk.ease!==undefined)nk.ease=normEase(nk.ease);return nk;});}if(o.curve!==undefined)o.curve=normEase(o.curve);return o;});return Object.assign({},s,{layers:layers});});return Object.assign({},doc,{scenes:scenes});}function wrap(){if(!window.Muse||window.Muse.__aioWrapped)return;window.Muse.__aioWrapped=true;window.__aioMusePlayers=window.__aioMusePlayers||[];if(typeof window.Muse.validate==='function'){var origV=window.Muse.validate;window.Muse.validate=function(d){return origV.call(this,normDoc(d));};}if(typeof window.Muse.compile==='function'){var origC=window.Muse.compile;window.Muse.compile=function(d,opts){return origC.call(this,normDoc(d),opts);};}if(typeof window.Muse.createPlayer==='function'){var orig=window.Muse.createPlayer;window.Muse.createPlayer=function(el,d,opts){var p=orig.call(this,el,normDoc(d),opts);if(p){window.__aioMusePlayers.push(p);window.__aioMusePlayer=p;try{window.dispatchEvent(new CustomEvent('aio:muse-ready'));}catch(_){}}return p;};}}wrap();document.addEventListener('DOMContentLoaded',wrap);})();</script>"""
        val withMuse = if (needsMuseGlobal) {
            val museTag = """<script src="$MUSE_MOTION_VENDOR_URL"></script>$musePlayerHook"""
            when {
                rewritten.contains("<head", ignoreCase = true) ->
                    replaceFirstLiteral(rewritten, Regex("<head[^>]*>", RegexOption.IGNORE_CASE)) { "${it.value}\n$museTag" }
                rewritten.contains("</head>", ignoreCase = true) ->
                    replaceFirstLiteral(rewritten, Regex("</head>", RegexOption.IGNORE_CASE)) { "$museTag\n</head>" }
                rewritten.contains("<body", ignoreCase = true) ->
                    replaceFirstLiteral(rewritten, Regex("<body\\b", RegexOption.IGNORE_CASE)) { "$museTag\n${it.value}" }
                else -> "$museTag\n$rewritten"
            }
        } else if (rewritten.contains("muse-motion.global.js", ignoreCase = true) && !rewritten.contains("data-aio-shim=\"muse-hook\"")) {
            when {
                rewritten.contains("<script", ignoreCase = true) && rewritten.contains("muse-motion.global.js", ignoreCase = true) ->
                    replaceFirstLiteral(
                        rewritten,
                        Regex("""<script\b[^>]*muse-motion\.global\.js[^>]*>\s*</script>""", RegexOption.IGNORE_CASE)
                    ) { "${it.value}$musePlayerHook" }
                else -> rewritten
            }
        } else {
            rewritten
        }
        if (!needsThreeImportMap && !needsMuseImportMap) {
            return withMuse
        }
        return injectVendorImportMapTag(withMuse, includeThree = needsThreeImportMap, includeMuse = needsMuseImportMap)
    }

    private fun injectVendorImportMapTag(
        rewritten: String,
        includeThree: Boolean,
        includeMuse: Boolean
    ): String {
        val importMapRegex = Regex("""(<script\b[^>]*type\s*=\s*["']importmap["'][^>]*>)([\s\S]*?)(</script>)""", RegexOption.IGNORE_CASE)
        val existingMap = importMapRegex.find(rewritten)
        if (existingMap != null) {
            val merged = runCatching {
                val root = org.json.JSONObject(existingMap.groupValues[2].trim().ifBlank { "{}" })
                val imports = root.optJSONObject("imports") ?: org.json.JSONObject().also { root.put("imports", it) }
                if (includeThree) {
                    if (!imports.has("three")) imports.put("three", THREE_MODULE_VENDOR_URL)
                    if (!imports.has("three/addons/")) imports.put("three/addons/", THREE_ADDONS_VENDOR_URL)
                    if (!imports.has("three/examples/jsm/")) imports.put("three/examples/jsm/", THREE_ADDONS_VENDOR_URL)
                }
                if (includeMuse) {
                    if (!imports.has("muse-motion")) imports.put("muse-motion", MUSE_MOTION_MODULE_VENDOR_URL)
                    if (!imports.has("muse-motion/engine")) imports.put("muse-motion/engine", MUSE_MOTION_MODULE_VENDOR_URL)
                    if (!imports.has("muse-motion/global")) imports.put("muse-motion/global", MUSE_MOTION_MODULE_VENDOR_URL)
                    if (!imports.has("muse-motion/dist/muse-motion.js")) imports.put("muse-motion/dist/muse-motion.js", MUSE_MOTION_MODULE_VENDOR_URL)
                }
                existingMap.groupValues[1] + root.toString().replace("\\/", "/") + existingMap.groupValues[3]
            }.getOrNull()
            if (merged != null) {
                return rewritten.replaceRange(existingMap.range, merged)
            }
            return rewritten
        }
        val entries = buildList {
            if (includeThree) {
                add(""""three":"$THREE_MODULE_VENDOR_URL"""")
                add(""""three/addons/":"$THREE_ADDONS_VENDOR_URL"""")
                add(""""three/examples/jsm/":"$THREE_ADDONS_VENDOR_URL"""")
            }
            if (includeMuse) {
                add(""""muse-motion":"$MUSE_MOTION_MODULE_VENDOR_URL"""")
                add(""""muse-motion/engine":"$MUSE_MOTION_MODULE_VENDOR_URL"""")
                add(""""muse-motion/global":"$MUSE_MOTION_MODULE_VENDOR_URL"""")
                add(""""muse-motion/dist/muse-motion.js":"$MUSE_MOTION_MODULE_VENDOR_URL"""")
            }
        }
        // HTML spec requires <script type="importmap"> to appear BEFORE any <script type="module">!
        val importMapTag = """<script type="importmap">{"imports":{${entries.joinToString(",")}}}</script>"""
        return when {
            rewritten.contains("<head", ignoreCase = true) ->
                replaceFirstLiteral(rewritten, Regex("<head[^>]*>", RegexOption.IGNORE_CASE)) { "${it.value}\n$importMapTag" }
            rewritten.contains("</head>", ignoreCase = true) ->
                replaceFirstLiteral(rewritten, Regex("</head>", RegexOption.IGNORE_CASE)) { "$importMapTag\n</head>" }
            else -> "$importMapTag\n$rewritten"
        }
    }

    private fun replaceFirstLiteral(source: String, regex: Regex, transform: (MatchResult) -> String): String {
        val m = regex.find(source) ?: return source
        return source.replaceRange(m.range, transform(m))
    }

    private fun instrumentHtml(html: String, category: CreationCategory): String {
        var out = html

        // Empty-shell placeholder stays untouched by stage/responsive shims
        if (out.contains("No runnable code was generated yet")) {
            return out
        }

        // If the document has no <head> tag but has <body>, create a <head></head> right before <body>
        // so viewport meta, layout CSS, and the runtime shim remain valid HTML5 without altering <body>.
        if (!out.contains("<head", ignoreCase = true) && out.contains("<body", ignoreCase = true)) {
            out = replaceFirstLiteral(out, Regex("<body\\b", RegexOption.IGNORE_CASE)) { "<head></head>${it.value}" }
        }

        // Ensure viewport meta tag with viewport-fit=cover (handles either attribute order)
        val viewportMetaRe = Regex("""<meta\b[^>]*\bname\s*=\s*["']viewport["'][^>]*>""", RegexOption.IGNORE_CASE)
        val viewportMatch = viewportMetaRe.find(out)
        if (viewportMatch == null) {
            val metaTag = """<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">"""
            out = if (out.contains("<head", ignoreCase = true)) {
                replaceFirstLiteral(out, Regex("<head[^>]*>", RegexOption.IGNORE_CASE)) { "${it.value}$metaTag" }
            } else {
                "$metaTag$out"
            }
        } else if (!viewportMatch.value.contains("viewport-fit=cover", ignoreCase = true)) {
            val updatedTag = replaceFirstLiteral(
                viewportMatch.value,
                Regex("""(\bcontent\s*=\s*["'][^"']*)(["'])""", RegexOption.IGNORE_CASE)
            ) { m -> "${m.groupValues[1]},viewport-fit=cover${m.groupValues[2]}" }
            out = out.replaceRange(viewportMatch.range, updatedTag)
        }

        val lower = out.lowercase()
        val hasCanvas = lower.contains("<canvas")
        val hasMuseMotion = lower.contains("muse-motion") ||
            lower.contains("window.muse") ||
            lower.contains("muse.createplayer") ||
            lower.contains("muse.direct") ||
            lower.contains("muse.drawcanvas") ||
            lower.contains("aio.motionstage")
        val hasAnimatedSvg = lower.contains("<svg") &&
            (lower.contains("<animate") || lower.contains("@keyframes") || lower.contains("requestanimationframe"))
        val sectionCount = Regex("""<section\b|<article\b|<main\b""", RegexOption.IGNORE_CASE).findAll(out).count()
        val hasScrollableStructure = sectionCount >= 2 || lower.contains("<article") || lower.contains("<form") ||
            category in setOf(
                CreationCategory.DOCUMENT,
                CreationCategory.WEBSITE,
                CreationCategory.MINI_APP,
                CreationCategory.PRODUCTION_APP,
                CreationCategory.UTILITY_DASHBOARD,
                CreationCategory.DATA_VISUAL,
                CreationCategory.QUIZ_FORM,
                CreationCategory.PRESENTATION
            )
        // Muse Motion creates <canvas> dynamically at runtime inside <div id="stage">, so treat it as stage even without a static <canvas> tag.
        val isStageRuntime = (hasCanvas || hasMuseMotion || hasAnimatedSvg) &&
            !hasScrollableStructure &&
            (hasMuseMotion || category in setOf(CreationCategory.GAME, CreationCategory.OPEN_WORLD, CreationCategory.SIMULATION, CreationCategory.MOTION_GRAPHIC))

        if (hasMuseMotion && !out.contains("id=\"stage\"", ignoreCase = true) && !out.contains("id='stage'", ignoreCase = true) && !out.contains("id=stage", ignoreCase = true)) {
            if (out.contains("<body", ignoreCase = true)) {
                out = replaceFirstLiteral(out, Regex("<body[^>]*>", RegexOption.IGNORE_CASE)) {
                    "${it.value}\n<div id=\"stage\" style=\"width:100%;height:100%;display:flex;align-items:center;justify-content:center;\"></div>"
                }
            }
        }

        val runtimeMode = if (isStageRuntime) "stage" else "responsive"
        if (!out.contains("data-aio-runtime=", ignoreCase = true)) {
            out = replaceFirstLiteral(out, Regex("<html\\b([^>]*)>", RegexOption.IGNORE_CASE)) { m ->
                "<html${m.groupValues[1]} data-aio-runtime=\"$runtimeMode\">"
            }
        }

        val runtimeCss = if (isStageRuntime) {
            if (hasMuseMotion) {
                """<style data-aio-shim="layout">html, body { margin: 0; padding: 0; width: 100%; height: var(--aio-vh, 100dvh) !important; overflow: hidden; background: #05070E; } body { display: flex; flex-direction: column; align-items: center; justify-content: center; }</style>"""
            } else {
                """<style data-aio-shim="layout">html, body { touch-action: none; margin: 0; padding: 0; width: 100%; height: var(--aio-vh, 100dvh) !important; overflow: hidden; }</style>"""
            }
        } else {
            """<style data-aio-shim="layout">html, body { margin: 0; padding: 0; max-width: 100vw; overflow-x: hidden; overflow-y: auto; }</style>"""
        }

        if (!out.contains("data-aio-shim=\"layout\"")) {
            out = if (out.contains("</head>", ignoreCase = true)) {
                replaceFirstLiteral(out, Regex("</head>", RegexOption.IGNORE_CASE)) { "$runtimeCss</head>" }
            } else {
                "$runtimeCss$out"
            }
        }

        if (!out.contains("__aioDispatchKey")) {
            val shimScript = """
                <script data-aio-shim="runtime">
                (function(){
                  try { var _t='__aio_ls_test'; window.localStorage.setItem(_t,'1'); window.localStorage.removeItem(_t); } catch(e) {}
                  window.__aioDispatchKey = function(type, key, code) {
                    var ev = new KeyboardEvent(type || 'keydown', { key: key || '', code: code || key || '', bubbles: true, cancelable: true });
                    window.dispatchEvent(ev); document.dispatchEvent(ev);
                  };
                  function healLayout() {
                    var vh = (window.visualViewport && window.visualViewport.height) || window.innerHeight || document.documentElement.clientHeight || 0;
                    if (vh > 0) document.documentElement.style.setProperty('--aio-vh', vh + 'px');
                  }
                  window.__aioHealLayout = healLayout;
                  healLayout();
                  window.addEventListener('resize', healLayout);
                })();
                </script>
            """.trimIndent()
            out = when {
                out.contains("</head>", ignoreCase = true) ->
                    replaceFirstLiteral(out, Regex("</head>", RegexOption.IGNORE_CASE)) { "$shimScript</head>" }
                out.contains("</body>", ignoreCase = true) ->
                    replaceFirstLiteral(out, Regex("</body>", RegexOption.IGNORE_CASE)) { "$shimScript</body>" }
                else -> "$out\n$shimScript"
            }
        }
        out = rewriteGeneratedMediaUrlsForWebView(out)
        return out
    }

    private val GENERATED_MEDIA_REF_REGEX = Regex(
        """aio-(?:media|audio)://(?:/[^"'()\s<>]*/)?([A-Za-z0-9._-]+)""",
        RegexOption.IGNORE_CASE
    )

    internal fun rewriteGeneratedMediaUrlsForWebView(html: String): String {
        if (!html.contains("aio-media://", ignoreCase = true) && !html.contains("aio-audio://", ignoreCase = true)) {
            return html
        }
        return GENERATED_MEDIA_REF_REGEX.replace(html) { m ->
            val fileName = m.groupValues[1].trim()
            if (fileName.isBlank()) m.value else "${LEGACY_ORIGIN_BASE_URL}aio-media/$fileName"
        }
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun inferCategory(kindRaw: String, title: String, html: String): CreationCategory {
        val k = kindRaw.trim().lowercase()
        val combined = "$k $title".lowercase()
        val lowerHtml = html.lowercase()
        return when {
            k.contains("open_world") || k.contains("3d") -> CreationCategory.OPEN_WORLD
            k.contains("game") -> CreationCategory.GAME
            k.contains("music") || k.contains("audio") || combined.contains("synth") || combined.contains("music") -> CreationCategory.MUSIC_PLAYER
            k.contains("novel") || k.contains("story") -> CreationCategory.VISUAL_NOVEL
            k.contains("quiz") || combined.contains("quiz") -> CreationCategory.QUIZ_FORM
            k.contains("slide") || k.contains("presentation") -> CreationCategory.PRESENTATION
            k.contains("diagram") -> CreationCategory.DIAGRAM
            k.contains("chart") || k.contains("data") -> CreationCategory.DATA_VISUAL
            k.contains("dashboard") -> CreationCategory.UTILITY_DASHBOARD
            k.contains("sim") -> CreationCategory.SIMULATION
            k.contains("doc") -> CreationCategory.DOCUMENT
            k.contains("site") || k.contains("web") -> CreationCategory.WEBSITE
            k.contains("motion") || k.contains("svg") -> CreationCategory.MOTION_GRAPHIC
            k.isBlank() || k == "auto" -> AioCreationCatalog.inferFromCode(html)
            else -> CreationCategory.MINI_APP
        }
    }
}
