package com.aidebugger.sdk

import java.net.HttpURLConnection
import java.net.URL

/**
 * The single HTTP operation the upload pipeline needs: POST one report's JSON
 * body to a URL and report back the HTTP status code.
 *
 * Kept behind an interface for two reasons:
 *  - [ReportUploader] can be unit-tested on the JVM with a fake transport (no
 *    real sockets), mirroring how [CrashHandler] and [ManualReporter] inject
 *    their context/metadata providers.
 *  - Swapping the zero-dependency [HttpUrlConnectionTransport] for OkHttp /
 *    Retrofit later (e.g. once the backend grows into a multi-endpoint API)
 *    becomes a one-class change instead of touching the upload logic.
 */
internal interface Transport {

    /**
     * POSTs [jsonBody] to [url], authenticating with [apiKey].
     *
     * @return the HTTP status code returned by the server (e.g. 200, 401, 500).
     * @throws java.io.IOException if the server can't be reached (no network,
     * DNS failure, timeout) — callers treat this as "keep the report and retry".
     */
    fun post(url: String, apiKey: String, jsonBody: String): Int
}

/**
 * Zero-dependency [Transport] built on the JDK's [HttpURLConnection]. Chosen so
 * the SDK forces no networking libraries (OkHttp/Okio, etc.) onto host apps.
 *
 * Both timeouts are set so a slow or hung backend can never block the uploader's
 * background thread indefinitely.
 */
internal class HttpUrlConnectionTransport(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) : Transport {

    override fun post(url: String, apiKey: String, jsonBody: String): Int {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
        return try {
            connection.outputStream.use { out ->
                out.write(jsonBody.toByteArray(Charsets.UTF_8))
            }
            // Reading responseCode flushes the request and reads the response
            // status line; for >= 400 this still returns the code (it does not
            // throw — only reading inputStream would).
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}
