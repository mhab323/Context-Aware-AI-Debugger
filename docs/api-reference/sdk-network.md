# SDK Reference — `network/`

Package `com.aidebugger.sdk.network`. Everything that leaves the device: the
upload pipeline and the analysis call.

---

## `Transport` (interface)

`internal interface Transport` · **internal**

The single HTTP operation the upload pipeline needs: POST one report's JSON to a
URL and return the status code. Behind an interface so `ReportUploader` is
JVM-testable with a fake transport, and OkHttp/Retrofit could replace the default
in one class. Source:
[`Transport.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/network/Transport.kt).

#### `post(url, apiKey, jsonBody): Int`
POSTs `jsonBody` to `url`, authenticating with `apiKey`.

| Param | Type | Description |
| --- | --- | --- |
| `url` | `String` | Destination endpoint. |
| `apiKey` | `String` | Sent as `Authorization: Bearer <apiKey>`. |
| `jsonBody` | `String` | The report JSON. |

**Returns** the HTTP status code (e.g. 200, 401, 500). **Throws** `IOException` if
the server can't be reached (offline, DNS, timeout) — callers treat that as "keep
the report and retry".

---

## `HttpUrlConnectionTransport`

`internal class HttpUrlConnectionTransport(connectTimeoutMs = 10_000, readTimeoutMs = 15_000)` · **internal**

Zero-dependency `Transport` built on the JDK's `HttpURLConnection`, so the SDK
forces no networking library onto host apps. Both timeouts prevent a hung backend
from blocking the uploader's background thread.

#### `post(url, apiKey, jsonBody): Int`
Opens the connection, sets method `POST`, both timeouts, and the `Content-Type`,
`Accept`, and `Authorization: Bearer` headers; writes the body; reads
`responseCode` (which returns the code even for ≥ 400 — only reading the input
stream would throw); disconnects in a `finally`.

---

## `ReportUploader`

`internal class ReportUploader(uploadUrl, apiKey, transport, log)` · **internal**

Delivers pending reports to the backend and cleans up after itself. The
safety-critical contract of the whole pipeline: **a report file is deleted only
after the server confirms it with an HTTP 2xx.** Any other outcome (5xx, 4xx,
offline) leaves the file for the next launch, so no report is lost. Source:
[`ReportUploader.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/network/ReportUploader.kt).

### Constructor

| Param | Type | Description |
| --- | --- | --- |
| `uploadUrl` | `String` | `/reports` endpoint. |
| `apiKey` | `String` | App→backend key. |
| `transport` | `Transport` | Defaults to `HttpUrlConnectionTransport()`; a fake is injected in tests. |
| `log` | `(String, Throwable?) -> Unit` | Log sink (not `android.util.Log`, so it runs as a JVM test). |

### Functions

#### `uploadAll(files): Result`
Uploads every file, tallying `uploaded` (deleted on 2xx) and `kept` (left to
retry). Returns a `Result(uploaded, kept)`.

#### `uploadOne(file): Boolean` *(private)*
Reads the file, POSTs it via `transport`. On 2xx deletes the file (logging a note
if the delete fails — the backend should de-dup by id) and returns `true`. On any
non-2xx or a thrown exception, keeps the file and returns `false`. One failed
upload never throws out of the pass.

### `ReportUploader.Result`
`data class Result(uploaded: Int, kept: Int)` — how one pass turned out.

---

## `AnalysisClient`

`internal class AnalysisClient(analyzeUrl, apiKey, connectTimeoutMs = 10_000, readTimeoutMs = 60_000)` · **internal**

POSTs a report to `/analyze` and returns the LLM's analysis text. Kept separate
from `Transport`/`ReportUploader` because analysis needs the response **body** and
a much longer read timeout for the server-side LLM round-trip. Source:
[`AnalysisClient.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/network/AnalysisClient.kt).

### Functions

#### `analyze(reportJson): AnalysisResult`
POSTs `reportJson`. On 2xx reads the body and parses it; on non-2xx reads the
error stream and surfaces the backend's `error` message; on any exception (usually
offline/timeout) returns an `Error` — **never throws**. Disconnects in a `finally`.

#### `parseAnalysis(body): AnalysisResult` *(private)*
Pulls the `analysis` field out of a `{ "analysis": "...", ... }` body; `Success`
if non-blank, otherwise `Error`.

#### `extractError(errBody): String` *(private)*
Pulls the `error` field out of the backend's `{ "error": "..." }` failure body,
falling back to the raw body.

---

## `AnalysisResult`

`sealed class AnalysisResult` · **public**

The outcome of `DebuggerSDK.analyze`, delivered on the main thread so callers can
update UI directly. Source:
[`AnalysisResult.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/network/AnalysisResult.kt).

| Variant | Payload | Meaning |
| --- | --- | --- |
| `Success` | `analysis: String` | The backend returned a diagnosis. |
| `Error` | `message: String` | No URL configured, backend unreachable, or a server error. Safe to show a developer. |

```kotlin
DebuggerSDK.analyze("Checkout freezes") { result ->
    when (result) {
        is AnalysisResult.Success -> show(result.analysis)
        is AnalysisResult.Error   -> show("Failed: ${result.message}")
    }
}
```
