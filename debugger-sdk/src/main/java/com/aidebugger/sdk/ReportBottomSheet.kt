package com.aidebugger.sdk

import android.app.Activity
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * The shake-to-report UI: a Material [BottomSheetDialog] with a free-text
 * description field and Send / Cancel buttons. Shown by [DebuggerSDK] when a
 * shake is detected (or the host app calls [DebuggerSDK.showReportDialog]).
 *
 * Uses the Activity's own theme, which must descend from a Material/AppCompat
 * theme for the bottom sheet to inflate — true of any Material3 host app such
 * as the demo.
 */
internal object ReportBottomSheet {

    private const val TAG = "AIDebugger"

    /**
     * @param onSubmit  invoked with the (possibly empty) trimmed description
     *                  when the user taps Send.
     * @param onDismiss invoked once when the sheet goes away for any reason, so
     *                  the caller can clear its "already showing" guard.
     */
    fun show(activity: Activity, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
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
            view.findViewById<Button>(R.id.aidebugger_cancel).setOnClickListener { dialog.dismiss() }
            view.findViewById<Button>(R.id.aidebugger_send).setOnClickListener {
                onSubmit(input.text?.toString()?.trim().orEmpty())
                Toast.makeText(activity, R.string.aidebugger_report_sent, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }

            dialog.show()
        } catch (t: Throwable) {
            // The report UI is a convenience: never let it crash the host app.
            Log.w(TAG, "Could not show report sheet", t)
            onDismiss()
        }
    }
}
