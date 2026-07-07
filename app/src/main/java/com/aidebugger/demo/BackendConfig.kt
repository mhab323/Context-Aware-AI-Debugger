package com.aidebugger.demo

import android.os.Build

/**
 * Picks the backend base URL automatically: `10.0.2.2` (the host loopback alias)
 * on the emulator, or [BuildConfig.DEV_HOST] on a physical device.
 *
 * [BuildConfig.DEV_HOST] is the dev machine's LAN IP, auto-detected by Gradle at
 * build time (see `app/build.gradle.kts`). Rebuild after switching networks to
 * refresh it. The phone must be on the same Wi-Fi and port 8080 open on the host.
 */
object BackendConfig {

    private const val PORT = 8080

    private val host: String
        get() = if (isEmulator()) "10.0.2.2" else BuildConfig.DEV_HOST

    private fun baseUrl(): String = "http://$host:$PORT"

    fun reportsUrl(): String = baseUrl() + "/reports"

    fun analyzeUrl(): String = baseUrl() + "/analyze"

    private fun isEmulator(): Boolean {
        val fp = Build.FINGERPRINT
        return fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            fp.contains("emulator", ignoreCase = true) ||
            Build.MODEL.contains("google_sdk") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK built for") ||
            Build.MANUFACTURER.contains("Genymotion") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu") ||
            Build.PRODUCT == "google_sdk" ||
            Build.PRODUCT.startsWith("sdk_gphone") ||
            (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
    }
}
