package com.example.engine

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderRegistry
import com.example.data.local.AioDatabase
import com.example.data.local.KnowledgeNodeEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject
import java.util.UUID

enum class TokenKind {
    DIRECTIVE,   // @flow, @agent, #goal, #mem.pin, emit
    SYMBOLIC_OP, // :=, |>>, <||>, ::, ->, =>, ?[], ~loop
    KEYWORD,     // web.search, tts, let
    IDENTIFIER,
    STRING,
    NUMBER,
    PUNCTUATION, // ( ) { } [ ] , :
    COMMENT,
    UNKNOWN
}

data class LanguageToken(
    val kind: TokenKind,
    val lexeme: String,
    val line: Int,
    val column: Int
)

enum class DiagnosticSeverity { INFO, WARNING, ERROR }

data class LanguageDiagnostic(
    val line: Int,
    val column: Int,
    val severity: DiagnosticSeverity,
    val message: String
)

sealed interface LanguageStmt {
    val line: Int

    data class AgentBinding(
        override val line: Int,
        val alias: String,
        val modelSpec: String
    ) : LanguageStmt

    data class VarAssign(
        override val line: Int,
        val target: String,
        val expr: LanguageExpr
    ) : LanguageStmt

    data class MemPin(
        override val line: Int,
        val varName: String,
        val kind: String
    ) : LanguageStmt

    data class ConditionalBlock(
        override val line: Int,
        val condition: String,
        val thenBranch: List<LanguageStmt>,
        val elseBranch: List<LanguageStmt>
    ) : LanguageStmt

    data class LoopBlock(
        override val line: Int,
        val maxIterations: Int,
        val untilPattern: String,
        val body: List<LanguageStmt>
    ) : LanguageStmt

    data class EmitSchema(
        override val line: Int,
        val fields: Map<String, String>
    ) : LanguageStmt
}

sealed interface LanguageExpr {
    data class Literal(val value: String) : LanguageExpr
    data class VarRef(val name: String) : LanguageExpr
    data class AgentInvoke(val alias: String, val promptTemplate: String) : LanguageExpr
    data class WebSearch(val queryTemplate: String) : LanguageExpr
    data class VoiceSpeak(val textTemplate: String, val preset: String) : LanguageExpr
    data class PipeChain(val stages: List<LanguageExpr>) : LanguageExpr
    data class ParallelFork(val branches: List<LanguageExpr>) : LanguageExpr
}

data class LanguageAst(
    val flowName: String,
    val goal: String,
    val agents: List<LanguageStmt.AgentBinding>,
    val statements: List<LanguageStmt>
) {
    fun summarizeTree(): String = buildString {
        appendLine("@flow \"$flowName\"")
        if (goal.isNotBlank()) appendLine("  #goal \"$goal\"")
        agents.forEach { appendLine("  @agent ${it.alias} = ${it.modelSpec}") }
        statements.forEach { appendStmtSummary(it, indent = "  ") }
    }.trim()

    private fun StringBuilder.appendStmtSummary(stmt: LanguageStmt, indent: String) {
        when (stmt) {
            is LanguageStmt.AgentBinding -> appendLine("$indent@agent ${stmt.alias} = ${stmt.modelSpec}")
            is LanguageStmt.VarAssign -> appendLine("$indent${stmt.target} := ${summarizeExpr(stmt.expr)}")
            is LanguageStmt.MemPin -> appendLine("$indent#mem.pin ${stmt.varName} [${stmt.kind}]")
            is LanguageStmt.ConditionalBlock -> {
                appendLine("$indent?[${stmt.condition}] ->")
                stmt.thenBranch.forEach { appendStmtSummary(it, "$indent  ") }
                if (stmt.elseBranch.isNotEmpty()) {
                    appendLine("$indent:")
                    stmt.elseBranch.forEach { appendStmtSummary(it, "$indent  ") }
                }
            }
            is LanguageStmt.LoopBlock -> {
                appendLine("$indent~loop(max:${stmt.maxIterations}${if (stmt.untilPattern.isNotBlank()) ", until:\"${stmt.untilPattern}\"" else ""})")
                stmt.body.forEach { appendStmtSummary(it, "$indent  ") }
            }
            is LanguageStmt.EmitSchema -> {
                appendLine("${indent}emit => { ${stmt.fields.entries.joinToString(", ") { "${it.key}: ${it.value}" }} }")
            }
        }
    }

    private fun summarizeExpr(expr: LanguageExpr): String = when (expr) {
        is LanguageExpr.Literal -> "\"${expr.value.take(40)}\""
        is LanguageExpr.VarRef -> "$${expr.name}"
        is LanguageExpr.AgentInvoke -> "@${expr.alias} :: \"${expr.promptTemplate.take(36)}\""
        is LanguageExpr.WebSearch -> "web.search(\"${expr.queryTemplate.take(36)}\")"
        is LanguageExpr.VoiceSpeak -> "tts(\"${expr.textTemplate.take(28)}\", ${expr.preset})"
        is LanguageExpr.PipeChain -> expr.stages.joinToString(" |>> ") { summarizeExpr(it) }
        is LanguageExpr.ParallelFork -> "<||>(${expr.branches.joinToString(", ") { summarizeExpr(it) }})"
    }
}

