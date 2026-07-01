package com.aidebugger.demo

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.aidebugger.sdk.DebuggerSDK

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<TextView>(R.id.statusText).text =
            getString(R.string.sdk_status, DebuggerSDK.pendingReportCount())

        findViewById<Button>(R.id.btnNpe).setOnClickListener {
            val text: String? = null
            text!!.length // NullPointerException
        }

        findViewById<Button>(R.id.btnIllegalState).setOnClickListener {
            throw IllegalStateException("Demo crash: user tapped the IllegalStateException button")
        }

        findViewById<Button>(R.id.btnBackgroundThread).setOnClickListener {
            Thread {
                throw RuntimeException("Demo crash from a background thread")
            }.start()
        }

        findViewById<Button>(R.id.btnOutOfBounds).setOnClickListener {
            val list = listOf(1, 2, 3)
            list[10] // IndexOutOfBoundsException
        }

        // Same sheet the shake gesture opens — handy for testing on an emulator
        // where shaking isn't convenient.
        findViewById<Button>(R.id.btnManualReport).setOnClickListener {
            DebuggerSDK.showReportDialog()
        }

        // Flush pending reports to the backend on demand (otherwise upload only
        // runs on the next launch). Handy for testing the Phase B pipeline.
        findViewById<Button>(R.id.btnUpload).setOnClickListener {
            DebuggerSDK.uploadPendingReports()
            Toast.makeText(this, R.string.upload_started, Toast.LENGTH_SHORT).show()
            // Upload is asynchronous; give it a moment, then refresh the count.
            val status = findViewById<TextView>(R.id.statusText)
            status.postDelayed({
                status.text = getString(R.string.sdk_status, DebuggerSDK.pendingReportCount())
            }, 1500)
        }
    }
}
