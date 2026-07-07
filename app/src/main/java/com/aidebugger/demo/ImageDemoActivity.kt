package com.aidebugger.demo

import android.os.Bundle
import android.util.Log
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.aidebugger.sdk.DebuggerSDK

/**
 * Demo screen for the presentation. It shows a "product banner" loaded from a
 * local drawable — but [IMAGE_NAME] is deliberately misspelled, so the resource
 * lookup fails and nothing shows. Ask the AI "why isn't the image loading?" and
 * it diagnoses the missing resource; then fix [IMAGE_NAME] to "cr7" (the real
 * drawable, res/drawable/cr7.jpg) and the image appears — a live before/after.
 */
class ImageDemoActivity : AppCompatActivity() {

    private companion object {
        const val TAG = "AIDebuggerDemo"

        // BUG (on purpose): the real drawable is res/drawable/cr7.jpg, so the
        // correct name is "cr7". This typo makes the lookup return 0 (not found).
        // THE FIX shown in the demo: change this to "cr7".
        const val IMAGE_NAME = "cr7"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_image_demo)
        loadBanner(
            findViewById(R.id.demoImage),
            findViewById(R.id.demoImageStatus),
        )
    }

    private fun loadBanner(image: ImageView, status: TextView) {
        val resId = resources.getIdentifier(IMAGE_NAME, "drawable", packageName)
        if (resId == 0) {
            Log.e(TAG, "Drawable '$IMAGE_NAME' not found (getIdentifier returned 0); banner cannot be shown")
            // Labeled breadcrumb so a manual report points the AI straight at the
            // image problem instead of unrelated earlier logs.
            DebuggerSDK.logTag(
                "image_load_error",
                "drawable resource '$IMAGE_NAME' not found (getIdentifier returned 0)",
            )
            image.setImageResource(android.R.drawable.ic_menu_report_image)
            status.text = getString(R.string.image_demo_failed, "drawable '$IMAGE_NAME' not found")
            return
        }
        Log.i(TAG, "Loaded drawable '$IMAGE_NAME' (resId=$resId)")
        image.setImageResource(resId)
        status.setText(R.string.image_demo_ok)
    }
}
