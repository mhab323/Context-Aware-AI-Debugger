package com.aidebugger.demo

import android.app.Application
import com.aidebugger.sdk.DebuggerSDK

class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(this, "demo-api-key-123")
    }
}
