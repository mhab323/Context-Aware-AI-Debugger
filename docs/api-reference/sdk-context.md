# SDK Reference — `context/` + `ActivityTracker`

Device-state collection and foreground-Activity tracking.

---

## `ContextCollector`

`class ContextCollector(context: Context)` · package `com.aidebugger.sdk.context` · **public**

Collects a snapshot of device state at a point in time — embedded in reports and
available on demand. **Every collector runs in its own `try/catch`** so one
failing source reports `"unavailable"` instead of losing the whole snapshot.
Source:
[`ContextCollector.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/context/ContextCollector.kt).

### Functions

#### `collectDeviceState(): JSONObject`
Assembles the full snapshot: `memory`, `battery`, `network`, `device`, `app`, and
`currentScreen`. Cheap, synchronous, and permission-free apart from
`ACCESS_NETWORK_STATE` (declared in the SDK manifest). Returns an `org.json.JSONObject`.

#### `readLogcat(maxLines = 200): String`
Dumps the most recent `maxLines` of logcat as one string (`logcat -d` exits after
dumping). The stream is read on a **helper thread joined with a 2 s timeout**, so
a stuck logcat can never block the (possibly dying) caller; the process is killed
if the read overruns. Returns `""` on any failure. On modern Android only the host
app's own logs are visible.

| Param | Type | Description |
| --- | --- | --- |
| `maxLines` | `Int` | Number of recent lines to capture (crash path uses 100). |

### Private collectors

Each returns either its data or `"unavailable"` via `runSection`.

| Function | Returns |
| --- | --- |
| `collectMemoryInfo()` | `availMem`, `totalMem`, `lowMemory` (from `ActivityManager.MemoryInfo`) and `appUsedMem` (from `Runtime`). |
| `collectBatteryInfo()` | `level` (%) and `isCharging`, read from the sticky `ACTION_BATTERY_CHANGED` broadcast (null receiver → no registration, no permission). |
| `collectNetworkType()` | `"WIFI"` / `"CELLULAR"` / `"NONE"` from `ConnectivityManager` capabilities. |
| `collectDeviceInfo()` | `model`, `manufacturer`, `sdkInt`, `osVersion` from `Build`. |
| `collectAppInfo()` | `packageName` and `versionName` from `PackageManager`. |
| `collectCurrentScreen()` | Simple class name of `ActivityTracker.current`, or `"unavailable"`. |
| `runSection(name, block)` | Runs one section; on exception logs under `AIDebugger` and returns `"unavailable"`. The isolation boundary that makes collection partial-failure-safe. |

---

## `ActivityTracker`

`internal object ActivityTracker` · package `com.aidebugger.sdk.ui` · **internal**

Holds a `WeakReference` to the current foreground Activity, updated from the
`ActivityLifecycleCallbacks` that `DebuggerSDK.init` registers. A weak reference so
the SDK never leaks an Activity. Read by `ContextCollector.collectCurrentScreen`
(to name the screen) and by `DebuggerSDK` (to host dialogs). Source:
[`ActivityTracker.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/ui/ActivityTracker.kt).

| Property | Type | Description |
| --- | --- | --- |
| `current` | `WeakReference<Activity>?` | The resumed Activity, or `null`. `@Volatile`. |

> `ActivityTracker` physically lives in the `ui/` package (it deals with
> Activities/UI), but is consumed by `context/` — a small deliberate cross-package
> dependency.
