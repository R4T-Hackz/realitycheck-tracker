package com.tracker.realitycheck

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tracker.realitycheck.data.StorageCompressor
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.GeminiReportAnalyzer
import com.tracker.realitycheck.report.ReportGenerator
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory

class StorageCompressorAndGeminiTest {

    private fun buildSampleReport(): ActivityReport {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(id = 3L, startedAtMs = baseTs, targetDurationMs = 86_400_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 3L,
                timestampMs = baseTs,
                intervalMs = 600_000L,
                mergedCount = 120,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                category = ActivityCategory.VIDEO_ENTERTAINMENT,
                isScreenOn = true,
                windowTitle = "Short clips feed",
                contextSnippet = "trending shorts entertainment"
            )
        )
        val estimate = UserEstimate(
            sessionId = 3L,
            categoryMinutes = mapOf(ActivityCategory.VIDEO_ENTERTAINMENT to 2)
        )
        return ReportGenerator.generate(session, entries, estimate, nowMs = baseTs + 600_000L)
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("US-ASCII")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString("US-ASCII")
    }

    private fun startMockHttpServer(status: Int, body: String, delayMs: Long = 0L): Pair<ServerSocket, String> {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val worker = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                try {
                    socket.soTimeout = 2000
                    val input = BufferedInputStream(socket.getInputStream())
                    var contentLength = 0
                    while (true) {
                        val line = readAsciiLine(input) ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    var remaining = contentLength
                    val discard = ByteArray(1024)
                    while (remaining > 0) {
                        val n = input.read(discard, 0, minOf(remaining, discard.size))
                        if (n <= 0) break
                        remaining -= n
                    }
                    if (delayMs > 0L) Thread.sleep(delayMs)
                    val bodyBytes = body.toByteArray(Charsets.UTF_8)
                    val header = "HTTP/1.1 $status OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${bodyBytes.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    val out = socket.getOutputStream()
                    out.write(header.toByteArray(Charsets.US_ASCII))
                    out.write(bodyBytes)
                    out.flush()
                } catch (_: Throwable) {
                } finally {
                    runCatching { socket.close() }
                }
            }
        }
        worker.isDaemon = true
        worker.start()
        return server to "http://127.0.0.1:${server.localPort}"
    }

    @Test
    fun gzipString_compressesAndRoundTrips() {
        val original = ("Activity log line with repeated keywords kotlin compose android tracker.\n").repeat(50)
        val compressed = StorageCompressor.gzipString(original)
        val restored = StorageCompressor.gunzipToString(compressed)

        assertEquals(original, restored)
        assertTrue(compressed.size < original.toByteArray(Charsets.UTF_8).size / 5)
    }

    @Test
    fun createCompressedArchive_writesValidZip() {
        val tempDir = createTempDirectory("rc_zip_test").toFile()
        try {
            val destZip = File(tempDir, "out.zip")
            val size = StorageCompressor.createCompressedArchive(
                destZip = destZip,
                textEntries = mapOf(
                    "report.md" to "# Hello",
                    "activity_logs.jsonl" to "{\"pkg\":\"com.termux\"}"
                )
            )
            assertTrue(size > 0L)
            ZipFile(destZip).use { zip ->
                val names = zip.entries().toList().map { it.name }.toSet()
                assertTrue("report.md" in names)
                assertTrue("activity_logs.jsonl" in names)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun geminiAnalyzer_missingOrEmptyApiKeyReturnsCleanError() {
        val report = buildSampleReport()
        val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, apiKey = "   ", model = "gemini-2.5-flash")
        assertNull(res.reportText)
        assertEquals("No Gemini API key configured.", res.errorMessage)
    }

    @Test
    fun geminiAnalyzer_handlesInvalidKey401And403And400() {
        val report = buildSampleReport()
        val (server403, url403) = startMockHttpServer(
            403,
            """{"error":{"code":403,"message":"API key not valid. Please pass a valid API key."}}"""
        )
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "bad-key", "gemini-2.5-flash", url403)
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("Invalid or unauthorized Gemini API key") == true)
        } finally {
            server403.close()
        }

        val (server400, url400) = startMockHttpServer(
            400,
            """{"error":{"code":400,"message":"API key expired"}}"""
        )
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "expired-key", "gemini-2.5-flash", url400)
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("Invalid Gemini API key") == true)
        } finally {
            server400.close()
        }
    }

    @Test
    fun geminiAnalyzer_handlesHttp429RateLimit() {
        val report = buildSampleReport()
        val (server, url) = startMockHttpServer(429, """{"error":{"code":429,"message":"Quota exceeded"}}""")
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "key", "gemini-2.5-flash", url)
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("429") == true)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("local logs are saved") == true)
        } finally {
            server.close()
        }
    }

    @Test
    fun geminiAnalyzer_handlesSlowTimeoutAndConnectionFailure() {
        val report = buildSampleReport()
        val shortClient = OkHttpClient.Builder()
            .connectTimeout(1, TimeUnit.SECONDS)
            .readTimeout(200, TimeUnit.MILLISECONDS)
            .build()

        val (slowServer, slowUrl) = startMockHttpServer(200, "{}", delayMs = 800L)
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(
                report = report,
                apiKey = "key",
                model = "gemini-2.5-flash",
                baseUrl = slowUrl,
                httpClient = shortClient
            )
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("timed out") == true)
        } finally {
            slowServer.close()
        }

        val tempServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val closedPort = tempServer.localPort
        tempServer.close()
        val connRes = GeminiReportAnalyzer.analyzeSessionWithGemini(
            report = report,
            apiKey = "key",
            model = "gemini-2.5-flash",
            baseUrl = "http://127.0.0.1:$closedPort",
            httpClient = shortClient
        )
        assertNull(connRes.reportText)
        assertNotNull(connRes.errorMessage)
    }

    @Test
    fun geminiAnalyzer_handlesMalformedJsonAndSafetyBlockAndSuccess() {
        val report = buildSampleReport()

        val (malformedServer, malformedUrl) = startMockHttpServer(200, "{not valid json!!")
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "key", "gemini-2.5-flash", malformedUrl)
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("malformed JSON") == true)
        } finally {
            malformedServer.close()
        }

        val (safetyServer, safetyUrl) = startMockHttpServer(
            200,
            """{"candidates":[{"finishReason":"SAFETY"}]}"""
        )
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "key", "gemini-2.5-flash", safetyUrl)
            assertNull(res.reportText)
            assertTrue("Unexpected error: ${res.errorMessage}", res.errorMessage?.contains("SAFETY") == true)
        } finally {
            safetyServer.close()
        }

        val (okServer, okUrl) = startMockHttpServer(
            200,
            """{"candidates":[{"content":{"parts":[{"text":"2. What You Should Have Done Instead: Read Kotlin docs instead of short clips."}]}}]}"""
        )
        try {
            val res = GeminiReportAnalyzer.analyzeSessionWithGemini(report, "key", "gemini-2.5-flash", okUrl)
            assertNull("Unexpected error: ${res.errorMessage}", res.errorMessage)
            assertTrue("Unexpected text: ${res.reportText}", res.reportText?.contains("What You Should Have Done Instead") == true)
        } finally {
            okServer.close()
        }

        val payloadJson = Gson().fromJson(
            GeminiReportAnalyzer.buildPayloadJson(GeminiReportAnalyzer.buildImprovementPrompt(report)),
            JsonObject::class.java
        )
        assertEquals(1, payloadJson.getAsJsonArray("contents").size())
    }
}
