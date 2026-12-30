package com.kaptur.kokpit.util

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import com.kaptur.kokpit.data.RouteInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

class LocationHelper(private val context: Context) : LocationListener, SensorEventListener {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    var lastLat: Double = 41.0082
        private set
    var lastLon: Double = 28.9784
        private set
    var lastBearing: Float = 0f
        private set
    var speedKmh: Float = 0f
        private set
    var maxSpeedKmh: Float = 0f
        private set
    var tripDistanceKm: Double = 0.0
        private set
    var tripStartMs: Long = System.currentTimeMillis()
        private set
    var gForce: Float = 0.0f
        private set
    var hasRealFix: Boolean = false
        private set

    private var prevLocation: Location? = null
    private var lastGeocodeTime = 0L

    var onUpdate: ((lat: Double, lon: Double, speedKmh: Float, bearing: Float) -> Unit)? = null
    var onGForceUpdate: ((g: Float) -> Unit)? = null
    var onStreetNeedRefresh: ((lat: Double, lon: Double) -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun start(defaultLat: Double, defaultLon: Double) {
        lastLat = defaultLat
        lastLon = defaultLon
        try {
            val gpsLast = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val netLast = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = gpsLast ?: netLast
            if (best != null) {
                lastLat = best.latitude
                lastLon = best.longitude
                lastBearing = best.bearing
                hasRealFix = true
            }
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 900L, 2f, this)
            locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 10f, this)
        } catch (_: Exception) {}

