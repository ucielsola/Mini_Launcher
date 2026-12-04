package com.minimal.launcher

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/** Parsing is independent of the UI: malformed responses never replace the last valid data. */
internal object WidgetData {
    data class Quote(val bid: BigDecimal, val at: Instant)
    data class Location(val id: Long, val name: String, val latitude: Double, val longitude: Double) {
        fun json() = JSONObject().put("id", id).put("name", name)
            .put("latitude", latitude).put("longitude", longitude)
    }
    data class Day(val date: LocalDate, val code: Int, val low: Double, val high: Double, val rain: Int)
    data class Weather(val temperature: Double, val feelsLike: Double, val code: Int, val at: Instant, val days: List<Day>)

    fun quote(body: String): Quote {
        val items = JSONArray(body)
        val market = (0 until items.length()).map { items.getJSONObject(it) }
            .singleOrNull { it.optString("book") == "usdc_ars" }
            ?: error("Falta el mercado USDC/ARS")
        val raw = market.getString("bid")
        require(raw.length <= 64 && raw.matches(Regex("[0-9]+(\\.[0-9]+)?"))) { "Precio USDC/ARS inválido" }
        val bid = raw.toBigDecimal()
        require(bid.signum() > 0) { "Precio USDC/ARS inválido" }
        val date = market.getString("date")
        val at = try { OffsetDateTime.parse(date).toInstant() }
        catch (_: java.time.format.DateTimeParseException) { LocalDateTime.parse(date).toInstant(ZoneOffset.UTC) }
        return Quote(bid, at)
    }

    fun location(o: JSONObject): Location {
        val lat = finite(o.getDouble("latitude"))
        val lon = finite(o.getDouble("longitude"))
        require(lat in -90.0..90.0 && lon in -180.0..180.0) { "Coordenadas inválidas" }
        val name = o.getString("name")
        require(name.isNotBlank()) { "Ubicación sin nombre" }
        return Location(o.getLong("id"), name, lat, lon)
    }

    fun locations(body: String): List<Location> {
        val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { i ->
            val o = results.getJSONObject(i)
            val title = listOf(o.getString("name"), o.optString("admin1"), o.optString("country"))
                .filter { it.isNotBlank() }.distinct().joinToString(", ")
            location(o).copy(name = title)
        }
    }

    fun weather(body: String): Weather {
        val root = JSONObject(body)
        val now = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        require(dates.length() >= 3) { "Pronóstico incompleto" }
        val days = (0 until 3).map { i ->
            val low = finite(daily.getJSONArray("temperature_2m_min").getDouble(i))
            val high = finite(daily.getJSONArray("temperature_2m_max").getDouble(i))
            require(low <= high) { "Temperaturas inválidas" }
            val rain = daily.getJSONArray("precipitation_probability_max").getInt(i)
            require(rain in 0..100) { "Probabilidad inválida" }
            Day(LocalDate.parse(dates.getString(i)), daily.getJSONArray("weather_code").getInt(i), low, high, rain)
        }
        return Weather(finite(now.getDouble("temperature_2m")), finite(now.getDouble("apparent_temperature")),
            now.getInt("weather_code"), LocalDateTime.parse(now.getString("time")).toInstant(ZoneOffset.ofTotalSeconds(root.getInt("utc_offset_seconds"))), days)
    }

    private fun finite(value: Double): Double {
        require(value.isFinite()) { "Dato meteorológico inválido" }
        return value
    }

    fun condition(code: Int): String = when (code) {
        0 -> "Despejado"
        1, 2 -> "Algo nublado"
        3 -> "Nublado"
        45, 48 -> "Niebla"
        51, 53, 55, 56, 57 -> "Llovizna"
        61, 63, 65, 66, 67 -> "Lluvia"
        71, 73, 75, 77, 85, 86 -> "Nieve"
        80, 81, 82 -> "Chaparrones"
        95, 96, 99 -> "Tormenta"
        else -> "Estado desconocido"
    }
}
