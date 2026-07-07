# Architecture

How the Context-Aware AI Debugger works under the hood: the modules, the data
flow, the threading model, and the design decisions behind them.

---

## 1. The three components

```
┌───────────────────────────┐     ┌────────────────────────┐     ┌──────────────┐
│  Android host app          │     │  Flask backend         │     │  OpenAI      │
│  ┌──────────────────────┐  │     │                        │     │  (LLM)       │
│  │  :debugger-sdk       │  │     │  POST /reports  ───────┼────▶│  diagnosis   │
│  │  (com.aidebugger.sdk)│  │     │  POST /analyze  ───────┼────▶│              │
│  └──────────────────────┘  │     │                        │     └──────────────┘
│         :app (demo)        │     │  GET /, /reports/<id>, │
└───────────────────────────┘     │      /dashboard        │
            │                      │        │               │
            │  HTTP (Bearer key)   │        ▼               │
            └─────────────────────▶│    MongoDB  +  received/*.json
                                   └────────────────────────┘
                                            ▲
                                   Developer's browser (Basic auth)
```

1. **`:debugger-sdk`** — the reusable Android library. Everything the end user's
   device runs. Zero required third-party networking dependencies.
2. **`:app`** — a demo host application that integrates the SDK. Not part of the
   shipped product; it exists to exercise and demonstrate the SDK.
3. **`backend/`** — a Flask app that is *both* the report-ingest API (for the
   SDK) *and* the developer portal (for the human developer), plus the OpenAI
   integration that turns a report into a diagnosis.

---

## 2. SDK internal structure

The SDK is split into responsibility-focused sub-packages under
`com.aidebugger.sdk`:

```
com.aidebugger.sdk
│
├── DebuggerSDK.kt          ← the ONLY public entry point (a Kotlin object)
│
├── crash/
│   ├── CrashHandler.kt     ← wraps the default UncaughtExceptionHandler
│   └── CrashReport.kt      ← the report data model (crash + manual share it)
│
├── context/
│   └── ContextCollector.kt ← device-state snapshot (memory/battery/network/…)
│
├── report/
│   ├── ReportStore.kt      ← serialize + name a report JSON file on disk
│   ├── ManualReporter.kt   ← builds "MANUAL" reports (shake / programmatic)
│   └── ReportMetadata.kt   ← user id + tags snapshot
│
├── network/
│   ├── Transport.kt        ← HTTP POST interface + HttpURLConnection impl
│   ├── ReportUploader.kt   ← uploads pending files, deletes only on 2xx
│   ├── AnalysisClient.kt   ← POST /analyze, returns the response body
│   └── AnalysisResult.kt   ← Success(analysis) | Error(message)  [PUBLIC]
│
└── ui/
    ├── ShakeDetector.kt    ← accelerometer → shake gesture
    ├── ReportBottomSheet.kt← the Material report sheet
    └── ActivityTracker.kt  ← weak ref to the foreground Activity
```

**Public surface:** only `DebuggerSDK` (the facade) and `AnalysisResult` (the
result type of `DebuggerSDK.analyze`). Everything else is `internal` to the
module. `DebuggerSDK` orchestrates all the internal pieces; host apps never touch
them directly.

Each internal class is deliberately decoupled from `android.content.Context` by
receiving **injected providers** (`contextProvider`, `metadataProvider`,
`Transport`) instead of Android objects, which is what lets `CrashHandler`,
`ManualReporter` and `ReportUploader` be unit-tested on a plain JVM (see
`src/test/`).

---

## 3. The report lifecycle (data flow)

