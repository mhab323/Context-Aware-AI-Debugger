package com.aidebugger.sdk.report

import com.aidebugger.sdk.crash.CrashReport
import com.google.gson.JsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

internal class ManualReporter(
    private val store: ReportStore,
    private val appVersion: String,
    private val contextProvider: () -> JsonObject = { JsonObject() },
    private val metadataProvider: () -> ReportMetadata = { ReportMetadata() }
) {

    fun report(description: String, imageBase64: String? = null) {
        store.save(build(description, imageBase64), "manual")
    }

    fun build(description: String, imageBase64: String? = null): CrashReport {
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
            triggerType = "MANUAL",
            exceptionType = null,
            exceptionMessage = null,
            stackTrace = null,
            threadName = null,
            appVersion = appVersion,
            userId = metadata.userId,
            tags = metadata.tags,
            userDescription = description,
            context = contextSnapshot,
            imageBase64 = imageBase64
        )
    }
}
