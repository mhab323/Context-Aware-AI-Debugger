package com.aidebugger.sdk

import android.app.Activity
import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Public entry point of the Context-Aware AI Debugger SDK.
 *
 * Usage (from your [android.app.Application] subclass):
 * ```
 * DebuggerSDK.init(this, "your-api-key")
 * ```
 */
object DebuggerSDK {

    private const val TAG = "AIDebugger"
    private const val PENDING_DIR_NAME = "ai_debugger/pending"

    private val gson = Gson()

    @Volatile
    private var initialized = false
    private var appContext: Context? = null
    private var apiKey: String? = null
    private var uploadUrl: String? = null
    private var appVersion: String = "unknown"
    private var pendingDir: File? = null
    private var contextCollector: ContextCollector? = null
    private var reportStore: ReportStore? = null

    private var sensorManager: SensorManager? = null
    private var shakeDetector: ShakeDetector? = null
    private var shakeEnabled = true

    @Volatile
    private var reportSheetShowing = false

    // Ensures only one upload pass runs at a time (the launch pass and an
    // on-demand flush must not POST the same report concurrently).
    private val uploadInProgress = AtomicBoolean(false)

    // Host-app-supplied metadata attached to every report. ConcurrentHashMap +
    // @Volatile so logTag/setUserData are safe to call from any thread, and the
    // snapshot read in the crash handler never trips on concurrent writes.
    private val tags = ConcurrentHashMap<String, String>()

    @Volatile
    private var userId: String? = null

    /**
     * Initializes the SDK: stores the application context and API key,
     * installs the crash handler, scans for reports saved during previous runs
     * and — when [uploadUrl] is provided — uploads them to the backend on a
     * background thread (deleting each only after the server confirms it). Safe
     * to call more than once — subsequent calls are no-ops.
     *
     * @param uploadUrl endpoint that receives report POSTs. When null the SDK
     * keeps reports on device and only logs them (the pre-Phase-B behaviour);
     * pass a URL to enable upload.
     */
    @Synchronized
    fun init(context: Context, apiKey: String, uploadUrl: String? = null) {
        if (initialized) {
            Log.d(TAG, "init() called again — already initialized, ignoring")
            return
        }

        val app = context.applicationContext
        appContext = app
        this.apiKey = apiKey
        this.uploadUrl = uploadUrl

        val dir = File(app.filesDir, PENDING_DIR_NAME)
        pendingDir = dir
        reportStore = ReportStore(dir)

        appVersion = try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }

        val collector = ContextCollector(app)
        contextCollector = collector

        // Shake-to-report: detector created here, registered/unregistered around
        // each Activity's resume/pause by the lifecycle callbacks below.
        sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        shakeDetector = ShakeDetector { showReportDialog() }

        trackForegroundActivity(app)

