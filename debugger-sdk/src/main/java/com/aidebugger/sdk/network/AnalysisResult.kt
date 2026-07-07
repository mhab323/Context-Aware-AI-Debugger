package com.aidebugger.sdk.network

sealed class AnalysisResult {

    data class Success(val analysis: String) : AnalysisResult()
    data class Error(val message: String) : AnalysisResult()
}
