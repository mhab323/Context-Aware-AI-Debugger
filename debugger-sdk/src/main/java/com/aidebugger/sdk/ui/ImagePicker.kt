package com.aidebugger.sdk.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Static hand-off between whoever launches the picker (the report sheet) and the
 * transparent [ImagePickerActivity] that actually runs it. A library can't hook
 * into the host Activity's onActivityResult, so we route the pick through our own
 * Activity and deliver the encoded image back through this bridge.
 */
internal object ImagePicker {

    @Volatile
    private var callback: ((String?) -> Unit)? = null

    /** [onResult] receives the base64 JPEG, or null if the user cancelled / it failed. */
    fun launch(context: Context, onResult: (String?) -> Unit) {
        callback = onResult
        context.startActivity(Intent(context, ImagePickerActivity::class.java))
    }

    internal fun deliver(base64: String?) {
        val cb = callback
        callback = null
        cb?.invoke(base64)
    }
}

/**
 * Transparent Activity that opens the system image picker, encodes the chosen
 * image off the main thread, and hands it back through [ImagePicker].
 */
internal class ImagePickerActivity : Activity() {

    private companion object {
        const val TAG = "AIDebugger"
        const val REQUEST_PICK = 0xA1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(intent, REQUEST_PICK)
        } catch (t: Throwable) {
            Log.w(TAG, "No image picker available", t)
            finishWith(null)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK || uri == null) {
            finishWith(null)
            return
        }
        // Encode off the main thread; the read grant is valid for this Activity.
        Thread {
            val base64 = ImageEncoder.encode(contentResolver, uri)
            runOnUiThread { finishWith(base64) }
        }.start()
    }

    private fun finishWith(base64: String?) {
        ImagePicker.deliver(base64)
        finish()
        overridePendingTransition(0, 0)
    }
}
