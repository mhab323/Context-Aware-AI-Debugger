# Tutorial: End-to-end walkthrough

Follow a single crash from the button tap to the AI diagnosis in the portal,
watching what each component does. Great preparation for demoing the project.

Have both running: the backend (portal at <http://localhost:8080/>) and the demo
app on an emulator. Watch two things side by side — **Logcat** (filter tag
`AIDebugger`) and the **backend console**.

---

## Stage 1 — The crash (device)

Tap **"IllegalStateException"** in the demo app.

- The app crashes and closes — expected. The SDK's `CrashHandler` **wrapped** the
  default handler, so the normal crash still happens.
- Before delegating, `CrashHandler.buildReport` captured: the exception + stack
  trace, a `ContextCollector` snapshot (memory, battery, network, device, current
  screen), up to 100 logcat lines, and your metadata (`userId`, `tags`).
- `ReportStore.save` wrote `crash_<uuid>.json` to
  `filesDir/ai_debugger/pending/`.

Nothing has left the device yet — networking during a crash is unreliable.

---

## Stage 2 — The upload (device → backend)

**Relaunch the app** (or tap "Upload pending now").

- `DebuggerSDK.init` → `processPendingReports` logs a summary line per pending
  report (see Logcat), then `ReportUploader.uploadAll` POSTs each to
  `POST /reports` with `Authorization: Bearer demo-api-key-123`.
- On **HTTP 2xx** the local file is deleted. (If the backend were down, the file
  would stay and retry next launch — try it: stop the backend, crash, relaunch,
  see the file kept; start the backend, relaunch, see it uploaded.)
- Logcat: `Upload pass complete: 1 sent, 0 kept for retry`.

---

## Stage 3 — Store + diagnose (backend)

Backend console shows:
```
200  stored CRASH report <id>
bg   analyzed <id>  (390 tokens)
```

- `receive_report` validated the API key, wrote a record under `received/`, and
  upserted it into MongoDB.
- Because `OPENAI_API_KEY` is set, it spawned a **background thread**
  (`_analyze_in_background`) that called `analyze_report` → OpenAI, then wrote the
  diagnosis back into the record and MongoDB (`db.set_analysis`). This is why
  **crash reports get diagnosed** even though no one is watching a screen.

---

## Stage 4 — Read it (portal)

Open <http://localhost:8080/>.

- The list shows the report with a **CRASH** badge, the screen it happened on, and
  status **Diagnosed** (reload if it briefly shows Pending — diagnosis is async).
- Click the row: the detail page shows every field — exception + stack trace,
  device/memory/battery/network, current screen, logcat, tags, user id, raw JSON —
  next to the AI's **root cause / evidence / fix**.
- Open **/dashboard** to see the aggregate charts.

---

## Stage 5 — The instant-answer branch (shake)

Now **shake the device** (or `DebuggerSDK.showReportDialog()`), type
"The checkout button does nothing", tap **Send**.

- Two things happen at once: a MANUAL report is saved (and will upload like above),
  **and** `DebuggerSDK.analyze` POSTs the same report straight to `POST /analyze`.
- `/analyze` runs synchronously and returns the diagnosis in the HTTP response;
  the SDK shows it in an **AI analysis** dialog on screen. This call stores nothing
  — it's purely for the immediate answer.

---

## What you just demonstrated

- Crash-safe capture that never worsens a crash.
- Rich, context-aware reports.
- A loss-proof upload pipeline (delete-only-on-2xx, retry on next launch).
- Server-side LLM diagnosis with the key kept off the device.
- Both delivery modes: async (portal) and synchronous (on-screen).

Use the [Video Script](../video-script.md) to turn this into a recorded demo.
