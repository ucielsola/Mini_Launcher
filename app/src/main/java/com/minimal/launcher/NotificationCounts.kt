package com.minimal.launcher

/** Counts active notifications, not unread messages inside an app. No notification content is retained. */
internal object NotificationCounts {
    data class App(val packageName: String, val userId: Int)
    data class Entry(val app: App, val group: String? = null, val summary: Boolean = false, val ongoing: Boolean = false)

    fun count(entries: List<Entry>): Map<App, Int> {
        val visible = entries.filterNot { it.ongoing }
        val groupsWithChildren = visible.filter { !it.summary && it.group != null }.map { it.app to it.group }.toSet()
        return visible.filterNot { it.summary && (it.app to it.group) in groupsWithChildren }
            .groupingBy { it.app }.eachCount()
    }
}
