# Troubleshooting & FAQ

Logcat tag for everything the SDK prints: **`AIDebugger`**.

---

## SDK / app

### Shake doesn't open the report sheet
- Make sure an Activity is in the **foreground** — the detector only listens
  while resumed.
- Shake **firmly**; the threshold is 1.8 g. With debug logging you'll see
  `accelerometer peak g-force=…` lines showing how close you got.
- On an **emulator** a real shake is hard to produce — call
  `DebuggerSDK.showReportDialog()` from a button to test the same flow.

### BottomSheet doesn't appear / inflation error
Your Activity's theme must descend from a **Material / AppCompat** theme (e.g.
`Theme.Material3.*`). Crash capture works regardless of theme; only the sheet
needs it.

### No reports show up after a crash
- Reports upload on the **next launch**, not at crash time — relaunch the app (or
  tap "Upload pending now" / call `DebuggerSDK.uploadPendingReports()`).
- Confirm `init()` is called in `Application.onCreate()` and the `Application` is
  registered in `AndroidManifest.xml`.

### Uploads fail / reports never reach the backend
- **HTTP 401** → the app's `apiKey` isn't in the backend's `API_KEYS`. See
  [Authentication](authentication.md). They must match exactly.
- **Cleartext / connection errors on HTTP** → the demo whitelists cleartext for
  `10.0.2.2` and the LAN host in `res/xml/network_security_config.xml`. A new host
  needs adding there, or use HTTPS.
- **Physical device can't connect** → set `BackendConfig.LAN_HOST` to your PC's
  LAN IP and ensure both are on the same Wi-Fi.
- Reports that fail to upload are **kept** and retried next launch — nothing is
  lost, so check the backend logs and try again.

### `context.network` shows `unavailable` or `NONE`
`NONE` just means no active network. `unavailable` means the collector threw —
ensure `ACCESS_NETWORK_STATE` was merged (it is by default from the SDK manifest).

---

## Backend / portal

### `OpenAI analysis: disabled` in the startup banner
`OPENAI_API_KEY` isn't set in the shell you launched `python app.py` from. Set it
and restart. Reports still upload and store without it — only the diagnosis is
skipped.

### Portal shows a "MongoDB unreachable" banner
Mongo isn't running. Start it (`docker run -d -p 27017:27017 mongo`, a local
`mongod`, or a MongoDB Atlas URI in `MONGODB_URI`). The **API still works** while
Mongo is down — reports are saved to `received/` — but the portal can't list them.

### The portal asks for a username/password I don't have
You set them via `PORTAL_USER` / `PORTAL_PASSWORD`. If you never set
`PORTAL_PASSWORD` the portal is open (no prompt). See
[Authentication §2](authentication.md#2-the-portal-login-developers-browser).

### `/analyze` returns HTTP 500 "OPENAI_API_KEY is not set"
Same as the disabled banner — set the key on the server.

### A report uploaded but has no diagnosis
Auto-analysis runs in a **background thread** and fills in a moment later —
reload the portal. If it stays `Error`, open the report; `analysis_error` shows
what OpenAI returned (bad key, rate limit, etc.).

---

## FAQ

**Is the OpenAI key inside the app?**
No — never. It lives only in the backend's `OPENAI_API_KEY`. The app only holds
the app→backend API key. See [Authentication §3](authentication.md#3-the-openai-key-backend--openai).

**Does the SDK slow down or destabilize the host app?**
Crash writes happen on the crashing thread (the process is ending anyway);
everything else (manual reports, uploads, analysis) is off the main thread. The
crash handler *wraps* the default one and is fully `try/catch`-guarded, so the app
still crashes and terminates normally — the SDK never makes a crash worse.

**Will I lose reports on a flaky network?**
No. A file is deleted only after a confirmed HTTP 2xx; any other outcome keeps it
for the next launch.

**Can a report be analyzed twice / duplicated?**
Each report has a stable `id` used as the MongoDB `_id`, so a re-send updates the
same document instead of creating a duplicate.

**Which Android versions are supported?**
`minSdk 26` (Android 8.0) and up.

**Do I have to provide an `analyzeUrl`?**
No. Omit it and the shake flow still saves reports (and uploads for portal
diagnosis) — it just won't show an instant on-screen answer.
