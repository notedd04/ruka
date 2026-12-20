package com.example

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.DefaultSeedCatalogs
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.ProviderId
import com.example.ai.TaskRoutingIntent
import com.example.core.security.SecretProviderKey
import com.example.data.local.DevFileEntity
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.DeviceActionHelper
import com.example.engine.GameEngineType
import com.example.engine.GameShowcasePreset
import com.example.engine.PointscapeEngine
import com.example.data.remote.FsConversation
import com.example.data.remote.FsKnowledgeNode
import com.example.data.remote.FsModelCollection
import com.example.data.remote.FsWorkflow
import com.example.data.remote.FsWorkspace
import com.example.engine.UniversalVoiceEngine
import com.example.ui.components.detectStreamingDraftInfo
import com.example.ui.components.estimateDraftProgressPercent
import com.example.ui.theme.IconCostume
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.resolveAioVisualTokens
import com.example.ui.theme.resolveColorScheme
import com.example.voice.VoiceCallUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast local JVM unit tests for AIO Mobile core engines, routing, voice sanitization,
 * and OpenRouter multi-turn context compaction.
 */
class ExampleUnitTest {

    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `pointscape 3d engine builds playable html runtime without custom dsl`() {
        val prompt = PointscapeEngine.buildGameGeneratorSystemPrompt(GameEngineType.POINTSCAPE, isEdit = false)
        assertTrue(prompt.isNotBlank())
        val presetHtml = GameShowcasePreset.POINTSCAPE_ROOM.htmlContent
        assertTrue(presetHtml.contains("<canvas"))
    }

