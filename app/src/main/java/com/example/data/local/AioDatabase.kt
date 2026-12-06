package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.engine.AiLanguageEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Database(
    entities = [
        WorkspaceEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        KnowledgeNodeEntity::class,
        KnowledgeEdgeEntity::class,
        WorkflowEntity::class,
        ModelCollectionEntity::class,
        RecentModelEntity::class,
        DevFileEntity::class,
        CreativeAssetEntity::class,
        ExtensionEntity::class,
        ProactiveJobEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AioDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun modelCatalogDao(): ModelCatalogDao
    abstract fun devFileDao(): DevFileDao
    abstract fun creativeAssetDao(): CreativeAssetDao
    abstract fun extensionDao(): ExtensionDao

    companion object {
        @Volatile
        private var INSTANCE: AioDatabase? = null

        fun getInstance(context: Context): AioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AioDatabase::class.java,
                    "aio_mobile_studio.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object SeedDataInitializer {
    suspend fun ensureSeeded(db: AioDatabase) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (db.workspaceDao().count() == 0) {
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_aio_dev",
                    name = "AIO Core",
                    description = "General multi-provider intelligence workspace across Gemini, Claude, DeepSeek, OpenRouter, and Puter Cloud.",
                    systemInstructions = "You are operating inside AIO Mobile. Deliver direct, verified, well-structured responses.",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_language_lab",
                    name = "Language Lab",
                    description = "Symbolic .aio AI scripting workspace for parallel agent fan-out, search pipelines, and structured emissions.",
                    systemInstructions = "Focus on clean symbolic .aio pipeline scripts, parallel synthesis, and Knowledge Graph memory pinning.",
                    projectTarget = "aio-dsl-v1",
                    createdAtMillis = now - 1000,
                    updatedAtMillis = now - 1000
                )
            )
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_ark_studio",
                    name = "Ark Creation Studio",
                    description = "Build playable arcade games, interactive fiction, micro-apps, and motion art directly on-device.",
                    systemInstructions = "Generate self-contained, touch-responsive interactive HTML5/Canvas Ark creations with crisp visuals.",
                    projectTarget = "CobaltDeflector",
                    createdAtMillis = now - 2000,
                    updatedAtMillis = now - 2000
                )
            )
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_creative_studio",
                    name = "Creative Projects",
                    description = "Free cloud & Gemini image synthesis, neural voice output, and audio transcription.",
                    systemInstructions = "Focus on cohesive art direction, structured visual prompts, and clean asset metadata.",
                    createdAtMillis = now - 3000,
                    updatedAtMillis = now - 3000
                )
            )

            // Seed starter Ark & .aio Language files
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "file_ark_ts_game",
                    workspaceId = "ws_ark_studio",
                    path = "neon_orbital_pulse.ts",
                    language = "ts",
                    content = com.example.engine.ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE,
                    updatedAtMillis = now + 500
                )
            )
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "file_ark_game",
                    workspaceId = "ws_ark_studio",
                    path = "cobalt_pulse_dodge.html",
                    language = "html",
                    content = com.example.engine.ArkEngineBuilder.generateDefaultProject(
                        category = com.example.engine.ArkCategory.GAME,
                        title = "Cobalt Pulse Dodge"
                    ).htmlContent,
                    updatedAtMillis = now
                )
            )
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "file_aio_critique",
                    workspaceId = "ws_language_lab",
                    path = "adversarial_critique.aio",
                    language = "aio",
                    content = AiLanguageEngine.STARTER_TEMPLATES.first().source,
                    updatedAtMillis = now
                )
            )
            db.devFileDao().upsert(
                DevFileEntity(
                    id = "file_aio_grounded",
                    workspaceId = "ws_language_lab",
                    path = "grounded_brief.aio",
                    language = "aio",
                    content = AiLanguageEngine.STARTER_TEMPLATES[1].source,
                    updatedAtMillis = now - 500
                )
            )

            // Seed starter Knowledge Graph linking AIO Architecture & Language runtime
            db.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_aio_boundary",
                    workspaceId = "ws_aio_dev",
                    kind = "DECISION",
                    title = "Provider Abstraction Boundary",
                    body = "AIO Mobile isolates Gemini, Puter Cloud (Claude/DeepSeek/Polly/txt2img), OpenRouter, DeepSeek, and Grok behind a normalized ProviderAdapter interface.",
                    sourceOrigin = "Architecture Specification",
                    verificationStatus = "VERIFIED",
                    tagsCsv = "architecture,providers,aio",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_aio_language",
                    workspaceId = "ws_language_lab",
                    kind = "DOCUMENT",
                    title = "Symbolic .aio Scripting Semantics",
                    body = "Supports declarative @agent bindings, coroutine fan-out <||>(...), pipeline piping |>>, bounded ~loop, Knowledge pinning #mem.pin, and schema emission emit => {}.",
                    sourceOrigin = "AIO Language Runtime",
                    verificationStatus = "VERIFIED",
                    tagsCsv = "language,dsl,orchestration",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_openrouter_free_rule",
                    workspaceId = "ws_aio_dev",
                    kind = "FACT",
                    title = "Zero-Cost Routing Guardrail",
                    body = "Free-tier routing across Puter Cloud and OpenRouter :free endpoints never silently falls back to billed API tiers.",
                    sourceOrigin = "Observed API Specification",
                    verificationStatus = "OBSERVED",
                    tagsCsv = "free,guardrail,routing",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.knowledgeDao().upsertEdge(
                KnowledgeEdgeEntity(
                    id = "edge_1",
                    workspaceId = "ws_aio_dev",
                    fromNodeId = "kn_aio_boundary",
                    toNodeId = "kn_openrouter_free_rule",
                    relationLabel = "enforces"
                )
            )
            db.knowledgeDao().upsertEdge(
                KnowledgeEdgeEntity(
                    id = "edge_2",
                    workspaceId = "ws_aio_dev",
                    fromNodeId = "kn_aio_boundary",
                    toNodeId = "kn_aio_language",
                    relationLabel = "powers"
                )
            )

            // Seed starter Workflow
            db.workflowDao().upsert(
                WorkflowEntity(
                    id = "wf_grounded_brief",
                    workspaceId = "ws_aio_dev",
                    name = "Search-Grounded Synthesis Pipeline",
                    description = "Retrieves live Google Search grounded findings, refines insight, and archives a verified note.",
                    nodesJson = """[{"id":"n1","type":"SEARCH_RESEARCH","title":"Web Grounding Query","config":"Latest developments in open-weight reasoning models"},{"id":"n2","type":"MODEL_CALL","title":"Deep Synthesis","config":"gemini-4-argon"},{"id":"n3","type":"APPROVAL_GATE","title":"Human Review Gate","config":"Confirm saving finding to Knowledge Graph"},{"id":"n4","type":"KNOWLEDGE_SAVE","title":"Archive Verified Note","config":"FACT"}]""",
                    edgesJson = """[{"from":"n1","to":"n2"},{"from":"n2","to":"n3"},{"from":"n3","to":"n4"}]""",
                    lastRunStatus = "READY",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )

            // Seed built-in Modular Extensions
            db.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = "ext_aio_language",
                    name = "AIO Language Runtime (.aio)",
                    version = "1.0.0",
                    description = "Executes symbolic multi-agent .aio scripts with parallel fan-out, search grounding, and live trace logging.",
                    category = "WORKFLOW_NODE",
                    permissionsCsv = "RUN_LANGUAGE_AST,MODEL_ORCHESTRATION,WRITE_KNOWLEDGE",
                    operationsCsv = "tokenize_aio,parse_ast,execute_parallel_flow",
                    enabled = true,
                    builtIn = true
                )
            )
            db.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = "ext_ark_engine",
                    name = "Ark Creation Runtime",
                    version = "2.0.0",
                    description = "Compiles interactive games, branching stories, micro-apps, and motion scenes in an isolated WebView stage.",
                    category = "DEV",
                    permissionsCsv = "READ_WORKSPACE_FILES,MODEL_CODE_ASSIST",
                    operationsCsv = "build_ark_stage,export_html_bundle",
                    enabled = true,
                    builtIn = true
                )
            )
            db.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = "ext_openrouter_free_guard",
                    name = "Free-Tier Cost Shield",
                    version = "1.0.1",
                    description = "Enforces strict zero-cost filtering and prevents silent fallback to paid endpoints.",
                    category = "PROVIDER",
                    permissionsCsv = "NETWORK_OPENROUTER,READ_MODEL_CATALOG",
                    operationsCsv = "filter_free_models,block_paid_fallback",
                    enabled = true,
                    builtIn = true
                )
            )

            db.extensionDao().upsertJob(
                ProactiveJobEntity(
                    id = "job_openrouter_catalog_sync",
                    workspaceId = "ws_aio_dev",
                    name = "OpenRouter Free Catalog Refresh",
                    jobType = "RESEARCH_FEED",
                    target = "https://openrouter.ai/api/v1/models",
                    intervalMinutes = 120,
                    active = false,
                    lastRunMillis = 0L,
                    lastSummary = "Paused (requires user activation)"
                )
            )
        }

        if (db.modelCatalogDao().collectionCount() == 0) {
            val collections = listOf(
                ModelCollectionEntity(
                    id = "col_favorites",
                    name = "Personal Favourites",
                    description = "Pinned go-to models across providers",
                    modelIdsCsv = "gemini-3.8-flash,claude-sonnet-4,deepseek-chat",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_best_free",
                    name = "Best Free Models",
                    description = "Zero-cost models across Gemini, Puter Cloud (Claude & DeepSeek), and OpenRouter :free",
                    modelIdsCsv = "claude-sonnet-4,deepseek-chat,deepseek-reasoner,gemini-3.8-flash,openrouter/free,gpt-4o-mini",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_reasoning",
                    name = "Reasoning Models",
                    description = "High-thinking & chain-of-thought architectures",
                    modelIdsCsv = "deepseek-reasoner,claude-sonnet-4,gemini-4-argon,o3-mini",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_coding",
                    name = "Coding Models",
                    description = "Software engineering, .aio scripting, and Ark creation specialists",
                    modelIdsCsv = "claude-sonnet-4,deepseek-chat,gemini-4-argon,qwen/qwen3-coder:free",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_fast",
                    name = "Fast Models",
                    description = "Low-latency interactive & voice models",
                    modelIdsCsv = "gemini-3.5-flash-lite,gemini-3.8-flash,gpt-4o-mini",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_research",
                    name = "Research Models",
                    description = "Search-grounded & multimodal analysis models",
                    modelIdsCsv = "gemini-3.8-flash,gemini-4-argon,claude-3-7-sonnet",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            collections.forEach { db.modelCatalogDao().upsertCollection(it) }
        }
    }
}
