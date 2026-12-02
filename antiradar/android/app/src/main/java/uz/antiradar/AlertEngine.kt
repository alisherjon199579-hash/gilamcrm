package uz.antiradar

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Camera(
    val id: String,
    val lat: Double,
    val lon: Double,
    val type: String,
    val bearing: Double?,
    val speedLimit: Int?
)

data class Alert(val camera: Camera, val distance: Double, val isNew: Boolean)

object Geo {
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }
}

/** Haydovchi yo'nalishida oldinda turgan eng yaqin kamerani topadi. */
class AlertEngine(private val cameras: () -> List<Camera>) {
    private val announced = mutableSetOf<String>()

    fun update(lat: Double, lon: Double, speedMps: Double, heading: Double): Alert? {
        if (speedMps < 3.0) return null // sekin yurishda yo'nalish ishonchsiz
        val alertDist = (speedMps * 15).coerceIn(300.0, 1000.0)
        val list = cameras()

        // o'tib ketgan yoki uzoqlashgan kameralarni qayta ogohlantirish uchun tozalash
        val iter = announced.iterator()
        while (iter.hasNext()) {
            val id = iter.next()
            val c = list.firstOrNull { it.id == id }
            if (c == null || Geo.distance(lat, lon, c.lat, c.lon) > alertDist + 300) iter.remove()
        }

        var best: Camera? = null
        var bestDist = Double.MAX_VALUE
        for (c in list) {
            val d = Geo.distance(lat, lon, c.lat, c.lon)
            if (d > alertDist || d >= bestDist) continue
            if (Geo.angleDiff(heading, Geo.bearing(lat, lon, c.lat, c.lon)) > 40) continue
            val cb = c.bearing
            if (cb != null && Geo.angleDiff(heading, cb) > 60) continue
            best = c
            bestDist = d
        }
        val b = best ?: return null
        val isNew = announced.add(b.id)
        return Alert(b, bestDist, isNew)
    }
}
