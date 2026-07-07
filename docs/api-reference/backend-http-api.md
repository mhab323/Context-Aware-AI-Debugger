# Backend HTTP API

Every endpoint the Flask app serves, from [`backend/app.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/app.py).
Two groups: **API routes** (called by the SDK, protected by an API key) and
**portal routes** (opened in a browser, protected by Basic auth). See
[Authentication](../authentication.md) for the auth details.

Base URL in development: `http://localhost:8080` (or `http://10.0.2.2:8080` from
the Android emulator).

---

## API routes (SDK) — require `Authorization: Bearer <API key>`

### `POST /reports`

Receives a report upload, stores it, and diagnoses it in the background.

- **Auth:** `require_api_key` → 401 if the key is missing/unknown.
- **Body:** a report JSON object (the [report schema](../report-schema.md)).
- **Behaviour:** writes a record file under `received/`, upserts into MongoDB, and
  — if `ANALYZE_ON_UPLOAD` is on and `OPENAI_API_KEY` is set — spawns a background
  thread that analyzes the report and fills `analysis` in the same record. This is
  how **crash reports get diagnosed** for the portal.
- **Response:** `200 { "status": "stored", "id": "<id>" }`. `400 { "error": "invalid json" }` for a non-object body.

```bash
curl -i -X POST http://localhost:8080/reports \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer demo-api-key-123" \
  -d '{"id":"test-1","triggerType":"CRASH","exceptionType":"java.lang.IllegalStateException"}'
```

### `POST /analyze`

Analyzes a report **synchronously** and returns the diagnosis — used by the app's
shake flow for an instant on-screen answer. Nothing is stored.

- **Auth:** `require_api_key`.
- **Body:** a report JSON object.
- **Requires** `OPENAI_API_KEY` on the server, else `500 { "error": "OPENAI_API_KEY is not set on the server" }`.
- **Response:** `200 { "id", "analysis", "model", "usage" }`. `400` for bad JSON;
  `502 { "error": ... }` if the OpenAI call fails.

```bash
curl -s -X POST http://localhost:8080/analyze \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer demo-api-key-123" \
  -d '{"id":"m1","triggerType":"MANUAL","userDescription":"App freezes on Checkout",
       "context":{"network":"WIFI","currentScreen":"CheckoutActivity"}}'
```
```json
{
  "id": "m1",
  "analysis": "1. Root cause — ...\n2. Evidence — ...\n3. Fix — ...",
  "model": "gpt-4o-2024-...",
  "usage": { "prompt_tokens": 210, "completion_tokens": 180, "total_tokens": 390 }
}
```

---

## Portal routes (browser) — require Basic auth (when `PORTAL_PASSWORD` is set)

### `GET /`
Lists every report newest-first: type badge, friendly title, screen, received
time, and diagnosis status (Diagnosed / Pending / Error). Reads from MongoDB via
`db.list_reports()`. Shows a banner if Mongo is unreachable.

### `GET /reports/<report_id>`
The full report with **every field** surfaced — exception + stack trace,
device/memory/battery/network, current screen, logcat, tags, user id, raw JSON —
next to the AI's root-cause / evidence / fix. `404` if the id is unknown.

### `GET /dashboard`
Charts aggregated across all reports: totals (crashes vs manual, % diagnosed,
unique devices), a per-day timeline, and top exceptions / devices / OS versions /
screens. Data comes from `_dashboard_stats(db.list_reports())`.

---

## Status codes summary

| Code | When |
| --- | --- |
| 200 | Report stored / analyzed OK, or a portal page rendered. |
| 400 | Request body wasn't a JSON object. |
| 401 | Missing/invalid API key (API routes) or portal login (portal routes). |
| 404 | Unknown report id on `/reports/<id>`. |
| 500 | `/analyze` called but `OPENAI_API_KEY` isn't set. |
| 502 | The OpenAI call itself failed. |
