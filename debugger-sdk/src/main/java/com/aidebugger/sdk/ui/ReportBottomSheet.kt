package com.aidebugger.sdk.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import com.aidebugger.sdk.R
import com.google.android.material.bottomsheet.BottomSheetDialog

internal object ReportBottomSheet {

    private const val TAG = "AIDebugger"

    fun show(activity: Activity, onSubmit: (String, String?) -> Unit, onDismiss: () -> Unit) {
        if (activity.isFinishing) {
            onDismiss()
            return
        }
        try {
            val view = activity.layoutInflater.inflate(R.layout.aidebugger_report_sheet, null)
            val dialog = BottomSheetDialog(activity)
            dialog.setContentView(view)
            dialog.setOnDismissListener { onDismiss() }

            val input = view.findViewById<EditText>(R.id.aidebugger_description)
            val preview = view.findViewById<ImageView>(R.id.aidebugger_image_preview)
            val attach = view.findViewById<Button>(R.id.aidebugger_attach)

            // Held here until the user taps Send.
            var imageBase64: String? = null

            attach.setOnClickListener {
                ImagePicker.launch(activity) { base64 ->
                    // Delivered on the main thread by ImagePickerActivity.
                    imageBase64 = base64
                    if (base64 != null) {
                        showPreview(preview, base64)
                        attach.setText(R.string.aidebugger_change_image)
                    }
                }
            }

            view.findViewById<Button>(R.id.aidebugger_cancel).setOnClickListener { dialog.dismiss() }
            view.findViewById<Button>(R.id.aidebugger_send).setOnClickListener {
                onSubmit(input.text?.toString()?.trim().orEmpty(), imageBase64)
                Toast.makeText(activity, R.string.aidebugger_report_sent, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }

            dialog.show()
        } catch (t: Throwable) {
            Log.w(TAG, "Could not show report sheet", t)
            onDismiss()
        }
    }

    private fun showPreview(preview: ImageView, base64: String) {
        try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
            preview.setImageBitmap(bitmap)
            preview.visibility = View.VISIBLE
        } catch (t: Throwable) {
            Log.w(TAG, "Could not show image preview", t)
        }
    }
}
