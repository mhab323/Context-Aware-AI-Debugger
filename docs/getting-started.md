# Getting Started

Two things run: the **Android app + SDK**, and the **backend + portal**. This
page gets both up and talking to each other.

---

## Prerequisites

- **Android Studio** (or the Android SDK + Gradle) — `minSdk 26` / Android 8.0+.
- **Python 3.10+** for the backend (or **Docker Desktop** for the one-command path).
- **MongoDB** for the portal (or use the Docker path, which brings it up for you).
- An **OpenAI API key** for the AI diagnosis (`OPENAI_API_KEY`).

---

## Part 1 — Run the backend

### Option A: Docker (recommended, brings up MongoDB too)

```bash
cd backend
echo "OPENAI_API_KEY=sk-your-key" > .env    # .env is gitignored
docker compose up --build
```

Portal: <http://localhost:8080/>. The emulator reaches the API at
`http://10.0.2.2:8080`.

### Option B: Manual (Python venv)

```bash
cd backend
python -m venv .venv
# Windows:      .venv\Scripts\activate
# macOS/Linux:  source .venv/bin/activate
pip install -r requirements.txt

# set the OpenAI key (PowerShell shown; see backend/README.md for other shells)
$env:OPENAI_API_KEY = "sk-..."

python app.py
```

You should see the startup banner listing the portal URL, endpoints, MongoDB
status, and auth status. If `OpenAI analysis: disabled` appears, the key isn't
set in that shell. See [Authentication](authentication.md) for all the env vars.

---

## Part 2 — Run the app

1. Open the project in Android Studio and let Gradle sync.
2. Pick the `:app` run configuration and launch it on an emulator (easiest) or a
   device. The demo already points at the backend automatically:
   - **Emulator** → `http://10.0.2.2:8080` (the host-loopback alias).
   - **Physical device** → set your PC's LAN IP in `BackendConfig.LAN_HOST` and
     make sure both are on the same Wi-Fi.
3. The demo's `apiKey` is `demo-api-key-123`, which matches the backend's default
   `API_KEYS`. See [Authentication](authentication.md) if you change either.

### Exercise it

- Tap a **crash button** (e.g. "NullPointerException"). The app crashes, the SDK
  saves a report, and on the **next launch** it uploads it. Relaunch the app.
- **Shake the device** (or call `DebuggerSDK.showReportDialog()`), type a
  problem, tap **Send** → the report is saved *and* you get an AI answer on screen.
- Tap **"Upload pending now"** to flush without relaunching.
- Open the **portal** (<http://localhost:8080/>) → each report appears with its
  AI diagnosis (Diagnosed / Pending / Error).

---

## Part 3 — Integrate the SDK into your own app

**1. Add the module** (`settings.gradle.kts`):
```kotlin
include(":debugger-sdk")
```
`app/build.gradle.kts`:
```kotlin
dependencies { implementation(project(":debugger-sdk")) }
```

**2. Initialize once, early**, in your `Application` subclass:
```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebuggerSDK.init(
            this,
            apiKey = "your-api-key",                         // must match API_KEYS
            uploadUrl = "https://your-backend/reports",
            analyzeUrl = "https://your-backend/analyze",     // optional
        )
    }
}
```

**3. Register the `Application` and use a Material theme** (`AndroidManifest.xml`):
```xml
<application
    android:name=".MyApplication"
    android:theme="@style/Theme.Material3.DayNight.NoActionBar">
</application>
```

That's the minimum — crash reporting and shake-to-report now work. For the full
public API (`logTag`, `setUserData`, `showReportDialog`, `disableShake`,
`uploadPendingReports`, `analyze`) see the
[SDK API Reference](api-reference/sdk-public-api.md) and the deeper walkthrough in
[Tutorials](tutorials/README.md).

---

## Next steps

- [Architecture](architecture.md) — how it all fits together.
- [Authentication](authentication.md) — the keys and logins in detail.
- [Troubleshooting](troubleshooting.md) — if something doesn't work.
