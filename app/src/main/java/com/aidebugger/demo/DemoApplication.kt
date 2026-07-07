package com.aidebugger.demo

import android.app.Application
import com.aidebugger.sdk.DebuggerSDK

class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(
            this,
            apiKey = "demo-api-key-123",
            uploadUrl = BackendConfig.reportsUrl(),
            analyzeUrl = BackendConfig.analyzeUrl(),
        )

        DebuggerSDK.setUserData("demo-user-42")
        DebuggerSDK.logTag("build_flavor", "demo")
        DebuggerSDK.logTag("environment", "staging")
    }
}
