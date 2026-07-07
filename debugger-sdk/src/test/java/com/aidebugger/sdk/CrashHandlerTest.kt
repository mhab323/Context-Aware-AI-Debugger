package com.aidebugger.sdk

import com.aidebugger.sdk.crash.CrashHandler
import com.aidebugger.sdk.report.ReportMetadata
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicReference

class CrashHandlerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Fake "original" default handler that records what it was called with. */
    private class RecordingHandler : Thread.UncaughtExceptionHandler {
        val captured = AtomicReference<Pair<Thread, Throwable>?>(null)
        override fun uncaughtException(t: Thread, e: Throwable) {
            captured.set(t to e)
        }
    }

    /** Stand-in for the ContextCollector snapshot wired up by DebuggerSDK. */
    private fun fakeContextProvider(): JsonObject = JsonObject().apply {
        addProperty("network", "WIFI")
        addProperty("currentScreen", "FakeActivity")
        addProperty("logcat", "06-10 17:00:00 I/Fake: line")
    }

    @Test
    fun `crash creates report file with expected json fields`() {
        val pendingDir = File(tmp.root, "pending")
        val original = RecordingHandler()
        val handler = CrashHandler(pendingDir, "1.2.3", original, ::fakeContextProvider)
        val exception = IllegalStateException("boom")

        handler.uncaughtException(Thread.currentThread(), exception)

        val files = pendingDir.listFiles { f -> f.extension == "json" }
        assertNotNull("pending directory should exist", files)
        assertEquals("exactly one report file should be written", 1, files!!.size)

        val json = JsonParser.parseString(files[0].readText()).asJsonObject
        assertTrue("id should be present", json.get("id").asString.isNotBlank())
        assertTrue("timestamp should be ISO-8601", json.get("timestamp").asString.contains("T"))
        assertEquals("CRASH", json.get("triggerType").asString)
        assertEquals("java.lang.IllegalStateException", json.get("exceptionType").asString)
        assertEquals("boom", json.get("exceptionMessage").asString)
        assertTrue(
            "stack trace should contain the exception",
            json.get("stackTrace").asString.contains("java.lang.IllegalStateException: boom")
        )
        assertEquals(Thread.currentThread().name, json.get("threadName").asString)
        assertEquals("1.2.3", json.get("appVersion").asString)

        val context = json.getAsJsonObject("context")
        assertNotNull("context object should be present", context)
        assertEquals("WIFI", context.get("network").asString)
        assertEquals("FakeActivity", context.get("currentScreen").asString)
        assertTrue("logcat should be embedded in context", context.has("logcat"))

        // File name matches the report id.
        assertEquals("crash_${json.get("id").asString}.json", files[0].name)
    }

    @Test
    fun `original default handler is called after saving`() {
        val original = RecordingHandler()
        val handler = CrashHandler(File(tmp.root, "pending"), "1.2.3", original)
        val thread = Thread.currentThread()
        val exception = NullPointerException("npe")

        handler.uncaughtException(thread, exception)

        val captured = original.captured.get()
        assertNotNull("original handler must be invoked", captured)
        assertEquals(thread, captured!!.first)
        assertEquals(exception, captured.second)
    }

    @Test
    fun `crash report carries user id and tags from metadata`() {
        val pendingDir = File(tmp.root, "pending")
        val handler = CrashHandler(
            pendingDir,
            "1.2.3",
            RecordingHandler(),
            ::fakeContextProvider,
            { ReportMetadata(userId = "user-7", tags = mapOf("screen" to "Checkout", "plan" to "pro")) }
        )

        handler.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))

        val json = JsonParser.parseString(
            pendingDir.listFiles { f -> f.extension == "json" }!![0].readText()
        ).asJsonObject
        assertEquals("user-7", json.get("userId").asString)
        val tags = json.getAsJsonObject("tags")
        assertEquals("Checkout", tags.get("screen").asString)
        assertEquals("pro", tags.get("plan").asString)
    }

    @Test
    fun `report is still saved when context collection throws`() {
        val pendingDir = File(tmp.root, "pending")
        val original = RecordingHandler()
        val handler = CrashHandler(pendingDir, "1.2.3", original) {
            throw RuntimeException("context collection blew up")
        }

        handler.uncaughtException(Thread.currentThread(), IllegalStateException("boom"))

        val files = pendingDir.listFiles { f -> f.extension == "json" }
        assertEquals("report must be saved despite context failure", 1, files!!.size)
        val json = JsonParser.parseString(files[0].readText()).asJsonObject
        assertEquals("CRASH", json.get("triggerType").asString)
        assertEquals(0, json.getAsJsonObject("context").size())
        assertNotNull("original handler must still be invoked", original.captured.get())
    }

    @Test
    fun `original handler is still called when saving fails`() {
        // Use a regular FILE as the "directory" so mkdirs()/writeText() fails.
        val notADir = tmp.newFile("not-a-directory")
        val original = RecordingHandler()
        val handler = CrashHandler(notADir, "1.2.3", original)
        val exception = RuntimeException("save will fail")

        // Must not throw, and must still delegate.
        handler.uncaughtException(Thread.currentThread(), exception)

        val captured = original.captured.get()
        assertNotNull("original handler must be invoked even if saving fails", captured)
        assertEquals(exception, captured!!.second)
    }
}
