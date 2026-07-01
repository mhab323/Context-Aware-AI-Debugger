package com.aidebugger.sdk

import java.io.File

/**
 * Delivers pending reports to the backend and cleans up after itself.
 *
 * The contract is the safety-critical part of the whole pipeline: **a report
 * file is deleted only after the server confirms it with an HTTP 2xx.** Any
 * other outcome — a 5xx, a 4xx, or no response at all (offline) — leaves the
 * file on disk so the next launch retries it. That is the "retry-on-next-launch"
 * model: nothing is ever uploaded twice-and-lost or dropped on a flaky network.
 *
 * Each report carries a stable [CrashReport.id], so on the rare path where the
 * upload succeeds but the local delete fails the same report may be re-sent next
 * launch; the backend is expected to de-duplicate by id.
 *
 * Like the rest of the SDK this depends only on [File], an injectable
 * [Transport], and a [log] sink (not [android.util.Log]) so it runs as a plain
 * JVM unit test.
 */
internal class ReportUploader(
    private val uploadUrl: String,
    private val apiKey: String,
    private val transport: Transport = HttpUrlConnectionTransport(),
    private val log: (message: String, error: Throwable?) -> Unit = { _, _ -> },
) {

    /** How an upload pass turned out: [uploaded] removed, [kept] left to retry. */
    data class Result(val uploaded: Int, val kept: Int)

    /** Uploads every file in [files], deleting each only on a confirmed 2xx. */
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
                // Non-2xx (incl. 4xx): keep it and retry. A permanently-rejected
                // "poison" report would retry forever — non-retryable 4xx handling
                // is noted as a later enhancement in PHASES.md.
                log("Server rejected ${file.name} with HTTP $code; keeping it for the next launch", null)
                false
            }
        } catch (t: Throwable) {
            // Most commonly an IOException (offline / timeout). Never let one
            // failed upload throw out of the pass and skip the remaining files.
            log("Could not upload ${file.name}; keeping it for the next launch", t)
            false
        }
    }
}
