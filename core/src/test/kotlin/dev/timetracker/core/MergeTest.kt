package dev.timetracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeTest {
    private fun point(id: String, at: Long, tagId: String? = null, note: String? = null, createdAt: Long = at) =
        Point(id, at, Source.PHONE, tagId = tagId, note = note, createdAt = createdAt)

    @Test fun `middle block offers both previous and next with survivor previews`() {
        val p1 = point("a", 100, tagId = "work", note = "focus")
        val p2 = point("b", 200, tagId = "break")
        val p3 = point("c", 300, tagId = "read", note = "chapter 1")
        val points = listOf(p1, p2, p3)
        val blocks = deriveBlocks(points, now = 500)

        val previews = mergePreviews(points, blocks[1], now = 500)
        assertEquals(listOf(MergeDirection.INTO_PREVIOUS, MergeDirection.INTO_NEXT), previews.map { it.direction })

        val intoPrev = previews[0]
        assertEquals(blocks[0], intoPrev.survivorBefore)
        assertEquals(p1, intoPrev.survivorAfter.start)
        assertEquals(p3, intoPrev.survivorAfter.end)
        assertEquals(300L, intoPrev.survivorAfter.endAt)
        assertEquals("work", intoPrev.survivorAfter.start.tagId)
        assertEquals("focus", intoPrev.survivorAfter.start.note)

        val intoNext = previews[1]
        assertEquals(blocks[2], intoNext.survivorBefore)
        assertEquals(p3.copy(at = 200), intoNext.survivorAfter.start)
        assertEquals(null, intoNext.survivorAfter.end)
        assertEquals(500L, intoNext.survivorAfter.endAt)
        assertEquals("read", intoNext.survivorAfter.start.tagId)
        assertEquals("chapter 1", intoNext.survivorAfter.start.note)
    }

    @Test fun `first block offers only INTO_NEXT`() {
        val p1 = point("a", 100, tagId = "work")
        val p2 = point("b", 200, tagId = "sleep")
        val points = listOf(p1, p2)
        val blocks = deriveBlocks(points, now = 500)

        val previews = mergePreviews(points, blocks[0], now = 500)
        assertEquals(listOf(MergeDirection.INTO_NEXT), previews.map { it.direction })
        assertEquals(p2.copy(at = 100), previews[0].survivorAfter.start)
        assertEquals("sleep", previews[0].survivorAfter.start.tagId)
    }

    @Test fun `current block offers only INTO_PREVIOUS`() {
        val p1 = point("a", 100, tagId = "work")
        val p2 = point("b", 200, tagId = "lunch")
        val points = listOf(p1, p2)
        val blocks = deriveBlocks(points, now = 500)

        val previews = mergePreviews(points, blocks[1], now = 500)
        assertEquals(listOf(MergeDirection.INTO_PREVIOUS), previews.map { it.direction })
        assertEquals(p1, previews[0].survivorAfter.start)
        assertEquals(null, previews[0].survivorAfter.end)
        assertEquals(500L, previews[0].survivorAfter.endAt)
        assertEquals("work", previews[0].survivorAfter.start.tagId)
    }

    @Test fun `only block returns empty list`() {
        val p1 = point("a", 100, tagId = "work")
        val blocks = deriveBlocks(listOf(p1), now = 500)

        assertTrue(mergePreviews(listOf(p1), blocks[0], now = 500).isEmpty())
    }

    @Test fun `zero-length block previews preserve exact timestamps and ids`() {
        val p1 = point("a", 100, tagId = "work", createdAt = 1)
        val p2 = point("b", 200, tagId = "glitch", createdAt = 2)
        val p3 = point("c", 200, tagId = "read", createdAt = 3)
        val points = listOf(p1, p2, p3)
        val blocks = deriveBlocks(points, now = 400)

        val previews = mergePreviews(points, blocks[1], now = 400)
        assertEquals(2, previews.size)
        assertEquals(200L, previews[0].survivorAfter.endAt)
        assertEquals(p3, previews[0].survivorAfter.end)
        assertEquals(p3.copy(at = 200), previews[1].survivorAfter.start)
        assertEquals("read", previews[1].survivorAfter.start.tagId)
    }

    @Test fun `missing block returns empty list`() {
        val p1 = point("a", 100)
        val orphan = Block(point("missing", 200), null, 300)
        assertTrue(mergePreviews(listOf(p1), orphan, now = 300).isEmpty())
    }
}
