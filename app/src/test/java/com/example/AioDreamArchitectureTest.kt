package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.PromptInjectionBuilder
import com.example.ai.ProviderId
import com.example.engine.AioCreationCatalog
import com.example.engine.AioSandboxVfs
import com.example.engine.AioSkillRegistry
import com.example.engine.AioStagedCreationEngine
import com.example.engine.AioToolRegistry
import com.example.engine.AioVectorIconGenerator
import com.example.engine.CreationCategory
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.ProjectAssetPackager
import com.example.engine.ProjectFileSpec
import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.IntentClassifier
import com.example.engine.UserIntent
import com.example.ui.components.ArtifactCategory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioDreamArchitectureTest {

    private fun testModel(): CatalogModel = CatalogModel(
        id = "gemini-2.5-pro",
        providerId = ProviderId.OPENROUTER,
        displayName = "Test Model",
        description = "Test model",
        contextLength = 128000,
        promptPricePerMillion = 0.0,
        completionPricePerMillion = 0.0,
        isFree = true,
        capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
    )

    @Test
    fun ambitiousPromptsRouteToSkillsIntentsAndStages() {
        val cases = listOf(
            "create me the universe" to "cosmos_3d",
            "create me the solar system" to "cosmos_3d",
            "create me a full music player" to "music_studio",
            "create me a game engine for small mobile screens" to "mobile_game_engine"
        )
        for ((prompt, expectedSkill) in cases) {
            val classified = IntentClassifier.classify(prompt)
            assertEquals("Expected BUILD_REQUEST for: $prompt", UserIntent.BUILD_REQUEST, classified.intent)
            val skills = AioSkillRegistry.matchSkills(prompt)
            assertTrue(
                "Expected skill $expectedSkill for '$prompt', got ${skills.map { it.id }}",
                skills.any { it.id == expectedSkill }
            )
            val detected = AioStagedCreationEngine.detectIntendedCategory(prompt)
            assertNotNull("Expected non-null category for: $prompt", detected)
            val stages = AioStagedCreationEngine.stagesFor(detected!!, prompt)
            assertTrue("Expected 4 stages for '$prompt'", stages.size >= 4)
        }

        assertEquals(CreationCategory.OPEN_WORLD, AioCreationCatalog.resolve("universe"))
        assertEquals(CreationCategory.OPEN_WORLD, AioCreationCatalog.resolve("solar_system"))
        assertEquals(CreationCategory.SIMULATION, AioCreationCatalog.resolve("game_engine"))
    }

    @Test
    fun newProjectToolsAreRegisteredAndParsedAsReadOnly() {
        for (tool in listOf("list_files", "grep_project", "preview_verify")) {
            assertTrue("Expected $tool in READ_TOOL_NAMES", AioToolRegistry.READ_TOOL_NAMES.contains(tool))
            val parsed = AioToolRegistry.parseInvocation("""{"tool":"$tool","args":{"query":"loop"}}""")
            assertNotNull("Expected parseInvocation to succeed for $tool", parsed)
            assertEquals(tool, parsed!!.toolName)
        }
    }

    @Test
    fun vectorIconGeneratorProducesDistinctDomainSvgsWithoutDollarStub() {
        val solar = AioVectorIconGenerator.generate("solar_icon", "svg", "gradient", "64px", "solar system planets")
        val music = AioVectorIconGenerator.generate("music_icon", "svg", "gradient", "64px", "music player equalizer")
        val game = AioVectorIconGenerator.generate("game_icon", "svg", "gradient", "64px", "mobile game engine controller")
        val shield = AioVectorIconGenerator.generate("shield_icon", "svg", "outline", "64px", "security vault shield")

        val dollarStubPath = "M12 2v20M17 5H9.5"
        for (svg in listOf(solar, music, game, shield)) {
            assertTrue("SVG should contain <svg", svg.contains("<svg"))
            assertFalse("SVG must not use hardcoded dollar stub", svg.contains(dollarStubPath))
        }
        assertNotEquals(solar, music)
        assertNotEquals(music, game)
        assertNotEquals(game, shield)
    }

    @Test
    fun scaffoldsAreBlankModularSkeletonsWithZeroPremadeApps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vfs = AioSandboxVfs(context)
        val forbiddenMarkers = listOf("Review mobile layout", "Core Orb", "dusk_alarms_v1")

        for (template in listOf("game", "web", "alarm")) {
            val projectId = "proj_test_blank_$template"
            val created = vfs.scaffoldCleanProject(projectId, "Blank $template", template)
            assertTrue("Expected scaffold files for $template", created.isNotEmpty())
            val files = vfs.readTextFilesForCompile(projectId)
            assertTrue("Expected readable files for $template", files.isNotEmpty())
            val joined = files.values.joinToString("\n")
            for (marker in forbiddenMarkers) {
                assertFalse("Template '$template' leaked premade marker '$marker'", joined.contains(marker))
            }
        }
    }

    @Test
    fun bundlerHandlesModularGameSkeletonAndHonestEmptyWorkspace() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vfs = AioSandboxVfs(context)
        val projectId = "proj_test_bundle_game"
        vfs.scaffoldCleanProject(projectId, "Engine Test", "game")
        val files = vfs.readTextFilesForCompile(projectId)
        val specs = files.map { (path, content) ->
            ProjectFileSpec(path = path, language = path.substringAfterLast('.', "txt"), content = content)
        }

        val bundled = ProjectAssetPackager.bundleSpecs(specs, "Engine Test", "src/index.html")
        val html = bundled.project.htmlContent
        assertTrue("Bundle must contain __aioProjectModules registry", html.contains("__aioProjectModules"))
        assertFalse("Dangling local module script must be stripped", html.contains("""src="./game/world.js""""))
        assertFalse("Dangling local stylesheet link must be stripped", html.contains("""href="./styles/main.css""""))
        assertTrue(
            "Clean skeleton should have zero ERROR issues: ${bundled.auditReport.issues}",
            bundled.auditReport.issues.none { it.severity.name == "ERROR" }
        )

        val emptyBundle = ProjectAssetPackager.bundleSpecs(emptyList(), "Fresh Canvas")
        assertTrue("Empty bundle should be honest empty workspace", emptyBundle.project.htmlContent.contains("Empty workspace"))
        assertFalse("Empty bundle must not inject premade arcade game", emptyBundle.project.htmlContent.contains("DEFAULT_TS_ARCADE"))
    }

    @Test
    fun duskCompilerFlagsBrokenEsImportsAndInvalidJsonWithLineNumbers() {
        val files = mapOf(
            "src/index.html" to """<!doctype html><html><body><script type="module" src="./main.js"></script></body></html>""",
            "src/main.js" to "import { missingFn } from './does-not-exist.js';\nconsole.log(missingFn);",
            "src/config.json" to "{\n  \"bad\": \n}"
        )
        val report = DuskProjectCompiler.compileAndCheck("proj_test_broken_es", files, isExplicitUserRetry = true)
        assertFalse("Expected compile failure on broken ES import & bad JSON", report.passed)
        assertTrue(
            "Expected broken ES import error in src/main.js:1",
            report.findings.any { it.severity == FindingSeverity.ERROR && it.file.endsWith("main.js") && it.line >= 1 }
        )
        assertTrue(
            "Expected JSON syntax error in src/config.json",
            report.findings.any { it.severity == FindingSeverity.ERROR && it.file.endsWith("config.json") }
        )
    }

    @Test
    fun arkEngineEmptyCodeReturnsHonestShellAndRepairPrompt() {
        val proj = LegacyHtmlNormalizer.buildLegacyBundle("game", "My Orbit", "", "")
        assertTrue("Expected honest empty shell on blank code", proj.htmlContent.contains("No runnable code was generated yet"))
        assertNotNull("Expected non-null repairPrompt on blank code", proj.repairPrompt)
    }

    @Test
    fun promptInjectionHonorsSingleRunnableModeAndIncludesDomainSkills() {
        val skills = AioSkillRegistry.matchSkills("create me the solar system")
        val skillsBlock = AioSkillRegistry.formatSkillsBlock(skills, compactForWebSession = true)
        val prompt = PromptInjectionBuilder.buildCodingPrompt(
            model = testModel(),
            identityName = "AIO",
            autoApproveEnabled = true,
            toolManifest = "SHOULD_BE_HIDDEN_ON_COMPACT_SINGLE",
            domainSkillsBlock = skillsBlock,
            preferSingleRunnableOutput = true,
            compactForWebSession = true
        )
        assertTrue("Prompt should include domain skills block", prompt.contains("<domain_skills>"))
        assertTrue("Prompt should include single-runnable instruction", prompt.contains("COMPLETE SELF-CONTAINED BUILD"))
        assertFalse("Prompt should not mandate dusk_scaffold when single runnable output is active", prompt.contains("use `dusk_scaffold`"))
        assertFalse("Prompt should suppress bloated toolManifest on compact Web Session turns", prompt.contains("SHOULD_BE_HIDDEN_ON_COMPACT_SINGLE"))
    }
}