        try {
            val accel = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            if (accel != null) {
                sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
            }
        } catch (_: Exception) {}
    }

    fun stop() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        try { sensorManager.unregisterListener(this) } catch (_: Exception) {}
    }

    fun resetTrip() {
        tripDistanceKm = 0.0
        maxSpeedKmh = 0f
        tripStartMs = System.currentTimeMillis()
        prevLocation = null
    }

    fun avgSpeedKmh(): Int {
        val elapsedHours = (System.currentTimeMillis() - tripStartMs).coerceAtLeast(1000L) / 3600000.0
        return if (tripDistanceKm < 0.05) 0 else (tripDistanceKm / elapsedHours).toInt().coerceAtMost(300)
    }

    fun tripDurationFormatted(): String {
        val min = ((System.currentTimeMillis() - tripStartMs) / 60000L).toInt()
        val h = min / 60
        val m = min % 60
        return if (h > 0) "${h}s ${m}dk" else "${m}dk"
    }

    fun compassText(): String {
        val dirs = arrayOf("K", "KD", "D", "GD", "G", "GB", "B", "KB")
        val idx = (((lastBearing % 360f) + 360f) % 360f + 22.5f).toInt() / 45 % 8
        return dirs[idx]
    }

    override fun onLocationChanged(location: Location) {
        hasRealFix = true
        lastLat = location.latitude
        lastLon = location.longitude
        if (location.hasBearing()) lastBearing = location.bearing
        speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
        if (speedKmh > maxSpeedKmh && speedKmh < 320f) maxSpeedKmh = speedKmh

        prevLocation?.let { prev ->
            val d = prev.distanceTo(location)
            if (d in 3f..5000f) {
                tripDistanceKm += d / 1000.0
            }
        }
        prevLocation = location

        onUpdate?.invoke(lastLat, lastLon, speedKmh, lastBearing)

        val now = System.currentTimeMillis()
        if (now - lastGeocodeTime > 15000L) {
            lastGeocodeTime = now
            onStreetNeedRefresh?.invoke(lastLat, lastLon)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            val mag = sqrt(
                event.values[0] * event.values[0] +
                    event.values[1] * event.values[1] +
                    event.values[2] * event.values[2]
            )
            gForce = (mag / 9.81f).coerceIn(0f, 3.5f)
            onGForceUpdate?.invoke(gForce)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    suspend fun reverseGeocode(lat: Double, lon: Double): Pair<String, String> =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lon&zoom=18&accept-language=tr"
                val req = Request.Builder().url(url).header("User-Agent", "KapturKokpit/1.0").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext "Mevcut Konum" to ""
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val addr = obj.optJSONObject("address")
                    val road = addr?.optString("road").orEmpty()
                        .ifBlank { addr?.optString("neighbourhood").orEmpty() }
                        .ifBlank { addr?.optString("suburb").orEmpty() }
                        .ifBlank { obj.optString("name", "Mevcut Yol") }
                    val city = addr?.optString("city").orEmpty()
                        .ifBlank { addr?.optString("town").orEmpty() }
                        .ifBlank { addr?.optString("province").orEmpty() }
                        .ifBlank { addr?.optString("state").orEmpty() }
                    road to city
                }
            } catch (_: Exception) {
                "Mevcut Yol" to ""
            }
        }

    suspend fun searchPlace(query: String): Triple<String, Double, Double>? =
        withContext(Dispatchers.IO) {
            try {
                val enc = java.net.URLEncoder.encode(query, "UTF-8")
                val minLon = lastLon - 1.5
                val maxLon = lastLon + 1.5
                val minLat = lastLat - 1.5
                val maxLat = lastLat + 1.5
                val urls = listOf(
                    "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=tr&viewbox=$minLon,$maxLat,$maxLon,$minLat&accept-language=tr&q=$enc",
                    "https://nominatim.openstreetmap.org/search?format=json&limit=1&accept-language=tr&q=$enc"
                )
                for (url in urls) {
                    val req = Request.Builder().url(url).header("User-Agent", "KapturKokpit/1.1").build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val arr = JSONArray(resp.body?.string().orEmpty())
                        if (arr.length() > 0) {
                            val item = arr.getJSONObject(0)
                            val label = item.optString("display_name", query).split(",").take(2).joinToString(", ")
                            return@withContext Triple(label, item.getDouble("lat"), item.getDouble("lon"))
                        }
                    }
                }
                null
            } catch (_: Exception) {
                null
            }
        }

    suspend fun calculateRoute(destLat: Double, destLon: Double, destName: String): RouteInfo? =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://router.project-osrm.org/route/v1/driving/$lastLon,$lastLat;$destLon,$destLat?overview=full&geometries=geojson&steps=true"
                val req = Request.Builder().url(url).header("User-Agent", "KapturKokpit/1.0").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val routes = root.optJSONArray("routes") ?: return@withContext null
                    if (routes.length() == 0) return@withContext null
                    val route = routes.getJSONObject(0)
                    val distKm = route.optDouble("distance", 0.0) / 1000.0
                    val durMin = Math.round(route.optDouble("duration", 0.0) / 60.0).toInt().coerceAtLeast(1)
                    val coordsArr = route.getJSONObject("geometry").getJSONArray("coordinates")
                    val coords = ArrayList<List<Double>>(coordsArr.length())
                    for (i in 0 until coordsArr.length()) {
                        val pt = coordsArr.getJSONArray(i)
                        coords.add(listOf(pt.getDouble(1), pt.getDouble(0))) // Leaflet [lat, lon]
                    }
                    var nextStep = "$destName yönüne ilerleyin"
                    val legs = route.optJSONArray("legs")
                    if (legs != null && legs.length() > 0) {
                        val steps = legs.getJSONObject(0).optJSONArray("steps")
                        if (steps != null && steps.length() > 1) {
                            val st = steps.getJSONObject(1)
                            val man = st.optJSONObject("maneuver")
                            val mod = man?.optString("modifier", "").orEmpty()
                            val road = st.optString("name", "").ifBlank { "yol" }
                            val turn = when {
                                mod.contains("right") -> "Sağa dönün"
                                mod.contains("left") -> "Sola dönün"
                                mod.contains("uturn") -> "U dönüşü yapın"
                                else -> "Düz ilerleyin"
                            }
                            val stepDist = st.optInt("distance", 0)
                            nextStep = if (stepDist > 0) "${stepDist}m sonra $road • $turn" else "$road • $turn"
                        }
                    }
                    RouteInfo(destName, destLat, destLon, distKm, durMin, nextStep, coords)
                }
            } catch (_: Exception) {
                null
            }
        }
}
