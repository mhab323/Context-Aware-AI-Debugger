package com.aidebugger.sdk

import com.google.gson.GsonBuilder
import java.io.File

/**
 * Single source of truth for how a [CrashReport] is serialized and named on
 * disk, shared by [CrashHandler] (crashes) and [ManualReporter] (shake / manual
 * reports) so both flavours produce an identical JSON schema.
 *
 * One file per report, `"${prefix}_<id>.json"`, inside [pendingDir]. The
 * pending scan in [DebuggerSDK] picks up every `*.json` file regardless of
 * prefix, so the prefix is only there to tell the two flavours apart on disk.
 *
 * `serializeNulls()` is on so the exception fields still appear (as `null`) in
 * manual reports — the schema stays stable across both flavours.
 */
internal class ReportStore(private val pendingDir: File) {

    private val gson = GsonBuilder().setPrettyPrinting().serializeNulls().create()

    fun save(report: CrashReport, prefix: String) {
        pendingDir.mkdirs()
        File(pendingDir, "${prefix}_${report.id}.json").writeText(gson.toJson(report))
    }
}
