package uz.antiradar

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var speedView: TextView
    private lateinit var infoView: TextView
    private lateinit var toggle: Button
    private lateinit var dbView: TextView

    private val tick = object : Runnable {
        override fun run() {
            speedView.text = "${AppState.speedKmh} km/soat"
            infoView.text = if (AppState.running) AppState.info else "O'chiq"
            dbView.text = "Bazada: ${AppState.dbCount} ta kamera (${AppState.syncInfo})"
            toggle.text = if (AppState.running) "To'xtatish" else "Boshlash"
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CameraRepo.init(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.parseColor("#101418"))
        }
        speedView = TextView(this).apply {
            textSize = 44f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        infoView = TextView(this).apply {
            textSize = 26f
            setTextColor(Color.parseColor("#7CE0A3"))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 64)
        }
        dbView = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#9AA5B1"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }
        toggle = Button(this).apply {
            textSize = 20f
            setOnClickListener { onToggle() }
        }
        val add = Button(this).apply {
            text = "Radar qo'shish (shu joyga)"
            textSize = 18f
            setOnClickListener { onAdd() }
        }
        root.addView(speedView)
        root.addView(infoView)
        root.addView(dbView)
        root.addView(toggle)
        root.addView(add)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun onToggle() {
        if (AppState.running) {
            stopService(Intent(this, TrackingService::class.java))
            AppState.running = false
            return
        }
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startTracking()
        } else {
            requestPermissions(perms.toTypedArray(), 1)
        }
    }

    private fun startTracking() {
        startForegroundService(Intent(this, TrackingService::class.java))
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startTracking()
        } else {
            Toast.makeText(this, "GPS ruxsati kerak", Toast.LENGTH_LONG).show()
        }
    }

    private fun onAdd() {
        if (!AppState.running || AppState.lat == 0.0) {
            Toast.makeText(this, "Avval Boshlash tugmasini bosing", Toast.LENGTH_SHORT).show()
            return
        }
        CameraRepo.addUser(AppState.lat, AppState.lon, AppState.bearing)
        Toast.makeText(this, "Radar qo'shildi", Toast.LENGTH_SHORT).show()
    }
}
