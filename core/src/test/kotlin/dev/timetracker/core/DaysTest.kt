package dev.timetracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DaysTest {
    private val zone = ZoneId.of("Asia/Singapore")
    private fun ms(day: Int, hour: Int) =
        ZonedDateTime.of(2026, 10, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private val day1Start = ms(25, 0)
    private val day2Start = ms(26, 0)
    private val day3Start = ms(27, 0)
    private val day4Start = ms(28, 0)

    private val sleepStart = Point("s", ms(25, 23), Source.WATCH, "sleep", null, 0)
    private val sleepEnd = Point("e", ms(26, 1), Source.WATCH, null, null, 0)
    private val block = Block(sleepStart, sleepEnd, sleepEnd.at)

    @Test fun `block_spanning_midnight_appears_clipped_on_both_days`() {
        val d1 = clipToDay(listOf(block), day1Start, day2Start); val d2 = clipToDay(listOf(block), day2Start, day3Start)
        assertEquals(sleepStart.at, d1.single().visibleStart); assertEquals(day2Start, d1.single().visibleEnd)
        assertEquals(day2Start, d2.single().visibleStart); assertEquals(sleepEnd.at, d2.single().visibleEnd)
        assertEquals("sleep", d2.single().block.start.tagId)
    }
    @Test fun `block outside day is excluded`() = assertTrue(clipToDay(listOf(block), day3Start, day4Start).isEmpty())
    @Test fun `block ending exactly at day start is excluded`() {
        val b = Block(sleepStart, sleepEnd, day2Start)
        assertTrue(clipToDay(listOf(b), day2Start, day3Start).isEmpty())
    }
    @Test fun `block starting exactly at day end is excluded`() {
        val b = Block(Point("x", day2Start, Source.WATCH, null, null, 0), null, ms(26, 5))
        assertTrue(clipToDay(listOf(b), day1Start, day2Start).isEmpty())
    }

    @Test fun `same day closed block does not cross day`() {
        val b = Block(Point("a", ms(25, 9), Source.PHONE, null, null, 0), Point("b", ms(25, 11), Source.PHONE, null, null, 0), ms(25, 11))
        val c = clipToDay(listOf(b), day1Start, day2Start).single()
        assertEquals(2 * 3_600_000L, c.visibleDurationMs)
        assertFalse(c.startedBeforeDay)
        assertFalse(c.continuesAfterDay)
        assertFalse(c.crossesDay)
        assertFalse(c.isLiveInDay)
    }

    @Test fun `same day live block is live in day`() {
        val b = Block(Point("a", ms(25, 9), Source.PHONE, null, null, 0), null, ms(25, 11))
        val c = clipToDay(listOf(b), day1Start, day2Start).single()
        assertEquals(2 * 3_600_000L, c.visibleDurationMs)
        assertFalse(c.crossesDay)
        assertTrue(c.isLiveInDay)
    }

    @Test fun `cross midnight closed block flags both sides`() {
        val d1 = clipToDay(listOf(block), day1Start, day2Start).single()
        val d2 = clipToDay(listOf(block), day2Start, day3Start).single()

        assertEquals(1 * 3_600_000L, d1.visibleDurationMs)
        assertFalse(d1.startedBeforeDay)
        assertTrue(d1.continuesAfterDay)
        assertTrue(d1.crossesDay)
        assertFalse(d1.isLiveInDay)

        assertEquals(1 * 3_600_000L, d2.visibleDurationMs)
        assertTrue(d2.startedBeforeDay)
        assertFalse(d2.continuesAfterDay)
        assertTrue(d2.crossesDay)
        assertFalse(d2.isLiveInDay)
    }

    @Test fun `cross midnight live block is live only on its current day`() {
        val live = Block(Point("s", ms(25, 22), Source.WATCH, null, null, 0), null, ms(26, 3))
        val d1 = clipToDay(listOf(live), day1Start, day2Start).single()
        val d2 = clipToDay(listOf(live), day2Start, day3Start).single()

        assertTrue(d1.continuesAfterDay)
        assertFalse(d1.isLiveInDay)

        assertTrue(d2.startedBeforeDay)
        assertFalse(d2.continuesAfterDay)
        assertTrue(d2.isLiveInDay)
        assertEquals(3 * 3_600_000L, d2.visibleDurationMs)
    }

    @Test fun `multi day middle day flags both boundaries`() {
        val longBlock = Block(Point("s", ms(25, 22), Source.PHONE, null, null, 0), Point("e", ms(27, 6), Source.PHONE, null, null, 0), ms(27, 6))
        val middle = clipToDay(listOf(longBlock), day2Start, day3Start).single()

        assertEquals(24 * 3_600_000L, middle.visibleDurationMs)
        assertTrue(middle.startedBeforeDay)
        assertTrue(middle.continuesAfterDay)
        assertTrue(middle.crossesDay)
        assertFalse(middle.isLiveInDay)
    }

    @Test fun `exact midnight start and end do not flag cross day`() {
        val exact = Block(Point("s", day1Start, Source.PHONE, null, null, 0), Point("e", day2Start, Source.PHONE, null, null, 0), day2Start)
        val c = clipToDay(listOf(exact), day1Start, day2Start).single()
        assertFalse(c.startedBeforeDay)
        assertFalse(c.continuesAfterDay)
        assertFalse(c.crossesDay)
    }
}
