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
    data class Day(val date: LocalDate, val code: Int, val low: Double, val high: Double, val rain: Int,
        val precipitation: Double? = null, val uv: Double? = null, val wind: Double? = null,
        val gusts: Double? = null, val windDirection: Double? = null, val feelsLow: Double? = null,
        val feelsHigh: Double? = null, val sunrise: Instant? = null, val sunset: Instant? = null)
    data class Current(val humidity: Double?, val wind: Double?, val direction: Double?, val gusts: Double?,
        val pressure: Double?, val clouds: Double?, val precipitation: Double?, val rain: Double?,
        val showers: Double?, val snowfall: Double?, val isDay: Boolean?)
    data class Hour(val at: Instant, val temperature: Double, val code: Int, val rainChance: Double?,
        val precipitation: Double?, val feelsLike: Double?, val humidity: Double?, val wind: Double?)
    data class Weather(val temperature: Double, val feelsLike: Double, val code: Int, val at: Instant,
        val days: List<Day>, val current: Current? = null, val hours: List<Hour> = emptyList(), val timezone: String = "UTC", val utcOffsetSeconds: Int = 0) {
        val hasDetails get() = current != null && hours.isNotEmpty() && days.size >= 7
    }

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
        val offset = ZoneOffset.ofTotalSeconds(root.getInt("utc_offset_seconds"))
        // Open-Meteo ISO timestamps use this fixed offset throughout a response, including across DST.
        fun timestamp(raw: String) = LocalDateTime.parse(raw).toInstant(offset)
        val now = root.getJSONObject("current")
        val at = timestamp(now.getString("time"))
        val daily = root.getJSONObject("daily")
        val dates = daily.getJSONArray("time")
        require(dates.length() >= 3) { "Pronóstico incompleto" }
        val days = (0 until minOf(dates.length(), 7)).map { i ->
            val low = finite(daily.getJSONArray("temperature_2m_min").getDouble(i))
            val high = finite(daily.getJSONArray("temperature_2m_max").getDouble(i))
            require(low <= high) { "Temperaturas inválidas" }
            val rain = daily.getJSONArray("precipitation_probability_max").getInt(i)
            require(rain in 0..100) { "Probabilidad inválida" }
            Day(LocalDate.parse(dates.getString(i)), daily.getJSONArray("weather_code").getInt(i), low, high, rain,
                number(daily, "precipitation_sum", i), number(daily, "uv_index_max", i),
                number(daily, "wind_speed_10m_max", i), number(daily, "wind_gusts_10m_max", i),
                number(daily, "wind_direction_10m_dominant", i), number(daily, "apparent_temperature_min", i),
                number(daily, "apparent_temperature_max", i),
                daily.optJSONArray("sunrise")?.optString(i)?.takeIf { it.isNotBlank() && it != "null" }?.let(::timestamp),
                daily.optJSONArray("sunset")?.optString(i)?.takeIf { it.isNotBlank() && it != "null" }?.let(::timestamp))
        }
        val details = if (now.has("relative_humidity_2m")) Current(
            number(now, "relative_humidity_2m"), number(now, "wind_speed_10m"), number(now, "wind_direction_10m"),
            number(now, "wind_gusts_10m"), number(now, "pressure_msl"), number(now, "cloud_cover"),
            number(now, "precipitation"), number(now, "rain"), number(now, "showers"), number(now, "snowfall"),
            number(now, "is_day")?.let { it == 1.0 }) else null
        val hourly = root.optJSONObject("hourly")
        val hours = if (hourly == null) emptyList() else {
            val times = hourly.getJSONArray("time")
            (0 until times.length()).map { i ->
                Hour(timestamp(times.getString(i)), finite(hourly.getJSONArray("temperature_2m").getDouble(i)),
                    hourly.getJSONArray("weather_code").getInt(i), number(hourly, "precipitation_probability", i),
                    number(hourly, "precipitation", i), number(hourly, "apparent_temperature", i),
                    number(hourly, "relative_humidity_2m", i), number(hourly, "wind_speed_10m", i))
            }.filter { it.at >= at.truncatedTo(java.time.temporal.ChronoUnit.HOURS) }.take(24)
        }
        return Weather(finite(now.getDouble("temperature_2m")), finite(now.getDouble("apparent_temperature")),
            now.getInt("weather_code"), at, days, details, hours, root.optString("timezone", offset.id), offset.totalSeconds)
    }

    private fun number(obj: JSONObject, key: String, index: Int? = null): Double? {
        val raw = if (index == null) obj.opt(key) else obj.optJSONArray(key)?.opt(index)
        if (raw == null || raw == JSONObject.NULL) return null
        val value = finite(raw.toString().toDouble())
        if (key in setOf("relative_humidity_2m", "cloud_cover", "precipitation_probability"))
            require(value in 0.0..100.0) { "Porcentaje meteorológico inválido" }
        if (key.startsWith("precipitation") || key in setOf("wind_speed_10m", "wind_speed_10m_max", "wind_gusts_10m", "wind_gusts_10m_max", "rain", "showers", "snowfall", "uv_index_max"))
            require(value >= 0) { "Dato meteorológico inválido" }
        return value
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
