package com.aidebugger.sdk

import com.aidebugger.sdk.network.ReportUploader
import com.aidebugger.sdk.network.Transport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ReportUploaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /**
     * Fake [Transport] that records every call and returns a scripted status
     * code (or throws) based on the request body — no real network involved.
     */
    private class FakeTransport(
        private val behavior: (jsonBody: String) -> Int
    ) : Transport {
        data class Call(val url: String, val apiKey: String, val body: String)

        val calls = mutableListOf<Call>()

        override fun post(url: String, apiKey: String, jsonBody: String): Int {
            calls.add(Call(url, apiKey, jsonBody))
            return behavior(jsonBody)
        }
    }

    private fun writeReport(dir: File, name: String, body: String): File {
        dir.mkdirs()
        return File(dir, name).apply { writeText(body) }
    }

    @Test
    fun `2xx response deletes the report file`() {
        val dir = tmp.newFolder("pending")
        val f1 = writeReport(dir, "crash_1.json", """{"id":"1"}""")
        val f2 = writeReport(dir, "manual_2.json", """{"id":"2"}""")
        val transport = FakeTransport { 200 }

        val result = ReportUploader("http://test/reports", "key-1", transport).uploadAll(listOf(f1, f2))

        assertEquals(2, result.uploaded)
        assertEquals(0, result.kept)
        assertFalse("file should be deleted after a 2xx", f1.exists())
        assertFalse("file should be deleted after a 2xx", f2.exists())
    }

    @Test
    fun `5xx response keeps the file for retry`() {
        val dir = tmp.newFolder("pending")
        val f = writeReport(dir, "crash_1.json", """{"id":"1"}""")
        val transport = FakeTransport { 500 }

        val result = ReportUploader("http://test/reports", "key-1", transport).uploadAll(listOf(f))

        assertEquals(0, result.uploaded)
        assertEquals(1, result.kept)
        assertTrue("file must remain after a server error", f.exists())
    }

    @Test
    fun `network error keeps the file for retry`() {
        val dir = tmp.newFolder("pending")
        val f = writeReport(dir, "crash_1.json", """{"id":"1"}""")
        val transport = FakeTransport { throw IOException("offline") }

        val result = ReportUploader("http://test/reports", "key-1", transport).uploadAll(listOf(f))

        assertEquals(0, result.uploaded)
        assertEquals(1, result.kept)
        assertTrue("file must remain when the server is unreachable", f.exists())
    }

    @Test
    fun `one failure does not stop the other uploads`() {
        val dir = tmp.newFolder("pending")
        val ok = writeReport(dir, "crash_ok.json", """{"id":"ok"}""")
        val bad = writeReport(dir, "crash_bad.json", """{"id":"bad"}""")
        // Reject only the "bad" report; accept everything else.
        val transport = FakeTransport { body -> if (body.contains("bad")) 400 else 200 }

        val result = ReportUploader("http://test/reports", "key-1", transport).uploadAll(listOf(ok, bad))

        assertEquals(1, result.uploaded)
        assertEquals(1, result.kept)
        assertFalse("accepted report should be deleted", ok.exists())
        assertTrue("rejected report should be kept for retry", bad.exists())
    }

    @Test
    fun `posts the exact file body, url and api key to the transport`() {
        val dir = tmp.newFolder("pending")
        val f = writeReport(dir, "crash_1.json", """{"id":"abc","triggerType":"CRASH"}""")
        val transport = FakeTransport { 200 }

        ReportUploader("http://example.com/reports", "secret-key", transport).uploadAll(listOf(f))

        assertEquals(1, transport.calls.size)
        val call = transport.calls[0]
        assertEquals("http://example.com/reports", call.url)
        assertEquals("secret-key", call.apiKey)
        assertTrue("body must be the exact file contents", call.body.contains(""""id":"abc""""))
    }
}