```
(1) Something happens
    ├─ Uncaught exception ──▶ CrashHandler.uncaughtException()
    └─ User shakes device  ──▶ ShakeDetector ──▶ ReportBottomSheet ──▶ ManualReporter
                                                       │
(2) Build a CrashReport                                │
    exception fields OR userDescription                │
    + ContextCollector snapshot (memory, battery,      │
      network, device, app, currentScreen, logcat)     │
    + ReportMetadata (userId + tags)                    │
                                                       ▼
(3) ReportStore.save() ──▶  filesDir/ai_debugger/pending/{crash|manual}_<id>.json
                                                       │
(4) On the NEXT app launch (or DebuggerSDK.uploadPendingReports()):
    DebuggerSDK.init() ──▶ processPendingReports() ──▶ ReportUploader.uploadAll()
                                                       │
(5) ReportUploader POSTs each file to /reports         │
    ├─ HTTP 2xx ──▶ delete the local file (done)       │
    └─ anything else ──▶ keep the file, retry next launch
                                                       ▼
(6) Backend /reports: store record + auto-analyze in a background thread
    record = { report, received_at, analysis, analysis_error }
    ├─ write received/<TYPE>_<id>.json
    ├─ db.upsert_report()  (MongoDB)
    └─ analyzer.analyze_report() ──▶ OpenAI ──▶ db.set_analysis()
                                                       ▼
(7) Developer opens the portal (GET /) ──▶ reads MongoDB ──▶ sees report + diagnosis
```

### The shake "instant answer" branch

When the user shakes and submits, in addition to saving the report (steps 2–3),
`DebuggerSDK.analyze()` builds the *same* report shape and POSTs it **directly**
to `/analyze` (not `/reports`). That call is synchronous on the server, returns
the diagnosis in the HTTP response body, and the SDK shows it in a dialog. This
branch writes nothing to disk — it is purely for the on-screen answer.

---

## 4. Threading model

| Work | Thread | Why |
| --- | --- | --- |
| Crash report write | The crashing thread (synchronous) | The process is dying — it's the only chance to persist |
| Manual report write | A background thread | Context collection reads logcat (can take ~1–2 s) |
| Logcat read | A helper thread joined with a timeout | A stuck logcat must never hang the (possibly dying) process |
| Upload pass | A background thread, guarded by an `AtomicBoolean` | Network must never block `init()` (main thread) |
| `analyze()` network call | A background thread; result posted to the main thread | Callback can update UI directly |
| Shake detection | Main thread (the listener's registration thread) | `onShake` may touch the UI |
| Backend auto-analysis | A Python `threading.Thread` (daemon) | `/reports` returns 200 immediately; diagnosis fills in a moment later |

---

## 5. Storage

- **On device:** one JSON file per report in `filesDir/ai_debugger/pending/`.
  Files are the source of truth until confirmed uploaded; they survive process
  death, which is how "retry on next launch" works.
- **On the server, files:** one JSON *record* per report under `backend/received/`
  — the report wrapped with `{ received_at, analysis, analysis_error }`. Handy
  for inspection.
- **On the server, database:** MongoDB (`ai_debugger.reports`). Documents suit
  the nested JSON reports (no flattening). The portal reads from here. If Mongo
  is down the API still stores reports (to `received/`) and the portal shows a
  banner — graceful degradation.

---

## 6. Key design decisions

| Decision | Rationale |
| --- | --- |
| Crash handler **wraps**, never replaces, the default handler | The app must still crash and terminate normally; the SDK must never make a crash worse. The whole reporting body is `try/catch`-guarded. |
| **Save locally, upload later** | Networking during a crash is unreliable. Fast local save + upload-on-next-launch guarantees no report is lost. |
| **Delete only on HTTP 2xx** | Any other outcome keeps the file for retry, so a flaky network never drops a report. |
| **Zero-dependency `HttpURLConnection`** behind a `Transport` interface | Forces no networking library (OkHttp/Retrofit) onto host apps; still swappable and unit-testable. |
| **OpenAI key stays server-side** | An API-embedded LLM key could be extracted from the APK. The device only ever holds the app→backend API key. |
| **Injected providers** instead of `Context` | Lets the safety-critical classes run as plain JVM unit tests. |
| **MongoDB** for the portal | Reports are JSON documents; a document store is the natural fit and needs no schema/migrations. |

---

## 7. Where to go next

- The exact functions behind each box: [API Reference](api-reference/README.md).
- The exact bytes of a report: [Report Schema](report-schema.md).
- The keys and logins in the diagram: [Authentication](authentication.md).
