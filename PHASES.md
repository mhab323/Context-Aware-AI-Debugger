# Context-Aware AI Debugger — Development Phases

This document tracks what the SDK does today and what's planned. Status legend:
**✅ Done** · **🔜 Next** · **📋 Planned**

The SDK lives in the `:debugger-sdk` module (`com.aidebugger.sdk`); `:app` is a
demo host application that integrates it.

## Where we stand

| Phase | What it delivers | Status |
| --- | --- | --- |
| Foundation (Days 1–3) | Crash catching + on-device report storage + next-launch pickup | ✅ Done |
| Day 4 | Context collection (memory, battery, network, device, screen, logcat) | ✅ Done |
| Day 5 | Shake-to-report + BottomSheet UI + manual reports | ✅ Done |
| Phase A | Report enrichment — `logTag` / `setUserData` metadata | ✅ Done |
| Phase B | Upload pipeline — POST reports to a backend, delete only on 2xx | ✅ Done |
| **Phase C** | **LLM analysis — backend `/analyze` + auto-analysis of every upload (crashes included) + shake-to-ask-the-AI** | ✅ **Done** |
| **Phase D** | **Developer portal — Flask+Jinja+Tailwind, MongoDB, browse reports + AI diagnoses** | ✅ **Done** |
| Later | De-dup similar crashes, HTTPS/auth, search/filter, deploy | 📋 Planned |

Details for each phase follow below.

---

## ✅ Foundation (Days 1–3) — Crash capture & delivery skeleton

The core safety-critical path.

- **Public entry point** — `DebuggerSDK.init(context, apiKey)` stores the
  application context + API key and installs everything below.
- **Crash catching** — `CrashHandler` *wraps* (does not replace) the process
  default `UncaughtExceptionHandler`. On an uncaught exception it synchronously
  writes a JSON report to `filesDir/ai_debugger/pending/`, then delegates to the
  original handler so the app still terminates normally. The whole body is
  `try/catch`-guarded: **the SDK must never make a crash worse.**
- **Next-launch pickup** — `init()` scans the pending directory and logs every
  report saved by a previous run, then uploads them (see Phase B).

**Key files:** `DebuggerSDK.kt`, `CrashHandler.kt`, `CrashReport.kt`, `ReportStore.kt`

---

## ✅ Day 4 — Context collection

Every report embeds a snapshot of device state at the moment it was created.

- `ContextCollector.collectDeviceState()` — memory (system + app heap), battery
  level & charging, active network type (WIFI/CELLULAR/NONE), device/OS info,
  host app info, and the current foreground screen.
- `ContextCollector.readLogcat()` — recent logcat lines, read on a helper thread
  with a timeout so a stuck logcat can never hang the (possibly dying) process.
- Each collector is isolated in its own `try/catch`; a failing source degrades
  to `"unavailable"` instead of losing the whole snapshot.

**Key files:** `ContextCollector.kt`

---

## ✅ Day 5 — Shake-to-report + BottomSheet UI

User-initiated ("MANUAL") reports, in addition to automatic crash reports.

- **Shake detection** — `ShakeDetector` listens to the accelerometer
  (`SENSOR_DELAY_GAME`, ~50 Hz) and fires on a deliberate shake (g-force
  threshold with a 1 s debounce). Registered on Activity resume / unregistered
  on pause to protect the battery.
- **Report UI** — `ReportBottomSheet` shows a Material `BottomSheetDialog` with
  a description field and Send / Cancel. Fully guarded so the UI can never crash
  the host app.
- **Manual report** — `ManualReporter` writes a `triggerType:"MANUAL"` report
  (user description + the same device context as crashes) off the main thread.
- `DebuggerSDK.showReportDialog()` opens the same sheet programmatically (e.g.
  from a "Send feedback" menu item); `disableShake()` turns the gesture off.

**Key files:** `ShakeDetector.kt`, `ReportBottomSheet.kt`, `ManualReporter.kt`

