package com.example.engine

/**
 * Represents one source file passed to [ProjectAssetPackager].
 */
data class ProjectFileSpec(
    val path: String,
    val language: String,
    val content: String
)

data class ProjectBundleResult(
    val project: CreationProject,
    val entryPath: String,
    val files: List<ProjectFileSpec>,
    val auditReport: CodeAuditReport = CodeAuditReport(passed = true),
    val bundledCount: Int = files.size
)

/**
 * Lightweight multi-file web asset packager (CSS/JS inlining, path traversal sanitization,
 * module registry injection, dangling asset cleanup, and safe-area CSS).
 */
object ProjectAssetPackager {

    private val MULTI_FILE_BLOCK_REGEX = Regex(
        """```(?:file:([^\s`]+)|([a-zA-Z0-9_+-]*)(?:\s+(?:file|path)=["']?([^\s"'`]+)["']?)?)\s*\n([\s\S]*?)```""",
        RegexOption.IGNORE_CASE
    )
    private val FILE_HEADER_COMMENT_REGEX = Regex(
        """^(?://|/\*|<!--|#)\s*(?:file|path)\s*:\s*([^\s*<>]+)""",
        RegexOption.IGNORE_CASE
    )

    fun inferLanguage(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "html"
            "css" -> "css"
            "js", "mjs", "cjs" -> "js"
            "ts", "tsx" -> "ts"
            "jsx" -> "jsx"
            "kt", "kts" -> "kotlin"
            "java" -> "java"
            "json" -> "json"
            "xml" -> "xml"
            "md" -> "markdown"
            "svg" -> "svg"
            "py" -> "python"
            "sh" -> "shell"
            "yml", "yaml" -> "yaml"
            "aio" -> "aio"
            else -> "text"
        }
    }

    private fun sanitizeRelativePath(raw: String): String? {
        val cleaned = raw.trim().replace('\\', '/').trimStart('/')
        if (cleaned.isBlank() || cleaned.contains('\u0000')) return null
        val segments = cleaned.split('/').filter { it.isNotBlank() && it != "." }
        if (segments.isEmpty() || segments.any { it == ".." }) return null
        return segments.joinToString("/")
    }

    fun extractMultiFileBlocks(markdown: String): List<ProjectFileSpec> {
        if (markdown.isBlank()) return emptyList()
        val found = mutableListOf<ProjectFileSpec>()
        MULTI_FILE_BLOCK_REGEX.findAll(markdown).forEach { m ->
            val colonPath = m.groupValues[1].trim()
            val lang = m.groupValues[2].trim().lowercase()
            val attrPath = m.groupValues[3].trim()
            val body = m.groupValues[4]
            var rawPath = colonPath.ifBlank { attrPath }
            if (rawPath.isBlank()) {
                val firstLine = body.lineSequence().firstOrNull()?.trim().orEmpty()
                rawPath = FILE_HEADER_COMMENT_REGEX.find(firstLine)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            }
            val safePath = sanitizeRelativePath(rawPath)
            if (safePath != null && body.isNotBlank()) {
                found += ProjectFileSpec(
                    path = safePath,
                    language = lang.ifBlank { inferLanguage(safePath) },
                    content = body
                )
            }
        }
        return found
    }

    fun injectSafeAreaCssIfMissing(html: String): String {
        if (html.isBlank() || html.contains("safe-area-inset", ignoreCase = true)) return html
        val safeCss = "<style>:root{--aio-vh:100dvh;}body{padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);}</style>"
        val headClose = Regex("</head>", RegexOption.IGNORE_CASE).find(html)
        return if (headClose != null) {
            html.replaceRange(headClose.range, "$safeCss</head>")
        } else {
            "$safeCss$html"
        }
    }

    private val BARE_THREE_MODULE_REGEX = Regex(
        """(?:import|export)\s*(?:[\w*{}\s,]+\bfrom\s*)?['"]three(?:/(?:addons|examples/jsm)/[^'"]*)?['"]|import\s*\(\s*['"]three(?:/(?:addons|examples/jsm)/[^'"]*)?['"]\s*\)"""
    )
    private val BARE_MUSE_MODULE_REGEX = Regex(
        """(?:import|export)\s*(?:[\w*{}\s,]+\bfrom\s*)?['"](?:https?://[^'"]*muse-motion[^'"]*|\.{0,2}/[^'"]*muse-motion[^'"]*|muse-motion(?:/[^'"]*)?)['"]|import\s*\(\s*['"](?:https?://[^'"]*muse-motion[^'"]*|\.{0,2}/[^'"]*muse-motion[^'"]*|muse-motion(?:/[^'"]*)?)['"]\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val CDN_THREE_MODULE_SPEC_REGEX = Regex(
        """(\bfrom\s*|\bimport\s*\(\s*)(['"])https?://(?:cdn\.jsdelivr\.net|unpkg\.com|esm\.sh|cdn\.skypack\.dev|cdnjs\.cloudflare\.com)/(?:[^'"]*/)?three(?:@[^/'"]+)?(?:/(?:build/three\.module(?:\.min)?\.js|(?:examples/)?jsm/([^'"]+)))?\2""",
        RegexOption.IGNORE_CASE
    )
    private val CDN_MUSE_SPEC_REGEX = Regex(
        """(\bfrom\s*|\bimport\s*\(\s*)(['"])(?:https?://[^'"]*muse-motion[^'"]*|\.{0,2}/[^'"]*muse-motion[^'"]*|muse-motion(?:/[^'"]*)?)\2""",
        RegexOption.IGNORE_CASE
    )
    private val CDN_CLASSIC_THREE_SCRIPT_REGEX = Regex(
        """(<script\b[^>]*\bsrc\s*=\s*)(['"])https?://(?:cdn\.jsdelivr\.net|unpkg\.com|cdnjs\.cloudflare\.com)/(?:[^'"]*/)?three(?:@[^/'"]+)?/build/three(?:\.min)?\.js(?:\?[^'"]*)?\2([^>]*>)""",
        RegexOption.IGNORE_CASE
    )
    private val CDN_MUSE_SCRIPT_REGEX = Regex(
        """(<script\b[^>]*\bsrc\s*=\s*)(['"])[^'"]*muse-motion[^'"]*\2([^>]*>)""",
        RegexOption.IGNORE_CASE
    )

    fun rewriteBareModuleImportsToLocalVendor(html: String): String {
        if (html.isBlank()) return html
        var out = CDN_CLASSIC_THREE_SCRIPT_REGEX.replace(html) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}https://aio.ark.local/vendor/three/three.min.js${m.groupValues[2]}${m.groupValues[3]}"
        }
        out = CDN_MUSE_SCRIPT_REGEX.replace(out) { m ->
            val attrs = "${m.groupValues[1]} ${m.groupValues[3]}".lowercase()
            val target = if (attrs.contains("module")) {
                "https://aio.ark.local/vendor/muse-motion.js"
            } else {
                "https://aio.ark.local/vendor/muse-motion.global.js"
            }
            "${m.groupValues[1]}${m.groupValues[2]}$target${m.groupValues[2]}${m.groupValues[3]}"
        }
        out = CDN_THREE_MODULE_SPEC_REGEX.replace(out) { m ->
            val jsmSubpath = m.groupValues[3]
            val targetSpec = if (jsmSubpath.isNotBlank()) "three/addons/$jsmSubpath" else "three"
            "${m.groupValues[1]}${m.groupValues[2]}$targetSpec${m.groupValues[2]}"
        }
        val needsThree = BARE_THREE_MODULE_REGEX.containsMatchIn(out)
        val hasMuse = BARE_MUSE_MODULE_REGEX.containsMatchIn(out)
        if (hasMuse) {
            out = CDN_MUSE_SPEC_REGEX.replace(out) { m ->
                "${m.groupValues[1]}${m.groupValues[2]}muse-motion${m.groupValues[2]}"
            }
        }
        if (!needsThree && !hasMuse) return out

        val importMapRegex = Regex("""(<script\b[^>]*type\s*=\s*["']importmap["'][^>]*>)([\s\S]*?)(</script>)""", RegexOption.IGNORE_CASE)
        val existingMap = importMapRegex.find(out)
        if (existingMap != null) {
            val merged = runCatching {
                val root = org.json.JSONObject(existingMap.groupValues[2].trim().ifBlank { "{}" })
                val imports = root.optJSONObject("imports") ?: org.json.JSONObject().also { root.put("imports", it) }
                if (needsThree) {
                    if (!imports.has("three")) imports.put("three", "https://aio.ark.local/vendor/three/three.module.min.js")
                    if (!imports.has("three/addons/")) imports.put("three/addons/", "https://aio.ark.local/vendor/three/jsm/")
                    if (!imports.has("three/examples/jsm/")) imports.put("three/examples/jsm/", "https://aio.ark.local/vendor/three/jsm/")
                }
                if (hasMuse) {
                    if (!imports.has("muse-motion")) imports.put("muse-motion", "https://aio.ark.local/vendor/muse-motion.js")
                }
                existingMap.groupValues[1] + root.toString().replace("\\/", "/") + existingMap.groupValues[3]
            }.getOrNull()
            if (merged != null) return out.replaceRange(existingMap.range, merged)
        }

        val entries = buildList {
            if (needsThree) {
                add(""""three":"https://aio.ark.local/vendor/three/three.module.min.js"""")
                add(""""three/addons/":"https://aio.ark.local/vendor/three/jsm/"""")
                add(""""three/examples/jsm/":"https://aio.ark.local/vendor/three/jsm/"""")
            }
            if (hasMuse) {
                add(""""muse-motion":"https://aio.ark.local/vendor/muse-motion.js"""")
            }
        }
        val tag = """<script type="importmap">{"imports":{${entries.joinToString(",")}}}</script>"""
        val headOpen = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(out)
        if (headOpen != null) {
            return out.replaceRange(headOpen.range, "${headOpen.value}\n$tag")
        }
        val firstModule = Regex("<script\\b[^>]*type\\s*=\\s*[\"']module[\"'][^>]*>", RegexOption.IGNORE_CASE).find(out)
        if (firstModule != null) {
            return out.replaceRange(firstModule.range, "$tag\n${firstModule.value}")
        }
        return "$tag\n$out"
    }

    fun bundleSpecs(
        specs: List<ProjectFileSpec>,
        projectTitle: String = "AIO App",
        preferredEntryPath: String? = null
    ): ProjectBundleResult {
        val normalized = specs.mapNotNull { spec ->
            sanitizeRelativePath(spec.path)?.let { spec.copy(path = it) }
        }
        if (normalized.isEmpty()) {
            val safeTitle = projectTitle.ifBlank { "AIO App" }
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            val emptyHtml = """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                <title>$safeTitle</title>
                </head>
                <body>
                <main style="padding:24px;font-family:system-ui,sans-serif">
                <h1>$safeTitle</h1>
                <p>Empty workspace — add project files to build a live bundle.</p>
                </main>
                </body>
                </html>
            """.trimIndent()
            val project = CreationProject(
                category = CreationCategory.MINI_APP,
                title = projectTitle.ifBlank { "AIO App" },
                htmlContent = emptyHtml
            )
            return ProjectBundleResult(
                project = project,
                entryPath = "src/index.html",
                files = emptyList(),
                auditReport = CodeAuditReport(passed = true),
                bundledCount = 0
            )
        }

        val entry = preferredEntryPath?.takeIf { it.isNotBlank() }?.let { pref ->
            normalized.firstOrNull { it.path.equals(pref, ignoreCase = true) }
        } ?: normalized.firstOrNull { it.path.equals("src/index.html", true) }
            ?: normalized.firstOrNull { it.path.endsWith("index.html", true) }
            ?: normalized.firstOrNull { it.language == "html" || it.path.endsWith(".html", true) || it.path.endsWith(".aio", true) }
            ?: normalized.firstOrNull()

        val aioPrebuilt = if (entry != null && entry.path.endsWith(".aio", true)) {
            LegacyHtmlNormalizer.buildLegacyBundle(title = projectTitle, rawCode = entry.content, langHint = "aio")
        } else null
        val htmlBase = when {
            entry == null -> LegacyHtmlNormalizer.ensurePlayableHtml("")
            aioPrebuilt != null -> aioPrebuilt.htmlContent
            entry.path.endsWith(".ts", true) || entry.path.endsWith(".js", true) -> {
                val js = if (entry.path.endsWith(".ts", true)) CodeSyntaxAuditor.transpileTypeScriptToJs(entry.content) else entry.content
                LegacyHtmlNormalizer.ensurePlayableHtml("<script>${js.replace(Regex("</script", RegexOption.IGNORE_CASE), "<\\/script")}</script>")
            }
            else -> inlineAssets(entry, normalized)
        }

        val moduleListJson = normalized.joinToString(",") {
            val escaped = it.path.replace("\\", "\\\\").replace("\"", "\\\"")
            "\"$escaped\""
        }
        val registryScript = """<script data-aio-modules="true">window.__aioProjectModules = [$moduleListJson];</script>"""
        val bodyClose = Regex("</body>", RegexOption.IGNORE_CASE).find(htmlBase)
        val withRegistry = if (bodyClose != null) {
            htmlBase.replaceRange(bodyClose.range, "$registryScript</body>")
        } else {
            "$htmlBase\n$registryScript"
        }

        val baseProject = LegacyHtmlNormalizer.buildLegacyBundle(
            kindRaw = aioPrebuilt?.category?.name ?: "auto",
            title = aioPrebuilt?.title?.ifBlank { projectTitle } ?: projectTitle,
            rawCode = injectSafeAreaCssIfMissing(rewriteBareModuleImportsToLocalVendor(withRegistry)),
            langHint = "html"
        )
        val project = if (aioPrebuilt != null && aioPrebuilt.nativeFiles.isNotEmpty()) {
            baseProject.copy(
                nativeFiles = aioPrebuilt.nativeFiles + baseProject.nativeFiles,
                repairPrompt = aioPrebuilt.repairPrompt ?: baseProject.repairPrompt
            )
        } else baseProject
        val audit = CodeSyntaxAuditor.auditHtmlGame(project.htmlContent)
        return ProjectBundleResult(
            project = project,
            entryPath = entry?.path ?: "src/index.html",
            files = normalized,
            auditReport = audit,
            bundledCount = normalized.size
        )
    }

    private fun inlineAssets(entry: ProjectFileSpec, all: List<ProjectFileSpec>): String {
        val byPath = all.associateBy { it.path.lowercase() }
        var html = entry.content
        html = Regex("""<link\b[^>]*rel=["']stylesheet["'][^>]*href=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
            .replace(html) { m ->
                val rawRef = m.groupValues[1].substringBefore('?').substringBefore('#').trim()
                val isExternal = rawRef.startsWith("http://", true) || rawRef.startsWith("https://", true) || rawRef.startsWith("data:", true)
                val ref = rawRef.removePrefix("./").trimStart('/')
                val css = byPath[ref.lowercase()]?.content
                    ?: all.firstOrNull { it.path.equals(ref, true) || it.path.endsWith("/$ref", ignoreCase = true) }?.content
                when {
                    css != null -> "<style>\n${css.replace(Regex("</style", RegexOption.IGNORE_CASE), "<\\/style")}\n</style>"
                    !isExternal -> "" // strip dangling local stylesheet reference
                    else -> m.value
                }
            }
        html = Regex("""<script(\b[^>]*?)src=["']([^"']+)["']([^>]*)>\s*</script>""", RegexOption.IGNORE_CASE)
            .replace(html) { m ->
                val attrsBefore = m.groupValues[1]
                val rawRef = m.groupValues[2].substringBefore('?').substringBefore('#').trim()
                val attrsAfter = m.groupValues[3]
                val isExternal = rawRef.startsWith("http://", true) || rawRef.startsWith("https://", true) || rawRef.startsWith("data:", true)
                val ref = rawRef.removePrefix("./").trimStart('/')
                val file = byPath[ref.lowercase()]
                    ?: all.firstOrNull { it.path.equals(ref, true) || it.path.endsWith("/$ref", ignoreCase = true) }
                when {
                    file != null -> {
                        val js = (if (file.path.endsWith(".ts", true)) CodeSyntaxAuditor.transpileTypeScriptToJs(file.content) else file.content)
                            .replace(Regex("</script", RegexOption.IGNORE_CASE), "<\\/script")
                        val combinedAttrs = "$attrsBefore $attrsAfter"
                        val isModule = Regex("""\btype\s*=\s*["']module["']""", RegexOption.IGNORE_CASE).containsMatchIn(combinedAttrs)
                        if (isModule) "<script type=\"module\">\n$js\n</script>" else "<script>\n$js\n</script>"
                    }
                    !isExternal -> "" // strip dangling local script reference
                    else -> m.value
                }
            }
        return html
    }
}
