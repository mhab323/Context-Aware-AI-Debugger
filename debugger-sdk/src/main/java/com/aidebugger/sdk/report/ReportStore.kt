package com.aidebugger.sdk.report

import com.aidebugger.sdk.crash.CrashReport
import com.google.gson.GsonBuilder
import java.io.File

internal class ReportStore(private val pendingDir: File) {

    private val gson = GsonBuilder().setPrettyPrinting().serializeNulls().create()

    fun save(report: CrashReport, prefix: String) {
        pendingDir.mkdirs()
        File(pendingDir, "${prefix}_${report.id}.json").writeText(gson.toJson(report))
    }
}
