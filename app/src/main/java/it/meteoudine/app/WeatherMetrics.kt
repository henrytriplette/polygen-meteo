package it.meteoudine.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** The "current data" values, shared by the app screen and the widget so both follow the same order and units. */
object WeatherMetrics {
    /** Keys in default order; the user's order is stored in [WeatherPrefs.metricOrder]. */
    val KEYS = listOf("feels", "rain", "clouds", "humidity", "pressure", "winddir", "aqi", "waves", "snowline", "elevation", "uv", "dewpoint")

    val LABELS = mapOf(
        "feels" to "Temperatura percepita",
        "rain" to "Pioggia in mm",
        "clouds" to "Copertura nuvolosa",
        "humidity" to "Umidità relativa",
        "pressure" to "Pressione atmosferica",
        "winddir" to "Vento, velocità e direzione (freccia)",
        "aqi" to "Indice qualità aria europeo (AQI)",
        "waves" to "Altezza onde sul mare più vicino",
        "snowline" to "Quota neve (limite delle nevicate)",
        "elevation" to "Quota della località",
        "uv" to "Indice UV (con il massimo di oggi)",
        "dewpoint" to "Punto di rugiada"
    )

    /** [icon] is a drawable; for the wind it is the arrow already turned to where the wind goes. */
    data class Metric(val key: String, val icon: Int, val label: String, val value: String, val color: Int? = null)

    /** Enabled metrics in the user's order. */
    fun build(context: Context, data: JSONObject): List<Metric> {
        val f = data.optJSONObject("forecast") ?: JSONObject()
        val c = f.optJSONObject("current") ?: JSONObject()
        val hourly = f.optJSONObject("hourly") ?: JSONObject()
        val index = nearestIndex(hourly.optJSONArray("time"), f.optString("timezone", ""))
        val windDir = c.optDouble("wind_direction_10m", 0.0)
        return WeatherPrefs.metricOrder(context).filter { WeatherPrefs.show(context, it) }.map { key ->
            when (key) {
                "feels" -> Metric(key, WeatherIcons.metric(key), "Percepita", temperature(context, c.optDouble("apparent_temperature", Double.NaN)))
                "rain" -> Metric(key, WeatherIcons.metric(key), "Pioggia", number(c.optDouble("precipitation", Double.NaN), "%.1f mm"))
                "clouds" -> Metric(key, WeatherIcons.metric(key), "Nuvole", percent(c.optDouble("cloud_cover", Double.NaN)))
                "humidity" -> Metric(key, WeatherIcons.metric(key), "Umidità", percent(c.optDouble("relative_humidity_2m", Double.NaN)))
                "pressure" -> Metric(key, WeatherIcons.metric(key), "Pressione", pressure(context, c.optDouble("pressure_msl", Double.NaN)))
                "winddir" -> Metric(key, WeatherIcons.windArrow(windDir), "Vento", "${wind(context, c.optDouble("wind_speed_10m", Double.NaN))} ${compass(windDir)}")
                "aqi" -> aqi(data).let { Metric(key, WeatherIcons.metric(key), "AQI", if (it.isFinite()) it.roundToInt().toString() else "—", color = aqiColor(context, it)) }
                "waves" -> Metric(key, WeatherIcons.metric(key), "Onde", wave(data).let { if (it.isFinite()) String.format(Locale.ITALIAN, "%.1f m", it) else "—" })
                "uv" -> c.optDouble("uv_index", Double.NaN).let { uv ->
                    val max = f.optJSONObject("daily")?.optJSONArray("uv_index_max")?.optDouble(0, Double.NaN) ?: Double.NaN
                    Metric(key, WeatherIcons.metric(key), "Indice UV", if (uv.isFinite()) "${uv.roundToInt()}${if (max.isFinite()) " max ${max.roundToInt()}" else ""}" else "—", color = uvColor(context, uv))
                }
                "dewpoint" -> Metric(key, WeatherIcons.metric(key), "Rugiada", temperature(context, c.optDouble("dew_point_2m", Double.NaN)))
                "snowline" -> Metric(key, WeatherIcons.metric(key), "Quota neve", WeatherRepository.snowLine(hourly, index).let { if (it.isFinite() && it > 0) "${it.roundToInt()} m" else "—" })
                else -> Metric(key, WeatherIcons.metric(key), "Quota località", f.optDouble("elevation", Double.NaN).let { if (it.isFinite()) "${it.roundToInt()} m" else "—" })
            }
        }
    }

