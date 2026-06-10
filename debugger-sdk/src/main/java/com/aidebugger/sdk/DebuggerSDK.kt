package com.aidebugger.sdk

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import java.io.File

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
    private var pendingDir: File? = null

    /**
     * Initializes the SDK: stores the application context and API key,
     * installs the crash handler, and scans for crash reports saved during
     * previous runs. Safe to call more than once — subsequent calls are no-ops.
     */
    @Synchronized
    fun init(context: Context, apiKey: String) {
        if (initialized) {
            Log.d(TAG, "init() called again — already initialized, ignoring")
            return
        }

        val app = context.applicationContext
        appContext = app
        this.apiKey = apiKey

        val dir = File(app.filesDir, PENDING_DIR_NAME)
        pendingDir = dir

        val appVersion = try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }

        // Wrap (don't replace) the existing default handler so the system's
        // normal crash dialog / process teardown still happens after we save.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous !is CrashHandler) {
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(dir, appVersion, previous))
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

    /** Attaches a custom key/value tag to future reports. */
    fun logTag(key: String, value: String) {
        // TODO(phase 2): store tags and include them in crash/manual reports.
    }

    /** Associates reports with a user identifier. */
    fun setUserData(userId: String) {
        // TODO(phase 2): persist user id and attach it to reports.
    }

    /** Disables the shake-to-report gesture. */
    fun disableShake() {
        // TODO(phase 3): unregister the shake detector once it exists.
    }

    /**
     * Next-launch pickup: scan the pending directory and log a summary of
     * every crash saved by a previous run.
     */
    private fun processPendingReports(dir: File) {
        val files = dir.listFiles { f -> f.extension == "json" } ?: return
        if (files.isEmpty()) {
            Log.i(TAG, "No pending crash reports found")
            return
        }

        Log.i(TAG, "Found ${files.size} pending crash report(s)")
        for (file in files) {
            try {
                val report = gson.fromJson(file.readText(), CrashReport::class.java)
                Log.i(
                    TAG,
                    "Pending crash ${report.id}: ${report.exceptionType} " +
                        "(\"${report.exceptionMessage}\") on thread '${report.threadName}' " +
                        "at ${report.timestamp}"
                )
                // TODO(phase 4): upload the report to the AI analysis backend here,
                // and delete the file only after a successful upload. Files are
                // intentionally kept for now so they can be inspected manually.
            } catch (e: Exception) {
                Log.w(TAG, "Could not read pending report ${file.name}", e)
            }
        }
    }
}