        // Wrap (don't replace) the existing default handler so the system's
        // normal crash dialog / process teardown still happens after we save.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous !is CrashHandler) {
            Thread.setDefaultUncaughtExceptionHandler(
                CrashHandler(dir, appVersion, previous, ::collectCrashContext, ::currentMetadata)
            )
        }

        processPendingReports(dir)

        initialized = true
        Log.i(TAG, "SDK initialized (appVersion=$appVersion)")
    }

    /**
     * Number of crash reports saved by previous runs that are still waiting
     * to be uploaded. Exposed so host apps (and the demo) can show status.
     */
    fun pendingReportCount(): Int =
        pendingDir?.listFiles { f -> f.extension == "json" }?.size ?: 0

    /**
     * Attaches a custom key/value tag to every future report (crash or manual).
     * Tags accumulate; calling again with the same key overwrites that key's
     * value. Safe to call from any thread.
     */
    fun logTag(key: String, value: String) {
        tags[key] = value
    }

    /**
     * Associates future reports with a user identifier (e.g. the signed-in
     * user). Replaces any previously set id. Safe to call from any thread.
     */
    fun setUserData(userId: String) {
        this.userId = userId
    }

    /** Immutable snapshot of the current metadata, captured at report time. */
    private fun currentMetadata(): ReportMetadata =
        ReportMetadata(userId = userId, tags = HashMap(tags))

    /**
     * Disables the shake-to-report gesture for the rest of the process: the
     * accelerometer listener is unregistered and won't be re-registered on the
     * next Activity resume. The host app can still open the sheet on demand via
     * [showReportDialog].
     */
    @Synchronized
    fun disableShake() {
        shakeEnabled = false
        unregisterShake()
    }

    /**
     * Opens the report BottomSheet on the current foreground Activity. Called
     * automatically when a shake is detected, and exposed so host apps can wire
     * it to their own "Send feedback" affordance. No-op if the SDK isn't
     * initialized, nothing is in the foreground, or a sheet is already showing.
     */
    fun showReportDialog() {
        val activity = ActivityTracker.current?.get() ?: return
        if (reportSheetShowing) return
        reportSheetShowing = true
        ReportBottomSheet.show(
            activity = activity,
            onSubmit = { description -> reportManually(description) },
            onDismiss = { reportSheetShowing = false }
        )
    }

    /**
     * Builds a "MANUAL" report (user description + the same device-state
     * snapshot embedded in crash reports) and saves it to the pending
     * directory. Runs off the main thread because context collection reads
     * logcat, which can take up to a couple of seconds.
     */
    private fun reportManually(description: String) {
        val store = reportStore ?: return
        val version = appVersion
        Thread {
            try {
                ManualReporter(store, version, ::collectCrashContext, ::currentMetadata).report(description)
                Log.i(TAG, "Manual report saved")
            } catch (t: Throwable) {
                Log.w(TAG, "Could not save manual report", t)
            }
        }.start()
    }

    /**
     * Device-state snapshot embedded into crash reports: everything from
     * [ContextCollector.collectDeviceState] plus recent logcat lines. Runs
     * inside the dying process, so the logcat read is kept cheap (100 lines).
     */
    private fun collectCrashContext(): JsonObject {
        val collector = contextCollector ?: return JsonObject()
        val snapshot = collector.collectDeviceState()
        snapshot.put("logcat", collector.readLogcat(maxLines = 100))
        // ContextCollector speaks org.json (Android built-in); reports are
        // persisted with Gson — bridge via the JSON string.
        return JsonParser.parseString(snapshot.toString()).asJsonObject
    }

    /**
     * Keeps [ActivityTracker] pointing at the foreground Activity (weakly
     * referenced, updated on every onResume) so crash reports can name the
     * screen the user was on.
     */
    private fun trackForegroundActivity(app: Context) {
        (app as? Application)?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    ActivityTracker.current = WeakReference(activity)
                    registerShake()
                }

                override fun onActivityPaused(activity: Activity) {
                    unregisterShake()
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
                override fun onActivityStarted(activity: Activity) {}
                override fun onActivityStopped(activity: Activity) {}
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                override fun onActivityDestroyed(activity: Activity) {}
            }
        )
    }

    /** Starts listening for shakes, unless the host app turned the gesture off. */
    private fun registerShake() {
        if (!shakeEnabled) return
        val sm = sensorManager ?: return
        val detector = shakeDetector ?: return
        val accelerometer = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) {
            Log.w(TAG, "No accelerometer on this device — shake-to-report disabled")
            return
        }
        // SENSOR_DELAY_GAME (~50 Hz): fast enough to catch a shake's brief
        // acceleration peak. SENSOR_DELAY_NORMAL (~5 Hz) samples too slowly and
        // routinely misses it.
        val registered = sm.registerListener(detector, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        Log.d(TAG, "Shake detector registered=$registered")
    }

    /** Stops listening for shakes (called on pause and from [disableShake]). */
    private fun unregisterShake() {
        val sm = sensorManager ?: return
        val detector = shakeDetector ?: return
        sm.unregisterListener(detector)
    }

    /**
     * Next-launch pickup: scan the pending directory, log a summary of every
     * report saved by a previous run, then hand them all to the uploader.
     */
    private fun processPendingReports(dir: File) {
        val files = dir.listFiles { f -> f.extension == "json" } ?: return
        if (files.isEmpty()) {
            Log.i(TAG, "No pending reports found")
            return
        }

        Log.i(TAG, "Found ${files.size} pending report(s)")
        for (file in files) {
            try {
                val report = gson.fromJson(file.readText(), CrashReport::class.java)
                val summary = if (report.triggerType == "MANUAL") {
                    "Pending manual report ${report.id}: " +
                        "\"${report.userDescription}\" at ${report.timestamp}"
                } else {
                    "Pending crash ${report.id}: ${report.exceptionType} " +
                        "(\"${report.exceptionMessage}\") on thread '${report.threadName}' " +
                        "at ${report.timestamp}"
                }
                Log.i(TAG, summary)
            } catch (e: Exception) {
                Log.w(TAG, "Could not read pending report ${file.name}", e)
            }
        }

        uploadPending(files.toList())
    }

    /**
     * Uploads every pending report to the backend configured in [init],
     * deleting each file only after the server confirms it (HTTP 2xx); anything
     * that fails is left for the next launch. Runs on a background thread — a
     * network round-trip must never block the caller ([init] is on the main
     * thread, and so is a debug button). No-op if the SDK isn't initialized or
     * no upload URL was configured.
     *
     * Exposed so a host app can flush reports on demand in addition to the
     * automatic pass on every launch.
     */
    fun uploadPendingReports() {
        val dir = pendingDir ?: return
        val files = dir.listFiles { f -> f.extension == "json" }?.toList() ?: return
        if (files.isEmpty()) return
        uploadPending(files)
    }

    private fun uploadPending(files: List<File>) {
        val url = uploadUrl
        if (url == null) {
            Log.i(
                TAG,
                "No upload URL configured — ${files.size} report(s) kept on device. " +
                    "Pass an upload URL to DebuggerSDK.init() to enable upload."
            )
            return
        }
        val key = apiKey ?: return

        // Don't let the launch pass and an on-demand flush overlap and POST the
        // same files twice; the loser just returns and the winner uploads.
        if (!uploadInProgress.compareAndSet(false, true)) {
            Log.d(TAG, "Upload already in progress — skipping this request")
            return
        }
        Thread {
            try {
                val uploader = ReportUploader(url, key, log = { msg, t ->
                    if (t != null) Log.w(TAG, msg, t) else Log.i(TAG, msg)
                })
                val result = uploader.uploadAll(files)
                Log.i(TAG, "Upload pass complete: ${result.uploaded} sent, ${result.kept} kept for retry")
            } catch (t: Throwable) {
                Log.w(TAG, "Upload pass failed", t)
            } finally {
                uploadInProgress.set(false)
            }
        }.start()
    }
}
