package it.meteoudine.app

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale

class SettingsActivity : Activity() {
    private lateinit var t: Ui.Tokens
    private val inputs = mutableMapOf<String, EditText>()
    private val checks = mutableMapOf<String, CheckBox>()
    private val spinners = mutableMapOf<String, Spinner>()
    private lateinit var fontValue: TextView
    private lateinit var fontSeek: SeekBar
    private var selectedFont = 15
    private var chosenCoords: JSONObject? = null
    private val metricOrder = mutableListOf<String>()
    private lateinit var metricList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Ui.tokens(this)
        styleSystemBars(t.dark)
        val accent = t.accent
        val fg = t.text
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ui.dotGround(this@SettingsActivity) }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12)) }
        head.addView(TextView(this).apply {
            text = SpannableStringBuilder("■ ").apply {
                setSpan(ForegroundColorSpan(accent), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.TypefaceSpan("monospace"), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.RelativeSizeSpan(0.55f), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                append("impostazioni")
            }
            textSize = 20f; setTextColor(fg); typeface = Ui.doto(this@SettingsActivity); letterSpacing = 0.06f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        head.addView(pillButton("chiudi") { finish() })
        root.addView(head)
        root.addView(View(this).apply { setBackgroundColor(t.line) }, LinearLayout.LayoutParams(-1, maxOf(1, dp(1))).apply { leftMargin = dp(16); rightMargin = dp(16) })
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(22)) }
        scroll.addView(form)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        form.addView(section("LOCALITÀ", accent))
        addInput(form, "city", "Città da visualizzare", WeatherPrefs.city(this), fg)
        addInput(form, "latitude", "Latitudine", WeatherPrefs.latitude(this).toString(), fg)
        addInput(form, "longitude", "Longitudine", WeatherPrefs.longitude(this).toString(), fg)
        val geocode = pillButton("trova coordinate dalla città") { searchCity() }
        form.addView(geocode, fullParams())
        val gps = pillButton("usa la mia posizione") { useMyLocation() }
        form.addView(gps, fullParams())
        form.addView(TextView(this).apply { text = "La ricerca compila le coordinate; premi Salva e aggiorna per caricare la nuova località."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(2), 0, dp(8)) })

        form.addView(section("MARE E QUOTA", accent))
        addInput(form, "coast_name", "Nome costa / mare", WeatherPrefs.coastName(this), fg)
        addInput(form, "coast_lat", "Latitudine del punto marino", WeatherPrefs.coastLat(this).toString(), fg)
        addInput(form, "coast_lon", "Longitudine del punto marino", WeatherPrefs.coastLon(this).toString(), fg)
        val coastAuto = CheckBox(this).apply {
            text = "Trova automaticamente il mare più vicino"; textSize = 13f; typeface = Ui.mono; setTextColor(fg); isChecked = WeatherPrefs.coastAuto(this@SettingsActivity)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        checks["coast_auto"] = coastAuto
        form.addView(coastAuto, fullParams())
        form.addView(TextView(this).apply { text = "Con la ricerca automatica il punto marino viene scelto al primo aggiornamento dopo il cambio di città. Toglila per usare le coordinate scritte sopra."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(2), 0, dp(8)) })

        form.addView(section("SEZIONI", accent))
        listOf(
            "current" to "Condizioni attuali (icona, temperatura e vento)",
            "hourly" to "Previsioni ora per ora",
            "curve" to "Curva della temperatura sulle ore",
            "rainprob" to "Probabilità di pioggia (%) sulle ore",
            "daily" to "Previsioni giorno per giorno",
            "metrics" to "Dettagli (valori qui sotto)"
        ).forEach { (key, label) -> form.addView(checkBox(key, label, WeatherPrefs.show(this, key), fg, accent), fullParams()) }

        form.addView(section("DETTAGLI · VISIBILITÀ E ORDINE", accent))
        WeatherMetrics.KEYS.forEach { key -> checkBox(key, WeatherMetrics.LABELS.getValue(key), WeatherPrefs.show(this, key), fg, accent) }
        metricList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        form.addView(metricList, fullParams())
        renderMetricList(accent)
        form.addView(TextView(this).apply { text = "Usa ↑ ↓ per cambiare l'ordine. Il widget mostra i primi dettagli attivi: in riga a 2 righe di altezza, come riquadri da 3 righe in su (e i prossimi giorni da 5 righe)."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(2), 0, dp(8)) })

        form.addView(section("PREVISIONI ORARIE", accent))
        addSpinner(form, "hour_step", "Intervallo tra le ore", listOf("Ogni ora", "Ogni 2 ore", "Ogni 3 ore"), WeatherPrefs.hourStep(this) - 1, fg)
        addSpinner(form, "hour_count", "Ore di previsione nell'app", HOUR_COUNTS.map { "$it ore" }, HOUR_COUNTS.indexOf(WeatherPrefs.hourCount(this)).coerceAtLeast(0), fg)

        form.addView(section("ASPETTO", accent))
        addSpinner(form, "theme", "Tema colori", THEMES.map { it.second }, THEMES.indexOfFirst { it.first == WeatherPrefs.theme(this) }.coerceAtLeast(0), fg)
        addSpinner(form, "icon_style", "Stile icone meteo", listOf("Monocromatiche", "Colorate (sole giallo, pioggia blu)"), if (WeatherPrefs.iconStyle(this) == "mono") 0 else 1, fg)
        addSpinner(form, "temp_unit", "Unità temperatura", listOf("Celsius (°C)", "Fahrenheit (°F)"), if (WeatherPrefs.tempUnit(this) == "f") 1 else 0, fg)
        addSpinner(form, "wind_unit", "Unità velocità vento", listOf("m/s", "km/h"), if (WeatherPrefs.windUnit(this) == "kmh") 1 else 0, fg)
        addSpinner(form, "pressure_unit", "Unità pressione", listOf("hPa", "mmHg"), if (WeatherPrefs.pressureUnit(this) == "mmhg") 1 else 0, fg)
        form.addView(fieldLabel("Dimensione caratteri"))
        fontValue = TextView(this).apply { setTextColor(fg); textSize = 14f; typeface = Ui.mono }
        form.addView(fontValue)
        fontSeek = SeekBar(this).apply {
            max = 14; progress = (WeatherPrefs.fontSize(this@SettingsActivity) - 10).coerceIn(0, 14)
            progressTintList = android.content.res.ColorStateList.valueOf(accent); thumbTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { selectedFont = progress + 10; fontValue.text = "$selectedFont sp · caratteri app e widget" }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        selectedFont = WeatherPrefs.fontSize(this); fontValue.text = "$selectedFont sp · caratteri app e widget"
        form.addView(fontSeek, fullParams())

        form.addView(section("WIDGET E AGGIORNAMENTI", accent))
        val widgets = AppWidgetManager.getInstance(this)
        if (widgets.isRequestPinAppWidgetSupported) {
            form.addView(pillButton("aggiungi widget alla home") { pinWidget(widgets) }, fullParams())
        }
        addSpinner(form, "refresh_hours", "Aggiornamento automatico", listOf("Ogni ora", "Ogni 2 ore", "Ogni 3 ore", "Ogni 6 ore"), when (WeatherPrefs.refreshHours(this)) { 2 -> 1; 3 -> 2; else -> if (WeatherPrefs.refreshHours(this) >= 6) 3 else 0 }, fg)
        val compact = CheckBox(this).apply {
            text = "Widget compatto: solo intestazione e riga dati"; textSize = 13f; typeface = Ui.mono; setTextColor(fg); isChecked = WeatherPrefs.forceCompact(this@SettingsActivity)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        checks["widget_compact"] = compact
        form.addView(compact, fullParams())
        addSpinner(form, "widget_line_count", "Dettagli nella riga dati del widget", LINE_COUNTS.map { "$it valori" }, LINE_COUNTS.indexOf(WeatherPrefs.widgetLineCount(this)).coerceAtLeast(0), fg)
        addSpinner(form, "widget_hours", "Ore nel widget", WIDGET_HOURS.map { "$it ore" }, WIDGET_HOURS.indexOf(WeatherPrefs.widgetHours(this)).coerceAtLeast(0), fg)
        form.addView(pillButton("consenti aggiornamenti in background") { askIgnoreBatteryOptimizations() }, fullParams())
        if (isXiaomi()) {
            form.addView(pillButton("avvio automatico (xiaomi)") { openXiaomiAutostart() }, fullParams())
            form.addView(TextView(this).apply { text = "Sui telefoni Xiaomi attiva sia \"Nessuna restrizione\" per la batteria sia l'avvio automatico, altrimenti il sistema blocca l'aggiornamento orario."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(2), 0, dp(8)) })
        }
        form.addView(TextView(this).apply { text = "Puoi anche ridimensionare il widget dalla schermata Home: l'altezza minima è pensata per una riga, mentre due celle verticali mostrano più dettagli. Android può posticipare gli aggiornamenti automatici per risparmiare batteria; ↻ forza una richiesta immediata."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(2), 0, dp(10)) })

        // .btn.primary — the one red action on the screen.
        form.addView(pillButton("salva e aggiorna meteo", primary = true) { saveAndRefresh() }, fullParams().apply { topMargin = dp(18) })
        form.addView(TextView(this).apply { text = "Servizio: Open-Meteo (senza chiave API). Dati meteo con licenza CC BY 4.0; la qualità dell'aria e le onde sono stime modellistiche e possono avere copertura o disponibilità differenti."; textSize = 11f; typeface = Ui.mono; setTextColor(t.textMute); setPadding(0, dp(12), 0, 0) })
        root.padForSystemBars()
        setContentView(root)
    }

    private fun searchCity() {
        val city = inputs["city"]?.text?.toString()?.trim().orEmpty()
        if (city.isBlank()) { Toast.makeText(this, "Inserisci una città", Toast.LENGTH_SHORT).show(); return }
        Toast.makeText(this, "Cerco la località…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val result = WeatherRepository.geocode(city)
                runOnUiThread {
                    chosenCoords = result
                    inputs["latitude"]?.setText(result.optDouble("latitude").toString())
                    inputs["longitude"]?.setText(result.optDouble("longitude").toString())
                    val fullName = buildList {
                        add(result.optString("name", city))
                        val admin = result.optString("admin1", "")
                        val country = result.optString("country", "")
                        if (admin.isNotBlank() && admin != result.optString("name")) add(admin)
                        if (country.isNotBlank()) add(country)
                    }.joinToString(", ")
                    Toast.makeText(this, "Trovata: $fullName", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Ricerca non riuscita: ${e.message ?: "verifica la rete"}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun saveAndRefresh() {
        val values = mutableMapOf<String, Any>()
        values["city"] = inputs["city"]?.text?.toString()?.trim().orEmpty().ifBlank { "Udine" }
        listOf("latitude", "longitude", "coast_name", "coast_lat", "coast_lon").forEach { key ->
            values[key] = inputs[key]?.text?.toString()?.trim().orEmpty()
        }
        for ((key, check) in checks) {
            if (key in listOf("widget_compact", "coast_auto")) values[key] = check.isChecked else values["show_$key"] = check.isChecked
        }
        // Re-enabling automatic search forgets the old point so the next refresh looks again.
        if (checks["coast_auto"]?.isChecked == true && !WeatherPrefs.coastAuto(this)) values["coast_for_lat"] = ""
        values["metric_order"] = metricOrder.joinToString(",")
        values["hour_step"] = (spinners["hour_step"]?.selectedItemPosition ?: 0) + 1
        values["hour_count"] = HOUR_COUNTS[spinners["hour_count"]?.selectedItemPosition ?: 1]
        values["widget_line_count"] = LINE_COUNTS[spinners["widget_line_count"]?.selectedItemPosition ?: 2]
        values["widget_hours"] = WIDGET_HOURS[spinners["widget_hours"]?.selectedItemPosition ?: 3]
        values["font_size"] = selectedFont
        values["theme"] = THEMES[spinners["theme"]?.selectedItemPosition ?: 0].first
        values["icon_style"] = if ((spinners["icon_style"]?.selectedItemPosition ?: 0) == 0) "mono" else "color"
        values["temp_unit"] = if ((spinners["temp_unit"]?.selectedItemPosition ?: 0) == 1) "f" else "c"
        values["wind_unit"] = if ((spinners["wind_unit"]?.selectedItemPosition ?: 0) == 1) "kmh" else "ms"
        values["pressure_unit"] = if ((spinners["pressure_unit"]?.selectedItemPosition ?: 0) == 1) "mmhg" else "hpa"
        values["refresh_hours"] = when (spinners["refresh_hours"]?.selectedItemPosition ?: 0) { 1 -> 2; 2 -> 3; 3 -> 6; else -> 1 }
        val coordKeys = if (checks["coast_auto"]?.isChecked == true) listOf("latitude", "longitude") else listOf("latitude", "longitude", "coast_lat", "coast_lon")
        for (key in coordKeys) {
            val value = (values[key] as String).toDoubleOrNull()
            if (value == null || value !in -180.0..180.0 || (key == "latitude" && value !in -90.0..90.0) || (key == "coast_lat" && value !in -90.0..90.0)) {
                Toast.makeText(this, "Controlla le coordinate: $key non è valida", Toast.LENGTH_LONG).show(); return
            }
        }
        WeatherPrefs.save(this, values)
        WeatherRefreshWorker.schedule(this)
        WeatherRefreshWorker.refreshNow(this)
        WeatherWidgetProvider.updateAll(this)
        Toast.makeText(this, "Impostazioni salvate. Aggiornamento richiesto.", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun checkBox(key: String, label: String, checked: Boolean, fg: Int, accent: Int) = CheckBox(this).apply {
        text = label; textSize = 13f; typeface = Ui.mono; setTextColor(fg); isChecked = checked
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        checks[key] = this
    }

    /** Rebuilds the metric rows; the CheckBoxes are reused so their state survives a move. */
    private fun renderMetricList(accent: Int) {
        if (metricOrder.isEmpty()) metricOrder.addAll(WeatherPrefs.metricOrder(this))
        metricList.removeAllViews()
        metricOrder.forEachIndexed { index, key ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val box = checks.getValue(key)
            (box.parent as? LinearLayout)?.removeView(box)
            row.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(moveButton("↑", index > 0, accent) { move(index, index - 1, accent) })
            row.addView(moveButton("↓", index < metricOrder.lastIndex, accent) { move(index, index + 1, accent) })
            metricList.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun move(from: Int, to: Int, accent: Int) {
        metricOrder.add(to, metricOrder.removeAt(from))
        renderMetricList(accent)
    }

    private fun moveButton(label: String, enabled: Boolean, accent: Int, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 18f; gravity = Gravity.CENTER; setTextColor(t.textDim); typeface = Ui.mono
        alpha = if (enabled) 1f else 0.25f; isEnabled = enabled
        contentDescription = if (label == "↑") "Sposta su" else "Sposta giù"
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        setOnClickListener { action() }
    }

    /** Asks the launcher to place the widget; it shows its own confirmation. */
    private fun pinWidget(widgets: AppWidgetManager) {
        if (!widgets.requestPinAppWidget(ComponentName(this, WeatherWidgetProvider::class.java), null, null)) {
            Toast.makeText(this, "Il launcher non permette di aggiungere widget da qui", Toast.LENGTH_LONG).show()
        }
    }

    private fun askIgnoreBatteryOptimizations() {
        val power = getSystemService(PowerManager::class.java)
        if (power.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Già attivo: l'app può aggiornarsi in background", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            openAppDetails()
        }
    }

    private fun isXiaomi() = Build.MANUFACTURER.lowercase(Locale.ROOT) in listOf("xiaomi", "redmi", "poco")

    private fun openXiaomiAutostart() {
        val intent = Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        try { startActivity(intent) } catch (_: Exception) { openAppDetails() }
    }

    private fun openAppDetails() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun useMyLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
            return
        }
        val manager = getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { manager.isProviderEnabled(it) }
        if (provider == null) { Toast.makeText(this, "Attiva la localizzazione del telefono", Toast.LENGTH_LONG).show(); return }
        Toast.makeText(this, "Cerco la posizione…", Toast.LENGTH_SHORT).show()
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                manager.getCurrentLocation(provider, null, mainExecutor) { location -> onLocation(location) }
            } else {
                val last = manager.getLastKnownLocation(provider)
                @Suppress("DEPRECATION")
                if (last != null) onLocation(last) else manager.requestSingleUpdate(provider, { onLocation(it) }, mainLooper)
            }
        } catch (_: SecurityException) {
            Toast.makeText(this, "Permesso di posizione negato", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_LOCATION) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) useMyLocation()
        else Toast.makeText(this, "Senza permesso puoi cercare la città per nome", Toast.LENGTH_LONG).show()
    }

    private fun onLocation(location: Location?) {
        if (location == null) { Toast.makeText(this, "Posizione non disponibile, riprova all'aperto", Toast.LENGTH_LONG).show(); return }
        inputs["latitude"]?.setText(String.format(Locale.US, "%.4f", location.latitude))
        inputs["longitude"]?.setText(String.format(Locale.US, "%.4f", location.longitude))
        Thread {
            val name = try {
                @Suppress("DEPRECATION")
                Geocoder(this, Locale.ITALIAN).getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()?.locality
            } catch (_: Exception) { null }
            runOnUiThread {
                if (!name.isNullOrBlank()) inputs["city"]?.setText(name)
                Toast.makeText(this, "Posizione trovata${if (name.isNullOrBlank()) "" else ": $name"}. Premi Salva e aggiorna.", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun addInput(parent: LinearLayout, key: String, label: String, initial: String, fg: Int) {
        parent.addView(fieldLabel(label))
        val edit = EditText(this).apply {
            setSingleLine(true); textSize = 14f; typeface = Ui.mono; setText(initial); setTextColor(fg); setHintTextColor(t.textMute)
            setHint(label); setPadding(dp(12), dp(10), dp(12), dp(10))
            background = Ui.panel(this@SettingsActivity, t.panel2, Ui.RADIUS_SM)
        }
        inputs[key] = edit
        parent.addView(edit, fullParams().apply { bottomMargin = dp(5) })
    }

    private fun addSpinner(parent: LinearLayout, key: String, label: String, options: List<String>, selected: Int, fg: Int) {
        parent.addView(fieldLabel(label))
        val spinner = Spinner(this).apply {
            background = Ui.panel(this@SettingsActivity, t.panel2, Ui.RADIUS_SM)
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        spinner.setPopupBackgroundDrawable(Ui.panel(this, t.panel2, Ui.RADIUS_SM))
        // Mono, like the rest of the screen: the stock spinner rows use the system font.
        spinner.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, options) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup) = mono(super.getView(position, convertView, parent))
            override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup) = mono(super.getDropDownView(position, convertView, parent))
            private fun mono(view: View) = view.apply { (this as TextView).apply { typeface = Ui.mono; textSize = 14f; setTextColor(t.text) } }
        }
        spinner.setSelection(selected.coerceIn(options.indices))
        spinners[key] = spinner
        parent.addView(spinner, fullParams())
    }

    /** "// TITLE" — red slashes, tracked mono label. */
    private fun section(title: String, accent: Int) = TextView(this).apply {
        text = SpannableStringBuilder("// ").apply {
            setSpan(ForegroundColorSpan(accent), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append(title.uppercase(Locale.ITALIAN))
        }
        textSize = 11f; setTextColor(t.text); typeface = Ui.monoBold; letterSpacing = 0.12f
        setPadding(0, dp(22), 0, dp(8))
    }

    /** .label — 10sp mono, uppercase, tracked, --text-mute. */
    private fun fieldLabel(label: String) = TextView(this).apply {
        text = label.uppercase(Locale.ITALIAN); textSize = 10f; typeface = Ui.monoBold; letterSpacing = 0.14f; setTextColor(t.textMute)
        setPadding(0, dp(10), 0, dp(4))
    }

    /** .btn — pill, outline-first, mono; [primary] owns the red. */
    private fun pillButton(label: String, primary: Boolean = false, action: () -> Unit) = TextView(this).apply {
        text = label; textSize = 12f; typeface = if (primary) Ui.monoBold else Ui.mono; letterSpacing = 0.05f
        gravity = Gravity.CENTER; setTextColor(if (primary) t.accent else t.text)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = Ui.pill(this@SettingsActivity, primary)
        setOnClickListener { action() }
    }
    private fun fullParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_LOCATION = 41
        private val HOUR_COUNTS = listOf(12, 24, 48)
        private val LINE_COUNTS = listOf(3, 4, 5, 6)
        private val WIDGET_HOURS = listOf(5, 6, 7, 8, 9, 10)
        private val THEMES = listOf("dark" to "Scuro (nero puro)", "light" to "Chiaro (bianco puro)", "system" to "Segui il sistema")
    }
}
