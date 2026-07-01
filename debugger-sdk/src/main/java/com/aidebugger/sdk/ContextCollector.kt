package com.aidebugger.sdk

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * Tracks the current foreground Activity. Updated from the
 * ActivityLifecycleCallbacks that [DebuggerSDK.init] registers; held as a
 * WeakReference so the SDK never leaks an Activity.
 */
internal object ActivityTracker {
    @Volatile
    var current: WeakReference<Activity>? = null
}

/**
 * Collects a snapshot of device state at a point in time — used both when a
 * crash happens (embedded in the crash report) and on demand from the host app.
 *
 * Every collector runs in its own try/catch: one failing source must not lose
 * the rest of the snapshot. A failed section reports "unavailable" instead.
 */
class ContextCollector(private val context: Context) {

    private companion object {
        const val TAG = "AIDebugger"
        const val UNAVAILABLE = "unavailable"
        const val LOGCAT_TIMEOUT_MS = 2000L
    }

    /**
     * Snapshot of memory, battery, network, device/app info and the current
     * foreground screen. Cheap, synchronous and permission-free (except
     * ACCESS_NETWORK_STATE, declared in the SDK manifest).
     */
    fun collectDeviceState(): JSONObject = JSONObject().apply {
        put("memory", collectMemoryInfo())
        put("battery", collectBatteryInfo())
        put("network", collectNetworkType())
        put("device", collectDeviceInfo())
        put("app", collectAppInfo())
        put("currentScreen", collectCurrentScreen())
    }

    /**
     * System-wide memory pressure (ActivityManager.MemoryInfo) plus the app's
     * own heap usage via [Runtime].
     */
    private fun collectMemoryInfo(): Any = runSection("memory") {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val runtime = Runtime.getRuntime()
        JSONObject().apply {
            put("availMem", memInfo.availMem)
            put("totalMem", memInfo.totalMem)
            put("lowMemory", memInfo.lowMemory)
            put("appUsedMem", runtime.totalMemory() - runtime.freeMemory())
        }
    }

    /**
     * Battery level (%) and charging state, read from the sticky
     * ACTION_BATTERY_CHANGED broadcast: passing a null receiver just returns
     * the last sticky Intent — no registration, no extra permission.
     */
    private fun collectBatteryInfo(): Any = runSection("battery") {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        JSONObject().apply {
            put("level", if (level >= 0 && scale > 0) level * 100 / scale else JSONObject.NULL)
            put(
                "isCharging",
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            )
        }
    }

    /**
     * Active network transport as "WIFI" / "CELLULAR" / "NONE".
     * Requires ACCESS_NETWORK_STATE (declared in the SDK manifest).
     */
    private fun collectNetworkType(): Any = runSection("network") {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "NONE"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            else -> "NONE"
        }
    }

    /** Hardware and OS identity from [Build] — static, permission-free fields. */
    private fun collectDeviceInfo(): Any = runSection("device") {
        JSONObject().apply {
            put("model", Build.MODEL ?: UNAVAILABLE)
            put("manufacturer", Build.MANUFACTURER ?: UNAVAILABLE)
            put("sdkInt", Build.VERSION.SDK_INT)
            put("osVersion", Build.VERSION.RELEASE ?: UNAVAILABLE)
        }
    }

    /** Host app identity: package name and versionName from PackageManager. */
    private fun collectAppInfo(): Any = runSection("app") {
        val packageName = context.packageName
        JSONObject().apply {
            put("packageName", packageName)
            put(
                "versionName",
                context.packageManager.getPackageInfo(packageName, 0).versionName ?: UNAVAILABLE
            )
        }
    }

    /**
     * Simple class name of the foreground Activity, tracked by the lifecycle
     * callbacks installed in [DebuggerSDK.init].
     */
    private fun collectCurrentScreen(): Any = runSection("currentScreen") {
        ActivityTracker.current?.get()?.javaClass?.simpleName ?: UNAVAILABLE
    }

    /**
     * Isolation boundary for one snapshot section: any exception is logged
     * and converted to "unavailable" so the other sections still make it
     * into the report.
     */
    private inline fun runSection(name: String, block: () -> Any): Any = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "Could not collect $name info", e)
        UNAVAILABLE
    }

    /**
     * Dumps the most recent [maxLines] of this app's logcat output as one
     * string ("logcat -d" exits after dumping, it does not stream). On modern
     * Android only the host app's own logs are visible — that is expected.
     *
     * Guarded against hangs: the stream is read on a helper thread joined
     * with a timeout, so a stuck logcat process can never block the caller —
     * this also runs inside the crash handler. Returns "" on any failure.
     */
    fun readLogcat(maxLines: Int = 200): String {
        return try {
            val process = ProcessBuilder("logcat", "-d", "-v", "time", "-t", maxLines.toString())
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val reader = Thread {
                try {
                    process.inputStream.bufferedReader().forEachLine { output.appendLine(it) }
                } catch (_: Exception) {
                    // Stream closed by destroy() below — partial output is fine.
                }
            }
            reader.start()
            reader.join(LOGCAT_TIMEOUT_MS)
            if (reader.isAlive) {
                Log.w(TAG, "logcat read timed out after ${LOGCAT_TIMEOUT_MS}ms, killing process")
                process.destroy()
                reader.join(500)
            }
            output.toString()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read logcat", e)
            ""
        }
    }
}
