package id.kprigamesholat

import android.app.*
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Bundle
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.*

class PrayerTrackingService : Service(), LocationListener {
    companion object {
        const val ACTION_UPDATE = "id.kprigamesholat.UPDATE"
        private const val CHANNEL = "game_sholat_location"
        private const val NOTIFICATION_ID = 410
        private const val MAX_DISTANCE = 20.0
        private const val REQUIRED_STAY_SECONDS = 300L
        private const val LATE_TOLERANCE_MIN = 30
        private const val PTS_ON_TIME = 27
        private const val PTS_LATE = 1
    }

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var locationManager: LocationManager
    private val prefs by lazy { getSharedPreferences("game_sholat", MODE_PRIVATE) }
    private var lat = 0.0
    private var lon = 0.0
    private var accuracy = 999f
    private var timings = mutableMapOf<String, Int>()
    private var mosques = mutableListOf<Mosque>()
    private var areaLabel = "Mencari lokasi..."
    private var nearestPrayer = "-"
    private var lastPrayerFetch = ""
    private var lastMosqueFetch = 0L
    private var stayStart = 0L
    private var stayMosque = ""
    private var lastTick = 0L
    private var score = 0

    data class Mosque(val id: String, val name: String, val lat: Double, val lon: Double, var distance: Double = 0.0)

