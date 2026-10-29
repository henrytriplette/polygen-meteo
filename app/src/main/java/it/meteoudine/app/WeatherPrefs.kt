package it.meteoudine.app

import android.content.Context

object WeatherPrefs {
    const val FILE = "meteo_preferences"
    private fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun city(c: Context) = p(c).getString("city", "Udine") ?: "Udine"
    fun latitude(c: Context) = p(c).getString("latitude", "46.0625")?.toDoubleOrNull() ?: 46.0625
    fun longitude(c: Context) = p(c).getString("longitude", "13.2346")?.toDoubleOrNull() ?: 13.2346
    fun coastName(c: Context) = p(c).getString("coast_name", "Costa di Grado") ?: "Costa di Grado"
    fun coastLat(c: Context) = p(c).getString("coast_lat", "45.65")?.toDoubleOrNull() ?: 45.65
    fun coastLon(c: Context) = p(c).getString("coast_lon", "13.35")?.toDoubleOrNull() ?: 13.35
    fun coastAuto(c: Context) = p(c).getBoolean("coast_auto", true)

    /** True when the saved coast point was found automatically for this location. */
    fun coastMatches(c: Context, lat: Double, lon: Double): Boolean {
        val forLat = p(c).getString("coast_for_lat", null)?.toDoubleOrNull() ?: return false
        val forLon = p(c).getString("coast_for_lon", null)?.toDoubleOrNull() ?: return false
        return kotlin.math.abs(forLat - lat) < 0.001 && kotlin.math.abs(forLon - lon) < 0.001
    }

    fun saveCoast(c: Context, name: String, lat: Double, lon: Double, forLat: Double, forLon: Double) {
        p(c).edit().putString("coast_name", name).putString("coast_lat", lat.toString()).putString("coast_lon", lon.toString())
            .putString("coast_for_lat", forLat.toString()).putString("coast_for_lon", forLon.toString()).apply()
    }
    fun show(c: Context, key: String, default: Boolean = true) = p(c).getBoolean("show_$key", default)
    fun fontSize(c: Context) = p(c).getInt("font_size", 15).coerceIn(10, 24)
    /** "dark" (default), "light" or "system"; themes from older versions fall back to dark. */
    fun theme(c: Context) = p(c).getString("theme", "dark").takeIf { it in listOf("dark", "light", "system") } ?: "dark"
    /** "mono" (default: triplet·design gives colour only to the red accent) or "color". */
    fun iconStyle(c: Context) = when (p(c).getString("icon_style", "mono")) { "color", "emoji" -> "color"; else -> "mono" }
    fun windUnit(c: Context) = p(c).getString("wind_unit", "ms") ?: "ms"
    fun tempUnit(c: Context) = p(c).getString("temp_unit", "c") ?: "c"
    fun pressureUnit(c: Context) = p(c).getString("pressure_unit", "hpa") ?: "hpa"
    fun refreshHours(c: Context) = p(c).getInt("refresh_hours", 1).coerceIn(1, 6)
    fun forceCompact(c: Context) = p(c).getBoolean("widget_compact", false)
    fun hourStep(c: Context) = p(c).getInt("hour_step", 1).coerceIn(1, 3)
    fun hourCount(c: Context) = p(c).getInt("hour_count", 24).coerceIn(6, 48)
    /** How many current-data values fit on the 2-row widget line. */
    fun widgetLineCount(c: Context) = p(c).getInt("widget_line_count", 5).coerceIn(3, 6)
    fun widgetHours(c: Context) = p(c).getInt("widget_hours", 8).coerceIn(5, 10)

    /** Saved order of the current-data values; unknown keys are dropped and new ones appended. */
    fun metricOrder(c: Context): List<String> {
        val saved = p(c).getString("metric_order", "")!!.split(",").filter { it in WeatherMetrics.KEYS }
        return saved.distinct() + WeatherMetrics.KEYS.filter { it !in saved }
    }

    fun save(c: Context, values: Map<String, Any>) {
        val e = p(c).edit()
        values.forEach { (k, v) ->
            when (v) {
                is String -> e.putString(k, v)
                is Int -> e.putInt(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Float -> e.putFloat(k, v)
                is Long -> e.putLong(k, v)
            }
        }
        e.apply()
    }
}
