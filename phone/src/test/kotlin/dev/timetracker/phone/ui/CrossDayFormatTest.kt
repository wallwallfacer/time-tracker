package dev.timetracker.phone.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.timetracker.core.Block
import dev.timetracker.core.Point
import dev.timetracker.core.Source
import dev.timetracker.core.clipToDay
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrossDayFormatTest {
    private val zone = ZoneId.of("UTC")
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun ms(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDate.of(2026, 10, day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun dayWindow(day: Int) = ms(day, 0) to ms(day + 1, 0)

    private fun closedBlock(start: Long, end: Long) =
        Block(Point("s", start, Source.PHONE, null, null, 0), Point("e", end, Source.PHONE, null, null, 0), end)

    private fun liveBlock(start: Long, now: Long) =
        Block(Point("s", start, Source.PHONE, null, null, 0), null, now)

    @Test fun `short date and date time format in locale order`() {
        val at = ms(25, 23, 30)
        assertEquals("Oct 25", formatShortDate(at, zone, Locale.ENGLISH))
        assertEquals("Oct 25 23:30", formatShortDateTime(at, zone, Locale.ENGLISH))
        assertEquals("10月25日", formatShortDate(at, zone, Locale.forLanguageTag("zh-Hans")))
        assertEquals("10月25日 23:30", formatShortDateTime(at, zone, Locale.forLanguageTag("zh-Hans")))
    }

    @Test fun `same day block has no cross day subtitle`() {
        val (s, e) = dayWindow(25)
        val c = clipToDay(listOf(closedBlock(ms(25, 9), ms(25, 11))), s, e).single()
        assertNull(crossDaySubtitle(context, c, zone, Locale.ENGLISH))
    }

    @Test fun `all cross day branches format clearly in english`() {
        val (d25s, d25e) = dayWindow(25)
        val (d26s, d26e) = dayWindow(26)

        val closedCross = closedBlock(ms(25, 23, 30), ms(26, 7, 30))
        val day1Closed = clipToDay(listOf(closedCross), d25s, d25e).single()
        val day2Closed = clipToDay(listOf(closedCross), d26s, d26e).single()
        assertEquals("→ Until Oct 26 07:30 · 8h 0m total", crossDaySubtitle(context, day1Closed, zone, Locale.ENGLISH))
        assertEquals("↑ From Oct 25 23:30 · 8h 0m total", crossDaySubtitle(context, day2Closed, zone, Locale.ENGLISH))

        val liveCross = liveBlock(ms(25, 23, 0), ms(26, 2, 15))
        val day1Live = clipToDay(listOf(liveCross), d25s, d25e).single()
        val day2Live = clipToDay(listOf(liveCross), d26s, d26e).single()
        assertEquals("→ Ongoing · 3h 15m total", crossDaySubtitle(context, day1Live, zone, Locale.ENGLISH))
        assertEquals("↑ From Oct 25 23:00 · 2h 15m today", crossDaySubtitle(context, day2Live, zone, Locale.ENGLISH))

        val spanClosed = closedBlock(ms(25, 22, 0), ms(27, 6, 0))
        val midClosed = clipToDay(listOf(spanClosed), d26s, d26e).single()
        assertEquals("↕ Oct 25 22:00 – Oct 27 06:00 · 1d 8h 0m total", crossDaySubtitle(context, midClosed, zone, Locale.ENGLISH))

        val spanLive = liveBlock(ms(25, 22, 0), ms(27, 6, 0))
        val midLive = clipToDay(listOf(spanLive), d26s, d26e).single()
        assertEquals("↕ From Oct 25 22:00 · ongoing · 1d 8h 0m total", crossDaySubtitle(context, midLive, zone, Locale.ENGLISH))
    }

    private fun assertAllBranchesResolve(locale: Locale) {
        val (d25s, d25e) = dayWindow(25)
        val (d26s, d26e) = dayWindow(26)
        val samples = listOf(
            clipToDay(listOf(closedBlock(ms(25, 23), ms(26, 7))), d25s, d25e).single(),
            clipToDay(listOf(closedBlock(ms(25, 23), ms(26, 7))), d26s, d26e).single(),
            clipToDay(listOf(liveBlock(ms(25, 23), ms(26, 2))), d25s, d25e).single(),
            clipToDay(listOf(liveBlock(ms(25, 23), ms(26, 2))), d26s, d26e).single(),
            clipToDay(listOf(closedBlock(ms(25, 22), ms(27, 6))), d26s, d26e).single(),
            clipToDay(listOf(liveBlock(ms(25, 22), ms(27, 6))), d26s, d26e).single(),
        )
        samples.forEach { sample ->
            val text = crossDaySubtitle(context, sample, zone, locale)
            assertNotNull(text)
            assertTrue(text!!.isNotBlank())
            assertFalse("Unformatted placeholder in '$text'", text.contains("%1\$s") || text.contains("%2\$s") || text.contains("%3\$s"))
        }
    }

    @Test @Config(qualifiers = "zh-rCN") fun `simplified chinese cross day strings format cleanly`() =
        assertAllBranchesResolve(Locale.forLanguageTag("zh-Hans"))

    @Test @Config(qualifiers = "zh-rTW") fun `traditional chinese cross day strings format cleanly`() =
        assertAllBranchesResolve(Locale.forLanguageTag("zh-Hant"))

    @Test @Config(qualifiers = "ja") fun `japanese cross day strings format cleanly`() =
        assertAllBranchesResolve(Locale.JAPANESE)

    @Test @Config(qualifiers = "ko") fun `korean cross day strings format cleanly`() =
        assertAllBranchesResolve(Locale.KOREAN)

    @Test @Config(qualifiers = "ms-rMY") fun `malay cross day strings format cleanly`() =
        assertAllBranchesResolve(Locale.forLanguageTag("ms-MY"))
}
