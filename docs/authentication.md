# Authentication

This project has **three separate secrets**, each protecting a different
boundary. Keeping them separate is the whole point — mixing them up is the most
common integration mistake, so read this section carefully.

| # | Secret | Protects | Who holds it | Where it lives |
| --- | --- | --- | --- | --- |
| 1 | **App API key** | The SDK → backend API (`/reports`, `/analyze`) | The Android app | `API_KEYS` env on the server **and** `DebuggerSDK.init(apiKey=…)` in the app |
| 2 | **Portal login** (user + password) | The browser portal (`/`, `/reports/<id>`, `/dashboard`) | The developer (a human) | `PORTAL_USER` / `PORTAL_PASSWORD` env on the server |
| 3 | **OpenAI key** | The call from the backend to OpenAI | The backend only | `OPENAI_API_KEY` env on the server — **never** in the app |

The code for all of this is in [`backend/auth.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/auth.py) (secrets 1
and 2) and [`backend/analyzer.py`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/backend/analyzer.py) (secret 3).

---

## 1. The App API key (SDK → backend)

### What it is

A shared secret string that the Android app sends on **every** request to the
backend, so the backend knows the request comes from an app you authorized and
not from a random stranger on the internet.

- The SDK attaches it as an HTTP header on `/reports` and `/analyze`:
  ```
  Authorization: Bearer <apiKey>
  ```
  (See `HttpUrlConnectionTransport.post` and `AnalysisClient.analyze` — both set
  `setRequestProperty("Authorization", "Bearer $apiKey")`.)
- The backend validates it in `require_api_key` (a decorator on both API routes).
  A missing or unknown key is rejected with **HTTP 401**.
- Validation is a **constant-time** comparison (`hmac.compare_digest`) against
  every configured key, so the check can't be guessed by measuring timing.

> ⚠️ This key is **not** the OpenAI key. It only says "this app is allowed to
> talk to my backend." It is safe(-ish) to ship inside the app because, unlike an
> LLM key, it grants no expensive third-party access — worst case you rotate it.

### How the backend decides which keys are valid

From the `API_KEYS` environment variable — a **comma-separated list** of accepted
keys:

```bash
API_KEYS=demo-api-key-123,acme-prod-key,acme-staging-key
```

- If `API_KEYS` is **unset**, the backend falls back to a single demo key,
  `demo-api-key-123`, and prints a warning at startup. This is so the bundled
  demo app works with zero configuration. **Always set `API_KEYS` for anything
  real.**
- Supporting a *list* lets you give each app (or each environment) its own key
  and revoke one without breaking the others.

### How to "generate" an API key

There is **no key-generation endpoint** — a key is just a long, unguessable
random string that *you* create and then configure in two places. "Generating"
one means producing a strong random string. Any of these work:

```bash
# Python (cross-platform)
python -c "import secrets; print(secrets.token_urlsafe(32))"

# OpenSSL (macOS / Linux / Git Bash)
openssl rand -base64 32

# Windows PowerShell
[Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Max 256 }))
```

Example output: `k3o5F0kZ8m2Qn7pV1sYb...` — treat it like a password.

### How someone integrating the SDK wires it up (the two places)

The key must match on **both sides** or every upload gets a 401:

**A. On the backend** — add the generated key to `API_KEYS`:

```bash
# backend/.env
API_KEYS=k3o5F0kZ8m2Qn7pV1sYb...
```

**B. In the Android app** — pass the *same* string to `DebuggerSDK.init`:

```kotlin
DebuggerSDK.init(
    context = this,
    apiKey = "k3o5F0kZ8m2Qn7pV1sYb...",   // ← identical to a value in API_KEYS
    uploadUrl = "https://your-backend.example.com/reports",
    analyzeUrl = "https://your-backend.example.com/analyze",
)
```

That's it. In the demo, the key is `demo-api-key-123` in
[`DemoApplication.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/app/src/main/java/com/aidebugger/demo/DemoApplication.kt),
which matches the backend's default. If you change one, change the other.

