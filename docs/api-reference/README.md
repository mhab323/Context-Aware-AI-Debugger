# API Reference

Exhaustive reference for **every** class, function, and endpoint in the project.
Organized by module so each file maps to one package or backend concern, and each
function is documented with its signature, what it does, parameters, and return
value.

> This is the "what does each function do" reference. The inline explanation that
> used to live in code comments now lives here, one section per function.

---

## SDK (`com.aidebugger.sdk`)

| File | Covers | Package |
| --- | --- | --- |
| [sdk-public-api.md](sdk-public-api.md) | `DebuggerSDK` (every public method) — the only API host apps call | root |
| [sdk-crash.md](sdk-crash.md) | `CrashHandler`, `CrashReport` | `crash/` |
| [sdk-context.md](sdk-context.md) | `ContextCollector`, `ActivityTracker` | `context/`, `ui/` |
| [sdk-report.md](sdk-report.md) | `ReportStore`, `ManualReporter`, `ReportMetadata` | `report/` |
| [sdk-network.md](sdk-network.md) | `Transport`, `HttpUrlConnectionTransport`, `ReportUploader`, `AnalysisClient`, `AnalysisResult` | `network/` |
| [sdk-ui.md](sdk-ui.md) | `ShakeDetector`, `ReportBottomSheet` | `ui/` |

## Backend (`backend/`)

| File | Covers |
| --- | --- |
| [backend-http-api.md](backend-http-api.md) | Every HTTP endpoint: `/reports`, `/analyze`, `/`, `/reports/<id>`, `/dashboard` |
| [backend-modules.md](backend-modules.md) | Every Python function in `app.py`, `analyzer.py`, `auth.py`, `db.py` |

---

## Visibility legend

- **public** — part of the SDK's API; host apps may call it. Only `DebuggerSDK`
  and `AnalysisResult` are public.
- **internal** — visible only inside the `:debugger-sdk` module.
- **private** — visible only inside its own class/file.
