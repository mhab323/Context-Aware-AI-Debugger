package com.aidebugger.sdk

import android.app.Activity
import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.aidebugger.sdk.context.ContextCollector
import com.aidebugger.sdk.crash.CrashHandler
import com.aidebugger.sdk.crash.CrashReport
import com.aidebugger.sdk.network.AnalysisClient
import com.aidebugger.sdk.network.AnalysisResult
import com.aidebugger.sdk.network.ReportUploader
import com.aidebugger.sdk.report.ManualReporter
import com.aidebugger.sdk.report.ReportMetadata
import com.aidebugger.sdk.report.ReportStore
import com.aidebugger.sdk.ui.ActivityTracker
import com.aidebugger.sdk.ui.ReportBottomSheet
import com.aidebugger.sdk.ui.ShakeDetector
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object DebuggerSDK {

    private const val TAG = "AIDebugger"
    private const val PENDING_DIR_NAME = "ai_debugger/pending"

    private val gson = Gson()

    @Volatile
    private var initialized = false
    private var appContext: Context? = null
    private var apiKey: String? = null
    private var uploadUrl: String? = null
    private var analyzeUrl: String? = null
    private var appVersion: String = "unknown"
    private var pendingDir: File? = null
    private var contextCollector: ContextCollector? = null
    private var reportStore: ReportStore? = null

    private var sensorManager: SensorManager? = null
    private var shakeDetector: ShakeDetector? = null
    private var shakeEnabled = true

    @Volatile
    private var reportSheetShowing = false

    private val uploadInProgress = AtomicBoolean(false)

    private val tags = ConcurrentHashMap<String, String>()

    @Volatile
    private var userId: String? = null

    @Synchronized
    fun init(context: Context, apiKey: String, uploadUrl: String? = null, analyzeUrl: String? = null) {
        if (initialized) {
            Log.d(TAG, "init() called again — already initialized, ignoring")
            return
        }

        val app = context.applicationContext
        appContext = app
        this.apiKey = apiKey
        this.uploadUrl = uploadUrl
        this.analyzeUrl = analyzeUrl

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

        sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        shakeDetector = ShakeDetector { showReportDialog() }

        trackForegroundActivity(app)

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

    fun pendingReportCount(): Int =
        pendingDir?.listFiles { f -> f.extension == "json" }?.size ?: 0

    fun logTag(key: String, value: String) {
        tags[key] = value
    }


    fun setUserData(userId: String) {
        this.userId = userId
    }

    private fun currentMetadata(): ReportMetadata =
        ReportMetadata(userId = userId, tags = HashMap(tags))


    @Synchronized
    fun disableShake() {
        shakeEnabled = false
        unregisterShake()
    }


    fun showReportDialog() {
        val activity = ActivityTracker.current?.get() ?: return
        if (reportSheetShowing) return
        reportSheetShowing = true
        ReportBottomSheet.show(
            activity = activity,
            onSubmit = { description, imageBase64 ->
                reportManually(description, imageBase64)
                analyzeAndShow(description, imageBase64)
            },
            onDismiss = { reportSheetShowing = false }
        )
    }


    private fun analyzeAndShow(question: String, imageBase64: String?) {
        if (analyzeUrl == null) return
        val activity = ActivityTracker.current?.get() ?: return
        val progress = android.app.AlertDialog.Builder(activity)
            .setMessage("Analyzing… this can take a few seconds")
            .setCancelable(false)
            .create()
        progress.show()

        analyze(question, imageBase64) { result ->
            progress.dismiss()
            val message = when (result) {
                is AnalysisResult.Success -> result.analysis
                is AnalysisResult.Error -> "Analysis failed: ${result.message}"
            }
            val current = ActivityTracker.current?.get() ?: return@analyze
            android.app.AlertDialog.Builder(current)
                .setTitle("AI analysis")
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun reportManually(description: String, imageBase64: String? = null) {
        val store = reportStore ?: return
        val version = appVersion
        Thread {
            try {
                ManualReporter(store, version, ::collectCrashContext, ::currentMetadata)
                    .report(description, imageBase64)
                Log.i(TAG, "Manual report saved")
                uploadPendingReports()
            } catch (t: Throwable) {
                Log.w(TAG, "Could not save manual report", t)
            }
        }.start()
    }

    fun analyze(question: String, imageBase64: String? = null, onResult: (AnalysisResult) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        fun deliver(result: AnalysisResult) = main.post { onResult(result) }

        val url = analyzeUrl
        if (url == null) {
            deliver(AnalysisResult.Error("No analyze URL configured — pass analyzeUrl to DebuggerSDK.init()"))
            return
        }
        val key = apiKey
        val store = reportStore
        if (key == null || store == null) {
            deliver(AnalysisResult.Error("SDK not initialized"))
            return
        }
        val version = appVersion

        Thread {
            val result = try {
                val report = ManualReporter(store, version, ::collectCrashContext, ::currentMetadata)
                    .build(question, imageBase64)
                AnalysisClient(url, key).analyze(gson.toJson(report))
            } catch (t: Throwable) {
                AnalysisResult.Error(t.message ?: "Analysis failed")
            }
            deliver(result)
        }.start()
    }

    private fun collectCrashContext(): JsonObject {
        val collector = contextCollector ?: return JsonObject()
        val snapshot = collector.collectDeviceState()
        snapshot.put("logcat", collector.readLogcat(maxLines = 100))
        return JsonParser.parseString(snapshot.toString()).asJsonObject
    }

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

    private fun registerShake() {
        if (!shakeEnabled) return
        val sm = sensorManager ?: return
        val detector = shakeDetector ?: return
        val accelerometer = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) {
            Log.w(TAG, "No accelerometer on this device — shake-to-report disabled")
            return
        }
        val registered = sm.registerListener(detector, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        Log.d(TAG, "Shake detector registered=$registered")
    }

    private fun unregisterShake() {
        val sm = sensorManager ?: return
        val detector = shakeDetector ?: return
        sm.unregisterListener(detector)
    }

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
