package com.nova.asistente.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.nova.asistente.data.GeoPoint
import com.nova.asistente.data.RouteData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geolocalización GPS real + Geocodificación (Nominatim / Open-Meteo) + Rutas reales (OSRM)
 * sin dependencias pesadas ni claves API de pago.
 */
object LocationHelper {
    data class GeoPlace(val point: GeoPoint, val displayName: String)

    fun hasLocationPerm(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun isLocationEnabled(ctx: Context): Boolean {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
            else lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    /** Obtiene la ubicación GPS/Red real más precisa disponible dentro del tiempo límite. */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(ctx: Context, timeoutMs: Long = 7_500L): GeoPoint? {
        if (!hasLocationPerm(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null

        val lastBest = bestLastKnown(lm)
        // Si ya tenemos una ubicación fresca (< 2 min), la devolvemos al instante para evitar retrasos
        if (lastBest != null && (System.currentTimeMillis() - lastBest.time) < 120_000L) {
            return lastBest.toGeoPoint()
        }

        val fresh = withTimeoutOrNull(timeoutMs) {
            requestFreshLocation(ctx, lm)
        }
        return fresh?.toGeoPoint() ?: lastBest?.toGeoPoint()
    }

    @SuppressLint("MissingPermission")
    private fun bestLastKnown(lm: LocationManager): Location? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        return providers.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(ctx: Context, lm: LocationManager): Location? =
        suspendCancellableCoroutine { cont ->
            val provider = when {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> {
                    cont.resume(null)
                    return@suspendCancellableCoroutine
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                cont.invokeOnCancellation { runCatching { signal.cancel() } }
                runCatching {
                    lm.getCurrentLocation(provider, signal, ctx.mainExecutor) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        runCatching { lm.removeUpdates(this) }
                        if (cont.isActive) cont.resume(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
                runCatching {
                    @Suppress("DEPRECATION")
                    lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private fun Location.toGeoPoint(): GeoPoint = GeoPoint(
        lat = latitude,
        lon = longitude,
        accuracyM = if (hasAccuracy()) accuracy else 0f
    )

    /** Geocodificación inversa real (coordenadas -> dirección aproximada legible). */
    suspend fun reverseGeocode(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://nominatim.openstreetmap.org/reverse?lat=$lat&lon=$lon&format=json&accept-language=es"
            val raw = getHttp(url) ?: return@runCatching null
            val o = JSONObject(raw)
            val addr = o.optJSONObject("address")
            if (addr != null) {
                val road = addr.optString("road").ifBlank { addr.optString("neighbourhood") }
                val city = addr.optString("city")
                    .ifBlank { addr.optString("town") }
                    .ifBlank { addr.optString("village") }
                    .ifBlank { addr.optString("county") }
                val country = addr.optString("country")
                val parts = listOf(road, city, country).filter { it.isNotBlank() }
                if (parts.isNotEmpty()) return@runCatching parts.joinToString(", ")
            }
            o.optString("display_name").take(70).ifBlank { null }
        }.getOrNull() ?: String.format(Locale.US, "%.5f, %.5f", lat, lon)
    }

    /** Busca un destino real por nombre/dirección usando Nominatim y respaldo Open-Meteo. */
    suspend fun geocode(query: String, bias: GeoPoint? = null): GeoPlace? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext null

        // 1. Nominatim (lugares, calles, negocios, ciudades)
        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val biasParam = if (bias != null) {
                val d = 0.6
                "&viewbox=${bias.lon - d},${bias.lat + d},${bias.lon + d},${bias.lat - d}"
            } else ""
            val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1&accept-language=es$biasParam"
            val raw = getHttp(url) ?: return@runCatching null
            val arr = JSONArray(raw)
            if (arr.length() > 0) {
                val first = arr.getJSONObject(0)
                val lat = first.getString("lat").toDouble()
                val lon = first.getString("lon").toDouble()
                val name = first.optString("display_name", clean).split(",").take(3).joinToString(",").trim()
                return@runCatching GeoPlace(GeoPoint(lat, lon), name.ifBlank { clean })
            }
            null
        }.getOrNull()?.let { return@withContext it }

        // 2. Respaldo Open-Meteo Geocoding (ciudades / regiones)
        runCatching {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=es"
            val raw = getHttp(url) ?: return@runCatching null
            val first = JSONObject(raw).optJSONArray("results")?.optJSONObject(0) ?: return@runCatching null
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val label = listOf(first.optString("name"), first.optString("country")).filter { it.isNotBlank() }.joinToString(", ")
            GeoPlace(GeoPoint(lat, lon), label.ifBlank { clean })
        }.getOrNull()
    }

    /** Calcula la ruta vial real con OSRM (geometría, distancia km y tiempo estimado). */
    suspend fun fetchRoute(
        origin: GeoPoint,
        originLabel: String,
        dest: GeoPoint,
        destLabel: String
    ): RouteData = withContext(Dispatchers.IO) {
        val bearing = bearingDegrees(origin, dest)
        val osrm = runCatching {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=simplified&geometries=geojson",
                origin.lon, origin.lat, dest.lon, dest.lat
            )
            val raw = getHttp(url) ?: return@runCatching null
            val root = JSONObject(raw)
            val routes = root.optJSONArray("routes") ?: return@runCatching null
            if (routes.length() == 0) return@runCatching null
            val route = routes.getJSONObject(0)
            val distKm = route.optDouble("distance", 0.0) / 1000.0
            val durMin = (route.optDouble("duration", 0.0) / 60.0).coerceAtLeast(1.0)
            val coords = route.optJSONObject("geometry")?.optJSONArray("coordinates")
            val pts = mutableListOf<GeoPoint>()
            if (coords != null) {
                val stride = (coords.length() / 48).coerceAtLeast(1)
                for (i in 0 until coords.length() step stride) {
                    val c = coords.getJSONArray(i)
                    pts.add(GeoPoint(lat = c.getDouble(1), lon = c.getDouble(0)))
                }
                val last = coords.getJSONArray(coords.length() - 1)
                val endPt = GeoPoint(lat = last.getDouble(1), lon = last.getDouble(0))
                if (pts.isEmpty() || pts.last() != endPt) pts.add(endPt)
            }
            if (pts.size < 2) pts.addAll(listOf(origin, dest))
            RouteData(
                origin = origin,
                destination = dest,
                originLabel = originLabel,
                destinationLabel = destLabel,
                waypoints = pts,
                distanceKm = distKm,
                durationMin = durMin,
                bearingDeg = bearing,
                isRoadRoute = true
            )
        }.getOrNull()

        if (osrm != null) return@withContext osrm

        // Respaldo honesto en línea recta (Haversine) cuando OSRM no tiene ruta vial o no hay red
        val directKm = haversineKm(origin, dest)
        val estMin = (directKm / 0.65).coerceAtLeast(1.0) // ~39 km/h promedio referencial
        RouteData(
            origin = origin,
            destination = dest,
            originLabel = originLabel,
            destinationLabel = destLabel,
            waypoints = listOf(
                origin,
                GeoPoint((origin.lat * 0.66 + dest.lat * 0.34), (origin.lon * 0.66 + dest.lon * 0.34)),
                GeoPoint((origin.lat * 0.34 + dest.lat * 0.66), (origin.lon * 0.34 + dest.lon * 0.66)),
                dest
            ),
            distanceKm = directKm,
            durationMin = estMin,
            bearingDeg = bearing,
            isRoadRoute = false
        )
    }

    /** Abre la navegación real paso a paso en Google Maps o la app de mapas instalada. */
    fun openNavigation(ctx: Context, lat: Double, lon: Double, label: String): Boolean {
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f", lat, lon))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedNav = runCatching {
            ctx.startActivity(navIntent)
            true
        }.getOrDefault(false)
        if (startedNav) return true

        val encoded = URLEncoder.encode(label.ifBlank { "Destino" }, "UTF-8")
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lon, lat, lon, encoded))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            ctx.startActivity(geoIntent)
            true
        }.getOrDefault(false)
    }

    fun haversineKm(a: GeoPoint, b: GeoPoint): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val s1 = sin(dLat / 2.0)
        val s2 = sin(dLon / 2.0)
        val h = s1 * s1 + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * s2 * s2
        return 2.0 * r * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    fun bearingDegrees(a: GeoPoint, b: GeoPoint): Float {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val deg = ((atan2(y, x) * 180.0 / PI) + 360.0) % 360.0
        return deg.toFloat()
    }

    fun compassLabel(deg: Float): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        val idx = (((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)
        return "${dirs[idx]} ${deg.toInt()}°"
    }

    private fun getHttp(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7_500
            readTimeout = 9_500
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Vexia/3.1 (Android Personal Assistant)")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
        } finally {
            conn.disconnect()
        }
    }
}
