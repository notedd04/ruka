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
 * Runs Dusk file generation, dependency fetches, and checks on background Dispatchers.IO threads
 * so chat streams concise step progress instead of raw code blocks.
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
            dependencies.forEachIndexed { idx, dep ->
                _status.value = DuskBackgroundBuildStatus(
                    projectId = projectId,
                    stepLabel = "Fetching $dep",
                    progressPercent = 20 + ((idx + 1) * 30 / dependencies.size.coerceAtLeast(1)),
                    isRunning = true
                )
                depFetcher.fetchPackage(dep)
            }
            _status.value = DuskBackgroundBuildStatus(
                projectId = projectId,
                stepLabel = "Running checks",
                progressPercent = 75,
                isRunning = true
            )
            val report = DuskProjectCompiler.compileAndCheck(projectId, files)
            _status.value = DuskBackgroundBuildStatus(
                projectId = projectId,
                stepLabel = if (report.passed) "Checks passed" else "${report.findings.size} issue(s) found",
                progressPercent = 100,
                isRunning = false,
                lastReport = report,
                errorMessage = if (!report.passed) report.findings.firstOrNull()?.message else null
            )
            onComplete(report)
        }
    }

    fun clearStatus() {
        _status.value = null
    }
}
