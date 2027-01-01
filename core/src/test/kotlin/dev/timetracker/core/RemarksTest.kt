package dev.timetracker.core

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemarksTest {
    private val zone = ZoneOffset.UTC
    private val min = 60_000L
    private val hour = 60 * min

    private fun at(day: LocalDate, h: Int, m: Int = 0): Long =
        day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun pt(id: String, at: Long, tagId: String? = null, note: String? = null) =
        Point(id, at, Source.PHONE, tagId, note, createdAt = at)

    @Test fun `parseRemark extracts labels at start, middle, and end`() {
        val r = parseRemark("#团建 和团队吃拉面 #payments 讨论 #读书/小说，效果不错")
        assertEquals(listOf("#团建", "#payments", "#读书/小说"), r.labels)
        assertEquals(3, r.spans.size)
        for (s in r.spans) {
            assertEquals(s.label, r.raw.substring(s.range))
        }
    }

    @Test fun `parseRemark handles punctuation, newlines, CJK prefix, and hierarchy`() {
        val text = "地铁读《沙丘》#读书/小说。\n第二行写#复盘-2026、还有#a_b！结尾#end/"
        val r = parseRemark(text)
        assertEquals(listOf("#读书/小说", "#复盘-2026", "#a_b", "#end"), r.labels)
        assertEquals("#end", text.substring(r.spans.last().range))
    }

    @Test fun `parseRemark ignores URL fragments, mid-word hashes, and invalid markers`() {
        val r = parseRemark("看 https://example.com/doc#top 和 C# 以及 foo#bar，还有 # 和 #/ 和 #// #ok")
        assertEquals(listOf("#ok"), r.labels)
    }

    @Test fun `parseRemark deduplicates case-insensitively keeping first casing`() {
        val r = parseRemark("上午 #Payments，下午 #payments 和 #PAYMENTS")
        assertEquals(listOf("#Payments"), r.labels)
        assertEquals(3, r.spans.size)
    }

    @Test fun `parseRemark handles blank and null`() {
        assertEquals(Remark("", emptyList(), emptyList()), parseRemark(null))
        assertEquals(Remark("", emptyList(), emptyList()), parseRemark("   "))
    }

    @Test fun `suggestLabelsFor ranks same tag, time window, and day type first`() {
        val mon = LocalDate.of(2026, 10, 19) // Monday
        val tue = LocalDate.of(2026, 10, 20) // Tuesday
        val sat = LocalDate.of(2026, 10, 24) // Saturday
        val nextMon = LocalDate.of(2026, 10, 26) // target Monday

        val pPrev = pt("prev", at(nextMon, 8, 30), "work", "和 Li 做 #代码评审 #payments")
        val target = pt("t", at(nextMon, 9, 0), "work", "#selfOnly")
        val points = listOf(
            // Same tag, same window, same day type (weekday) -> #payments wins
            pt("1", at(mon, 9, 10), "work", "#payments"),
            pt("2", at(tue, 8, 50), "work", "#payments"),
            // Same tag, weekend -> lower than weekday
            pt("3", at(sat, 9, 0), "work", "#weekendWork"),
            // Same tag, far time -> lower than in-window
            pt("4", at(mon, 16, 0), "work", "#afternoon"),
            // Different tag, many occurrences -> lower than same tag
            pt("5", at(mon, 9, 5), "life", "#coffee"),
            pt("6", at(tue, 9, 5), "life", "#coffee"),
            pt("7", at(sat, 9, 5), "life", "#coffee"),
            pPrev,
            target,
        )
        val block = Block(target, null, at(nextMon, 10, 0))
        val sug = suggestLabelsFor(block, points, zone)
        assertEquals(listOf("#代码评审", "#payments"), sug.previousLabels)
        assertFalse("#selfOnly" in sug.labels)
        assertEquals("#payments", sug.labels.first())
        assertTrue(sug.labels.indexOf("#weekendWork") < sug.labels.indexOf("#afternoon"))
        assertTrue(sug.labels.indexOf("#afternoon") < sug.labels.indexOf("#coffee"))
    }

    @Test fun `suggestLabelsFor filters query with prefix matches first`() {
        val mon = LocalDate.of(2026, 10, 19)
        val target = pt("t", at(mon, 12, 0), "work")
        val points = listOf(
            pt("1", at(mon, 8, 0), "work", "#repay"),
            pt("2", at(mon, 9, 0), "work", "#repay"),
            pt("3", at(mon, 10, 0), "work", "#payments"),
            target,
        )
        val sug = suggestLabelsFor(Block(target, null, at(mon, 13, 0)), points, zone, query = "pay")
        assertTrue(sug.previousLabels.isEmpty())
        assertEquals(listOf("#payments", "#repay"), sug.labels)
    }

    @Test fun `activeLabelQuery detects token at cursor and rejects invalid prefix`() {
        assertEquals((0..0) to "", activeLabelQuery("#", 1))
        assertEquals((3..6) to "pay", activeLabelQuery("下午 #pay 讨论", 7))
        assertNull(activeLabelQuery("https://a.com#top", 17))
        assertNull(activeLabelQuery("foo#bar", 7))
        assertNull(activeLabelQuery("下午 #pay ", 8))
    }

    @Test fun `applyLabelSuggestion replaces active query or inserts safely`() {
        val (replaced, cur1) = applyLabelSuggestion("下午 #pay 讨论", 7, "#payments")
        assertEquals("下午 #payments 讨论", replaced)
        assertEquals(12, cur1)

        val (inserted, cur2) = applyLabelSuggestion("下午开会", 4, "#周会")
        assertEquals("下午开会 #周会 ", inserted)
        assertEquals(inserted.length, cur2)

        val (unchanged, cur3) = applyLabelSuggestion("下午 #PAYMENTS 讨论", 15, "#payments")
        assertEquals("下午 #PAYMENTS 讨论", unchanged)
        assertEquals(15, cur3)
    }

    @Test fun `applyPreviousLabels appends only missing labels`() {
        assertEquals("#a #b", applyPreviousLabels("", listOf("#a", "#b")))
        assertEquals("开会 #A #b", applyPreviousLabels("开会 #A", listOf("#a", "#b")))
        assertEquals("已有 #a #b", applyPreviousLabels("已有 #a #b", listOf("#A", "#b")))
    }

    @Test fun `labelBreakdownFor handles multi-label, unlabeled, clipping, and limit`() {
        val d = LocalDate.of(2026, 10, 26)
        val from = at(d, 9, 0)
        val to = at(d, 13, 0)
        val b1 = Block(pt("1", at(d, 8, 0), "work", "#payments #代码评审"), pt("2", at(d, 10, 0)), at(d, 10, 0)) // 1h clipped
        val b2 = Block(pt("2", at(d, 10, 0), "work", "#Payments"), pt("3", at(d, 11, 0)), at(d, 11, 0)) // 1h
        val b3 = Block(pt("3", at(d, 11, 0), "work", "写文档没有label"), pt("4", at(d, 12, 30)), at(d, 12, 30)) // 1h30m
        val b4 = Block(pt("4", at(d, 12, 30), "life", "#payments"), null, at(d, 13, 0)) // other tag, ignored

        val bd = labelBreakdownFor(listOf(b1, b2, b3, b4), "work", from, to)
        assertEquals(3 * hour + 30 * min, bd.totalMs)
        assertEquals(hour + 30 * min, bd.unlabeledMs)
        assertTrue(bd.hasMultiLabel)
        assertEquals(
            listOf(
                LabelTotal("#Payments", 2 * hour),
                LabelTotal("#代码评审", hour),
            ),
            bd.items,
        )

        val limited = labelBreakdownFor(listOf(b1, b2, b3), "work", from, to, limit = 1)
        assertEquals(1, limited.items.size)
        assertEquals("#Payments", limited.items[0].label)
    }
}
