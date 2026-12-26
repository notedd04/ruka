package com.example.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class DuskBackgroundBuildStatus(
    val projectId: String,
    val stepLabel: String,
    val progressPercent: Int,
    val isRunning: Boolean,
    val lastReport: DuskCompileReport? = null,
    val errorMessage: String? = null
)

/**
 * Runs Dusk file checks, dependency fetches, and preview bundling on background Dispatchers.IO threads
 * so UI and chat stream concise step progress instead of blocking or printing raw code dumps.
 */
class DuskBackgroundBuildManager(
    context: Context,
    private val vfs: AioSandboxVfs,
    private val depFetcher: DuskDependencyFetcher
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _status = MutableStateFlow<DuskBackgroundBuildStatus?>(null)
    val status: StateFlow<DuskBackgroundBuildStatus?> = _status.asStateFlow()

    fun enqueueBuildAndCheck(
        projectId: String,
        files: Map<String, String>,
        dependencies: List<String> = emptyList(),
        isExplicitUserRetry: Boolean = false,
        onComplete: (DuskCompileReport) -> Unit = {}
    ) {
        val job = scope.launch {
            try {
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = "Preparing workspace",
                    progressPercent = 10,
                    isRunning = true
                )
                // Fetch approved dependencies off main thread and mount into project VFS vendor/
                var depFailure: String? = null
                dependencies.forEachIndexed { idx, dep ->
                    _status.value = DuskBackgroundBuildStatus(
                        projectId = projectId,
                        stepLabel = "Fetching $dep",
                        progressPercent = 20 + ((idx + 1) * 30 / dependencies.size.coerceAtLeast(1)),
                        isRunning = true
                    )
                    val fetched = runCatching { depFetcher.fetchPackage(dep) }
                        .getOrElse { Result.failure(it) }
                    fetched.onSuccess { artifact ->
                        val ext = artifact.cachedFile.extension.lowercase().ifBlank { "js" }
                        if (ext in setOf("js", "mjs", "css", "json")) {
                            val safeName = dep.substringAfterLast('/').substringBefore('?').substringBefore('#')
                                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                .ifBlank { artifact.cachedFile.nameWithoutExtension }
                            val vendorRel = if (safeName.endsWith(".$ext", true)) "vendor/$safeName" else "vendor/$safeName.$ext"
                            runCatching {
                                val text = artifact.cachedFile.readText(Charsets.UTF_8)
                                vfs.syncSourceFileToVfs(projectId, vendorRel, text)
                            }
                        }
                    }.onFailure { err ->
                        if (depFailure == null) {
                            depFailure = "Dependency '$dep' failed: ${err.localizedMessage ?: "error"}"
                        }
                    }
                }
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = "Running checks",
                    progressPercent = 75,
                    isRunning = true
                )
                if (isExplicitUserRetry) {
                    runCatching { DuskProjectCompiler.resetRetryGuard(projectId) }
                }
                val report = DuskProjectCompiler.compileAndCheck(
                    projectId = projectId,
                    files = files,
                    isExplicitUserRetry = isExplicitUserRetry
                )
                val errCount = report.findings.count { it.severity == FindingSeverity.ERROR }
                val warnCount = report.findings.count { it.severity == FindingSeverity.WARNING }
                val stepLabel = when {
                    !report.passed -> "$errCount error(s) found (${report.projectKind})"
                    depFailure != null -> "FAILED_DEPS: dependency fetch failed (${report.projectKind})"
                    warnCount > 0 -> "Passed with $warnCount warning(s)"
                    else -> "Checks passed (${report.projectKind})"
                }
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = stepLabel,
                    progressPercent = 100,
                    isRunning = false,
                    lastReport = report,
                    errorMessage = if (!report.passed) {
                        report.findings.firstOrNull { it.severity == FindingSeverity.ERROR }?.message
                    } else {
                        depFailure
                    }
                )
                runCatching { onComplete(report) }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
                val failedReport = DuskCompileReport(
                    passed = false,
                    exitCode = 1,
                    durationMs = 0L,
                    contentHash = "",
                    findings = listOf(
                        DuskCheckFinding(
                            file = "",
                            line = 1,
                            message = "Build check interrupted: $msg",
                            severity = FindingSeverity.ERROR
                        )
                    ),
                    projectKind = "unknown"
                )
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = "Build check recovered from error",
                    progressPercent = 100,
                    isRunning = false,
                    lastReport = failedReport,
                    errorMessage = msg
                )
                runCatching { onComplete(failedReport) }
            } finally {
                activeJobs.remove(projectId, kotlin.coroutines.coroutineContext[Job])
            }
        }
        activeJobs.put(projectId, job)?.cancel()
    }

    fun clearStatus() {
        _status.value = null
    }
}
