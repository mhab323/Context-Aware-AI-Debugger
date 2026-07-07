package com.aidebugger.sdk.report

data class ReportMetadata(
    val userId: String? = null,
    val tags: Map<String, String> = emptyMap()
)
