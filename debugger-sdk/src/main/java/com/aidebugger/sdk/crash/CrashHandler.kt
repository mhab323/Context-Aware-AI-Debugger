package com.aidebugger.sdk.crash

import com.aidebugger.sdk.report.ReportMetadata
import com.aidebugger.sdk.report.ReportStore
import com.google.gson.JsonObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

class CrashHandler(
    private val pendingDir: File,
    private val appVersion: String,
    private val defaultHandler: Thread.UncaughtExceptionHandler?,
    private val contextProvider: () -> JsonObject = { JsonObject() },
    private val metadataProvider: () -> ReportMetadata = { ReportMetadata() }
) : Thread.UncaughtExceptionHandler {

    private val store = ReportStore(pendingDir)

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            saveReport(buildReport(thread, throwable))
        } catch (t: Throwable) { }
        finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    internal fun buildReport(thread: Thread, throwable: Throwable): CrashReport {
        val stackTrace = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString()

        val contextSnapshot = try {
            contextProvider()
        } catch (t: Throwable) {
            JsonObject()
        }

        val metadata = try {
            metadataProvider()
        } catch (t: Throwable) {
            ReportMetadata()
        }

        return CrashReport(
            id = UUID.randomUUID().toString(),
            timestamp = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            triggerType = "CRASH",
            exceptionType = throwable.javaClass.name,
            exceptionMessage = throwable.message,
            stackTrace = stackTrace,
            threadName = thread.name,
            appVersion = appVersion,
            userId = metadata.userId,
            tags = metadata.tags,
            userDescription = null,
            context = contextSnapshot
        )
    }

    private fun saveReport(report: CrashReport) {
        store.save(report, "crash")
    }
}
