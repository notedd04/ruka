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
        assertTrue(manifest.contains("ComputeBridge=NOT_CONFIGURED"))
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
        assertEquals(Color(0xFF05070D), scheme.background)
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
}
