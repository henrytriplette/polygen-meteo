package it.meteoudine.app

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Main screen in the triplet·design voice: dot-grid ground, hairline panels, mono labels, Doto read-outs. */
class WeatherActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var t: Ui.Tokens
    private lateinit var doto: Typeface
    private var refreshing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WeatherRefreshWorker.schedule(this)
        buildBase()
        render(WeatherRepository.cached(this))
        if (WeatherRepository.cached(this) == null) refresh(true)
    }

    override fun onResume() {
        super.onResume()
        // Settings may have switched theme: rebuild with the new tokens.
        if (::t.isInitialized && t != Ui.tokens(this)) buildBase()
        if (::root.isInitialized) render(WeatherRepository.cached(this))
    }

    private fun buildBase() {
        t = Ui.tokens(this)
        doto = Ui.doto(this)
        styleSystemBars(t.dark)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = Ui.dotGround(this@WeatherActivity)
        }

        // Wordmark row: red square + dot-matrix name, pill actions on the right, hairline below.
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = SpannableStringBuilder("■ ").apply {
                setSpan(ForegroundColorSpan(t.accent), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                // Doto has no ■: draw it in mono, smaller, so it sits on the baseline like the web wordmark.
                setSpan(TypefaceSpan("monospace"), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(RelativeSizeSpan(0.55f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                append("meteo·udine")
            }
            typeface = doto; textSize = 20f; setTextColor(t.text); letterSpacing = 0.06f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(pillButton(R.drawable.ic_refresh, "aggiorna") { refresh(false) })
        head.addView(pillButton(R.drawable.ic_settings, null) { startActivity(Intent(this, SettingsActivity::class.java)) }.apply {
            (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(8)
            contentDescription = "Impostazioni"
        })
        outer.addView(head)
        outer.addView(hairline(), LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(12) })

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(14), 0, dp(8)) }
        content.addView(card().apply { tag = "currentCard" })
        content.addView(sectionTitle("prossime ore", "").apply { tag = "hourTitle" })
        content.addView(card().apply { tag = "hourCard" })
        content.addView(sectionTitle("prossimi giorni", "7g").apply { tag = "dayTitle" })
        content.addView(card().apply { tag = "dayCard" })
        content.addView(sectionTitle("dettagli", "adesso").apply { tag = "metricsTitle" })
        content.addView(card().apply { tag = "metricsCard" })
        content.addView(mono("Dati: Open-Meteo (CC BY 4.0) · le previsioni possono differire dalle condizioni locali.", 10, t.textMute).apply {
            setPadding(dp(2), dp(10), dp(2), dp(6))
        })
        scroll.addView(content)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root = outer
        root.padForSystemBars()
        setContentView(root)
    }

    /** "// LABEL  description" — red slashes, tracked mono label, dim note. */
    private fun sectionTitle(title: String, note: String) = TextView(this).apply {
        text = SpannableStringBuilder("// ").apply {
            setSpan(ForegroundColorSpan(t.accent), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val start = length
            append(title.uppercase(Locale.ITALIAN))
            setSpan(ForegroundColorSpan(t.text), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (note.isNotEmpty()) {
                val noteStart = length
                append("   $note")
                setSpan(ForegroundColorSpan(t.textMute), noteStart, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        typeface = Ui.monoBold; textSize = scaled(11); letterSpacing = 0.12f
        setPadding(dp(2), dp(18), dp(2), dp(8))
    }

    /** .card — flat panel, 1px hairline, column rhythm. */
    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = Ui.panel(this@WeatherActivity, t.panel, Ui.RADIUS)
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    /** .btn — pill, outline-first, mono. */
    private fun pillButton(icon: Int, label: String?, action: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(dp(12), dp(7), dp(12), dp(7))
        background = Ui.pill(this@WeatherActivity)
        addView(ImageView(this@WeatherActivity).apply { setImageResource(icon); setColorFilter(t.text) }, LinearLayout.LayoutParams(dp(16), dp(16)))
        if (label != null) addView(mono(label, 11, t.text).apply { setPadding(dp(6), 0, 0, 0) })
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-2, dp(34))
    }

    private fun hairline() = View(this).apply { setBackgroundColor(t.line) }

    private fun render(data: JSONObject?) {
        if (!::root.isInitialized) return
        val currentCard = card("currentCard") ?: return
        currentCard.removeAllViews()
        currentCard.visibility = if (WeatherPrefs.show(this, "current")) View.VISIBLE else View.GONE
        if (data == null) {
            currentCard.addView(label("adesso · ${WeatherPrefs.city(this)}"))
            currentCard.addView(mono("Nessun dato meteo ancora disponibile. Alla prima connessione scarico le previsioni; senza rete resta l'ultima cache.", 12, t.textDim).apply { setPadding(0, dp(8), 0, 0) })
            listOf("hourCard", "dayCard", "metricsCard").forEach { card(it)?.removeAllViews() }
            return
        }
        val f = data.optJSONObject("forecast") ?: JSONObject()
        val current = f.optJSONObject("current") ?: JSONObject()

        // Hero: label row, big Doto read-out with the icon, then mono detail lines.
        val fetched = data.optLong("fetched_at", 0L)
        val stale = fetched > 0 && System.currentTimeMillis() - fetched > 2 * 60 * 60 * 1000L
        val updated = if (fetched > 0) DateTimeFormatter.ofPattern("HH:mm · dd MMM", Locale.ITALIAN).format(java.time.Instant.ofEpochMilli(fetched).atZone(java.time.ZoneId.systemDefault())) else "—"
        currentCard.addView(label("adesso · ${WeatherPrefs.city(this)}"))

        val code = current.optInt("weather_code", 0)
        val hero = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(6)) }
        hero.addView(readout(temp(current.optDouble("temperature_2m", Double.NaN)), 60, t.textBright), LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(weatherImage(code, current.optInt("is_day", 1) == 1, 56))
        currentCard.addView(hero)
        currentCard.addView(mono(weatherDescription(code), 14, t.text))
        val windFrom = current.optDouble("wind_direction_10m", 0.0)
        currentCard.addView(mono("vento ${WeatherMetrics.flowArrow(windFrom)} ${windText(current.optDouble("wind_speed_10m", Double.NaN))} da ${WeatherMetrics.compass(windFrom)} · percepita ${temp(current.optDouble("apparent_temperature", Double.NaN))}", 11, t.textDim).apply { setPadding(0, dp(4), 0, 0) })
        // Red when old: background refresh is probably being blocked.
        currentCard.addView(label("aggiornato $updated").apply { setPadding(0, dp(12), 0, 0); if (stale) setTextColor(t.accent) })

        val step = WeatherPrefs.hourStep(this)
        (root.findViewWithTag<TextView>("hourTitle"))?.let { title ->
            val note = "${WeatherPrefs.hourCount(this)}h${if (step == 1) "" else " · passo ${step}h"}"
            title.text = sectionTitle("prossime ore", note).text
        }
        populateHourly(card("hourCard"), f)
        populateDaily(card("dayCard"), f)
        populateMetrics(card("metricsCard"), data)
        listOf("hourTitle" to "hourly", "hourCard" to "hourly", "dayTitle" to "daily", "dayCard" to "daily", "metricsTitle" to "metrics", "metricsCard" to "metrics").forEach { (tag, key) ->
            root.findViewWithTag<View>(tag)?.visibility = if (WeatherPrefs.show(this, key)) View.VISIBLE else View.GONE
        }
    }

    private fun populateHourly(card: LinearLayout?, f: JSONObject) {
        if (card == null) return
        card.removeAllViews()
        card.setPadding(dp(10), dp(10), dp(10), dp(10))
        val h = f.optJSONObject("hourly") ?: return
        val times = h.optJSONArray("time") ?: return
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val now = WeatherMetrics.nowFor(f.optString("timezone", ""))
        val step = WeatherPrefs.hourStep(this)
        val span = WeatherPrefs.hourCount(this)
        val showRain = WeatherPrefs.show(this, "rainprob")
        var added = 0
        for (i in 0 until times.length()) {
            val dt = WeatherMetrics.parseTime(times.optString(i)) ?: continue
            if (dt.isBefore(now.minusMinutes(50))) continue
            if (added % step == 0) {
                val first = strip.childCount == 0
                // Raised cell (--panel-2) with its own hairline; the current hour is outlined in red.
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(6), dp(10), dp(6), dp(10))
                    background = Ui.panel(this@WeatherActivity, t.panel2, Ui.RADIUS_SM, if (first) t.accent else t.line)
                    layoutParams = LinearLayout.LayoutParams(dp(78), -2).apply { rightMargin = dp(8) }
                }
                val time = if (dt.toLocalDate() == now.toLocalDate()) dt.format(DateTimeFormatter.ofPattern("HH:mm")) else dt.format(DateTimeFormatter.ofPattern("EEE HH", Locale.ITALIAN))
                item.addView(label(time).apply { if (first) setTextColor(t.accent) })
                item.addView(weatherImage(h.optJSONArray("weather_code")?.optInt(i) ?: 0, h.optJSONArray("is_day")?.optInt(i, 1) != 0, 28).apply {
                    (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(6); bottomMargin = dp(4) }
                })
                item.addView(readout(temp(h.optJSONArray("temperature_2m")?.optDouble(i) ?: Double.NaN), 20, t.text))
                val arrow = WeatherMetrics.flowArrow(h.optJSONArray("wind_direction_10m")?.optDouble(i) ?: 0.0)
                // Number only: the unit would wrap in a 78dp cell; it is shown in the day rows and details.
                item.addView(mono("$arrow ${windText(h.optJSONArray("wind_speed_10m")?.optDouble(i) ?: Double.NaN).substringBefore(" ")}", 10, t.textDim).apply { setPadding(0, dp(4), 0, 0) })
                if (showRain) item.addView(mono("${h.optJSONArray("precipitation_probability")?.optInt(i) ?: 0}%", 10, t.textMute))
                strip.addView(item)
            }
            added++
            if (added >= span) break
        }
        card.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        if (strip.childCount == 0) card.addView(mono("Previsioni orarie non disponibili", 12, t.textDim))
    }

    private fun populateDaily(card: LinearLayout?, f: JSONObject) {
        if (card == null) return
        card.removeAllViews()
        card.setPadding(dp(16), dp(4), dp(16), dp(4))
        val d = f.optJSONObject("daily") ?: return
        val times = d.optJSONArray("time") ?: return
        for (i in 0 until times.length()) {
            val date = WeatherMetrics.parseDate(times.optString(i))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
            val day = date?.format(DateTimeFormatter.ofPattern("EEE dd", Locale.ITALIAN))?.replace(".", "") ?: times.optString(i)
            row.addView(label(day).apply { if (i == 0) setTextColor(t.accent) }, LinearLayout.LayoutParams(dp(62), -2))
            row.addView(weatherImage(d.optJSONArray("weather_code")?.optInt(i) ?: 0, true, 26).apply { (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(12) })
            val low = temp(d.optJSONArray("temperature_2m_min")?.optDouble(i) ?: Double.NaN)
            val high = temp(d.optJSONArray("temperature_2m_max")?.optDouble(i) ?: Double.NaN)
            val temps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            temps.addView(readout("$low/$high", 18, t.text))
            if (WeatherPrefs.show(this, "rainprob")) {
                val chance = d.optJSONArray("precipitation_probability_max")?.optDouble(i, Double.NaN) ?: Double.NaN
                val amount = d.optJSONArray("precipitation_sum")?.optDouble(i, Double.NaN) ?: Double.NaN
                temps.addView(mono("${WeatherMetrics.percent(chance)} · ${WeatherMetrics.number(amount, "%.1fmm")}", 10, t.textMute).apply { maxLines = 1 })
            }
            row.addView(temps, LinearLayout.LayoutParams(0, -2, 1f))
            val arrow = WeatherMetrics.flowArrow(d.optJSONArray("wind_direction_10m_dominant")?.optDouble(i) ?: 0.0)
            row.addView(mono("$arrow ${windText(d.optJSONArray("wind_speed_10m_max")?.optDouble(i) ?: Double.NaN)}", 11, t.textDim))
            card.addView(row)
            if (i < times.length() - 1) card.addView(hairline(), LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun populateMetrics(card: LinearLayout?, data: JSONObject) {
        if (card == null) return
        card.removeAllViews()
        card.setPadding(dp(16), dp(4), dp(16), dp(4))
        val coast = data.optString("coast_name", WeatherPrefs.coastName(this))
        val items = WeatherMetrics.build(this, data).map { if (it.key == "waves") it.copy(label = "Onde · $coast") else it }
        if (items.isEmpty()) { card.addView(mono("Nessun dettaglio selezionato. Apri ⚙ per abilitarli.", 12, t.textDim).apply { setPadding(0, dp(10), 0, dp(10)) }); return }
        items.chunked(2).forEachIndexed { rowIndex, rowItems ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
            rowItems.forEach { metric ->
                val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(12), dp(8), dp(12)); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                head.addView(ImageView(this).apply { setImageResource(metric.icon); setColorFilter(t.textMute) }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { rightMargin = dp(6) })
                head.addView(label(metric.label))
                cell.addView(head)
                cell.addView(valueText(metric.value, metric.color).apply { setPadding(0, dp(6), 0, 0) })
                row.addView(cell)
            }
            if (rowItems.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            card.addView(row)
            if (rowIndex < items.chunked(2).lastIndex) card.addView(hairline(), LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    /** Doto number with a small mono unit ("0,0 mm" → Doto "0,0" + mono "mm"); [dot] adds a status ●. */
    private fun valueText(value: String, dot: Int?) = TextView(this).apply {
        val match = Regex("^([−-]?[0-9.,]+°?F?)\\s*(.*)$").find(value)
        val text = SpannableStringBuilder(match?.groupValues?.get(1) ?: value)
        val unit = match?.groupValues?.get(2).orEmpty()
        if (match == null) text.setSpan(TypefaceSpan("monospace"), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (unit.isNotEmpty()) {
            val start = text.length
            text.append(" $unit")
            text.setSpan(TypefaceSpan("monospace"), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(0.5f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(t.textDim), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (dot != null) {
            val start = text.length
            text.append(" ●")
            text.setSpan(TypefaceSpan("monospace"), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(ForegroundColorSpan(dot), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(0.6f), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        this.text = text
        typeface = doto; textSize = scaled(24); setTextColor(t.text)
    }

    private fun card(tag: String) = root.findViewWithTag<LinearLayout>(tag)

    private fun refresh(quiet: Boolean) {
        if (refreshing) return
        refreshing = true
        Toast.makeText(this, "Aggiornamento meteo…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val data = WeatherRepository.fetchAndCache(this)
                runOnUiThread { refreshing = false; render(data); if (!quiet) Toast.makeText(this, "Meteo aggiornato", Toast.LENGTH_SHORT).show() }
            } catch (e: Exception) {
                runOnUiThread { refreshing = false; render(WeatherRepository.cached(this)); Toast.makeText(this, "Rete non disponibile: mostro gli ultimi dati salvati", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun scaled(sp: Int) = (sp * WeatherPrefs.fontSize(this) / 15f).coerceAtLeast(8f)

    /** Mono everywhere — the technical voice. */
    private fun mono(s: String, sp: Int, color: Int) = TextView(this).apply {
        text = s; setTextColor(color); textSize = scaled(sp); typeface = Ui.mono; letterSpacing = 0.02f
    }

    /** .label — 10sp mono, uppercase, tracked, --text-mute. */
    private fun label(s: String) = TextView(this).apply {
        text = s.uppercase(Locale.ITALIAN); setTextColor(t.textMute); textSize = scaled(10); typeface = Ui.monoBold; letterSpacing = 0.14f
        maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
    }

    /** .dot-matrix — Doto for numeric read-outs. */
    private fun readout(s: String, sp: Int, color: Int) = TextView(this).apply {
        text = s; setTextColor(color); textSize = scaled(sp); typeface = doto; letterSpacing = 0.04f; includeFontPadding = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun temp(v: Double) = WeatherMetrics.temperature(this, v)
    private fun windText(v: Double) = WeatherMetrics.wind(this, v)

    /** Weather icon in the theme's variant; the monochrome style tints it like the other icons. */
    private fun weatherImage(code: Int, isDay: Boolean, sizeDp: Int) = ImageView(this).apply {
        setImageResource(WeatherIcons.weather(code, isDay, WeatherIcons.lightBackground(this@WeatherActivity)))
        if (WeatherIcons.monochrome(this@WeatherActivity)) setColorFilter(t.textDim)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun weatherDescription(code: Int) = when (code) { 0 -> "Sereno"; 1 -> "Prevalentemente sereno"; 2 -> "Parzialmente nuvoloso"; 3 -> "Coperto"; 45,48 -> "Nebbia"; in 51..57 -> "Pioviggine"; in 61..67 -> "Pioggia"; in 71..77 -> "Neve"; in 80..82 -> "Rovesci"; in 85..86 -> "Rovesci di neve"; in 95..99 -> "Temporale"; else -> "Condizioni meteo" }
}
