package com.local.tgbridge

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val info = TextView(this).apply {
            text = "Локальный прокси SOCKS5\n127.0.0.1 : 1080"
            textSize = 18f
            gravity = Gravity.CENTER
        }

        val btnStart = Button(this).apply {
            text = "Включить прокси"
            setOnClickListener {
                val intent = Intent(this@MainActivity, ProxyService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
            }
        }

        val btnStop = Button(this).apply {
            text = "Остановить"
            setOnClickListener {
                stopService(Intent(this@MainActivity, ProxyService::class.java))
            }
        }

        layout.addView(info)
        layout.addView(btnStart)
        layout.addView(btnStop)
        setContentView(layout)
    }
}
