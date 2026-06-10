package com.aidebugger.sdk

import android.os.Build
import com.google.gson.GsonBuilder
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
 * The handler deliberately depends only on [File] (not [android.content.Context])
 * so it can be unit-tested on the JVM.
 */
class CrashHandler(
    private val pendingDir: File,
    private val appVersion: String,
    private val defaultHandler: Thread.UncaughtExceptionHandler?
) : Thread.UncaughtExceptionHandler {

    private val gson = GsonBuilder().setPrettyPrinting().serializeNulls().create()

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

        return CrashReport(
            id = UUID.randomUUID().toString(),
            timestamp = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            triggerType = "CRASH",
            exceptionType = throwable.javaClass.name,
            exceptionMessage = throwable.message,
            stackTrace = stackTrace,
            threadName = thread.name,
            appVersion = appVersion,
            device = DeviceInfo(
                model = Build.MODEL ?: "unknown",
                manufacturer = Build.MANUFACTURER ?: "unknown",
                osVersion = Build.VERSION.RELEASE ?: "unknown",
                sdkInt = Build.VERSION.SDK_INT
            )
        )
    }

    private fun saveReport(report: CrashReport) {
        pendingDir.mkdirs()
        // Synchronous write on purpose: the process is about to die, so this
        // is the only chance to persist the report.
        File(pendingDir, "crash_${report.id}.json").writeText(gson.toJson(report))
    }
}
