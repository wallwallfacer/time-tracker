package dev.timetracker.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class TagOrderTest {
    private val utc: ZoneId = ZoneOffset.UTC

    // October 2026: 19-23 are Mon-Fri, 24-25 Sat-Sun, 26 Monday, 31 Saturday.
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 10, day, h, m).atZone(utc).toInstant().toEpochMilli()
    private fun p(id: String, at: Long, tag: String? = null) = Point(id, at, Source.WATCH, tag, null, at)
    private fun block(start: Point) = Block(start, null, start.at + 1)

    // Incoming order is last used first: c, b, a.
    private val tags = listOf(Tag("c", "C", 0, 300), Tag("b", "B", 0, 200), Tag("a", "A", 0, 100))
    private fun ids(list: List<Tag>) = list.map { it.id }
    private fun order(target: Point, history: List<Point>, zone: ZoneId = utc, isWeekend: (DayOfWeek) -> Boolean = defaultWeekend) =
        ids(orderTagsFor(block(target), tags, history + target, zone, isWeekend = isWeekend))

    @Test fun `no history keeps last used first`() =
        assertEquals(listOf("c", "b", "a"), order(p("t", at(26, 9)), emptyList()))

    @Test fun `tags used around the same time of day come first`() {
        val history = listOf(
            p("1", at(20, 9, 10), "a"), p("2", at(21, 8, 30), "a"), p("3", at(22, 9, 45), "b"),
            p("4", at(19, 20), "c"), p("5", at(20, 21), "c"), p("6", at(21, 22), "c"),
        )
        // Monday 09:00: a twice near 09:00 on weekdays, b once; c is used most overall but never near 09:00.
        assertEquals(listOf("a", "b", "c"), order(p("t", at(26, 9)), history))
    }

    @Test fun `weekday block prefers weekday history at that time`() {
        // Near 09:00: a on two weekdays, b on three weekend days. b wins on any day, a wins on weekdays.
        val history = listOf(
            p("1", at(20, 9), "a"), p("2", at(21, 9), "a"),
            p("3", at(24, 9), "b"), p("4", at(25, 9), "b"), p("5", at(18, 9), "b"),
        )
        assertEquals(listOf("a", "b", "c"), order(p("t", at(26, 9)), history))
    }

    @Test fun `weekend block prefers weekend history at that time`() {
        val history = listOf(
            p("1", at(20, 9), "a"), p("2", at(21, 9), "a"), p("3", at(22, 9), "a"),
            p("4", at(24, 9), "b"),
        )
        // Saturday 09:00: b once on a weekend beats a three times on weekdays.
        assertEquals(listOf("b", "a", "c"), order(p("t", at(31, 9)), history))
    }

    @Test fun `any-day window breaks ties when the day type has no history`() {
        // No weekend history near 09:00. a near 09:00 on a weekday; b used more overall but in the evening.
        val history = listOf(p("1", at(20, 9), "a"), p("2", at(20, 19), "b"), p("3", at(24, 19), "b"))
        assertEquals(listOf("a", "b", "c"), order(p("t", at(31, 9)), history))
    }

    @Test fun `any-day window breaks ties between equal same-day-type counts`() {
        // On weekdays near 09:00 a and b are tied at one; b has an extra weekend use near 09:00.
        val history = listOf(p("1", at(20, 9), "a"), p("2", at(21, 9), "b"), p("3", at(24, 9), "b"))
        assertEquals(listOf("b", "a", "c"), order(p("t", at(26, 9)), history))
    }

    @Test fun `overall use breaks ties among tags never used at this time`() {
        val history = listOf(p("1", at(20, 9), "a"), p("2", at(21, 15), "b"), p("3", at(22, 16), "b"))
        assertEquals(listOf("a", "b", "c"), order(p("t", at(26, 9)), history))
    }

    @Test fun `window wraps around midnight`() {
        // Tuesday 00:20 vs Monday 23:40: 40 minutes apart, both weekdays.
        val history = listOf(p("1", at(19, 23, 40), "a"), p("2", at(21, 12), "b"), p("3", at(22, 12), "b"))
        assertEquals(listOf("a", "b", "c"), order(p("t", at(27, 0, 20)), history))
    }

    @Test fun `block own tag does not count for itself`() {
        val history = listOf(p("1", at(20, 9), "b"))
        assertEquals(listOf("b", "c", "a"), order(p("t", at(26, 9), "a"), history))
    }

    @Test fun `time of day and day type are read in the given zone`() {
        // Friday 20:00 UTC is Saturday 04:00 in Shanghai, so the Saturday-04:00 target matches it as a weekend.
        val shanghai = ZoneId.of("Asia/Shanghai")
        val history = listOf(p("1", at(23, 20), "a"), p("2", at(22, 4), "b"), p("3", at(21, 4), "b"))
        assertEquals(listOf("a", "b", "c"), order(p("t", at(30, 20)), history, shanghai))
    }

    @Test fun `weekend days can be customised`() {
        // With a Friday-Saturday weekend, Friday history matches a Saturday target and Monday history does not.
        val friSat: (DayOfWeek) -> Boolean = { it == DayOfWeek.FRIDAY || it == DayOfWeek.SATURDAY }
        val history = listOf(p("1", at(23, 9), "a"), p("2", at(19, 9), "b"), p("3", at(20, 9), "b"))
        assertEquals(listOf("a", "b", "c"), order(p("t", at(31, 9)), history, isWeekend = friSat))
    }
}
