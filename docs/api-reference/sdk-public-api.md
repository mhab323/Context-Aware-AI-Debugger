# SDK Public API — `DebuggerSDK`

`object DebuggerSDK` — package `com.aidebugger.sdk` · **public**

The single entry point host apps interact with. A Kotlin `object` (singleton). It
orchestrates every internal piece; host apps never touch the internals directly.
Source:
[`DebuggerSDK.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/DebuggerSDK.kt).

The only other public type is [`AnalysisResult`](sdk-network.md#analysisresult),
the result of `analyze`.

---

## Public functions

### `init(context, apiKey, uploadUrl = null, analyzeUrl = null)`

Initializes the SDK. **Call once, early, from `Application.onCreate()`.**
Idempotent — extra calls are logged and ignored (`@Synchronized`).

It: stores the app context and API key; resolves the host `appVersion`; creates
the `ContextCollector`, `ReportStore`, and `ShakeDetector`; registers
`ActivityLifecycleCallbacks` to track the foreground Activity and drive the shake
listener; **wraps** (does not replace) the default `UncaughtExceptionHandler` with
a `CrashHandler`; then scans the pending directory and uploads any reports left by
previous runs.

| Param | Type | Description |
| --- | --- | --- |
| `context` | `Context` | Any context; `applicationContext` is used. |
| `apiKey` | `String` | Sent as `Authorization: Bearer <apiKey>`. Must match a backend `API_KEYS` value. |
| `uploadUrl` | `String?` | `/reports` endpoint. **Null → reports are saved and logged but not uploaded.** |
| `analyzeUrl` | `String?` | `/analyze` endpoint. Null → `analyze` returns an error instead of calling out. |

Returns `Unit`. Never throws into the caller.

---

### `analyze(question, onResult)`

Sends `question` plus a **fresh** device-state snapshot to the backend `/analyze`
endpoint and delivers the LLM's diagnosis to `onResult` **on the main thread**, so
the callback may update UI directly.

On-demand and independent of the upload pipeline — **nothing is written to disk.**
The network call runs on a background thread (60 s read timeout for the LLM
round-trip).

| Param | Type | Description |
| --- | --- | --- |
| `question` | `String` | The user's question / problem description. |
| `onResult` | `(AnalysisResult) -> Unit` | Receives `Success(analysis)` or `Error(message)` on the main thread. |

Delivers `AnalysisResult.Error` if no `analyzeUrl` was configured in `init`, or if
the SDK isn't initialized.

---

### `showReportDialog()`

Opens the report BottomSheet on the current foreground Activity. Called
automatically on a shake, and exposed so host apps can wire it to a "Send
feedback" menu item. On **Send** it both saves a MANUAL report *and* calls
`analyze` to show the AI's answer (the shake-to-ask-the-AI flow).

No-op if the SDK isn't initialized, nothing is in the foreground, or a sheet is
already showing.

Returns `Unit`.

---

### `logTag(key, value)`

Attaches a custom key/value tag to **every future** report (crash or manual).
Tags accumulate; calling again with the same key overwrites that key. **Thread-safe**
(backed by a `ConcurrentHashMap`).

| Param | Type | Description |
| --- | --- | --- |
| `key` | `String` | Tag name. |
| `value` | `String` | Tag value. |

---

### `setUserData(userId)`

Associates future reports with a user identifier (e.g. the signed-in user).
Replaces any previously set id. **Thread-safe** (`@Volatile`).

| Param | Type | Description |
| --- | --- | --- |
| `userId` | `String` | Identifier stored in each report's `userId` field. |

---

### `showReportDialog()` vs `analyze()` — which to use

- `showReportDialog()` — full flow: shows UI, saves a report *and* shows the AI
  answer. Use for a "Report a problem" affordance.
- `analyze(question) { }` — no UI, no disk write; you supply the question and
  handle the result. Use to build your own experience on top.

---

### `uploadPendingReports()`

Flushes pending reports to the backend **now**, instead of waiting for the next
launch (e.g. from a debug button). Runs on a background thread. Overlapping passes
are guarded by an `AtomicBoolean`, so this is safe to call alongside the automatic
launch-time pass. No-op if no `uploadUrl` was configured.

Returns `Unit`.

---

### `disableShake()`

Turns off the shake-to-report gesture for the rest of the process: unregisters the
accelerometer listener and prevents it from re-registering on the next Activity
resume. The host app can still open the sheet via `showReportDialog()`.
`@Synchronized`.

Returns `Unit`.

---

### `pendingReportCount(): Int`

Returns the number of report files saved by previous runs that are still waiting
to be uploaded — useful for a status/debug screen. Returns `0` before `init`.

---

## Private helpers (internal behaviour, for reference)

These are `private` to `DebuggerSDK`; listed so the orchestration is fully
documented.

| Function | What it does |
| --- | --- |
| `currentMetadata()` | Builds an immutable `ReportMetadata` snapshot (userId + a copy of tags) at report time. |
| `analyzeAndShow(question)` | Shows a progress dialog, calls `analyze`, then shows the result in an `AlertDialog`. Re-fetches the foreground Activity after the call (it may have changed). No-op without `analyzeUrl`. |
| `reportManually(description)` | Builds and saves a MANUAL report on a background thread (context collection reads logcat). |
| `collectCrashContext()` | Produces the device-state `JsonObject` embedded in reports: `ContextCollector.collectDeviceState()` + up to 100 logcat lines. Bridges org.json → Gson. |
| `trackForegroundActivity(app)` | Registers `ActivityLifecycleCallbacks` that keep `ActivityTracker.current` pointing at the resumed Activity and register/unregister the shake listener on resume/pause. |
| `registerShake()` / `unregisterShake()` | Register/unregister the accelerometer listener at `SENSOR_DELAY_GAME` (~50 Hz). `registerShake` is a no-op if shake is disabled or the device has no accelerometer. |
| `processPendingReports(dir)` | Next-launch pickup: logs a one-line summary of every pending report, then hands them all to `uploadPending`. |
| `uploadPending(files)` | Runs a `ReportUploader` pass on a background thread; guarded so the launch pass and an on-demand flush can't POST the same files twice. No-op if no `uploadUrl`. |
