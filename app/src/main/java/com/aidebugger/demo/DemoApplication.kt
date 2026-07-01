package com.aidebugger.demo

import android.app.Application
import com.aidebugger.sdk.DebuggerSDK

class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(
            this,
            apiKey = "demo-api-key-123",
            // Local stub backend (see backend/README.md). 10.0.2.2 is the host
            // machine as seen from the Android emulator; on a physical device
            // use your computer's LAN IP instead.
            uploadUrl = "http://10.0.2.2:8080/reports",
        )

        // Phase A demo: enrich every report with host-app metadata.
        DebuggerSDK.setUserData("demo-user-42")
        DebuggerSDK.logTag("build_flavor", "demo")
        DebuggerSDK.logTag("environment", "staging")
    }
}
