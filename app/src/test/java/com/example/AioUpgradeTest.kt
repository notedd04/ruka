package com.example

import androidx.compose.ui.graphics.Color
import com.example.engine.AioToolRegistry
import com.example.engine.RemoteComputeManager
import com.example.engine.ToolCategory
import com.example.engine.ToolEnvironmentCapabilities
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.WallpaperThemeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioUpgradeTest {

    @Test
    fun `tool registry distinguishes read auto-run tools from confirmation-gated external actions`() {
        assertTrue(AioToolRegistry.isReadTool("web_search"))
        assertTrue(AioToolRegistry.isReadTool("drive_list"))
        assertTrue(AioToolRegistry.isReadTool("calendar_list"))
        assertTrue(AioToolRegistry.isReadTool("gmail_list"))
        assertTrue(AioToolRegistry.isReadTool("codespaces_list"))
        assertTrue(AioToolRegistry.isReadTool("device_diagnostics"))

        assertFalse(AioToolRegistry.isReadTool("drive_backup"))
        assertFalse(AioToolRegistry.isReadTool("calendar_create"))
        assertFalse(AioToolRegistry.isReadTool("gmail_send"))
        assertFalse(AioToolRegistry.isReadTool("codespace_action"))
        assertFalse(AioToolRegistry.isReadTool("bridge_run"))
        assertFalse(AioToolRegistry.isReadTool("set_alarm"))
    }

    @Test
    fun `tool registry extracts mixed read and write tools and strips only read fences`() {
        val reply = """
            Let me check your Drive first and prepare the email.
            ```aio-action
            {"type":"drive_list","query":"roadmap"}
            ```
            ```aio-action
            {"type":"gmail_draft","to":"team@example.com","subject":"Update","body":"Ready"}
            ```
        """.trimIndent()

        val extracted = AioToolRegistry.extractAllToolInvocations(reply)
        assertEquals(2, extracted.size)
        assertEquals(ToolCategory.READ, extracted[0].category)
        assertEquals("drive_list", extracted[0].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, extracted[1].category)
        assertEquals("gmail_draft", extracted[1].toolName)

        val stripped = AioToolRegistry.stripReadToolFences(reply)
        assertFalse(stripped.contains("drive_list"))
        assertTrue(stripped.contains("gmail_draft"))
    }

    @Test
    fun `tool manifest reflects live network, workspace, and compute capabilities`() {
        val manifest = AioToolRegistry.buildUnifiedToolManifest(
            ToolEnvironmentCapabilities(
                isOnline = true,
                isGoogleSignedIn = true,
                hasWorkspaceConsent = true,
                hasCodespaces = true,
                hasRemoteBridge = false
            )
        )
        assertTrue(manifest.contains("Network=ONLINE"))
        assertTrue(manifest.contains("GoogleAccount=SIGNED_IN"))
        assertTrue(manifest.contains("Drive/Calendar/Gmail=AUTHORIZED"))
        assertTrue(manifest.contains("GitHubCodespaces=CONNECTED"))
        assertTrue(manifest.contains("DaemonBridge=NOT_CONFIGURED"))
    }

    @Test
    fun `remote compute URL normalization and codespaces response parsing work cleanly`() {
        assertEquals("", RemoteComputeManager.normalizeHttpUrl("   "))
        assertEquals("https://colab-runner.ngrok.io", RemoteComputeManager.normalizeHttpUrl("colab-runner.ngrok.io"))
        assertEquals("http://localhost:8787", RemoteComputeManager.normalizeHttpUrl("  http://localhost:8787  "))

        val json = """
            {
              "codespaces": [
                {
                  "name": "aio-ml-box-123",
                  "display_name": "AIO ML Box",
                  "state": "Available",
                  "web_url": "https://aio-ml-box-123.github.dev",
                  "repository": { "full_name": "user/aio-lab" },
                  "git_status": { "ref": "main" },
                  "machine": { "display_name": "8-core · 32GB RAM" }
                }
              ]
            }
        """.trimIndent()

        val parsed = RemoteComputeManager.parseCodespacesResponse(json)
        assertEquals(1, parsed.size)
        assertEquals("aio-ml-box-123", parsed[0].name)
        assertEquals("AIO ML Box", parsed[0].displayName)
        assertEquals("Available", parsed[0].state)
        assertEquals("user/aio-lab", parsed[0].repository)
        assertEquals("main", parsed[0].branch)
        assertEquals("8-core · 32GB RAM", parsed[0].machineName)
    }

    @Test
    fun `avatar adaptive obsidian dark theme keeps obsidian backdrop and WCAG contrast`() {
        val (scheme, _) = WallpaperThemeExtractor.resolveAvatarObsidianTheme(
            isDark = true,
            fallbackProfile = ThemeProfile.COBALT_OBSIDIAN,
            avatarPrimaryArgb = 0xFF38BDF8L,
            avatarSecondaryArgb = 0xFFA855F7L
        )
        assertEquals(com.example.ui.theme.SlateDarkCanvas, scheme.background)
        assertTrue(WallpaperThemeExtractor.wcagContrastRatio(scheme.onPrimary, scheme.primary) >= 4.5f)
        assertTrue(WallpaperThemeExtractor.wcagContrastRatio(scheme.onBackground, scheme.background) >= 7.0f)
    }

    @Test
    fun `launch sign-in prompt defaults to unseen and app check omits bogus static debug token`() {
        val defaults = com.example.data.local.AppPreferences()
        assertFalse(defaults.hasSeenSignInPrompt)

        val context = org.robolectric.RuntimeEnvironment.getApplication()
        com.example.core.security.configureAppCheck(context, null)
        val app = com.google.firebase.FirebaseApp.getApps(context).firstOrNull()
        if (app != null) {
            val prefs = context.getSharedPreferences(
                "com.google.firebase.appcheck.debug.store.${app.persistenceKey}",
                android.content.Context.MODE_PRIVATE
            )
            val savedSecret = prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null)
            assertFalse(savedSecret == "aio-debug-appcheck-token-2026")
        }
    }

    @Test
    fun `ensureCodespace auto-wakes stopped codespace and auto-creates when none exists`() {
        kotlinx.coroutines.runBlocking {
            val context = org.robolectric.RuntimeEnvironment.getApplication()
            val vault = com.example.core.security.EncryptedKeyVault(context)
            vault.saveCustomKey(RemoteComputeManager.GITHUB_PAT_ALIAS, "ghp_test_token_123456")

            var mode = "empty"
            var wakeCalled = false
            var createCalled = false
            val fakeClient = okhttp3.OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    val method = req.method
                    fun jsonResp(code: Int, body: String) = okhttp3.Response.Builder()
                        .request(req)
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(code)
                        .message("OK")
                        .body(
                            with(okhttp3.ResponseBody.Companion) {
                                with(okhttp3.MediaType.Companion) {
                                    body.toResponseBody("application/json".toMediaType())
                                }
                            }
                        )
                        .build()

                    when {
                        url == "https://api.github.com/user" ->
                            jsonResp(200, """{"login":"octo"}""")
                        url.startsWith("https://api.github.com/user/repos") ->
                            jsonResp(200, """[{"full_name":"octo/aio-workspace","private":true,"default_branch":"main","updated_at":"2026-12-12T10:00:00Z"}]""")
                        url == "https://api.github.com/user/codespaces" -> {
                            if (mode == "empty") {
                                jsonResp(200, """{"codespaces":[]}""")
                            } else {
                                jsonResp(
                                    200,
                                    """{"codespaces":[{"name":"aio-box-stopped","display_name":"AIO Box","state":"Shutdown","repository":{"full_name":"octo/aio-workspace"},"git_status":{"ref":"main"},"machine":{"display_name":"4-core · 16GB RAM"}}]}"""
                                )
                            }
                        }
                        url == "https://api.github.com/repos/octo/aio-workspace" ->
                            jsonResp(200, """{"default_branch":"main"}""")
                        url.startsWith("https://api.github.com/repos/octo/aio-workspace/codespaces/machines") ->
                            jsonResp(200, """{"machines":[{"name":"standardLinux32gb","display_name":"4 cores, 16 GB RAM","cpus":4,"memory_in_bytes":17179869184,"storage_in_bytes":34359738368}]}""")
                        url == "https://api.github.com/repos/octo/aio-workspace/codespaces" && method == "POST" -> {
                            createCalled = true
                            jsonResp(
                                201,
                                """{"name":"aio-new-cs-1","display_name":"New AIO CS","state":"Available","web_url":"https://aio-new-cs-1.github.dev","repository":{"full_name":"octo/aio-workspace"},"git_status":{"ref":"main"},"machine":{"display_name":"4 cores, 16 GB RAM"}}"""
                            )
                        }
                        url == "https://api.github.com/user/codespaces/aio-box-stopped/start" && method == "POST" -> {
                            wakeCalled = true
                            jsonResp(200, """{"name":"aio-box-stopped","state":"Available"}""")
                        }
                        url == "https://api.github.com/user/codespaces/aio-box-stopped" ->
                            jsonResp(
                                200,
                                """{"name":"aio-box-stopped","display_name":"AIO Box","state":"${if (wakeCalled) "Available" else "Shutdown"}","repository":{"full_name":"octo/aio-workspace"},"git_status":{"ref":"main"},"machine":{"display_name":"4-core · 16GB RAM"}}"""
                            )
                        url.endsWith("/health") ->
                            jsonResp(200, """{"status":"ok"}""")
                        else -> jsonResp(404, """{"message":"Unhandled $method $url"}""")
                    }
                }
                .build()

            val manager = RemoteComputeManager(vault, fakeClient) { "ghp_test_token_123456" }

            // Case 1: No codespace exists -> auto-creates & starts one without explicit command
            val createdOutcome = manager.ensureCodespace(waitMs = 0L).getOrThrow()
            assertTrue(createCalled)
            assertEquals("created_and_started", createdOutcome.actionTaken)
            assertEquals("aio-new-cs-1", createdOutcome.codespace.name)
            assertTrue(createdOutcome.daemonReachable)

            // Case 2: Stopped codespace exists -> wakes it automatically
            mode = "stopped"
            val wokeOutcome = manager.ensureCodespace(waitMs = 0L).getOrThrow()
            assertTrue(wakeCalled)
            assertEquals("woke_existing", wokeOutcome.actionTaken)
            assertEquals("Available", wokeOutcome.codespace.state)
        }
    }
}
