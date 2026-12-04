package com.minimal.launcher

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class WeatherDetailsTest {
    private fun response() = javaClass.getResource("/weather-details.json")!!.readText()

    @Test fun `keeps seven days and selects upcoming 24 hours from the observation time`() {
        val weather = WidgetData.weather(response())
        assertTrue(weather.hasDetails)
        assertEquals(7, weather.days.size)
        assertEquals(24, weather.hours.size)
        assertEquals(Instant.parse("2026-12-03T18:00:00Z"), weather.hours.first().at)
        assertEquals(Instant.parse("2026-12-04T17:00:00Z"), weather.hours.last().at)
        assertEquals(-10800, weather.utcOffsetSeconds)
        assertEquals("America/Argentina/Buenos_Aires", weather.timezone)
    }

    @Test fun `parses humidity wind pressure UV and sunrise without losing zero rain`() {
        val weather = WidgetData.weather(response())
        assertEquals(60.0, weather.current!!.humidity!!, 0.001)
        assertEquals(1013.2, weather.current!!.pressure!!, 0.001)
        assertEquals(22.5, weather.current!!.gusts!!, 0.001)
        assertEquals(0.0, weather.current!!.precipitation!!, 0.001)
        assertEquals(8.5, weather.days.first().uv!!, 0.001)
        assertEquals(Instant.parse("2026-12-03T08:30:00Z"), weather.days.first().sunrise)
        assertEquals(Instant.parse("2026-12-03T23:00:00Z"), weather.days.first().sunset)
    }

    @Test fun `retains unknown optional values as null rather than inventing zeros`() {
        val body = JSONObject(response())
        body.getJSONObject("current").put("pressure_msl", JSONObject.NULL)
        body.getJSONObject("daily").getJSONArray("uv_index_max").put(0, JSONObject.NULL)
        body.getJSONObject("hourly").getJSONArray("precipitation_probability").put(15, JSONObject.NULL)
        val weather = WidgetData.weather(body.toString())
        assertNull(weather.current!!.pressure)
        assertNull(weather.days.first().uv)
        assertNull(weather.hours.first().rainChance)
    }

    @Test fun `rejects invalid optional weather numbers`() {
        val body = JSONObject(response())
        body.getJSONObject("hourly").getJSONArray("precipitation_probability").put(15, 101)
        assertTrue(runCatching { WidgetData.weather(body.toString()) }.isFailure)
        body.getJSONObject("hourly").getJSONArray("precipitation_probability").put(15, 10)
        body.getJSONObject("current").put("wind_gusts_10m", -2)
        assertTrue(runCatching { WidgetData.weather(body.toString()) }.isFailure)
    }

    @Test fun `legacy cache stays readable and requests an upgrade to detailed data`() {
        val body = JSONObject(response()).apply {
            remove("hourly")
            getJSONObject("current").remove("relative_humidity_2m")
        }
        val weather = WidgetData.weather(body.toString())
        assertFalse(weather.hasDetails)
        assertNull(weather.current)
        assertTrue(weather.hours.isEmpty())
        assertEquals(21.4, weather.temperature, 0.001)
    }
}
