package com.example.ai

import com.example.data.local.ProjectStorageBackend
import com.example.data.local.AppPreferences
import com.example.engine.AioApkBuilderAndSigner
import com.example.engine.VerifiedApkArtifact
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

class PublishabilityReadinessTest {

    @Test
    fun thinkingLevelGuardsPreventHttp400Combinations() {
        assertEquals("LOW", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-4-hydrogen"))
        assertEquals("LOW", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-4-hydrogen", overrideLevel = "MINIMAL"))
        assertEquals("LOW", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-4-hydrogen", forceDisableReasoning = true))
        assertEquals("HIGH", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-4-hydrogen", useHighThinking = true))

        assertEquals("LOW", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-3.8-flash", overrideLevel = "MINIMAL"))
        assertEquals("LOW", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-3.8-flash", forceDisableReasoning = true))

        assertEquals("MINIMAL", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-3.5-flash-lite"))
        assertEquals("HIGH", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-3.5-flash-lite", overrideLevel = "HIGH"))

        assertEquals("MEDIUM", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-nano-banana-2.1"))
        assertEquals("MEDIUM", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-nano-banana-2.1", overrideLevel = "LOW"))
        assertEquals("MINIMAL", GeminiFirebaseAdapter.resolveThinkingLevelForModel("gemini-nano-banana-2.1", overrideLevel = "MINIMAL"))
    }

    @Test
    fun transientFailoverClassifiesCorrectly() {
        assertTrue(GeminiFirebaseAdapter.isTransientFirebaseFailure(IOException("Connection reset")))
        assertTrue(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED")))
        assertTrue(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 503 Service unavailable due to high demand")))
        assertTrue(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 504 deadline exceeded")))

        assertFalse(GeminiFirebaseAdapter.isTransientFirebaseFailure(CancellationException("User cancelled")))
        assertFalse(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 400 Invalid thinking level")))
        assertFalse(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 401 Unauthorized")))
        assertFalse(GeminiFirebaseAdapter.isTransientFirebaseFailure(RuntimeException("HTTP 403 Firebase App Check attestation rejected")))
    }

    @Test
    fun defaultPreferencesAreBetaTesterFriendly() {
        val prefs = AppPreferences()
        assertFalse(prefs.systemOverlayEnabled)
        assertEquals(ProjectStorageBackend.DUSK_LOCAL, prefs.defaultStorageBackend)
        assertEquals(ProjectStorageBackend.DUSK_LOCAL, ProjectStorageBackend.fromId(null))
        assertEquals("Local Workspace", ProjectStorageBackend.DUSK_LOCAL.label)
    }

    @Test
    fun apkExportHelpersProduceCleanPlaySafeOutput() {
        assertEquals("neon_runner.apk", AioApkBuilderAndSigner.suggestedExportFileName("Neon Runner!"))
        assertEquals("aio_app.apk", AioApkBuilderAndSigner.suggestedExportFileName("   "))

        val perms = AioApkBuilderAndSigner.detectRequiredPermissions("aio.audio(); aio.camera(); READ_EXTERNAL_STORAGE")
        assertFalse(perms.any { it.contains("READ_MEDIA_") || it.contains("EXTERNAL_STORAGE") || it.contains("REQUEST_INSTALL_PACKAGES") })
        assertTrue(perms.contains("android.permission.CAMERA"))

        val summary = AioApkBuilderAndSigner.buildExportSummary(
            VerifiedApkArtifact(
                apkFile = File("/tmp/demo.apk"),
                packageName = "com.aistudio.aioapp.demo123456",
                appLabel = "Demo App",
                sizeBytes = 65_536L,
                sha256CertFingerprint = "AA:BB:CC:DD",
                signatureVerified = true,
                verificationNote = "OK"
            )
        )
        assertTrue(summary.contains("Verified (v1 + v2)"))
        assertTrue(summary.contains("com.aistudio.aioapp.demo123456"))
        assertTrue(summary.contains("64 KB"))
    }
}
