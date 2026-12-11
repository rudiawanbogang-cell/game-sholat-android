package id.kprigamesholat

import android.Manifest
import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var score: TextView
    private lateinit var nearestPrayer: TextView
    private lateinit var nearestMosque: TextView
    private lateinit var prayerTimes: TextView
    private val requestCode = 71

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent ?: return
            status.text = intent.getStringExtra("status") ?: status.text
            score.text = "Poin: ${intent.getIntExtra("score", 0)}"
            nearestPrayer.text = intent.getStringExtra("prayer") ?: "-"
            nearestMosque.text = intent.getStringExtra("mosque") ?: "-"
            prayerTimes.text = intent.getStringExtra("times") ?: prayerTimes.text
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        score = findViewById(R.id.score)
        nearestPrayer = findViewById(R.id.nearestPrayer)
        nearestMosque = findViewById(R.id.nearestMosque)
        prayerTimes = findViewById(R.id.prayerTimes)
        findViewById<Button>(R.id.startButton).setOnClickListener { checkPermissionsAndStart() }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(PrayerTrackingService.ACTION_UPDATE)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
    }

    private fun checkPermissionsAndStart() {
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), requestCode)
        else startTracking()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == this.requestCode && grantResults.isNotEmpty() &&
            grantResults.any { it == PackageManager.PERMISSION_GRANTED }) startTracking()
        else status.text = "Izin lokasi diperlukan agar aplikasi dapat bekerja."
    }

    private fun startTracking() {
        val intent = Intent(this, PrayerTrackingService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        status.text = "Pemantauan lokasi sedang diaktifkan..."
    }
}
