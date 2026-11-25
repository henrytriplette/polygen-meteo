package it.meteoudine.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object WeatherRepository {
    private const val CACHE_NAME = "weather_cache.json"
    // Pre-1.1 builds kept the blob in SharedPreferences; read once and migrate.
    private const val LEGACY_PREFS = "meteo_cache"
    private const val LEGACY_KEY = "weather_blob"

    private const val HOURLY = "temperature_2m,apparent_temperature,precipitation_probability,precipitation,weather_code,wind_speed_10m,wind_direction_10m,snowfall_height,freezing_level_height,is_day"
    private const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_direction_10m_dominant,sunrise,sunset,uv_index_max"
    private const val CURRENT = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,uv_index,dew_point_2m"

    // Distances (km) probed when looking for the nearest sea cell; 0 = the location itself.
    private val COAST_RINGS = listOf(0.0, 10.0, 20.0, 35.0, 50.0, 70.0, 100.0, 140.0, 200.0)
    private const val COAST_BEARINGS = 16
    private const val NO_SEA = "Nessun mare entro 200 km"

    private fun getText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 9000
            readTimeout = 12000
            setRequestProperty("User-Agent", "MeteoUdine/1.0 (Android; Open-Meteo)")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (status !in 200..299) throw IllegalStateException("Servizio meteo: HTTP $status")
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun getJson(url: String) = JSONObject(getText(url))

    private fun coord(v: Double) = String.format(Locale.US, "%.5f", v)

    fun fetchAndCache(context: Context): JSONObject {
        val latitude = WeatherPrefs.latitude(context)
        val longitude = WeatherPrefs.longitude(context)
        val lat = coord(latitude)
        val lon = coord(longitude)
        val forecastUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=$CURRENT&hourly=$HOURLY&daily=$DAILY&forecast_days=7&forecast_hours=48&timezone=auto&wind_speed_unit=ms&precipitation_unit=mm"
        val forecast = getJson(forecastUrl)
        // Air and sea are optional extras: on failure keep the previous values for the same place.
        val previous = cached(context)
        val result = JSONObject().put("forecast", forecast)
            .put("city", WeatherPrefs.city(context))
            .put("latitude", latitude)
            .put("longitude", longitude)
            .put("fetched_at", System.currentTimeMillis())
        try {
            result.put("air", getJson("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=european_aqi&hourly=european_aqi&forecast_hours=24&timezone=auto"))
        } catch (_: Exception) { result.put("air", previous?.optJSONObject("air") ?: JSONObject()) }
        try {
            if (WeatherPrefs.coastAuto(context) && !WeatherPrefs.coastMatches(context, latitude, longitude)) {
                val coast = findNearestCoast(latitude, longitude)
                if (coast != null) WeatherPrefs.saveCoast(context, coastLabel(latitude, longitude, coast.first, coast.second), coast.first, coast.second, latitude, longitude)
                else WeatherPrefs.saveCoast(context, NO_SEA, Double.NaN, Double.NaN, latitude, longitude)
            }
            if (WeatherPrefs.coastLat(context).isNaN()) {
                result.put("marine", JSONObject())
            } else {
                val mLat = coord(WeatherPrefs.coastLat(context))
                val mLon = coord(WeatherPrefs.coastLon(context))
                result.put("marine", getJson("https://marine-api.open-meteo.com/v1/marine?latitude=$mLat&longitude=$mLon&hourly=wave_height&forecast_hours=24&timezone=auto&cell_selection=sea"))
            }
            result.put("coast_name", WeatherPrefs.coastName(context))
        } catch (_: Exception) {
            result.put("marine", previous?.optJSONObject("marine") ?: JSONObject())
            result.put("coast_name", previous?.optString("coast_name") ?: WeatherPrefs.coastName(context))
        }
        writeCache(context, result)
        WeatherWidgetProvider.updateAll(context)
        return result
    }

    /**
     * Probes rings of points around the location and returns the sea grid cell of the
     * closest ring that has wave data, or null when no sea is found within 200 km.
     */
    fun findNearestCoast(lat: Double, lon: Double): Pair<Double, Double>? {
        for (distance in COAST_RINGS) {
            val points = if (distance == 0.0) listOf(lat to lon)
                else (0 until COAST_BEARINGS).map { offset(lat, lon, distance, 360.0 * it / COAST_BEARINGS) }
            val url = "https://marine-api.open-meteo.com/v1/marine" +
                "?latitude=${points.joinToString(",") { coord(it.first) }}" +
                "&longitude=${points.joinToString(",") { coord(it.second) }}" +
                "&hourly=wave_height&forecast_hours=1&cell_selection=sea"
            val body = getText(url).trim()
            val locations = if (body.startsWith("[")) JSONArray(body) else JSONArray().put(JSONObject(body))
            var best: Pair<Double, Double>? = null
            var bestKm = Double.MAX_VALUE
            for (i in 0 until locations.length()) {
                val loc = locations.optJSONObject(i) ?: continue
                val wave = loc.optJSONObject("hourly")?.optJSONArray("wave_height")
                if (wave == null || wave.length() == 0 || wave.isNull(0)) continue
                val cLat = loc.optDouble("latitude"); val cLon = loc.optDouble("longitude")
                val km = distanceKm(lat, lon, cLat, cLon)
                if (km < bestKm) { bestKm = km; best = cLat to cLon }
            }
            if (best != null) return best
        }
        return null
    }

    private fun offset(lat: Double, lon: Double, km: Double, bearingDeg: Double): Pair<Double, Double> {
        val b = bearingDeg * PI / 180
        val dLat = km * cos(b) / 111.32
        val dLon = km * sin(b) / (111.32 * cos(lat * PI / 180))
        return (lat + dLat) to (lon + dLon)
    }

    private fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = (lat2 - lat1) * PI / 180
        val dLon = (lon2 - lon1) * PI / 180
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(lat1 * PI / 180) * cos(lat2 * PI / 180) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun coastLabel(lat: Double, lon: Double, cLat: Double, cLon: Double): String {
        val km = distanceKm(lat, lon, cLat, cLon).roundToInt()
        if (km < 5) return "Mare vicino"
        val y = sin((cLon - lon) * PI / 180) * cos(cLat * PI / 180)
        val x = cos(lat * PI / 180) * sin(cLat * PI / 180) - sin(lat * PI / 180) * cos(cLat * PI / 180) * cos((cLon - lon) * PI / 180)
        val bearing = (atan2(y, x) * 180 / PI + 360) % 360
        val dir = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[(bearing / 45).roundToInt() % 8]
        return "Mare a $km km $dir"
    }

    private fun cacheFile(context: Context) = AtomicFile(File(context.filesDir, CACHE_NAME))

    @Synchronized
    private fun writeCache(context: Context, data: JSONObject) {
        val file = cacheFile(context)
        val out = file.startWrite()
        try {
            out.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    @Synchronized
    private fun readCache(context: Context): String? {
        try {
            return String(cacheFile(context).readFully(), Charsets.UTF_8)
        } catch (_: FileNotFoundException) {}
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val raw = legacy.getString(LEGACY_KEY, null) ?: return null
        try { writeCache(context, JSONObject(raw)) } catch (_: Exception) { return null }
        legacy.edit().remove(LEGACY_KEY).apply()
        return raw
    }

    fun cached(context: Context): JSONObject? {
        return try {
            val raw = readCache(context) ?: return null
            val saved = JSONObject(raw)
            // Do not label weather from an old city with the newly selected city name.
            val savedLat = saved.optDouble("latitude", WeatherPrefs.latitude(context))
            val savedLon = saved.optDouble("longitude", WeatherPrefs.longitude(context))
            if (abs(savedLat - WeatherPrefs.latitude(context)) > 0.001 ||
                abs(savedLon - WeatherPrefs.longitude(context)) > 0.001) null else saved
        } catch (_: Exception) { null }
    }

    /** True when there is no cache for this place or it is older than ~30 minutes. */
    fun isStale(context: Context): Boolean {
        val fetched = cached(context)?.optLong("fetched_at", 0L) ?: return true
        return System.currentTimeMillis() - fetched > 30 * 60 * 1000L
    }

    /** Snow line in metres at [index]: forecast snowfall height, else the freezing level. */
    fun snowLine(hourly: JSONObject?, index: Int): Double {
        fun at(key: String): Double {
            val arr = hourly?.optJSONArray(key) ?: return Double.NaN
            return if (index !in 0 until arr.length() || arr.isNull(index)) Double.NaN else arr.optDouble(index, Double.NaN)
        }
        val snowfall = at("snowfall_height")
        return if (snowfall.isFinite()) snowfall else at("freezing_level_height")
    }

    fun geocode(name: String): JSONObject {
        val q = URLEncoder.encode(name.trim(), "UTF-8")
        val json = getJson("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=it&format=json")
        val results = json.optJSONArray("results") ?: throw IllegalArgumentException("Località non trovata")
        if (results.length() == 0) throw IllegalArgumentException("Località non trovata")
        return results.getJSONObject(0)
    }
}
