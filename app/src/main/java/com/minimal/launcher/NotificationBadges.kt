package com.minimal.launcher

/** Updated by the notification listener on the main thread; observers belong to visible activities. */
internal object NotificationBadges {
    private var counts: Map<NotificationCounts.App, Int> = emptyMap()
    private val listeners = linkedSetOf<() -> Unit>()

    fun count(app: AppInfo) = counts[NotificationCounts.App(app.packageName, app.user.hashCode())] ?: 0
    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }
    fun update(entries: List<NotificationCounts.Entry>) {
        val next = NotificationCounts.count(entries)
        if (next == counts) return
        counts = next
        listeners.toList().forEach { it() }
    }
}
