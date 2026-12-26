package com.example.engine

import com.example.data.local.AioDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class ShellExecOutput(
    val exitCode: Int,
    val output: String,
    val summary: String,
    val currentCwd: String = "/projects"
)

/**
 * Dusk Virtual OS Shell Engine (`shell(cmd)` + interactive Dusk Terminal).
 * Rooted at clean `/projects/<slug>/` virtual OS paths with `/home/dusk/`, `/usr/share/dusk/`, `/tmp/`,
 * environment variable expansion (`$PROJECT`, `$PROJECT_DIR`, `$PWD`, `aio env`),
 * cross-project path routing, system elevation gating for `/etc`/`/usr`/`/boot`,
 * and full `aio project|attach|plan|check` + `dusk doctor` commands.
 */
class AioLocalShellEngine(
    private val vfs: AioSandboxVfs,
    private val db: AioDatabase,
    private val fileCache: ProjectFileCacheRepository,
    private val patchEngine: AioPatchEngine,
    private val planManager: PlanRoadmapManager? = null
) {
    companion object {
        private const val MAX_OUTPUT_CHARS = 5_800
        private const val MAX_SLICE_LINES = 250
        private const val CWD_STATE_FILE = ".dusk_cwd"
        private val PROTECTED_SYSTEM_PREFIXES = listOf("/etc", "/boot", "/sys", "/bin", "/sbin", "/usr")
    }

    private sealed class VirtualLocation {
        data class ProjectDir(val projectId: String, val slug: String, val projectRoot: File, val relPath: String) : VirtualLocation()
        data class SystemDir(val virtualRoot: String, val physicalRoot: File, val relPath: String, val readOnly: Boolean) : VirtualLocation()
    }

    private sealed class ResolvedTarget {
        data class Valid(
            val virtualPath: String,
            val physicalFile: File,
            val targetProjectId: String?,
            val targetProjectRoot: File?,
            val relInProject: String?,
            val readOnly: Boolean
        ) : ResolvedTarget()

        data class ElevationRequired(val virtualPath: String, val reason: String) : ResolvedTarget()
        data class Invalid(val message: String) : ResolvedTarget()
    }

    suspend fun getProjectCwdDisplay(projectId: String): String = withContext(Dispatchers.IO) {
        val dir = vfs.projectDir(projectId)
        formatCwd(projectId, dir)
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
            return@withContext ShellExecOutput(1, "dusk: empty command", "Empty shell command", formatCwd(projectId, projectDir))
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
        val effectiveExit = lastExit
        ShellExecOutput(
            exitCode = effectiveExit,
            output = combined,
            summary = if (effectiveExit == 0) {
                "dusk ok: ${cmdTrimmed.take(48)}"
            } else {
                "dusk exit=$effectiveExit: ${cmdTrimmed.take(48)}"
            },
            currentCwd = formatCwd(projectId, projectDir)
        )
    }

    private fun readCwdState(defaultProjectId: String, defaultProjectDir: File): VirtualLocation {
        val f = File(defaultProjectDir, CWD_STATE_FILE)
        val raw = if (f.exists()) runCatching { f.readText().trim() }.getOrDefault("") else ""
        if (raw.isBlank() || raw == ".") {
            return VirtualLocation.ProjectDir(defaultProjectId, defaultProjectDir.name, defaultProjectDir, "")
        }
        if (raw.startsWith("@abs:")) {
            val vPath = vfs.normalizeVirtualDisplayPath(raw.removePrefix("@abs:").trim())
            val resolved = resolveVirtualLocation(defaultProjectId, defaultProjectDir, vPath)
            if (resolved != null) return resolved
        }
        val resolved = vfs.resolveSafePath(defaultProjectDir, raw)
        return if (resolved != null && resolved.exists() && resolved.isDirectory) {
            VirtualLocation.ProjectDir(
                projectId = defaultProjectId,
                slug = defaultProjectDir.name,
                projectRoot = defaultProjectDir,
                relPath = resolved.relativeTo(defaultProjectDir).path.replace('\\', '/')
            )
        } else {
            VirtualLocation.ProjectDir(defaultProjectId, defaultProjectDir.name, defaultProjectDir, "")
        }
    }

    private fun writeCwdState(defaultProjectDir: File, virtualPath: String) {
        val norm = vfs.normalizeVirtualDisplayPath(virtualPath).trim()
        val f = File(defaultProjectDir, CWD_STATE_FILE)
        val defaultRootPath = "/projects/${defaultProjectDir.name}"
        if (norm.isBlank() || norm == defaultRootPath || norm == "$defaultRootPath/") {
            f.delete()
            return
        }
        if (norm.startsWith("$defaultRootPath/")) {
            f.writeText(norm.removePrefix("$defaultRootPath/").trim('/'))
        } else {
            f.writeText("@abs:$norm")
        }
    }

    private fun formatCwd(defaultProjectId: String, defaultProjectDir: File): String {
        return when (val loc = readCwdState(defaultProjectId, defaultProjectDir)) {
            is VirtualLocation.ProjectDir ->
                if (loc.relPath.isBlank()) "/projects/${loc.slug}" else "/projects/${loc.slug}/${loc.relPath}"
            is VirtualLocation.SystemDir ->
                if (loc.relPath.isBlank()) loc.virtualRoot else "${loc.virtualRoot}/${loc.relPath}"
        }
    }

    private fun activePhysicalDir(defaultProjectId: String, defaultProjectDir: File): File {
        return when (val loc = readCwdState(defaultProjectId, defaultProjectDir)) {
            is VirtualLocation.ProjectDir ->
                if (loc.relPath.isBlank()) loc.projectRoot else File(loc.projectRoot, loc.relPath).takeIf { it.exists() && it.isDirectory } ?: loc.projectRoot
            is VirtualLocation.SystemDir ->
                if (loc.relPath.isBlank()) loc.physicalRoot else File(loc.physicalRoot, loc.relPath).takeIf { it.exists() && it.isDirectory } ?: loc.physicalRoot
        }
    }

    private fun resolveVirtualLocation(
        defaultProjectId: String,
        defaultProjectDir: File,
        virtualAbsPath: String
    ): VirtualLocation? {
        val norm = normalizeAbsPosixPath(vfs.normalizeVirtualDisplayPath(virtualAbsPath))
        return when {
            norm == "/projects" -> null
            norm.startsWith("/projects/") -> {
                val rest = norm.removePrefix("/projects/")
                val slugPart = rest.substringBefore('/').trim()
                val relPart = rest.substringAfter('/', "").trim('/')
                val resolvedSlug = vfs.findProjectSlugByIdOrSlug(slugPart) ?: return null
                val dir = File(vfs.workRoot, resolvedSlug)
                if (!dir.exists() || !dir.isDirectory) return null
                val targetManifestFile = File(dir, AioSandboxVfs.MANIFEST_FILENAME)
                val targetPid = if (targetManifestFile.exists()) {
                    VfsManifest.fromJson(runCatching { targetManifestFile.readText() }.getOrDefault(""))?.projectId ?: resolvedSlug
                } else if (resolvedSlug == defaultProjectDir.name) defaultProjectId else resolvedSlug
                val phys = if (relPart.isBlank()) dir else File(dir, relPart)
                if (!phys.exists() || !phys.isDirectory) return null
                VirtualLocation.ProjectDir(targetPid, dir.name, dir, relPart)
            }
            norm == "/home/dusk" || norm.startsWith("/home/dusk/") -> {
                val rel = norm.removePrefix("/home/dusk").trim('/')
                val phys = if (rel.isBlank()) vfs.homeDuskDir else File(vfs.homeDuskDir, rel)
                if (!phys.exists() || !phys.isDirectory) return null
                VirtualLocation.SystemDir("/home/dusk", vfs.homeDuskDir, rel, readOnly = false)
            }
            norm == "/usr/share/dusk" || norm.startsWith("/usr/share/dusk/") -> {
                val rel = norm.removePrefix("/usr/share/dusk").trim('/')
                val phys = if (rel.isBlank()) vfs.usrShareDuskDir else File(vfs.usrShareDuskDir, rel)
                if (!phys.exists() || !phys.isDirectory) return null
                VirtualLocation.SystemDir("/usr/share/dusk", vfs.usrShareDuskDir, rel, readOnly = true)
            }
            norm == "/tmp" || norm.startsWith("/tmp/") -> {
                val rel = norm.removePrefix("/tmp").trim('/')
                val phys = if (rel.isBlank()) vfs.tmpDir else File(vfs.tmpDir, rel)
                if (!phys.exists() || !phys.isDirectory) return null
                VirtualLocation.SystemDir("/tmp", vfs.tmpDir, rel, readOnly = false)
            }
            else -> null
        }
    }

    private fun resolveTarget(
        defaultProjectId: String,
        defaultProjectDir: File,
        rawPath: String,
        forMutation: Boolean = false
    ): ResolvedTarget {
        val expanded = expandEnvVars(rawPath.trim().replace('\\', '/'), defaultProjectId, defaultProjectDir)
        val mapped = vfs.normalizeVirtualDisplayPath(expanded)
        val curCwd = formatCwd(defaultProjectId, defaultProjectDir)

        val candidateVirtual = when {
            mapped.isBlank() || mapped == "." -> curCwd
            mapped == "~" -> "/projects/${defaultProjectDir.name}"
            mapped.startsWith("~/") -> "/projects/${defaultProjectDir.name}/" + mapped.removePrefix("~/")
            mapped.startsWith("/") -> normalizeAbsPosixPath(mapped)
            else -> normalizeAbsPosixPath("$curCwd/$mapped")
        }

        if (forMutation && isProtectedSystemPath(candidateVirtual)) {
            return ResolvedTarget.ElevationRequired(
                virtualPath = candidateVirtual,
                reason = "Protected Dusk OS path '$candidateVirtual' requires explicit user confirmation."
            )
        }

        return when {
            candidateVirtual == "/projects" -> ResolvedTarget.Valid(
                virtualPath = "/projects",
                physicalFile = vfs.workRoot,
                targetProjectId = null,
                targetProjectRoot = null,
                relInProject = null,
                readOnly = false
            )
            candidateVirtual.startsWith("/projects/") -> {
                val rest = candidateVirtual.removePrefix("/projects/")
                val slugPart = rest.substringBefore('/').trim()
                val relPart = rest.substringAfter('/', "").trim('/')
                val resolvedSlug = vfs.findProjectSlugByIdOrSlug(slugPart)
                    ?: return ResolvedTarget.Invalid("Unknown project '/projects/$slugPart'")
                val projRoot = File(vfs.workRoot, resolvedSlug)
                if (!projRoot.exists()) return ResolvedTarget.Invalid("Project directory '/projects/$resolvedSlug' does not exist")
                val targetPid = if (resolvedSlug == defaultProjectDir.name) defaultProjectId else {
                    val mFile = File(projRoot, AioSandboxVfs.MANIFEST_FILENAME)
                    if (mFile.exists()) {
                        VfsManifest.fromJson(runCatching { mFile.readText() }.getOrDefault(""))?.projectId ?: resolvedSlug
                    } else resolvedSlug
                }
                val phys = if (relPart.isBlank()) projRoot else {
                    vfs.resolveSafePath(projRoot, relPart)
                        ?: return ResolvedTarget.Invalid("Path escapes sandbox: '$rawPath'")
                }
                ResolvedTarget.Valid(
                    virtualPath = if (relPart.isBlank()) "/projects/$resolvedSlug" else "/projects/$resolvedSlug/$relPart",
                    physicalFile = phys,
                    targetProjectId = targetPid,
                    targetProjectRoot = projRoot,
                    relInProject = relPart,
                    readOnly = false
                )
            }
            candidateVirtual == "/home/dusk" || candidateVirtual.startsWith("/home/dusk/") -> {
                val rel = candidateVirtual.removePrefix("/home/dusk").trim('/')
                val phys = if (rel.isBlank()) vfs.homeDuskDir else File(vfs.homeDuskDir, rel)
                if (!isUnderRoot(vfs.homeDuskDir, phys)) return ResolvedTarget.Invalid("Path escapes /home/dusk")
                ResolvedTarget.Valid(candidateVirtual, phys, null, null, null, readOnly = false)
            }
            candidateVirtual == "/usr/share/dusk" || candidateVirtual.startsWith("/usr/share/dusk/") -> {
                val rel = candidateVirtual.removePrefix("/usr/share/dusk").trim('/')
                val phys = if (rel.isBlank()) vfs.usrShareDuskDir else File(vfs.usrShareDuskDir, rel)
                if (!isUnderRoot(vfs.usrShareDuskDir, phys)) return ResolvedTarget.Invalid("Path escapes /usr/share/dusk")
                ResolvedTarget.Valid(candidateVirtual, phys, null, null, null, readOnly = true)
            }
            candidateVirtual == "/tmp" || candidateVirtual.startsWith("/tmp/") -> {
                val rel = candidateVirtual.removePrefix("/tmp").trim('/')
                val phys = if (rel.isBlank()) vfs.tmpDir else File(vfs.tmpDir, rel)
                if (!isUnderRoot(vfs.tmpDir, phys)) return ResolvedTarget.Invalid("Path escapes /tmp")
                ResolvedTarget.Valid(candidateVirtual, phys, null, null, null, readOnly = false)
            }
            isProtectedSystemPath(candidateVirtual) -> {
                ResolvedTarget.ElevationRequired(
                    virtualPath = candidateVirtual,
                    reason = "System path '$candidateVirtual' requires user confirmation."
                )
            }
            else -> ResolvedTarget.Invalid("Path '$candidateVirtual' is outside Dusk Virtual OS roots (/projects, /home/dusk, /usr/share/dusk, /tmp)")
        }
    }

    private fun isProtectedSystemPath(virtualPath: String): Boolean {
        val norm = virtualPath.trim().lowercase()
        return PROTECTED_SYSTEM_PREFIXES.any { prefix ->
            norm == prefix || norm.startsWith("$prefix/")
        }
    }

    private fun isUnderRoot(root: File, candidate: File): Boolean {
        val r = root.canonicalPath
        val c = candidate.canonicalPath
        return c == r || c.startsWith(r + File.separator)
    }

    private fun normalizeAbsPosixPath(path: String): String {
        val stack = mutableListOf<String>()
        path.split('/').forEach { seg ->
            when (seg) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack += seg
            }
        }
        return "/" + stack.joinToString("/")
    }

    private fun expandEnvVars(input: String, projectId: String, projectDir: File): String {
        if (!input.contains('$')) return input
        val cwd = formatCwd(projectId, projectDir)
        return input
            .replace("\${PROJECT_DIR}", "/projects/${projectDir.name}")
            .replace("\$PROJECT_DIR", "/projects/${projectDir.name}")
            .replace("\${PROJECT_ID}", projectId)
            .replace("\$PROJECT_ID", projectId)
            .replace("\${PROJECT}", projectDir.name)
            .replace("\$PROJECT", projectDir.name)
            .replace("\${PWD}", cwd)
            .replace("\$PWD", cwd)
            .replace("\${HOME}", "/home/dusk")
            .replace("\$HOME", "/home/dusk")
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
        val cwd = formatCwd(projectId, projectDir)
        val segments = splitOutsideQuotes(rawCmd, '|').map { it.trim() }.filter { it.isNotBlank() }
        val redirIdx = rawCmd.indexOf(" > ")
        if (redirIdx > 0 && segments.size == 1) {
            val left = rawCmd.substring(0, redirIdx).trim()
            val rightPath = rawCmd.substring(redirIdx + 3).trim().trim('"', '\'')
            val tokens = tokenizeArgs(left)
            if (tokens.firstOrNull()?.lowercase() in setOf("echo", "write-output")) {
                val payload = tokens.drop(1).joinToString(" ") { expandEnvVars(it, projectId, projectDir) }
                return when (val dst = resolveTarget(projectId, projectDir, rightPath, forMutation = true)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(
                        exitCode = 126,
                        output = "[ELEVATION_REQUIRED:${dst.virtualPath}:${dst.reason}]",
                        summary = "Elevation required: ${dst.virtualPath}",
                        currentCwd = cwd
                    )
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "dusk: ${dst.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        if (dst.targetProjectId != null && !dst.relInProject.isNullOrBlank()) {
                            val out = patchEngine.writeFile(
                                projectId = dst.targetProjectId,
                                filePath = dst.relInProject,
                                newContent = payload,
                                rewriteReason = "dusk shell redirect"
                            )
                            ShellExecOutput(if (out.success) 0 else 1, out.message, "wrote ${dst.virtualPath}", cwd)
                        } else {
                            dst.physicalFile.parentFile?.mkdirs()
                            dst.physicalFile.writeText(payload)
                            ShellExecOutput(0, "wrote ${dst.virtualPath}", "wrote ${dst.virtualPath}", cwd)
                        }
                    }
                }
            }
        }

        if (segments.isEmpty()) return ShellExecOutput(1, "dusk: empty segment", "Empty command", cwd)
        var current = executeBaseCommand(projectId, projectDir, segments.first())
        for (pipeSeg in segments.drop(1)) {
            if (current.exitCode != 0) break
            current = applyPipeFilter(current.output, pipeSeg, formatCwd(projectId, projectDir))
        }
        return current
    }

    private fun splitOutsideQuotes(input: String, delimiter: Char): List<String> {
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                c == '\\' && inDouble && i + 1 < input.length -> {
                    cur.append(c).append(input[i + 1])
                    i += 2
                    continue
                }
                c == '\'' && !inDouble -> { inSingle = !inSingle; cur.append(c) }
                c == '"' && !inSingle -> { inDouble = !inDouble; cur.append(c) }
                c == delimiter && !inSingle && !inDouble -> {
                    parts += cur.toString()
                    cur.setLength(0)
                }
                else -> cur.append(c)
            }
            i++
        }
        parts += cur.toString()
        return parts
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
        "get-childitem-env", "printenv" -> "env"
        "help", "get-help" -> "help"
        else -> raw.lowercase()
    }

    private suspend fun executeBaseCommand(
        projectId: String,
        projectDir: File,
        rawCmd: String
    ): ShellExecOutput {
        val tokens = tokenizeArgs(rawCmd)
        val cwd = formatCwd(projectId, projectDir)
        if (tokens.isEmpty()) return ShellExecOutput(1, "empty command", "empty", cwd)
        val cmd = normalizePowerShellAlias(tokens[0])
        val args = tokens.drop(1).map { expandEnvVars(it, projectId, projectDir) }

        return when (cmd) {
            "clear" -> ShellExecOutput(0, "__DUSK_CLEAR__", "clear", cwd)

            "help" -> ShellExecOutput(
                0,
                """
                Dusk Virtual OS · AIO v${com.example.BuildConfig.VERSION_NAME} (/projects/<slug>/ · POSIX + PowerShell + AIO CLI)
                Navigation : pwd/gl, cd/sl <dir|/projects/<slug>|/home/dusk|/usr/share/dusk|/tmp>, ls/dir/gci [-la], tree [depth], find [-name glob], env
                Files      : cat/gc <file>, head/tail [-n], sed -n 'a,bp', touch/ni, mkdir, cp, mv, rm/ri, wc, stat, grep/rg/sls
                Storage    : df [-h], du [-sh] (4.00 GB Sparse DUSK_SYS)
                AIO CLI    : aio env | aio project <new|info|set|validate|icon|favorite|tag|list|run|open|export|import> | aio attach <path> | aio plan <create|update|show> | aio check
                Dusk OS    : dusk doctor | dusk status | dusk init <tpl> [title] | dusk check | dusk map | dusk history | dusk rollback
                Git        : git status | diff | log
                """.trimIndent(),
                "dusk help",
                cwd
            )

            "pwd" -> ShellExecOutput(0, cwd, "pwd", cwd)

            "env" -> ShellExecOutput(0, formatEnvBlock(projectId, projectDir), "env", cwd)

            "cd" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") }.orEmpty()
                if (targetArg.isBlank() || targetArg == "~") {
                    writeCwdState(projectDir, "/projects/${projectDir.name}")
                    val nextCwd = formatCwd(projectId, projectDir)
                    return ShellExecOutput(0, nextCwd, "cd ~", nextCwd)
                }
                if (targetArg == "/") {
                    writeCwdState(projectDir, "/projects/${projectDir.name}")
                    val nextCwd = formatCwd(projectId, projectDir)
                    return ShellExecOutput(0, nextCwd, "cd /", nextCwd)
                }
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = false)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(1, "cd: protected path '${resolved.virtualPath}'", "protected", cwd)
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "cd: ${resolved.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        if (!resolved.physicalFile.exists() || !resolved.physicalFile.isDirectory) {
                            ShellExecOutput(1, "cd: '$targetArg': Not a directory", "not a directory", cwd)
                        } else if (resolved.virtualPath == "/projects") {
                            ShellExecOutput(0, "/projects (pass a slug like `cd /projects/${projectDir.name}`)", "cd /projects", cwd)
                        } else {
                            writeCwdState(projectDir, resolved.virtualPath)
                            val nextCwd = formatCwd(projectId, projectDir)
                            ShellExecOutput(0, nextCwd, "cd ${resolved.virtualPath}", nextCwd)
                        }
                    }
                }
            }

            "echo" -> ShellExecOutput(0, args.joinToString(" "), "echo", cwd)

            "ls" -> {
                val showHidden = args.any { it.startsWith("-") && ('a' in it || 'l' in it || "force" in it.lowercase()) }
                val targetArg = args.firstOrNull { !it.startsWith("-") } ?: "."
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = false)) {
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "ls: ${resolved.message}", "invalid path", cwd)
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(1, "ls: ${resolved.reason}", "protected", cwd)
                    is ResolvedTarget.Valid -> {
                        val target = resolved.physicalFile
                        if (!target.exists()) {
                            return ShellExecOutput(1, "ls: cannot access '$targetArg': No such file or directory", "not found", cwd)
                        }
                        if (target.isFile) {
                            return ShellExecOutput(0, "${target.name} (${DuskQuotaStatus.formatBytes(target.length())})", "ls file", cwd)
                        }
                        val children = target.listFiles()?.toList().orEmpty()
                            .filter { showHidden || !it.name.startsWith(".") }
                            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name })
                        val listing = if (children.isEmpty()) "(empty directory)" else {
                            children.joinToString("\n") { f ->
                                if (f.isDirectory) "${f.name}/" else "${f.name} (${DuskQuotaStatus.formatBytes(f.length())})"
                            }
                        }
                        ShellExecOutput(0, listing, "ls ${children.size} items", cwd)
                    }
                }
            }

            "tree" -> {
                val maxDepth = args.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull()?.coerceIn(1, 6) ?: 4
                val rootStart = activePhysicalDir(projectId, projectDir)
                val out = buildString {
                    append(cwd).append("/\n")
                    appendTree(rootStart, "", depth = 0, maxDepth = maxDepth, out = this)
                }.trimEnd()
                ShellExecOutput(0, out, "tree", cwd)
            }

            "df" -> {
                val q = vfs.computeQuotaStatus(pruneIfNeeded = false)
                val pct = String.format(Locale.US, "%.2f%%", q.usedPercent)
                val out = buildString {
                    append("Filesystem      Size      Used      Avail     Use%  Mounted on\n")
                    append(
                        String.format(
                            Locale.US,
                            "%-14s  %-8s  %-8s  %-8s  %-5s /projects\n",
                            "DUSK_SYS",
                            q.formattedMax(),
                            q.formattedUsed(),
                            q.formattedRemaining(),
                            pct
                        )
                    )
                    append("Projects: ${q.projectCount} | Source Files: ${q.fileCount} | Snapshots: ${q.snapshotCount}")
                }
                ShellExecOutput(0, out, "df /projects", cwd)
            }

            "du" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") } ?: "."
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = false)) {
                    is ResolvedTarget.Valid -> {
                        if (!resolved.physicalFile.exists()) return ShellExecOutput(1, "du: '$targetArg': No such path", "not found", cwd)
                        val total = resolved.physicalFile.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        ShellExecOutput(0, "${DuskQuotaStatus.formatBytes(total)}\t${resolved.virtualPath}", "du $targetArg", cwd)
                    }
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(1, "du: ${resolved.reason}", "protected", cwd)
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "du: ${resolved.message}", "invalid path", cwd)
                }
            }

            "cat" -> {
                val targetArg = args.firstOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "cat: missing file operand", "missing path", cwd)
                val target = resolveReadableFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "cat: '$targetArg': No such file in Dusk sandbox", "not found", cwd)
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
                ShellExecOutput(0, body.trimEnd(), "cat $targetArg", cwd)
            }

            "head", "tail" -> {
                val n = parseLineCountFlag(args, 40).coerceIn(1, MAX_SLICE_LINES)
                val targetArg = args.lastOrNull { !it.startsWith("-") && it.toIntOrNull() == null }
                    ?: return ShellExecOutput(1, "$cmd: missing file operand", "missing path", cwd)
                val target = resolveReadableFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "$cmd: '$targetArg': No such file", "not found", cwd)
                val lines = target.readText().replace("\r\n", "\n").lines()
                val startIdx = if (cmd == "head") 0 else (lines.size - n).coerceAtLeast(0)
                val endIdx = if (cmd == "head") minOf(n, lines.size) else lines.size
                val out = buildString {
                    for (i in startIdx until endIdx) {
                        append(i + 1).append(" | ").append(lines[i]).append('\n')
                    }
                }
                ShellExecOutput(0, out.trimEnd(), "$cmd $targetArg", cwd)
            }

            "sed" -> {
                val expr = args.firstOrNull { it.endsWith("p") && it.contains(",") }
                    ?: return ShellExecOutput(1, "sed: only bounded line slices like `sed -n '1,120p' file` are supported", "invalid sed", cwd)
                val targetArg = args.lastOrNull { !it.startsWith("-") && !it.endsWith("p") }
                    ?: return ShellExecOutput(1, "sed: missing file path", "missing path", cwd)
                val parts = expr.removeSuffix("p").split(',')
                val startLine = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceAtLeast(1)
                    ?: return ShellExecOutput(1, "sed: invalid start line", "invalid sed", cwd)
                val endLine = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceAtLeast(startLine) ?: startLine
                val target = resolveReadableFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "sed: '$targetArg': No such file", "not found", cwd)
                val lines = target.readText().replace("\r\n", "\n").lines()
                val clampedEnd = minOf(endLine, startLine + MAX_SLICE_LINES - 1, lines.size)
                val out = buildString {
                    for (ln in startLine..clampedEnd) {
                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                    }
                    append("[L$startLine-$clampedEnd of ${lines.size}]")
                }
                ShellExecOutput(0, out.trimEnd(), "sed L$startLine-$clampedEnd", cwd)
            }

            "wc" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "wc: missing file operand", "missing path", cwd)
                val target = resolveReadableFile(projectId, projectDir, targetArg)
                    ?: return ShellExecOutput(1, "wc: '$targetArg': No such file", "not found", cwd)
                val text = target.readText()
                val lines = text.replace("\r\n", "\n").lines().size
                val bytes = text.toByteArray(Charsets.UTF_8).size
                ShellExecOutput(0, "$lines lines, $bytes bytes ($targetArg)", "wc $targetArg", cwd)
            }

            "stat" -> {
                val targetArg = args.firstOrNull()
                    ?: return ShellExecOutput(1, "stat: missing file operand", "missing path", cwd)
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = false)) {
                    is ResolvedTarget.Valid -> {
                        val t = resolved.physicalFile
                        if (!t.exists()) return ShellExecOutput(1, "stat: '$targetArg': No such file", "not found", cwd)
                        val hash = if (t.isFile) ProjectFileCacheRepository.sha256Hex(t.readText()).take(12) else "-"
                        ShellExecOutput(0, "path=${resolved.virtualPath} type=${if (t.isDirectory) "dir" else "file"} bytes=${t.length()} sha256=$hash", "stat $targetArg", cwd)
                    }
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(1, "stat: ${resolved.reason}", "protected", cwd)
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "stat: ${resolved.message}", "invalid path", cwd)
                }
            }

            "find" -> {
                val nameGlob = args.windowed(2, 1).firstOrNull { it[0] == "-name" || it[0] == "-filter" }?.getOrNull(1)
                val regex = nameGlob?.let {
                    Regex("^" + Regex.escape(it).replace("\\*", ".*").replace("\\?", ".") + "$", RegexOption.IGNORE_CASE)
                }
                val startRoot = activePhysicalDir(projectId, projectDir)
                val baseRoot = when (val loc = readCwdState(projectId, projectDir)) {
                    is VirtualLocation.ProjectDir -> loc.projectRoot
                    is VirtualLocation.SystemDir -> loc.physicalRoot
                }
                val found = startRoot.walkTopDown()
                    .filter { it != startRoot && !it.path.contains("${File.separator}.history") && !it.name.startsWith(".dusk") }
                    .filter { regex == null || regex.matches(it.name) }
                    .map { it.relativeTo(baseRoot).path.replace('\\', '/') }
                    .sorted()
                    .take(100)
                    .toList()
                ShellExecOutput(0, found.joinToString("\n").ifBlank { "(no matches)" }, "find ${found.size}", cwd)
            }

            "grep", "rg" -> {
                val ignoreCase = "-i" in args || !args.contains("-caseSensitive")
                val positional = args.filter { !it.startsWith("-") }
                val pattern = positional.firstOrNull()
                    ?: return ShellExecOutput(1, "$cmd: missing search pattern", "missing pattern", cwd)
                val scopeArg = positional.getOrNull(1)
                val baseRoot = when (val loc = readCwdState(projectId, projectDir)) {
                    is VirtualLocation.ProjectDir -> loc.projectRoot
                    is VirtualLocation.SystemDir -> loc.physicalRoot
                }
                val files = if (scopeArg != null) {
                    val f = resolveReadableFile(projectId, projectDir, scopeArg)
                        ?: return ShellExecOutput(1, "$cmd: '$scopeArg': No such file", "not found", cwd)
                    listOf(f)
                } else {
                    activePhysicalDir(projectId, projectDir).walkTopDown()
                        .filter { it.isFile && !it.path.contains("${File.separator}.history") && it.length() < 600_000L }
                        .toList()
                }
                val hits = mutableListOf<String>()
                for (f in files) {
                    val rel = runCatching { f.relativeTo(baseRoot).path.replace('\\', '/') }.getOrDefault(f.name)
                    val lines = runCatching { f.readText().replace("\r\n", "\n").lines() }.getOrDefault(emptyList())
                    lines.forEachIndexed { idx, line ->
                        if (line.contains(pattern, ignoreCase = ignoreCase) && hits.size < 80) {
                            hits += "$rel:${idx + 1}:${line.trim().take(160)}"
                        }
                    }
                }
                val body = if (hits.isEmpty()) "(no matches for '$pattern')" else hits.joinToString("\n")
                ShellExecOutput(0, body, "$cmd ${hits.size} hit(s)", cwd)
            }

            "mkdir" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "mkdir: missing directory name", "missing path", cwd)
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = true)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(
                        126,
                        "[ELEVATION_REQUIRED:${resolved.virtualPath}:${resolved.reason}]",
                        "Elevation required: ${resolved.virtualPath}",
                        cwd
                    )
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "mkdir: ${resolved.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        if (resolved.readOnly) return ShellExecOutput(126, "[ELEVATION_REQUIRED:${resolved.virtualPath}:Read-only system share]", "read-only", cwd)
                        resolved.physicalFile.mkdirs()
                        ShellExecOutput(0, "created ${resolved.virtualPath}/", "mkdir $targetArg", cwd)
                    }
                }
            }

            "touch" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "touch: missing file operand", "missing path", cwd)
                val isDir = args.any { it.equals("Directory", true) || it == "-d" }
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = true)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(
                        126,
                        "[ELEVATION_REQUIRED:${resolved.virtualPath}:${resolved.reason}]",
                        "Elevation required: ${resolved.virtualPath}",
                        cwd
                    )
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "touch: ${resolved.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        if (resolved.readOnly) return ShellExecOutput(126, "[ELEVATION_REQUIRED:${resolved.virtualPath}:Read-only system share]", "read-only", cwd)
                        if (isDir) {
                            resolved.physicalFile.mkdirs()
                        } else {
                            resolved.physicalFile.parentFile?.mkdirs()
                            if (!resolved.physicalFile.exists()) resolved.physicalFile.writeText("") else resolved.physicalFile.setLastModified(System.currentTimeMillis())
                        }
                        ShellExecOutput(0, "touched ${resolved.virtualPath}", "touch $targetArg", cwd)
                    }
                }
            }

            "cp" -> {
                val positional = args.filter { !it.startsWith("-") }
                if (positional.size < 2) return ShellExecOutput(1, "cp: usage cp <src> <dst>", "invalid cp", cwd)
                val src = resolveReadableFile(projectId, projectDir, positional[0])
                    ?: return ShellExecOutput(1, "cp: '${positional[0]}': not found", "not found", cwd)
                when (val dst = resolveTarget(projectId, projectDir, positional[1], forMutation = true)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(
                        126,
                        "[ELEVATION_REQUIRED:${dst.virtualPath}:${dst.reason}]",
                        "Elevation required: ${dst.virtualPath}",
                        cwd
                    )
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "cp: ${dst.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        if (dst.readOnly) return ShellExecOutput(126, "[ELEVATION_REQUIRED:${dst.virtualPath}:Read-only system share]", "read-only", cwd)
                        val finalDst = if (dst.physicalFile.isDirectory) File(dst.physicalFile, src.name) else dst.physicalFile
                        finalDst.parentFile?.mkdirs()
                        src.copyTo(finalDst, overwrite = true)
                        ShellExecOutput(0, "copied -> ${dst.virtualPath}", "cp", cwd)
                    }
                }
            }

            "mv" -> {
                val positional = args.filter { !it.startsWith("-") }
                if (positional.size < 2) return ShellExecOutput(1, "mv: usage mv <src> <dst>", "invalid mv", cwd)
                val src = resolveTarget(projectId, projectDir, positional[0], forMutation = true)
                val dst = resolveTarget(projectId, projectDir, positional[1], forMutation = true)
                if (src is ResolvedTarget.ElevationRequired) {
                    return ShellExecOutput(126, "[ELEVATION_REQUIRED:${src.virtualPath}:${src.reason}]", "elevation required", cwd)
                }
                if (dst is ResolvedTarget.ElevationRequired) {
                    return ShellExecOutput(126, "[ELEVATION_REQUIRED:${dst.virtualPath}:${dst.reason}]", "elevation required", cwd)
                }
                if (src !is ResolvedTarget.Valid || !src.physicalFile.exists() ||
                    src.physicalFile.name in setOf(AioSandboxVfs.MANIFEST_FILENAME, AioSandboxVfs.LEGACY_MANIFEST_FILENAME)
                ) {
                    return ShellExecOutput(1, "mv: cannot move '${positional[0]}'", "not found", cwd)
                }
                if (dst !is ResolvedTarget.Valid || dst.readOnly) {
                    return ShellExecOutput(1, "mv: invalid destination '${positional[1]}'", "invalid path", cwd)
                }
                val finalDst = if (dst.physicalFile.isDirectory) File(dst.physicalFile, src.physicalFile.name) else dst.physicalFile
                finalDst.parentFile?.mkdirs()
                if (!src.physicalFile.renameTo(finalDst)) {
                    src.physicalFile.copyRecursively(finalDst, overwrite = true)
                    src.physicalFile.deleteRecursively()
                }
                ShellExecOutput(0, "moved -> ${dst.virtualPath}", "mv", cwd)
            }

            "rm" -> {
                val targetArg = args.lastOrNull { !it.startsWith("-") }
                    ?: return ShellExecOutput(1, "rm: missing path", "missing path", cwd)
                val recursive = args.any { it.startsWith("-") && ('r' in it || 'R' in it || "recurse" in it.lowercase()) }
                when (val resolved = resolveTarget(projectId, projectDir, targetArg, forMutation = true)) {
                    is ResolvedTarget.ElevationRequired -> ShellExecOutput(
                        126,
                        "[ELEVATION_REQUIRED:${resolved.virtualPath}:${resolved.reason}]",
                        "Elevation required: ${resolved.virtualPath}",
                        cwd
                    )
                    is ResolvedTarget.Invalid -> ShellExecOutput(1, "rm: ${resolved.message}", "invalid path", cwd)
                    is ResolvedTarget.Valid -> {
                        val target = resolved.physicalFile
                        if (!target.exists()) return ShellExecOutput(1, "rm: '$targetArg': No such file", "not found", cwd)
                        if (resolved.readOnly || target == resolved.targetProjectRoot ||
                            target.name in setOf(AioSandboxVfs.MANIFEST_FILENAME, AioSandboxVfs.LEGACY_MANIFEST_FILENAME)
                        ) {
                            return ShellExecOutput(1, "rm: protected manifest or workspace root cannot be removed via rm", "protected", cwd)
                        }
                        val deleted = if (target.isDirectory) {
                            if (!recursive && target.listFiles()?.isNotEmpty() == true) {
                                return ShellExecOutput(1, "rm: '${resolved.virtualPath}' is non-empty (pass -rf)", "is directory", cwd)
                            }
                            target.deleteRecursively()
                        } else {
                            target.delete()
                        }
                        if (deleted) vfs.computeQuotaStatus(pruneIfNeeded = false)
                        ShellExecOutput(if (deleted) 0 else 1, if (deleted) "removed ${resolved.virtualPath}" else "rm: failed", "rm $targetArg", cwd)
                    }
                }
            }

            "git" -> executeGitSubcommand(projectId, projectDir, args)

            "aio", "dusk" -> executeDuskSubcommand(projectId, projectDir, args)

            else -> ShellExecOutput(
                1,
                "dusk: command '$cmd' not recognized. Run `help`, `aio project info`, or `dusk doctor`.",
                "unsupported command",
                cwd
            )
        }
    }

    private fun formatEnvBlock(projectId: String, projectDir: File): String {
        val cwd = formatCwd(projectId, projectDir)
        return buildString {
            appendLine("PROJECT=${projectDir.name}")
            appendLine("PROJECT_ID=$projectId")
            appendLine("PROJECT_DIR=/projects/${projectDir.name}")
            appendLine("PWD=$cwd")
            appendLine("HOME=/home/dusk")
            appendLine("SCHEMA_PATH=/usr/share/dusk/schema/project.schema.json")
            append("DUSK_CONTAINER=DUSK_SYS (4.00 GB sparse)")
        }
    }

    private suspend fun executeGitSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "status"
        val cwd = formatCwd(projectId, projectDir)
        return when (sub) {
            "status" -> {
                val manifest = vfs.readManifest(projectId)
                val historyCount = vfs.listHistory(projectId, 50).size
                val fileCount = projectDir.walkTopDown().count { it.isFile && !it.path.contains(".history") && !it.name.startsWith(".dusk") }
                ShellExecOutput(
                    0,
                    "project=${manifest?.slug ?: projectDir.name} backend=${manifest?.storageBackend ?: "github"} remote=${manifest?.remoteRef?.ifBlank { "unlinked" } ?: "unlinked"} rev=r${manifest?.currentRevision ?: 1} patches=${manifest?.patchCount ?: 0} files=$fileCount snapshots=$historyCount entry=${manifest?.normalizedMainPath() ?: "src/index.html"}",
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
        val cwd = formatCwd(projectId, projectDir)
        val activeLoc = readCwdState(projectId, projectDir)
        val effectiveProjectId = (activeLoc as? VirtualLocation.ProjectDir)?.projectId ?: projectId
        val effectiveDir = (activeLoc as? VirtualLocation.ProjectDir)?.projectRoot ?: projectDir

        return when (sub) {
            "ls", "tree", "df", "du", "env" -> executeBaseCommand(effectiveProjectId, effectiveDir, sub)

            "project" -> executeAioProjectSubcommand(effectiveProjectId, effectiveDir, args.drop(1), cwd)

            "attach" -> executeAioAttachSubcommand(effectiveProjectId, effectiveDir, args.drop(1), cwd)

            "plan" -> executeAioPlanSubcommand(effectiveProjectId, effectiveDir, args.drop(1), cwd)

            "doctor" -> executeDuskDoctor(effectiveProjectId, effectiveDir, cwd)

            "status", "info" -> {
                val manifest = vfs.readManifest(effectiveProjectId)
                val quota = vfs.computeQuotaStatus(pruneIfNeeded = false)
                val files = vfs.listProjectFiles(effectiveProjectId)
                val out = buildString {
                    append("Dusk Virtual OS · Container DUSK_SYS (4.00 GB Sparse)\n")
                    append("Root: /projects/${manifest?.slug ?: effectiveDir.name}/ | Origin: ${manifest?.projectOriginBaseUrl() ?: ""}\n")
                    append("Used: ${quota.formattedUsed()} / ${quota.formattedMax()} (${String.format(Locale.US, "%.2f%%", quota.usedPercent)}) | Projects: ${quota.projectCount}\n")
                    append("Project: ${manifest?.title ?: effectiveDir.name} (id=${manifest?.projectId ?: effectiveProjectId}, rev=r${manifest?.currentRevision ?: 1}, status=${manifest?.status ?: "active"})\n")
                    append("Storage Backend: ${manifest?.storageBackend ?: "dusk_local"}")
                    val remoteRef = manifest?.remoteRef.orEmpty()
                    if (remoteRef.isNotBlank()) append(" ($remoteRef)")
                    append("\nEntry: ${manifest?.normalizedMainPath() ?: "src/index.html"} | Files: ${files.size}")
                    val movedTo = manifest?.movedToProjectId.orEmpty()
                    if (movedTo.isNotBlank()) {
                        append("\nLineage: Moved -> $movedTo (${manifest?.movedNote.orEmpty()})")
                    }
                }
                ShellExecOutput(0, out, "dusk status", cwd)
            }

            "init", "scaffold" -> {
                val tpl = args.getOrNull(1)?.lowercase() ?: "web"
                val title = args.drop(2).joinToString(" ").ifBlank {
                    vfs.readManifest(effectiveProjectId)?.title ?: "Dusk Project"
                }
                val existingBackend = vfs.readManifest(effectiveProjectId)?.storageBackend?.takeIf { it.isNotBlank() } ?: "dusk_local"
                val created = vfs.scaffoldCleanProject(effectiveProjectId, title, tpl, existingBackend)
                created.forEach { rel ->
                    vfs.readFileContent(effectiveProjectId, rel)?.let { content ->
                        fileCache.cacheFile(effectiveProjectId, rel, content, markRead = true)
                    }
                }
                ShellExecOutput(
                    0,
                    "Scaffolded Clean Architecture '$tpl' workspace at /projects/${effectiveDir.name}/ (${created.size} modular files):\n" +
                        created.joinToString("\n") { "  - $it" },
                    "dusk init $tpl",
                    cwd
                )
            }

            "map" -> {
                val files = fileCache.listProjectFiles(effectiveProjectId)
                val rendered = RepoMapBuilder.renderRepoMap(files, tokenBudget = 1200)
                ShellExecOutput(0, rendered, "dusk map", cwd)
            }

            "spec", "roadmap", "walkthrough" -> {
                val fileName = when (sub) {
                    "spec" -> "docs/spec.md"
                    "roadmap" -> "docs/ROADMAP.md"
                    else -> "docs/WALKTHROUGH.md"
                }
                val f = File(effectiveDir, fileName)
                ShellExecOutput(0, if (f.exists()) f.readText() else "($fileName not written yet)", "dusk $sub", cwd)
            }

            "history" -> {
                val items = vfs.listHistory(effectiveProjectId, 15)
                val body = if (items.isEmpty()) "(no snapshots in .history/)" else {
                    items.joinToString("\n") { s ->
                        "${s.id} | ${s.relativePath} | hash=${s.contentHash.take(8)} | ${s.reason}"
                    }
                }
                ShellExecOutput(0, body, "dusk history", cwd)
            }

            "rollback" -> {
                val snapId = args.getOrNull(1).orEmpty().ifBlank { "latest" }
                val outcome = patchEngine.rollbackFile(effectiveProjectId, snapId)
                ShellExecOutput(
                    exitCode = if (outcome.success) 0 else 1,
                    output = outcome.message,
                    summary = if (outcome.success) "dusk rollback" else "rollback failed",
                    currentCwd = cwd
                )
            }

            "check" -> {
                val targetArg = args.getOrNull(1)
                val manifest = vfs.readManifest(effectiveProjectId)
                if (targetArg != null) {
                    val file = resolveReadableFile(effectiveProjectId, effectiveDir, targetArg)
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
                    val (manifestOk, manifestIssues) = vfs.validateProject(effectiveProjectId)
                    // Spec §14: Bookkeeping is not code. Exclude .aio, .history, logs, and hidden files
                    val files = vfs.listProjectFiles(effectiveProjectId).filter {
                        !it.relativePath.startsWith(".aio/") &&
                        !it.relativePath.startsWith(".history/") &&
                        !it.relativePath.startsWith("logs/") &&
                        it.language in setOf("html", "js", "css", "aio", "kt", "kts", "xml", "json")
                    }
                    if (files.isEmpty()) {
                        return ShellExecOutput(
                            if (manifestOk) 0 else 1,
                            if (manifestOk) "aio check PASS (manifest ok; no source files yet)" else "aio check FAIL: ${manifestIssues.joinToString("; ")}",
                            "aio check",
                            cwd
                        )
                    }
                    val allIssues = mutableListOf<String>()
                    var warnings = 0
                    var passedAll = manifestOk
                    if (!manifestOk) manifestIssues.forEach { allIssues += "- [ERROR] project.aio: $it" }
                    files.forEach { entry ->
                        val text = vfs.readFileContent(effectiveProjectId, entry.relativePath).orEmpty()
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
                    val compileFiles = vfs.readTextFilesForCompile(effectiveProjectId)
                    val compileReport = DuskProjectCompiler.compileAndCheck(
                        projectId = effectiveProjectId,
                        files = compileFiles,
                        isExplicitUserRetry = true
                    )
                    if (!compileReport.passed) {
                        passedAll = false
                        compileReport.findings.filter { it.severity == FindingSeverity.ERROR }.forEach { f ->
                            val entryLine = "- [ERROR] ${f.file}:${f.line}: ${f.message}"
                            if (entryLine !in allIssues) allIssues += entryLine
                        }
                    }
                    warnings += compileReport.findings.count { it.severity == FindingSeverity.WARNING }
                    // Spec §14: A failing check with no findings is itself a bug and is reported as one
                    if (!passedAll && allIssues.isEmpty()) {
                        allIssues += "- [ERROR] internal: check failed with 0 findings (checker bug)"
                    }
                    val summaryMsg = if (passedAll) {
                        "aio check PASS (${files.size} file(s) verified, kind=${compileReport.projectKind}, warnings=$warnings, hash=${compileReport.contentHash.take(8)}, entry=${manifest?.normalizedMainPath() ?: "src/index.html"})"
                    } else {
                        "aio check FAIL (${allIssues.size} error(s) across ${files.size} files, kind=${compileReport.projectKind}, hash=${compileReport.contentHash.take(8)}):\n" + allIssues.joinToString("\n")
                    }
                    ShellExecOutput(if (passedAll) 0 else 1, summaryMsg, "aio check", cwd)
                }
            }

            else -> ShellExecOutput(
                1,
                "dusk: unknown subcommand '$sub'. Try project, attach, plan, check, doctor, status, env, df, tree, init, map, history, rollback.",
                "dusk error",
                cwd
            )
        }
    }

    private suspend fun executeAioProjectSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>,
        cwd: String
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "info"
        val rest = args.drop(1)
        return when (sub) {
            "new" -> {
                var template = "web-app"
                val titleParts = mutableListOf<String>()
                var i = 0
                while (i < rest.size) {
                    when (rest[i]) {
                        "--type", "--template", "-t" -> {
                            template = rest.getOrNull(i + 1).orEmpty().ifBlank { "web-app" }
                            i += 2
                        }
                        else -> {
                            titleParts += rest[i]
                            i++
                        }
                    }
                }
                val title = titleParts.joinToString(" ").ifBlank { "New AIO Project" }
                val newId = "proj_${UUID.randomUUID().toString().take(8)}"
                val created = vfs.scaffoldCleanProject(newId, title, template)
                val m = vfs.readManifest(newId)
                val slug = m?.slug ?: vfs.resolveProjectSlug(newId, title)
                ShellExecOutput(
                    0,
                    "Created project '${m?.title ?: title}' at /projects/$slug/ (id=$newId, ${created.size} files)\n" +
                        "[[AIO_ATTACH:${AioSandboxVfs.buildAioFileUri(newId, AioSandboxVfs.MANIFEST_FILENAME, 1)}|New project]]",
                    "aio project new $slug",
                    cwd
                )
            }

            "info" -> {
                val targetKey = rest.firstOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: projectId
                val m = vfs.readManifest(targetKey)
                    ?: return ShellExecOutput(1, "aio project info: project '$targetKey' not found", "not found", cwd)
                val out = buildString {
                    appendLine("id       : ${m.projectId}")
                    appendLine("slug     : ${m.slug}")
                    appendLine("path     : /projects/${m.slug}/")
                    appendLine("origin   : ${m.projectOriginBaseUrl()}")
                    appendLine("name     : ${m.title}")
                    appendLine("type     : ${m.category} (runtime=${m.runtime})")
                    appendLine("version  : r${m.currentRevision} (${m.patchCount} patches)")
                    appendLine("run.main : ${m.normalizedMainPath()}")
                    appendLine("icon     : ${m.iconPath}")
                    appendLine("favorite : ${m.favorite}")
                    appendLine("tags     : ${if (m.tags.isEmpty()) "(none)" else m.tags.joinToString(", ")}")
                    appendLine("backend  : ${m.storageBackend} ${if (m.remoteRef.isNotBlank()) "(${m.remoteRef})" else ""}")
                    append("status   : ${m.status}")
                }
                ShellExecOutput(0, out.trimEnd(), "aio project info ${m.slug}", cwd)
            }

            "set" -> {
                val key = rest.getOrNull(0)?.trim().orEmpty()
                val value = rest.drop(1).joinToString(" ").trim()
                if (key.isBlank() || value.isBlank()) {
                    return ShellExecOutput(1, "usage: aio project set <key> <value>", "invalid args", cwd)
                }
                val res = vfs.setManifestKey(projectId, key, value)
                if (res.isSuccess) {
                    val m = res.getOrThrow()
                    ShellExecOutput(0, "Updated project.aio ($key=$value) · r${m.currentRevision}", "aio project set", cwd)
                } else {
                    ShellExecOutput(1, "aio project set failed: ${res.exceptionOrNull()?.message}", "manifest error", cwd)
                }
            }

            "validate" -> {
                val (ok, issues) = vfs.validateProject(projectId)
                if (ok) {
                    ShellExecOutput(0, "project.aio VALID (/projects/${projectDir.name}/project.aio)", "project valid", cwd)
                } else {
                    ShellExecOutput(1, "project.aio INVALID:\n" + issues.joinToString("\n") { "- $it" }, "project invalid", cwd)
                }
            }

            "icon" -> {
                val iconRel = rest.firstOrNull()?.trim().orEmpty()
                if (iconRel.isBlank()) return ShellExecOutput(1, "usage: aio project icon <relative-path>", "missing path", cwd)
                val res = vfs.setManifestKey(projectId, "icon", iconRel)
                if (res.isSuccess) ShellExecOutput(0, "Set project icon -> ${res.getOrThrow().iconPath}", "aio project icon", cwd)
                else ShellExecOutput(1, res.exceptionOrNull()?.message ?: "failed", "icon error", cwd)
            }

            "favorite", "fav", "star" -> {
                val cur = vfs.readManifest(projectId)?.favorite ?: false
                val targetVal = when (rest.firstOrNull()?.lowercase()) {
                    "on", "true", "1", "yes" -> true
                    "off", "false", "0", "no" -> false
                    else -> !cur
                }
                val res = vfs.setManifestKey(projectId, "favorite", targetVal.toString())
                if (res.isSuccess) ShellExecOutput(0, "favorite=${res.getOrThrow().favorite}", "aio project favorite", cwd)
                else ShellExecOutput(1, "failed to toggle favorite", "favorite error", cwd)
            }

            "tag" -> {
                val op = rest.getOrNull(0)?.lowercase() ?: "list"
                val tag = rest.getOrNull(1)?.trim().orEmpty()
                val cur = vfs.readManifest(projectId)?.tags.orEmpty()
                when (op) {
                    "add" -> {
                        if (tag.isBlank()) return ShellExecOutput(1, "usage: aio project tag add <tag>", "missing tag", cwd)
                        val next = (cur + tag).distinct()
                        vfs.updateManifest(projectId) { it.copy(tags = next) }
                        ShellExecOutput(0, "tags: ${next.joinToString(", ")}", "tag add", cwd)
                    }
                    "rm", "remove" -> {
                        val next = cur.filterNot { it.equals(tag, ignoreCase = true) }
                        vfs.updateManifest(projectId) { it.copy(tags = next) }
                        ShellExecOutput(0, "tags: ${next.joinToString(", ").ifBlank { "(none)" }}", "tag rm", cwd)
                    }
                    else -> ShellExecOutput(0, "tags: ${cur.joinToString(", ").ifBlank { "(none)" }}", "tag list", cwd)
                }
            }

            "list", "ls" -> {
                val onlyFav = "--favorites" in rest || "--fav" in rest
                val typeFilter = rest.windowed(2, 1).firstOrNull { it[0] == "--type" }?.getOrNull(1)?.lowercase()
                val items = vfs.listAllProjectManifests()
                    .filter { !onlyFav || it.favorite }
                    .filter { typeFilter == null || it.category.lowercase() == typeFilter }
                val out = if (items.isEmpty()) "(no matching projects)" else {
                    items.joinToString("\n") { m ->
                        val fav = if (m.favorite) "★ " else ""
                        "$fav/projects/${m.slug}/ · ${m.title} [${m.category} · r${m.currentRevision} · ${m.status}]"
                    }
                }
                ShellExecOutput(0, out, "aio project list (${items.size})", cwd)
            }

            "run", "open" -> {
                val m = vfs.readManifest(projectId)
                    ?: return ShellExecOutput(1, "aio project $sub: project.aio not found", "missing manifest", cwd)
                val uri = AioSandboxVfs.buildAioFileUri(m.projectId, m.normalizedMainPath(), m.currentRevision)
                ShellExecOutput(
                    0,
                    "Ready to launch ${m.title} (${m.projectOriginBaseUrl()}${m.normalizedMainPath()})\n" +
                        "[[AIO_ATTACH:${AioSandboxVfs.buildAioFileUri(m.projectId, AioSandboxVfs.MANIFEST_FILENAME, m.currentRevision)}|Open ${m.title}]]\n" +
                        "uri=$uri",
                    "aio project $sub",
                    cwd
                )
            }

            "export" -> {
                val m = vfs.readManifest(projectId)
                val slug = m?.slug ?: projectDir.name
                val asZip = rest.any { it.equals("--zip", true) || it.equals("zip", true) || it.equals("-z", true) }
                val ext = if (asZip) "zip" else "aiop"
                val bytes = if (asZip) vfs.exportProjectZip(projectId) else vfs.exportProjectAiop(projectId)
                val outFile = File(projectDir, "dist/$slug.$ext").apply { parentFile?.mkdirs() }
                outFile.writeBytes(bytes)
                val uri = AioSandboxVfs.buildAioFileUri(m?.projectId ?: projectId, "dist/$slug.$ext", m?.currentRevision ?: 1)
                ShellExecOutput(
                    0,
                    "Exported /projects/$slug/dist/$slug.$ext (${DuskQuotaStatus.formatBytes(bytes.size.toLong())})\n" +
                        "[[AIO_ATTACH:$uri|Exported .$ext package]]",
                    "aio project export",
                    cwd
                )
            }

            "import" -> {
                val argPath = rest.firstOrNull()?.trim()
                    ?: return ShellExecOutput(1, "usage: aio project import <file.aiop>", "missing path", cwd)
                val f = resolveReadableFile(projectId, projectDir, argPath)
                    ?: return ShellExecOutput(1, "aio project import: '$argPath' not found", "not found", cwd)
                val res = vfs.importProjectAiop(f.readBytes())
                if (res.isSuccess) {
                    val m = res.getOrThrow()
                    ShellExecOutput(
                        0,
                        "Imported '${m.title}' into /projects/${m.slug}/ (id=${m.projectId})\n" +
                            "[[AIO_ATTACH:${AioSandboxVfs.buildAioFileUri(m.projectId, AioSandboxVfs.MANIFEST_FILENAME, m.currentRevision)}|Imported project]]",
                        "aio project import",
                        cwd
                    )
                } else {
                    ShellExecOutput(1, "aio project import failed: ${res.exceptionOrNull()?.message}", "import error", cwd)
                }
            }

            else -> ShellExecOutput(1, "aio project: unknown subcommand '$sub'", "project error", cwd)
        }
    }

    private suspend fun executeAioAttachSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>,
        cwd: String
    ): ShellExecOutput {
        val rawPath = args.firstOrNull()?.trim().orEmpty()
        if (rawPath.isBlank()) return ShellExecOutput(1, "usage: aio attach <path> [note]", "missing path", cwd)
        val note = args.drop(1).joinToString(" ").trim()
        val f = resolveReadableFile(projectId, projectDir, rawPath)
            ?: return ShellExecOutput(1, "aio attach: '$rawPath' not found in workspace", "not found", cwd)
        val rel = runCatching { f.relativeTo(projectDir).path.replace('\\', '/') }
            .getOrElse { AioSandboxVfs.stripResPrefix(rawPath) }
        val manifest = vfs.readManifest(projectId)
        val rev = manifest?.currentRevision ?: 1
        val uri = AioSandboxVfs.buildAioFileUri(manifest?.projectId ?: projectId, rel, rev)
        val marker = "[[AIO_ATTACH:$uri${if (note.isNotBlank()) "|$note" else ""}]]"
        return ShellExecOutput(0, marker, "aio attach $rel@r$rev", cwd)
    }

    private suspend fun executeAioPlanSubcommand(
        projectId: String,
        projectDir: File,
        args: List<String>,
        cwd: String
    ): ShellExecOutput {
        val sub = args.firstOrNull()?.lowercase() ?: "show"
        val mgr = planManager
        if (mgr == null) {
            val f = File(projectDir, if (sub == "plan") "docs/PLAN.md" else "docs/ROADMAP.md")
            return ShellExecOutput(0, if (f.exists()) f.readText() else "(no roadmap yet)", "aio plan $sub", cwd)
        }
        return when (sub) {
            "show", "status" -> {
                val st = mgr.loadOrRehydrate(projectId)
                ShellExecOutput(0, mgr.formatRoadmapForDisplay(st), "aio plan show", cwd)
            }
            "approve" -> {
                val res = mgr.approvePlan(projectId)
                ShellExecOutput(if (res.ok) 0 else 1, res.message, "aio plan approve", cwd)
            }
            "retry" -> {
                val pointId = args.getOrNull(1)?.trim().orEmpty()
                if (pointId.isBlank()) {
                    return ShellExecOutput(1, "usage: aio plan retry <P1>", "missing pointId", cwd)
                }
                val st = mgr.retryBlockedPoint(projectId, pointId)
                ShellExecOutput(0, mgr.formatRoadmapForDisplay(st), "aio plan retry $pointId", cwd)
            }
            "skip" -> {
                val pointId = args.getOrNull(1)?.trim().orEmpty()
                if (pointId.isBlank()) {
                    return ShellExecOutput(1, "usage: aio plan skip <P1> [reason]", "missing pointId", cwd)
                }
                val reason = args.drop(2).joinToString(" ").trim().ifBlank { "Skipped via shell" }
                val res = mgr.skipBlockedPoint(projectId, pointId, reason)
                ShellExecOutput(if (res.ok) 0 else 1, res.message, "aio plan skip $pointId", cwd)
            }
            "update" -> {
                val pointId = args.getOrNull(1)?.trim().orEmpty()
                val rawStatus = args.getOrNull(2)?.trim()?.lowercase().orEmpty()
                val status = when (rawStatus) {
                    "done", "x", "completed" -> PlanPointStatus.DONE
                    "in_progress", "active", "/" -> PlanPointStatus.IN_PROGRESS
                    "blocked", "!" -> PlanPointStatus.BLOCKED
                    "skipped", "-" -> PlanPointStatus.SKIPPED
                    "pending" -> PlanPointStatus.PENDING
                    else -> null
                }
                if (pointId.isBlank() || status == null) {
                    return ShellExecOutput(1, "usage: aio plan update <P1> <in_progress|done|blocked|skipped> [evidence]", "invalid args", cwd)
                }
                val evidence = args.drop(3).joinToString(" ").trim()
                val res = mgr.updatePlanPoint(
                    projectId = projectId,
                    pointId = pointId,
                    action = "status",
                    requestedStatus = status,
                    evidence = evidence,
                    verificationCheck = { pt ->
                        val checkCmd = pt.checkHint.trim().ifBlank { "aio check" }
                        if (checkCmd.lowercase().startsWith("aio plan")) {
                            false to "Recursive 'aio plan' check command is not allowed"
                        } else {
                            val checkRes = execute(projectId, checkCmd)
                            (checkRes.exitCode == 0) to (evidence.ifBlank { checkRes.summary })
                        }
                    }
                )
                ShellExecOutput(if (res.ok) 0 else 1, res.message, "aio plan update $pointId", cwd)
            }
            else -> {
                val docFile = File(projectDir, "docs/PLAN.md")
                ShellExecOutput(0, if (docFile.exists()) docFile.readText() else "(docs/PLAN.md not written yet)", "aio plan", cwd)
            }
        }
    }

    private suspend fun executeDuskDoctor(
        projectId: String,
        projectDir: File,
        cwd: String
    ): ShellExecOutput {
        val (validManifest, issues) = vfs.validateProject(projectId)
        val manifests = vfs.listAllProjectManifests()
        val quota = vfs.computeQuotaStatus(pruneIfNeeded = false)
        val schemaExists = File(vfs.usrShareDuskDir, "schema/project.schema.json").exists()
        val idxExists = File(vfs.varCacheDuskDir, "projects.idx").exists()
        val out = buildString {
            appendLine("Dusk Doctor Diagnostics")
            appendLine("- Active root     : /projects/${projectDir.name}/")
            appendLine("- Manifest check  : ${if (validManifest) "PASS" else "FAIL (${issues.joinToString("; ")})"}")
            appendLine("- System schema   : ${if (schemaExists) "OK (/usr/share/dusk/schema/project.schema.json)" else "MISSING"}")
            appendLine("- Manifest index  : ${if (idxExists) "OK (${manifests.size} projects indexed)" else "REBUILT (${manifests.size})"}")
            append("- Dusk Quota      : ${quota.formattedUsed()} / ${quota.formattedMax()} (${quota.fileCount} files, ${quota.snapshotCount} snapshots)")
        }
        return ShellExecOutput(if (validManifest && schemaExists) 0 else 1, out, "dusk doctor", cwd)
    }

    private suspend fun resolveReadableFile(projectId: String, projectDir: File, rawPath: String): File? {
        when (val resolved = resolveTarget(projectId, projectDir, rawPath, forMutation = false)) {
            is ResolvedTarget.Valid -> {
                if (resolved.physicalFile.exists() && resolved.physicalFile.isFile) return resolved.physicalFile
            }
            else -> Unit
        }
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