    override fun onCreate() {
        super.onCreate()
        score = prefs.getInt("score", 0)
        createChannel()
        startForeground(NOTIFICATION_ID, notification("Menyiapkan pemantauan lokasi"))
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 2f, this)
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000L, 10f, this)
            } else {
                publish("Izin lokasi belum diberikan")
            }
        } catch (e: Exception) { publish("GPS belum siap: ${e.localizedMessage}") }
        return START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        if (accuracy <= 35 && location.accuracy > accuracy * 2.5f) return
        if (location.accuracy <= accuracy || location.accuracy <= 25f || lat == 0.0) {
            lat = location.latitude
            lon = location.longitude
            accuracy = min(accuracy, location.accuracy)
        }
        val now = System.currentTimeMillis()
        if (timings.isEmpty() || lastPrayerFetch != dayKey()) {
            lastPrayerFetch = dayKey()
            executor.execute { fetchPrayerTimes() }
        }
        if (now - lastMosqueFetch > 15 * 60 * 1000L || mosques.isEmpty()) {
            lastMosqueFetch = now
            executor.execute { fetchAreaAndMosques() }
        }
        recalculateDistances()
        evaluatePrayer()
        evaluateStay()
        publish("Lokasi: %.5f, %.5f (akurasi ±%.0f m)\nWilayah: %s".format(lat, lon, accuracy, areaLabel))
    }

    private fun evaluatePrayer() {
        if (timings.isEmpty()) return
        val c = Calendar.getInstance()
        val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val candidates = timings.mapNotNull { (key, minute) ->
            val after = (nowMin - minute + 1440) % 1440
            val diff = min(after, 1440 - after)
            Triple(key, minute, diff)
        }
        val selected = candidates.filter { ((nowMin - it.second + 1440) % 1440) <= 240 }
            .minByOrNull { (nowMin - it.second + 1440) % 1440 } ?: candidates.minByOrNull { it.third }
        nearestPrayer = selected?.let { "${label(it.first)} (${it.third} menit)" } ?: "-"
    }

    private fun evaluateStay() {
        val nearest = mosques.minByOrNull { it.distance } ?: return
        val inside = nearest.distance <= MAX_DISTANCE
        val now = System.currentTimeMillis()
        if (!inside) {
            stayStart = 0L; stayMosque = ""; lastTick = now
            return
        }
        if (stayMosque != nearest.id) {
            stayMosque = nearest.id; stayStart = now; lastTick = now
        } else if (lastTick == 0L) lastTick = now
        // Require continuous observation for five minutes; a gap larger than 15 seconds resets verification.
        if (now - lastTick > 15000L) stayStart = now
        lastTick = now
        if (now - stayStart >= REQUIRED_STAY_SECONDS * 1000L) {
            val key = "${dayKey()}_${nearestPrayerKey()}"
            if (nearestPrayerKey().isNotBlank() && !prefs.getBoolean(key, false)) {
                val diff = nearestPrayerDiff()
                val points = if (diff <= LATE_TOLERANCE_MIN) PTS_ON_TIME else PTS_LATE
                score += points
                prefs.edit().putInt("score", score).putBoolean(key, true).apply()
                publish("Poin +$points berhasil dicatat di ${nearest.name}")
            }
            stayStart = now
        }
    }

    private fun nearestPrayerKey(): String {
        if (timings.isEmpty()) return ""
        val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        return timings.minByOrNull { (_, v) -> min((now-v+1440)%1440, (v-now+1440)%1440) }?.key ?: ""
    }
    private fun nearestPrayerDiff(): Int {
        val key = nearestPrayerKey()
        val p = timings[key] ?: return 999
        val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        val elapsed = (now - p + 1440) % 1440
        return min(elapsed, 1440 - elapsed)
    }

    private fun recalculateDistances() {
        mosques.forEach { it.distance = distance(lat, lon, it.lat, it.lon) }
        mosques.sortBy { it.distance }
    }

    private fun fetchPrayerTimes() {
        try {
            val date = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
            val json = JSONObject(get("https://api.aladhan.com/v1/timings/$date?latitude=$lat&longitude=$lon&method=20"))
            val t = json.getJSONObject("data").getJSONObject("timings")
            val next = mutableMapOf<String, Int>()
            listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha").forEach { key ->
                val value = t.getString(key).take(5)
                val p = value.split(":")
                next[key] = p[0].toInt() * 60 + p[1].toInt()
            }
            timings = next
            publish("Jadwal sholat berhasil diperbarui")
        } catch (_: Exception) { publish("Gagal mengambil jadwal sholat. Periksa internet.") }
    }

    private fun fetchAreaAndMosques() {
        try {
            val reverse = JSONObject(get("https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$lat&lon=$lon&zoom=16"))
            val a = reverse.optJSONObject("address") ?: JSONObject()
            areaLabel = listOf(a.optString("road"), a.optString("suburb", a.optString("village")),
                a.optString("city_district", a.optString("district")), a.optString("city", a.optString("town")))
                .filter { it.isNotBlank() }.take(3).joinToString(", ")
            val query = "[out:json][timeout:14];(nwr[amenity=place_of_worship](around:3000,$lat,$lon);nwr[building=mosque](around:3000,$lat,$lon);nwr[name~\"masjid|musala|mushola\",i](around:3000,$lat,$lon););out center 50;"
            val encoded = URLEncoder.encode(query, "UTF-8")
            val data = JSONObject(post("https://overpass-api.de/api/interpreter", "data=$encoded"))
            val elements = data.optJSONArray("elements") ?: JSONArray()
            val found = mutableListOf<Mosque>()
            for (i in 0 until elements.length()) {
                val e = elements.getJSONObject(i)
                val center = e.optJSONObject("center")
                val ml = if (e.has("lat")) e.optDouble("lat") else center?.optDouble("lat") ?: 0.0
                val mn = if (e.has("lon")) e.optDouble("lon") else center?.optDouble("lon") ?: 0.0
                if (ml == 0.0 || mn == 0.0) continue
                val tags = e.optJSONObject("tags") ?: JSONObject()
                found.add(Mosque(e.optString("id", i.toString()), tags.optString("name", "Masjid / Musala"), ml, mn))
            }
            if (found.isNotEmpty()) mosques = found
            recalculateDistances()
            publish("Data masjid diperbarui")
        } catch (_: Exception) { publish("Data masjid belum dapat dimuat. Coba lagi nanti.") }
    }

    private fun get(url: String): String = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 12000; readTimeout = 15000
        setRequestProperty("User-Agent", "GameSholatRealLife/1.0 (Android)")
        inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
    }
    private fun post(url: String, body: String): String = (URL(url).openConnection() as HttpURLConnection).run {
        requestMethod = "POST"; doOutput = true; connectTimeout = 12000; readTimeout = 18000
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        setRequestProperty("User-Agent", "GameSholatRealLife/1.0 (Android)")
        outputStream.use { it.write(body.toByteArray()) }
        inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
    }

    private fun publish(message: String) {
        val times = listOf("Fajr" to "Subuh", "Dhuhr" to "Dzuhur", "Asr" to "Ashar", "Maghrib" to "Maghrib", "Isha" to "Isya")
            .joinToString("\n") { (k, v) -> "$v    ${timings[k]?.let { "%02d:%02d".format(it/60,it%60) } ?: "--:--"}" }
        val mosque = mosques.minByOrNull { it.distance }?.let { "${it.name} (${it.distance.roundToInt()} m)" } ?: "-"
        val intent = Intent(ACTION_UPDATE).setPackage(packageName)
            .putExtra("status", "$message\n$areaLabel\nGPS ±${accuracy.roundToInt()} m")
            .putExtra("score", score).putExtra("prayer", nearestPrayer)
            .putExtra("mosque", mosque).putExtra("times", times)
        sendBroadcast(intent)
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, notification("Poin $score • $nearestPrayer"))
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL).setContentTitle("Game Sholat Real-Life")
            .setContentText(text).setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true).setOnlyAlertOnce(true).build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Pemantauan lokasi Game Sholat", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }
    private fun dayKey() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun label(k: String) = mapOf("Fajr" to "Subuh", "Dhuhr" to "Dzuhur", "Asr" to "Ashar", "Maghrib" to "Maghrib", "Isha" to "Isya")[k] ?: k
    private fun distance(a: Double, b: Double, c: Double, d: Double): Double {
        val r = 6371000.0
        val x = Math.toRadians(c-a); val y = Math.toRadians(d-b)
        val h = sin(x/2).pow(2) + cos(Math.toRadians(a))*cos(Math.toRadians(c))*sin(y/2).pow(2)
        return 2*r*asin(sqrt(h))
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { publish("GPS dimatikan") }
    @Deprecated("Deprecated in Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        executor.shutdownNow()
        super.onDestroy()
    }
}
