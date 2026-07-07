# Context-Aware AI Debugger — Documentation

The complete reference manual for the Context-Aware AI Debugger: an Android SDK
that captures crashes and user-reported problems, enriches each with a snapshot
of device state, uploads them to a backend, and uses an LLM to diagnose the root
cause — surfaced to the developer in a web portal.

This folder is the exhaustive manual. For a one-page overview see the repo-root
[`USAGE.md`](../USAGE.md); for the development history see
[`PHASES.md`](../PHASES.md).

---

## Map of the documentation

| Document | What it covers | Read it if you want to… |
| --- | --- | --- |
| [Getting Started](getting-started.md) | Install the SDK, initialize it, run the backend | Integrate the SDK into an app |
| [Architecture](architecture.md) | How the whole system fits together, with diagrams | Understand how it works under the hood |
| [Authentication](authentication.md) | The three keys/logins, how to generate them | Secure a real deployment / answer "how do keys work?" |
| [Report Schema](report-schema.md) | Every field of a report, with types | Know exactly what data is captured |
| [API Reference](api-reference/README.md) | Every function, class and endpoint | Look up what a specific piece of code does |
| [Tutorials](tutorials/README.md) | Step-by-step walkthroughs | Follow a concrete end-to-end scenario |
| [Troubleshooting & FAQ](troubleshooting.md) | Common problems and answers | Fix something that isn't working |
| [Contributing](contributing.md) | Build, test, code style, how to extend | Change or extend the project |

---

## The system in one paragraph

The **SDK** (`:debugger-sdk`, package `com.aidebugger.sdk`) installs a crash
handler and a shake-to-report gesture in a host Android app. Each report is
written as a JSON file in the app's private storage, then POSTed to the
**backend** (`backend/`, Flask) on the next launch. The backend stores every
report in MongoDB and asks **OpenAI** to diagnose it. A **developer portal**
(server-rendered Flask pages) lets the developer browse every report and its AI
diagnosis. A shake also triggers a synchronous `/analyze` call so the user gets
an answer on screen immediately.

```
Android app + SDK  ──POST /reports──▶  Flask backend  ──▶  OpenAI (diagnosis)
       │                                     │
       │                                     ▼
       └──POST /analyze (shake)──▶      MongoDB  ◀──reads──  Developer portal
```

See [Architecture](architecture.md) for the detailed version.

---

## Quick links to the code

| Area | Location |
| --- | --- |
| SDK public entry point | `debugger-sdk/src/main/java/com/aidebugger/sdk/DebuggerSDK.kt` |
| SDK internals | `debugger-sdk/src/main/java/com/aidebugger/sdk/{crash,context,report,network,ui}/` |
| Demo app | `app/src/main/java/com/aidebugger/demo/` |
| Backend + portal | `backend/` |
