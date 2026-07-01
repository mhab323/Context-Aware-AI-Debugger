package com.aidebugger.sdk

import com.google.gson.JsonObject

/**
 * A single report, persisted as one JSON file in the pending directory until
 * it can be uploaded for AI analysis on a later launch.
 *
 * Two flavours share this shape, distinguished by [triggerType]:
 *  - `"CRASH"`  — written by [CrashHandler]; the exception fields are populated
 *    and [userDescription] is null.
 *  - `"MANUAL"` — written by [ManualReporter] when the user shakes the device
 *    (or the host app calls [DebuggerSDK.showReportDialog]); the exception
 *    fields are null and [userDescription] carries what the user typed.
 *
 * [userId] and [tags] are host-app-supplied metadata from
 * [DebuggerSDK.setUserData] and [DebuggerSDK.logTag], captured at report time
 * and attached to both flavours.
 *
 * [context] is the device-state snapshot produced by [ContextCollector]
 * (memory, battery, network, device/app info, current screen) plus a `logcat`
 * field with the most recent log lines.
 */
data class CrashReport(
    val id: String,
    val timestamp: String,
    val triggerType: String,
    val exceptionType: String?,
    val exceptionMessage: String?,
    val stackTrace: String?,
    val threadName: String?,
    val appVersion: String,
    val userId: String?,
    val tags: Map<String, String>,
    val userDescription: String?,
    val context: JsonObject
)
