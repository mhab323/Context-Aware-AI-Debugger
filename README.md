# Context-Aware AI Debugger

An Android debugging SDK that captures crashes and user-reported problems,
enriches each one with a snapshot of device state, uploads them to a backend,
and uses an LLM to diagnose the root cause — surfaced in a developer web portal.

📖 **Documentation site:** https://mhab323.github.io/Context-Aware-AI-Debugger/

The project has three parts:

| Part | Path | What it is |
| --- | --- | --- |
| **SDK** | `debugger-sdk/` | Android library module (`com.aidebugger.sdk`). Crash catching, context collection, shake-to-report, metadata, and the upload/analyze pipeline. |
| **Demo app** | `app/` | A host application that integrates the SDK end-to-end (crash button, shake-to-ask-the-AI, upload-pending). |
| **Backend** | `backend/` | Flask + MongoDB service: receives reports, runs LLM analysis (OpenAI), and serves a developer portal. |

---

## Screenshots

**Developer portal (dashboard)**

![Portal dashboard](docs/assets/screenshots/portal-dashboard.png)

**Reports list**

![Reports list](docs/assets/screenshots/reports-list.png)

**Report + AI diagnosis**

![Report detail with the AI diagnosis](docs/assets/screenshots/report-detail.png)

## Demo

A report is captured on the device, uploaded, diagnosed by the LLM, and browsed
in the developer portal:

https://github.com/user-attachments/assets/afa996b5-f8f4-4836-aac6-7ded84c80ded

---

## Features

- **Automatic crash reporting** — installs an uncaught-exception handler that
  *wraps* (never replaces) the system default, so the app still crashes and
  reports normally. Designed to never make a crash worse.
- **Shake-to-report / ask-the-AI** — the user shakes the device to open a
  bug-report sheet; **Send** saves the report *and* asks the LLM, showing the
  diagnosis in a dialog.
- **Rich device context** — every report embeds memory, battery, network type,
  device/OS info, app info, the current screen, and recent logcat lines.
- **Metadata enrichment** — attach your own user id and key/value tags.
- **Upload pipeline** — reports are POSTed to a backend and deleted locally only
  after a confirmed `2xx`; anything else is retried on the next launch, so no
  report is lost.
- **LLM analysis** — the backend builds a prompt from the report and asks OpenAI
  for a root cause, the specific evidence (stack frame / log line), and a fix.
  The API key stays server-side and never ships inside the APK.
- **Developer portal** — a Flask + Jinja + Tailwind web UI backed by MongoDB to
  browse every report and its AI diagnosis.

---

## Repository layout

```
debugger-sdk/     Android library module (the SDK)
app/              Demo host application
backend/          Flask backend + LLM analysis + developer portal
docs/             Reference docs (getting started, architecture, API, schema)
USAGE.md          SDK integration guide
```

---

## Quick start

### Android (SDK + demo app)

Requires Android SDK, JDK 17, and **minSdk 26** (Android 8.0). Open the project
in Android Studio, or build from the command line:

```bash
./gradlew :app:assembleDebug
```

Initialize the SDK once in your `Application.onCreate()`:

```kotlin
DebuggerSDK.init(
    this,
    apiKey = "your-api-key",
    uploadUrl = "https://your-backend.example.com/reports",
    analyzeUrl = "https://your-backend.example.com/analyze"
)
        
```

See **[USAGE.md](USAGE.md)** for the full integration guide and public API.

### Backend

Requires Python 3, an `OPENAI_API_KEY`, and MongoDB (via Docker or local).

```bash
cd backend
pip install -r requirements.txt
export OPENAI_API_KEY=sk-...
python app.py
```

Or with Docker Compose (starts the app + MongoDB):

```bash
cd backend
export OPENAI_API_KEY=sk-...
docker compose up
```

Then open the portal at `http://localhost:5000/`. See
**[backend/README.md](backend/README.md)** for endpoints and configuration.

---

## How it works

1. The SDK catches a crash (or the user shakes to report), writes a JSON report
   with a device-state snapshot to the app's private storage.
2. On the next launch (or on demand), pending reports are POSTed to the backend
   with `Authorization: Bearer <apiKey>`; each is deleted only on a `2xx`.
3. The backend stores each report and analyzes it with an LLM on a background
   thread, so crashes get diagnosed too.
4. The developer browses reports and their AI diagnoses in the web portal.

For the report JSON schema, see **[docs/report-schema.md](docs/report-schema.md)**.

---

## Documentation

- **[Documentation site](https://mhab323.github.io/Context-Aware-AI-Debugger/)** — the full manual, searchable, published from `docs/`.
- **[USAGE.md](USAGE.md)** — SDK integration guide and public API.
- **[docs/report-schema.md](docs/report-schema.md)** — the report JSON schema.
- **[backend/README.md](backend/README.md)** — backend endpoints and setup.
- **[docs/](docs/)** — getting started, architecture, authentication, report
  schema, and troubleshooting reference.