data class LanguageTraceStep(
    val id: String,
    val line: Int,
    val label: String,
    val status: String, // RUNNING, SUCCEEDED, BRANCHED, PINNED, ERROR
    val providerInfo: String,
    val durationMs: Long,
    val outputPreview: String
)

data class LanguageExecutionState(
    val isComplete: Boolean = false,
    val steps: List<LanguageTraceStep> = emptyList(),
    val variables: Map<String, String> = emptyMap(),
    val emittedJson: String = "",
    val finalOutput: String = "",
    val error: String? = null
)

data class LanguageTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val source: String
)

/**
 * AIO Symbolic Scripting Language (.aio) — Lexer, AST Parser, Static Diagnostics,
 * and Live Coroutine Execution Runtime.
 *
 * Designed natively for multi-agent AI reasoning, parallel model synthesis (<||>),
 * grounded pipeline piping (|>>), bounded refinement (~loop), Knowledge Graph memory
 * pinning (#mem.pin), and schema-verified outputs (emit => {}).
 */
object AiLanguageEngine {

    val STARTER_TEMPLATES: List<LanguageTemplate> = listOf(
        LanguageTemplate(
            id = "adversarial_critique",
            title = "Multi-Agent Critique",
            subtitle = "Parallel dual-model synthesis with consensus resolution",
            source = """
                @flow "Adversarial Architecture Review"
                #goal "Evaluate system resilience and security tradeoffs"
                @agent analyst = auto:fast
                @agent critic = auto:reasoning

                draft := @analyst :: "Analyze this objective: ${'$'}input. Give 3 crisp pillars."
                parallel := <||>(@analyst :: "Propose fastest path for: ${'$'}draft", @critic :: "Find hidden failure modes in: ${'$'}draft")
                verdict := parallel |>> @critic :: "Synthesize a decisive action plan from: ${'$'}last"

                ?[contains("risk")] -> {
                  ~loop(max: 1, until: "mitigation") {
                    verdict := @analyst :: "Add concrete rollback steps for: ${'$'}verdict"
                  }
                } : {
                  verdict := verdict
                }

                #mem.pin verdict DECISION
                emit => { summary: String, confidence: String, action_plan: String }
            """.trimIndent()
        ),
        LanguageTemplate(
            id = "grounded_brief",
            title = "Grounded Research Pipe",
            subtitle = "Live search grounding piped into executive synthesis",
            source = """
                @flow "Search-Grounded Intelligence Brief"
                #goal "Retrieve verified facts and isolate open hypotheses"
                @agent scout = gemini-3.8-flash
                @agent synthesizer = auto:reasoning

                raw_facts := web.search("${'$'}input")
                brief := raw_facts |>> @synthesizer :: "Distill verified facts vs open questions from:\n${'$'}last"
                #mem.pin brief FACT
                emit => { sources_summary: String, core_finding: String, next_step: String }
            """.trimIndent()
        ),
        LanguageTemplate(
            id = "code_audit",
            title = "Parallel Code Audit",
            subtitle = "Fan-out security + latency review into a unified patch",
            source = """
                @flow "Dual-Lens Code Audit"
                #goal "Inspect logic defects and optimization opportunities"
                @agent perf = auto:coding
                @agent sec = auto:reasoning

                audit := <||>(@sec :: "Security & edge-case review for:\n${'$'}input", @perf :: "Complexity & allocation pass for:\n${'$'}input")
                patch := audit |>> @perf :: "Produce unified actionable refactor guidance from:\n${'$'}last"
                #mem.pin patch DOCUMENT
                emit => { issues_found: String, unified_patch: String }
            """.trimIndent()
        ),
        LanguageTemplate(
            id = "story_voice_beat",
            title = "Narrative & Voice Cue",
            subtitle = "Compose concise spoken brief optimized for VC playback",
            source = """
                @flow "Spoken Narrative Composer"
                #goal "Draft natural spoken audio beat with zero markdown clutter"
                @agent writer = auto:fast

                script := @writer :: "Write a vivid 40-word spoken brief about: ${'$'}input. No bullet points."
                spoken := tts("${'$'}script", "openai:nova")
                emit => { spoken_line: String }
            """.trimIndent()
        )
    )

