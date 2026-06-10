package com.aidebugger.sdk

/**
 * A single crash report, persisted as one JSON file in the pending directory
 * until it can be uploaded for AI analysis on a later launch.
 */
data class CrashReport(
    val id: String,
    val timestamp: String,
    val triggerType: String,
    val exceptionType: String,
    val exceptionMessage: String?,
    val stackTrace: String,
    val threadName: String,
    val appVersion: String,
    val device: DeviceInfo
)

/**
 * Cheap device context available without any permissions.
 * Richer context (battery, memory, network state) comes in a later phase.
 */
data class DeviceInfo(
    val model: String,
    val manufacturer: String,
    val osVersion: String,
    val sdkInt: Int
)
