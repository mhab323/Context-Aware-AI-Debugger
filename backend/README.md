# Stub backend (Phase B test target)

A zero-dependency Node server that receives report uploads from the SDK so the
upload pipeline can be tested end-to-end. It stores each report it accepts under
`received/` and returns `200`. It is **not** a production backend — there is no
real authentication, persistence, or TLS.

## Run it

```bash
node server.js
```

You should see:

```
AI Debugger stub backend listening on http://0.0.0.0:8080
  POST reports to       http://localhost:8080/reports
  From the emulator use http://10.0.2.2:8080/reports
  Stored reports go to  .../backend/received
```

Change the port with `PORT=9000 node server.js`.

## Point the app at it

The SDK uploads to the URL passed to `DebuggerSDK.init(context, apiKey, uploadUrl)`.
The demo app (`DemoApplication.kt`) already uses:

| Where the app runs | URL to use |
| --- | --- |
| Android **emulator** | `http://10.0.2.2:8080/reports` (`10.0.2.2` is the host machine) |
| **Physical device** | `http://<your-computer-LAN-IP>:8080/reports` (same Wi-Fi) |

Because these are plain HTTP, the demo app whitelists cleartext to those hosts in
`app/src/main/res/xml/network_security_config.xml`. Production uses HTTPS.

## Try it without the app

```bash
curl -i -X POST http://localhost:8080/reports \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer demo-api-key-123" \
  -d '{"id":"test-1","triggerType":"CRASH"}'
```

A `crash_test-1.json` file should appear in `received/`.

## Flow

1. App crashes (or the user shakes) → report saved to
   `filesDir/ai_debugger/pending/`.
2. On the **next launch** (or via the demo's "Upload pending now" button) the SDK
   POSTs each pending report here.
3. On a `2xx` the SDK deletes its local copy; anything else is kept and retried
   next launch.
