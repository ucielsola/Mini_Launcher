package com.minimal.launcher

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.URLEncoder
import java.util.concurrent.Executors

internal class WeatherSettingsActivity : AppCompatActivity() {
    private lateinit var rows: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var busy = false
    private var resumed = false
    private var result: Result<List<WidgetData.Location>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        Theme.init(this)
        super.onCreate(savedInstanceState)
        Theme.update(this)
        setContentView(R.layout.activity_settings)
        findViewById<TextView>(R.id.settingsTitle).text = "Clima · ubicaciones"
        findViewById<View>(R.id.backBtn).setOnClickListener { finish() }
        rows = findViewById(R.id.settingsRows)
        render()
    }

    override fun onResume() { super.onResume(); resumed = true; showResult() }
    override fun onPause() { resumed = false; super.onPause() }
    override fun onDestroy() { executor.shutdownNow(); handler.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun render() {
        rows.removeAllViews()
        val state = WeatherLocations.load(this)
        label("El orden de esta lista es el orden del swipe del widget. Tocá una ciudad para moverla, seleccionarla o quitarla.")
        state.places.forEachIndexed { index, place ->
            button("${index + 1}. ${place.name}${if (place.id == state.selectedId) " ✓" else ""}") { edit(place) }
        }
        button(if (busy) "Buscando ubicación…" else "+ Agregar ubicación") { if (!busy) addLocation() }
        label("Clima actual y pronóstico de 7 días · °C · km/h\nActualiza cada 15 minutos en el home.\n\nOpen-Meteo · GeoNames. Las ciudades se agregan manualmente; no se usa GPS.")
    }

    private fun edit(place: WidgetData.Location) {
        val state = WeatherLocations.load(this)
        val index = state.places.indexOfFirst { it.id == place.id }
        fun change(transform: (WeatherLocations.State) -> WeatherLocations.State) {
            WeatherLocations.save(this, transform(WeatherLocations.load(this))); render()
        }
        val options = mutableListOf(MinimalDialog.MenuRow("Mostrar en el widget") { change { it.select(place.id) } })
        if (index > 0) options += MinimalDialog.MenuRow("↑ Mover hacia arriba") { change { it.move(place.id, -1) } }
        if (index < state.places.lastIndex) options += MinimalDialog.MenuRow("↓ Mover hacia abajo") { change { it.move(place.id, 1) } }
        options += MinimalDialog.MenuRow("Quitar ubicación") {
            MinimalDialog.confirm(this, title = "Quitar ubicación", message = place.name,
                positiveText = "Quitar", negativeText = "Cancelar", onPositive = { change { it.remove(place.id) } })
        }
        MinimalDialog.toggleMenu(this, place.name, rows = options)
    }

    private fun addLocation() {
        MinimalDialog.textInput(this, "Agregar ubicación", "Ciudad, provincia o país") { query ->
            if (query.length < 2) { message("Escribí al menos dos letras para buscar una ciudad."); return@textInput }
            busy = true; render()
            executor.execute {
                val found = runCatching { WidgetData.locations(WidgetHttp.get(
                    "https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(query, "UTF-8") + "&count=10&language=es&format=json")) }
                handler.post {
                    if (isDestroyed || isFinishing) return@post
                    busy = false; result = found; render(); showResult()
                }
            }
        }
    }

    private fun showResult() {
        if (!resumed) return
        val found = result ?: return
        result = null
        found.onSuccess { matches ->
            if (matches.isEmpty()) message("No se encontraron ubicaciones. Probá agregando la provincia o el país.")
            else MinimalDialog.singleChoice(this, "Elegí una ubicación", matches.map { it.name }.toTypedArray(), -1) { index ->
                WeatherLocations.save(this, WeatherLocations.load(this).add(matches[index])); render()
            }
        }.onFailure { message("No se pudo buscar la ciudad. Revisá tu conexión y volvé a intentar.") }
    }

    private fun label(value: String) = rows.addView(TextView(this).apply {
        text = value; textSize = 12f * FontManager.sizeMultiplier(this@WeatherSettingsActivity)
        typeface = FontManager.getTypeface(this@WeatherSettingsActivity)
        setTextColor(getColor(R.color.grey_dim)); setPadding(dp(20), dp(16), dp(20), dp(16))
    })

    private fun button(value: String, action: () -> Unit) {
        rows.addView(TextView(this).apply {
            text = value; textSize = 14f * FontManager.sizeMultiplier(this@WeatherSettingsActivity)
            typeface = FontManager.getTypeface(this@WeatherSettingsActivity)
            setTextColor(Theme.fg); setPadding(dp(20), dp(16), dp(20), dp(16))
            minHeight = dp(52); gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.ripple_item); isFocusable = true
            setOnClickListener { action() }
        })
        rows.addView(View(this).apply { setBackgroundColor(getColor(R.color.grey_border)) }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun message(value: String) = MinimalDialog.confirm(this, title = "Clima", message = value,
        positiveText = "Cerrar", onPositive = {})
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
