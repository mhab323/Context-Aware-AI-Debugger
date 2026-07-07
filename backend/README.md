# Flask backend (test target + AI analysis)

A small Flask backend for the Context-Aware AI Debugger SDK. It replaces the
earlier zero-dependency Node stub and does two things:

- `POST /reports` — receives report uploads from the SDK and stores each one
  under `received/` (the Phase B upload pipeline test target).
- `POST /analyze` — sends a report to an LLM (OpenAI) and returns its analysis
  of the likely bug (the on-demand AI analysis step).

It is **not** a production backend — there is no real authentication, database,
or TLS. It's a local test target.

## Run with Docker (recommended)

Brings up MongoDB **and** the backend/portal together — no Python venv needed.
Requires Docker Desktop.

```bash
cd backend
echo "OPENAI_API_KEY=sk-your-key" > .env     # your key; .env is gitignored
docker compose up --build
```

- Portal: **http://localhost:8080/**
- The emulator reaches it at `http://10.0.2.2:8080` (already the app default).
- Mongo data persists in a named volume; uploaded report files appear in
  `received/` on the host. Stop with `Ctrl+C`, or `docker compose down` (add
  `-v` to also wipe the Mongo volume).

To run it without Docker instead, use the manual setup below.

## Authentication

Two independent mechanisms (see `auth.py`):

- **API-key auth** on the SDK endpoints (`POST /reports`, `POST /analyze`). The
  Android SDK already sends `Authorization: Bearer <apiKey>` on every request;
  the backend validates it against the accepted keys in `API_KEYS` (a
  comma-separated list). A missing or unknown key gets `401`. If `API_KEYS` is
  unset it falls back to the demo key `demo-api-key-123` so the bundled demo app
  works with no config — **set `API_KEYS` in production.** This key authenticates
  the *app to your backend*; it is **not** the OpenAI key (that stays server-side
  in `OPENAI_API_KEY` and never ships in the APK).
- **Portal login** (HTTP Basic) on the browser pages (`/`, `/reports/<id>`,
  `/dashboard`). Set `PORTAL_USER` / `PORTAL_PASSWORD` to require a login; if
  `PORTAL_PASSWORD` is empty the portal is left open. The browser prompts for the
  credentials on first visit.

```bash
# backend/.env
API_KEYS=demo-api-key-123,another-app-key   # accepted SDK keys
PORTAL_USER=admin
PORTAL_PASSWORD=choose-a-strong-password     # omit/empty → portal open
```

The demo app's key lives in `app/.../DemoApplication.kt` (`demo-api-key-123`);
if you change `API_KEYS`, keep that in sync or the app's uploads will get `401`.

## Setup (without Docker)

```bash
cd backend
python -m venv .venv
# Windows:      .venv\Scripts\activate
# macOS/Linux:  source .venv/bin/activate
pip install -r requirements.txt
```

The `/analyze` route needs an OpenAI API key. It is read from the environment on
the **server** and never leaves it — it is never shipped inside the Android app.

```bash
# Windows PowerShell
$env:OPENAI_API_KEY = "sk-..."
# Windows cmd
set OPENAI_API_KEY=sk-...
# macOS/Linux
export OPENAI_API_KEY=sk-...
```

Optional env vars:
- `OPENAI_MODEL` — model id (defaults to `gpt-4o`).
- `PORT` — listen port (defaults to `8080`).
- `ANALYZE_ON_UPLOAD` — set to `false` to store uploaded reports **without**
  auto-analyzing them (on by default when a key is present).
- `MONGODB_URI` — MongoDB connection string (defaults to
  `mongodb://localhost:27017`).