---

## ✅ Phase A — Report enrichment (metadata)

Host apps can attach their own context to every report.

- `DebuggerSDK.logTag(key, value)` — accumulates key/value tags (same key
  overwrites); thread-safe.
- `DebuggerSDK.setUserData(userId)` — associates reports with a user id.
- Both flavours (crash + manual) capture an immutable `ReportMetadata` snapshot
  at report time, under the same guard as context collection.

**Key files:** `ReportMetadata.kt`, plus additions to `DebuggerSDK.kt`,
`CrashHandler.kt`, `ManualReporter.kt`, `CrashReport.kt`

---

## ✅ Phase B — Upload pipeline (the headline feature)

Pending reports now leave the device. This is where the `apiKey` stored since
day 1 finally gets used.

- **`Transport`** — a tiny interface over a single HTTP POST, with a
  zero-dependency `HttpUrlConnectionTransport` (connect + read timeouts so a hung
  backend can't block us). The interface keeps the upload logic JVM-unit-testable
  and makes a later swap to OkHttp/Retrofit a one-class change.
- **`ReportUploader`** — POSTs each pending report (`Authorization: Bearer
  <apiKey>`, `Content-Type: application/json`) and **deletes a file only on a
  confirmed 2xx**. Anything else (5xx, 4xx, or no response at all) leaves the
  file on disk for the next launch — no report is ever lost
  (retry-on-next-launch). Reports carry a stable `id` so the backend can
  de-duplicate one that gets re-sent.
- **Wired into `init()`** — `processPendingReports()` logs each pending report
  (as before) then uploads them all on a background thread (network must never
  block the main thread). Overlapping passes are guarded with an `AtomicBoolean`.
- **Configurable endpoint** — `init(context, apiKey, uploadUrl)`. When
  `uploadUrl` is null the SDK keeps the previous "save and log" behaviour.
  `DebuggerSDK.uploadPendingReports()` flushes on demand (the demo wires it to an
  "Upload pending now" button).
- **Backend stub** — a local test server that accepts `POST /reports` and stores
  each one under `backend/received/`, so the whole pipeline is testable
  end-to-end. (Now a Flask app — see Phase C, which replaced the original Node
  stub.)

Decisions taken: **HttpURLConnection** behind a `Transport` interface (no
networking deps forced on host apps); **upload on next launch, background
thread** (WorkManager deferred to "Later"); **configurable URL + local Node
stub**.

**Key files:** `Transport.kt`, `ReportUploader.kt`, additions to
`DebuggerSDK.kt`, `ReportUploaderTest.kt`, `backend/`

---

## ✅ Phase C — LLM analysis backend (find the bug)

The backend now sends a report to an LLM and returns its diagnosis. This is
where a report's user question + device state + logcat turn into an answer.

- **Flask backend** — `backend/app.py` replaces the earlier Node stub. It keeps
  `POST /reports` (the Phase B upload pipeline) and adds `POST /analyze`.
- **`POST /analyze`** — takes a report (the same JSON the SDK uploads), builds a
  prompt from whatever fields are present (user description, exception + stack
  trace, device context, recent logcat), sends it to the **OpenAI** Chat
  Completions API, and returns `{ analysis, model, usage }`. On-demand: reports
  are still stored as before; analysis runs only when `/analyze` is called.
- **Key stays server-side** — the OpenAI key is read from `OPENAI_API_KEY` on the
  server and never leaves it, so it is never shipped inside the Android app where
  it could be extracted from the APK. Model configurable via `OPENAI_MODEL`
  (defaults to `gpt-4o`).
- **Prompt** — `analyzer.py` asks the model for a root cause, the specific
  stack-trace frame / log line as evidence, and a concrete fix.
- **Auto-analysis on upload** — `POST /reports` stores each report as a *record*
  (`{ report, received_at, analysis, analysis_error }`) and analyzes it on a
  background thread, so **crash reports get diagnosed too** (they upload on the
  next launch) and every record is portal-ready. Toggle with `ANALYZE_ON_UPLOAD`.

**App side (closes the loop):**

- **`DebuggerSDK.analyze(question) { result }`** — builds a MANUAL-shaped report
  (the question + a fresh device/logcat snapshot + metadata), POSTs it to
  `analyzeUrl`, and delivers an `AnalysisResult` (`Success(analysis)` /
  `Error(message)`) **on the main thread**. Nothing is written to disk. Runs the
  network call on a background thread; a longer read timeout (60 s) covers the
  LLM round-trip.
- **`AnalysisClient`** — the response-body counterpart of `Transport`
  (upload only needs the status code; analysis needs the body).
- **`init(..., analyzeUrl = ...)`** — new optional endpoint. The demo derives
  both URLs automatically via `BackendConfig` (emulator → `10.0.2.2`, device →
  a configured LAN IP), so no manual editing is needed on the emulator.
- **Shake-to-ask-the-AI (only trigger)** — the shake report sheet's **Send**
  saves the report *and* calls `analyze()`, showing the diagnosis in a dialog.
  The demo's explicit "Ask AI" / "Report a bug" buttons were removed in favour of
  the shake-only flow; the crash-test and "Upload pending" buttons remain.

Decisions taken: **OpenAI** (user has a key) via the official `openai` SDK;
**Flask** replacing the Node stub; key stays **server-side**; **auto-analyze on
upload** for the portal, plus **synchronous `/analyze`** for the shake flow's
instant answer.

**Key files:** `backend/app.py`, `backend/analyzer.py`,
`backend/requirements.txt`, `AnalysisClient.kt`, `AnalysisResult.kt`, additions
to `DebuggerSDK.kt`, `ManualReporter.kt`, and the demo (`MainActivity.kt`,
`DemoApplication.kt`, `BackendConfig.kt`).

---

## ✅ Phase D — Developer portal

A web portal for the **developer** (the SDK's client — not an end user) to browse
every report and its AI diagnosis.

- **Stack** — Flask + Jinja server-rendered pages, Tailwind (CDN), **MongoDB**
  (documents suit the JSON reports). No build step.
- **`GET /`** — table of all reports (type badge, summary, screen, received time,
  diagnosis status), newest first.
- **`GET /reports/<id>`** — the full report with **every JSON field** surfaced
  (exception + stack trace, device/memory/battery/network, current screen,
  logcat, tags, user id, raw JSON) next to the LLM's root-cause / evidence / fix.
- **Storage** — `db.py` mirrors each uploaded report into MongoDB (the JSON files
  under `received/` remain for inspection). Auto-analysis fills the diagnosis in
  the same document a moment later. Graceful degradation: if Mongo is down, the
  API still stores reports and the portal shows a clear banner.

**Key files:** `backend/db.py`, `backend/templates/{base,index,detail}.html`,
portal routes + Mongo wiring in `backend/app.py`.

---

## 📋 Later — beyond the portal

- Group similar crashes / de-duplicate before analysis to save tokens.
- HTTPS / auth on the backend; move off the Flask dev server for anything real.
- A real database instead of one JSON file per report.
- **WorkManager-based upload** — retry with exponential backoff and survive
  process death, instead of the current upload-on-next-launch pass.
- **Non-retryable 4xx handling** — drop (or quarantine) a report the server
  permanently rejects so a "poison" report doesn't retry forever.
- **HTTPS / certificate pinning** for the upload endpoint (the stub is plain
  HTTP for local testing only).
- ANR / non-fatal exception reporting.
- Sampling / rate-limiting and a configurable retention policy.
- Publish the SDK as a versioned `.aar` (Maven) for external consumers.

---

## Report schema (current)

One JSON file per report in `filesDir/ai_debugger/pending/`
(`crash_<id>.json` or `manual_<id>.json`). Exception fields are populated for
crashes and `null` for manual reports; `userDescription` is the reverse.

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
