package com.aidebugger.sdk

/**
 * Immutable snapshot of the host-app-supplied metadata attached to a report:
 * the user id from [DebuggerSDK.setUserData] and the accumulated key/value
 * tags from [DebuggerSDK.logTag].
 *
 * [CrashHandler] and [ManualReporter] receive this via an injected provider
 * (mirroring the context provider) so they stay decoupled from
 * [android.content.Context] and remain unit-testable on the JVM.
 */
data class ReportMetadata(
    val userId: String? = null,
    val tags: Map<String, String> = emptyMap()
)
