# Context-Aware AI Debugger SDK — Integration Guide

A lightweight Android debugging SDK that captures crashes and user-reported
problems, enriches each one with a snapshot of device state, and stores them on
device for later analysis.

> **Status:** report capture, context collection, shake-to-report, metadata
> enrichment and **upload to a backend** are implemented. Reports are saved
> locally, then POSTed to the configured endpoint on the next launch (or on
> demand) and deleted only once the server confirms them. See `PHASES.md`,
> Phase B.

---

## What it's capable of

- **Automatic crash reporting** — installs an uncaught-exception handler that
  *wraps* (never replaces) the system default, so your app still crashes and
  reports normally. Designed to never make a crash worse.
- **Shake-to-report** — the user shakes the device to open a bug-report sheet
  (free-text description + auto-attached context). Also openable from code.
- **Rich device context** — every report embeds memory, battery, network type,
  device/OS info, app info, the current screen, and recent logcat lines.
- **Metadata enrichment** — attach your own user id and key/value tags so every
  report carries app-specific context.
- **Crash-safe by design** — context collection and metadata are independently
  guarded; a failure in either never costs you the report.

---

## Requirements

- **minSdk 26** (Android 8.0) or higher.
- Your app theme should descend from a **Material / AppCompat** theme (e.g.
  `Theme.Material3.*`). This is required for the shake report BottomSheet to
  display. Crash capture works regardless of theme.
- The SDK declares `android.permission.ACCESS_NETWORK_STATE` (for network-type
  reporting) and `android.permission.INTERNET` (to upload reports); both are
  merged into your app's manifest automatically.
- To upload, pass an HTTPS endpoint to `init()`. A plain-HTTP endpoint (e.g. a
  local test backend) additionally needs cleartext allowed for that host via a
  network-security-config — see the demo app's
  `res/xml/network_security_config.xml`.

---

## Installation

The SDK is an Android **library module** (`:debugger-sdk`, output `.aar`).

**Option A — local module (current setup)**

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

**Option B — published AAR (planned)**

Once published to a Maven repository:
```kotlin
dependencies {
    implementation("com.aidebugger:debugger-sdk:<version>")
}
```

---

## Quick start

**1. Initialize in your `Application` subclass**

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(
            this,
            apiKey = "your-api-key",
            uploadUrl = "https://your-backend.example.com/reports",
        )
    }
}
```

Calling `init()` installs the crash handler, starts the shake detector, scans
for reports saved by previous runs and uploads them to `uploadUrl`. It is safe
to call more than once — extra calls are no-ops.

`uploadUrl` is optional: omit it (`DebuggerSDK.init(this, "your-api-key")`) and
reports are saved and logged but not uploaded — useful before you have a
backend. Each report is POSTed with `Authorization: Bearer <apiKey>` and is
deleted locally only after the server returns `2xx`; anything else is retried on
the next launch.

**2. Register your Application in `AndroidManifest.xml`**

```xml
<application
    android:name=".MyApplication"
    android:theme="@style/Theme.Material3.DayNight.NoActionBar">
    ...
</application>
```

That's the minimum. Crash reporting and shake-to-report now work.

---

## Public API

| Method | Description |
| --- | --- |
| `DebuggerSDK.init(context, apiKey, uploadUrl)` | Installs the SDK and uploads pending reports. Call once, early, from `Application.onCreate()`. Idempotent. `uploadUrl` is optional — omit it to save reports without uploading. |
| `DebuggerSDK.uploadPendingReports()` | Flush pending reports to the backend now, instead of waiting for the next launch (e.g. from a debug button). Runs in the background; no-op if no `uploadUrl` was set. |
| `DebuggerSDK.setUserData(userId)` | Associate future reports with a user id. Thread-safe. |
| `DebuggerSDK.logTag(key, value)` | Attach a key/value tag to future reports. Tags accumulate; same key overwrites. Thread-safe. |
| `DebuggerSDK.showReportDialog()` | Open the bug-report BottomSheet programmatically (e.g. from a menu). No-op if nothing is in the foreground or a sheet is already open. |
| `DebuggerSDK.disableShake()` | Turn off the shake-to-report gesture for the rest of the process. |
| `DebuggerSDK.pendingReportCount()` | Number of saved reports not yet uploaded — useful for a status/debug screen. |

### Enriching reports

```kotlin
// After login:
DebuggerSDK.setUserData(user.id)

// Anywhere useful context exists:
DebuggerSDK.logTag("screen", "Checkout")
DebuggerSDK.logTag("experiment", "new_cart_v2")
```

These values are captured into every crash and manual report from that point on.

### Triggering a report from code

```kotlin
// e.g. a "Report a problem" menu item, in addition to the shake gesture:
DebuggerSDK.showReportDialog()
```

### Turning off the shake gesture

```kotlin
DebuggerSDK.disableShake()
```

---

## Where reports go

Reports are written as one JSON file per report under your app's private
storage:

```
<filesDir>/ai_debugger/pending/
    crash_<uuid>.json     # automatic crash reports
    manual_<uuid>.json    # shake / programmatic reports
```

On the next launch, `init()` finds these, logs a summary line (tag `AIDebugger`)
and — if an `uploadUrl` is configured — POSTs each one to the backend. A file is
deleted only after the server confirms it with a `2xx`; if the upload fails (no
network, server error) the file stays and is retried on the next launch, so no
report is lost. Call `DebuggerSDK.uploadPendingReports()` to flush sooner.

A local Flask backend for testing the pipeline end-to-end lives in `backend/`
(`python app.py`); it also exposes `POST /analyze` for on-demand AI analysis of a
report. See `backend/README.md`.

For the full JSON schema, see **`PHASES.md` → Report schema**.

---

## How it behaves at a glance

- **Crash reports** are written synchronously on the crashing thread (the
  process is about to die — it's the only chance to persist), then the original
  handler runs.
- **Manual reports** are written on a background thread (context collection reads
  logcat, which can take a moment), so the UI stays responsive.
- The shake detector only listens while an Activity is in the foreground.

---

## Troubleshooting

- **Shake doesn't open the sheet** — make sure an Activity is foreground and your
  shake is firm. With logging enabled you'll see `accelerometer peak g-force=…`
  lines (tag `AIDebugger`) showing how close you are to the threshold. On an
  emulator a real shake is hard to produce; use `DebuggerSDK.showReportDialog()`
  to test instead.
- **BottomSheet doesn't appear / inflation error** — your Activity's theme must
  descend from a Material/AppCompat theme.
- **No reports logged on next launch** — confirm `init()` is called in
  `Application.onCreate()` and your `Application` is registered in the manifest.
- **`network` shows `unavailable`** — ensure `ACCESS_NETWORK_STATE` was merged
  (it is by default); a value of `NONE` simply means no active network.
