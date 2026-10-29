package it.meteoudine.app

import android.content.Context
import kotlin.math.roundToInt

/** Drawable lookups for the line-icon set generated into res/drawable (wx_*, mx_*, ic_arrow_*). */
object WeatherIcons {
    /**
     * Weather icon for a WMO code. [lightBackground] picks the variant with dark clouds,
     * which stay visible on the light theme.
     */
    fun weather(code: Int, isDay: Boolean, lightBackground: Boolean): Int {
        val dark = !lightBackground
        return when (code) {
            0 -> if (isDay) pick(dark, R.drawable.wx_clear_day_dark, R.drawable.wx_clear_day_light) else pick(dark, R.drawable.wx_clear_night_dark, R.drawable.wx_clear_night_light)
            1, 2 -> if (isDay) pick(dark, R.drawable.wx_partly_day_dark, R.drawable.wx_partly_day_light) else pick(dark, R.drawable.wx_partly_night_dark, R.drawable.wx_partly_night_light)
            3 -> pick(dark, R.drawable.wx_cloudy_dark, R.drawable.wx_cloudy_light)
            45, 48 -> pick(dark, R.drawable.wx_fog_dark, R.drawable.wx_fog_light)
            in 51..57 -> pick(dark, R.drawable.wx_drizzle_dark, R.drawable.wx_drizzle_light)
            in 61..67, in 80..82 -> pick(dark, R.drawable.wx_rain_dark, R.drawable.wx_rain_light)
            in 71..77, 85, 86 -> pick(dark, R.drawable.wx_snow_dark, R.drawable.wx_snow_light)
            in 95..99 -> pick(dark, R.drawable.wx_thunder_dark, R.drawable.wx_thunder_light)
            else -> pick(dark, R.drawable.wx_cloudy_dark, R.drawable.wx_cloudy_light)
        }
    }

    private fun pick(dark: Boolean, darkRes: Int, lightRes: Int) = if (dark) darkRes else lightRes

    /** Monochrome style tints every icon with one colour; colour style keeps sun, rain and bolt colours. */
    fun monochrome(context: Context) = WeatherPrefs.iconStyle(context) == "mono"

    fun lightBackground(context: Context) = !Ui.isDark(context)

    /** Outline icon for a current-data value; tinted by the caller. */
    fun metric(key: String): Int = when (key) {
        "temp" -> R.drawable.mx_temp
        "feels" -> R.drawable.mx_feels
        "rain" -> R.drawable.mx_rain
        "clouds" -> R.drawable.mx_clouds
        "humidity" -> R.drawable.mx_humidity
        "pressure" -> R.drawable.mx_pressure
        "aqi" -> R.drawable.mx_aqi
        "waves" -> R.drawable.mx_waves
        "snowline" -> R.drawable.mx_snowline
        "uv" -> R.drawable.mx_uv
        "dewpoint" -> R.drawable.mx_dewpoint
        else -> R.drawable.mx_elevation
    }

    private val ARROWS = intArrayOf(
        R.drawable.ic_arrow_00, R.drawable.ic_arrow_01, R.drawable.ic_arrow_02, R.drawable.ic_arrow_03,
        R.drawable.ic_arrow_04, R.drawable.ic_arrow_05, R.drawable.ic_arrow_06, R.drawable.ic_arrow_07,
        R.drawable.ic_arrow_08, R.drawable.ic_arrow_09, R.drawable.ic_arrow_10, R.drawable.ic_arrow_11,
        R.drawable.ic_arrow_12, R.drawable.ic_arrow_13, R.drawable.ic_arrow_14, R.drawable.ic_arrow_15
    )

    /** Arrow pointing where the wind goes, for a wind direction given as where it comes from. */
    fun windArrow(fromDegrees: Double): Int =
        ARROWS[(WeatherMetrics.flowDegrees(fromDegrees) / 22.5).roundToInt() % 16]
}