- `MONGODB_DB` — database name (defaults to `ai_debugger`).
- `API_KEYS` — comma-separated accepted SDK keys (defaults to the demo key). See
  [Authentication](#authentication).
- `PORTAL_USER` / `PORTAL_PASSWORD` — portal Basic-auth login. Portal is open
  until `PORTAL_PASSWORD` is set.

### MongoDB

The developer portal stores reports in MongoDB. Have one running before you open
the portal — either a local server (`mongod`, or Docker:
`docker run -d -p 27017:27017 --name aidebugger-mongo mongo`) or a free
[MongoDB Atlas](https://www.mongodb.com/atlas) cluster (set its connection string
in `MONGODB_URI`). If Mongo is down the API still works — reports are saved to
`received/` — but the portal shows a "MongoDB unreachable" banner until it's up.

## Run it

```bash
python app.py
```

You should see:

```
AI Debugger backend + portal on http://0.0.0.0:8080
  Portal (browser)      http://localhost:8080/
  POST reports to       http://localhost:8080/reports
  Analyze a report at   http://localhost:8080/analyze
  From the emulator use http://10.0.2.2:8080/...
  Stored records go to  .../backend/received
  MongoDB:              connected (mongodb://localhost:27017 / ai_debugger)
  OpenAI analysis:      enabled (gpt-4o)
  Auto-analyze uploads: on
```

If `OpenAI analysis` shows `disabled`, the `OPENAI_API_KEY` env var isn't set in
the shell you launched `python app.py` from. If `MongoDB` shows `UNREACHABLE`,
start Mongo (see above) — the API still works, but the portal can't list reports.

## Developer portal

Open **http://localhost:8080/** in a browser. It lists every report with its
diagnosis status (Diagnosed / Pending / Error); click a row to see the full
report — exception + stack trace, device/memory/battery/network, current screen,
logcat, tags, user id, raw JSON — next to the AI's root-cause / evidence / fix.
It's server-rendered (Flask + Jinja + Tailwind) and reads from MongoDB; reload
to refresh.

## Point the app at it

The SDK uploads reports to the URL passed to
`DebuggerSDK.init(context, apiKey, uploadUrl)`. The demo app (`DemoApplication.kt`)
already uses port `8080`:

| Where the app runs | URL to use |
| --- | --- |
| Android **emulator** | `http://10.0.2.2:8080/reports` (`10.0.2.2` is the host machine) |
| **Physical device** | `http://<your-computer-LAN-IP>:8080/reports` (same Wi-Fi) |

Because these are plain HTTP, the demo app whitelists cleartext to those hosts in
`app/src/main/res/xml/network_security_config.xml`. Production uses HTTPS.

## Try it without the app

Store a report:

```bash
curl -i -X POST http://localhost:8080/reports \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer demo-api-key-123" \
  -d '{"id":"test-1","triggerType":"CRASH","exceptionType":"java.lang.IllegalStateException"}'
```

A `CRASH_test-1.json` **record** appears in `received/` — the report wrapped
with analysis fields. If a key is set, the backend analyzes it in the background
a moment later and fills `analysis` in the same file (this is how crash reports
get diagnosed for the portal). A record looks like:

```json
{
  "report": { "id": "test-1", "triggerType": "CRASH", "...": "..." },
  "received_at": "2026-...Z",
  "analysis": {
    "analysis": "1. Root cause — ...",
    "model": "gpt-4o-...",
    "usage": { "total_tokens": 390 },
    "analyzed_at": "2026-...Z"
  },
  "analysis_error": null
}
```

Analyze a report synchronously (`/analyze` — used by the app's shake flow for an
instant answer; needs `OPENAI_API_KEY` set):

```bash
curl -s -X POST http://localhost:8080/analyze \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer demo-api-key-123" \
  -d '{
        "id":"m1",
        "triggerType":"MANUAL",
        "userDescription":"The app freezes when I tap Checkout",
        "context":{"network":"WIFI","currentScreen":"CheckoutActivity",
                   "logcat":"E/AndroidRuntime: ANR in com.demo"}
      }'
```

Response shape:

```json
{
  "id": "m1",
  "analysis": "1. Root cause — ...\n2. Evidence — ...\n3. Fix — ...",
  "model": "gpt-4o-2024-...",
  "usage": {"prompt_tokens": 210, "completion_tokens": 180, "total_tokens": 390}
}
```

## Flow

1. App crashes (or the user shakes and types a question) → report saved to
   `filesDir/ai_debugger/pending/`, then uploaded to `POST /reports`.
2. On upload, the backend stores the record and **auto-analyzes it in the
   background**, so every report — including crash reports — ends up with a
   diagnosis attached, ready for the developer portal.
3. For the shake flow, the app also calls `POST /analyze` directly to show the
   diagnosis on screen immediately (this call isn't stored).
