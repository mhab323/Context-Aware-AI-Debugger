package com.aidebugger.sdk

import com.aidebugger.sdk.report.ManualReporter
import com.aidebugger.sdk.report.ReportMetadata
import com.aidebugger.sdk.report.ReportStore
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ManualReporterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Stand-in for the ContextCollector snapshot wired up by DebuggerSDK. */
    private fun fakeContextProvider(): JsonObject = JsonObject().apply {
        addProperty("network", "WIFI")
        addProperty("currentScreen", "FakeActivity")
        addProperty("logcat", "06-22 17:00:00 I/Fake: line")
    }

    @Test
    fun `manual report is written with MANUAL trigger and user description`() {
        val pendingDir = File(tmp.root, "pending")
        val reporter = ManualReporter(ReportStore(pendingDir), "1.2.3", ::fakeContextProvider)

        reporter.report("The checkout button does nothing")

        val files = pendingDir.listFiles { f -> f.extension == "json" }
        assertNotNull("pending directory should exist", files)
        assertEquals("exactly one report file should be written", 1, files!!.size)

        val json = JsonParser.parseString(files[0].readText()).asJsonObject
        assertTrue("id should be present", json.get("id").asString.isNotBlank())
        assertTrue("timestamp should be ISO-8601", json.get("timestamp").asString.contains("T"))
        assertEquals("MANUAL", json.get("triggerType").asString)
        assertEquals("The checkout button does nothing", json.get("userDescription").asString)
        assertEquals("1.2.3", json.get("appVersion").asString)

        // Exception fields are present in the schema but null for manual reports.
        assertTrue("exceptionType should be null", json.get("exceptionType").isJsonNull)
        assertTrue("stackTrace should be null", json.get("stackTrace").isJsonNull)
        assertTrue("threadName should be null", json.get("threadName").isJsonNull)

        val context = json.getAsJsonObject("context")
        assertEquals("WIFI", context.get("network").asString)
        assertTrue("logcat should be embedded in context", context.has("logcat"))

        // File name uses the manual prefix so it's distinguishable on disk.
        assertEquals("manual_${json.get("id").asString}.json", files[0].name)
    }

    @Test
    fun `manual report carries user id and tags from metadata`() {
        val pendingDir = File(tmp.root, "pending")
        val reporter = ManualReporter(
            ReportStore(pendingDir),
            "1.2.3",
            ::fakeContextProvider,
            { ReportMetadata(userId = "demo-user-42", tags = mapOf("environment" to "staging")) }
        )

        reporter.report("checkout is broken")

        val json = JsonParser.parseString(
            pendingDir.listFiles { f -> f.extension == "json" }!![0].readText()
        ).asJsonObject
        assertEquals("demo-user-42", json.get("userId").asString)
        assertEquals("staging", json.getAsJsonObject("tags").get("environment").asString)
    }

    @Test
    fun `report is still saved when context collection throws`() {
        val pendingDir = File(tmp.root, "pending")
        val reporter = ManualReporter(ReportStore(pendingDir), "1.2.3") {
            throw RuntimeException("context collection blew up")
        }

        reporter.report("something broke")

        val files = pendingDir.listFiles { f -> f.extension == "json" }
        assertEquals("report must be saved despite context failure", 1, files!!.size)
        val json = JsonParser.parseString(files[0].readText()).asJsonObject
        assertEquals("MANUAL", json.get("triggerType").asString)
        assertEquals("something broke", json.get("userDescription").asString)
        assertEquals(0, json.getAsJsonObject("context").size())
    }
}
