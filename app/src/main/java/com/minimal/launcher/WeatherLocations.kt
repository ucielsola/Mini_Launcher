package com.minimal.launcher

import android.content.Context
import org.json.JSONArray

internal object WeatherLocations {
    data class State(val places: List<WidgetData.Location>, val selectedId: Long?) {
        fun select(id: Long) = if (places.any { it.id == id }) copy(selectedId = id) else this
        fun add(place: WidgetData.Location) = State(
            if (places.any { it.id == place.id }) places else places + place, place.id)
        fun move(id: Long, delta: Int): State {
            val from = places.indexOfFirst { it.id == id }
            val to = from + delta
            if (from < 0 || to !in places.indices) return this
            val reordered = places.toMutableList()
            reordered.add(to, reordered.removeAt(from))
            return copy(places = reordered)
        }
        fun remove(id: Long): State {
            val index = places.indexOfFirst { it.id == id }
            if (index < 0) return this
            val remaining = places.filterNot { it.id == id }
            val selected = if (id == selectedId) remaining.getOrNull(index.coerceAtMost(remaining.lastIndex))?.id else selectedId
            return State(remaining, selected)
        }
    }

    fun load(c: Context): State {
        val prefs = c.getSharedPreferences("home_widgets", Context.MODE_PRIVATE)
        val places = runCatching {
            val array = JSONArray(prefs.getString("locations", "[]"))
            (0 until array.length()).mapNotNull { i -> runCatching { WidgetData.location(array.getJSONObject(i)) }.getOrNull() }
                .distinctBy { it.id }
        }.getOrDefault(emptyList())
        val selected = prefs.getLong("selected", -1).takeIf { id -> places.any { it.id == id } } ?: places.firstOrNull()?.id
        return State(places, selected)
    }

    fun save(c: Context, state: State) {
        val prefs = c.getSharedPreferences("home_widgets", Context.MODE_PRIVATE)
        val edit = prefs.edit()
        load(c).places.filter { old -> state.places.none { it.id == old.id } }.forEach {
            edit.remove("weather_${it.id}").remove("weather_time_${it.id}")
        }
        val selected = state.selectedId?.takeIf { id -> state.places.any { it.id == id } } ?: state.places.firstOrNull()?.id
        edit.putString("locations", JSONArray().apply { state.places.distinctBy { it.id }.forEach { put(it.json()) } }.toString())
            .putLong("selected", selected ?: -1).apply()
    }
}
