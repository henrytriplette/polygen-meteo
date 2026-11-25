package it.meteoudine.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** What the header's time label shows besides the update time. */
enum class WidgetStatus { NORMAL, REFRESHING, OFFLINE }

class WeatherWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WeatherRefreshWorker.schedule(context)
        if (WeatherRepository.cached(context) == null) WeatherRefreshWorker.refreshNow(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
        WeatherRefreshWorker.schedule(context)
        // updatePeriodMillis wakes us hourly even where the OS stalls WorkManager (e.g. MIUI/HyperOS),
        // so fetch right here instead of queueing a job the OS may delay again.
        if (WeatherRepository.isStale(context)) fetchNow(context, showProgress = false)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, appWidgetId, newOptions)
        updateOne(context, manager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH -> fetchNow(context, showProgress = true)
            ACTION_SETTINGS -> {
                val intentSettings = Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intentSettings)
            }
        }
        super.onReceive(context, intent)
    }

    /**
     * Downloads in this broadcast (kept alive with goAsync) so a tap answers in a second or two;
     * a queued job can wait 10-20 s or longer. On failure WorkManager retries once the network is back.
     */
    private fun fetchNow(context: Context, showProgress: Boolean) {
        if (!isOnline(context)) {
            if (showProgress) updateAll(context, WidgetStatus.OFFLINE)
            WeatherRefreshWorker.refreshNow(context)
            return
        }
        if (showProgress) updateAll(context, WidgetStatus.REFRESHING)
        val pending = goAsync()
        Thread {
            try {
                WeatherRepository.fetchAndCache(context)
            } catch (e: Exception) {
                Log.w(WeatherRefreshWorker.TAG, "direct refresh failed", e)
                updateAll(context)
                WeatherRefreshWorker.refreshNow(context)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Text colours for the widget theme, and the home screen's text size correction. */
    private data class Palette(val fg: Int, val secondary: Int, val icon: Int, val accent: Int, val mute: Int, val line: Int, val textScale: Float)

    companion object {
        const val ACTION_REFRESH = "it.meteoudine.app.REFRESH"
        const val ACTION_SETTINGS = "it.meteoudine.app.SETTINGS"
        private const val DAY_COUNT = 5
        private const val TILES_PER_ROW = 5
        // Root paddings plus the sections' end padding, so the curve spans exactly the hour columns.
        private const val HORIZONTAL_PADDING_DP = 28f
        private const val CURVE_HEIGHT_DP = 14f
        // Line height of a monospace text without font padding, in ems.
        private const val TEXT_LINE = 1.17f
        private const val HYPEROS_SCALE = 0.74f
        // Measured: brings text back to its HyperOS 3 size, so the longest tile label fits its column.
        private const val HYPEROS4_TEXT_SCALE = 0.68f
        // Data-line chip: 14 dp icon, 3 dp after it, 6 dp gap before the next chip.
        private const val CHIP_ICON_DP = 23f
        // Height of the current-temperature read-out on the data line.
        private const val MAIN_VALUE_DP = 24f

        private const val STALE_AFTER_MS = 2 * 60 * 60 * 1000L

        fun updateAll(context: Context, status: WidgetStatus = WidgetStatus.NORMAL) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, WeatherWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { updateOne(context, manager, it, status) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int, status: WidgetStatus = WidgetStatus.NORMAL) {
            val options = manager.getAppWidgetOptions(id)
            // In portrait the launcher reports the real size as MIN_WIDTH x MAX_HEIGHT. HyperOS only
            // sends it after a resize, so a widget never resized may still carry its placement size.
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0).takeIf { it > 0 } ?: 328
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).takeIf { it > 0 } ?: 129
            manager.updateAppWidget(id, build(context, WeatherRepository.cached(context), status, width.toFloat(), height.toFloat()))
        }

        /**
         * Layout tier from the height the content needs, not from launcher rows: cells are ~72 dp
         * apart on HyperOS (57, 129, 201, 273, 345 dp; about 12 dp less from version 4 on) but ~110 dp
         * on the Pixel launcher (103, 224, 336 dp).
         * 1 = data line, 2 = + hours, 3 = one tile row + hours, 4 = two tile rows + hours, 5 = + days.
         */
        private fun rowsFor(heightDp: Float) = when {
            heightDp < 110 -> 1
            heightDp < 185 -> 2
            heightDp < 255 -> 3
            heightDp < 325 -> 4
            else -> 5
        }

        /** triplet·design ink: values in --text, labels in --text-dim, the one accent in red. */
        private fun palette(context: Context) = Ui.tokens(context).let { t -> Palette(t.text, t.textDim, t.textDim, t.accent, t.textMute, t.line, textScale(context)) }

        private fun build(context: Context, data: JSONObject?, status: WidgetStatus, widthDp: Float, heightDp: Float): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_weather)
            val m = WeatherPrefs.fontSize(context) / 15f
            val p = palette(context)
            val rows = if (WeatherPrefs.forceCompact(context)) 1 else rowsFor(heightDp)

            views.setInt(R.id.widget_root, "setBackgroundResource", if (Ui.isDark(context)) R.drawable.widget_bg else R.drawable.widget_light_bg)
            views.setInt(R.id.widget_divider, "setBackgroundColor", p.line)
            views.setInt(R.id.widget_refresh, "setColorFilter", p.icon)
            views.setInt(R.id.widget_settings, "setColorFilter", p.icon)
            views.setTextColor(R.id.widget_updated, p.secondary)
            views.setTextViewTextSize(R.id.widget_mark, TypedValue.COMPLEX_UNIT_SP, 11f * m * p.textScale)
            views.setTextViewTextSize(R.id.widget_city, TypedValue.COMPLEX_UNIT_SP, 11f * m * p.textScale)
            views.setTextViewTextSize(R.id.widget_updated, TypedValue.COMPLEX_UNIT_SP, 10f * m * p.textScale)

            views.setOnClickPendingIntent(R.id.widget_refresh, PendingIntent.getBroadcast(context, 1101,
                Intent(context, WeatherWidgetProvider::class.java).setAction(ACTION_REFRESH), pendingFlags()))
            views.setOnClickPendingIntent(R.id.widget_settings, PendingIntent.getActivity(context, 1102,
                Intent(context, SettingsActivity::class.java), pendingFlags()))
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 1103,
                Intent(context, WeatherActivity::class.java), pendingFlags()))

            // Header: the family's red square, then "GIO 29 OTT · CITY" in small monospace capitals. The
            // square is its own view: the HyperOS 4 home screen ignores colours set on part of a text.
            val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE dd MMM", Locale.ITALIAN)).replace(".", "")
            views.setTextColor(R.id.widget_mark, p.accent)
            views.setTextColor(R.id.widget_city, p.secondary)
            views.setTextViewText(R.id.widget_city, "$date · ${WeatherPrefs.city(context)}".uppercase(Locale.ITALIAN))

            views.removeAllViews(R.id.widget_chips)
            views.removeAllViews(R.id.widget_grid)
            if (data == null) {
                views.setTextViewText(R.id.widget_updated, when (status) { WidgetStatus.REFRESHING -> "AGGIORNO…"; WidgetStatus.OFFLINE -> "OFFLINE"; else -> "" })
                views.addView(R.id.widget_chips, chip(context, R.layout.widget_chip, "Nessun dato · tocca ⟳ per scaricare", p.fg).apply {
                    setTextViewTextSize(R.id.chip_text, TypedValue.COMPLEX_UNIT_SP, 12f * m * p.textScale)
                })
                listOf(R.id.widget_grid, R.id.widget_divider, R.id.widget_hours, R.id.widget_day_items).forEach { views.setViewVisibility(it, View.GONE) }
                return views
            }

            val fetched = data.optLong("fetched_at", 0)
            val time = if (fetched > 0) DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(fetched).atZone(java.time.ZoneId.systemDefault())) else ""
            views.setTextViewText(R.id.widget_updated, when (status) {
                WidgetStatus.REFRESHING -> "AGGIORNO…"
                WidgetStatus.OFFLINE -> "OFFLINE · $time"
                else -> time
            })
            // Red time: the data is old enough that background refresh is probably being blocked.
            val stale = fetched > 0 && System.currentTimeMillis() - fetched > STALE_AFTER_MS
            if (status == WidgetStatus.OFFLINE || stale) views.setTextColor(R.id.widget_updated, p.accent)

            // 1-2 rows: data line. 3 rows: one row of tiles. 4+ rows: two rows of tiles. 5+ rows: days too.
            val forecast = data.optJSONObject("forecast") ?: JSONObject()
            if (rows <= 2) {
                views.setViewVisibility(R.id.widget_grid, View.GONE)
                views.setViewVisibility(R.id.widget_divider, View.GONE)
                views.setViewVisibility(R.id.widget_chips, View.VISIBLE)
                populateChips(context, views, data, forecast, widthDp, p, m)
            } else {
                views.setViewVisibility(R.id.widget_chips, View.GONE)
                views.setViewVisibility(R.id.widget_grid, View.VISIBLE)
                views.setViewVisibility(R.id.widget_divider, View.VISIBLE)
                populateTiles(context, views, data, forecast, if (rows == 3) 1 else 2, p, m)
            }
            val showHours = rows >= 2 && WeatherPrefs.show(context, "hourly")
            val showDays = rows >= 5 && WeatherPrefs.show(context, "daily")
            populateHours(context, views, if (showHours) forecast.optJSONObject("hourly") else null, forecast.optString("timezone", ""),
                showWind = rows >= 3, curveWidthDp = widthDp - HORIZONTAL_PADDING_DP,
                curveHeightDp = curveHeightFor(context, heightDp, rows, showDays, m), p = p, m = m)
            populateDays(context, views, if (showDays) forecast.optJSONObject("daily") else null, p, m)
            return views
        }

        /**
         * The curve takes most of the height the sections don't need, so a tall widget has no empty
         * bands. Section heights follow the item layouts (fixed dp plus text lines); half of the
         * spare height stays unclaimed so a small misestimate never clips the days.
         */
        private fun curveHeightFor(context: Context, heightDp: Float, rows: Int, showDays: Boolean, m: Float): Float {
            val line = 10f * m * TEXT_LINE
            val rain = if (WeatherPrefs.show(context, "rainprob")) line else 0f
            val wind = if (rows >= 3) maxOf(9f, line) else 0f
            val hours = 17f + rain + 25f + wind + 2f + line
            val tileRow = 51f + 9f * m * TEXT_LINE
            val days = if (showDays) line + 46f + maxOf(9f, line) else 0f
            val content = 42f + days + when {
                rows <= 2 -> 28f + hours
                else -> (if (rows == 3) 1 else 2) * tileRow + 7f + hours
            }
            val spare = heightDp / launcherScale(context) - content - CURVE_HEIGHT_DP
            return (CURVE_HEIGHT_DP + 0.5f * spare).coerceIn(CURVE_HEIGHT_DP, 52f)
        }

        /**
         * How much smaller than its layout size the home screen draws a widget. HyperOS shrinks
         * third-party widgets to about 74% (measured from tile rows and hours on a Xiaomi), so the
         * layout has that much more height than the launcher reports; other launchers draw 1:1.
         */
        private fun launcherScale(context: Context) = if (onHyperOsHome(context)) HYPEROS_SCALE else 1f

        /**
         * The HyperOS 4 home screen still shrinks every dp size but draws text at full size, so it
         * comes out about 1.4 times too large for the rest; earlier versions shrink both.
         */
        private fun textScale(context: Context) = if (onHyperOsHome(context) && hyperOsVersion() >= 4) HYPEROS4_TEXT_SCALE else 1f

        private fun onHyperOsHome(context: Context): Boolean {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            return context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == "com.miui.home"
        }

        /** HyperOS builds are numbered like "OS4.0.8.0.XOAEUXM"; 0 on any other system. */
        private fun hyperOsVersion() =
            Regex("^OS(\\d+)").find(Build.VERSION.INCREMENTAL)?.groupValues?.get(1)?.toIntOrNull() ?: 0

        /**
         * Data line: current icon and temperature, then the first values of the user's detail list.
         * Chips wrap their content and share the leftover width as even gaps. All values use one
         * text size, the largest at which the whole line fits; when that would fall below the
         * readable minimum, the last values are left out instead.
         */
        private fun populateChips(context: Context, views: RemoteViews, data: JSONObject, forecast: JSONObject, widthDp: Float, p: Palette, m: Float) {
            var availableDp = widthDp - HORIZONTAL_PADDING_DP
            if (WeatherPrefs.show(context, "current")) {
                val current = forecast.optJSONObject("current") ?: JSONObject()
                val main = RemoteViews(context.packageName, R.layout.widget_chip_main)
                val readout = Readout.bitmap(context, temperature(context, current.optDouble("temperature_2m", Double.NaN)), 22f * m, p.fg)
                main.setImageViewBitmap(R.id.chip_value, readout)
                setWeatherIcon(context, main, R.id.chip_icon, current.optInt("weather_code", 0), current.optInt("is_day", 1) == 1, p)
                views.addView(R.id.widget_chips, main)
                // Icon and gap, plus the read-out scaled to its 24 dp height.
                availableDp -= 30f + MAIN_VALUE_DP * readout.width / readout.height
            }
            if (!WeatherPrefs.show(context, "metrics")) return
            val maxSp = minOf(11f * m, 15f)
            val minSp = maxOf(9f, 8f * m)
            var metrics = WeatherMetrics.build(context, data).take(WeatherPrefs.widgetLineCount(context))
            var textSp = maxSp
            while (metrics.isNotEmpty()) {
                // A monospace glyph is 0.6 em wide; a little extra covers rounding.
                val chars = metrics.sumOf { metricValue(it).length }
                textSp = minOf(maxSp, (availableDp - metrics.size * CHIP_ICON_DP) / (0.62f * chars))
                if (textSp >= minSp || metrics.size <= 2) break
                metrics = metrics.dropLast(1)
            }
            metrics.forEach { metric ->
                val item = chip(context, R.layout.widget_chip, metricValue(metric), p.fg)
                item.setTextViewTextSize(R.id.chip_text, TypedValue.COMPLEX_UNIT_SP, textSp.coerceAtLeast(minSp) * p.textScale)
                item.setImageViewResource(R.id.chip_icon, metric.icon)
                // AQI and UV colour their icon by category.
                item.setInt(R.id.chip_icon, "setColorFilter", metric.color ?: p.secondary)
                views.addView(R.id.widget_chips, item)
            }
        }

        private fun chip(context: Context, layout: Int, text: CharSequence, color: Int) = RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.chip_text, text)
            setTextColor(R.id.chip_text, color)
        }

        /** Weather icon in the theme's variant; the monochrome style tints it like the other icons. */
        private fun setWeatherIcon(context: Context, rv: RemoteViews, viewId: Int, code: Int, isDay: Boolean, p: Palette) {
            rv.setImageViewResource(viewId, WeatherIcons.weather(code, isDay, WeatherIcons.lightBackground(context)))
            if (WeatherIcons.monochrome(context)) rv.setInt(viewId, "setColorFilter", p.icon)
        }

        /** Tile grid: "Temp." first, then the user's detail list, five per row. */
        private fun populateTiles(context: Context, views: RemoteViews, data: JSONObject, forecast: JSONObject, tileRows: Int, p: Palette, m: Float) {
            // Each tile sets its own icon, then label and value are filled in below.
            val tiles = mutableListOf<Triple<(RemoteViews) -> Unit, String, android.graphics.Bitmap>>()
            if (WeatherPrefs.show(context, "current")) {
                val current = forecast.optJSONObject("current") ?: JSONObject()
                tiles.add(Triple({ rv -> setWeatherIcon(context, rv, R.id.tile_icon, current.optInt("weather_code", 0), current.optInt("is_day", 1) == 1, p) },
                    "Temp.", valueBitmap(context, temperature(context, current.optDouble("temperature_2m", Double.NaN)), null, p, m)))
            }
            if (WeatherPrefs.show(context, "metrics")) {
                WeatherMetrics.build(context, data).forEach { metric ->
                    tiles.add(Triple({ rv ->
                        rv.setImageViewResource(R.id.tile_icon, metric.icon)
                        rv.setInt(R.id.tile_icon, "setColorFilter", p.icon)
                    }, metric.label, valueBitmap(context, metricValue(metric), metric.color, p, m)))
                }
            }
            tiles.take(tileRows * TILES_PER_ROW).chunked(TILES_PER_ROW).forEach { group ->
                val row = RemoteViews(context.packageName, R.layout.widget_tile_row)
                group.forEach { (setIcon, label, value) ->
                    val tile = RemoteViews(context.packageName, R.layout.widget_tile)
                    setIcon(tile)
                    // Micro-label voice: mono, uppercase, tracked, --text-mute.
                    tile.setTextViewText(R.id.tile_label, label.uppercase(Locale.ITALIAN))
                    tile.setImageViewBitmap(R.id.tile_value, value)
                    tile.setTextColor(R.id.tile_label, p.mute)
                    tile.setTextViewTextSize(R.id.tile_label, TypedValue.COMPLEX_UNIT_SP, 9f * m * p.textScale)
                    row.addView(R.id.tile_row, tile)
                }
                // Keep the columns aligned when the last row is short.
                repeat(TILES_PER_ROW - group.size) { row.addView(R.id.tile_row, RemoteViews(context.packageName, R.layout.widget_tile)) }
                views.addView(R.id.widget_grid, row)
            }
        }

        /** Doto number with a small mono unit ("0,0 mm" → "0,0" + "mm"); [dot] adds the AQI/UV status ●. */
        private fun valueBitmap(context: Context, value: String, dot: Int?, p: Palette, m: Float) =
            Readout.split(value).let { (number, unit) -> Readout.bitmap(context, number, 20f * m, p.fg, unit, p.secondary, dot) }

        /** The wind value ends with its compass point; the arrow already shows the direction. */
        private fun metricValue(metric: WeatherMetrics.Metric) =
            if (metric.key == "winddir") metric.value.substringBeforeLast(" ") else metric.value

        private fun populateHours(context: Context, views: RemoteViews, h: JSONObject?, timezone: String, showWind: Boolean, curveWidthDp: Float, curveHeightDp: Float, p: Palette, m: Float) {
            views.removeAllViews(R.id.widget_hour_temps)
            views.removeAllViews(R.id.widget_hour_items)
            val times = h?.optJSONArray("time")
            if (times == null) { views.setViewVisibility(R.id.widget_hours, View.GONE); return }
            views.setViewVisibility(R.id.widget_hours, View.VISIBLE)

            val now = WeatherMetrics.nowFor(timezone)
            val step = WeatherPrefs.hourStep(context)
            val count = WeatherPrefs.widgetHours(context)
            val indices = mutableListOf<Int>()
            var seen = 0
            for (i in 0 until times.length()) {
                val dt = WeatherMetrics.parseTime(times.optString(i)) ?: continue
                if (dt.isBefore(now.minusMinutes(45))) continue
                if (seen++ % step == 0) indices.add(i)
                if (indices.size >= count) break
            }

            val showRain = WeatherPrefs.show(context, "rainprob")
            val temps = indices.map { h.optJSONArray("temperature_2m")?.optDouble(it) ?: Double.NaN }
            indices.forEachIndexed { n, i ->
                val temp = RemoteViews(context.packageName, R.layout.widget_hour_temp)
                temp.setImageViewBitmap(R.id.hour_temp, Readout.bitmap(context, temperature(context, temps[n]), 14f * m, p.fg))
                views.addView(R.id.widget_hour_temps, temp)

                val item = RemoteViews(context.packageName, R.layout.widget_hour_item)
                item.setTextViewText(R.id.item_rain, "${h.optJSONArray("precipitation_probability")?.optInt(i) ?: 0}%")
                item.setViewVisibility(R.id.item_rain, if (showRain) View.VISIBLE else View.GONE)
                // Older caches have no is_day; treat those hours as daytime.
                setWeatherIcon(context, item, R.id.item_icon, h.optJSONArray("weather_code")?.optInt(i) ?: 0, h.optJSONArray("is_day")?.optInt(i, 1) != 0, p)
                item.setImageViewResource(R.id.item_wind_icon, WeatherIcons.windArrow(h.optJSONArray("wind_direction_10m")?.optDouble(i) ?: 0.0))
                item.setInt(R.id.item_wind_icon, "setColorFilter", p.secondary)
                item.setTextViewText(R.id.item_wind, wind(context, h.optJSONArray("wind_speed_10m")?.optDouble(i) ?: Double.NaN).substringBefore(" "))
                item.setViewVisibility(R.id.item_wind_row, if (showWind) View.VISIBLE else View.GONE)
                val dt = WeatherMetrics.parseTime(times.optString(i))
                item.setTextViewText(R.id.item_time, dt?.format(DateTimeFormatter.ofPattern("HH")) ?: "")
                item.setTextColor(R.id.item_rain, p.secondary)
                item.setTextColor(R.id.item_wind, p.secondary)
                // Nothing-style red marks the current hour.
                item.setTextColor(R.id.item_time, if (n == 0) p.accent else p.secondary)
                listOf(R.id.item_rain to 10f, R.id.item_wind to 10f, R.id.item_time to 10f).forEach { (viewId, size) ->
                    item.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, size * m * p.textScale)
                }
                views.addView(R.id.widget_hour_items, item)
            }

            if (WeatherPrefs.show(context, "curve") && temps.count { it.isFinite() } >= 2) {
                views.setViewVisibility(R.id.widget_curve, View.VISIBLE)
                views.setImageViewBitmap(R.id.widget_curve, curveBitmap(context, temps, curveWidthDp, curveHeightDp, p.accent))
            } else {
                views.setViewVisibility(R.id.widget_curve, View.GONE)
            }
        }

        /**
         * Smooth line through the temperatures, one point at the centre of each hour column,
         * scaled to their range and centred when that is under a degree. Drawn at the column area's width so fitXY barely stretches it;
         * the view wraps the bitmap's height, so [heightDp] is the curve's height on screen.
         */
        private fun curveBitmap(context: Context, temps: List<Double>, widthDp: Float, heightDp: Float, color: Int): Bitmap {
            val density = context.resources.displayMetrics.density
            val w = (widthDp * density).roundToInt().coerceIn(100, 2000)
            val h = (heightDp * density).roundToInt()
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val finite = temps.filter { it.isFinite() }
            val lo = finite.min()
            val hi = finite.max()
            val span = maxOf(hi - lo, 1.0)
            val mid = (hi + lo) / 2
            val pad = 2.5f * density
            val points = temps.mapIndexedNotNull { i, t ->
                if (!t.isFinite()) null
                else Pair((i + 0.5f) * w / temps.size, pad + (h - 2 * pad) * (0.5 + (mid - t) / span).toFloat())
            }
            val path = Path().apply {
                moveTo(points[0].first, points[0].second)
                for (i in 1 until points.size) {
                    val (px, py) = points[i - 1]
                    val (x, y) = points[i]
                    val midX = (px + x) / 2
                    cubicTo(midX, py, midX, y, x, y)
                }
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = 2f * density
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            Canvas(bitmap).drawPath(path, paint)
            return bitmap
        }

        private fun populateDays(context: Context, views: RemoteViews, d: JSONObject?, p: Palette, m: Float) {
            views.removeAllViews(R.id.widget_day_items)
            val times = d?.optJSONArray("time")
            if (times == null) { views.setViewVisibility(R.id.widget_day_items, View.GONE); return }
            views.setViewVisibility(R.id.widget_day_items, View.VISIBLE)
            for (i in 0 until minOf(times.length(), DAY_COUNT)) {
                val date = WeatherMetrics.parseDate(times.optString(i))
                val item = RemoteViews(context.packageName, R.layout.widget_day_item)
                item.setTextViewText(R.id.item_day, date?.format(DateTimeFormatter.ofPattern("EEE", Locale.ITALIAN))?.replace(".", "")?.uppercase(Locale.ITALIAN) ?: times.optString(i))
                setWeatherIcon(context, item, R.id.item_icon, d.optJSONArray("weather_code")?.optInt(i) ?: 0, true, p)
                val lo = temperature(context, d.optJSONArray("temperature_2m_min")?.optDouble(i) ?: Double.NaN)
                val hi = temperature(context, d.optJSONArray("temperature_2m_max")?.optDouble(i) ?: Double.NaN)
                item.setImageViewBitmap(R.id.item_temp, Readout.bitmap(context, "$lo/$hi", 12f * m, p.fg))
                item.setImageViewResource(R.id.item_wind_icon, WeatherIcons.windArrow(d.optJSONArray("wind_direction_10m_dominant")?.optDouble(i) ?: 0.0))
                item.setInt(R.id.item_wind_icon, "setColorFilter", p.secondary)
                item.setTextViewText(R.id.item_wind, wind(context, d.optJSONArray("wind_speed_10m_max")?.optDouble(i) ?: Double.NaN).substringBefore(" "))
                item.setTextColor(R.id.item_day, if (i == 0) p.accent else p.secondary)
                item.setTextColor(R.id.item_wind, p.secondary)
                listOf(R.id.item_day to 10f, R.id.item_wind to 10f).forEach { (viewId, size) ->
                    item.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, size * m * p.textScale)
                }
                views.addView(R.id.widget_day_items, item)
            }
        }

        private fun pendingFlags(): Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private fun temperature(context: Context, v: Double) = WeatherMetrics.temperature(context, v)
        private fun wind(context: Context, v: Double) = WeatherMetrics.wind(context, v)
    }
}
