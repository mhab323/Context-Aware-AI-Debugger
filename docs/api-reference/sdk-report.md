# SDK Reference — `report/`

Package `com.aidebugger.sdk.report`. Building, serializing, and naming reports on
disk, plus the metadata model.

---

## `ReportStore`

`internal class ReportStore(pendingDir: File)` · **internal**

Single source of truth for how a `CrashReport` is serialized and named on disk,
shared by the crash and manual paths so both produce an identical JSON schema.
Source:
[`ReportStore.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/report/ReportStore.kt).

### Functions

#### `save(report: CrashReport, prefix: String)`
Creates `pendingDir` if needed and writes the report as
`"${prefix}_${report.id}.json"`. Uses Gson with `setPrettyPrinting()` and
**`serializeNulls()`** — the latter keeps the exception fields present (as `null`)
in manual reports, so the schema is stable across both flavours.

| Param | Type | Description |
| --- | --- | --- |
| `report` | `CrashReport` | The report to persist. |
| `prefix` | `String` | `"crash"` or `"manual"` — only distinguishes the two on disk; the pending scan picks up every `*.json` regardless. |

---

## `ManualReporter`

`internal class ManualReporter(store, appVersion, contextProvider, metadataProvider)` · **internal**

Builds and persists user-initiated (`"MANUAL"`) reports — the shake-to-report
counterpart of `CrashHandler`. No exception, so the exception fields are `null`
and `userDescription` carries what the user typed. Like `CrashHandler` it takes
injected providers, so it is JVM-testable. Context collection reads logcat, so
callers should run `report` off the main thread. Source:
[`ManualReporter.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/report/ManualReporter.kt).

### Constructor

| Param | Type | Description |
| --- | --- | --- |
| `store` | `ReportStore` | Where the report is saved. |
| `appVersion` | `String` | Stamped into the report. |
| `contextProvider` | `() -> JsonObject` | Device-state snapshot. Default: empty. |
| `metadataProvider` | `() -> ReportMetadata` | userId + tags. Default: empty. |

### Functions

#### `report(description)`
Builds a MANUAL report and persists it via `store.save(build(description), "manual")`.

#### `build(description): CrashReport`
Builds a MANUAL report **without** persisting it. Calls `contextProvider()` and
`metadataProvider()` each under its own `try/catch` (same guard as the crash
path). Used both by `report` above and by `DebuggerSDK.analyze`, which sends the
built report straight to `/analyze` instead of saving it.

| Param | Type | Description |
| --- | --- | --- |
| `description` | `String` | The user's problem description / question. |

Returns a `CrashReport` with `triggerType = "MANUAL"`.

---

## `ReportMetadata`

`data class ReportMetadata(userId: String? = null, tags: Map<String, String> = emptyMap())` · **public**

Immutable snapshot of host-app metadata attached to a report: the user id from
`setUserData` and the accumulated tags from `logTag`. Passed to the reporters via
an injected provider (mirroring the context provider) so they stay decoupled from
`Context` and unit-testable. Captured at report time so later changes don't
mutate an in-flight report. Source:
[`ReportMetadata.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/report/ReportMetadata.kt).

| Property | Type | Description |
| --- | --- | --- |
| `userId` | `String?` | From `DebuggerSDK.setUserData`. |
| `tags` | `Map<String, String>` | From `DebuggerSDK.logTag`. |
