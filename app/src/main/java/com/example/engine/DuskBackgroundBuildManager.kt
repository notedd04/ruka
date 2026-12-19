package com.example.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    private val _status = MutableStateFlow<DuskBackgroundBuildStatus?>(null)
    val status: StateFlow<DuskBackgroundBuildStatus?> = _status.asStateFlow()

    fun enqueueBuildAndCheck(
        projectId: String,
        files: Map<String, String>,
        dependencies: List<String> = emptyList(),
        isExplicitUserRetry: Boolean = false,
        onComplete: (DuskCompileReport) -> Unit = {}
    ) {
        scope.launch {
            _status.value = DuskBackgroundBuildStatus(
                projectId = projectId,
                stepLabel = "Preparing workspace",
                progressPercent = 10,
                isRunning = true
            )
            // Fetch approved dependencies off main thread
            var depFailure: String? = null
            dependencies.forEachIndexed { idx, dep ->
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = "Fetching $dep",
                    progressPercent = 20 + ((idx + 1) * 30 / dependencies.size.coerceAtLeast(1)),
                    isRunning = true
                )
                val fetched = depFetcher.fetchPackage(dep)
                if (fetched.isFailure && depFailure == null) {
                    depFailure = "Dependency '$dep' failed: ${fetched.exceptionOrNull()?.localizedMessage ?: "error"}"
                }
            }
            _status.value = DuskBackgroundBuildStatus(
                projectId = projectId,
                stepLabel = "Running checks",
                progressPercent = 75,
                isRunning = true
            )
            if (isExplicitUserRetry) {
                DuskProjectCompiler.resetRetryGuard(projectId)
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
                depFailure != null -> "Checks passed (dependency warning)"
                warnCount > 0 -> "Passed with $warnCount warning(s)"
                else -> "Checks passed (${report.projectKind})"
            }
            _status.value = DuskBackgroundBuildStatus(
                projectId = projectId,
                stepLabel = stepLabel,
                progressPercent = 100,
                isRunning = false,
                lastReport = report,
                errorMessage = if (!report.passed) report.findings.firstOrNull { it.severity == FindingSeverity.ERROR }?.message else depFailure
            )
            onComplete(report)
        }
    }

    fun clearStatus() {
        _status.value = null
    }
}
