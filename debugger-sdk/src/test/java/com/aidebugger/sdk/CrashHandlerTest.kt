package com.aidebugger.sdk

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

    @Test
    fun `crash creates report file with expected json fields`() {
        val pendingDir = File(tmp.root, "pending")
        val original = RecordingHandler()
        val handler = CrashHandler(pendingDir, appVersion = "1.2.3", defaultHandler = original)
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

        val device = json.getAsJsonObject("device")
        assertNotNull("device object should be present", device)
        assertTrue(device.has("model"))
        assertTrue(device.has("manufacturer"))
        assertTrue(device.has("osVersion"))
        assertTrue(device.has("sdkInt"))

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
