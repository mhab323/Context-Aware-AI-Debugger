package com.aidebugger.demo

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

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
        findViewById<Button>(R.id.btnNpe).setOnClickListener {
            val text: String? = null
            text!!.length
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
            list[10]
        }

        findViewById<Button>(R.id.btnImageDemo).setOnClickListener {
            startActivity(Intent(this, ImageDemoActivity::class.java))
        }
    }
}
