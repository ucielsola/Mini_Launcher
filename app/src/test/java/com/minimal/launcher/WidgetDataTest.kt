package com.minimal.launcher

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class WidgetDataTest {
    private fun quote(bid: String = "1638.1502100000", date: String = "2026-10-22T14:25:05.270794581") =
        """[{"book":"usdc_eurc","bid":"0.89"},{"book":"usdc_ars","bid":"$bid","date":"$date"}]"""

    @Test fun `selects ARS by book and preserves decimal precision`() {
        val value = WidgetData.quote(quote())
        assertEquals(BigDecimal("1638.1502100000"), value.bid)
        assertEquals(Instant.parse("2026-10-22T14:25:05.270794581Z"), value.at)
    }

    @Test fun `honors explicit timezone offsets`() {
        assertEquals(Instant.parse("2026-10-22T14:25:05Z"), WidgetData.quote(quote(date = "2026-10-22T11:25:05-03:00")).at)
    }

    @Test fun `rejects missing or duplicated market and bad dates`() {
        listOf("[]", "null", "{}", "not JSON", """[{"book":"usdc_eurc","bid":"1"}]""",
            """[{"book":"usdc_ars"},{"book":"usdc_ars"}]""", quote(date = "invalid")).forEach { invalid ->
            assertTrue(invalid, runCatching { WidgetData.quote(invalid) }.isFailure)
        }
    }

    @Test fun `rejects invalid zero negative and nonfinite prices`() {
        listOf("", "0", "0.000", "-1", "NaN", "Infinity", "1,600", "abc", "1e9999999").forEach { invalid ->
            assertTrue(invalid, runCatching { WidgetData.quote(quote(bid = invalid)) }.isFailure)
        }
    }

    private fun forecast() = """{
      "utc_offset_seconds":-10800,
      "current":{"temperature_2m":21.4,"apparent_temperature":20.1,"weather_code":2,"time":"2026-12-03T15:00"},
      "daily":{"time":["2026-12-03","2026-12-04","2026-12-05"],"weather_code":[2,61,0],
        "temperature_2m_min":[15.0,14.0,16.0],"temperature_2m_max":[24.0,22.0,27.0],
        "precipitation_probability_max":[10,80,0]}
    }"""

    @Test fun `parses three forecast days and converts city time to UTC`() {
        val weather = WidgetData.weather(forecast())
        assertEquals(21.4, weather.temperature, 0.001)
        assertEquals(Instant.parse("2026-12-03T18:00:00Z"), weather.at)
        assertEquals(3, weather.days.size)
        assertEquals(LocalDate.parse("2026-12-04"), weather.days[1].date)
        assertEquals(80, weather.days[1].rain)
        assertEquals("Lluvia", WidgetData.condition(weather.days[1].code))
    }

    @Test fun `rejects incomplete or invalid weather data`() {
        val nullTemperature = JSONObject(forecast()).apply { getJSONObject("current").put("temperature_2m", JSONObject.NULL) }
        val badRain = JSONObject(forecast()).apply { getJSONObject("daily").getJSONArray("precipitation_probability_max").put(1, 120) }
        val shortForecast = JSONObject(forecast()).apply { getJSONObject("daily").getJSONArray("time").remove(2) }
        listOf(nullTemperature, badRain, shortForecast).forEach {
            assertTrue(runCatching { WidgetData.weather(it.toString()) }.isFailure)
        }
    }

    @Test fun `disambiguates cities and round trips saved coordinates`() {
        val body = """{"results":[{"id":1,"name":"Córdoba","admin1":"Córdoba","country":"Argentina","latitude":-31.4,"longitude":-64.1}]}"""
        val place = WidgetData.locations(body).single()
        assertEquals("Córdoba, Argentina", place.name)
        assertEquals(place, WidgetData.location(place.json()))
        assertTrue(WidgetData.locations("{}").isEmpty())
        assertTrue(runCatching { WidgetData.location(place.json().put("latitude", 91)) }.isFailure)
    }
}
