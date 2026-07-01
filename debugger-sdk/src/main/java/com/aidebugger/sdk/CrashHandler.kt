package com.aidebugger.sdk

import com.google.gson.JsonObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Wraps the process-wide default [Thread.UncaughtExceptionHandler].
 *
 * When an uncaught exception occurs it synchronously writes a JSON crash
 * report to [pendingDir] (network during a crash is unreliable, so the rule
 * is "fast local save, upload on next launch"), then delegates to the
 * original handler so the app still terminates normally.
 *
 * Depends only on [File] and an injectable [contextProvider] (not
 * [android.content.Context]) so it can be unit-tested on the JVM.
 *
 * @param contextProvider supplies the device-state snapshot embedded in the
 * report; in production this is [ContextCollector.collectDeviceState] plus
 * recent logcat lines, wired up by [DebuggerSDK.init].
 * @param metadataProvider supplies the host-app metadata (user id + tags)
 * captured at crash time, also wired up by [DebuggerSDK.init].
 */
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
        } catch (t: Throwable) {
            // An SDK must never make a crash worse: if our own reporting code
            // fails, swallow the error and fall through to the original handler.
        } finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    internal fun buildReport(thread: Thread, throwable: Throwable): CrashReport {
        val stackTrace = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString()

        // Context collection gets its own guard: a failure there must not
        // cost us the crash report itself.
        val contextSnapshot = try {
            contextProvider()
        } catch (t: Throwable) {
            JsonObject()
        }

        // Same guard for metadata — never let enrichment cost us the report.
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
        // Synchronous write on purpose: the process is about to die, so this
        // is the only chance to persist the report.
        store.save(report, "crash")
    }
}