    private fun aqi(data: JSONObject): Double {
        val air = data.optJSONObject("air") ?: return Double.NaN
        val current = air.optJSONObject("current")?.optDouble("european_aqi", Double.NaN) ?: Double.NaN
        if (current.isFinite()) return current
        val h = air.optJSONObject("hourly") ?: return Double.NaN
        return h.optJSONArray("european_aqi")?.optDouble(nearestIndex(h.optJSONArray("time"), air.optString("timezone", "")), Double.NaN) ?: Double.NaN
    }

    private fun wave(data: JSONObject): Double {
        val marine = data.optJSONObject("marine") ?: return Double.NaN
        val h = marine.optJSONObject("hourly") ?: return Double.NaN
        return h.optJSONArray("wave_height")?.optDouble(nearestIndex(h.optJSONArray("time"), marine.optString("timezone", "")), Double.NaN) ?: Double.NaN
    }

    fun temperature(context: Context, v: Double): String = if (!v.isFinite()) "—" else
        if (WeatherPrefs.tempUnit(context) == "f") "${(v * 9 / 5 + 32).roundToInt()}°F" else "${v.roundToInt()}°"
    fun wind(context: Context, v: Double): String = if (!v.isFinite()) "—" else
        if (WeatherPrefs.windUnit(context) == "kmh") String.format(Locale.ITALIAN, "%.0f km/h", v * 3.6) else String.format(Locale.ITALIAN, "%.1f m/s", v)
    fun pressure(context: Context, v: Double) = if (!v.isFinite()) "—" else
        if (WeatherPrefs.pressureUnit(context) == "mmhg") String.format(Locale.ITALIAN, "%.0f mmHg", v * .750062) else "${v.roundToInt()} hPa"
    fun percent(v: Double) = if (!v.isFinite()) "—" else "${v.roundToInt()}%"
    fun number(v: Double, format: String) = if (!v.isFinite()) "—" else String.format(Locale.ITALIAN, format, v)
    fun compass(deg: Double): String = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")[(((deg % 360 + 360) % 360) / 45.0).roundToInt() % 8]
    /** Wind direction is where the wind comes from; the arrow points where it goes. */
    fun flowDegrees(fromDeg: Double) = ((fromDeg + 180.0) % 360.0 + 360.0) % 360.0
    fun flowArrow(fromDeg: Double) = listOf("↑", "↗", "→", "↘", "↓", "↙", "←", "↖")[(flowDegrees(fromDeg) / 45.0).roundToInt() % 8]
    /** WHO UV categories, in the theme's status hues: low → ok, moderate → warn, high and above → accent. */
    fun uvColor(context: Context, uv: Double): Int {
        val t = Ui.tokens(context)
        return if (!uv.isFinite()) t.textGhost else when { uv < 3 -> t.ok; uv < 6 -> t.warn; else -> t.accent }
    }
    /** European AQI: good/fair → ok, moderate/poor → warn, very poor and worse → accent. */
    fun aqiColor(context: Context, aqi: Double): Int {
        val t = Ui.tokens(context)
        return if (!aqi.isFinite()) t.textGhost else when { aqi <= 40 -> t.ok; aqi <= 80 -> t.warn; else -> t.accent }
    }

    fun parseTime(s: String): LocalDateTime? = try { LocalDateTime.parse(s.take(16)) } catch (_: Exception) { null }
    /** Daily entries are plain dates ("2026-10-29"), which [parseTime] rejects. */
    fun parseDate(s: String): LocalDate? = try { LocalDate.parse(s.take(10)) } catch (_: Exception) { null }
    fun nowFor(timezone: String): LocalDateTime = try {
        if (timezone.isNotBlank()) LocalDateTime.now(ZoneId.of(timezone)) else LocalDateTime.now()
    } catch (_: Exception) { LocalDateTime.now() }
    fun nearestIndex(times: JSONArray?, timezone: String = ""): Int {
        if (times == null || times.length() == 0) return 0
        val now = nowFor(timezone); var best = 0; var delta = Long.MAX_VALUE
        for (i in 0 until times.length()) {
            val dt = parseTime(times.optString(i)) ?: continue
            val d = abs(Duration.between(now, dt).toMinutes())
            if (d < delta) { delta = d; best = i }
        }
        return best
    }
}
