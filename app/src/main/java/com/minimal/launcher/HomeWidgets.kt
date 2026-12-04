package com.minimal.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/** Home-only polling: no services, alarms, notifications, location permission or background work. */
internal class HomeWidgets(private val activity: Activity) {
    private val prefs = activity.getSharedPreferences("home_widgets", Activity.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(3)
    private val root = activity.findViewById<View>(R.id.homeWidgets)
    private val weatherView = activity.findViewById<View>(R.id.weatherWidget)
    private val placeText = activity.findViewById<TextView>(R.id.weatherLocation)
    private val currentText = activity.findViewById<TextView>(R.id.weatherCurrent)
    private val forecast = activity.findViewById<LinearLayout>(R.id.weatherForecast)
    private val weatherStatus = activity.findViewById<TextView>(R.id.weatherStatus)
    private val quoteValue = activity.findViewById<TextView>(R.id.quoteValue)
    private val quoteStatus = activity.findViewById<TextView>(R.id.quoteStatus)
    private val quoteView = activity.findViewById<View>(R.id.quoteWidget)
    private val places = WeatherLocations.load(activity).places.toMutableList()
    private var selected = places.indexOfFirst { it.id == WeatherLocations.load(activity).selectedId }.coerceAtLeast(0)
    private var weatherPanel: WeatherPanel? = null
    private val weather = mutableMapOf<Long, WidgetData.Weather>()
    private val weatherFetched = mutableMapOf<Long, Long>()
    private val weatherAttempt = mutableMapOf<Long, Long>()
    private val weatherErrors = mutableMapOf<Long, String>()
    private val weatherBusy = mutableSetOf<Long>()
    private var quote: WidgetData.Quote? = null
    private var quoteFetched = prefs.getLong("quote_fetched", 0)
    private var quoteError: String? = null
    private var quoteBusy = false
    private var lastQuoteAttempt = -60_000L
    private var resumed = false
    private var home = true
    private var compact = false
    @Volatile private var closed = false
    private val poll = object : Runnable {
        override fun run() {
            if (!resumed || !home || closed) return
            refreshQuote()
            places.getOrNull(selected)?.let { refreshWeather(it) }
            render()
            handler.postDelayed(this, 60_000)
        }
    }

    init {
        quote = runCatching { WidgetData.quote(prefs.getString("quote", "")!!) }.getOrNull()
        places.forEach { place ->
            runCatching { WidgetData.weather(prefs.getString("weather_${place.id}", "")!!) }.getOrNull()?.let {
                weather[place.id] = it
                weatherFetched[place.id] = prefs.getLong("weather_time_${place.id}", 0)
            }
        }
        setupWeatherTouch()
        weatherView.setOnClickListener { openWeatherPanel() }
        quoteView.setOnClickListener {
            MinimalDialog.confirm(activity, title = "USDC / ARS · ARQ",
                message = "${quoteValue.text}\n\n${quoteStatus.text}\n\nPrecio de venta de 1 USDC al mercado (bid). La hora de ARQ se interpreta como UTC y se muestra en la hora del teléfono.\n\nActualiza cada minuto mientras el home está visible y al volver.",
                positiveText = "Actualizar", negativeText = "Cerrar", onPositive = { refreshQuote(force = true) })
        }
        render()
    }

    fun resume() {
        reloadLocations()
        resumed = true
        schedule()
    }

    fun pause() {
        weatherPanel?.dismiss(); weatherPanel = null
        resumed = false
        handler.removeCallbacks(poll)
    }

    fun close() {
        weatherPanel?.dismiss(); weatherPanel = null
        closed = true
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
    }

    fun setHomeVisible(visible: Boolean) {
        root.visibility = if (visible) View.VISIBLE else View.GONE
        if (home == visible) return
        home = visible
        schedule()
    }

    fun setCompact(value: Boolean) {
        if (compact != value) { compact = value; render() }
    }

    fun refreshAppearance() = render()

    private fun schedule() {
        handler.removeCallbacks(poll)
        if (resumed && home && !closed) handler.post(poll)
    }

    private fun <T> fetch(work: () -> T, done: (Result<T>) -> Unit) {
        if (closed) return
        executor.execute {
            val result = runCatching(work)
            if (!closed) handler.post { if (!closed) done(result) }
        }
    }

    private fun refreshQuote(force: Boolean = false) {
        if (quoteBusy || (!force && SystemClock.elapsedRealtime() - lastQuoteAttempt < 2_000)) return
        quoteBusy = true
        lastQuoteAttempt = SystemClock.elapsedRealtime()
        fetch({
            val body = WidgetHttp.get("https://api.arqfinance.com/v1/tickers?currencies=ARS,EURC")
            WidgetData.quote(body) to body
        }) { result ->
            quoteBusy = false
            result.onSuccess { (value, body) ->
                quote = value
                quoteFetched = System.currentTimeMillis()
                quoteError = null
                prefs.edit().putString("quote", body).putLong("quote_fetched", quoteFetched).apply()
            }.onFailure { quoteError = errorText(it) }
            render()
        }
        render()
    }

    private fun refreshWeather(place: WidgetData.Location, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val age = now - (weatherFetched[place.id] ?: 0)
        if (place.id in weatherBusy || (!force && age in 0..899_999 && weather[place.id]?.hasDetails == true)) return
        if (!force && SystemClock.elapsedRealtime() - (weatherAttempt[place.id] ?: -60_000) < 60_000) return
        weatherBusy += place.id
        weatherAttempt[place.id] = SystemClock.elapsedRealtime()
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,apparent_temperature,weather_code,relative_humidity_2m,is_day," +
            "precipitation,rain,showers,snowfall,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
            "&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,precipitation_probability,precipitation,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max," +
            "precipitation_sum,uv_index_max,sunrise,sunset,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,apparent_temperature_min,apparent_temperature_max" +
            "&forecast_days=7&timezone=auto&temperature_unit=celsius&wind_speed_unit=kmh&precipitation_unit=mm"
        fetch({ val body = WidgetHttp.get(url); WidgetData.weather(body) to body }) { result ->
            weatherBusy -= place.id
            if (places.none { it.id == place.id }) return@fetch
            result.onSuccess { (value, body) ->
                weather[place.id] = value
                val fetched = System.currentTimeMillis()
                weatherFetched[place.id] = fetched
                weatherErrors.remove(place.id)
                prefs.edit().putString("weather_${place.id}", body).putLong("weather_time_${place.id}", fetched).apply()
            }.onFailure { weatherErrors[place.id] = errorText(it) }
            render()
        }
        render()
    }

    private fun render() {
        val typeface = FontManager.getTypeface(activity)
        listOf(placeText, currentText, weatherStatus, quoteValue, quoteStatus).forEach { it.typeface = typeface }
        val scale = FontManager.sizeMultiplier(activity)
        placeText.textSize = (if (compact) 10f else 11f) * scale
        currentText.textSize = (if (compact) 16f else 20f) * scale
        weatherStatus.textSize = (if (compact) 8f else 9f) * scale
        quoteValue.textSize = (if (compact) 12f else 14f) * scale
        quoteStatus.textSize = (if (compact) 8f else 9f) * scale
        val padding = dp(if (compact) 8 else 12)
        weatherView.setPadding(padding, padding, padding, padding)
        val place = places.getOrNull(selected)
        val value = place?.let { weather[it.id] }
        placeText.text = if (place == null) "CLIMA · + agregar ubicación" else "${selected + 1}/${places.size} · ${place.name}"
        currentText.text = value?.let { "${it.temperature.roundToInt()}°  ${WidgetData.condition(it.code)}" }
            ?: if (place == null) "Elegí tus ciudades" else "—° · Sin datos"
        forecast.removeAllViews()
        value?.days?.take(3)?.forEachIndexed { index, day ->
            forecast.addView(TextView(activity).apply {
                val label = if (index == 0) "Hoy" else day.date.format(DateTimeFormatter.ofPattern("EEE", Locale.forLanguageTag("es-AR")))
                text = if (compact) "$label ${day.high.roundToInt()}°/${day.low.roundToInt()}°\nLluvia ${day.rain}%"
                    else "$label  ${day.high.roundToInt()}°/${day.low.roundToInt()}°\n${WidgetData.condition(day.code)}\nLluvia ${day.rain}%"
                textSize = 9f * FontManager.sizeMultiplier(activity)
                this.typeface = typeface
                setTextColor(activity.getColor(R.color.grey_text))
                setLineSpacing(3 * activity.resources.displayMetrics.density, 1f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (index > 0) setPadding(dp(6), 0, 0, 0)
            })
        }
        weatherStatus.text = when {
            place == null -> "Configurá tus ciudades · Open-Meteo / GeoNames"
            else -> {
                val error = weatherErrors[place.id]
                val fetched = weatherFetched[place.id] ?: 0
                val old = value != null && (System.currentTimeMillis() - fetched !in 0..1_800_000)
                val status = when {
                    error != null -> "Sin actualizar: $error"
                    place.id in weatherBusy -> "Actualizando…"
                    old -> "Datos desactualizados"
                    else -> "Deslizá ↔ · tocá para ver el pronóstico"
                }
                val details = value?.let { "ST ${it.feelsLike.roundToInt()}° · ${time(it.at)} · " }.orEmpty()
                if (compact) "Open-Meteo · $details" + when {
                    error != null -> "Sin actualizar: $error"
                    value == null -> status
                    old -> "Desactualizado"
                    else -> "↔"
                } else "$details$status\nOpen-Meteo · GeoNames"
            }
        }
        val amount = quote?.bid?.let { NumberFormat.getNumberInstance(Locale.forLanguageTag("es-AR")).apply {
            minimumFractionDigits = 2; maximumFractionDigits = 2
        }.format(it) }
        quoteValue.text = "USDC / ARS   ${amount?.let { "\$ $it" } ?: "—"}"
        val state = when {
            quoteError != null -> "Sin actualizar: $quoteError"
            quoteBusy -> "Actualizando…"
            quote == null -> "Sin cotización"
            System.currentTimeMillis() - quoteFetched !in 0..120_000 ||
                java.time.Duration.between(quote!!.at, Instant.now()).seconds > 300 -> "Dato desactualizado"
            else -> "Venta · cada 1 min"
        }
        quoteStatus.text = "ARQ · ${quote?.let { "${time(it.at)} · " }.orEmpty()}$state"
        weatherView.contentDescription = "${placeText.text}. ${currentText.text}. ${weatherStatus.text}. Deslizá para cambiar o tocá para ver el clima completo."
        quoteView.contentDescription = "${quoteValue.text}. ${quoteStatus.text}. Tocá para detalles."
        weatherPanel?.let { panel -> panel.update(weather[panel.location.id], panel.location.id in weatherBusy,
            weatherErrors[panel.location.id], weatherFetched[panel.location.id] ?: 0) }
    }

    private fun time(instant: Instant) = DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.forLanguageTag("es-AR"))
        .withZone(ZoneId.systemDefault()).format(instant)

    private fun errorText(error: Throwable): String = when (error) {
        is java.net.UnknownHostException -> "Sin conexión"
        is java.net.SocketTimeoutException -> "Tiempo de espera agotado"
        is org.json.JSONException, is java.time.format.DateTimeParseException -> "Respuesta inválida"
        is IllegalArgumentException, is IllegalStateException -> error.message?.take(90) ?: "Respuesta inválida"
        else -> "No se pudo conectar"
    }

    private fun saveLocations() {
        WeatherLocations.save(activity, WeatherLocations.State(places.toList(), places.getOrNull(selected)?.id))
        render()
    }

    private fun reloadLocations() {
        val state = WeatherLocations.load(activity)
        places.clear(); places.addAll(state.places)
        selected = places.indexOfFirst { it.id == state.selectedId }.coerceAtLeast(0)
        val ids = places.map { it.id }.toSet()
        weather.keys.retainAll(ids); weatherFetched.keys.retainAll(ids); weatherErrors.keys.retainAll(ids)
        places.filter { it.id !in weather }.forEach { place ->
            runCatching { WidgetData.weather(prefs.getString("weather_${place.id}", "")!!) }.getOrNull()?.let {
                weather[place.id] = it
                weatherFetched[place.id] = prefs.getLong("weather_time_${place.id}", 0)
            }
        }
        render()
    }

    private fun openWeatherSettings() {
        activity.startActivity(Intent(activity, WeatherSettingsActivity::class.java))
    }

    private fun openWeatherPanel() {
        val place = places.getOrNull(selected) ?: return openWeatherSettings()
        androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        weatherPanel?.dismiss()
        weatherPanel = WeatherPanel(activity, place, ::openWeatherSettings) { refreshWeather(place, force = true) }
        render()
        refreshWeather(place)
    }

    private fun select(index: Int) {
        if (places.isEmpty()) return
        selected = (index + places.size) % places.size
        saveLocations()
        refreshWeather(places[selected])
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupWeatherTouch() {
        var startX = 0f
        var startY = 0f
        var swiped = false
        weatherView.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = event.x; startY = event.y; swiped = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - startX
                    if (!swiped && abs(dx) > dp(40) && abs(dx) > abs(event.y - startY) * 1.5f) {
                        swiped = true
                        select(selected + if (dx < 0) 1 else -1)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!swiped && abs(event.x - startX) < dp(20) && abs(event.y - startY) < dp(20)) view.performClick(); true }
                MotionEvent.ACTION_CANCEL -> { swiped = true; true }
                else -> true
            }
        }
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
}