---

## 2. The Portal login (developer's browser)

### What it is

**HTTP Basic authentication** on the human-facing portal pages (`/`,
`/reports/<id>`, `/dashboard`) so only you can read the reports and AI
diagnoses. The browser shows its native username/password prompt on first visit.

Validated in `require_portal_auth` (`backend/auth.py`), again with constant-time
comparison.

### There is no sign-up — you *set* the username and password

This is the key point behind your question "how do I get the username and
password." Nobody registers an account. **You, the backend operator, choose them**
by setting two environment variables before starting the server:

```bash
# backend/.env
PORTAL_USER=admin                 # defaults to "admin" if omitted
PORTAL_PASSWORD=choose-a-strong-password
```

- `PORTAL_USER` — the login name. Defaults to `admin` if you don't set it.
- `PORTAL_PASSWORD` — the password. **This one has no default.**
  - If `PORTAL_PASSWORD` is **empty/unset**, the portal is left **open** (no
    login) and the server prints a warning. Convenient for local development.
  - As soon as you set `PORTAL_PASSWORD`, the browser requires that
    user + password to view any portal page.

So "getting" the credentials = deciding them and putting them in the server's
environment. To *use* them, open `http://localhost:8080/` (or your deployed URL)
and type the `PORTAL_USER` / `PORTAL_PASSWORD` values into the browser prompt.

Use the same generation trick as above to pick a strong `PORTAL_PASSWORD`.

---

## 3. The OpenAI key (backend → OpenAI)

### What it is

The credential the **backend** uses to call the OpenAI API to diagnose reports.
Read from `OPENAI_API_KEY` on the server:

```bash
# backend/.env
OPENAI_API_KEY=sk-...
OPENAI_MODEL=gpt-4o        # optional; defaults to gpt-4o
```

### Why it never touches the app

`analyzer.py` reads `OPENAI_API_KEY` from the server's environment and the
OpenAI client uses it there. It is **never** sent to the device. If it were
embedded in the APK, anyone could decompile the app, extract it, and run up your
OpenAI bill. Keeping it server-side is a deliberate security decision (see
[Architecture §6](architecture.md#6-key-design-decisions)).

You obtain this key from your OpenAI account dashboard
(`https://platform.openai.com/api-keys`) — that's the only one of the three that
comes from an external provider.

---

## Putting it all together: a complete `.env`

For a full deployment, `backend/.env` would contain all three concerns:

```bash
# 1. Which app keys the SDK may use (comma-separated)
API_KEYS=k3o5F0kZ8m2Qn7pV1sYb...,another-app-key

# 2. Who may open the browser portal
PORTAL_USER=admin
PORTAL_PASSWORD=a-strong-portal-password

# 3. The server-side LLM key (from OpenAI)
OPENAI_API_KEY=sk-...
OPENAI_MODEL=gpt-4o

# (optional infra)
MONGODB_URI=mongodb://localhost:27017
PORT=8080
```

The startup banner echoes the status of each so you can confirm at a glance:

```
  API-key auth:         enabled (2 keys from API_KEYS)
  Portal login:         enabled (user 'admin')
  OpenAI analysis:      enabled (gpt-4o)
```

---

## Request flow with auth (who checks what)

```
Android app
   │  Authorization: Bearer <API key>
   ▼
POST /reports  ──▶ require_api_key ──▶ 401 if key unknown ──▶ store + analyze
POST /analyze  ──▶ require_api_key ──▶ 401 if key unknown ──▶ OpenAI (OPENAI_API_KEY) ──▶ result

Developer's browser
   │  Basic auth (PORTAL_USER : PORTAL_PASSWORD)
   ▼
GET /  /reports/<id>  /dashboard  ──▶ require_portal_auth ──▶ 401 prompt if wrong
```

---
