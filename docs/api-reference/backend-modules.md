# Backend Python Modules

Every function in the backend, grouped by file. The HTTP route handlers
themselves are in [backend-http-api.md](backend-http-api.md); this page covers the
helpers, the analyzer, the auth layer, and the database layer.

---

## `analyzer.py` — OpenAI diagnosis

Source: [`analyzer.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/analyzer.py). Reads `OPENAI_API_KEY` on the
server; the key never leaves the backend.

| Function | Description |
| --- | --- |
| `_section(title, value) -> str \| None` | Renders one `"## Title\nvalue"` markdown block for the prompt, JSON-encoding dict/list values. Returns `None` for empty values so they're dropped. |
| `build_user_message(report) -> str` | Flattens a report into the user prompt, including **only fields that are present** — so a manual report (question, no trace) and a crash report (trace, no question) both produce a sensible prompt. |
| `analyze_report(report, model=None) -> dict` | Sends the system prompt + `build_user_message(report)` to OpenAI Chat Completions (`temperature=0.2`, 60 s timeout) and returns `{ analysis, model, usage }`. Raises `RuntimeError` if the key is unset or the response has no content; propagates OpenAI client errors. |

Constants: `DEFAULT_MODEL` (`OPENAI_MODEL` env, default `gpt-4o`), `SYSTEM_PROMPT`
(asks for root cause / evidence / fix, concise and technical).

---

## `auth.py` — authentication

Source: [`auth.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/auth.py). Full conceptual guide in
[Authentication](../authentication.md).

| Function | Description |
| --- | --- |
| `_load_api_keys() -> set[str]` | Parses `API_KEYS` (comma-separated) into a set of accepted keys. |
| `_bearer_token(header) -> str` | Extracts the token from an `Authorization: Bearer <token>` header (case-insensitive scheme), else `""`. |
| `_valid_api_key(presented) -> bool` | Constant-time (`hmac.compare_digest`) comparison against every configured key. |
| `require_api_key(fn)` | Decorator for API routes: 401 unless the request carries a valid Bearer key. |
| `_portal_credentials_ok(auth) -> bool` | Constant-time check of Basic-auth username **and** password against `PORTAL_USER` / `PORTAL_PASSWORD`. |
| `require_portal_auth(fn)` | Decorator for portal routes: a no-op when no password is configured; otherwise 401 with a `WWW-Authenticate` prompt unless credentials match. |
| `api_key_status() -> str` | One-line startup-banner summary of API-key config. |
| `portal_auth_status() -> str` | One-line startup-banner summary of portal-login config. |

Module state: `API_KEYS` (defaults to `{demo-api-key-123}` with a warning if
unset), `PORTAL_USER` (default `admin`), `PORTAL_PASSWORD` (no default → portal
open), `PORTAL_AUTH_ENABLED`.

---

## `db.py` — MongoDB store

Source: [`db.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/db.py). A single thread-safe `MongoClient` shared
by the request thread and the background analysis thread. Fails fast
(`serverSelectionTimeoutMS=3000`) so the API degrades gracefully when Mongo is down.

| Function | Description |
| --- | --- |
| `ping()` | Raises if the server is unreachable — used for the startup health check. |
| `ensure_indexes()` | Creates a descending index on `received_at`. |
| `upsert_report(report, received_at)` | Stores/updates a report by `_id = report.id`. `$setOnInsert` keeps an existing `analysis` from being wiped when a report is re-uploaded. |
| `set_analysis(report_id, analysis=None, error=None)` | Fills in the analysis (or the error) once the background diagnosis finishes. |
| `list_reports() -> list[dict]` | All reports, newest first. Backs the portal index and dashboard. |
| `get_report(report_id) -> dict \| None` | One report document by id. Backs the detail page. |

Config: `MONGODB_URI` (default `mongodb://localhost:27017`), `MONGODB_DB`
(default `ai_debugger`).

---

## `app.py` — helpers (non-route functions)

Source: [`app.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/app.py). The route handlers are in
[backend-http-api.md](backend-http-api.md); these are the supporting functions.

| Function | Description |
| --- | --- |
| `_now() -> str` | Current UTC time as an ISO-8601 string. |
| `_report_from_request() -> dict` | Parses the request body as JSON; raises `ValueError` if it isn't an object. |
| `_friendly_title(report) -> str` | A human-readable name instead of the raw UUID: `"NullPointerException in MainActivity"` for crashes, the user's description (truncated) for manual reports. |
| `_crash_location(report) -> dict \| None` | Pulls the most useful stack frame for the summary card — prefers the first frame in the app's own package (the line the developer wrote), else the top frame. |
| `_dashboard_stats(docs) -> dict` | Aggregates all reports into the dashboard numbers: totals, % diagnosed, unique devices, per-day timeline, and top exceptions/devices/OS/screens. |
| `_record_path(report) -> str` | Path of the `received/` record file; sanitizes the id so it can't escape the directory via path separators. |
| `_write_record(path, record)` / `_read_record(path)` | Write/read a record JSON file (UTF-8, pretty-printed). |
| `_analyze_in_background(report, path, model)` | Runs `analyze_report`, then writes the result into both the record file and MongoDB (`db.set_analysis`); on failure records `analysis_error` instead. Runs on a daemon thread spawned by `POST /reports`. |
| `_safe_db(fn)` | Runs a DB call, **logging rather than raising** if Mongo is unreachable — report storage and the API must not fail just because the portal DB is down. |

Config: `PORT` (default 8080), `OUT_DIR` (`received/`), `ANALYZE_ON_UPLOAD`
(default on), `MAX_CONTENT_LENGTH` (2 MB).
