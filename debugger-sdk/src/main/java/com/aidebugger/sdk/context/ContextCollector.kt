package com.aidebugger.sdk.context

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import com.aidebugger.sdk.ui.ActivityTracker
import org.json.JSONObject
class ContextCollector(private val context: Context) {

    private companion object {
        const val TAG = "AIDebugger"
        const val UNAVAILABLE = "unavailable"
        const val LOGCAT_TIMEOUT_MS = 2000L
    }

    fun collectDeviceState(): JSONObject = JSONObject().apply {
        put("memory", collectMemoryInfo())
        put("battery", collectBatteryInfo())
        put("network", collectNetworkType())
        put("device", collectDeviceInfo())
        put("app", collectAppInfo())
        put("currentScreen", collectCurrentScreen())
    }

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

    private fun collectDeviceInfo(): Any = runSection("device") {
        JSONObject().apply {
            put("model", Build.MODEL ?: UNAVAILABLE)
            put("manufacturer", Build.MANUFACTURER ?: UNAVAILABLE)
            put("sdkInt", Build.VERSION.SDK_INT)
            put("osVersion", Build.VERSION.RELEASE ?: UNAVAILABLE)
        }
    }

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

    private fun collectCurrentScreen(): Any = runSection("currentScreen") {
        ActivityTracker.current?.get()?.javaClass?.simpleName ?: UNAVAILABLE
    }

    private inline fun runSection(name: String, block: () -> Any): Any = try {
        block()
    } catch (e: Exception) {
        Log.w(TAG, "Could not collect $name info", e)
        UNAVAILABLE
    }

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
