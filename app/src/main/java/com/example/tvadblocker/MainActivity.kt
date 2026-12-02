package com.example.tvadblocker

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var counterText: TextView
    private lateinit var detailsText: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val updateRunnable = object : Runnable {
        override fun run() {
            val running = AdBlockVpnService.isVpnRunning
            statusText.text = if (running) "Status: ACTIVE" else "Status: STOPPED"
            statusText.setTextColor(if (running) Color.parseColor("#4CAF50") else Color.parseColor("#F44336"))
            counterText.text = "Ads Blocked: ${AdBlockVpnService.blockedCount.get()}"
            detailsText.text = "Blocklist Size: ${AdBlockVpnService.loadedDomainsCount} domains\nLast Blocked: ${AdBlockVpnService.lastBlockedDomain}"
            handler.postDelayed(this, 1000)
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startService(Intent(this, AdBlockVpnService::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(80, 60, 80, 60)
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val titleText = TextView(this).apply {
            text = "TV AdBlocker"
            textSize = 32f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 24)
        }

        statusText = TextView(this).apply {
            textSize = 20f
            setPadding(0, 0, 0, 16)
        }

        counterText = TextView(this).apply {
            textSize = 28f
            setTextColor(Color.parseColor("#64B5F6"))
            setPadding(0, 0, 0, 16)
        }

        detailsText = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, 32)
        }

        val startBtn = Button(this).apply {
            text = "Start TV AdBlocker"
            setOnClickListener {
                val intent = VpnService.prepare(this@MainActivity)
                if (intent != null) {
                    vpnPermissionLauncher.launch(intent)
                } else {
                    startService(Intent(this@MainActivity, AdBlockVpnService::class.java))
                }
            }
        }

        val stopBtn = Button(this).apply {
            text = "Stop TV AdBlocker"
            setOnClickListener {
                val intent = Intent(this@MainActivity, AdBlockVpnService::class.java).apply {
                    action = "STOP"
                }
                startService(intent)
            }
        }

        layout.addView(titleText)
        layout.addView(statusText)
        layout.addView(counterText)
        layout.addView(detailsText)
        layout.addView(startBtn)
        layout.addView(stopBtn)
        setContentView(layout)
        startBtn.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        handler.post(updateRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(updateRunnable)
    }
}
