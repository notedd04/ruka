package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.DevFileEntity
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BundledFileSpec(
    val path: String,
    val language: String,
    val content: String
)

data class ArkBundleResult(
    val project: ArkProject,
    val bundledCount: Int,
    val entryPath: String,
    val auditReport: ArkAuditReport
)

/**
 * Multi-file workspace bundler and publishable HTML5/PWA exporter for Ark Studio.
 * Compiles `.ts`, `.js`, `.css`, `.json`, and `.html` workspace files into a single
 * self-contained offline executable HTML bundle with an isolated CommonJS-style module
 * registry (`window.__aioProjectModules`), and exports safely via Android `FileProvider`
 * to avoid Binder's 1 MB `TransactionTooLargeException`.
 */
object ArkProjectBundler {

    private val IMPORT_FROM_REGEX = Regex("""^\s*import\s+(.+?)\s+from\s+['"]([^'"]+)['"]\s*;?\s*$""")
    private val SIDE_IMPORT_REGEX = Regex("""^\s*import\s+['"]([^'"]+)['"]\s*;?\s*$""")
    private val EXPORT_DECL_REGEX = Regex("""^([ \t]*)export\s+(const|let|var|async\s+function|function|class)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val EXPORT_DEFAULT_REGEX = Regex("""^([ \t]*)export\s+default\s+""")
    private val EXPORT_LIST_REGEX = Regex("""^\s*export\s+\{([^}]+)\}\s*;?\s*$""")
    private val FILE_FENCE_REGEX = Regex("""```file:([^\r\n`]+)\r?\n([\s\S]*?)```""")

    fun sanitizeRelativePath(raw: String): String {
        val parts = raw.replace('\\', '/')
            .trim()
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return if (parts.isEmpty()) "src/main.ts" else parts.joinToString("/")
    }

    fun slugify(title: String): String {
        val cleaned = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return cleaned.ifBlank { "ark-game" }.take(48)
    }

    /**
     * Parses multi-file AI builder responses using ` ```file:src/world.ts ` fences.
     */
    fun extractMultiFileBlocks(aiResponse: String): List<BundledFileSpec> {
        val found = linkedMapOf<String, BundledFileSpec>()
        FILE_FENCE_REGEX.findAll(aiResponse).forEach { match ->
            val path = sanitizeRelativePath(match.groupValues[1])
            val content = match.groupValues[2].trimEnd()
            if (content.isBlank()) return@forEach
            val lang = inferLanguage(path)
            found[path] = BundledFileSpec(path = path, language = lang, content = content)
        }
        return found.values.toList()
    }

    fun inferLanguage(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "ts", "tsx" -> "typescript"
        "js", "mjs", "jsx" -> "javascript"
        "html", "htm" -> "html"
        "css" -> "css"
        "json" -> "json"
        "md" -> "markdown"
        else -> "text"
    }

    fun bundleWorkspace(
        files: List<DevFileEntity>,
        projectTitle: String,
        preferredEntryPath: String? = null
    ): ArkBundleResult {
        val specs = files.map {
            BundledFileSpec(
                path = sanitizeRelativePath(it.path),
                language = it.language.ifBlank { inferLanguage(it.path) },
                content = it.content
            )
        }
        return bundleSpecs(specs, projectTitle, preferredEntryPath)
    }

    fun bundleSpecs(
        specs: List<BundledFileSpec>,
        projectTitle: String,
        preferredEntryPath: String? = null
    ): ArkBundleResult {
        if (specs.isEmpty()) {
            val safeEmptyTitle = escapeHtml(projectTitle.ifBlank { "AIO Project" })
            val emptyHtml = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
                  <title>$safeEmptyTitle</title>
                  <style>
                    html, body { margin: 0; width: 100%; height: 100%; background: #0a0d14; color: #e2e8f0; font-family: system-ui, sans-serif; display: grid; place-items: center; text-align: center; padding: 24px; box-sizing: border-box; }
                  </style>
                </head>
                <body><div><strong>$safeEmptyTitle</strong><br />Empty workspace — ready to build.</div></body>
                </html>
            """.trimIndent()
            val emptyProj = ArkProject(
                title = projectTitle.ifBlank { "AIO Project" },
                description = "Empty workspace — no files yet.",
                category = ArkCategory.MINI_APP,
                htmlContent = emptyHtml
            )
            return ArkBundleResult(
                project = emptyProj,
                bundledCount = 0,
                entryPath = "src/index.html",
                auditReport = ArkAuditReport(true, emptyList(), "No workspace files yet.")
            )
        }

        val normalized = specs.map { it.copy(path = sanitizeRelativePath(it.path)) }
        val workspacePaths = normalized.map { it.path }.toSet()

        val cssFiles = normalized.filter { it.path.endsWith(".css", true) }
        val jsonFiles = normalized.filter { it.path.endsWith(".json", true) }
        val codeFiles = normalized.filter {
            it.path.endsWith(".ts", true) || it.path.endsWith(".js", true) || it.path.endsWith(".mjs", true)
        }
        val htmlFiles = normalized.filter { it.path.endsWith(".html", true) || it.path.endsWith(".htm", true) }

        // If user has only HTML (no TS/JS modules), bundle HTML directly with inlined CSS
        if (codeFiles.isEmpty() && htmlFiles.isNotEmpty()) {
            val entryHtml = preferredEntryPath?.let { pref ->
                htmlFiles.firstOrNull { it.path.equals(sanitizeRelativePath(pref), true) }
            } ?: htmlFiles.firstOrNull { it.path.endsWith("index.html", true) } ?: htmlFiles.first()
            val extraCss = if (cssFiles.isNotEmpty()) {
                "<style>\n" + cssFiles.joinToString("\n") { it.content } + "\n</style>"
            } else ""
            val merged = if (extraCss.isNotEmpty() && entryHtml.content.contains("</head>", true)) {
                entryHtml.content.replaceFirst(Regex("</head>", RegexOption.IGNORE_CASE), "$extraCss\n</head>")
            } else entryHtml.content + extraCss
            val safeMerged = injectSafeAreaCssIfMissing(rewriteBareModuleImportsToLocalVendor(merged))
            val proj = ArkEngineBuilder.buildHtmlBundle(
                kindRaw = "game",
                title = projectTitle.ifBlank { entryHtml.path.substringAfterLast('/') },
                subtitle = "HTML5 Game · ${htmlFiles.size + cssFiles.size} file(s)",
                rawCode = safeMerged,
                langHint = "html"
            )
            return ArkBundleResult(
                project = proj,
                bundledCount = 1 + cssFiles.size,
                entryPath = entryHtml.path,
                auditReport = ArkAuditEngine.auditHtmlGame(proj.htmlContent)
            )
        }

        val customHtml = htmlFiles.firstOrNull { it.path.endsWith("index.html", true) }
            ?: htmlFiles.firstOrNull()
        val inlineModuleEntries = if (customHtml != null) {
            extractInlineModulesWithRelativeImports(customHtml.path, customHtml.content)
        } else emptyList()
        val htmlModuleEntryPath = if (preferredEntryPath.isNullOrBlank() && customHtml != null) {
            extractHtmlEntryModulePath(customHtml.path, customHtml.content, codeFiles.map { it.path }.toSet())
        } else null

        val allCodeFiles = codeFiles + inlineModuleEntries.map { it.spec }
        val entry = when {
            !preferredEntryPath.isNullOrBlank() -> selectEntryModule(allCodeFiles, preferredEntryPath)
            htmlModuleEntryPath != null -> allCodeFiles.firstOrNull { it.path.equals(htmlModuleEntryPath, true) }
                ?: selectEntryModule(allCodeFiles, null)
            inlineModuleEntries.isNotEmpty() -> inlineModuleEntries.first().spec
            else -> selectEntryModule(allCodeFiles, null)
        }
        val allIssues = mutableListOf<ArkAuditIssue>()
        val moduleRegistrations = StringBuilder()

        // Register JSON data modules
        for (jf in jsonFiles) {
            val key = jf.path
            val safeJson = jf.content.trim().ifBlank { "{}" }
            moduleRegistrations.append("define(${jsString(key)}, function(require, module, exports) {\n")
            moduleRegistrations.append("  module.exports = ").append(escapeInlineScript(safeJson)).append(";\n")
            moduleRegistrations.append("});\n")
        }

        // Transpile & register TS/JS modules (including inline <script type="module"> blocks)
        val pathIndex = (allCodeFiles.map { it.path } + jsonFiles.map { it.path }).toSet()
        for (cf in allCodeFiles) {
            if (cf.path.endsWith(".ts", true)) {
                val report = ArkAuditEngine.auditTypeScript(cf.content, workspacePaths)
                report.issues.forEach { issue ->
                    allIssues += issue.copy(message = "${cf.path}: ${issue.message}")
                }
            }
            val jsBody = compileModuleToCommonJs(cf.path, cf.content, pathIndex)
            moduleRegistrations.append("define(${jsString(cf.path)}, function(require, module, exports) {\n")
            moduleRegistrations.append(escapeInlineScript(jsBody)).append("\n")
            moduleRegistrations.append("});\n")
        }

        val extraEntryRequires = inlineModuleEntries
            .filter { !it.spec.path.equals(entry.path, true) }
            .joinToString("\n  ") { "require(${jsString(it.spec.path)});" }
        val loaderScript = """
(function() {
  var factories = Object.create(null);
  var cache = Object.create(null);
  function define(id, fn) { factories[id] = fn; }
  function require(id) {
    if (window.__aioModules && window.__aioModules[id]) return window.__aioModules[id];
    if (cache[id]) return cache[id].exports;
    var fn = factories[id];
    if (!fn) throw new Error('Ark Bundler: module not found: ' + id);
    var mod = { exports: {} };
    cache[id] = mod;
    fn(require, mod, mod.exports);
    return mod.exports;
  }
  window.__aioProjectModules = { define: define, require: require, cache: cache };
  $moduleRegistrations
  require(${jsString(entry.path)});
  $extraEntryRequires
})();
        """.trimIndent()

        val cssBlock = cssFiles.joinToString("\n") { "/* ${it.path} */\n${it.content}" }
        val safeTitle = escapeHtml(projectTitle.ifBlank { "Ark Multi-File Game" })
        val finalHtml = if (customHtml != null && customHtml.content.contains("</body>", true)) {
            val cleanedHtml = stripLocalAssetTagsAndInlineModules(
                html = customHtml.content,
                hasCssFiles = cssFiles.isNotEmpty(),
                inlineModules = inlineModuleEntries
            )
            val withCss = if (cssBlock.isNotBlank() && cleanedHtml.contains("</head>", true)) {
                cleanedHtml.replaceFirst(Regex("</head>", RegexOption.IGNORE_CASE), "<style>\n$cssBlock\n</style>\n</head>")
            } else if (cssBlock.isNotBlank()) {
                "<style>\n$cssBlock\n</style>\n$cleanedHtml"
            } else cleanedHtml
            val injected = withCss.replaceFirst(
                Regex("</body>", RegexOption.IGNORE_CASE),
                "<script>\n$loaderScript\n</script>\n</body>"
            )
            val portableInjected = injectSafeAreaCssIfMissing(rewriteBareModuleImportsToLocalVendor(injected))
            ArkEngineBuilder.buildHtmlBundle(
                kindRaw = "open_world",
                title = safeTitle,
                subtitle = "Bundled · ${codeFiles.size + cssFiles.size + jsonFiles.size + 1} files",
                rawCode = portableInjected,
                langHint = "html"
            ).htmlContent
        } else {
            val rawShell = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="theme-color" content="#0B0D12">
<title>$safeTitle</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    width: 100%; height: 100%; overflow: hidden;
    background: #0B0D12; color: #F1F5F9;
    font-family: -apple-system, BlinkMacSystemFont, 'Inter', sans-serif;
    touch-action: none; overscroll-behavior: none;
    user-select: none; -webkit-user-select: none;
  }
  #gameCanvas { display: block; width: 100%; height: 100%; touch-action: none; }
  $cssBlock
</style>
</head>
<body>
<canvas id="gameCanvas"></canvas>
<script>
$loaderScript
</script>
</body>
</html>
            """.trimIndent()
            ArkEngineBuilder.buildHtmlBundle(
                kindRaw = "open_world",
                title = safeTitle,
                subtitle = "Bundled · ${codeFiles.size + cssFiles.size + jsonFiles.size} files",
                rawCode = rawShell,
                langHint = "html"
            ).htmlContent
        }

        val errCount = allIssues.count { it.severity == AuditSeverity.ERROR }
        val warnCount = allIssues.count { it.severity == AuditSeverity.WARNING }
        val report = ArkAuditReport(
            passed = errCount == 0,
            issues = allIssues,
            summary = when {
                allIssues.isEmpty() -> "Bundled ${codeFiles.size} module(s) · 0 issues"
                errCount == 0 -> "Bundled ${codeFiles.size} module(s) · $warnCount warning(s)"
                else -> "Bundled with $errCount error(s), $warnCount warning(s)"
            }
        )
        return ArkBundleResult(
            project = ArkProject(
                title = projectTitle.ifBlank { "Ark Multi-File Game" },
                description = "Multi-file build (${codeFiles.size} modules) · entry: ${entry.path}",
                category = ArkCategory.OPEN_WORLD,
                htmlContent = finalHtml
            ),
            bundledCount = codeFiles.size + cssFiles.size + jsonFiles.size,
            entryPath = entry.path,
            auditReport = report
        )
    }

    private fun selectEntryModule(codeFiles: List<BundledFileSpec>, preferred: String?): BundledFileSpec {
        if (!preferred.isNullOrBlank()) {
            val clean = sanitizeRelativePath(preferred)
            codeFiles.firstOrNull { it.path.equals(clean, true) }?.let { return it }
        }
        val candidates = listOf("src/main.ts", "main.ts", "src/index.ts", "index.ts", "src/game.ts", "game.ts", "src/main.js", "main.js")
        for (c in candidates) {
            codeFiles.firstOrNull { it.path.equals(c, true) }?.let { return it }
        }
        codeFiles.firstOrNull { it.content.contains("createStage(") || it.content.contains("loop(") }?.let { return it }
        return codeFiles.first()
    }

    private data class InlineModuleEntry(
        val spec: BundledFileSpec,
        val rawTag: String
    )

    private val LOCAL_CSS_LINK_REGEX = Regex(
        """<link\b[^>]*\bhref\s*=\s*["']((?!https?://|//|data:)[^"']+\.css(?:\?[^"']*)?)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val LOCAL_SCRIPT_SRC_REGEX = Regex(
        """<script\b[^>]*\bsrc\s*=\s*["']((?!https?://|//|data:)[^"']+\.(?:m?js|ts)(?:\?[^"']*)?)["'][^>]*>\s*</script>""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_MODULE_SCRIPT_REGEX = Regex(
        """<script\b[^>]*\btype\s*=\s*["']module["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val RELATIVE_ES_IMPORT_REGEX = Regex(
        """\bimport\s+(?:[\s\S]*?\s+from\s+)?["'](\.{1,2}/[^"']+)["']"""
    )

    private fun isExternalUrl(ref: String): Boolean {
        val clean = ref.trim()
        return clean.startsWith("http://", true) ||
            clean.startsWith("https://", true) ||
            clean.startsWith("//") ||
            clean.startsWith("data:", true)
    }

    private fun extractHtmlEntryModulePath(htmlPath: String, html: String, codePaths: Set<String>): String? {
        LOCAL_SCRIPT_SRC_REGEX.findAll(html).forEach { m ->
            val src = m.groupValues[1].substringBefore('?').substringBefore('#').trim()
            if (!isExternalUrl(src)) {
                resolveRelativeImport(htmlPath, src, codePaths)?.let { return it }
            }
        }
        return null
    }

    private fun extractInlineModulesWithRelativeImports(htmlPath: String, html: String): List<InlineModuleEntry> {
        val baseDir = htmlPath.substringBeforeLast('/', "")
        val results = mutableListOf<InlineModuleEntry>()
        var idx = 0
        INLINE_MODULE_SCRIPT_REGEX.findAll(html).forEach { m ->
            val openTag = m.value.substringBefore('>')
            if (openTag.contains("src=", ignoreCase = true)) return@forEach
            val body = m.groupValues[1].trim()
            if (body.isNotEmpty() && RELATIVE_ES_IMPORT_REGEX.containsMatchIn(body)) {
                val syntheticPath = if (baseDir.isBlank()) "__inline_entry_$idx.js" else "$baseDir/__inline_entry_$idx.js"
                results += InlineModuleEntry(
                    spec = BundledFileSpec(path = syntheticPath, language = "javascript", content = body),
                    rawTag = m.value
                )
                idx++
            }
        }
        return results
    }

    private fun stripLocalAssetTagsAndInlineModules(
        html: String,
        hasCssFiles: Boolean,
        inlineModules: List<InlineModuleEntry>
    ): String {
        var out = html
        if (hasCssFiles) {
            out = LOCAL_CSS_LINK_REGEX.replace(out) { m ->
                val href = m.groupValues[1]
                if (isExternalUrl(href)) m.value else ""
            }
        }
        out = LOCAL_SCRIPT_SRC_REGEX.replace(out) { m ->
            val src = m.groupValues[1]
            if (isExternalUrl(src)) m.value else ""
        }
        inlineModules.forEach { entry ->
            out = out.replace(entry.rawTag, "")
        }
        return out
    }

    private fun compileModuleToCommonJs(
        currentPath: String,
        source: String,
        allPaths: Set<String>
    ): String {
        val preTranspiled = if (currentPath.endsWith(".ts", true)) {
            ArkAuditEngine.transpileTypeScriptToJs(source, preserveModuleBindings = true)
        } else {
            source.replace("\r\n", "\n")
        }

        val exportedNames = linkedSetOf<String>()
        val outLines = ArrayList<String>()

        for (rawLine in preTranspiled.lines()) {
            val sideMatch = SIDE_IMPORT_REGEX.find(rawLine)
            if (sideMatch != null) {
                val spec = sideMatch.groupValues[1].trim()
                val resolved = resolveRelativeImport(currentPath, spec, allPaths)
                if (resolved != null) outLines += "require(${jsString(resolved)});"
                continue
            }

            val impMatch = IMPORT_FROM_REGEX.find(rawLine)
            if (impMatch != null) {
                val clause = impMatch.groupValues[1].trim()
                val spec = impMatch.groupValues[2].trim()
                if (clause.startsWith("type ")) continue
                val targetId = if (spec.startsWith("@aio/")) spec else resolveRelativeImport(currentPath, spec, allPaths)
                if (targetId == null) {
                    outLines += "// unresolved import: $spec"
                    continue
                }
                outLines += emitRequireBinding(clause, targetId)
                continue
            }

            val listExport = EXPORT_LIST_REGEX.find(rawLine)
            if (listExport != null) {
                val items = listExport.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("type ") }
                items.forEach { item ->
                    if (item.contains(" as ")) {
                        val parts = item.split(Regex("\\s+as\\s+"), limit = 2)
                        outLines += "exports.${parts[1].trim()} = ${parts[0].trim()};"
                    } else {
                        outLines += "exports.$item = $item;"
                    }
                }
                continue
            }

            val defMatch = EXPORT_DEFAULT_REGEX.find(rawLine)
            if (defMatch != null) {
                val indent = defMatch.groupValues[1]
                val rest = rawLine.substring(defMatch.value.length)
                outLines += "${indent}exports.default = $rest"
                continue
            }

            val declMatch = EXPORT_DECL_REGEX.find(rawLine)
            if (declMatch != null) {
                val indent = declMatch.groupValues[1]
                val kw = declMatch.groupValues[2]
                val name = declMatch.groupValues[3]
                val rest = rawLine.substring(declMatch.range.last + 1)
                exportedNames += name
                outLines += "$indent$kw $name$rest"
                continue
            }

            outLines += rawLine
        }

        exportedNames.forEach { name ->
            outLines += "exports.$name = $name;"
        }
        return outLines.joinToString("\n")
    }

    private fun emitRequireBinding(clause: String, targetId: String): String {
        val req = "require(${jsString(targetId)})"
        if (clause.startsWith("{") && clause.endsWith("}")) {
            val items = clause.removePrefix("{").removeSuffix("}")
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("type ") }
                .map { spec ->
                    if (spec.contains(" as ")) {
                        val parts = spec.split(Regex("\\s+as\\s+"), limit = 2)
                        "${parts[0].trim()}: ${parts[1].trim()}"
                    } else spec
                }
            return if (items.isEmpty()) "" else "const { ${items.joinToString(", ")} } = $req;"
        }
        if (clause.startsWith("* as ")) {
            return "const ${clause.removePrefix("* as ").trim()} = $req;"
        }
        if (clause.contains('{')) {
            val defName = clause.substringBefore(',').trim()
            val named = clause.substringAfter(',').trim()
            val tmp = "__mod_${defName}"
            return "const $tmp = $req; const $defName = $tmp.default || $tmp; " +
                emitRequireBinding(named, targetId)
        }
        return "const $clause = ($req.default !== undefined ? $req.default : $req);"
    }

    private fun resolveRelativeImport(fromPath: String, specifier: String, allPaths: Set<String>): String? {
        if (!specifier.startsWith("./") && !specifier.startsWith("../")) {
            return allPaths.firstOrNull { it.equals(specifier, true) }
        }
        val baseParts = fromPath.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }.toMutableList()
        specifier.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (baseParts.isNotEmpty()) baseParts.removeAt(baseParts.lastIndex)
                else -> baseParts.add(part)
            }
        }
        val joined = baseParts.joinToString("/")
        val candidates = listOf(
            joined,
            "$joined.ts",
            "$joined.js",
            "$joined.mjs",
            "$joined.json",
            "$joined/index.ts",
            "$joined/index.js"
        )
        return candidates.firstNotNullOfOrNull { cand ->
            allPaths.firstOrNull { it.equals(cand, ignoreCase = true) }
        }
    }

    fun rewriteBareModuleImportsToLocalVendor(html: String): String {
        if (html.isBlank()) return html
        var out = html
            // Rewrite Three.js CDN URLs in <script src> or ESM imports/importmaps to bundled offline vendor assets
            .replace(
                Regex("""https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh|cdnjs\.cloudflare\.com/ajax/libs)/three(?:@[^/'"\s]+)?/(?:build/)?three\.(?:module\.)?(?:min\.)?js(?:\?[^'"\s]*)?"""),
                "https://aio.ark.local/vendor/three/three.module.min.js"
            )
            .replace(
                Regex("""https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh)/three(?:@[^/'"\s]+)?/(?:examples/jsm|jsm)/([^'"\s?]+)(?:\?[^'"\s]*)?"""),
                "https://aio.ark.local/vendor/three/jsm/$1"
            )
            .replace(
                Regex("""https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh)/three(?:@[^/'"\s]+)?/?(?=["'])"""),
                "https://aio.ark.local/vendor/three/three.module.min.js"
            )
        out = ArkEngineBuilder.normalizeScriptsAndImports(out)
        return out
    }

    fun rewriteLocalVendorToCdnForExport(html: String): String {
        if (html.isBlank()) return html
        return html
            .replace(
                "https://aio.ark.local/vendor/three/three.module.min.js",
                "https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.module.min.js"
            )
            .replace(
                "https://aio.ark.local/vendor/three/three.min.js",
                "https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.min.js"
            )
            .replace(
                "https://aio.ark.local/vendor/three/jsm/",
                "https://cdn.jsdelivr.net/npm/three@0.170.0/examples/jsm/"
            )
            .replace(
                "https://aio.ark.local/vendor/three/",
                "https://cdn.jsdelivr.net/npm/three@0.170.0/"
            )
    }

    fun injectSafeAreaCssIfMissing(html: String): String {
        if (html.isBlank()) return html
        var out = html
        if (!out.contains("viewport-fit=cover", ignoreCase = true)) {
            out = if (Regex("""<meta[^>]*name\s*=\s*["']viewport["'][^>]*>""", RegexOption.IGNORE_CASE).containsMatchIn(out)) {
                val viewportRegex = Regex(
                    """(<meta[^>]*name\s*=\s*["']viewport["'][^>]*content\s*=\s*["'])([^"']*)(["'][^>]*>)""",
                    RegexOption.IGNORE_CASE
                )
                viewportRegex.find(out)?.let { m ->
                    val content = m.groupValues[2]
                    val nextContent = if (content.contains("viewport-fit", true)) content else "$content, viewport-fit=cover"
                    out.replaceRange(m.range, "${m.groupValues[1]}$nextContent${m.groupValues[3]}")
                } ?: out
            } else if (out.contains("</head>", ignoreCase = true)) {
                out.replaceFirst(
                    Regex("</head>", RegexOption.IGNORE_CASE),
                    "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, viewport-fit=cover\">\n</head>"
                )
            } else {
                "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, viewport-fit=cover\">\n$out"
            }
        }
        if (out.contains("data-aio-runtime=\"safe-area\"", ignoreCase = true)) {
            return out
        }
        val safeCss = """
            <style data-aio-runtime="safe-area">
              :root {
                --aio-safe-top: env(safe-area-inset-top, 0px);
                --aio-safe-bottom: env(safe-area-inset-bottom, 0px);
              }
              .hud, .hud-bar, .top-bar, header.sticky, nav.sticky {
                padding-top: max(8px, env(safe-area-inset-top, 0px), var(--aio-safe-top, 0px));
              }
            </style>
        """.trimIndent()
        return when {
            out.contains("</head>", ignoreCase = true) ->
                out.replaceFirst(Regex("</head>", RegexOption.IGNORE_CASE), "$safeCss\n</head>")
            out.contains("<body", ignoreCase = true) ->
                out.replaceFirst(Regex("<body", RegexOption.IGNORE_CASE), "<head>$safeCss</head>\n<body")
            else -> "$safeCss\n$out"
        }
    }

    fun exportStandaloneHtml(context: Context, title: String, htmlContent: String): Result<Uri> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(dir, "${slugify(title)}.html")
        val portableHtml = rewriteLocalVendorToCdnForExport(htmlContent)
        outFile.writeText(portableHtml, Charsets.UTF_8)
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    }

    fun exportPublishableZip(
        context: Context,
        title: String,
        files: List<DevFileEntity>,
        bundledHtml: String
    ): Result<Uri> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val slug = slugify(title)
        val zipFile = File(dir, "$slug-web-release.zip")
        val portableHtml = rewriteLocalVendorToCdnForExport(bundledHtml)
        val manifestJson = """
{
  "name": ${jsString(title.ifBlank { "AIO App" })},
  "short_name": ${jsString(title.take(16).ifBlank { "AIOApp" })},
  "start_url": "./index.html",
  "display": "fullscreen",
  "orientation": "any",
  "background_color": "#0B0D12",
  "theme_color": "#0B0D12"
}
        """.trimIndent()
        val readme = """
$title — Publishable Web / PWA Build
Exported from AIO Mobile · AIO Create

How to publish:
1. Double-click `index.html` to play offline in any desktop or mobile browser.
2. Upload this ZIP folder directly to itch.io (check "This file will be played in the browser"), Netlify Drop, Vercel, Cloudflare Pages, or GitHub Pages.
3. Wrap with Capacitor / Trusted Web Activity (TWA) to ship on Android or iOS stores.

Raw workspace source files are included under `source/` for editing anywhere.
        """.trimIndent()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            fun putText(entryName: String, text: String) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putText("index.html", portableHtml)
            putText("manifest.webmanifest", manifestJson)
            putText("README.txt", readme)
            files.forEach { f ->
                val safePath = sanitizeRelativePath(f.path)
                putText("source/$safePath", f.content)
            }
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
    }

    fun shareExportedUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String, subject: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }

    private fun jsString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\""

    private fun escapeInlineScript(js: String): String =
        js.replace("</script>", "<\\/script>", ignoreCase = true)

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
