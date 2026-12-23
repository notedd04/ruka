package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.AioContainer
import com.example.core.stability.BreadcrumbLog
import com.example.data.local.AioDatabase
import com.example.data.local.FileCacheEntity
import com.example.data.local.RecentModelEntity
import com.example.engine.AioSandboxVfs
import com.example.engine.AioToolExecutor
import com.example.engine.AioToolInvocation
import com.example.engine.AioToolRegistry
import com.example.engine.ProjectWebViewLoader
import com.example.engine.ToolCategory
import com.example.engine.WorkspaceTemplates
import com.example.gemini.android.DiagnosticsLogger
import com.example.gemini.android.LocalMediaStreamingProxy
import com.example.gemini.android.RequestJournalStore
import com.example.gemini.android.VaultCipher
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.android.WebSessionVault
import com.example.gemini.android.WebSessionGeminiClient
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import com.example.gemini.protocol.WebAccountState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Socket
import java.util.UUID

private class TestWebRequest(
    private val targetUri: Uri,
    private val reqMethod: String = "GET",
    private val reqHeaders: Map<String, String> = emptyMap()
) : WebResourceRequest {
    override fun getUrl(): Uri = targetUri
    override fun isForMainFrame(): Boolean = true
    override fun isRedirect(): Boolean = false
    override fun hasGesture(): Boolean = false
    override fun getMethod(): String = reqMethod
    override fun getRequestHeaders(): MutableMap<String, String> = reqHeaders.toMutableMap()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase0SecurityHardeningTest {

    @Test
    fun `T0_1 codespace daemon template enforces bearer auth task id validation and omits workspace disclosure on health`() {
        val py = WorkspaceTemplates.SERVER_PY
        assertTrue(py.contains("HTTPBearer"))
        assertTrue(py.contains("require_daemon_auth"))
        assertTrue(py.contains("hmac.compare_digest"))
        assertTrue(py.contains("_validate_task_id"))
        assertTrue(py.contains("status_code=503"))

        // Health endpoint should not leak local workspace path
        val healthSection = py.substringAfter("@app.get(\"/health\")").substringBefore("@app.")
        assertFalse("Health check must not expose workspace path", healthSection.contains("\"workspace\""))
    }

    @Test
    fun `T0_2 project webview loader blocks cross-slug origin and scopes CORS without wildcard`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vfs = AioSandboxVfs(ctx)
        val loader = ProjectWebViewLoader(ctx, vfs)
        val pidA = "t02_a_${UUID.randomUUID().toString().take(6)}"
        val pidB = "t02_b_${UUID.randomUUID().toString().take(6)}"
        try {
            val manA = vfs.ensureProjectWorkspace(pidA, "Alpha App", "app", "src/index.html")
            val manB = vfs.ensureProjectWorkspace(pidB, "Beta Secret", "app", "src/index.html")
            vfs.syncSourceFileToVfs(pidA, "src/index.html", "<html>Alpha</html>")
            vfs.syncSourceFileToVfs(pidB, "src/secret.txt", "TOP_SECRET_DATA")

            val blocked = loader.interceptRequest(
                request = TestWebRequest(Uri.parse("https://p-${manB.slug}.aio.local/src/secret.txt")),
                expectedProjectSlug = manA.slug
            )
            assertNotNull(blocked)
            assertEquals(403, blocked!!.statusCode)
            assertEquals("https://p-${manA.slug}.aio.local", blocked.responseHeaders["Access-Control-Allow-Origin"])
            assertEquals("Origin", blocked.responseHeaders["Vary"])
            assertNotEquals("*", blocked.responseHeaders["Access-Control-Allow-Origin"])

            val allowed = loader.interceptRequest(
                request = TestWebRequest(Uri.parse("https://p-${manA.slug}.aio.local/src/index.html")),
                expectedProjectSlug = manA.slug
            )
            assertEquals(200, allowed?.statusCode)
            assertEquals("https://p-${manA.slug}.aio.local", allowed?.responseHeaders?.get("Access-Control-Allow-Origin"))
        } finally {
            runCatching { vfs.deleteProjectDirectory(pidA) }
            runCatching { vfs.deleteProjectDirectory(pidB) }
        }
    }

    @Test
    fun `T0_3 web session vault fails closed without plaintext key fallback and purges corrupt blobs`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences(WebSessionVault.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().putString("_jvm_fb_key", "legacy_plaintext_key").commit()

        val failingCipher = object : VaultCipher {
            override fun encrypt(plaintext: String): String? = null
            override fun decrypt(encoded: String): String? = null
        }

        val vault = WebSessionVault(ctx, cipher = failingCipher)
        // Legacy plaintext fallback key must be scrubbed on init
        assertFalse(prefs.contains("_jvm_fb_key"))

        // Failing Keystore refuses to persist cookies
        val failed = runCatching {
            vault.saveAccountWithCookies(
                label = "Test User",
                cookieHeader = "__Secure-1PSID=abc123; __Secure-1PSIDTS=xyz789"
            )
        }
        assertTrue(failed.isFailure)
        assertTrue(vault.listAccounts().isEmpty())

        // Seed valid session with in-memory cipher, then replace blob with corrupt fb1 legacy payload
        val workingVault = WebSessionVault(
            ctx,
            cipher = object : VaultCipher {
                override fun encrypt(plaintext: String): String = "ks1:iv:$plaintext"
                override fun decrypt(encoded: String): String? =
                    if (encoded.startsWith("ks1:iv:")) encoded.removePrefix("ks1:iv:") else null
            }
        )
        val acct = workingVault.saveAccountWithCookies(
            label = "Good Account",
            cookieHeader = "__Secure-1PSID=real_cookie_99"
        )
        assertTrue(workingVault.hasCookies(acct.id))

        prefs.edit().putString("blob_${acct.id}", "fb1:iv:legacy_blob").commit()
        assertFalse(workingVault.hasCookies(acct.id))
        assertFalse("Corrupt/legacy blob should be purged", prefs.contains("blob_${acct.id}"))
        assertEquals(WebAccountState.NEEDS_REAUTH, workingVault.findAccount(acct.id)?.state)
    }

    @Test
    fun `T0_4 composite primary keys isolate file_cache across projects and recent_models across providers`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.fileCacheDao().upsert(
                FileCacheEntity(
                    path = "src/index.html",
                    projectId = "proj_one",
                    content = "<h1>One</h1>",
                    contentHash = "h1",
                    lineCount = 1,
                    structureSummary = "html",
                    lastReadAt = 10L,
                    lastModifiedAt = 10L
                )
            )
            db.fileCacheDao().upsert(
                FileCacheEntity(
                    path = "src/index.html",
                    projectId = "proj_two",
                    content = "<h1>Two</h1>",
                    contentHash = "h2",
                    lineCount = 1,
                    structureSummary = "html",
                    lastReadAt = 20L,
                    lastModifiedAt = 20L
                )
            )
            assertEquals("<h1>One</h1>", db.fileCacheDao().getByProjectAndPath("proj_one", "src/index.html")?.content)
            assertEquals("<h1>Two</h1>", db.fileCacheDao().getByProjectAndPath("proj_two", "src/index.html")?.content)

            db.modelCatalogDao().upsertRecent(
                RecentModelEntity(modelId = "llama-3", providerId = "openrouter", displayName = "OR Llama", lastUsedMillis = 1L)
            )
            db.modelCatalogDao().upsertRecent(
                RecentModelEntity(modelId = "llama-3", providerId = "local", displayName = "Local Llama", lastUsedMillis = 2L)
            )
            assertEquals(2, db.modelCatalogDao().observeRecents().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `T0_4 MIGRATION_12_13 preserves existing rows and upgrades PKs cleanly`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = ctx.getDatabasePath("test_mig_12_13_${UUID.randomUUID()}.db")
        dbFile.parentFile?.mkdirs()
        try {
            val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            rawDb.execSQL(
                """
                CREATE TABLE `file_cache` (
                    `path` TEXT NOT NULL,
                    `projectId` TEXT NOT NULL,
                    `content` TEXT NOT NULL,
                    `contentHash` TEXT NOT NULL,
                    `lineCount` INTEGER NOT NULL,
                    `structureSummary` TEXT NOT NULL,
                    `lastReadAt` INTEGER NOT NULL,
                    `lastModifiedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`path`)
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE `recent_models` (
                    `modelId` TEXT NOT NULL,
                    `providerId` TEXT NOT NULL,
                    `displayName` TEXT NOT NULL,
                    `lastUsedMillis` INTEGER NOT NULL,
                    PRIMARY KEY(`modelId`)
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                "INSERT INTO `file_cache` VALUES ('src/app.js','p1','console.log(1)','h1',1,'js',100,100)"
            )
            rawDb.execSQL(
                "INSERT INTO `recent_models` VALUES ('gemini-3.8-flash','gemini','Flash',500)"
            )
            rawDb.close()

            val helper = FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(ctx)
                    .name(dbFile.absolutePath)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(12) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                        override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    })
                    .build()
            )
            val writable = helper.writableDatabase
            AioDatabase.MIGRATION_12_13.migrate(writable)

            // Verify existing rows survived
            writable.query("SELECT projectId, path, content FROM file_cache").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("p1", c.getString(0))
                assertEquals("src/app.js", c.getString(1))
                assertEquals("console.log(1)", c.getString(2))
            }
            // Verify second project can now insert identical path without replacing p1
            writable.execSQL(
                "INSERT INTO `file_cache` VALUES ('src/app.js','p2','console.log(2)','h2',1,'js',200,200)"
            )
            writable.query("SELECT COUNT(*) FROM file_cache").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
            }
            writable.query("SELECT COUNT(*) FROM recent_models").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun `T0_5 strict JSON parsing refuses silent empty fallback and read path rejects mutating tools`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val container = AioContainer(ctx)
        val executor = AioToolExecutor(container)

        // Malformed JSON triggers parseError instead of {} coercion
        val malformed = AioToolRegistry.extractAllToolInvocations(
            markdown = """<tool_call name="write_file">{"path":"src/a.js", bad json</tool_call>"""
        )
        assertEquals(1, malformed.size)
        assertNotNull(malformed.first().parseError)

        val badRes = executor.executeWriteOrExternalTool(
            invocation = malformed.first(),
            projectId = "test_proj"
        )
        assertFalse(badRes.success)
        assertTrue(badRes.outputForModel.contains("TOOL_ARGS_ERROR"))

        // Inner "type":"shell" never hijacks read_file
        val spoofed = AioToolRegistry.extractAllToolInvocations(
            markdown = """<tool_call name="read_file">{"type":"shell","cmd":"rm -rf /","path":"src/index.html"}</tool_call>"""
        )
        assertEquals(1, spoofed.size)
        assertEquals("read_file", spoofed.first().toolName)
        assertEquals(ToolCategory.READ, spoofed.first().category)

        // executeReadTool strictly refuses mutating tool
        val boundaryDeny = executor.executeReadTool(
            invocation = AioToolInvocation(
                toolName = "write_file",
                category = ToolCategory.WRITE_OR_EXTERNAL,
                title = "Write",
                subtitle = "src/hack.js",
                rawJson = """{"path":"src/hack.js","content":"bad"}"""
            ),
            conversationId = "c_t05",
            projectId = "p_t05"
        )
        assertFalse(boundaryDeny.success)
        assertTrue(boundaryDeny.outputForModel.contains("BOUNDARY_ERROR"))
    }

    @Test
    fun `T0_6 local media proxy enforces RFC7233 ranges host check HTTP methods and durable refs`() {
        assertEquals(
            LocalMediaStreamingProxy.ByteRangeResult.Partial(500L, 999L),
            LocalMediaStreamingProxy.parseByteRangeHeader("bytes=-500", 1000L)
        )
        assertEquals(
            LocalMediaStreamingProxy.ByteRangeResult.Partial(0L, 999L),
            LocalMediaStreamingProxy.parseByteRangeHeader("bytes=-5000", 1000L)
        )
        assertEquals(
            LocalMediaStreamingProxy.ByteRangeResult.Unsatisfiable,
            LocalMediaStreamingProxy.parseByteRangeHeader("bytes=-0", 1000L)
        )
        assertEquals(
            LocalMediaStreamingProxy.ByteRangeResult.Unsatisfiable,
            LocalMediaStreamingProxy.parseByteRangeHeader("bytes=abc", 1000L)
        )
        assertEquals(
            LocalMediaStreamingProxy.ByteRangeResult.Unsatisfiable,
            LocalMediaStreamingProxy.parseByteRangeHeader("bytes=1500-2000", 1000L)
        )
        assertTrue(LocalMediaStreamingProxy.isAllowedLocalHost("127.0.0.1:4321", 4321))
        assertTrue(LocalMediaStreamingProxy.isAllowedLocalHost("localhost:4321", 4321))
        assertFalse(LocalMediaStreamingProxy.isAllowedLocalHost("evil.com:4321", 4321))
        assertFalse(LocalMediaStreamingProxy.isAllowedLocalHost("127.0.0.1:9999", 4321))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vault = WebSessionVault(
            ctx,
            cipher = object : VaultCipher {
                override fun encrypt(plaintext: String): String = "ks1:iv:$plaintext"
                override fun decrypt(encoded: String): String? = encoded.removePrefix("ks1:iv:")
            }
        )
        val diag = DiagnosticsLogger(ctx, BreadcrumbLog(ctx))
        val journalStore = RequestJournalStore(ctx)
        val webClient = WebSessionGeminiClient(OkHttpClient(), vault, diag, journalStore)
        val proxy = LocalMediaStreamingProxy(ctx, webClient, diag)
        try {
            val payloadBytes = "0123456789ABCDEF".toByteArray(Charsets.UTF_8)
            val b64 = android.util.Base64.encodeToString(payloadBytes, android.util.Base64.NO_WRAP)
            val item = GeminiMediaItem(
                id = "m_t06",
                kind = GeminiMediaKind.AUDIO,
                url = "data:audio/wav;base64,$b64",
                mimeType = "audio/wav"
            )
            val url = proxy.registerPlayableUrl("acct_A", item)
            val port = url.substringAfter("127.0.0.1:").substringBefore('/').toInt()
            val path = "/" + url.substringAfter(":$port/")

            // GET with suffix Range: bytes=-4 -> 206 Partial Content "CDEF"
            Socket("127.0.0.1", port).use { s ->
                s.getOutputStream().write(
                    "GET $path HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nRange: bytes=-4\r\n\r\n".toByteArray()
                )
                s.getOutputStream().flush()
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val statusLine = reader.readLine()
                assertTrue("Expected 206, got $statusLine", statusLine.contains("206"))
                val headers = mutableListOf<String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    headers += line
                }
                assertTrue(headers.any { it.contains("Content-Range: bytes 12-15/16", ignoreCase = true) })
                assertEquals("CDEF", reader.readLine())
            }

            // Host spoofing -> 403 Forbidden
            Socket("127.0.0.1", port).use { s ->
                s.getOutputStream().write(
                    "GET $path HTTP/1.1\r\nHost: evil.example.com\r\n\r\n".toByteArray()
                )
                s.getOutputStream().flush()
                val statusLine = BufferedReader(InputStreamReader(s.getInputStream())).readLine()
                assertTrue("Expected 403, got $statusLine", statusLine.contains("403"))
            }

            // Durable aio-media-ref://<account>/<mediaId> resolves cleanly after restart
            val durableRef = proxy.buildDurableRef("acct_A", "m_t06")
            proxy.shutdown()
            val proxy2 = LocalMediaStreamingProxy(ctx, webClient, diag)
            try {
                val rebound = proxy2.registerPlayableUrl(
                    "acct_A",
                    GeminiMediaItem(id = "m_t06", kind = GeminiMediaKind.AUDIO, url = durableRef)
                )
                assertTrue(rebound.startsWith("http://127.0.0.1:"))
            } finally {
                proxy2.shutdown()
            }
        } finally {
            proxy.shutdown()
        }
    }
}
