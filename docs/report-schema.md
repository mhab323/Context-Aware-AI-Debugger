# Report Schema

Every report — crash or manual — is the same JSON object. It is written to disk
by the SDK, uploaded verbatim to the backend, embedded in the OpenAI prompt, and
displayed in the portal. This is the canonical contract between all the pieces.

The data class is
[`CrashReport`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/crash/CrashReport.kt);
the device-state snapshot inside `context` is built by
[`ContextCollector`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/context/ContextCollector.kt).

---

## Full shape

```json
{
  "id": "uuid",
  "timestamp": "ISO-8601",
  "triggerType": "CRASH | MANUAL",
  "exceptionType": "java.lang.IllegalStateException | null",
  "exceptionMessage": "string | null",
  "stackTrace": "string | null",
  "threadName": "string | null",
  "appVersion": "1.0",
  "userId": "string | null",
  "tags": { "key": "value" },
  "userDescription": "string | null",
  "context": {
    "memory":  { "availMem": 0, "totalMem": 0, "lowMemory": false, "appUsedMem": 0 },
    "battery": { "level": 0, "isCharging": false },
    "network": "WIFI | CELLULAR | NONE",
    "device":  { "model": "", "manufacturer": "", "sdkInt": 26, "osVersion": "" },
    "app":     { "packageName": "", "versionName": "" },
    "currentScreen": "MainActivity",
    "logcat": "recent log lines"
  }
}
```

---

## Field reference

### Top level

| Field | Type | Set for | Description |
| --- | --- | --- | --- |
| `id` | string (UUID) | both | Stable unique id. Used as the filename and the MongoDB `_id`, so a re-uploaded report de-duplicates instead of doubling. |
| `timestamp` | string (ISO-8601) | both | When the report was created on the device. |
| `triggerType` | `"CRASH"` \| `"MANUAL"` | both | Which path produced it. Drives which fields are populated. |
| `exceptionType` | string \| null | CRASH | Fully-qualified exception class, e.g. `java.lang.NullPointerException`. `null` for manual reports. |
| `exceptionMessage` | string \| null | CRASH | The exception's message. |
| `stackTrace` | string \| null | CRASH | Full printed stack trace. |
| `threadName` | string \| null | CRASH | Name of the thread that threw. |
| `appVersion` | string | both | Host app `versionName` (or `"unknown"`). |
| `userId` | string \| null | both | From `DebuggerSDK.setUserData(...)`. |
| `tags` | object | both | From `DebuggerSDK.logTag(k, v)`. Empty object if none set. |
| `userDescription` | string \| null | MANUAL | What the user typed in the report sheet. `null` for crashes. |
| `context` | object | both | Device-state snapshot (below). Empty `{}` if collection failed. |

> **CRASH vs MANUAL are mirror images:** a crash has the exception fields set and
> `userDescription: null`; a manual report has `userDescription` set and the
> exception fields `null`. The schema always contains *all* keys
> (`serializeNulls` is on) so consumers can rely on them being present.

### `context.memory`

| Field | Type | Description |
| --- | --- | --- |
| `availMem` | long | System-wide available memory (bytes). |
| `totalMem` | long | Total device memory (bytes). |
| `lowMemory` | boolean | True if the system is under memory pressure. |
| `appUsedMem` | long | This app's used heap (`totalMemory − freeMemory`). |

### `context.battery`

| Field | Type | Description |
| --- | --- | --- |
| `level` | int \| null | Battery percentage 0–100 (`null` if unreadable). |
| `isCharging` | boolean | Charging or full. |

### `context.network`

String: `"WIFI"`, `"CELLULAR"`, or `"NONE"`.

### `context.device`

| Field | Type | Description |
| --- | --- | --- |
| `model` | string | `Build.MODEL`. |
| `manufacturer` | string | `Build.MANUFACTURER`. |
| `sdkInt` | int | `Build.VERSION.SDK_INT`. |
| `osVersion` | string | `Build.VERSION.RELEASE`, e.g. `"14"`. |

### `context.app`

| Field | Type | Description |
| --- | --- | --- |
| `packageName` | string | Host app package. Used by the backend to pick the first *in-app* stack frame. |
| `versionName` | string | Host app version. |

### `context.currentScreen`

String — the simple class name of the foreground Activity when the report was
created (e.g. `"CheckoutActivity"`), or `"unavailable"`.

### `context.logcat`

String — recent logcat lines (crash reports cap this at 100 lines; on-demand
collection defaults to 200). On modern Android only the host app's own logs are
visible.

---

## Graceful degradation

Any single field can fail to collect without losing the report:

- If **context collection** throws, `context` is `{}` and the report is still
  saved (see the "report is still saved when context collection throws" tests).
- If a **single section** (say battery) throws, only that section becomes
  `"unavailable"`; the rest of the snapshot is intact (`ContextCollector.runSection`).

---

## The server-side record

The backend wraps the report (it does not modify it) when storing:

```json
{
  "report":         { ...the object above... },
  "received_at":    "2026-...Z",
  "analysis": {
    "analysis":     "1. Root cause — ...\n2. Evidence — ...\n3. Fix — ...",
    "model":        "gpt-4o-...",
    "usage":        { "prompt_tokens": 210, "completion_tokens": 180, "total_tokens": 390 },
    "analyzed_at":  "2026-...Z"
  },
  "analysis_error": null
}
```

`analysis` is `null` until the background diagnosis finishes; `analysis_error`
holds the message if diagnosis failed instead.
