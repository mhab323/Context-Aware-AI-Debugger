package com.aidebugger.sdk.network

import java.io.File

internal class ReportUploader(
    private val uploadUrl: String,
    private val apiKey: String,
    private val transport: Transport = HttpUrlConnectionTransport(),
    private val log: (message: String, error: Throwable?) -> Unit = { _, _ -> },
) {
    data class Result(val uploaded: Int, val kept: Int)

    fun uploadAll(files: List<File>): Result {
        var uploaded = 0
        var kept = 0
        for (file in files) {
            if (uploadOne(file)) uploaded++ else kept++
        }
        return Result(uploaded, kept)
    }

    private fun uploadOne(file: File): Boolean {
        return try {
            val body = file.readText()
            val code = transport.post(uploadUrl, apiKey, body)
            if (code in 200..299) {
                if (file.delete()) {
                    log("Uploaded and removed ${file.name} (HTTP $code)", null)
                } else {
                    log(
                        "Uploaded ${file.name} (HTTP $code) but could not delete it locally; " +
                            "the backend should de-duplicate by report id",
                        null
                    )
                }
                true
            } else {
                log("Server rejected ${file.name} with HTTP $code; keeping it for the next launch", null)
                false
            }
        } catch (t: Throwable) {
            log("Could not upload ${file.name}; keeping it for the next launch", t)
            false
        }
    }
}
