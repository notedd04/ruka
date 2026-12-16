package com.example.engine

import com.example.data.local.AioDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ShellExecOutput(
    val exitCode: Int,
    val output: String,
    val summary: String,
    val currentCwd: String = "/dusk/home/projects"
)

/**
 * Dusk Virtual OS Shell Engine (`shell(cmd)` + interactive Dusk Terminal).
 * Scoped strictly to `/dusk/home/projects/<slug>/` inside app-private storage (zero native binary execution).
 * Supports:
 * - Stateful `cd` / `Set-Location` / `sl` / `pwd` / `Get-Location`
 * - Dusk OS verbs (`dusk status|df|du|tree|init|check|map|plan|spec|roadmap|history|rollback`) and `aio` aliases
 * - PowerShell cmdlets & aliases (`Get-ChildItem`/`gci`/`dir`, `Get-Content`/`gc`, `Select-String`/`sls`,
 *   `New-Item`/`ni`, `Remove-Item`/`ri`, `Copy-Item`/`cpi`, `Move-Item`/`mi`, `Measure-Object`, `Clear-Host`/`cls`)
 * - Standard POSIX (`ls`, `tree`, `cat`, `head`, `tail`, `sed -n`, `wc`, `stat`, `find`, `grep`, `rg`,
 *   `mkdir`, `touch`, `cp`, `mv`, `rm`, `df`, `du`, `echo`, `git status|diff|log`, pipes `|`, chains `&&` / `;`)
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
        private const val CWD_STATE_FILE = ".dusk_cwd"
    }

    suspend fun getProjectCwdDisplay(projectId: String): String = withContext(Dispatchers.IO) {
        val dir = vfs.projectDir(projectId)
        val rel = readCwdRelative(dir)
        if (rel.isBlank()) "/dusk/home/projects/${dir.name}" else "/dusk/home/projects/${dir.name}/$rel"
    }

    suspend fun execute(
        projectId: String,
        rawCommand: String
    ): ShellExecOutput = withContext(Dispatchers.IO) {
        val cmdTrimmed = rawCommand.trim()
        val projectDir = vfs.projectDir(projectId)
        vfs.ensureProjectWorkspace(projectId)
        hydrateCachedFilesIfMissing(projectId, projectDir)

        if (cmdTrimmed.isBlank()) {
            return@withContext ShellExecOutput(1, "dusk: empty command", "Empty shell command", formatCwd(projectDir))
        }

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
            summary = if (lastExit == 0) "dusk ok: ${cmdTrimmed.take(48)}" else "dusk exit=$lastExit: ${cmdTrimmed.take(48)}",
            currentCwd = formatCwd(projectDir)
        )
    }

    private fun readCwdRelative(projectDir: File): String {
        val f = File(projectDir, CWD_STATE_FILE)
        if (!f.exists()) return ""
        val raw = runCatching { f.readText().trim() }.getOrDefault("")
        if (raw.isBlank() || raw == ".") return ""
        val resolved = vfs.resolveSafePath(projectDir, raw)
        return if (resolved != null && resolved.exists() && resolved.isDirectory) {
            resolved.relativeTo(projectDir).path.replace('\\', '/')
        } else {
            ""
        }
    }

    private fun writeCwdRelative(projectDir: File, relPath: String) {
        val clean = relPath.trim().replace('\\', '/').trim('/')
        val f = File(projectDir, CWD_STATE_FILE)
        if (clean.isBlank() || clean == ".") {
            f.delete()
        } else {
            f.writeText(clean)
        }
    }

    private fun activeDir(projectDir: File): File {
        val rel = readCwdRelative(projectDir)
        return if (rel.isBlank()) projectDir else File(projectDir, rel).takeIf { it.exists() && it.isDirectory } ?: projectDir
    }

    private fun formatCwd(projectDir: File): String {
        val rel = readCwdRelative(projectDir)
        return if (rel.isBlank()) "/dusk/home/projects/${projectDir.name}" else "/dusk/home/projects/${projectDir.name}/$rel"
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
        // Support simple `echo "..." > path` redirection safely inside sandbox
        val redirIdx = rawCmd.indexOf(" > ")
        if (redirIdx > 0 && !rawCmd.contains('|')) {
            val left = rawCmd.substring(0, redirIdx).trim()
            val rightPath = rawCmd.substring(redirIdx + 3).trim().trim('"', '\'')
            val tokens = tokenizeArgs(left)
            if (tokens.firstOrNull()?.lowercase() in setOf("echo", "write-output")) {
                val payload = tokens.drop(1).joinToString(" ")
                val relTarget = resolveRelativeToActive(projectDir, rightPath)
                    ?: return ShellExecOutput(1, "dusk: invalid path '$rightPath'", "invalid path", formatCwd(projectDir))
                val out = patchEngine.writeFile(
                    projectId = projectId,
                    filePath = relTarget,
                    newContent = payload,
                    rewriteReason = "dusk shell redirect"
                )
                return ShellExecOutput(
                    exitCode = if (out.success) 0 else 1,
                    output = out.message,
                    summary = "wrote $relTarget",
                    currentCwd = formatCwd(projectDir)
                )
            }
        }

        val segments = rawCmd.split('|').map { it.trim() }.filter { it.isNotBlank() }
        if (segments.isEmpty()) return ShellExecOutput(1, "dusk: empty segment", "Empty command", formatCwd(projectDir))
        var current = executeBaseCommand(projectId, projectDir, segments.first())
        for (pipeSeg in segments.drop(1)) {
            if (current.exitCode != 0) break
            current = applyPipeFilter(current.output, pipeSeg, formatCwd(projectDir))
        }
        return current
    }

    private fun applyPipeFilter(input: String, pipeSeg: String, cwdDisplay: String): ShellExecOutput {
        val tokens = tokenizeArgs(pipeSeg)
        val rawCmd = tokens.firstOrNull()?.lowercase() ?: return ShellExecOutput(0, input, "noop pipe", cwdDisplay)
        val cmd = normalizePowerShellAlias(rawCmd)
        val lines = input.lines()
        return when (cmd) {
            "head" -> {
                val n = parseLineCountFlag(tokens, 20)
                ShellExecOutput(0, lines.take(n).joinToString("\n"), "head -$n", cwdDisplay)
            }
            "tail" -> {
                val n = parseLineCountFlag(tokens, 20)
                ShellExecOutput(0, lines.takeLast(n).joinToString("\n"), "tail -$n", cwdDisplay)
            }
            "wc", "measure-object" -> {
                val lc = if (input.isEmpty()) 0 else lines.size
                val cc = input.length
                val text = if ("-l" in tokens || "-line" in tokens) "$lc lines" else "$lc lines, $cc chars"
                ShellExecOutput(0, text, text, cwdDisplay)
            }
            "grep", "rg" -> {
                val ignoreCase = "-i" in tokens || "-caseSensitive" !in tokens
                val pattern = tokens.drop(1).firstOrNull { !it.startsWith("-") }.orEmpty()
                if (pattern.isBlank()) {
                    ShellExecOutput(1, "grep: missing pattern", "missing pattern", cwdDisplay)
                } else {
                    val matched = lines.filter { it.contains(pattern, ignoreCase = ignoreCase) }
                    ShellExecOutput(0, matched.joinToString("\n"), "grep ${matched.size} line(s)", cwdDisplay)
                }
            }
            else -> ShellExecOutput(
                1,
                "Unsupported pipe '$rawCmd'. Allowed: head, tail, grep, select-string, wc, measure-object.",
                "unsupported pipe",
                cwdDisplay
            )
        }
    }

    private fun normalizePowerShellAlias(raw: String): String = when (raw.lowercase()) {
        "get-location", "gl" -> "pwd"
        "set-location", "sl", "chdir" -> "cd"
        "get-childitem", "gci", "dir" -> "ls"
        "get-content", "gc", "type" -> "cat"
        "select-string", "sls" -> "grep"
        "new-item", "ni" -> "touch"
        "remove-item", "ri", "del", "erase" -> "rm"
        "copy-item", "cpi", "copy" -> "cp"
        "move-item", "mi", "move", "ren", "rename-item" -> "mv"
        "clear-host", "cls", "clear" -> "clear"
        "measure-object", "measure" -> "wc"
        "write-output" -> "echo"
        "help", "get-help" -> "help"
        else -> raw.lowercase()
    }

    private suspend fun executeBaseCommand(
        projectId: String,
        projectDir: File,
        rawCmd: String
    ): ShellExecOutput {
        val tokens = tokenizeArgs(rawCmd)
        if (tokens.isEmpty()) return ShellExecOutput(1, "empty command", "empty", formatCwd(projectDir))
        val cmd = normalizePowerShellAlias(tokens[0])
        val args = tokens.drop(1)

        return when (cmd) {
            "clear" -> ShellExecOutput(0, "__DUSK_CLEAR__", "clear", formatCwd(projectDir))

            "help" -> ShellExecOutput(
                0,
                """
                Dusk Virtual OS v5 (POSIX + PowerShell + Dusk CLI)
                Navigation : pwd/gl, cd/sl <dir>, ls/dir/gci [-la], tree [depth], find [-name glob]
                Files      : cat/gc <file>, head/tail [-n], sed -n 'a,bp', touch/ni <file>, mkdir <dir>, cp, mv, rm/ri, wc, stat, grep/rg/sls
                Storage    : df [-h], du [-sh] (4.00 GB Sparse Dusk Container)
                Dusk OS    : dusk status | df | tree | init <android|game|alarm|web> [title] | check [file] | map | plan | spec | roadmap | history | rollback [id]
                Git        : git status | diff | log
                """.trimIndent(),
                "dusk help",
                formatCwd(projectDir)
            )

            "pwd" -> ShellExecOutput(0, formatCwd(projectDir), "pwd", formatCwd(projectDir))

            "cd" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") }.orEmpty()
                if (targetArg.isBlank() || targetArg == "~" || targetArg == "/") {
                    writeCwdRelative(projectDir, "")
                    return ShellExecOutput(0, formatCwd(projectDir), "cd ~", formatCwd(projectDir))
                }
                val resolved = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "cd: path escapes sandbox '$targetArg'", "invalid path", formatCwd(projectDir))
                if (!resolved.exists() || !resolved.isDirectory) {
                    return ShellExecOutput(1, "cd: '$targetArg': Not a directory", "not a directory", formatCwd(projectDir))
                }
                val rel = if (resolved == projectDir) "" else resolved.relativeTo(projectDir).path.replace('\\', '/')
                writeCwdRelative(projectDir, rel)
                ShellExecOutput(0, formatCwd(projectDir), "cd $targetArg", formatCwd(projectDir))
            }

            "echo" -> {
                val out = args.joinToString(" ")
                ShellExecOutput(0, out, "echo", formatCwd(projectDir))
            }

            "ls" -> {
                val showHidden = args.any { it.startsWith("-") && ('a' in it || 'l' in it || "force" in it.lowercase()) }
                val targetArg = args.firstOrNull { !it.startsWith("-") } ?: "."
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "ls: invalid or escaped path '$targetArg'", "invalid path", formatCwd(projectDir))
                if (!target.exists()) {
                    return ShellExecOutput(1, "ls: cannot access '$targetArg': No such file or directory", "not found", formatCwd(projectDir))
                }
                if (target.isFile) {
                    return ShellExecOutput(0, "${target.name} (${DuskQuotaStatus.formatBytes(target.length())})", "ls file", formatCwd(projectDir))
                }
                val children = target.listFiles()?.toList().orEmpty()
                    .filter { showHidden || !it.name.startsWith(".") }
                    .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
                val listing = if (children.isEmpty()) {
                    "(empty directory)"
                } else {
                    children.joinToString("\n") { f ->
                        if (f.isDirectory) "${f.name}/" else "${f.name} (${DuskQuotaStatus.formatBytes(f.length())})"
                    }
                }
                ShellExecOutput(0, listing, "ls ${children.size} items", formatCwd(projectDir))
            }

            "tree" -> {
                val maxDepth = args.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull()?.coerceIn(1, 6) ?: 4
                val rootStart = activeDir(projectDir)
                val out = buildString {
                    append(formatCwd(projectDir)).append("/\n")
                    appendTree(rootStart, "", depth = 0, maxDepth = maxDepth, out = this)
                }.trimEnd()
                ShellExecOutput(0, out, "tree", formatCwd(projectDir))
            }

            "df" -> {
                val q = vfs.computeQuotaStatus(pruneIfNeeded = false)
                val pct = String.format(java.util.Locale.US, "%.2f%%", q.usedPercent)
                val out = buildString {
                    append("Filesystem      Size      Used      Avail     Use%  Mounted on\n")
                    append(
                        String.format(
                            java.util.Locale.US,
                            "%-14s  %-8s  %-8s  %-8s  %-5s /dusk\n",
                            "DUSK_SYS",
                            q.formattedMax(),
                            q.formattedUsed(),
                            q.formattedRemaining(),
                            pct
                        )
                    )
                    append("Projects: ${q.projectCount} | Source Files: ${q.fileCount} | Snapshots: ${q.snapshotCount}")
                }
                ShellExecOutput(0, out, "df /dusk", formatCwd(projectDir))
            }

            "du" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") } ?: "."
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "du: invalid path '$targetArg'", "invalid path", formatCwd(projectDir))
                if (!target.exists()) return ShellExecOutput(1, "du: '$targetArg': No such path", "not found", formatCwd(projectDir))
                val total = target.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                val summary = "${DuskQuotaStatus.formatBytes(total)}\t${target.relativeTo(projectDir).path.ifBlank { "." }}"
                ShellExecOutput(0, summary, "du $targetArg", formatCwd(projectDir))
            }

            "cat" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "cat: missing file operand", "missing path", formatCwd(projectDir))
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "cat: '$targetArg': No such file in Dusk sandbox", "not found", formatCwd(projectDir))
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
                ShellExecOutput(0, body.trimEnd(), "cat $targetArg", formatCwd(projectDir))
            }

            "head", "tail" -> {
                val n = parseLineCountFlag(args, 40).coerceIn(1, MAX_SLICE_LINES)
                val targetArg = args.lastOrNull { !it.startsWith("-") && it.toIntOrNull() == null }
                    ?: return ShellExecOutput(1, "$cmd: missing file operand", "missing path", formatCwd(projectDir))
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "$cmd: '$targetArg': No such file", "not found", formatCwd(projectDir))
                val lines = target.readText().replace("\r\n", "\n").lines()
                val startIdx = if (cmd == "head") 0 else (lines.size - n).coerceAtLeast(0)
                val endIdx = if (cmd == "head") minOf(n, lines.size) else lines.size
                val out = buildString {
                    for (i in startIdx until endIdx) {
                        append(i + 1).append(" | ").append(lines[i]).append('\n')
                    }
                }
                ShellExecOutput(0, out.trimEnd(), "$cmd $targetArg", formatCwd(projectDir))
            }

            "sed" -> {
                val expr = args.firstOrNull { it.endsWith("p") && it.contains(",") }
                    ?: return ShellExecOutput(1, "sed: only bounded line slices like `sed -n '1,120p' file` are supported", "invalid sed", formatCwd(projectDir))
                val targetArg = args.lastOrNull { !it.startsWith("-") && !it.endsWith("p") }
                    ?: return ShellExecOutput(1, "sed: missing file path", "missing path", formatCwd(projectDir))
                val parts = expr.removeSuffix("p").split(',')
                val startLine = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceAtLeast(1)
                    ?: return ShellExecOutput(1, "sed: invalid start line", "invalid sed", formatCwd(projectDir))
                val endLine = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceAtLeast(startLine) ?: startLine
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "sed: '$targetArg': No such file", "not found", formatCwd(projectDir))
                val lines = target.readText().replace("\r\n", "\n").lines()
                val clampedEnd = minOf(endLine, startLine + MAX_SLICE_LINES - 1, lines.size)
                val out = buildString {
                    for (ln in startLine..clampedEnd) {
                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                    }
                    append("[L$startLine-$clampedEnd of ${lines.size}]")
                }
                ShellExecOutput(0, out.trimEnd(), "sed L$startLine-$clampedEnd", formatCwd(projectDir))
            }

            "wc" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "wc: missing file operand", "missing path", formatCwd(projectDir))
                val target = resolveSandboxFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "wc: '$targetArg': No such file", "not found", formatCwd(projectDir))
                val text = target.readText()
                val lines = text.replace("\r\n", "\n").lines().size
                val bytes = text.toByteArray(Charsets.UTF_8).size
                ShellExecOutput(0, "$lines lines, $bytes bytes ($targetArg)", "wc $targetArg", formatCwd(projectDir))
            }

            "stat" -> {
                val targetArg = args.firstOrNull()
                    ?: return ShellExecOutput(1, "stat: missing file operand", "missing path", formatCwd(projectDir))
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "stat: invalid path", "invalid path", formatCwd(projectDir))
                if (!target.exists()) return ShellExecOutput(1, "stat: '$targetArg': No such file", "not found", formatCwd(projectDir))
                val rel = target.relativeTo(projectDir).path.ifBlank { "." }
                val hash = if (target.isFile) ProjectFileCacheRepository.sha256Hex(target.readText()).take(12) else "-"
                ShellExecOutput(0, "path=$rel type=${if (target.isDirectory) "dir" else "file"} bytes=${target.length()} sha256=$hash", "stat $rel", formatCwd(projectDir))
            }

            "find" -> {
                val nameGlob = args.windowed(2, 1).firstOrNull { it[0] == "-name" || it[0] == "-filter" }?.getOrNull(1)
                val regex = nameGlob?.let {
                    Regex("^" + Regex.escape(it).replace("\\*", ".*").replace("\\?", ".") + "$", RegexOption.IGNORE_CASE)
                }
                val startRoot = activeDir(projectDir)
                val found = startRoot.walkTopDown()
                    .filter { it != startRoot && !it.path.contains("${File.separator}.history") && !it.name.startsWith(".dusk") }
                    .filter { regex == null || regex.matches(it.name) }
                    .map { it.relativeTo(projectDir).path.replace('\\', '/') }
                    .sorted()
                    .take(100)
                    .toList()
                ShellExecOutput(0, found.joinToString("\n").ifBlank { "(no matches)" }, "find ${found.size}", formatCwd(projectDir))
            }

            "grep", "rg" -> {
                val ignoreCase = "-i" in args || !args.contains("-caseSensitive")
                val positional = args.filter { !it.startsWith("-") }
                val pattern = positional.firstOrNull()
                    ?: return ShellExecOutput(1, "$cmd: missing search pattern", "missing pattern", formatCwd(projectDir))
                val scopeArg = positional.getOrNull(1)
                val files = if (scopeArg != null) {
                    val f = resolveSandboxFile(projectId, projectDir, scopeArg)
                        ?: return ShellExecOutput(1, "$cmd: '$scopeArg': No such file", "not found", formatCwd(projectDir))
                    listOf(f)
                } else {
                    activeDir(projectDir).walkTopDown()
                        .filter { it.isFile && !it.path.contains("${File.separator}.history") && it.length() < 600_000L }
                        .toList()
                }
                val hits = mutableListOf<String>()
                for (f in files) {
                    val rel = f.relativeTo(projectDir).path.replace('\\', '/')
                    val lines = runCatching { f.readText().replace("\r\n", "\n").lines() }.getOrDefault(emptyList())
                    lines.forEachIndexed { idx, line ->
                        if (line.contains(pattern, ignoreCase = ignoreCase) && hits.size < 80) {
                            hits += "$rel:${idx + 1}:${line.trim().take(160)}"
                        }
                    }
                }
                val body = if (hits.isEmpty()) "(no matches for '$pattern')" else hits.joinToString("\n")
                ShellExecOutput(0, body, "$cmd ${hits.size} hit(s)", formatCwd(projectDir))
            }

            "mkdir" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "mkdir: missing directory name", "missing path", formatCwd(projectDir))
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "mkdir: invalid path '$targetArg'", "invalid path", formatCwd(projectDir))
                target.mkdirs()
                ShellExecOutput(0, "created ${target.relativeTo(projectDir).path.replace('\\', '/')}/", "mkdir $targetArg", formatCwd(projectDir))
            }

            "touch" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "touch: missing file operand", "missing path", formatCwd(projectDir))
                val isDir = args.any { it.equals("Directory", true) || it == "-d" }
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "touch: invalid path '$targetArg'", "invalid path", formatCwd(projectDir))
                if (isDir) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    if (!target.exists()) target.writeText("") else target.setLastModified(System.currentTimeMillis())
                }
                val rel = target.relativeTo(projectDir).path.replace('\\', '/')
                ShellExecOutput(0, "touched $rel", "touch $rel", formatCwd(projectDir))
            }

            "cp" -> {
                val positional = args.filter { !it.startsWith("-") }
                if (positional.size < 2) return ShellExecOutput(1, "cp: usage cp <src> <dst>", "invalid cp", formatCwd(projectDir))
                val src = resolveSandboxFile(projectId, projectDir, positional[0])
                    ?: return ShellExecOutput(1, "cp: '${positional[0]}': not found", "not found", formatCwd(projectDir))
                val dst = resolveTargetFromActive(projectDir, positional[1])
                    ?: return ShellExecOutput(1, "cp: invalid destination '${positional[1]}'", "invalid path", formatCwd(projectDir))
                val finalDst = if (dst.isDirectory) File(dst, src.name) else dst
                finalDst.parentFile?.mkdirs()
                src.copyTo(finalDst, overwrite = true)
                ShellExecOutput(0, "copied ${src.relativeTo(projectDir).path} -> ${finalDst.relativeTo(projectDir).path}", "cp", formatCwd(projectDir))
            }

            "mv" -> {
                val positional = args.filter { !it.startsWith("-") }
                if (positional.size < 2) return ShellExecOutput(1, "mv: usage mv <src> <dst>", "invalid mv", formatCwd(projectDir))
                val src = resolveTargetFromActive(projectDir, positional[0])
                    ?: return ShellExecOutput(1, "mv: invalid source '${positional[0]}'", "invalid path", formatCwd(projectDir))
                if (!src.exists() || src.name == "aio.json") return ShellExecOutput(1, "mv: cannot move '${positional[0]}'", "not found", formatCwd(projectDir))
                val dst = resolveTargetFromActive(projectDir, positional[1])
                    ?: return ShellExecOutput(1, "mv: invalid destination '${positional[1]}'", "invalid path", formatCwd(projectDir))
                val finalDst = if (dst.isDirectory) File(dst, src.name) else dst
                finalDst.parentFile?.mkdirs()
                if (!src.renameTo(finalDst)) {
                    src.copyRecursively(finalDst, overwrite = true)
                    src.deleteRecursively()
                }
                ShellExecOutput(0, "moved -> ${finalDst.relativeTo(projectDir).path}", "mv", formatCwd(projectDir))
            }

            "rm" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "rm: missing path", "missing path", formatCwd(projectDir))
                val recursive = args.any { it.startsWith("-") && ('r' in it || 'R' in it || "recurse" in it.lowercase()) }
                val target = resolveTargetFromActive(projectDir, targetArg)
                    ?: return ShellExecOutput(1, "rm: invalid path '$targetArg'", "invalid path", formatCwd(projectDir))
                if (!target.exists()) return ShellExecOutput(1, "rm: '$targetArg': No such file", "not found", formatCwd(projectDir))
                if (target == projectDir || target.name == "aio.json") {
                    return ShellExecOutput(1, "rm: protected manifest or workspace root cannot be removed via rm", "protected", formatCwd(projectDir))
                }
                val rel = target.relativeTo(projectDir).path.replace('\\', '/')
                val deleted = if (target.isDirectory) {
                    if (!recursive && target.listFiles()?.isNotEmpty() == true) {
                        return ShellExecOutput(1, "rm: '$rel' is a non-empty directory (pass -rf)", "is directory", formatCwd(projectDir))
                    }
                    target.deleteRecursively()
                } else {
                    target.delete()
                }
                if (deleted) vfs.computeQuotaStatus(pruneIfNeeded = false)
                ShellExecOutput(if (deleted) 0 else 1, if (deleted) "removed $rel" else "rm: failed for $rel", "rm $rel", formatCwd(projectDir))
            }

            "git" -> executeGitSubcommand(projectId, projectDir, args)

            "aio", "dusk" -> executeDuskSubcommand(projectId, projectDir, args)

            else -> ShellExecOutput(
                1,
                "dusk: command '$cmd' not recognized. Run `help` or `dusk status` for supported POSIX, PowerShell, and Dusk OS commands.",
                "unsupported command",
                formatCwd(projectDir)
            )
        }
    }

    private suspend fun executeGitSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "status"
        val cwd = formatCwd(projectDir)
        return when (sub) {
            "status" -> {
                val manifest = vfs.readManifest(projectId)
                val historyCount = vfs.listHistory(projectId, 50).size
                val fileCount = projectDir.walkTopDown().count { it.isFile && !it.path.contains(".history") && !it.name.startsWith(".dusk") }
                ShellExecOutput(
                    0,
                    "project=${manifest?.slug ?: projectDir.name} backend=${manifest?.storageBackend ?: "github"} remote=${manifest?.remoteRef?.ifBlank { "unlinked" } ?: "unlinked"} rev=v${manifest?.currentRevision ?: 1} patches=${manifest?.patchCount ?: 0} files=$fileCount snapshots=$historyCount entry=${manifest?.entryPath ?: "src/index.html"}",
                    "git status",
                    cwd
                )
            }
            "diff" -> {
                val recent = db.patchJournalDao().listRecentForProject(projectId, 3)
                val out = if (recent.isEmpty()) "(no recorded patches yet)" else {
                    recent.joinToString("\n\n") { rec ->
                        "# ${rec.filePath} (${rec.oldHash.take(8)} -> ${rec.newHash.take(8)}) ${rec.reason.orEmpty()}\n${rec.unifiedDiff}"
                    }
                }
                ShellExecOutput(0, out, "git diff", cwd)
            }
            "log" -> {
                val n = parseLineCountFlag(args.drop(1), 8).coerceIn(1, 20)
                val recent = db.patchJournalDao().listRecentForProject(projectId, n)
                val out = if (recent.isEmpty()) "(no commits yet)" else {
                    recent.joinToString("\n") { rec ->
                        "${rec.newHash.take(8)} [${if (rec.syntaxOk) "PASS" else "ROLLBACK"}] ${rec.filePath} — ${rec.reason ?: "patch"}"
                    }
                }
                ShellExecOutput(0, out, "git log", cwd)
            }
            else -> ShellExecOutput(1, "git: supported subcommands are status, diff, log", "git error", cwd)
        }
    }

    private suspend fun executeDuskSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "status"
        val cwd = formatCwd(projectDir)
        return when (sub) {
            "ls", "tree" -> executeBaseCommand(projectId, projectDir, sub)
            "df", "du" -> executeBaseCommand(projectId, projectDir, sub)

            "status", "info" -> {
                val manifest = vfs.readManifest(projectId)
                val quota = vfs.computeQuotaStatus(pruneIfNeeded = false)
                val files = vfs.listProjectFiles(projectId)
                val out = buildString {
                    append("Dusk Virtual OS · Container DUSK_SYS (4.00 GB Sparse)\n")
                    append("Used: ${quota.formattedUsed()} / ${quota.formattedMax()} (${String.format(java.util.Locale.US, "%.2f%%", quota.usedPercent)}) | Projects: ${quota.projectCount}\n")
                    append("Project: ${manifest?.title ?: projectDir.name} (id=${manifest?.projectId ?: projectId}, rev=v${manifest?.currentRevision ?: 1})\n")
                    append("Storage Backend: ${manifest?.storageBackend ?: "github"}")
                    if (!manifest?.remoteRef.isNullOrBlank()) append(" (${manifest?.remoteRef})")
                    append("\nEntry: ${manifest?.entryPath ?: "src/index.html"} | Files: ${files.size}")
                    if (!manifest?.movedToProjectId.isNullOrBlank()) {
                        append("\nLineage: Moved -> ${manifest?.movedToProjectId} (${manifest?.movedNote})")
                    }
                }
                ShellExecOutput(0, out, "dusk status", cwd)
            }

            "init", "scaffold" -> {
                val tpl = args.getOrNull(1)?.lowercase() ?: "web"
                val title = args.drop(2).joinToString(" ").ifBlank {
                    vfs.readManifest(projectId)?.title ?: "Dusk Project"
                }
                val created = vfs.scaffoldCleanProject(projectId, title, tpl)
                created.forEach { rel ->
                    vfs.readFileContent(projectId, rel)?.let { content ->
                        fileCache.cacheFile(projectId, rel, content, markRead = true)
                    }
                }
                ShellExecOutput(
                    0,
                    "Scaffolded Clean Architecture '$tpl' workspace (${created.size} modular files):\n" +
                        created.joinToString("\n") { "  - $it" },
                    "dusk init $tpl",
                    cwd
                )
            }

            "map" -> {
                val files = fileCache.listProjectFiles(projectId)
                val rendered = RepoMapBuilder.renderRepoMap(files, tokenBudget = 1200)
                ShellExecOutput(0, rendered, "dusk map", cwd)
            }

            "plan", "spec", "roadmap", "walkthrough" -> {
                val fileName = when (sub) {
                    "plan" -> "PLAN.md"
                    "spec" -> "spec.md"
                    "roadmap" -> "ROADMAP.md"
                    else -> "WALKTHROUGH.md"
                }
                val f = File(projectDir, fileName)
                ShellExecOutput(0, if (f.exists()) f.readText() else "($fileName not written yet)", "dusk $sub", cwd)
            }

            "history" -> {
                val items = vfs.listHistory(projectId, 15)
                val body = if (items.isEmpty()) "(no snapshots in .history/)" else {
                    items.joinToString("\n") { s ->
                        "${s.id} | ${s.relativePath} | hash=${s.contentHash.take(8)} | ${s.reason}"
                    }
                }
                ShellExecOutput(0, body, "dusk history", cwd)
            }

            "rollback" -> {
                val snapId = args.getOrNull(1).orEmpty().ifBlank { "latest" }
                val restored = vfs.readSnapshotContent(projectId, snapId)
                    ?: return ShellExecOutput(1, "dusk rollback: snapshot '$snapId' not found", "rollback failed", cwd)
                val (rec, oldText) = restored
                vfs.syncSourceFileToVfs(projectId, rec.relativePath, oldText, advancePatchCounter = true, advanceRevision = true)
                val cachedTarget = fileCache.listProjectFiles(projectId).firstOrNull {
                    vfs.normalizeToVfsRelativePath(it.path) == rec.relativePath
                }?.path ?: rec.relativePath
                fileCache.cacheFile(projectId, cachedTarget, oldText, markRead = true)
                ShellExecOutput(0, "Restored ${rec.relativePath} from snapshot ${rec.id} (${rec.contentHash.take(8)})", "dusk rollback", cwd)
            }

            "check" -> {
                val targetArg = args.getOrNull(1)
                val manifest = vfs.readManifest(projectId)
                if (targetArg != null) {
                    val file = resolveSandboxFile(projectId, projectDir, targetArg)
                        ?: return ShellExecOutput(1, "dusk check: '$targetArg' not found", "not found", cwd)
                    val report = AioStaticValidator.validate(targetArg, file.readText())
                    val statusText = if (report.passed) {
                        "dusk check PASS ($targetArg, warnings=${report.warningCount})"
                    } else {
                        "dusk check FAIL ($targetArg, ${report.blockingErrorCount} error(s)):\n" +
                            report.issues.joinToString("\n") { "- [${it.severity}] L${it.lineNumber ?: 1}: ${it.message}" }
                    }
                    ShellExecOutput(if (report.passed) 0 else 1, statusText, "dusk check", cwd)
                } else {
                    val files = vfs.listProjectFiles(projectId).filter {
                        it.language in setOf("html", "js", "css", "aio", "kt", "kts", "xml", "json")
                    }
                    if (files.isEmpty()) {
                        return ShellExecOutput(0, "dusk check: no source files yet", "dusk check", cwd)
                    }
                    val allIssues = mutableListOf<String>()
                    var warnings = 0
                    var passedAll = true
                    files.forEach { entry ->
                        val text = vfs.readFileContent(projectId, entry.relativePath).orEmpty()
                        val report = if (entry.language in setOf("kt", "kts", "java")) {
                            val errs = patchEngine.validateSyntax(entry.relativePath, text)
                            if (errs.isNotEmpty()) {
                                passedAll = false
                                errs.forEach { allIssues += "- [ERROR] ${entry.relativePath}: $it" }
                            }
                            null
                        } else {
                            AioStaticValidator.validate(entry.relativePath, text)
                        }
                        if (report != null) {
                            warnings += report.warningCount
                            if (!report.passed) {
                                passedAll = false
                                report.issues.filter { it.severity == StaticIssueSeverity.ERROR }.forEach {
                                    allIssues += "- [ERROR] ${entry.relativePath}:${it.lineNumber ?: 1}: ${it.message}"
                                }
                            }
                        }
                    }
                    val summaryMsg = if (passedAll) {
                        "dusk check PASS (${files.size} file(s) verified, warnings=$warnings, entry=${manifest?.entryPath ?: "src/index.html"})"
                    } else {
                        "dusk check FAIL (${allIssues.size} error(s) across ${files.size} files):\n" + allIssues.joinToString("\n")
                    }
                    ShellExecOutput(if (passedAll) 0 else 1, summaryMsg, "dusk check", cwd)
                }
            }

            else -> ShellExecOutput(
                1,
                "dusk: unknown subcommand '$sub'. Try status, df, tree, init, map, spec, roadmap, plan, walkthrough, history, rollback, check.",
                "dusk error",
                cwd
            )
        }
    }

    private fun resolveTargetFromActive(projectDir: File, rawPath: String): File? {
        val clean = rawPath.trim().replace('\\', '/')
        if (clean.isBlank() || clean == ".") return activeDir(projectDir)
        if (clean == "/") return projectDir
        val base = if (clean.startsWith("/")) projectDir else activeDir(projectDir)
        val trimmed = clean.removePrefix("/").removePrefix("./")
        val target = File(base, trimmed)
        val rootCanon = projectDir.canonicalPath
        val targetCanon = target.canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            return null
        }
        return target
    }

    private fun resolveRelativeToActive(projectDir: File, rawPath: String): String? {
        val target = resolveTargetFromActive(projectDir, rawPath) ?: return null
        return target.relativeTo(projectDir).path.replace('\\', '/').takeIf { it.isNotBlank() && !it.contains("..") }
    }

    private suspend fun resolveSandboxFile(projectId: String, projectDir: File, rawPath: String): File? {
        val fromActive = resolveTargetFromActive(projectDir, rawPath)
        if (fromActive != null && fromActive.exists() && fromActive.isFile) return fromActive
        val direct = vfs.resolveSafePath(projectDir, rawPath)
        if (direct != null && direct.exists() && direct.isFile) return direct
        val normalized = vfs.normalizeToVfsRelativePath(rawPath)
        val normFile = vfs.resolveSafePath(projectDir, normalized)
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
            .filter { !it.name.startsWith(".") || it.name == ".github" }
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
        children.forEachIndexed { idx, child ->
            val isLast = idx == children.lastIndex
            val connector = if (isLast) "└── " else "├── "
            out.append(prefix).append(connector).append(child.name)
            if (child.isDirectory) out.append("/")
            else out.append(" (${DuskQuotaStatus.formatBytes(child.length())})")
            out.append('\n')
            if (child.isDirectory) {
                appendTree(child, prefix + if (isLast) "    " else "│   ", depth + 1, maxDepth, out)
            }
        }
    }

    private fun parseLineCountFlag(tokens: List<String>, defaultValue: Int): Int {
        tokens.forEachIndexed { idx, tok ->
            if ((tok == "-n" || tok == "-first" || tok == "-last") && idx + 1 < tokens.size) {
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
