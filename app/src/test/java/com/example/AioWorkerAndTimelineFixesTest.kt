package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import com.example.engine.AiWorkerCoordinator
import com.example.engine.AiWorkerJournalSnapshot
import com.example.engine.AiWorkerProcessService
import com.example.engine.AiWorkerTaskStatus
import com.example.engine.AiWorkerTurnRequest
import com.example.engine.AtomicDiskWriter
import com.example.engine.TurnActivityVerb
import com.example.engine.TurnSegment
import com.example.engine.TurnTimelineBuilder
import com.example.engine.TurnTimelineCodec
import com.example.core.stability.BreadcrumbLog
import com.example.gemini.android.DiagnosticsLogger
import com.example.gemini.android.LocalMediaStreamingProxy
import com.example.gemini.android.RequestJournalStore
import com.example.gemini.android.VaultCipher
import com.example.gemini.android.WebSessionGeminiClient
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioWorkerAndTimelineFixesTest {

    private fun createTestProxy(context: Context): LocalMediaStreamingProxy {
        val cipher = object : VaultCipher {
            override fun encrypt(plaintext: String): String = plaintext
            override fun decrypt(encoded: String): String = encoded
        }
        val vault = WebSessionVault(context, cipher)
        val diagnostics = DiagnosticsLogger(context, BreadcrumbLog(context))
        val journal = RequestJournalStore(context)
        val webClient = WebSessionGeminiClient(OkHttpClient(), vault, diagnostics, journal)
        return LocalMediaStreamingProxy(context, webClient, diagnostics)
    }

    @Test
    fun timelineBuilderExtractsMultipleChronologicalThinkingStepsAndOmitsTrailingProseOnDemand() {
        val builder = TurnTimelineBuilder()
        builder.recordThinking(
            """
            **Inspecting audio proxy**
            Checking range requests and disk cache reuse.
            **Fixing buffer handoff**
            Pre-caching audio into local file descriptor.
            """.trimIndent()
        )
        val duringThinking = builder.snapshot()
        assertEquals(1, duringThinking.size)
        val act = duringThinking.first() as TurnSegment.Activity
        assertTrue(act.isActive)
        assertEquals("Fixing buffer handoff", act.label)
        assertEquals(2, act.steps.size)
        assertEquals("done", act.steps[0].status)
        assertEquals("active", act.steps[1].status)

        builder.updateStreamingProse("The audio player now buffers cleanly before playback.")
        val withProse = builder.snapshot()
        assertEquals(2, withProse.size)
        val sealedAct = withProse[0] as TurnSegment.Activity
        assertFalse(sealedAct.isActive)
        assertTrue(sealedAct.steps.all { it.status == "done" })
        assertTrue(sealedAct.label == TurnActivityVerb.CHECKING.past || sealedAct.label.startsWith("Thought"))

        // Streaming codec optimization omits trailing prose from segmentsJson while preserving activity
        val streamingEncoded = TurnTimelineCodec.encodeTraceMarker(withProse, omitTrailingProse = true)
        val decodedStreaming = TurnTimelineCodec.extractFromTrace(streamingEncoded)
        assertEquals(1, decodedStreaming.size)
        assertTrue(decodedStreaming.first() is TurnSegment.Activity)
        assertEquals(TurnActivityVerb.CHECKING, (decodedStreaming.first() as TurnSegment.Activity).verb)

        // Final saved codec preserves both segments
        val finalEncoded = TurnTimelineCodec.encodeTraceMarker(withProse, omitTrailingProse = false)
        val decodedFinal = TurnTimelineCodec.extractFromTrace(finalEncoded)
        assertEquals(2, decodedFinal.size)
        assertTrue(decodedFinal.last() is TurnSegment.Prose)
    }

    @Test
    fun workerCoordinatorDetectsStaleHeartbeatAndListsPendingRequests() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coordinator = AiWorkerCoordinator(context)
        coordinator.clearActiveTask()

        val now = System.currentTimeMillis()
        val liveSnap = AiWorkerJournalSnapshot(
            taskId = "task_live",
            conversationId = "conv_1",
            projectId = "",
            promptSummary = "Generate track",
            modelId = "gemini-4-hydrogen",
            status = AiWorkerTaskStatus.STREAMING,
            updatedAtMillis = now - 4_000L
        )
        assertFalse(coordinator.isHeartbeatStale(liveSnap, nowMillis = now))

        val staleSnap = liveSnap.copy(updatedAtMillis = now - 45_000L)
        assertTrue(coordinator.isHeartbeatStale(staleSnap, nowMillis = now))

        val completedOld = staleSnap.copy(status = AiWorkerTaskStatus.COMPLETED)
        assertFalse(coordinator.isHeartbeatStale(completedOld, nowMillis = now))

        AiWorkerProcessService.writeJournalDisk(context, liveSnap, syncToDisk = false)
        val recovered = coordinator.findRecoverableTurn("conv_1")
        assertNotNull(recovered)
        assertEquals("task_live", recovered?.taskId)

        val model = CatalogModel(
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4",
            description = "Test",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = emptySet()
        )
        val req = AiWorkerTurnRequest(
            taskId = "task_req_recover_1",
            conversationId = "conv_1",
            projectId = "",
            workspaceId = "ws_default",
            userTextSummary = "Resume turn",
            model = model
        )
        AiWorkerTurnRequest.writeDisk(context, req)
        try {
            val listed = AiWorkerTurnRequest.listDisk(context)
            assertTrue(listed.any { it.taskId == "task_req_recover_1" })
        } finally {
            AiWorkerTurnRequest.deleteDisk(context, "task_req_recover_1")
            coordinator.clearActiveTask()
        }
    }

    @Test
    fun atomicDiskWriterWritesCleanlyWithSyncToDiskFalse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = File(context.cacheDir, "atomic_nosync_test.json")
        target.delete()
        AtomicDiskWriter.writeTextAtomically(target, "{\"ok\":true}", syncToDisk = false)
        assertTrue(target.exists())
        assertEquals("{\"ok\":true}", target.readText())
        target.delete()
    }

    @Test
    fun localMediaStreamingProxy_recoversWorkerRegisteredStreamTokenAcrossInstancesAndSniffsMime() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val wavHeader = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            36, 0, 0, 0,
            'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(),
            'f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte(),
            16, 0, 0, 0, 1, 0, 1, 0, 68, -84, 0, 0, -120, 88, 1, 0, 2, 0, 16, 0,
            'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte(),
            8, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8
        )
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: ${wavHeader.size}\r\nConnection: close\r\n\r\n"
                        out.write(hdr.toByteArray())
                        out.write(wavHeader)
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val uiProxy = createTestProxy(context)
        val workerProxy = createTestProxy(context)
        try {
            // Simulate worker registering a media item into aio_media_refs.json AFTER uiProxy already started
            val workerItem = GeminiMediaItem(
                id = "cross_wav_1",
                kind = GeminiMediaKind.MUSIC,
                url = "http://127.0.0.1:${server.localPort}/track.wav",
                title = "Cross Process Track"
            )
            val workerStreamUrl = workerProxy.registerPlayableUrl("acc_cross", workerItem)
            assertTrue(workerStreamUrl.contains("/stream/"))

            // UI proxy has never seen workerStreamUrl in memory; it must reload aio_media_refs.json and resolve it
            val uiReboundUrl = uiProxy.resolvePlayableUrlFromMarkdown(workerStreamUrl, "acc_cross")
            assertTrue(uiReboundUrl.startsWith("http://127.0.0.1:"))

            val cachedRes = uiProxy.ensureMediaCached(
                accountId = "acc_cross",
                item = GeminiMediaItem(id = "cross_wav_1", kind = GeminiMediaKind.MUSIC, url = workerStreamUrl)
            )
            assertTrue("Expected cached file from cross-process token, got ${cachedRes.exceptionOrNull()}", cachedRes.isSuccess)
            val cachedFile = cachedRes.getOrThrow()
            assertEquals(wavHeader.size.toLong(), cachedFile.length())

            // Verify UI proxy serves sniffed audio/wav Content-Type and 206 byte ranges
            val req = okhttp3.Request.Builder().url(uiReboundUrl).addHeader("Range", "bytes=0-11").build()
            OkHttpClient().newCall(req).execute().use { resp ->
                assertEquals(206, resp.code)
                assertEquals("audio/wav", resp.header("Content-Type"))
                assertEquals(12, resp.body?.bytes()?.size)
            }
        } finally {
            uiProxy.shutdown()
            workerProxy.shutdown()
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }

    @Test
    fun localMediaStreamingProxy_rejectsHtmlAndRecoversOnForceRefresh() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pngBytes = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13))
        }.toByteArray()
        val hits = AtomicInteger(0)
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    sock.use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        val count = hits.incrementAndGet()
                        if (count <= 2) {
                            val html = "<!doctype html><html><body>Sign in</body></html>".toByteArray()
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray())
                            out.write(html)
                        } else {
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: ${pngBytes.size}\r\nConnection: close\r\n\r\n"
                            out.write(hdr.toByteArray())
                            out.write(pngBytes)
                        }
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val proxy = createTestProxy(context)
        try {
            val item = GeminiMediaItem(
                id = "html_retry_1",
                kind = GeminiMediaKind.IMAGE,
                url = "http://127.0.0.1:${server.localPort}/img.png"
            )
            val firstAttempt = proxy.ensureMediaCached("acc_html", item)
            assertTrue("HTML payload must be rejected", firstAttempt.isFailure)

            val retryAttempt = proxy.ensureMediaCached("acc_html", item, forceRefresh = true)
            assertTrue("Expected recovery on forceRefresh, got ${retryAttempt.exceptionOrNull()}", retryAttempt.isSuccess)
            assertEquals(pngBytes.size.toLong(), retryAttempt.getOrThrow().length())
        } finally {
            proxy.shutdown()
            runCatching { server.close() }
            serverThread.interrupt()
        }
    }
}
