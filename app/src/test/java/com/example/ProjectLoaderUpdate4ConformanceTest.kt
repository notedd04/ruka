package com.example

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AioDatabase
import com.example.engine.AioLocalShellEngine
import com.example.engine.AioPatchEngine
import com.example.engine.AioSandboxVfs
import com.example.engine.ProjectFileCacheRepository
import com.example.engine.ProjectMemoryBank
import com.example.engine.ProjectWebViewLoader
import com.example.engine.VfsManifest
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

private class FakeWebResourceRequest(
    private val url: Uri,
    private val method: String = "GET",
    private val headers: Map<String, String> = emptyMap()
) : WebResourceRequest {
    override fun getUrl(): Uri = url
    override fun isForMainFrame(): Boolean = url.path.isNullOrBlank() || url.path == "/" || url.path?.endsWith(".html") == true
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = method
    override fun getRequestHeaders(): MutableMap<String, String> = headers.toMutableMap()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProjectLoaderUpdate4ConformanceTest {

    private lateinit var context: Context
    private lateinit var vfs: AioSandboxVfs
    private lateinit var loader: ProjectWebViewLoader
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vfs = AioSandboxVfs(context)
        loader = ProjectWebViewLoader(context, vfs)
    }

    @After
    fun tearDown() = runBlocking {
        createdProjectIds.forEach { pid ->
            runCatching { vfs.deleteProjectDirectory(pid) }
        }
    }

    private fun newTestProjectId(prefix: String): String {
        val id = "${prefix}_${UUID.randomUUID().toString().take(8)}"
        createdProjectIds += id
        return id
    }

    @Test
    fun `three-file project resolves per-project https origin and exact MIME types`() = runBlocking {
        val pid = newTestProjectId("t1_threefile")
        val manifest = vfs.ensureProjectWorkspace(
            projectId = pid,
            title = "Neon Bricks",
            category = "game",
            entryPath = "src/index.html"
        )
        vfs.syncSourceFileToVfs(pid, "src/index.html", "<!doctype html><html><link rel=\"stylesheet\" href=\"./styles.css\"><script type=\"module\" src=\"./main.js\"></script></html>")
        vfs.syncSourceFileToVfs(pid, "src/styles.css", "body { background: #111; }")
        vfs.syncSourceFileToVfs(pid, "src/main.js", "export const ok = true;")

        val preflight = loader.preflightProject(pid)
        assertTrue("Preflight failed: ${preflight.errors}", preflight.ok)
        assertEquals("https://p-${manifest.slug}.aio.local/src/index.html", preflight.launchUrl)

        val originBase = manifest.projectOriginBaseUrl()
        val htmlResp = loader.interceptRequest(FakeWebResourceRequest(Uri.parse("${originBase}src/index.html")), manifest.slug)
        val cssResp = loader.interceptRequest(FakeWebResourceRequest(Uri.parse("${originBase}src/styles.css")), manifest.slug)
        val jsResp = loader.interceptRequest(FakeWebResourceRequest(Uri.parse("${originBase}src/main.js")), manifest.slug)

        assertEquals(200, htmlResp?.statusCode)
        assertEquals("text/html", htmlResp?.mimeType)
        assertEquals(200, cssResp?.statusCode)
        assertEquals("text/css", cssResp?.mimeType)
        assertEquals(200, jsResp?.statusCode)
        assertEquals("text/javascript", jsResp?.mimeType)
        assertTrue(jsResp?.responseHeaders?.get("Cache-Control")?.contains("no-cache") == true)
        assertNotNull(jsResp?.responseHeaders?.get("ETag"))
    }

    @Test
    fun `forty-file nested ES module graph resolves relative parent imports and dist fallback`() = runBlocking {
        val pid = newTestProjectId("t2_40files")
        val manifest = vfs.ensureProjectWorkspace(
            projectId = pid,
            title = "Star Engine",
            category = "game",
            entryPath = "src/app/index.html"
        )
        vfs.syncSourceFileToVfs(pid, "src/app/index.html", "<!doctype html><script type=\"module\" src=\"./boot.js\"></script>")
        vfs.syncSourceFileToVfs(pid, "src/app/boot.js", "import { core } from '../core/m0.js'; console.log(core);")
        for (i in 0 until 38) {
            vfs.syncSourceFileToVfs(pid, "src/core/m$i.js", "export const m$i = $i;")
        }
        // Build artifact in dist/app/bundle.mjs
        vfs.syncSourceFileToVfs(pid, "dist/app/bundle.mjs", "export const bundled = true;")

        val originBase = manifest.projectOriginBaseUrl()
        val resolvedParent = Uri.parse("${originBase}src/app/boot.js").let { base ->
            Uri.parse(java.net.URI(base.toString()).resolve("../core/m17.js").toString())
        }
        val moduleResp = loader.interceptRequest(FakeWebResourceRequest(resolvedParent), manifest.slug)
        assertEquals(200, moduleResp?.statusCode)
        assertEquals("text/javascript", moduleResp?.mimeType)
        assertTrue(moduleResp!!.data.readBytes().decodeToString().contains("m17 = 17"))

        // Fallback from src/app/bundle.mjs -> dist/app/bundle.mjs
        val distFallbackResp = loader.interceptRequest(
            FakeWebResourceRequest(Uri.parse("${originBase}src/app/bundle.mjs")),
            manifest.slug
        )
        assertEquals(200, distFallbackResp?.statusCode)
        assertEquals("text/javascript", distFallbackResp?.mimeType)
        assertTrue(distFallbackResp!!.data.readBytes().decodeToString().contains("bundled = true"))
    }

    @Test
    fun `byte range request returns 206 partial content and 416 on out of bounds`() = runBlocking {
        val pid = newTestProjectId("t3_range")
        val manifest = vfs.ensureProjectWorkspace(projectId = pid, title = "Audio Synth")
        val root = vfs.projectDir(pid)
        val audioBytes = ByteArray(1024) { idx -> (idx % 251).toByte() }
        File(root, "assets/synth.wav").apply {
            parentFile?.mkdirs()
            writeBytes(audioBytes)
        }

        val uri = Uri.parse("${manifest.projectOriginBaseUrl()}assets/synth.wav")
        val partialResp = loader.interceptRequest(
            FakeWebResourceRequest(uri, headers = mapOf("Range" to "bytes=100-199")),
            manifest.slug
        )
        assertEquals(206, partialResp?.statusCode)
        assertEquals("audio/wav", partialResp?.mimeType)
        assertEquals("bytes 100-199/1024", partialResp?.responseHeaders?.get("Content-Range"))
        assertEquals("100", partialResp?.responseHeaders?.get("Content-Length"))
        val slice = partialResp!!.data.readBytes()
        assertArrayEquals(audioBytes.copyOfRange(100, 200), slice)

        val oobResp = loader.interceptRequest(
            FakeWebResourceRequest(uri, headers = mapOf("Range" to "bytes=5000-6000")),
            manifest.slug
        )
        assertEquals(416, oobResp?.statusCode)
    }

    @Test
    fun `case sensitivity near-miss logs exact diagnostic and blocks path traversal with 403`() = runBlocking {
        val pid = newTestProjectId("t4_casesec")
        val manifest = vfs.ensureProjectWorkspace(projectId = pid, title = "Case Check")
        vfs.syncSourceFileToVfs(pid, "src/GameLoop.js", "export const step = 1;")

        val diagnostics = mutableListOf<String>()
        val nearMiss = loader.interceptRequest(
            FakeWebResourceRequest(Uri.parse("${manifest.projectOriginBaseUrl()}src/gameloop.js")),
            manifest.slug,
            onDiagnosticError = { diagnostics += it }
        )
        assertEquals(404, nearMiss?.statusCode)
        assertTrue(diagnostics.any { it.contains("Case-sensitivity mismatch", ignoreCase = true) && it.contains("GameLoop.js") })

        val traversal = loader.interceptRequest(
            FakeWebResourceRequest(Uri.parse("${manifest.projectOriginBaseUrl()}src/%2e%2e/%2e%2e/etc/passwd")),
            manifest.slug
        )
        assertEquals(403, traversal?.statusCode)
    }

    @Test
    fun `project aio preserves unknown forward-compatible fields and rejects invalid types`() = runBlocking {
        val pid = newTestProjectId("t5_manifest")
        vfs.ensureProjectWorkspace(projectId = pid, title = "Compat App")
        val manifestFile = File(vfs.projectDir(pid), "project.aio")
        val json = JSONObject(manifestFile.readText()).apply {
            put("futureExperimentalFlag", "v99-quantum")
            put("futureObject", JSONObject().put("nested", 42))
        }
        manifestFile.writeText(json.toString(2))

        val loaded = vfs.readManifest(pid)
        assertNotNull(loaded)
        assertTrue(loaded!!.extraUnknownJson.contains("futureExperimentalFlag"))

        val updated = vfs.setManifestKey(pid, "favorite", "true")
        assertTrue(updated.isSuccess)
        val reReadRaw = manifestFile.readText()
        assertTrue("Unknown future keys must round-trip safely", reReadRaw.contains("v99-quantum"))
        assertTrue(reReadRaw.contains("\"nested\""))

        val errors = vfs.validateManifestJson("""{"schemaVersion": 1}""")
        assertTrue("Missing required fields must produce schema validation errors", errors.isNotEmpty())
    }

    @Test
    fun `three hundred project manifest index lists cleanly under 100ms`() = runBlocking {
        val dirRoot = vfs.workRoot
        dirRoot.mkdirs()
        val now = System.currentTimeMillis()
        val syntheticDirs = mutableListOf<File>()
        try {
            for (i in 1..300) {
                val slug = "bench-proj-$i"
                val dir = File(dirRoot, slug).apply { mkdirs() }
                syntheticDirs += dir
                val m = VfsManifest(
                    projectId = "bench_$i",
                    slug = slug,
                    title = "Benchmark $i",
                    currentRevision = 1,
                    patchCount = 0,
                    activeHash = "",
                    entryPath = "src/index.html",
                    category = "web-app",
                    createdAtMillis = now,
                    updatedAtMillis = now + i
                )
                File(dir, "project.aio").writeText(m.toJson().toString())
            }
            // Trigger index cache build once, then measure cached listing speed
            val built = vfs.listAllProjectManifests()
            assertTrue(built.size >= 300)

            val t0 = System.nanoTime()
            val cachedList = vfs.listAllProjectManifests()
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            assertTrue(cachedList.size >= 300)
            assertTrue("Expected < 100ms cached index read for 300+ projects, took ${elapsedMs}ms", elapsedMs < 100L)
        } finally {
            syntheticDirs.forEach { it.deleteRecursively() }
        }
    }

    @Test
    fun `aiop archive export and import roundtrip and single-file modularization with undo`() = runBlocking {
        val pid = newTestProjectId("t6_aiop")
        val legacyHtml = """
            <!doctype html>
            <html>
            <head><title>Legacy Brick</title><style>body { color: #fff; background: #000; }</style></head>
            <body><canvas id="c"></canvas><script>const score = 10; console.log(score);</script></body>
            </html>
        """.trimIndent()

        val migrated = vfs.modularizeSingleFileCreation(pid, "Legacy Brick", legacyHtml, "game", starred = true)
        assertTrue(migrated.favorite)
        val filesAfterMigrate = vfs.listProjectFiles(pid).map { it.relativePath }
        assertTrue(filesAfterMigrate.any { it == "src/styles/main.css" })
        assertTrue(filesAfterMigrate.any { it == "src/app/main.js" })
        assertTrue(File(vfs.projectDir(pid), ".aio/legacy_original.html").exists())

        val aiopBytes = vfs.exportProjectAiop(pid)
        assertTrue(aiopBytes.size > 100)

        val importedRes = vfs.importProjectAiop(aiopBytes)
        assertTrue("Import failed: ${importedRes.exceptionOrNull()}", importedRes.isSuccess)
        val imported = importedRes.getOrThrow()
        createdProjectIds += imported.projectId
        assertTrue(vfs.listProjectFiles(imported.projectId).any { it.relativePath == "src/app/main.js" })

        val undone = vfs.undoModularizeSingleFile(pid)
        assertTrue(undone)
        assertTrue(vfs.readFileContent(pid, "src/index.html")?.contains("Legacy Brick") == true)
    }

    @Test
    fun `dusk shell uses clean project paths enforces elevation gate and normalizes legacy paths`() = runBlocking {
        val pid = newTestProjectId("t7_shell")
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fileCache = ProjectFileCacheRepository(db)
            val memoryBank = ProjectMemoryBank(context, db)
            val patchEngine = AioPatchEngine(db, fileCache, memoryBank, vfs)
            val shell = AioLocalShellEngine(vfs, db, fileCache, patchEngine)
            val m = vfs.ensureProjectWorkspace(projectId = pid, title = "Shell App")
            vfs.syncSourceFileToVfs(pid, "src/index.html", "<!doctype html><html><body>hi</body></html>")

            val pwdRes = shell.execute(pid, "pwd")
            assertEquals(0, pwdRes.exitCode)
            assertEquals("/projects/${m.slug}", pwdRes.output.trim())

            val legacyNorm = vfs.normalizeVirtualDisplayPath("/dusk/home/projects/${m.slug}/src/index.html")
            assertEquals("/projects/${m.slug}/src/index.html", legacyNorm)

            val envRes = shell.execute(pid, "aio env")
            assertEquals(0, envRes.exitCode)
            assertTrue(envRes.output.contains("PROJECT=${m.slug}"))
            assertTrue(envRes.output.contains("PROJECT_ID=${m.projectId}"))

            val blockedSys = shell.execute(pid, "touch /etc/dusk.conf")
            assertEquals(126, blockedSys.exitCode)
            assertTrue(blockedSys.output.contains("[ELEVATION_REQUIRED:"))

            val attachRes = shell.execute(pid, "aio attach src/index.html \"Main Entry\"")
            assertEquals(0, attachRes.exitCode)
            assertTrue(attachRes.output.contains("[[AIO_ATTACH:aio://project/${m.projectId}/src/index.html@r"))
        } finally {
            db.close()
        }
    }
}
