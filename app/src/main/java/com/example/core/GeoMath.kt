package com.example.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLngPoint(val lat: Double, val lng: Double)

object GeoMath {
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    /**
     * Computes polygon area in hectares using the spherical excess approximation
     * (accurate for agricultural/forestry plots worldwide).
     */
    fun calculateAreaHectares(points: List<LatLngPoint>): Double {
        if (points.size < 3) return 0.0
        val closed = ensureClosed(points)
        var sum = 0.0
        for (i in 0 until closed.size - 1) {
            val p1 = closed[i]
            val p2 = closed[i + 1]
            val lon1 = p1.lng * PI / 180.0
            val lon2 = p2.lng * PI / 180.0
            val lat1 = p1.lat * PI / 180.0
            val lat2 = p2.lat * PI / 180.0
            sum += (lon2 - lon1) * (2.0 + sin(lat1) + sin(lat2))
        }
        val areaSqMeters = abs(sum * EARTH_RADIUS_METERS * EARTH_RADIUS_METERS / 2.0)
        return areaSqMeters / 10_000.0
    }

    fun calculatePerimeterMeters(points: List<LatLngPoint>): Double {
        if (points.size < 2) return 0.0
        val closed = if (points.size >= 3) ensureClosed(points) else points
        var total = 0.0
        for (i in 0 until closed.size - 1) {
            total += haversineMeters(closed[i], closed[i + 1])
        }
        return total
    }

    fun haversineMeters(a: LatLngPoint, b: LatLngPoint): Double {
        val dLat = (b.lat - a.lat) * PI / 180.0
        val dLng = (b.lng - a.lng) * PI / 180.0
        val lat1 = a.lat * PI / 180.0
        val lat2 = b.lat * PI / 180.0
        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLng * sinLng
        return 2.0 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1.0 - h))
    }

    fun ensureClosed(points: List<LatLngPoint>): List<LatLngPoint> {
        if (points.isEmpty()) return emptyList()
        val first = points.first()
        val last = points.last()
        return if (first.lat == last.lat && first.lng == last.lng) {
            points
        } else {
            points + first
        }
    }

    fun centroid(points: List<LatLngPoint>): LatLngPoint? {
        if (points.isEmpty()) return null
        val unique = if (points.size > 1 && points.first() == points.last()) points.dropLast(1) else points
        if (unique.isEmpty()) return points.first()
        val lat = unique.map { it.lat }.average()
        val lng = unique.map { it.lng }.average()
        return LatLngPoint(lat, lng)
    }

    fun toGeoJsonRing(points: List<LatLngPoint>): List<List<Double>> {
        return ensureClosed(points).map { listOf(it.lng, it.lat) }
    }

    fun fromGeoJsonRing(ring: List<List<Double>>?): List<LatLngPoint> {
        if (ring.isNullOrEmpty()) return emptyList()
        val pts = ring.mapNotNull { coord ->
            if (coord.size >= 2) LatLngPoint(lat = coord[1], lng = coord[0]) else null
        }
        return if (pts.size > 1 && pts.first() == pts.last()) pts.dropLast(1) else pts
    }

    fun formatHectares(ha: Double): String = String.format(Locale.US, "%.2f ha", ha)

    fun formatCoords(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.5f, %.5f", lat, lng)
}

object DateUtils {
    fun todayIsoDate(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }

    fun nowIsoTimestamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    fun shortDisplayDate(iso: String?): String {
        if (iso.isNullOrBlank()) return "—"
        return iso.take(10)
    }
}