    fun tokenize(source: String): List<LanguageToken> {
        val tokens = mutableListOf<LanguageToken>()
        val lines = source.lines()
        lines.forEachIndexed { lineIdx, rawLine ->
            val lineNum = lineIdx + 1
            var i = 0
            while (i < rawLine.length) {
                val c = rawLine[i]
                when {
                    c.isWhitespace() -> i++
                    c == '/' && i + 1 < rawLine.length && rawLine[i + 1] == '/' -> {
                        tokens += LanguageToken(TokenKind.COMMENT, rawLine.substring(i), lineNum, i + 1)
                        break
                    }
                    c == '"' -> {
                        val start = i
                        i++
                        val sb = StringBuilder()
                        while (i < rawLine.length && rawLine[i] != '"') {
                            if (rawLine[i] == '\\' && i + 1 < rawLine.length) {
                                val next = rawLine[i + 1]
                                sb.append(if (next == 'n') '\n' else next)
                                i += 2
                            } else {
                                sb.append(rawLine[i])
                                i++
                            }
                        }
                        if (i < rawLine.length) i++
                        tokens += LanguageToken(TokenKind.STRING, sb.toString(), lineNum, start + 1)
                    }
                    rawLine.startsWith("|>>", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "|>>", lineNum, i + 1); i += 3
                    }
                    rawLine.startsWith("<||>", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "<||>", lineNum, i + 1); i += 4
                    }
                    rawLine.startsWith(":=", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, ":=", lineNum, i + 1); i += 2
                    }
                    rawLine.startsWith("::", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "::", lineNum, i + 1); i += 2
                    }
                    rawLine.startsWith("->", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "->", lineNum, i + 1); i += 2
                    }
                    rawLine.startsWith("=>", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "=>", lineNum, i + 1); i += 2
                    }
                    rawLine.startsWith("?[", i) -> {
                        tokens += LanguageToken(TokenKind.SYMBOLIC_OP, "?[", lineNum, i + 1); i += 2
                    }
                    c == '@' || c == '#' || c == '~' -> {
                        val start = i
                        i++
                        while (i < rawLine.length && (rawLine[i].isLetterOrDigit() || rawLine[i] == '_' || rawLine[i] == '.')) i++
                        tokens += LanguageToken(TokenKind.DIRECTIVE, rawLine.substring(start, i), lineNum, start + 1)
                    }
                    c.isDigit() -> {
                        val start = i
                        while (i < rawLine.length && rawLine[i].isDigit()) i++
                        tokens += LanguageToken(TokenKind.NUMBER, rawLine.substring(start, i), lineNum, start + 1)
                    }
                    c.isLetter() || c == '_' || c == '$' -> {
                        val start = i
                        while (i < rawLine.length && (rawLine[i].isLetterOrDigit() || rawLine[i] == '_' || rawLine[i] == '.' || rawLine[i] == '-' || rawLine[i] == ':')) i++
                        val word = rawLine.substring(start, i)
                        val kind = when (word) {
                            "web.search", "tts", "let", "emit" -> TokenKind.KEYWORD
                            else -> TokenKind.IDENTIFIER
                        }
                        tokens += LanguageToken(kind, word, lineNum, start + 1)
                    }
                    c in "(){}[].,:" -> {
                        tokens += LanguageToken(TokenKind.PUNCTUATION, c.toString(), lineNum, i + 1)
                        i++
                    }
                    else -> {
                        tokens += LanguageToken(TokenKind.UNKNOWN, c.toString(), lineNum, i + 1)
                        i++
                    }
                }
            }
        }
        return tokens
    }

    fun parse(source: String): Pair<LanguageAst, List<LanguageDiagnostic>> {
        val diagnostics = mutableListOf<LanguageDiagnostic>()
        var flowName = "Untitled Flow"
        var goal = ""
        val agents = mutableListOf<LanguageStmt.AgentBinding>()
        val statements = mutableListOf<LanguageStmt>()

        val rawLines = source.lines()
        val parsed = parseBlock(
            lines = rawLines,
            startIndex = 0,
            stopOnCloseBrace = false,
            diagnostics = diagnostics,
            onFlowHeader = { flowName = it },
            onGoalHeader = { goal = it },
            onAgentBinding = { binding -> agents += binding }
        )
        statements += parsed.first

        if (statements.isEmpty() && agents.isEmpty()) {
            diagnostics += LanguageDiagnostic(
                line = 1,
                column = 1,
                severity = DiagnosticSeverity.WARNING,
                message = "No executable assignments or directives found."
            )
        }
        val declaredAliases = agents.map { it.alias }.toSet()
        validateStatements(statements, declaredAliases, diagnostics)

        return LanguageAst(
            flowName = flowName,
            goal = goal,
            agents = agents,
            statements = statements
        ) to diagnostics
    }

    private fun parseBlock(
        lines: List<String>,
        startIndex: Int,
        stopOnCloseBrace: Boolean,
        diagnostics: MutableList<LanguageDiagnostic>,
        onFlowHeader: (String) -> Unit,
        onGoalHeader: (String) -> Unit,
        onAgentBinding: (LanguageStmt.AgentBinding) -> Unit
    ): Pair<List<LanguageStmt>, Int> {
        val out = mutableListOf<LanguageStmt>()
        var idx = startIndex
        while (idx < lines.size) {
            val lineNum = idx + 1
            val trimmed = stripInlineComment(lines[idx]).trim()
            idx++
            if (trimmed.isEmpty()) continue
            if (stopOnCloseBrace && (trimmed == "}" || trimmed.startsWith("}"))) {
                return out to idx
            }

            when {
                trimmed.startsWith("@flow") -> {
                    val str = extractFirstQuoted(trimmed)
                    if (str.isBlank()) {
                        diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.WARNING, "@flow header expects a quoted flow name.")
                    } else {
                        onFlowHeader(str)
                    }
                }

                trimmed.startsWith("#goal") -> {
                    onGoalHeader(extractFirstQuoted(trimmed))
                }

                trimmed.startsWith("@agent") -> {
                    val body = trimmed.removePrefix("@agent").trim()
                    val parts = body.split("=", limit = 2)
                    if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank()) {
                        diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.ERROR, "Expected '@agent alias = model_or_tier'.")
                    } else {
                        val binding = LanguageStmt.AgentBinding(lineNum, parts[0].trim(), parts[1].trim())
                        onAgentBinding(binding)
                    }
                }

                trimmed.startsWith("#mem.pin") -> {
                    val args = trimmed.removePrefix("#mem.pin").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                    if (args.isEmpty()) {
                        diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.ERROR, "Expected '#mem.pin <var> [KIND]'.")
                    } else {
                        val varName = args[0].removePrefix("$")
                        val kind = args.getOrNull(1)?.uppercase() ?: "FACT"
                        out += LanguageStmt.MemPin(lineNum, varName, kind)
                    }
                }

                trimmed.startsWith("emit") -> {
                    val braceContent = trimmed.substringAfter("{", "").substringBeforeLast("}", "")
                    val fieldMap = linkedMapOf<String, String>()
                    braceContent.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { entry ->
                        val kv = entry.split(":", limit = 2)
                        if (kv.size == 2) fieldMap[kv[0].trim()] = kv[1].trim()
                        else fieldMap[kv[0].trim()] = "String"
                    }
                    out += LanguageStmt.EmitSchema(lineNum, fieldMap)
                }

                trimmed.startsWith("?[") -> {
                    val cond = trimmed.substringAfter("?[").substringBefore("]", "").trim()
                    val (thenStmts, nextIdx) = if (trimmed.contains("{")) {
                        parseBlock(lines, idx, true, diagnostics, onFlowHeader, onGoalHeader, onAgentBinding)
                    } else emptyList<LanguageStmt>() to idx
                    idx = nextIdx

                    var elseStmts = emptyList<LanguageStmt>()
                    val prevLine = if (idx - 1 in lines.indices) stripInlineComment(lines[idx - 1]).trim() else ""
                    val hasInlineElse = prevLine.contains(":") && prevLine.contains("{")
                    val hasNextElse = !hasInlineElse && idx < lines.size && stripInlineComment(lines[idx]).trim().startsWith(":")
                    if (hasInlineElse || hasNextElse) {
                        if (hasNextElse) idx++
                        val parsedElse = parseBlock(lines, idx, true, diagnostics, onFlowHeader, onGoalHeader, onAgentBinding)
                        elseStmts = parsedElse.first
                        idx = parsedElse.second
                    }
                    out += LanguageStmt.ConditionalBlock(lineNum, cond, thenStmts, elseStmts)
                }

                trimmed.startsWith("~loop") -> {
                    val headerArgs = trimmed.substringAfter("(", "").substringBeforeLast(")", "")
                    val maxIter = Regex("max\\s*:\\s*(\\d+)").find(headerArgs)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 5) ?: 2
                    val untilPattern = Regex("until\\s*:\\s*\"([^\"]*)\"").find(headerArgs)?.groupValues?.getOrNull(1).orEmpty()
                    val (bodyStmts, nextIdx) = if (trimmed.contains("{")) {
                        parseBlock(lines, idx, true, diagnostics, onFlowHeader, onGoalHeader, onAgentBinding)
                    } else emptyList<LanguageStmt>() to idx
                    idx = nextIdx
                    out += LanguageStmt.LoopBlock(lineNum, maxIter, untilPattern, bodyStmts)
                }

                trimmed.contains(":=") -> {
                    val parts = trimmed.split(":=", limit = 2)
                    val target = parts[0].trim().removePrefix("let ").trim()
                    val rhs = parts[1].trim()
                    if (target.isBlank() || rhs.isBlank()) {
                        diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.ERROR, "Invalid assignment syntax; expected 'target := expr'.")
                    } else {
                        out += LanguageStmt.VarAssign(lineNum, target, parseExpr(rhs, lineNum, diagnostics))
                    }
                }

                else -> {
                    diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.WARNING, "Unrecognized directive or statement: ${trimmed.take(36)}")
                }
            }
        }
        return out to idx
    }

    private fun parseExpr(raw: String, lineNum: Int, diagnostics: MutableList<LanguageDiagnostic>): LanguageExpr {
        val trimmed = raw.trim()
        // Check top-level pipe chain |>> outside quotes/parens
        val pipeParts = splitTopLevel(trimmed, "|>>")
        if (pipeParts.size > 1) {
            return LanguageExpr.PipeChain(pipeParts.map { parseExpr(it, lineNum, diagnostics) })
        }

        if (trimmed.startsWith("<||>(") && trimmed.endsWith(")")) {
            val inner = trimmed.removePrefix("<||>(").removeSuffix(")")
            val branches = splitTopLevel(inner, ",")
            if (branches.isEmpty()) {
                diagnostics += LanguageDiagnostic(lineNum, 1, DiagnosticSeverity.ERROR, "Parallel fork <||>(...) requires at least one branch.")
            }
            return LanguageExpr.ParallelFork(branches.map { parseExpr(it, lineNum, diagnostics) })
        }

        if (trimmed.startsWith("web.search(")) {
            return LanguageExpr.WebSearch(extractFirstQuoted(trimmed))
        }

        if (trimmed.startsWith("tts(")) {
            val args = splitTopLevel(trimmed.removePrefix("tts(").removeSuffix(")"), ",")
            val text = args.getOrNull(0)?.trim()?.removeSurrounding("\"") ?: "\$last"
            val preset = args.getOrNull(1)?.trim()?.removeSurrounding("\"")?.removePrefix("voice:")?.trim()?.removeSurrounding("\"") ?: "openai:nova"
            return LanguageExpr.VoiceSpeak(text, preset)
        }

        if (trimmed.startsWith("@") && trimmed.contains("::")) {
            val alias = trimmed.substringAfter("@").substringBefore("::").trim()
            val promptPart = trimmed.substringAfter("::").trim()
            val prompt = if (promptPart.startsWith("\"") && promptPart.endsWith("\"")) {
                promptPart.removeSurrounding("\"")
            } else {
                extractFirstQuoted(promptPart).ifBlank { promptPart }
            }
            return LanguageExpr.AgentInvoke(alias, prompt)
        }

        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return LanguageExpr.Literal(trimmed.removeSurrounding("\""))
        }

        return LanguageExpr.VarRef(trimmed.removePrefix("$"))
    }

    private fun validateStatements(
        stmts: List<LanguageStmt>,
        declaredAliases: Set<String>,
        diagnostics: MutableList<LanguageDiagnostic>
    ) {
        stmts.forEach { stmt ->
            when (stmt) {
                is LanguageStmt.VarAssign -> validateExpr(stmt.expr, stmt.line, declaredAliases, diagnostics)
                is LanguageStmt.ConditionalBlock -> {
                    validateStatements(stmt.thenBranch, declaredAliases, diagnostics)
                    validateStatements(stmt.elseBranch, declaredAliases, diagnostics)
                }
                is LanguageStmt.LoopBlock -> validateStatements(stmt.body, declaredAliases, diagnostics)
                else -> Unit
            }
        }
    }

    private fun validateExpr(
        expr: LanguageExpr,
        line: Int,
        declaredAliases: Set<String>,
        diagnostics: MutableList<LanguageDiagnostic>
    ) {
        when (expr) {
            is LanguageExpr.AgentInvoke -> {
                if (expr.alias !in declaredAliases && expr.alias !in setOf("default", "auto")) {
                    diagnostics += LanguageDiagnostic(
                        line = line,
                        column = 1,
                        severity = DiagnosticSeverity.WARNING,
                        message = "Agent '@${expr.alias}' is not bound via @agent; falling back to default catalog model."
                    )
                }
            }
            is LanguageExpr.PipeChain -> expr.stages.forEach { validateExpr(it, line, declaredAliases, diagnostics) }
            is LanguageExpr.ParallelFork -> expr.branches.forEach { validateExpr(it, line, declaredAliases, diagnostics) }
            else -> Unit
        }
    }

    fun executeStream(
        source: String,
        initialInput: String,
        workspaceId: String,
        catalog: List<CatalogModel>,
        providerRegistry: ProviderRegistry,
        database: AioDatabase
    ): Flow<LanguageExecutionState> = flow {
        val (ast, diagnostics) = parse(source)
        val errors = diagnostics.filter { it.severity == DiagnosticSeverity.ERROR }
        if (errors.isNotEmpty()) {
            emit(
                LanguageExecutionState(
                    isComplete = true,
                    error = errors.joinToString("\n") { "L${it.line}: ${it.message}" }
                )
            )
            return@flow
        }

        val env = linkedMapOf<String, String>()
        env["input"] = initialInput.ifBlank { "Analyze multi-agent mobile orchestration" }
        env["goal"] = ast.goal
        env["last"] = env["input"].orEmpty()

        val agentMap = ast.agents.associateBy { it.alias }
        val steps = mutableListOf<LanguageTraceStep>()
        var emittedJson = ""

        suspend fun runExpr(expr: LanguageExpr, line: Int, labelPrefix: String): String {
            return when (expr) {
                is LanguageExpr.Literal -> interpolate(expr.value, env)
                is LanguageExpr.VarRef -> env[expr.name].orEmpty()
                is LanguageExpr.PipeChain -> {
                    var current = env["last"].orEmpty()
                    expr.stages.forEachIndexed { idx, stage ->
                        env["last"] = current
                        current = runExpr(stage, line, "$labelPrefix#pipe${idx + 1}")
                        env["last"] = current
                    }
                    current
                }
                is LanguageExpr.ParallelFork -> {
                    val startNs = System.nanoTime()
                    val branchOutputs = coroutineScope {
                        expr.branches.mapIndexed { idx, branch ->
                            async {
                                val out = runExpr(branch, line, "$labelPrefix#branch${idx + 1}")
                                "[Branch ${idx + 1}] $out"
                            }
                        }.awaitAll()
                    }
                    val merged = branchOutputs.joinToString("\n\n")
                    val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    steps += LanguageTraceStep(
                        id = UUID.randomUUID().toString().take(8),
                        line = line,
                        label = "$labelPrefix <||> (${expr.branches.size} parallel)",
                        status = "SUCCEEDED",
                        providerInfo = "Coroutine Fan-Out",
                        durationMs = dur,
                        outputPreview = merged.take(260)
                    )
                    emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                    merged
                }
                is LanguageExpr.AgentInvoke -> {
                    val startNs = System.nanoTime()
                    val modelSpec = agentMap[expr.alias]?.modelSpec ?: "auto:fast"
                    val model = resolveModel(modelSpec, catalog)
                    val prompt = interpolate(expr.promptTemplate, env)
                    val resultText = invokeModel(
                        prompt = prompt,
                        systemGoal = ast.goal,
                        model = model,
                        enableSearch = false,
                        providerRegistry = providerRegistry
                    )
                    val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    steps += LanguageTraceStep(
                        id = UUID.randomUUID().toString().take(8),
                        line = line,
                        label = "$labelPrefix :: @${expr.alias}",
                        status = "SUCCEEDED",
                        providerInfo = "${model.providerId.displayName} · ${model.displayName}",
                        durationMs = dur,
                        outputPreview = resultText.take(260)
                    )
                    emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                    resultText
                }
                is LanguageExpr.WebSearch -> {
                    val startNs = System.nanoTime()
                    val query = interpolate(expr.queryTemplate, env)
                    val model = catalog.firstOrNull { ModelCapability.SEARCH_GROUNDING in it.capabilities }
                        ?: resolveModel("auto:fast", catalog)
                    val resultText = invokeModel(
                        prompt = "Ground your answer with concrete sources and observable details for query: $query",
                        systemGoal = ast.goal,
                        model = model,
                        enableSearch = true,
                        providerRegistry = providerRegistry
                    )
                    val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    steps += LanguageTraceStep(
                        id = UUID.randomUUID().toString().take(8),
                        line = line,
                        label = "$labelPrefix :: web.search",
                        status = "SUCCEEDED",
                        providerInfo = "Search Grounding · ${model.displayName}",
                        durationMs = dur,
                        outputPreview = resultText.take(260)
                    )
                    emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                    resultText
                }
                is LanguageExpr.VoiceSpeak -> {
                    val text = interpolate(expr.textTemplate, env)
                    steps += LanguageTraceStep(
                        id = UUID.randomUUID().toString().take(8),
                        line = line,
                        label = "$labelPrefix :: tts(${expr.preset})",
                        status = "SUCCEEDED",
                        providerInfo = "Voice Cue (${expr.preset})",
                        durationMs = 8L,
                        outputPreview = text.take(220)
                    )
                    emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                    text
                }
            }
        }

        suspend fun runStatements(stmts: List<LanguageStmt>) {
            for (stmt in stmts) {
                when (stmt) {
                    is LanguageStmt.AgentBinding -> Unit
                    is LanguageStmt.VarAssign -> {
                        val value = runExpr(stmt.expr, stmt.line, stmt.target)
                        env[stmt.target] = value
                        env["last"] = value
                    }
                    is LanguageStmt.MemPin -> {
                        val content = env[stmt.varName] ?: env["last"].orEmpty()
                        if (content.isNotBlank()) {
                            database.knowledgeDao().upsertNode(
                                KnowledgeNodeEntity(
                                    id = "kn_lang_${UUID.randomUUID().toString().take(8)}",
                                    workspaceId = workspaceId,
                                    kind = stmt.kind,
                                    title = "${ast.flowName}: ${stmt.varName}",
                                    body = content.take(4000),
                                    sourceOrigin = "AIO Language (.aio)",
                                    verificationStatus = "OBSERVED",
                                    tagsCsv = "language,aio,${stmt.varName}"
                                )
                            )
                            steps += LanguageTraceStep(
                                id = UUID.randomUUID().toString().take(8),
                                line = stmt.line,
                                label = "#mem.pin ${stmt.varName}",
                                status = "PINNED",
                                providerInfo = "Knowledge Graph [${stmt.kind}]",
                                durationMs = 12L,
                                outputPreview = content.take(200)
                            )
                            emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                        }
                    }
                    is LanguageStmt.ConditionalBlock -> {
                        val condMatched = evaluateCondition(stmt.condition, env)
                        steps += LanguageTraceStep(
                            id = UUID.randomUUID().toString().take(8),
                            line = stmt.line,
                            label = "?[${stmt.condition}]",
                            status = "BRANCHED",
                            providerInfo = if (condMatched) "THEN branch" else "ELSE branch",
                            durationMs = 2L,
                            outputPreview = if (condMatched) "Condition matched -> executing then-block" else "Condition false -> executing else-block"
                        )
                        emit(LanguageExecutionState(steps = steps.toList(), variables = env.toMap()))
                        if (condMatched) runStatements(stmt.thenBranch) else runStatements(stmt.elseBranch)
                    }
                    is LanguageStmt.LoopBlock -> {
                        for (iter in 1..stmt.maxIterations) {
                            runStatements(stmt.body)
                            val lastVal = env["last"].orEmpty()
                            if (stmt.untilPattern.isNotBlank() && lastVal.contains(stmt.untilPattern, ignoreCase = true)) {
                                break
                            }
                        }
                    }
                    is LanguageStmt.EmitSchema -> {
                        val obj = JSONObject()
                        stmt.fields.keys.forEach { field ->
                            val value = env[field] ?: env["last"].orEmpty()
                            obj.put(field, value.take(800))
                        }
                        emittedJson = obj.toString(2)
                    }
                }
            }
        }

        try {
            runStatements(ast.statements)
            val finalOut = env["last"].orEmpty()
            emit(
                LanguageExecutionState(
                    isComplete = true,
                    steps = steps.toList(),
                    variables = env.toMap(),
                    emittedJson = emittedJson,
                    finalOutput = finalOut
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(
                LanguageExecutionState(
                    isComplete = true,
                    steps = steps.toList(),
                    variables = env.toMap(),
                    emittedJson = emittedJson,
                    finalOutput = env["last"].orEmpty(),
                    error = e.localizedMessage ?: "Execution failed"
                )
            )
        }
    }

    private suspend fun invokeModel(
        prompt: String,
        systemGoal: String,
        model: CatalogModel,
        enableSearch: Boolean,
        providerRegistry: ProviderRegistry
    ): String {
        val adapter = providerRegistry.get(model.providerId)
            ?: providerRegistry.allAdapters().firstOrNull()
            ?: return "No AI provider adapter registered."
        val sys = buildString {
            append("You are executing inside the AIO Symbolic Language (.aio) runtime.")
            if (systemGoal.isNotBlank()) append(" Flow objective: $systemGoal")
            append(" Be concise, structured, and factual.")
        }
        val sb = StringBuilder()
        var errorMsg: String? = null
        adapter.streamChat(
            NormalizedChatRequest(
                model = model,
                messages = listOf(ChatTurn("user", prompt)),
                systemPrompt = sys,
                enableSearchGrounding = enableSearch
            )
        ).collect { ev ->
            when (ev) {
                is NormalizedStreamEvent.Delta -> sb.append(ev.textDelta)
                is NormalizedStreamEvent.Completed -> if (sb.isEmpty()) sb.append(ev.fullText)
                is NormalizedStreamEvent.Error -> errorMsg = ev.message
            }
        }
        val out = sb.toString().trim()
        if (out.isNotEmpty()) return out
        return errorMsg ?: "No output returned from ${model.displayName}"
    }

    internal fun resolveModel(spec: String, catalog: List<CatalogModel>): CatalogModel {
        val clean = spec.trim().lowercase()
        val exact = catalog.firstOrNull { it.id.equals(spec.trim(), ignoreCase = true) }
        if (exact != null) return exact

        return when {
            clean == "auto:reasoning" -> {
                catalog.firstOrNull { it.id.contains("deepseek-reasoner", true) }
                    ?: catalog.firstOrNull { it.id.contains("claude-sonnet", true) }
                    ?: catalog.firstOrNull { it.id == "gemini-4-argon" }
            }
            clean == "auto:coding" -> {
                catalog.firstOrNull { it.id.contains("claude", true) }
                    ?: catalog.firstOrNull { it.id.contains("deepseek-chat", true) }
                    ?: catalog.firstOrNull { it.id == "gemini-4-argon" }
            }
            clean == "auto:fast" -> {
                catalog.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: catalog.firstOrNull { it.isFree }
            }
            else -> {
                catalog.firstOrNull { it.id.contains(clean, true) || it.displayName.contains(clean, true) }
                    ?: catalog.firstOrNull { it.isFree }
            }
        } ?: CatalogModel(
            id = "gemini-3.8-flash",
            providerId = com.example.ai.ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Default fast execution target",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.STREAMING)
        )
    }

    private fun evaluateCondition(condition: String, env: Map<String, String>): Boolean {
        val last = env["last"].orEmpty()
        val containsMatch = Regex("contains\\(\\s*\"([^\"]*)\"\\s*\\)").find(condition)
        if (containsMatch != null) {
            val needle = containsMatch.groupValues[1]
            return last.contains(needle, ignoreCase = true)
        }
        val varCheck = condition.removePrefix("$").trim()
        return !env[varCheck].isNullOrBlank()
    }

    private fun interpolate(template: String, env: Map<String, String>): String {
        var result = template
        env.entries.sortedByDescending { it.key.length }.forEach { (k, v) ->
            result = result.replace("$$k", v)
        }
        return result
    }

    private fun stripInlineComment(line: String): String {
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"' && (i == 0 || line[i - 1] != '\\')) inQuotes = !inQuotes
            if (!inQuotes && c == '/' && i + 1 < line.length && line[i + 1] == '/') {
                return line.substring(0, i)
            }
        }
        return line
    }

    private fun extractFirstQuoted(line: String): String {
        val start = line.indexOf('"')
        if (start < 0) return ""
        val end = line.indexOf('"', start + 1)
        return if (end > start) line.substring(start + 1, end) else ""
    }

    private fun splitTopLevel(text: String, delimiter: String): List<String> {
        val parts = mutableListOf<String>()
        var depthParen = 0
        var depthBrace = 0
        var inQuotes = false
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '"' && (i == 0 || text[i - 1] != '\\')) inQuotes = !inQuotes
            if (!inQuotes) {
                when (c) {
                    '(' -> depthParen++
                    ')' -> if (depthParen > 0) depthParen--
                    '{' -> depthBrace++
                    '}' -> if (depthBrace > 0) depthBrace--
                }
                if (depthParen == 0 && depthBrace == 0 && text.startsWith(delimiter, i)) {
                    parts += text.substring(start, i).trim()
                    i += delimiter.length
                    start = i
                    continue
                }
            }
            i++
        }
        val tail = text.substring(start).trim()
        if (tail.isNotEmpty()) parts += tail
        return parts
    }
}
