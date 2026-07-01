package com.aidebugger.sdk

import com.google.gson.JsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Builds and persists a user-initiated ("MANUAL") report — the shake-to-report
 * counterpart of [CrashHandler]. Unlike a crash there is no exception, so the
 * exception fields are null and [CrashReport.userDescription] carries whatever
 * the user typed in the report sheet.
 *
 * Like [CrashHandler] it depends only on a [ReportStore] and an injectable
 * [contextProvider] (not [android.content.Context]) so it can be unit-tested on
 * the JVM. Context collection reads logcat, so callers should run [report] off
 * the main thread.
 */
internal class ManualReporter(
    private val store: ReportStore,
    private val appVersion: String,
    private val contextProvider: () -> JsonObject = { JsonObject() },
    private val metadataProvider: () -> ReportMetadata = { ReportMetadata() }
) {

    fun report(description: String) {
        // Same guard as the crash path: a failure collecting context must not
        // cost us the report itself.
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

        val report = CrashReport(
            id = UUID.randomUUID().toString(),
            timestamp = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
            triggerType = "MANUAL",
            exceptionType = null,
            exceptionMessage = null,
            stackTrace = null,
            threadName = null,
            appVersion = appVersion,
            userId = metadata.userId,
            tags = metadata.tags,
            userDescription = description,
            context = contextSnapshot
        )
        store.save(report, "manual")
    }
}
