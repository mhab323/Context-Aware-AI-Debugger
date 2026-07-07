# SDK Reference — `ui/`

Package `com.aidebugger.sdk.ui`. The user-facing pieces: the shake gesture and
the report sheet. (`ActivityTracker`, also in `ui/`, is documented in
[sdk-context.md](sdk-context.md#activitytracker).)

---

## `ShakeDetector`

`internal class ShakeDetector(onShake: () -> Unit) : SensorEventListener` · **internal**

Detects a deliberate shake from the accelerometer and invokes `onShake`.
Registered/unregistered by `DebuggerSDK` around the foreground Activity's
resume/pause so it never drains the battery in the background. Source:
[`ShakeDetector.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/ui/ShakeDetector.kt).

Constants: `SHAKE_THRESHOLD_GRAVITY = 1.8f` g, `SHAKE_SLOP_TIME_MS = 1000L`.

### Functions

#### `onSensorChanged(event)`
Converts the three accelerometer axes to g units, computes total g-force
(`sqrt(x²+y²+z²)`, ~1.0 at rest), and — when it exceeds the threshold and the
1 s debounce has elapsed — logs and calls `onShake()`. Also emits a lightweight
`accelerometer peak g-force=…` debug line when movement is noticeable, so you can
see how close a shake got to firing. Runs on the thread that registered the
listener (the main thread), so `onShake` may touch the UI.

#### `onAccuracyChanged(sensor, accuracy)`
No-op — accuracy changes don't affect shake detection.

---

## `ReportBottomSheet`

`internal object ReportBottomSheet` · **internal**

The shake-to-report UI: a Material `BottomSheetDialog` with a free-text
description field and Send / Cancel buttons. Uses the Activity's own theme, which
must descend from a Material/AppCompat theme for the sheet to inflate. Fully
guarded so it can never crash the host app. Source:
[`ReportBottomSheet.kt`](https://github.com/mhab323/Context-Aware-AI-Debugger/blob/main/debugger-sdk/src/main/java/com/aidebugger/sdk/ui/ReportBottomSheet.kt).

### Functions

#### `show(activity, onSubmit, onDismiss)`
If the Activity is finishing, calls `onDismiss` and returns. Otherwise inflates
`R.layout.aidebugger_report_sheet`, wires **Cancel** to dismiss and **Send** to
call `onSubmit(trimmedDescription)`, show a confirmation Toast, and dismiss. The
whole body is `try/catch`-guarded: any failure logs under `AIDebugger` and calls
`onDismiss` — the report UI is a convenience and must never crash the host app.

| Param | Type | Description |
| --- | --- | --- |
| `activity` | `Activity` | Host for the dialog; uses its theme. |
| `onSubmit` | `(String) -> Unit` | Invoked with the trimmed description when the user taps Send. |
| `onDismiss` | `() -> Unit` | Invoked once when the sheet goes away for any reason, so the caller can clear its "already showing" guard. |

### Associated resources (in the SDK module)
- `res/layout/aidebugger_report_sheet.xml` — the sheet layout (`aidebugger_description`, `aidebugger_send`, `aidebugger_cancel`).
- `R.string.aidebugger_report_sent` — the confirmation Toast text.
