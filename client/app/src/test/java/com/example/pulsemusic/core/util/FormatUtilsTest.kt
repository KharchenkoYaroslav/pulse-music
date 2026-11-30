package com.example.pulsemusic.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FormatUtilsTest {

    @Test
    fun `formatTime formats zero and seconds correctly`() {
        assertEquals("00:00", formatTime(0L))
        assertEquals("00:09", formatTime(9L))
        assertEquals("03:45", formatTime(225L))
        assertEquals("61:01", formatTime(3661L))
    }

    @Test
    fun `formatTime clamps negative durations to zero`() {
        assertEquals("00:00", formatTime(-1L))
        assertEquals("00:00", formatTime(-500L))
    }

    @Test
    fun `formatCount formats small, thousands and millions values`() {
        assertEquals("0", formatCount(0))
        assertEquals("0", formatCount(-5))
        assertEquals("999", formatCount(999))
        assertEquals("1K", formatCount(1_000))
        assertEquals("1.5K", formatCount(1_500))
        assertEquals("2M", formatCount(2_000_000))
        assertEquals("2.5M", formatCount(2_500_000))
    }

    @Test
    fun `formatIsoDate handles blank and invalid dates`() {
        assertEquals("Завантаження...", formatIsoDate(null))
        assertEquals("Завантаження...", formatIsoDate("   "))
        assertEquals("not-a-date", formatIsoDate("not-a-date"))
    }

    @Test
    fun `formatIsoDate parses standard ISO timestamps`() {
        val result = formatIsoDate("2026-10-27T12:30:00Z", "yyyy-MM-dd")
        assertEquals("2026-10-27", result)
    }

    @Test
    fun `groupItemsByTimeCategory groups timestamps into expected buckets`() {
        val now = Calendar.getInstance().timeInMillis
        val twoDaysAgo = now - 2 * 86_400_000L
        val longAgo = now - 40 * 86_400_000L

        val items = listOf(
            "today" to now,
            "yesterday" to (now - 86_400_000L),
            "earlier" to longAgo,
            "week" to twoDaysAgo
        )

        val grouped = groupItemsByTimeCategory(items) { it.second }

        assertEquals(listOf("today" to now), grouped["Сьогодні"])
        assertEquals(listOf("yesterday" to (now - 86_400_000L)), grouped["Вчора"])
        assertTrue(grouped.containsKey("Раніше"))
    }
}