    @Test
    fun `model router honors free guarantee when requested`() {
        val router = ModelRouter()
        val freeModel = CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "OpenRouter Auto Free",
            description = "Free pool",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        )
        val decision = router.routeTask(
            TaskRoutingIntent.FREE_ONLY,
            listOf(freeModel) + DefaultSeedCatalogs.deepSeek,
            preferFreeOnly = true
        )
        assertNotNull(decision)
        assertTrue(decision!!.selectedModel.isFree)
        assertFalse(decision.requiresPaidConfirmation)
    }

    @Test
    fun `universal voice speech sanitizer strips fenced blocks markdown links and urls`() {
        val raw = "Sure! **Alarm** is set via [Clock](https://example.com/clock).\n```aio-action\n{\"type\":\"set_alarm\"}\n```\nReady."
        val cleaned = UniversalVoiceEngine.sanitizeSpeechText(raw)
        assertEquals("Sure! Alarm is set via Clock. Ready.", cleaned)
    }

    @Test
    fun `conversation context compactor compacts long multi-turn threads for openrouter free models`() {
        val freeModel = CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "OpenRouter Auto Free",
            description = "Free tier",
            contextLength = 8_192,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        )
        val turns = (1..14).map { idx ->
            val role = if (idx % 2 == 1) "user" else "assistant"
            ChatTurn(role, "Turn $idx: Discussing project milestone details and architecture notes for AIO Mobile.")
        }
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = turns,
            systemPrompt = "You are a helpful assistant.",
            model = freeModel,
            maxRecentTurns = 8
        )
        assertTrue(compacted.summarizedTurnCount >= 6)
        assertTrue(compacted.turns.first().content.contains("Earlier conversation recap"))
        assertTrue(compacted.turns.last().content.contains("Turn 14"))
        val maxOut = ConversationContextCompactor.recommendedMaxOutputTokens(freeModel, compacted.estimatedInputTokens)
        assertTrue(compacted.estimatedInputTokens + maxOut <= freeModel.contextLength)
    }

    @Test
    fun `device action duration formatter formats cleanly`() {
        assertEquals("25m", DeviceActionHelper.formatDuration(1500))
        assertEquals("1h 30m", DeviceActionHelper.formatDuration(5400))
        assertEquals("45s", DeviceActionHelper.formatDuration(45))
    }

    @Test
    fun `ark engine builder produces playable html bundle for categories`() {
        assertEquals(ArkCategory.GAME, ArkEngineBuilder.parseCategory("arcade_game"))
        assertEquals(ArkCategory.VISUAL_NOVEL, ArkEngineBuilder.parseCategory("visual_novel"))
        val emptyProject = ArkEngineBuilder.buildHtmlBundle(
            kindRaw = "game",
            title = "Cobalt Dodge",
            subtitle = "Interactive wave arena",
            rawCode = ""
        )
        assertTrue(emptyProject.htmlContent.contains("Cobalt Dodge"))
        assertTrue(emptyProject.htmlContent.contains("No runnable code was generated yet"))
        assertFalse(emptyProject.htmlContent.contains("<canvas"))

        val project = ArkEngineBuilder.buildHtmlBundle(
            kindRaw = "game",
            title = "Cobalt Dodge",
            subtitle = "Interactive wave arena",
            rawCode = "<!doctype html><html><head><title>Cobalt Dodge</title></head><body><canvas id=\"c\"></canvas></body></html>"
        )
        assertTrue(project.htmlContent.contains("<canvas"))
        assertTrue(project.htmlContent.contains("Cobalt Dodge"))
        assertEquals("Cobalt Dodge", project.title)
    }

    @Test
    fun `legacy gemini ids normalize while preserving live gemini 4 models`() {
        assertEquals("gemini-4-hydrogen", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-hydrogen"))
        assertEquals("gemini-4-neon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-neon"))
        assertEquals("gemini-4-carbon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-carbon"))
        assertEquals("gemini-4-argon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-argon"))
        assertEquals("gemini-4-hydrogen", GeminiFirebaseAdapter.normalizeLegacyModelId("models/gemini-4-hydrogen"))
        assertEquals("gemini-3.8-flash", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.5-transcribe"))
        assertEquals("gemini-3.5-flash-lite", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.1-flash-lite"))
        assertEquals("gemini-3-pro-image", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3-pro-image-preview"))
        assertEquals("gemini-3.1-flash-tts-preview", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.8-flash-tts"))
    }

    @Test
    fun `voice ui state displays all three tts engines cleanly`() {
        assertEquals(3, VoiceNaturalnessMode.entries.size)
        assertEquals(
            "Device Neural",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.AUTO_NEURAL_DEVICE).activeTtsEngineDisplay
        )
        assertEquals(
            "Gemini Natural Voice",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.GEMINI_NATURAL).activeTtsEngineDisplay
        )
        assertEquals(
            "OpenAI TTS-1",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.OPENAI_TTS).activeTtsEngineDisplay
        )
    }

    @Test
    fun `secret vault enum excludes removed puter token and keeps active providers`() {
        assertTrue(SecretProviderKey.entries.none { it.name.contains("PUTER", ignoreCase = true) })
        assertTrue(ProviderId.entries.none { it.name.contains("PUTER", ignoreCase = true) })
        assertTrue(SecretProviderKey.entries.contains(SecretProviderKey.OPENROUTER))
        assertTrue(SecretProviderKey.entries.contains(SecretProviderKey.GROQ))
    }

    @Test
    fun `firestore update maps never mutate immutable userId or createdAt fields`() {
        val wsUpdate = FsWorkspace(id = "ws1", userId = "u1", name = "Research").toUpdateMap()
        assertFalse("userId" in wsUpdate)
        assertFalse("createdAt" in wsUpdate)
        assertEquals(setOf("name", "description", "systemInstructions", "godotProjectName", "remoteEndpoint", "updatedAt"), wsUpdate.keys)

        val convUpdate = FsConversation(id = "c1", userId = "u1", workspaceId = "ws1", title = "Chat").toUpdateMap()
        assertEquals(setOf("workspaceId", "title", "pinned", "providerId", "modelId", "summary", "updatedAt"), convUpdate.keys)

        val knUpdate = FsKnowledgeNode(id = "k1", userId = "u1", workspaceId = "ws1", title = "Fact", sourceOrigin = "Web").toUpdateMap()
        assertEquals(setOf("workspaceId", "kind", "title", "body", "sourceOrigin", "verificationStatus", "tags", "updatedAt"), knUpdate.keys)

        val wfUpdate = FsWorkflow(id = "w1", userId = "u1", workspaceId = "ws1", name = "Pipe").toUpdateMap()
        assertEquals(setOf("workspaceId", "name", "description", "nodesJson", "edgesJson", "lastRunStatus", "updatedAt"), wfUpdate.keys)

        val colUpdate = FsModelCollection(id = "m1", userId = "u1", name = "Coding").toUpdateMap()
        assertEquals(setOf("name", "description", "modelIds", "updatedAt"), colUpdate.keys)
    }

    @Test
    fun `all five theme profiles resolve distinct dark and light visual tokens and color schemes`() {
        assertEquals(5, ThemeProfile.entries.size)
        val darkGlows = mutableSetOf<Long>()
        val lightPrimaries = mutableSetOf<Long>()

        ThemeProfile.entries.forEach { profile ->
            val darkTokens = resolveAioVisualTokens(profile, isDark = true)
            val lightTokens = resolveAioVisualTokens(profile, isDark = false)
            val darkScheme = resolveColorScheme(profile, isDark = true)
            val lightScheme = resolveColorScheme(profile, isDark = false)

            assertTrue(darkTokens.isDark)
            assertFalse(lightTokens.isDark)
            assertNotEquals(darkTokens.backdropTop, lightTokens.backdropTop)
            assertNotEquals(darkScheme.background, lightScheme.background)
            assertTrue(darkTokens.glowPrimary.alpha > 0f)
            assertTrue(lightTokens.glowPrimary.alpha > 0f)

            darkGlows.add(darkTokens.glowPrimary.value.toLong())
            lightPrimaries.add(lightScheme.primary.value.toLong())
        }

        assertEquals(5, darkGlows.size)
        assertEquals(5, lightPrimaries.size)
    }

    @Test
    fun `v3 icon costumes have unique labels and non-empty descriptions`() {
        assertEquals(4, IconCostume.entries.size)
        assertEquals(4, IconCostume.entries.map { it.label }.toSet().size)
        assertTrue(IconCostume.entries.all { it.subtitle.isNotBlank() })
    }

    @Test
    fun `theme color scheme registry resolves named profiles accurately`() {
        assertEquals(ThemeProfile.COBALT_OBSIDIAN, com.example.ui.theme.AioThemeColorSchemes.byName("Cobalt Obsidian"))
        assertEquals(ThemeProfile.CYBERPUNK_NEON, com.example.ui.theme.AioThemeColorSchemes.byName("Neon Cyberpunk"))
        assertEquals(ThemeProfile.SUNSET_LUXE, com.example.ui.theme.AioThemeColorSchemes.byName("Sunset Luxe"))
        assertEquals(ThemeProfile.MATRIX_AMBER, com.example.ui.theme.AioThemeColorSchemes.byName("Matrix Amber"))

        val darkCyber = com.example.ui.theme.AioThemeColorSchemes.darkSchemeFor(ThemeProfile.CYBERPUNK_NEON)
        val lightSunset = com.example.ui.theme.AioThemeColorSchemes.lightSchemeFor(ThemeProfile.SUNSET_LUXE)
        assertNotEquals(darkCyber.primary, lightSunset.primary)
    }

    @Test
    fun `ark engine builder instruments full html and wraps raw js safely with origin and key shim`() {
        assertEquals("https://aio.ark.local/", ArkEngineBuilder.ARK_ORIGIN_BASE_URL)

        val fullHtmlDoc = "<!DOCTYPE html><html><head><title>Arcade</title></head><body><canvas id='c'></canvas></body></html>"
        val instrumented = ArkEngineBuilder.buildHtmlBundle("game", "Arcade", "Test", fullHtmlDoc)
        assertTrue(instrumented.htmlContent.contains("__aioDispatchKey"))
        assertTrue(instrumented.htmlContent.contains("localStorage"))
        assertTrue(instrumented.htmlContent.contains("touch-action: none"))

        val rawJs = "const canvas = document.createElement('canvas'); document.body.appendChild(canvas);"
        val wrappedJs = ArkEngineBuilder.buildHtmlBundle("game", "Raw JS Runner", "Runner", rawJs)
        assertTrue(wrappedJs.htmlContent.contains("<script>"))
        assertTrue(wrappedJs.htmlContent.contains("Raw JS Runner"))
        assertTrue(wrappedJs.htmlContent.contains("__aioDispatchKey"))
    }

    @Test
    fun `streaming draft detector parses partial ark json and bounds progress`() {
        assertEquals(12, estimateDraftProgressPercent(0))
        assertEquals(99, estimateDraftProgressPercent(50_000))

        val partialArk = """{"kind":"game","title":"Neon Bricks","subtitle":"Arcade","""
        val draft = detectStreamingDraftInfo("aio-ark", partialArk)
        assertNotNull(draft)
        assertEquals("Neon Bricks", draft!!.title)
        assertEquals("GAME", draft.kindLabel)
        assertTrue(draft.progressPercent in 12..99)
    }

    @Test
    fun `ark flagship grand metro template bundles cleanly across 4 modular ts files`() {
        val specs = com.example.engine.ArkFlagshipTemplates.grandMetroFiles()
        assertEquals(4, specs.size)
        val paths = specs.map { it.path }.toSet()
        assertTrue("src/config.ts" in paths)
        assertTrue("src/entities.ts" in paths)
        assertTrue("src/hud.ts" in paths)
        assertTrue("src/main.ts" in paths)

        val bundled = com.example.engine.ArkProjectBundler.bundleSpecs(
            specs = specs,
            projectTitle = "Grand Metro",
            preferredEntryPath = "src/main.ts"
        )
        assertTrue(bundled.project.htmlContent.contains("__aioProjectModules"))
        assertTrue(bundled.project.htmlContent.contains("__aioSetAnalogStick"))
        assertTrue(bundled.project.htmlContent.contains("@aio/world"))
        assertTrue(bundled.project.htmlContent.contains("@aio/audio"))
        assertTrue(bundled.project.htmlContent.contains("@aio/fx"))
        assertTrue("Expected Grand Metro audit pass: ${bundled.auditReport.formatDiagnostics()}", bundled.auditReport.passed)
        assertEquals(4, bundled.bundledCount)
    }

    @Test
    fun `ark project bundler extracts multi-file ai blocks and sanitizes traversal paths`() {
        val aiReply = """
            Here is your game update:
            ```file:src/config.ts
            export const SPEED: number = 220;
            ```
            ```file:../../evil.ts
            export const BAD = 1;
            ```
            ```file:src/main.ts
            import { createStage } from '@aio/game';
            import { SPEED } from './config';
            const s = createStage();
            console.log(SPEED, s.width);
            ```
        """.trimIndent()
        val files = com.example.engine.ArkProjectBundler.extractMultiFileBlocks(aiReply)
        assertTrue(files.any { it.path == "src/config.ts" })
        assertTrue(files.any { it.path == "src/main.ts" })
        assertTrue(files.none { it.path.contains("..") })
    }

    @Test
    fun `ark audit engine allows relative workspace imports and strips class field types`() {
        val src = """
            import { createStage } from '@aio/game';
            import { SPEED } from './config';
            class Car {
                x: number = 0;
                speed: number = SPEED;
            }
            const c = new Car();
            const stage = createStage();
            console.log(c.x, stage.width);
        """.trimIndent()
        val report = com.example.engine.ArkAuditEngine.auditTypeScript(src, setOf("src/config.ts", "src/main.ts"))
        assertTrue("Expected audit to pass, got: ${report.formatDiagnostics()}", report.passed)
        assertFalse(report.transpiledJsPreview.contains("x: number"))

        val ternarySrc = """
            const z: number = flag ? clamp(1 - x, 0, 1) : 1.05;
            const g: number = ok ? (a + b) : c;
            const fn = (v: number): number => v * 2;
            function calc(a: number): { total: number } { return { total: a }; }
        """.trimIndent()
        val tJs = com.example.engine.ArkAuditEngine.transpileTypeScriptToJs(ternarySrc)
        assertTrue("Ternary call branch mangled: $tJs", tJs.contains("clamp(1 - x, 0, 1) : 1.05;"))
        assertTrue("Ternary grouped branch mangled: $tJs", tJs.contains("(a + b) : c;"))
        assertTrue("Typed arrow function mangled: $tJs", tJs.contains("(v) => v * 2;"))
        assertTrue("Object return type mangled: $tJs", tJs.contains("function calc(a) { return { total: a }; }"))
    }

    @Test
    fun `all bundled ark runtime scripts pass strict node js syntax check`() {
        val nodeBinary = listOf("/usr/local/bin/node", "/usr/bin/node", "node").firstOrNull { candidate ->
            runCatching {
                val p = ProcessBuilder(candidate, "--version").start()
                p.waitFor() == 0
            }.getOrDefault(false)
        } ?: return // Skip only on environments without Node.js

        val scriptRegex = Regex("""<script(?:\s[^>]*)?>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
        fun assertJsValid(label: String, js: String) {
            if (js.isBlank()) return
            val tmp = java.io.File.createTempFile("ark_check_", ".js")
            try {
                tmp.writeText(js)
                val proc = ProcessBuilder(nodeBinary, "--check", tmp.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val output = proc.inputStream.bufferedReader().readText()
                val exit = proc.waitFor()
                assertEquals("JS syntax error in $label:\n$output", 0, exit)
            } finally {
                tmp.delete()
            }
        }

        fun checkHtml(label: String, html: String) {
            val matches = scriptRegex.findAll(html).toList()
            assertTrue("Expected at least one <script> block in $label", matches.isNotEmpty())
            matches.forEachIndexed { idx, m ->
                assertJsValid("$label#script[$idx]", m.groupValues[1])
            }
        }

        assertJsValid("ArkSdkCatalog.BUNDLED_ARK_SDK_JS", com.example.engine.ArkSdkCatalog.BUNDLED_ARK_SDK_JS)
        checkHtml("GrandMetro", com.example.engine.ArkFlagshipTemplates.buildGrandMetroProject().htmlContent)
        checkHtml(
            "NeonOrbitalTS",
            ArkEngineBuilder.buildTypeScriptBundle(
                kindRaw = "game",
                title = "Neon Orbital Pulse (TS)",
                tsCode = com.example.engine.ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
            ).htmlContent
        )
        checkHtml("CobaltPulseDodge", ArkEngineBuilder.buildHtmlBundle("game", "Cobalt Pulse Dodge", "Arcade", "").htmlContent)
        checkHtml("VisualNovelPreset", ArkEngineBuilder.buildHtmlBundle("visual_novel", "Neon Story", "Story", "").htmlContent)
        checkHtml("MicroAppPreset", ArkEngineBuilder.buildHtmlBundle("micro_app", "Timer Utility", "Utility", "").htmlContent)
        GameShowcasePreset.entries.forEach { preset ->
            checkHtml("Showcase:${preset.name}", preset.htmlContent)
        }
    }

    @Test
    fun `all bundled renderers execute cleanly with non-black draws and recover from zero viewport`() {
        val nodeBinary = listOf("/usr/local/bin/node", "/usr/bin/node", "node").firstOrNull { candidate ->
            runCatching {
                val p = ProcessBuilder(candidate, "--version").start()
                p.waitFor() == 0
            }.getOrDefault(false)
        } ?: return

        val harnessJs = """
const fs = require('fs');
const vm = require('vm');

const htmlPath = process.argv[2];
const mode = process.argv[3] || 'generic';
const html = fs.readFileSync(htmlPath, 'utf8');

const scriptRegex = /<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/gi;
const scripts = [];
let m;
while ((m = scriptRegex.exec(html)) !== null) {
  if (m[1] && m[1].trim()) scripts.push(m[1]);
}
if (!scripts.length) {
  console.error('NO_SCRIPTS');
  process.exit(1);
}

const idRegex = /<([a-zA-Z0-9-]+)\b[^>]*\bid=["']([^"']+)["'][^>]*>/gi;
const elementTags = new Map();
while ((m = idRegex.exec(html)) !== null) {
  elementTags.set(m[2], m[1].toLowerCase());
}

const errors = [];
const nanCalls = [];
let nowMs = 100;
let rafQueue = [];
let rafId = 1;
const resizeObservers = [];

function checkNums(op, args) {
  for (let i = 0; i < args.length; i++) {
    const v = args[i];
    if (typeof v === 'number' && !Number.isFinite(v)) {
      if (nanCalls.length < 10) nanCalls.push(op + '(' + args.join(',') + ')');
    }
  }
}

function makeStats() {
  return {
    bgFills: 0,
    nonBgFills: 0,
    strokes: 0,
    texts: 0,
    distinctColors: new Set(),
    isDarkBg: (style) => {
      if (typeof style !== 'string') return false;
      const s = style.trim().toLowerCase();
      return s === '#000' || s === '#000000' || s === '#0b0d12' || s === '#0b0e16' ||
        s === '#0b101b' || s === '#070a12' || s === '#0e121b' || s === '#090d16' ||
        s === '#06080f' || s === '#050305' || s === '#070508' || s === '#08060a' ||
        s === '#0a0d14' || s === '#0c101a' || s === 'rgb(0,0,0)';
    }
  };
}

let frameStats = makeStats();
const allCanvases = [];

function makeEmitter() {
  const map = new Map();
  return {
    addEventListener(type, fn) {
      if (!map.has(type)) map.set(type, []);
      map.get(type).push(fn);
    },
    removeEventListener(type, fn) {
      const list = map.get(type);
      if (!list) return;
      const idx = list.indexOf(fn);
      if (idx >= 0) list.splice(idx, 1);
    },
    dispatchEvent(ev) {
      const e = ev || { type: '' };
      if (!e.preventDefault) e.preventDefault = () => {};
      if (!e.stopPropagation) e.stopPropagation = () => {};
      const list = (map.get(e.type) || []).slice();
      for (const fn of list) fn(e);
      return true;
    }
  };
}

const elements = new Map();
let vpW = 0;
let vpH = 0;

function createCanvasCtx(canvas) {
  let fillStyle = '#000000';
  let strokeStyle = '#000000';
  let lineWidth = 1;
  let globalAlpha = 1;
  const ctx = {
    canvas,
    get fillStyle() { return fillStyle; },
    set fillStyle(v) { fillStyle = v; },
    get strokeStyle() { return strokeStyle; },
    set strokeStyle(v) { strokeStyle = v; },
    get lineWidth() { return lineWidth; },
    set lineWidth(v) { lineWidth = v; },
    get globalAlpha() { return globalAlpha; },
    set globalAlpha(v) { checkNums('globalAlpha', [v]); globalAlpha = v; },
    font: '12px sans-serif',
    textAlign: 'left',
    textBaseline: 'alphabetic',
    lineCap: 'butt',
    lineJoin: 'miter',
    globalCompositeOperation: 'source-over',
    shadowBlur: 0,
    shadowColor: 'transparent',
    save() {},
    restore() {},
    clip() {},
    setLineDash() {},
    setTransform(a, b, c, d, e, f) { checkNums('setTransform', [a, b, c, d, e, f]); },
    resetTransform() {},
    scale(x, y) { checkNums('scale', [x, y]); },
    translate(x, y) { checkNums('translate', [x, y]); },
    rotate(r) { checkNums('rotate', [r]); },
    beginPath() {},
    closePath() {},
    moveTo(x, y) { checkNums('moveTo', [x, y]); },
    lineTo(x, y) { checkNums('lineTo', [x, y]); },
    quadraticCurveTo(cpx, cpy, x, y) { checkNums('quad', [cpx, cpy, x, y]); },
    bezierCurveTo(a, b, c, d, e, f) { checkNums('bezier', [a, b, c, d, e, f]); },
    arc(x, y, r, s, e) { checkNums('arc', [x, y, r, s, e]); },
    ellipse(x, y, rx, ry, rot, s, e) { checkNums('ellipse', [x, y, rx, ry, rot, s, e]); },
    rect(x, y, w, h) { checkNums('rect', [x, y, w, h]); },
    roundRect(x, y, w, h, r) { checkNums('roundRect', [x, y, w, h, typeof r === 'number' ? r : 0]); },
    clearRect(x, y, w, h) { checkNums('clearRect', [x, y, w, h]); },
    fillRect(x, y, w, h) {
      checkNums('fillRect', [x, y, w, h]);
      if (w <= 0 || h <= 0 || globalAlpha <= 0) return;
      const coversScreen = vpW > 0 && vpH > 0 && w >= vpW * 0.9 && h >= vpH * 0.9;
      if (coversScreen && frameStats.isDarkBg(fillStyle)) {
        frameStats.bgFills++;
      } else {
        frameStats.nonBgFills++;
        if (typeof fillStyle === 'string') frameStats.distinctColors.add(fillStyle);
        else frameStats.distinctColors.add('[gradient]');
      }
    },
    strokeRect(x, y, w, h) {
      checkNums('strokeRect', [x, y, w, h]);
      if (globalAlpha > 0) frameStats.strokes++;
    },
    fill() {
      if (globalAlpha <= 0) return;
      frameStats.nonBgFills++;
      if (typeof fillStyle === 'string') frameStats.distinctColors.add(fillStyle);
      else frameStats.distinctColors.add('[gradient]');
    },
    stroke() {
      if (globalAlpha <= 0) return;
      frameStats.strokes++;
      if (typeof strokeStyle === 'string') frameStats.distinctColors.add(strokeStyle);
    },
    fillText(txt, x, y) {
      checkNums('fillText', [x, y]);
      if (globalAlpha > 0 && String(txt).length > 0) frameStats.texts++;
    },
    strokeText(txt, x, y) { checkNums('strokeText', [x, y]); },
    measureText(txt) { return { width: String(txt || '').length * 7 }; },
    createLinearGradient(x0, y0, x1, y1) {
      checkNums('createLinearGradient', [x0, y0, x1, y1]);
      return { addColorStop() {} };
    },
    createRadialGradient(x0, y0, r0, x1, y1, r1) {
      checkNums('createRadialGradient', [x0, y0, r0, x1, y1, r1]);
      return { addColorStop() {} };
    }
  };
  return ctx;
}

function makeElement(tag, id) {
  const em = makeEmitter();
  const el = {
    tagName: tag.toUpperCase(),
    id: id || '',
    style: {},
    classList: { add() {}, remove() {}, toggle() {}, contains() { return false; } },
    textContent: '',
    innerText: '',
    innerHTML: '',
    width: tag === 'canvas' ? 300 : 0,
    height: tag === 'canvas' ? 150 : 0,
    get clientWidth() { return vpW; },
    get clientHeight() { return vpH; },
    parentElement: null,
    children: [],
    setAttribute() {},
    appendChild(child) { child.parentElement = el; el.children.push(child); return child; },
    getBoundingClientRect() { return { left: 0, top: 0, width: vpW, height: vpH, right: vpW, bottom: vpH }; },
    setPointerCapture() {},
    releasePointerCapture() {},
    click() { em.dispatchEvent({ type: 'click', target: el }); },
    addEventListener: em.addEventListener,
    removeEventListener: em.removeEventListener,
    dispatchEvent: em.dispatchEvent
  };
  if (tag === 'canvas') {
    const ctx = createCanvasCtx(el);
    el.getContext = () => ctx;
    allCanvases.push(el);
  }
  return el;
}

const bodyEl = makeElement('body', 'body');
const docEl = makeElement('html', 'html');
for (const [id, tag] of elementTags.entries()) {
  const el = makeElement(tag, id);
  el.parentElement = bodyEl;
  elements.set(id, el);
}

const lsMap = new Map();
const localStorage = {
  getItem: (k) => (lsMap.has(String(k)) ? lsMap.get(String(k)) : null),
  setItem: (k, v) => { lsMap.set(String(k), String(v)); },
  removeItem: (k) => { lsMap.delete(String(k)); },
  clear: () => lsMap.clear(),
  key: (i) => Array.from(lsMap.keys())[i] || null,
  get length() { return lsMap.size; }
};

const winEmitter = makeEmitter();
const docEmitter = makeEmitter();

const windowObj = {
  get innerWidth() { return vpW; },
  get innerHeight() { return vpH; },
  devicePixelRatio: 2.75,
  localStorage,
  sessionStorage: localStorage,
  addEventListener: winEmitter.addEventListener,
  removeEventListener: winEmitter.removeEventListener,
  dispatchEvent: winEmitter.dispatchEvent,
  performance: { now: () => nowMs },
  requestAnimationFrame(cb) {
    const id = rafId++;
    rafQueue.push({ id, cb });
    return id;
  },
  cancelAnimationFrame(id) {
    rafQueue = rafQueue.filter((item) => item.id !== id);
  },
  setTimeout(fn) { return 1; },
  clearTimeout() {},
  setInterval() { return 1; },
  clearInterval() {},
  ResizeObserver: class {
    constructor(cb) { this.cb = cb; resizeObservers.push(cb); }
    observe() {}
    disconnect() {}
  },
  Event: class { constructor(type) { this.type = type; } },
  KeyboardEvent: class {
    constructor(type, init) {
      this.type = type;
      Object.assign(this, init || {});
    }
  },
  AudioContext: undefined,
  webkitAudioContext: undefined,
  navigator: { vibrate() {} }
};

const documentObj = {
  documentElement: docEl,
  body: bodyEl,
  activeElement: bodyEl,
  hidden: false,
  getElementById(id) {
    if (elements.has(id)) return elements.get(id);
    return null;
  },
  querySelector(sel) {
    if (sel && sel.startsWith('#')) return elements.get(sel.slice(1)) || null;
    if (sel === 'canvas') return allCanvases[0] || null;
    return null;
  },
  createElement(tag) { return makeElement(tag.toLowerCase(), ''); },
  createElementNS(ns, tag) { return makeElement(tag.toLowerCase(), ''); },
  addEventListener: docEmitter.addEventListener,
  removeEventListener: docEmitter.removeEventListener,
  dispatchEvent: docEmitter.dispatchEvent
};

windowObj.window = windowObj;
windowObj.self = windowObj;
windowObj.globalThis = windowObj;
windowObj.document = documentObj;
windowObj.console = {
  log() {},
  debug() {},
  info() {},
  warn() {},
  error(...args) { errors.push(args.map(String).join(' ')); }
};

const ctx = vm.createContext(windowObj);
Object.assign(ctx, {
  Math, Number, String, Boolean, Array, Object, Set, Map, Date, JSON, RegExp, Error,
  Float32Array, Float64Array, Int32Array, Uint32Array, Uint16Array, Uint8Array,
  parseInt, parseFloat, isNaN, isFinite, NaN, Infinity
});

function stepFrames(count, dtMs = 16.67) {
  let totalNonBg = 0;
  let totalStrokes = 0;
  let totalTexts = 0;
  const colors = new Set();
  for (let i = 0; i < count; i++) {
    frameStats = makeStats();
    nowMs += dtMs;
    const batch = rafQueue.splice(0, rafQueue.length);
    for (const item of batch) {
      item.cb(nowMs);
    }
    totalNonBg += frameStats.nonBgFills;
    totalStrokes += frameStats.strokes;
    totalTexts += frameStats.texts;
    for (const c of frameStats.distinctColors) colors.add(c);
  }
  return { nonBg: totalNonBg, strokes: totalStrokes, texts: totalTexts, colors: colors.size };
}

try {
  // Boot deliberately at 0x0 to verify WebView pre-layout viewport recovery
  for (const code of scripts) {
    vm.runInContext(code, ctx, { timeout: 4000 });
  }
  stepFrames(2);

  // Now simulate real Android viewport layout (412x860)
  vpW = 412;
  vpH = 860;
  for (const cb of resizeObservers) cb([]);
  windowObj.dispatchEvent(new windowObj.Event('resize'));

  const boot = stepFrames(4);
  const primaryCanvas = allCanvases[0];
  if (!primaryCanvas) throw new Error('No canvas found');
  if (primaryCanvas.width < 360 || primaryCanvas.height < 700) {
    throw new Error('Canvas did not recover from 0x0 viewport: ' + primaryCanvas.width + 'x' + primaryCanvas.height);
  }
  if (primaryCanvas.width > Math.ceil(412 * 1.55) || primaryCanvas.height > Math.ceil(860 * 1.55)) {
    throw new Error('DPR cap exceeded (expected <= 1.5): ' + primaryCanvas.width + 'x' + primaryCanvas.height);
  }
  if (boot.nonBg + boot.strokes < 20) {
    throw new Error('Too few non-background draws on initial frame: ' + JSON.stringify(boot));
  }

  if (mode === 'pointflow_room') {
    // Rotate across 4 yaw directions via right-side drag (each ~90 deg)
    for (let step = 0; step < 4; step++) {
      primaryCanvas.dispatchEvent({ type: 'pointerdown', pointerId: 10 + step, clientX: 330, clientY: 420 });
      windowObj.dispatchEvent({ type: 'pointermove', pointerId: 10 + step, clientX: 330 - 190, clientY: 420 });
      windowObj.dispatchEvent({ type: 'pointerup', pointerId: 10 + step, clientX: 140, clientY: 420 });
      const turnStats = stepFrames(2);
      if (turnStats.nonBg < 40) {
        throw new Error('PointFlow room went blank at yaw step ' + step + ': ' + JSON.stringify(turnStats));
      }
    }
    // Walk forward into wall to trigger proximity articulated hands + ripples
    windowObj.__aioStickX = 0;
    windowObj.__aioStickY = -1;
    const wallStats = stepFrames(45, 33.3);
    windowObj.__aioStickY = 0;
    if (wallStats.nonBg < 400) {
      throw new Error('PointFlow room near-wall frames too sparse: ' + JSON.stringify(wallStats));
    }
    // Cycle through all 4 Point Lab modes (VELOCITY, BIT_FLIP, WIRE, FIELD)
    const labBtn = elements.get('lab-btn');
    const seenModes = new Set();
    if (labBtn) {
      for (let mIdx = 0; mIdx < 4; mIdx++) {
        labBtn.click();
        seenModes.add(labBtn.textContent || labBtn.innerText || String(mIdx));
        const modeStats = stepFrames(2);
        if (modeStats.nonBg + modeStats.strokes < 40) {
          throw new Error('PointFlow lab mode blank at ' + mIdx + ': ' + JSON.stringify(modeStats));
        }
      }
    }
    if (seenModes.size < 4) {
      throw new Error('Expected 4 distinct Point Lab modes, saw: ' + Array.from(seenModes).join(', '));
    }
    // Toggle standing lamp
    const actBtn = elements.get('act-btn');
    if (actBtn) { actBtn.click(); stepFrames(2); }
  } else if (mode === 'pointflow_corridor') {
    // Rotate & walk forward through the hallway
    for (let step = 0; step < 4; step++) {
      primaryCanvas.dispatchEvent({ type: 'pointerdown', pointerId: 20 + step, clientX: 340, clientY: 400 });
      windowObj.dispatchEvent({ type: 'pointermove', pointerId: 20 + step, clientX: 160, clientY: 400 });
      windowObj.dispatchEvent({ type: 'pointerup', pointerId: 20 + step, clientX: 160, clientY: 400 });
      const st = stepFrames(2);
      if (st.nonBg + st.strokes < 25) {
        throw new Error('Corridor went blank at yaw step ' + step + ': ' + JSON.stringify(st));
      }
    }
    const radioBtn = elements.get('radio-btn');
    if (radioBtn) { radioBtn.click(); stepFrames(2); }
  }

  if (errors.length > 0) {
    throw new Error('Console errors: ' + errors.join(' | '));
  }
  if (nanCalls.length > 0) {
    throw new Error('Non-finite canvas coords: ' + nanCalls.join(' | '));
  }
  console.log('OK ' + mode + ' canvas=' + primaryCanvas.width + 'x' + primaryCanvas.height + ' draws=' + (boot.nonBg + boot.strokes) + ' colors=' + boot.colors);
} catch (err) {
  console.error('FAIL ' + mode + ': ' + (err && err.stack ? err.stack : String(err)));
  process.exit(1);
}
        """.trimIndent()

        val harnessFile = java.io.File.createTempFile("ark_runtime_harness_", ".js")
        try {
            harnessFile.writeText(harnessJs)
            val targets = listOf(
                Triple("GrandMetro", "generic", com.example.engine.ArkFlagshipTemplates.buildGrandMetroProject().htmlContent),
                Triple(
                    "NeonOrbitalTS",
                    "generic",
                    ArkEngineBuilder.buildTypeScriptBundle(
                        kindRaw = "game",
                        title = "Neon Orbital Pulse (TS)",
                        tsCode = com.example.engine.ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
                    ).htmlContent
                ),
                Triple("CobaltPulseDodge", "generic", ArkEngineBuilder.buildHtmlBundle("game", "Cobalt Pulse Dodge", "Arcade", "").htmlContent),
                Triple("PointFlowRoom", "pointflow_room", GameShowcasePreset.POINTSCAPE_ROOM.htmlContent),
                Triple("PointFlowCorridor", "pointflow_corridor", GameShowcasePreset.POINTSCAPE_PT_HORROR.htmlContent)
            )
            targets.forEach { (label, mode, html) ->
                val htmlFile = java.io.File.createTempFile("ark_stage_${label}_", ".html")
                try {
                    htmlFile.writeText(html)
                    val proc = ProcessBuilder(nodeBinary, harnessFile.absolutePath, htmlFile.absolutePath, mode)
                        .redirectErrorStream(true)
                        .start()
                    val output = proc.inputStream.bufferedReader().readText()
                    val exit = proc.waitFor()
                    assertEquals("Runtime execution failed for $label:\n$output", 0, exit)
                } finally {
                    htmlFile.delete()
                }
            }
        } finally {
            harnessFile.delete()
        }
    }

    @Test
    fun `smart intent blocks casual greetings, approvals, and stop from attaching source`() {
        val sampleGame = """
            ```aio
            @kind game
            @title Skyward Blade
            <ui><canvas id="game"></canvas></ui>
            <logic>let score = 0;</logic>
            ```
        """.trimIndent()
        val history = listOf(
            ChatTurn("user", "Build a 3D action RPG game"),
            ChatTurn("assistant", "Built it!\n$sampleGame")
        )

        listOf("hello", "hi", "yes this is good", "stop", "please stop", "thanks!").forEach { prompt ->
            val intent = com.example.engine.CreationSourceTracker.classifyPromptIntent(prompt, hasInThreadCreation = true)
            assertFalse("Expected $prompt not to trigger creation or edit intent, got $intent",
                intent == com.example.engine.PromptIntent.CREATE_NEW || intent == com.example.engine.PromptIntent.EDIT_CREATION)
            val resolved = com.example.engine.CreationSourceTracker.resolveForFollowUp(prompt, history)
            assertEquals("Expected null active source for '$prompt'", null, resolved)
        }

        assertEquals(
            com.example.engine.PromptIntent.STOP,
            com.example.engine.CreationSourceTracker.classifyPromptIntent("stop", hasInThreadCreation = true)
        )
        assertNotNull(
            com.example.engine.CreationSourceTracker.resolveForFollowUp("add boss battle and dash button", history)
        )
    }

    @Test
    fun `staged creation engine skips casual chat and detects 3D games cleanly`() {
        assertEquals(null, com.example.engine.AioStagedCreationEngine.detectIntendedCategory("hello"))
        assertEquals(null, com.example.engine.AioStagedCreationEngine.detectIntendedCategory("yes this is good"))
        assertEquals(null, com.example.engine.AioStagedCreationEngine.detectIntendedCategory("stop"))
        assertEquals(
            com.example.ui.components.ArtifactCategory.THREE_D_MODEL,
            com.example.engine.AioStagedCreationEngine.detectIntendedCategory("Create a playable 3D Genshin style open world RPG with Three.js")
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.GAME,
            com.example.engine.AioStagedCreationEngine.detectIntendedCategory("Build a P.T. corridor horror game")
        )
    }

    @Test
    fun `three js cdn is permitted with offline fallback while untrusted external scripts remain flagged`() {
        val threeJsWithFallback = """
            <!doctype html><html><head><title>3D World</title>
            <script src="https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.min.js" crossorigin="anonymous"></script>
            </head><body><canvas id="c"></canvas><script>
            if (typeof THREE !== 'undefined') { new THREE.Scene(); } else { document.getElementById('c').getContext('2d').fillRect(0,0,10,10); }
            </script></body></html>
        """.trimIndent()
        val notesClean = com.example.engine.AioCreationCatalog.qualityNotes(threeJsWithFallback, ArkCategory.GAME)
        assertTrue("Expected curated Three.js CDN + fallback not to flag external script error: $notesClean",
            notesClean.none { it.contains("Loads files from the internet") })

        val untrustedCdn = """
            <!doctype html><html><head><script src="https://cdn.example.com/lib.js"></script></head><body><canvas id="c"></canvas></body></html>
        """.trimIndent()
        val notesBlocked = com.example.engine.AioCreationCatalog.qualityNotes(untrustedCdn, ArkCategory.GAME)
        assertTrue("Expected untrusted CDN URL to remain flagged: $notesBlocked",
            notesBlocked.any { it.contains("Loads files from the internet") })
    }

    @Test
    fun `aio format compiles @use three directive into three js cdn head script`() {
        val src = """
            @kind game
            @title Celestial Ruin
            @use three
            <ui><canvas id="scene"></canvas></ui>
            <logic>const ok = typeof THREE !== 'undefined';</logic>
        """.trimIndent()
        val compiled = com.example.engine.AioFormat.compile(src)
        assertTrue(compiled.diagnostics.none { it.contains("Unknown @use") })
        assertTrue(compiled.html.contains("https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.min.js"))
    }

    @Test
    fun `custom provider maps to null vault secret key and ssrf redirect blocker rejects loopback and metadata`() {
        assertEquals(null, com.example.ui.components.secretKeyForProvider(ProviderId.CUSTOM))
        assertEquals(SecretProviderKey.OPENROUTER, com.example.ui.components.secretKeyForProvider(ProviderId.OPENROUTER))

        assertEquals(null, com.example.engine.WebResearchClient.resolveSafeRedirectUrl("https://example.com/a", "http://127.0.0.1/admin"))
        assertEquals(null, com.example.engine.WebResearchClient.resolveSafeRedirectUrl("https://example.com/a", "http://169.254.169.254/latest/meta-data/"))
        assertEquals("https://example.com/docs", com.example.engine.WebResearchClient.resolveSafeRedirectUrl("https://example.com/a", "/docs"))
    }
}


