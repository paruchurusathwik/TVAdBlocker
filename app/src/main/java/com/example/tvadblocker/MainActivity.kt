package com.example.tvadblocker

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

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
            setPadding(80, 80, 80, 80)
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

        layout.addView(startBtn)
        layout.addView(stopBtn)
        setContentView(layout)
        startBtn.requestFocus()
    }
}
