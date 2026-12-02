package uz.antiradar

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object Config {
    /** Server manzili, masalan "http://1.2.3.4:8080". Bo'sh bo'lsa sinxronlash o'chiq. */
    const val SERVER_URL = ""
}

object CameraRepo {
    @Volatile
    var cameras: List<Camera> = emptyList()
        private set

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("cams", Context.MODE_PRIVATE)
        reload()
        sync()
    }

    private fun reload() {
        val all = mutableListOf<Camera>()
        val base = app.assets.open("cameras.json").bufferedReader().use { it.readText() }
        all += parse(base)
        all += parse(prefs.getString("gov", "[]") ?: "[]")
        all += parse(prefs.getString("osm", "[]") ?: "[]")
        all += parse(prefs.getString("synced", "[]") ?: "[]")
        all += parse(prefs.getString("user", "[]") ?: "[]")
        cameras = all.distinctBy { it.id }
        AppState.dbCount = cameras.size
    }

    private fun parse(json: String): List<Camera> {
        val out = mutableListOf<Camera>()
        val arr = try { JSONArray(json) } catch (e: Exception) { return out }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += Camera(
                id = o.getString("id"),
                lat = o.getDouble("lat"),
                lon = o.getDouble("lon"),
                type = o.optString("type", "user"),
                bearing = if (o.isNull("bearing") || !o.has("bearing")) null else o.getDouble("bearing"),
                speedLimit = if (o.isNull("speed_limit") || !o.has("speed_limit")) null else o.getInt("speed_limit")
            )
        }
        return out
    }

    /** Foydalanuvchi bosgan joyni qo'shadi (mahalliy + serverga). */
    fun addUser(lat: Double, lon: Double, bearing: Double?) {
        val arr = try { JSONArray(prefs.getString("user", "[]")) } catch (e: Exception) { JSONArray() }
        val o = JSONObject()
        o.put("id", "u" + System.currentTimeMillis())
        o.put("lat", lat)
        o.put("lon", lon)
        o.put("type", "user")
        if (bearing != null) o.put("bearing", bearing)
        arr.put(o)
        prefs.edit().putString("user", arr.toString()).apply()
        reload()
        post("/api/report", JSONObject().put("lat", lat).put("lon", lon).put("type", "user")
            .apply { if (bearing != null) put("bearing", bearing) })
    }

    /** O'zbekistondagi tezlik kameralarini OpenStreetMap'dan yuklaydi (internet kerak). */
    private fun syncOsm() {
        thread {
            val query = "[out:json][timeout:60];node[\"highway\"=\"speed_camera\"](37.1,55.9,45.7,73.3);out;"
            val hosts = listOf("https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter")
            for (h in hosts) {
                try {
                    val url = URL(h + "?data=" + java.net.URLEncoder.encode(query, "UTF-8"))
                    val c = url.openConnection() as HttpURLConnection
                    c.connectTimeout = 15000
                    c.readTimeout = 70000
                    c.setRequestProperty("User-Agent", "Antiradar/0.1")
                    val text = c.inputStream.bufferedReader().use { it.readText() }
                    val els = JSONObject(text).getJSONArray("elements")
                    val out = JSONArray()
                    for (i in 0 until els.length()) {
                        val e = els.getJSONObject(i)
                        if (!e.has("lat")) continue
                        val tags = e.optJSONObject("tags")
                        val o = JSONObject()
                        o.put("id", "osm" + e.getLong("id"))
                        o.put("lat", e.getDouble("lat"))
                        o.put("lon", e.getDouble("lon"))
                        o.put("type", "stationary")
                        val dir = tags?.optString("direction", "")?.toDoubleOrNull()
                        if (dir != null) o.put("bearing", dir)
                        out.put(o)
                    }
                    prefs.edit().putString("osm", out.toString()).apply()
                    reload()
                    return@thread
                } catch (e: Exception) {
                    // keyingi serverga o'tadi
                }
            }
        }
    }

    /** IIV rasmiy ro'yxati: stasionar radarlar jadvali (koordinatalari bilan). */
    private fun syncGov() {
        thread {
            try {
                val c = URL("https://gov.uz/oz/iiv/news/view/34435").openConnection() as HttpURLConnection
                c.connectTimeout = 20000
                c.readTimeout = 60000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) Antiradar/0.2")
                val html = c.inputStream.bufferedReader().use { it.readText() }
                val opts = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
                val rowRe = Regex("<tr[^>]*>(.*?)</tr>", opts)
                val cellRe = Regex("<t[dh][^>]*>(.*?)</t[dh]>", opts)
                val tagRe = Regex("<[^>]+>")
                val out = JSONArray()
                for (m in rowRe.findAll(html)) {
                    val cells = cellRe.findAll(m.groupValues[1])
                        .map { tagRe.replace(it.groupValues[1], "").replace("&nbsp;", " ").trim() }
                        .toList()
                    if (cells.size < 6) continue
                    var lat = cells[cells.size - 2].replace(',', '.').toDoubleOrNull() ?: continue
                    var lon = cells[cells.size - 1].replace(',', '.').toDoubleOrNull() ?: continue
                    if (lat > lon) { val t = lat; lat = lon; lon = t }
                    if (lat !in 36.0..46.0 || lon !in 55.0..74.0) continue
                    val o = JSONObject()
                    o.put("id", "gov" + (lat * 1e6).toLong() + "_" + (lon * 1e6).toLong())
                    o.put("lat", lat)
                    o.put("lon", lon)
                    o.put("type", "stationary")
                    out.put(o)
                }
                if (out.length() > 0) {
                    prefs.edit().putString("gov", out.toString()).apply()
                    reload()
                    AppState.syncInfo = "rasmiy ro'yxat yuklandi"
                } else {
                    AppState.syncInfo = "jadval topilmadi"
                }
            } catch (e: Exception) {
                AppState.syncInfo = "yuklash xatosi: " + e.javaClass.simpleName
            }
        }
    }

    fun sync() {
        syncGov()
        syncOsm()
        if (Config.SERVER_URL.isEmpty()) return
        thread {
            try {
                val c = URL(Config.SERVER_URL + "/api/cameras").openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                val text = c.inputStream.bufferedReader().use { it.readText() }
                parse(text) // noto'g'ri javobni saqlamaslik uchun tekshiruv
                prefs.edit().putString("synced", text).apply()
                reload()
            } catch (e: Exception) {
                // internet yo'q: mavjud baza bilan ishlayveradi
            }
        }
    }

    private fun post(path: String, body: JSONObject) {
        if (Config.SERVER_URL.isEmpty()) return
        thread {
            try {
                val c = URL(Config.SERVER_URL + path).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = 8000
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                c.inputStream.close()
            } catch (e: Exception) {
            }
        }
    }
}
