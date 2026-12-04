package com.minimal.launcher

import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal class WeatherPanel(private val activity: Activity, val location: WidgetData.Location,
    configure: () -> Unit, refresh: () -> Unit) {
    private val body = column()
    private val status = text("Cargando clima…", 11f, muted = true)
    private val details = column()
    private val dialog: Dialog
    private var displayed: WidgetData.Weather? = null
    private var zone = ZoneOffset.UTC
    private val locale = Locale.forLanguageTag("es-AR")

    init {
        body.setPadding(dp(16), dp(14), dp(16), dp(18))
        body.addView(status); body.addView(details)
        dialog = MinimalDialog.weatherPanel(activity, location.name, body, configure, refresh)
    }

    fun dismiss() = dialog.dismiss()

    fun update(weather: WidgetData.Weather?, busy: Boolean, error: String?, fetched: Long) {
        if (!dialog.isShowing) return
        if (weather != null) zone = ZoneOffset.ofTotalSeconds(weather.utcOffsetSeconds)
        val old = weather != null && System.currentTimeMillis() - fetched !in 0..1_800_000
        status.text = listOfNotNull(
            when { error != null -> "Sin actualizar: $error"; busy -> "Actualizando…"; old -> "Datos desactualizados"; else -> null },
            weather?.let { "Datos del ${dateTime(it.at)} · hora de la ciudad\n${it.timezone}" },
            "Open-Meteo · GeoNames"
        ).joinToString("\n")
        if (weather === displayed && details.childCount > 0) return
        displayed = weather
        details.removeAllViews()
        if (weather == null) {
            details.addView(text(if (busy) "Buscando el pronóstico…" else "No hay datos disponibles. Podés volver a intentar con Actualizar.", 14f))
            return
        }
        current(weather)
        if (weather.hours.isNotEmpty()) hourly(weather.hours)
        else details.addView(text("El pronóstico por hora todavía no está disponible. Tocá Actualizar para descargarlo.", 12f, true))
        section("Próximos ${weather.days.size} días")
        weather.days.forEachIndexed { index, day -> daily(day, index) }
        details.addView(text("Las precipitaciones actuales son del intervalo informado por el proveedor. Los valores diarios son totales o máximos del día.\n\nPronóstico de Open-Meteo. Un dato no disponible se muestra con —.", 10f, true))
    }

    private fun current(w: WidgetData.Weather) {
        section("Ahora")
        val hero = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hero.addView(WeatherIcon(activity, w.code, w.current?.isDay ?: true), LinearLayout.LayoutParams(dp(88), dp(88)))
        hero.addView(column().apply {
            addView(text("${w.temperature.roundToInt()} °C", 34f))
            addView(text(WidgetData.condition(w.code), 15f))
            addView(text("Sensación ${w.feelsLike.roundToInt()} °C", 12f, true))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        details.addView(hero)
        val c = w.current
        val today = w.days.firstOrNull()
        val metrics = listOf(
            "Humedad" to value(c?.humidity, "%", 0), "Nubosidad" to value(c?.clouds, "%", 0),
            "Viento" to value(c?.wind, "km/h"), "Dirección" to direction(c?.direction),
            "Ráfagas" to value(c?.gusts, "km/h"), "Presión al nivel del mar" to value(c?.pressure, "hPa", 0),
            "Precipitación actual" to value(c?.precipitation, "mm"), "Lluvia actual" to value(c?.rain, "mm"),
            "Chaparrones actuales" to value(c?.showers, "mm"), "Nieve actual" to value(c?.snowfall, "cm"),
            "UV máximo de hoy" to value(today?.uv, ""), "Prob. de lluvia hoy" to "${today?.rain ?: "—"}%",
            "Salida del sol" to time(today?.sunrise), "Puesta del sol" to time(today?.sunset)
        )
        metrics.chunked(2).forEach { pair ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { (label, value) ->
                row.addView(column().apply {
                    setPadding(0, dp(10), dp(10), dp(6))
                    addView(text(label, 10f, true)); addView(text(value, 13f))
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            details.addView(row)
        }
    }

    private fun hourly(hours: List<WidgetData.Hour>) {
        section("Próximas ${hours.size} horas →")
        val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        hours.forEach { hour ->
            row.addView(column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(8), dp(6), dp(10))
                addView(text(DateTimeFormatter.ofPattern("EEE HH:mm", locale).withZone(zone).format(hour.at), 10f, true))
                addView(WeatherIcon(activity, hour.code), LinearLayout.LayoutParams(dp(42), dp(42)))
                addView(text("${hour.temperature.roundToInt()}°", 17f))
                addView(text(WidgetData.condition(hour.code), 10f))
                addView(text("ST ${value(hour.feelsLike, "°", 0)}", 10f, true))
                addView(text("Lluvia ${value(hour.rainChance, "%", 0)}", 10f))
                addView(text(value(hour.precipitation, "mm"), 10f, true))
                addView(text("HR ${value(hour.humidity, "%", 0)}", 10f, true))
                addView(text(value(hour.wind, "km/h"), 10f, true))
            }, LinearLayout.LayoutParams(dp(112), -2))
        }
        details.addView(HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = true; isFillViewport = false
            addView(row); overScrollMode = View.OVER_SCROLL_NEVER
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun daily(day: WidgetData.Day, index: Int) {
        val card = column().apply { setPadding(0, dp(12), 0, dp(12)) }
        val heading = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heading.addView(WeatherIcon(activity, day.code), LinearLayout.LayoutParams(dp(52), dp(52)))
        heading.addView(column().apply {
            val date = day.date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
            addView(text(if (index == 0) "Hoy · $date" else date, 14f))
            addView(text("${day.high.roundToInt()}° máx / ${day.low.roundToInt()}° mín", 15f))
            addView(text(WidgetData.condition(day.code), 12f, true))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(heading)
        card.addView(text("Lluvia ${day.rain}% · ${value(day.precipitation, "mm")}\n" +
            "Sensación ${value(day.feelsHigh, "°", 0)} / ${value(day.feelsLow, "°", 0)}\n" +
            "Viento ${value(day.wind, "km/h")} · ${direction(day.windDirection)}\n" +
            "Ráfagas ${value(day.gusts, "km/h")} · UV ${value(day.uv, "")}\n" +
            "Sol ${time(day.sunrise)} → ${time(day.sunset)}", 11f, true))
        details.addView(card)
        divider()
    }

    private fun section(label: String) {
        details.addView(text(label, 14f).apply { setPadding(0, dp(18), 0, dp(8)) })
    }
    private fun divider() = details.addView(View(activity).apply { setBackgroundColor(activity.getColor(R.color.grey_border)) }, LinearLayout.LayoutParams(-1, dp(1)))
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; layoutParams = ViewGroup.LayoutParams(-1, -2) }
    private fun text(value: String, size: Float, muted: Boolean = false) = TextView(activity).apply {
        text = value; textSize = size * FontManager.sizeMultiplier(activity); typeface = FontManager.getTypeface(activity)
        setTextColor(if (muted) activity.getColor(R.color.grey_dim) else Theme.fg)
        setLineSpacing(dp(3).toFloat(), 1f)
    }
    private fun value(number: Double?, unit: String, digits: Int = 1): String =
        number?.let { String.format(locale, "%.${digits}f", it) + if (unit.isEmpty()) "" else " $unit" } ?: "—"
    private fun direction(degrees: Double?): String = degrees?.let {
        val names = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
        "${names[((it / 45).roundToInt() % 8 + 8) % 8]} ${it.roundToInt()}°"
    } ?: "—"
    private fun time(at: Instant?) = at?.let { DateTimeFormatter.ofPattern("HH:mm", locale).withZone(zone).format(it) } ?: "—"
    private fun dateTime(at: Instant) = DateTimeFormatter.ofPattern("dd/MM HH:mm", locale).withZone(zone).format(at)
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
}
