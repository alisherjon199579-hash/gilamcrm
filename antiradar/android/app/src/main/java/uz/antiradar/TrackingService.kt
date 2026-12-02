package uz.antiradar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import java.util.Locale

object AppState {
    @Volatile var running = false
    @Volatile var speedKmh = 0
    @Volatile var dbCount = 0
    @Volatile var syncInfo = "yuklanmoqda..."
    @Volatile var info = "GPS kutilmoqda..."
    @Volatile var lat = 0.0
    @Volatile var lon = 0.0
    @Volatile var bearing: Double? = null
}

class TrackingService : Service(), LocationListener, TextToSpeech.OnInitListener {
    private lateinit var lm: LocationManager
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private lateinit var engine: AlertEngine

    override fun onCreate() {
        super.onCreate()
        CameraRepo.init(this)
        engine = AlertEngine { CameraRepo.cameras }
        tts = TextToSpeech(this, this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("track", "Antiradar", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, "track")
            .setContentTitle("Antiradar ishlayapti")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(1, n)
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this)
            AppState.running = true
        } catch (e: SecurityException) {
            AppState.info = "GPS ruxsati yo'q"
            stopSelf()
        }
        return START_STICKY
    }

    override fun onLocationChanged(loc: Location) {
        val speed = if (loc.hasSpeed()) loc.speed.toDouble() else 0.0
        AppState.speedKmh = (speed * 3.6).toInt()
        AppState.lat = loc.latitude
        AppState.lon = loc.longitude
        AppState.bearing = if (loc.hasBearing()) loc.bearing.toDouble() else null

        val heading = AppState.bearing
        if (heading == null) {
            AppState.info = "Yo'nalish aniqlanmoqda..."
            return
        }
        val a = engine.update(loc.latitude, loc.longitude, speed, heading)
        if (a == null) {
            AppState.info = "Yo'l ochiq"
        } else {
            val m = (a.distance / 10).toInt() * 10
            AppState.info = "Radar: $m m oldinda"
            if (a.isNew) speak("Diqqat, radar $m metr oldinda")
        }
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "alert")
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        // O'zbek tili o'rnatilmagan bo'lsa, rus tiliga o'tadi
        var r = tts?.setLanguage(Locale("uz"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            r = tts?.setLanguage(Locale("ru"))
        }
        ttsReady = true
    }

    override fun onDestroy() {
        lm.removeUpdates(this)
        tts?.shutdown()
        AppState.running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
