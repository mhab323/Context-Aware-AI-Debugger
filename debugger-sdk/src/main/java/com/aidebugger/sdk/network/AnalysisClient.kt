package com.aidebugger.sdk.network

import com.google.gson.JsonParser
import java.net.HttpURLConnection
import java.net.URL
internal class AnalysisClient(
    private val analyzeUrl: String,
    private val apiKey: String,
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 60_000,
) {

    fun analyze(reportJson: String): AnalysisResult {
        val connection = (URL(analyzeUrl).openConnection() as HttpURLConnection).apply {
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
                out.write(reportJson.toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            if (code in 200..299) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseAnalysis(body)
            } else {
                val errBody = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                AnalysisResult.Error("Backend returned HTTP $code: ${extractError(errBody)}")
            }
        } catch (t: Throwable) {
            AnalysisResult.Error(t.message ?: "Could not reach the analysis backend")
        } finally {
            connection.disconnect()
        }
    }
    private fun parseAnalysis(body: String): AnalysisResult {
        return try {
            val analysis = JsonParser.parseString(body).asJsonObject.get("analysis")?.asString
            if (analysis.isNullOrBlank()) {
                AnalysisResult.Error("Backend response contained no analysis")
            } else {
                AnalysisResult.Success(analysis)
            }
        } catch (t: Throwable) {
            AnalysisResult.Error("Could not parse the backend response")
        }
    }
    private fun extractError(errBody: String): String {
        return try {
            JsonParser.parseString(errBody).asJsonObject.get("error")?.asString ?: errBody
        } catch (t: Throwable) {
            errBody
        }
    }
}
