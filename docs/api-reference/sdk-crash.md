# SDK Reference — `crash/`

Package `com.aidebugger.sdk.crash`. The automatic crash-capture path and the
shared report data model.

---

## `CrashHandler`

`class CrashHandler(...) : Thread.UncaughtExceptionHandler` · **public**

Wraps the process-wide default `UncaughtExceptionHandler`. On an uncaught
exception it synchronously writes a JSON crash report, then delegates to the
original handler so the app still terminates normally. Depends only on `File` and
injectable providers (not `Context`), so it is unit-tested on the JVM.
Source:
[`CrashHandler.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/crash/CrashHandler.kt).

### Constructor

| Param | Type | Description |
| --- | --- | --- |
| `pendingDir` | `File` | Directory where report JSON files are written. |
| `appVersion` | `String` | Host app version stamped into the report. |
| `defaultHandler` | `Thread.UncaughtExceptionHandler?` | The handler this one wraps; invoked after saving. |
| `contextProvider` | `() -> JsonObject` | Supplies the device-state snapshot. Default: empty. |
| `metadataProvider` | `() -> ReportMetadata` | Supplies userId + tags. Default: empty. |

### Functions

#### `uncaughtException(thread, throwable)`
The `UncaughtExceptionHandler` override. Wraps `saveReport(buildReport(...))` in a
`try/catch` that **swallows any error** — an SDK must never make a crash worse —
and in a `finally` block always calls `defaultHandler.uncaughtException(...)` so
the normal crash teardown still happens.

#### `buildReport(thread, throwable): CrashReport` *(internal)*
Builds a `CrashReport` with `triggerType = "CRASH"`: prints the stack trace to a
string, calls `contextProvider()` and `metadataProvider()` — **each in its own
`try/catch`** so a failure there never costs the report — and fills the exception
fields from `throwable`. `userDescription` is `null`.

#### `saveReport(report)` *(private)*
Persists the report via `ReportStore.save(report, "crash")`. Synchronous on
purpose: the process is about to die, so it's the only chance to persist.

---

## `CrashReport`

`data class CrashReport(...)` · **public**

The single report model, persisted as one JSON file. Both flavours share this
shape, distinguished by `triggerType`. See the full field-by-field breakdown in
[Report Schema](../report-schema.md). Source:
[`CrashReport.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/crash/CrashReport.kt).

| Property | Type | Notes |
| --- | --- | --- |
| `id` | `String` | UUID; also the filename and de-dup key. |
| `timestamp` | `String` | ISO-8601. |
| `triggerType` | `String` | `"CRASH"` or `"MANUAL"`. |
| `exceptionType` | `String?` | CRASH only. |
| `exceptionMessage` | `String?` | CRASH only. |
| `stackTrace` | `String?` | CRASH only. |
| `threadName` | `String?` | CRASH only. |
| `appVersion` | `String` | Host app version. |
| `userId` | `String?` | From `setUserData`. |
| `tags` | `Map<String, String>` | From `logTag`. |
| `userDescription` | `String?` | MANUAL only. |
| `context` | `JsonObject` | Device-state snapshot. |

> **Naming note:** the class is called `CrashReport` for historical reasons but
> models *both* crash and manual reports — `triggerType` disambiguates.
