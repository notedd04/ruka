package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.engine.AiLanguageEngine
import com.example.engine.DiagnosticSeverity
import com.example.engine.LanguageExecutionState
import com.example.engine.LanguageTemplate
import com.example.engine.LanguageTraceStep
import com.example.ui.components.EmptyStudioState
import com.example.ui.components.SegmentedPillRow
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.components.VibrantStudioHeroBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageStudioScreen(
    source: String,
    initialInput: String,
    executionState: LanguageExecutionState,
    isRunning: Boolean,
    isSynthesizing: Boolean,
    catalog: List<CatalogModel>,
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    onSelectModel: (CatalogModel) -> Unit = {},
    onSourceChange: (String) -> Unit,
    onInputChange: (String) -> Unit,
    onLoadTemplate: (LanguageTemplate) -> Unit,
    onRunScript: () -> Unit,
    onStopScript: () -> Unit,
    onSynthesizeScript: (goal: String, model: CatalogModel) -> Unit,
    onSaveScriptToFiles: (name: String, code: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalAioVisualTokens.current
    var activeTab by remember { mutableIntStateOf(0) } // 0: Editor, 1: AST & Lint, 2: Live Trace
    var goalPrompt by remember { mutableStateOf("") }

    val synthModels = remember(catalog, connectedProviderIds, selectedModelId, selectedProviderId) {
        val eligible = catalog.filter {
            it.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds
        }.ifEmpty { catalog }
        eligible.filter {
            ModelCapability.CODING in it.capabilities ||
                it.providerId == ProviderId.GEMINI ||
                (it.providerId in connectedProviderIds && it.isFree)
        }.ifEmpty { eligible }
            .sortedWith(
                compareByDescending<CatalogModel> { it.id == selectedModelId && it.providerId == selectedProviderId }
                    .thenByDescending { it.providerId == ProviderId.GEMINI }
                    .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { it.isFree }
            )
    }
    var selectedSynthModel by remember(selectedModelId, selectedProviderId, synthModels) {
        mutableStateOf(
            synthModels.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
                ?: catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
                ?: synthModels.firstOrNull { it.id == "gemini-3.8-flash" }
                ?: synthModels.firstOrNull { it.id == "gemini-4-argon" }
                ?: synthModels.firstOrNull()
        )
    }

    val (parsedAst, diagnostics) = remember(source) { AiLanguageEngine.parse(source) }
    val tokenCount = remember(source) { AiLanguageEngine.tokenize(source).size }
    val errorCount = remember(diagnostics) { diagnostics.count { it.severity == DiagnosticSeverity.ERROR } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        val editorPane: @Composable (Modifier) -> Unit = { paneMod ->
            LazyColumn(
                modifier = paneMod,
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    VibrantStudioHeroBanner(
                        title = "Language",
                        subtitle = stringResource(R.string.language_studio_notice),
                        badge = ".AIO SYMBOLIC DSL",
                        studioIconKind = StudioIconKind.LANGUAGE,
                        style = StudioGradientStyle.AURORA
                    )
                }

                // Starter templates
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Workflow Templates",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiLanguageEngine.STARTER_TEMPLATES.forEach { tpl ->
                                FilterChip(
                                    selected = parsedAst.flowName.equals(
                                        AiLanguageEngine.parse(tpl.source).first.flowName,
                                        ignoreCase = true
                                    ),
                                    onClick = { onLoadTemplate(tpl) },
                                    label = { Text(tpl.title) },
                                    modifier = Modifier.testTag("lang_tpl_${tpl.id}")
                                )
                            }
                        }
                    }
                }

                // AI Synthesizer Bar
                item {
                    StudioCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Synthesize .aio with AI",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = SpaceGroteskFamily
                                )
                                Text(
                                    text = selectedSynthModel?.displayName ?: "Default",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.highlightRim
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                synthModels.take(6).forEach { m ->
                                    FilterChip(
                                        selected = selectedSynthModel?.id == m.id && selectedSynthModel?.providerId == m.providerId,
                                        onClick = {
                                            selectedSynthModel = m
                                            onSelectModel(m)
                                        },
                                        label = { Text(m.displayName, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = goalPrompt,
                                    onValueChange = { goalPrompt = it },
                                    placeholder = { Text("e.g. Fan out Gemini + OpenRouter (:free) to audit API schema") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("lang_synth_input")
                                )
                                Button(
                                    onClick = {
                                        selectedSynthModel?.let { m ->
                                            onSynthesizeScript(goalPrompt, m)
                                        }
                                    },
                                    enabled = !isSynthesizing && goalPrompt.isNotBlank() && selectedSynthModel != null,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("lang_synth_btn")
                                ) {
                                    if (isSynthesizing) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("Draft")
                                }
                            }
                        }
                    }
                }

                // Sigil Quick-Insert Toolbar + Monospace Code Editor
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "@agent" to "\n@agent reviewer = auto:reasoning",
                                ":=" to "result := ",
                                "|>>" to " |>> ",
                                "<||>" to "<||>(@analyst :: \"\$input\", @critic :: \"\$input\")",
                                "?[cond]" to "\n?[contains(\"risk\")] -> {\n  note := \"Check\"\n} : {\n  note := \"Clear\"\n}",
                                "~loop" to "\n~loop(max: 2, until: \"done\") {\n  draft := @analyst :: \"Refine \$last\"\n}",
                                "#mem.pin" to "\n#mem.pin verdict DECISION",
                                "web.search" to "\nfacts := web.search(\"\$input\")",
                                "emit" to "\nemit => { summary: String, verdict: String }"
                            ).forEach { (sigil, snippet) ->
                                FilterChip(
                                    selected = false,
                                    onClick = { onSourceChange(source + snippet) },
                                    label = {
                                        Text(
                                            text = sigil,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp
                                        )
                                    },
                                    modifier = Modifier.testTag("lang_sigil_${sigil.replace(Regex("[^a-zA-Z0-9]"), "_")}")
                                )
                            }
                        }

                        Surface(
                            color = tokens.codeSurface,
                            border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.34f)),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${parsedAst.flowName} · $tokenCount tokens · ${if (errorCount == 0) "AST OK" else "$errorCount err"}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = if (errorCount == 0) tokens.highlightRim else MaterialTheme.colorScheme.error
                                    )
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(source)) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, "Copy script", Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.72f))
                                    }
                                }
                                OutlinedTextField(
                                    value = source,
                                    onValueChange = onSourceChange,
                                    textStyle = TextStyle(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 19.sp,
                                        color = Color(0xFFF1F5F9)
                                    ),
                                    minLines = 11,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("lang_code_editor")
                                )
                            }
                        }
                    }
                }

                // Runtime Input & Run Controls
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = initialInput,
                            onValueChange = onInputChange,
                            label = { Text("Runtime Variable \$input") },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lang_runtime_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isRunning) {
                                Button(
                                    onClick = onStopScript,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("lang_stop_btn")
                                ) {
                                    Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Stop Run")
                                }
                            } else {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRunScript()
                                        if (!isWide) activeTab = 2
                                    },
                                    enabled = errorCount == 0,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("lang_run_btn")
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Execute Flow")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    val slug = parsedAst.flowName.lowercase()
                                        .replace(Regex("[^a-z0-9]+"), "_")
                                        .trim('_')
                                        .ifBlank { "workflow" }
                                    onSaveScriptToFiles("$slug.aio", source)
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("lang_save_file_btn")
                            ) {
                                Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save .aio")
                            }
                        }
                    }
                }
            }
        }

        val astPane: @Composable (Modifier) -> Unit = { paneMod ->
            LazyColumn(
                modifier = paneMod,
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    StudioCard(highlighted = true) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Parsed Symbolic AST",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = SpaceGroteskFamily
                            )
                            Surface(
                                color = tokens.codeSurface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = parsedAst.summarizeTree(),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp,
                                    color = tokens.highlightRim,
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(12.dp)
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                parsedAst.agents.forEach { binding ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "@${binding.alias} -> ${binding.modelSpec}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Static Diagnostics (${diagnostics.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SpaceGroteskFamily
                    )
                }

                if (diagnostics.isEmpty()) {
                    item {
                        StudioCard {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = tokens.highlightRim)
                                Text(
                                    text = "Zero syntax or binding warnings. Ready for execution.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                } else {
                    items(diagnostics) { diag ->
                        val isErr = diag.severity == DiagnosticSeverity.ERROR
                        StudioCard {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isErr) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                                    contentDescription = diag.severity.name,
                                    tint = if (isErr) MaterialTheme.colorScheme.error else tokens.glowPrimary
                                )
                                Column {
                                    Text(
                                        text = "Line ${diag.line} · ${diag.severity.name}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = if (isErr) MaterialTheme.colorScheme.error else tokens.highlightRim
                                    )
                                    Text(diag.message, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        val tracePane: @Composable (Modifier) -> Unit = { paneMod ->
            LazyColumn(
                modifier = paneMod,
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (executionState.error != null) {
                    item {
                        StudioCard {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                                Text(
                                    text = executionState.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                if (executionState.steps.isEmpty() && !isRunning) {
                    item {
                        EmptyStudioState(
                            icon = Icons.Outlined.PlayArrow,
                            title = "Ready to Execute",
                            subtitle = "Run the .aio script to fan out parallel models, branch dynamically, and emit structured JSON.",
                            actionLabel = "Execute Flow",
                            onAction = onRunScript
                        )
                    }
                }

                if (isRunning) {
                    item {
                        StudioCard(highlighted = true) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Executing coroutine AST pipeline...",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tokens.highlightRim
                                )
                            }
                        }
                    }
                }

                items(executionState.steps, key = { it.id }) { step ->
                    LanguageTraceCard(step)
                }

                if (executionState.emittedJson.isNotBlank()) {
                    item {
                        StudioCard(highlighted = true) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "emit => JSON Output",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = tokens.highlightRim
                                    )
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(executionState.emittedJson)) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, "Copy emitted JSON", Modifier.size(16.dp))
                                    }
                                }
                                Surface(
                                    color = tokens.codeSurface,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = executionState.emittedJson,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = Color(0xFFE2E8F0),
                                        modifier = Modifier
                                            .horizontalScroll(rememberScrollState())
                                            .padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            if (!isWide) {
                SegmentedPillRow(
                    items = listOf(
                        "editor" to "Editor",
                        "ast" to "AST & Lint",
                        "trace" to "Live Trace"
                    ),
                    selectedIndex = activeTab,
                    onSelect = { activeTab = it },
                    testTagPrefix = "lang_tab"
                )
            }

            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    editorPane(Modifier.weight(1.05f).fillMaxHeight())
                    Column(modifier = Modifier.weight(0.95f).fillMaxHeight()) {
                        SegmentedPillRow(
                            items = listOf("trace" to "Live Trace", "ast" to "AST & Lint"),
                            selectedIndex = if (activeTab == 1) 1 else 0,
                            onSelect = { activeTab = if (it == 1) 1 else 2 },
                            testTagPrefix = "lang_side_tab"
                        )
                        if (activeTab == 1) {
                            astPane(Modifier.weight(1f).fillMaxWidth())
                        } else {
                            tracePane(Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                }
            } else {
                when (activeTab) {
                    0 -> editorPane(Modifier.weight(1f).fillMaxWidth())
                    1 -> astPane(Modifier.weight(1f).fillMaxWidth())
                    else -> tracePane(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun LanguageTraceCard(step: LanguageTraceStep) {
    val tokens = LocalAioVisualTokens.current
    StudioCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when (step.status) {
                                    "ERROR" -> MaterialTheme.colorScheme.error
                                    "PINNED" -> tokens.glowPrimary
                                    else -> tokens.highlightRim
                                }
                            )
                    )
                    Text(
                        text = "L${step.line} · ${step.label}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${step.durationMs}ms",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "${step.providerInfo} · ${step.status}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.highlightRim
            )
            if (step.outputPreview.isNotBlank()) {
                Text(
                    text = step.outputPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
