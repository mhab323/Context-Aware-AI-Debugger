# Tutorial: Integrate the SDK in your app

Add crash reporting, shake-to-report, and AI analysis to an existing Android app.
Assumes you already have the backend running ([Getting Started
Part 1](../getting-started.md#part-1--run-the-backend)).

---

## Step 1 — Add the module

In `settings.gradle.kts`:
```kotlin
include(":debugger-sdk")
```

In your app module's `build.gradle.kts`:
```kotlin
dependencies {
    implementation(project(":debugger-sdk"))
}
```

The SDK requires **`minSdk 26`**. It declares `INTERNET` and
`ACCESS_NETWORK_STATE`, merged into your manifest automatically.

---

## Step 2 — Create an `Application` and initialize

```kotlin
package com.example.myapp

import android.app.Application
import com.aidebugger.sdk.DebuggerSDK

class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(
            context = this,
            apiKey = "your-api-key",                       // must be in the backend's API_KEYS
            uploadUrl = "https://your-backend/reports",
            analyzeUrl = "https://your-backend/analyze",   // optional (enables on-screen AI answers)
        )
    }
}
```

`init()` is idempotent and safe to call once here.

---

## Step 3 — Register the Application and use a Material theme

```xml
<application
    android:name=".MyApplication"
    android:theme="@style/Theme.Material3.DayNight.NoActionBar">
    ...
</application>
```

Crash capture works with any theme; the **shake report sheet** needs a
Material/AppCompat theme to inflate.

---

## Step 4 — (Local backend only) allow cleartext

If your backend is plain HTTP for testing, add a network-security-config that
whitelists the host — copy the demo's
[`network_security_config.xml`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/app/src/main/res/xml/network_security_config.xml)
and reference it from your `<application android:networkSecurityConfig=...>`.
Production uses HTTPS and needs none of this.

---

## Step 5 — Enrich reports (optional but recommended)

```kotlin
// After login:
DebuggerSDK.setUserData(user.id)

// Wherever useful context exists:
DebuggerSDK.logTag("screen", "Checkout")
DebuggerSDK.logTag("experiment", "new_cart_v2")
```

Every crash and manual report from that point carries these. See
[`setUserData`](../api-reference/sdk-public-api.md#setuserdatauserid) /
[`logTag`](../api-reference/sdk-public-api.md#logtagkey-value).

---

## Step 6 — Add your own report trigger (optional)

The shake gesture works out of the box. To also open the sheet from, say, a menu:
```kotlin
DebuggerSDK.showReportDialog()
```
Or turn the shake gesture off entirely:
```kotlin
DebuggerSDK.disableShake()
```

---

## Step 7 — Verify

1. Force a crash (or shake and submit). A file appears in
   `filesDir/ai_debugger/pending/`.
2. Relaunch the app (or call `DebuggerSDK.uploadPendingReports()`).
3. Open the portal — the report and its AI diagnosis appear.

If uploads 401, your `apiKey` isn't in the backend `API_KEYS` — see
[Authentication](../authentication.md). For anything else, see
[Troubleshooting](../troubleshooting.md).
