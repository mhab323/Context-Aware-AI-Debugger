package com.aidebugger.sdk.crash

import com.google.gson.JsonObject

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
    val context: JsonObject,
    /** Optional JPEG screenshot the user attached, base64-encoded (no data-URL prefix). */
    val imageBase64: String? = null
)
