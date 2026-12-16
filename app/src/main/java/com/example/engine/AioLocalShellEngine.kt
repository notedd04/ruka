package com.example.engine

import com.example.data.local.AioDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ShellExecOutput(
    val exitCode: Int,
    val output: String,
    val summary: String
)

/**
 * Deterministic, fast, zero-cost local sandbox shell (`shell(cmd)`) scoped strictly to a
 * project's `/work/<slug>/` workspace. Never escapes project root and never calls external binaries.
 */
class AioLocalShellEngine(
    private val vfs: AioSandboxVfs,
    private val db: AioDatabase,
    private val fileCache: ProjectFileCacheRepository,
    private val patchEngine: AioPatchEngine
) {
    companion object {
        private const val MAX_OUTPUT_CHARS = 5_800
        private const val MAX_SLICE_LINES = 250
    }

    suspend fun execute(
        projectId: String,
        rawCommand: String
    ): ShellExecOutput = withContext(Dispatchers.IO) {
        val cmdTrimmed = rawCommand.trim()
        if (cmdTrimmed.isBlank()) {
            return@withContext ShellExecOutput(1, "shell: empty command", "Empty shell command")
        }

        val projectDir = vfs.projectDir(projectId)
        vfs.ensureProjectWorkspace(projectId)

        // Hydrate any cached source files into VFS src/ if VFS src is empty
        hydrateCachedFilesIfMissing(projectId, projectDir)

        val chain = splitCommandChain(cmdTrimmed)
        val outputs = mutableListOf<String>()
        var lastExit = 0
        for ((idx, single) in chain.withIndex()) {
            val res = executeSinglePipedCommand(projectId, projectDir, single)
            if (res.output.isNotBlank()) outputs += res.output
            lastExit = res.exitCode
            if (res.exitCode != 0 && idx < chain.lastIndex) {
                break
            }
        }
        val combined = outputs.joinToString("\n").take(MAX_OUTPUT_CHARS).ifBlank { "(exit $lastExit)" }
        ShellExecOutput(
            exitCode = lastExit,
            output = combined,
            summary = if (lastExit == 0) "shell ok: ${cmdTrimmed.take(48)}" else "shell exit=$lastExit: ${cmdTrimmed.take(48)}"
        )
    }

    private suspend fun hydrateCachedFilesIfMissing(projectId: String, projectDir: File) {
        val cached = runCatching { db.fileCacheDao().listByProject(projectId) }.getOrDefault(emptyList())
        cached.forEach { entry ->
            val rel = vfs.normalizeToVfsRelativePath(entry.path, RepoMapBuilder.inferLanguage(entry.path, entry.content))
            val target = vfs.resolveSafePath(projectDir, rel) ?: return@forEach
            if (!target.exists()) {
                target.parentFile?.mkdirs()
                target.writeText(entry.content)
            }
        }
    }

    private suspend fun executeSinglePipedCommand(
        projectId: String,
        projectDir: File,
        rawCmd: String
    ): ShellExecOutput {
        val segments = rawCmd.split('|').map { it.trim() }.filter { it.isNotBlank() }
        if (segments.isEmpty()) return ShellExecOutput(1, "shell: empty segment", "Empty command")
        var current = executeBaseCommand(projectId, projectDir, segments.first())
        for (pipeSeg in segments.drop(1)) {
            if (current.exitCode != 0) break
            current = applyPipeFilter(current.output, pipeSeg)
        }
        return current
    }

    private fun applyPipeFilter(input: String, pipeSeg: String): ShellExecOutput {
        val tokens = tokenizeArgs(pipeSeg)
        val cmd = tokens.firstOrNull()?.lowercase() ?: return ShellExecOutput(0, input, "noop pipe")
        val lines = input.lines()
        return when (cmd) {
            "head" -> {
                val n = parseLineCountFlag(tokens, 20)
                ShellExecOutput(0, lines.take(n).joinToString("\n"), "head -$n")
            }
            "tail" -> {
                val n = parseLineCountFlag(tokens, 20)
                ShellExecOutput(0, lines.takeLast(n).joinToString("\n"), "tail -$n")
            }
            "wc" -> {
                val lc = if (input.isEmpty()) 0 else lines.size
                val cc = input.length
                val text = if ("-l" in tokens) "$lc lines" else "$lc lines, $cc chars"
                ShellExecOutput(0, text, text)
            }
            "grep", "rg" -> {
                val ignoreCase = "-i" in tokens
                val pattern = tokens.drop(1).firstOrNull { !it.startsWith("-") }.orEmpty()
                if (pattern.isBlank()) {
                    ShellExecOutput(1, "grep: missing pattern", "missing pattern")
                } else {
                    val matched = lines.filter { it.contains(pattern, ignoreCase = ignoreCase) }
                    ShellExecOutput(0, matched.joinToString("\n"), "grep ${matched.size} line(s)")
                }
            }
            else -> ShellExecOutput(1, "Unsupported pipe stage '$cmd'. Allowed pipes: head, tail, grep, wc.", "unsupported pipe")
        }
    }

    private suspend fun executeBaseCommand(
        projectId: String,
        projectDir: File,
        rawCmd: String
    ): ShellExecOutput {
        val tokens = tokenizeArgs(rawCmd)
        if (tokens.isEmpty()) return ShellExecOutput(1, "empty command", "empty")
        val cmd = tokens[0].lowercase()
        val args = tokens.drop(1)

        return when (cmd) {
            "pwd" -> ShellExecOutput(0, "/work/${projectDir.name}", "pwd")

            "ls" -> {
                val showHidden = args.any { it.startsWith("-") && ('a' in it || 'l' in it) }
                val targetArg = args.firstOrNull { !it.startsWith("-") } ?: "."
                val target = resolveSandboxTarget(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "ls: invalid or escaped path '$targetArg'", "invalid path")
                if (!target.exists()) {
                    return ShellExecOutput(1, "ls: cannot access '$targetArg': No such file or directory", "not found")
                }
                if (target.isFile) {
                    return ShellExecOutput(0, "${target.name} (${target.length()}B)", "ls file")
                }
                val children = (target.listFiles()?.toList().orEmpty())
                    .filter { showHidden || !it.name.startsWith(".") }
                    .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
                val listing = if (children.isEmpty()) {
                    "(empty directory)"
                } else {
                    children.joinToString("\n") { f ->
                        if (f.isDirectory) "${f.name}/" else "${f.name} (${f.length()}B)"
                    }
                }
                ShellExecOutput(0, listing, "ls ${children.size} items")
            }

            "tree" -> {
                val maxDepth = args.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull()?.coerceIn(1, 5) ?: 3
                val out = buildString {
                    append("/work/").append(projectDir.name).append("/\n")
                    appendTree(projectDir, "", depth = 0, maxDepth = maxDepth, out = this)
                }.trimEnd()
                ShellExecOutput(0, out, "tree")
            }

            "cat" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "cat: missing file operand", "missing path")
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "cat: '$targetArg': No such file in sandbox", "not found")
                val lines = target.readText().replace("\r\n", "\n").lines()
                val shown = lines.take(MAX_SLICE_LINES)
                val body = buildString {
                    shown.forEachIndexed { idx, line ->
                        append(idx + 1).append(" | ").append(line).append('\n')
                    }
                    if (lines.size > MAX_SLICE_LINES) {
                        append("[Truncated at L$MAX_SLICE_LINES of ${lines.size}. Use `sed -n '${MAX_SLICE_LINES + 1},${minOf(lines.size, MAX_SLICE_LINES + 200)}p' $targetArg`]")
                    }
                }
                ShellExecOutput(0, body.trimEnd(), "cat $targetArg")
            }

            "head", "tail" -> {
                val n = parseLineCountFlag(args, 40).coerceIn(1, MAX_SLICE_LINES)
                val targetArg = args.lastOrNull { !it.startsWith("-") && it.toIntOrNull() == null }
                    ?: return ShellExecOutput(1, "$cmd: missing file operand", "missing path")
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "$cmd: '$targetArg': No such file", "not found")
                val lines = target.readText().replace("\r\n", "\n").lines()
                val startIdx = if (cmd == "head") 0 else (lines.size - n).coerceAtLeast(0)
                val endIdx = if (cmd == "head") minOf(n, lines.size) else lines.size
                val out = buildString {
                    for (i in startIdx until endIdx) {
                        append(i + 1).append(" | ").append(lines[i]).append('\n')
                    }
                }
                ShellExecOutput(0, out.trimEnd(), "$cmd $targetArg")
            }

            "sed" -> {
                val expr = args.firstOrNull { it.endsWith("p") && it.contains(",") }
                    ?: return ShellExecOutput(1, "sed: only bounded line slices like `sed -n '1,120p' file` are supported", "invalid sed")
                val targetArg = args.lastOrNull { !it.startsWith("-") && !it.endsWith("p") }
                    ?: return ShellExecOutput(1, "sed: missing file path", "missing path")
                val parts = expr.removeSuffix("p").split(',')
                val startLine = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceAtLeast(1)
                    ?: return ShellExecOutput(1, "sed: invalid start line", "invalid sed")
                val endLine = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceAtLeast(startLine)
                    ?: startLine
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "sed: '$targetArg': No such file", "not found")
                val lines = target.readText().replace("\r\n", "\n").lines()
                val clampedEnd = minOf(endLine, startLine + MAX_SLICE_LINES - 1, lines.size)
                val out = buildString {
                    for (ln in startLine..clampedEnd) {
                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                    }
                    append("[L$startLine-$clampedEnd of ${lines.size}]")
                }
                ShellExecOutput(0, out.trimEnd(), "sed L$startLine-$clampedEnd")
            }

            "wc" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "wc: missing file operand", "missing path")
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "wc: '$targetArg': No such file", "not found")
                val text = target.readText()
                val lines = text.replace("\r\n", "\n").lines().size
                val bytes = text.toByteArray(Charsets.UTF_8).size
                ShellExecOutput(0, "$lines lines, $bytes bytes ($targetArg)", "wc $targetArg")
            }

            "stat" -> {
                val targetArg = args.firstOrNull()
                    ?: return ShellExecOutput(1, "stat: missing file operand", "missing path")
                val target = resolveSandboxTarget(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "stat: invalid path", "invalid path")
                if (!target.exists()) return ShellExecOutput(1, "stat: '$targetArg': No such file", "not found")
                val rel = target.relativeTo(projectDir).path.ifBlank { "." }
                val hash = if (target.isFile) ProjectFileCacheRepository.sha256Hex(target.readText()).take(12) else "-"
                ShellExecOutput(0, "path=$rel type=${if (target.isDirectory) "dir" else "file"} bytes=${target.length()} sha256=$hash", "stat $rel")
            }

            "find" -> {
                val nameGlob = args.windowed(2, 1).firstOrNull { it[0] == "-name" }?.getOrNull(1)
                val regex = nameGlob?.let {
                    Regex("^" + Regex.escape(it).replace("\\*", ".*").replace("\\?", ".") + "$", RegexOption.IGNORE_CASE)
                }
                val found = projectDir.walkTopDown()
                    .filter { it != projectDir && !it.path.contains("${File.separator}.history") }
                    .filter { regex == null || regex.matches(it.name) }
                    .map { it.relativeTo(projectDir).path }
                    .sorted()
                    .take(80)
                    .toList()
                ShellExecOutput(0, found.joinToString("\n").ifBlank { "(no matches)" }, "find ${found.size}")
            }

            "grep", "rg" -> {
                val ignoreCase = "-i" in args
                val positional = args.filter { !it.startsWith("-") }
                val pattern = positional.firstOrNull()
                    ?: return ShellExecOutput(1, "$cmd: missing search pattern", "missing pattern")
                val scopeArg = positional.getOrNull(1)
                val files = if (scopeArg != null) {
                    val f = resolveSandboxFile(projectId, projectDir, scopeArg)
                        ?: return ShellExecOutput(1, "$cmd: '$scopeArg': No such file", "not found")
                    listOf(f)
                } else {
                    projectDir.walkTopDown()
                        .filter { it.isFile && !it.path.contains("${File.separator}.history") && it.length() < 600_000L }
                        .toList()
                }
                val hits = mutableListOf<String>()
                for (f in files) {
                    val rel = f.relativeTo(projectDir).path
                    val lines = runCatching { f.readText().replace("\r\n", "\n").lines() }.getOrDefault(emptyList())
                    lines.forEachIndexed { idx, line ->
                        if (line.contains(pattern, ignoreCase = ignoreCase) && hits.size < 80) {
                            hits += "$rel:${idx + 1}:${line.trim().take(160)}"
                        }
                    }
                }
                val body = if (hits.isEmpty()) "(no matches for '$pattern')" else hits.joinToString("\n")
                ShellExecOutput(0, body, "$cmd ${hits.size} hit(s)")
            }

            "mkdir" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "mkdir: missing directory name", "missing path")
                val target = resolveSandboxTarget(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "mkdir: invalid path '$targetArg'", "invalid path")
                target.mkdirs()
                ShellExecOutput(0, "created ${target.relativeTo(projectDir).path}/", "mkdir $targetArg")
            }

            "git" -> executeGitSubcommand(projectId, projectDir, args)

            "aio" -> executeAioSubcommand(projectId, projectDir, args)

            else -> ShellExecOutput(
                1,
                "shell: command '$cmd' is not available. Supported: pwd, ls, tree, cat, head, tail, sed -n, wc, stat, find, grep, rg, mkdir, git (status/diff/log), aio (ls/tree/map/plan/spec/roadmap/history/rollback/check).",
                "unsupported command"
            )
        }
    }

    private suspend fun executeGitSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "status"
        return when (sub) {
            "status" -> {
                val manifest = vfs.readManifest(projectId)
                val historyCount = vfs.listHistory(projectId, 50).size
                val fileCount = projectDir.walkTopDown().count { it.isFile && !it.path.contains(".history") }
                ShellExecOutput(
                    0,
                    "project=${manifest?.slug ?: projectDir.name} rev=v${manifest?.currentRevision ?: 1} patches=${manifest?.patchCount ?: 0} files=$fileCount snapshots=$historyCount entry=${manifest?.entryPath ?: "src/index.html"}",
                    "git status"
                )
            }
            "diff" -> {
                val recent = db.patchJournalDao().listRecentForProject(projectId, 3)
                val out = if (recent.isEmpty()) "(no recorded patches yet)" else {
                    recent.joinToString("\n\n") { rec ->
                        "# ${rec.filePath} (${rec.oldHash.take(8)} -> ${rec.newHash.take(8)}) ${rec.reason.orEmpty()}\n${rec.unifiedDiff}"
                    }
                }
                ShellExecOutput(0, out, "git diff")
            }
            "log" -> {
                val n = parseLineCountFlag(args.drop(1), 8).coerceIn(1, 20)
                val recent = db.patchJournalDao().listRecentForProject(projectId, n)
                val out = if (recent.isEmpty()) "(no commits yet)" else {
                    recent.joinToString("\n") { rec ->
                        "${rec.newHash.take(8)} [${if (rec.syntaxOk) "PASS" else "ROLLBACK"}] ${rec.filePath} — ${rec.reason ?: "patch"}"
                    }
                }
                ShellExecOutput(0, out, "git log")
            }
            else -> ShellExecOutput(1, "git: supported subcommands are status, diff, log", "git error")
        }
    }

    private suspend fun executeAioSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "ls"
        return when (sub) {
            "ls", "tree" -> executeBaseCommand(projectId, projectDir, sub)
            "map" -> {
                val files = fileCache.listProjectFiles(projectId)
                val rendered = RepoMapBuilder.renderRepoMap(files, tokenBudget = 1200)
                ShellExecOutput(0, rendered, "aio map")
            }
            "plan", "spec", "roadmap", "walkthrough" -> {
                val fileName = when (sub) {
                    "plan" -> "PLAN.md"
                    "spec" -> "spec.md"
                    "roadmap" -> "ROADMAP.md"
                    else -> "WALKTHROUGH.md"
                }
                val f = File(projectDir, fileName)
                ShellExecOutput(0, if (f.exists()) f.readText() else "($fileName not written yet)", "aio $sub")
            }
            "history" -> {
                val items = vfs.listHistory(projectId, 15)
                val body = if (items.isEmpty()) "(no snapshots in .history/)" else {
                    items.joinToString("\n") { s ->
                        "${s.id} | ${s.relativePath} | hash=${s.contentHash.take(8)} | ${s.reason}"
                    }
                }
                ShellExecOutput(0, body, "aio history")
            }
            "rollback" -> {
                val snapId = args.getOrNull(1).orEmpty().ifBlank { "latest" }
                val restored = vfs.readSnapshotContent(projectId, snapId)
                    ?: return ShellExecOutput(1, "aio rollback: snapshot '$snapId' not found", "rollback failed")
                val (rec, oldText) = restored
                vfs.syncSourceFileToVfs(projectId, rec.relativePath, oldText, advancePatchCounter = true, advanceRevision = true)
                val cachedTarget = fileCache.listProjectFiles(projectId).firstOrNull {
                    vfs.normalizeToVfsRelativePath(it.path) == rec.relativePath
                }?.path ?: rec.relativePath
                fileCache.cacheFile(projectId, cachedTarget, oldText, markRead = true)
                ShellExecOutput(0, "Restored ${rec.relativePath} from snapshot ${rec.id} (${rec.contentHash.take(8)})", "aio rollback")
            }
            "check" -> {
                val targetArg = args.getOrNull(1)
                val manifest = vfs.readManifest(projectId)
                val entryRel = targetArg ?: manifest?.entryPath ?: "src/index.html"
                val file = resolveSandboxFile(projectId, projectDir, entryRel)
                    ?: return ShellExecOutput(1, "aio check: '$entryRel' not found", "not found")
                val report = AioStaticValidator.validate(entryRel, file.readText())
                val statusText = if (report.passed) {
                    "aio check PASS ($entryRel, warnings=${report.warningCount})"
                } else {
                    "aio check FAIL ($entryRel, ${report.blockingErrorCount} error(s)):\n" +
                        report.issues.joinToString("\n") { "- [${it.severity}] L${it.lineNumber ?: 1}: ${it.message}" }
                }
                ShellExecOutput(if (report.passed) 0 else 1, statusText, "aio check")
            }
            else -> ShellExecOutput(1, "aio: unknown subcommand '$sub'. Try ls, tree, map, spec, roadmap, plan, walkthrough, history, rollback, check.", "aio error")
        }
    }

    private fun resolveSandboxTarget(projectDir: File, rawPath: String): File? {
        val clean = rawPath.trim().ifBlank { "." }
        if (clean == ".") return projectDir
        return vfs.resolveSafePath(projectDir, clean)
    }

    private suspend fun resolveSandboxFile(projectId: String, projectDir: File, rawPath: String): File? {
        val direct = resolveSandboxTarget(projectDir, rawPath)
        if (direct != null && direct.exists() && direct.isFile) return direct
        val normalized = vfs.normalizeToVfsRelativePath(rawPath)
        val normFile = resolveSandboxTarget(projectDir, normalized)
        if (normFile != null && normFile.exists() && normFile.isFile) return normFile
        val byName = projectDir.walkTopDown()
            .firstOrNull { it.isFile && !it.path.contains(".history") && it.name.equals(rawPath.substringAfterLast('/'), ignoreCase = true) }
        if (byName != null) return byName
        val cached = fileCache.getCached(projectId, rawPath) ?: return null
        val rel = vfs.normalizeToVfsRelativePath(cached.path)
        val target = vfs.resolveSafePath(projectDir, rel) ?: return null
        target.parentFile?.mkdirs()
        target.writeText(cached.content)
        return target
    }

    private fun appendTree(dir: File, prefix: String, depth: Int, maxDepth: Int, out: StringBuilder) {
        if (depth >= maxDepth) return
        val children = dir.listFiles()?.toList().orEmpty()
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
        children.forEachIndexed { idx, child ->
            val isLast = idx == children.lastIndex
            val connector = if (isLast) "└── " else "├── "
            out.append(prefix).append(connector).append(child.name)
            if (child.isDirectory) out.append("/")
            else out.append(" (${child.length()}B)")
            out.append('\n')
            if (child.isDirectory) {
                appendTree(child, prefix + if (isLast) "    " else "│   ", depth + 1, maxDepth, out)
            }
        }
    }

    private fun parseLineCountFlag(tokens: List<String>, defaultValue: Int): Int {
        tokens.forEachIndexed { idx, tok ->
            if (tok == "-n" && idx + 1 < tokens.size) {
                tokens[idx + 1].toIntOrNull()?.let { return it.coerceIn(1, MAX_SLICE_LINES) }
            }
            if (tok.startsWith("-") && tok.drop(1).toIntOrNull() != null) {
                return tok.drop(1).toInt().coerceIn(1, MAX_SLICE_LINES)
            }
        }
        return defaultValue
    }

    private fun splitCommandChain(cmd: String): List<String> {
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuote: Char? = null
        var i = 0
        while (i < cmd.length) {
            val ch = cmd[i]
            if (inQuote != null) {
                if (ch == inQuote) inQuote = null
                cur.append(ch)
            } else if (ch == '"' || ch == '\'') {
                inQuote = ch
                cur.append(ch)
            } else if (ch == ';' || (ch == '&' && i + 1 < cmd.length && cmd[i + 1] == '&')) {
                val s = cur.toString().trim()
                if (s.isNotBlank()) parts += s
                cur.setLength(0)
                if (ch == '&') i++
            } else {
                cur.append(ch)
            }
            i++
        }
        val tail = cur.toString().trim()
        if (tail.isNotBlank()) parts += tail
        return parts
    }

    private fun tokenizeArgs(cmd: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuote: Char? = null
        var i = 0
        while (i < cmd.length) {
            val ch = cmd[i]
            if (inQuote != null) {
                if (ch == inQuote) inQuote = null else cur.append(ch)
            } else when {
                ch == '"' || ch == '\'' -> inQuote = ch
                ch.isWhitespace() -> if (cur.isNotEmpty()) { out += cur.toString(); cur.setLength(0) }
                else -> cur.append(ch)
            }
            i++
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }
}
