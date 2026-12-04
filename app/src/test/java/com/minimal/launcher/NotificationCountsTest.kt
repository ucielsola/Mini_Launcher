package com.minimal.launcher

import org.junit.Assert.*
import org.junit.Test

class NotificationCountsTest {
    private val app = NotificationCounts.App("chat.example", 0)

    @Test fun `counts individual notifications without duplicating group summaries`() {
        val notifications = listOf(
            NotificationCounts.Entry(app, "chat", summary = true),
            NotificationCounts.Entry(app, "chat"), NotificationCounts.Entry(app, "chat"),
            NotificationCounts.Entry(app)
        )
        assertEquals(3, NotificationCounts.count(notifications)[app])
    }

    @Test fun `counts summary alone when no child notifications are exposed`() {
        assertEquals(1, NotificationCounts.count(listOf(NotificationCounts.Entry(app, "chat", summary = true)))[app])
    }

    @Test fun `ignores ongoing notifications and clears removed notifications`() {
        assertTrue(NotificationCounts.count(listOf(NotificationCounts.Entry(app, ongoing = true))).isEmpty())
        assertTrue(NotificationCounts.count(emptyList()).isEmpty())
    }

    @Test fun `keeps app and profile counts separate even with identical group keys`() {
        val work = app.copy(userId = 10)
        val other = NotificationCounts.App("mail.example", 0)
        val entries = listOf(NotificationCounts.Entry(app, "same"),
            NotificationCounts.Entry(work, "same", summary = true), NotificationCounts.Entry(other, "same"))
        assertEquals(mapOf(app to 1, work to 1, other to 1), NotificationCounts.count(entries))
    }
}
