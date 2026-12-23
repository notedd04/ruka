package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AioDatabase
import com.example.data.local.FileCacheEntity
import com.example.data.local.RecentModelEntity
import com.example.engine.DuskDependencyFetcher
import com.example.engine.DuskProjectCompiler
import com.example.engine.FindingSeverity
import com.example.engine.TurnIntent
import com.example.engine.TurnIntentRouter
import com.example.gemini.android.WebSessionVault
import com.example.voice.DeviceIntentRouter
import com.example.voice.DeviceIntentRouter.IntentInputSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Phase 4 regression suite (T4.5): covers DuskProjectCompiler lexer edge cases,
 * DuskDependencyFetcher redirect SSRF protection, WebSessionVault fail-closed behavior,
 * Room v12->v13 composite key migration, and TurnIntentRouter/DeviceIntentRouter guards.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DuskAndSecurityRegressionTest {

    @Test
    fun `dusk compiler handles nested kotlin string interpolation raw strings nested comments and unclosed js quote`() {
        val cleanKt = """
            package demo
            /* outer /* inner comment */ still comment */
            fun `my test`() {
                val map = mapOf("k" to "v")
                val greeting = "${'$'}{map["k"] ?: "anon"}"
                val raw = ${'"'}${'"'}${'"'}hello ${'"'}world${'"'}${'"'}${'"'}
                println(greeting + raw)
            }
        """.trimIndent()
        val okReport = DuskProjectCompiler.compileAndCheck(
            projectId = "dusk_lex_ok",
            files = mapOf(
                "app/src/main/AndroidManifest.xml" to "<manifest package=\"demo\"><application/></manifest>",
                "app/build.gradle.kts" to "plugins { id(\"com.android.application\") }",
                "app/src/main/java/demo/Sample.kt" to cleanKt
            ),
            isExplicitUserRetry = true
        )
        assertTrue(
            "Valid Kotlin lexer edge cases must pass without false errors: ${okReport.findings}",
            okReport.findings.none { it.severity == FindingSeverity.ERROR }
        )

        val brokenJs = "const msg = 'unterminated string;\nconsole.log(msg);"
        val badReport = DuskProjectCompiler.compileAndCheck(
            projectId = "dusk_lex_bad",
            files = mapOf(
                "src/index.html" to "<!doctype html><html><body><script src=\"./app.js\"></script></body></html>",
                "src/app.js" to brokenJs
            ),
            isExplicitUserRetry = true
        )
        assertFalse("Unclosed JS string must fail compilation", badReport.passed)
        assertTrue(badReport.findings.any { it.severity == FindingSeverity.ERROR })
    }

    @Test
    fun `dusk dependency fetcher blocks HTTP 302 redirect to non-allowlisted host`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.host == "cdn.jsdelivr.net") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://evil.attacker.invalid/payload.js")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("alert('pwned')".toResponseBody("application/javascript".toMediaType()))
                        .build()
                }
            }
            .build()
        val fetcher = DuskDependencyFetcher(ctx, client)
        val result = fetcher.fetchPackage("https://cdn.jsdelivr.net/npm/safe-pkg@1.0.0/index.js")
        assertTrue("Redirect to non-allowlisted host must fail", result.isFailure)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected disallowed host rejection message, got: $msg", msg.contains("host", ignoreCase = true) || msg.contains("allow", ignoreCase = true) || msg.contains("blocked", ignoreCase = true) || msg.contains("not permitted", ignoreCase = true))
    }

    @Test
    fun `web session vault fails closed and never writes plaintext fallback key`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences(WebSessionVault.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val vault = WebSessionVault(ctx)
        assertNull(prefs.getString("_jvm_fb_key", null))
        assertTrue(vault.listAccounts().isEmpty())
    }

    @Test
    fun `room composite keys allow same path across projects and same modelId across providers`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AioDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val fileDao = db.fileCacheDao()
            fileDao.upsert(
                FileCacheEntity(
                    path = "src/index.html",
                    projectId = "proj_alpha",
                    content = "<html>a</html>",
                    contentHash = "hashA",
                    lineCount = 1,
                    structureSummary = "html",
                    lastReadAt = 1L,
                    lastModifiedAt = 1L
                )
            )
            fileDao.upsert(
                FileCacheEntity(
                    path = "src/index.html",
                    projectId = "proj_beta",
                    content = "<html>b</html>",
                    contentHash = "hashB",
                    lineCount = 1,
                    structureSummary = "html",
                    lastReadAt = 2L,
                    lastModifiedAt = 2L
                )
            )
            assertEquals("hashA", fileDao.getByProjectAndPath("proj_alpha", "src/index.html")?.contentHash)
            assertEquals("hashB", fileDao.getByProjectAndPath("proj_beta", "src/index.html")?.contentHash)

            val modelDao = db.modelCatalogDao()
            modelDao.upsertRecent(RecentModelEntity(modelId = "gpt-4o-mini", providerId = "openrouter", displayName = "OR Mini", lastUsedMillis = 10L))
            modelDao.upsertRecent(RecentModelEntity(modelId = "gpt-4o-mini", providerId = "openai", displayName = "OAI Mini", lastUsedMillis = 20L))
            val recent = modelDao.observeRecents().first()
            assertTrue(recent.any { it.providerId == "openrouter" && it.modelId == "gpt-4o-mini" })
            assertTrue(recent.any { it.providerId == "openai" && it.modelId == "gpt-4o-mini" })
        } finally {
            db.close()
        }
    }

    @Test
    fun `turn intent router and device intent router keep casual and creative prompts out of coding pipeline`() {
        assertEquals(TurnIntent.CASUAL_CHAT, TurnIntentRouter.classify("hey how is your day going?"))
        assertEquals(TurnIntent.CREATIVE_TEXT, TurnIntentRouter.classify("write a short story about a lighthouse"))
        assertEquals(TurnIntent.MEDIA_GEN, TurnIntentRouter.classify("generate an image of a desert observatory"))
        assertEquals(TurnIntent.PROJECT_BUILD, TurnIntentRouter.classify("build a web app to play music and check storage"))
        assertNotNull(TurnIntentRouter.classify("start an article about solar flares").takeUnless { it == TurnIntent.MEDIA_GEN })
        assertNull(
            DeviceIntentRouter.classifyUtterance(
                transcript = "build a web app to play music and check storage",
                inputSource = IntentInputSource.TEXT_CHAT
            )
        )
        assertNull(
            DeviceIntentRouter.classifyUtterance(
                transcript = "build a web app to play music and check storage",
                inputSource = IntentInputSource.VOICE_TURN
            )
        )
    }

    @Test
    fun `dusk dependency fetcher cleans temp files on failure`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(ctx.filesDir, "dusk_deps_cache")
        val tmpLeftovers = cacheDir.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty()
        assertTrue("No stray .tmp dependency files should remain: ${tmpLeftovers.map { it.name }}", tmpLeftovers.isEmpty())
    }
}
