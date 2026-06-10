# Context-Aware AI Debugger SDK (`:debugger-sdk`)

An Android library that catches crashes in the host app, snapshots device
context, and (in a later phase) sends the report to an AI backend for
analysis.

## Crash flow

```
App crashes
   │
   ▼
CrashHandler.uncaughtException()          (installed by DebuggerSDK.init)
   │  builds a CrashReport (exception, stack trace, thread, app version,
   │  device model/manufacturer/OS version)
   ▼
Fast local save                           SYNCHRONOUS write — network during a
   │  one JSON file per crash in          crash is unreliable, so we only
   │  filesDir/ai_debugger/pending/       persist locally and exit quickly
   ▼
Delegate to the original handler          the app closes normally; the SDK
   │                                      never swallows or worsens a crash
   ▼
Next app launch → DebuggerSDK.init()
      scans the pending directory and logs each saved report to Logcat
      (tag "AIDebugger"). Upload to the AI backend is a TODO; files are
      kept on disk until upload succeeds.
```

Safety guarantee: the entire handler body is wrapped in `try/catch/finally` —
even if the SDK's own reporting code throws, the original default handler is
always invoked.

## Integration

1. Add the dependency (as a module, or the published `.aar`):

   ```kotlin
   dependencies {
       implementation(project(":debugger-sdk"))
   }
   ```

2. Initialize from your `Application` subclass (registered in the manifest
   via `android:name`), **not** from an Activity, so the crash handler is
   installed before any UI code runs:

   ```kotlin
   class MyApplication : Application() {
       override fun onCreate() {
           super.onCreate()
           DebuggerSDK.init(this, "your-api-key")
       }
   }
   ```

   `init()` is idempotent — calling it again is a no-op.

## Public API

| Function | Status |
|---|---|
| `init(context, apiKey)` | Implemented — installs crash handler, scans pending reports |
| `pendingReportCount()` | Implemented — number of reports awaiting upload |
| `logTag(key, value)` | Stub (phase 2) |
| `setUserData(userId)` | Stub (phase 2) |
| `disableShake()` | Stub (phase 3) |

## Crash report format

One JSON file per crash in `filesDir/ai_debugger/pending/crash_<uuid>.json`:

```json
{
  "id": "c0ffee-…",
  "timestamp": "2026-06-10T19:45:12.345+03:00",
  "triggerType": "CRASH",
  "exceptionType": "java.lang.IllegalStateException",
  "exceptionMessage": "…",
  "stackTrace": "java.lang.IllegalStateException: …\n\tat …",
  "threadName": "main",
  "appVersion": "1.0",
  "device": {
    "model": "Pixel 8",
    "manufacturer": "Google",
    "osVersion": "16",
    "sdkInt": 36
  }
}
```

## Tests

`CrashHandlerTest` (plain JVM unit tests) verifies that a report file is
written with the expected fields, that the original default handler is always
delegated to, and that delegation still happens when saving fails:

```
gradlew :debugger-sdk:testDebugUnitTest
```
