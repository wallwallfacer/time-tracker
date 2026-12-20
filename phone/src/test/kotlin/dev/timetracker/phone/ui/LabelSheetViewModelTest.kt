package dev.timetracker.phone.ui

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.wearable.Wearable
import dev.timetracker.core.Block
import dev.timetracker.core.Source
import dev.timetracker.core.deriveBlocks
import dev.timetracker.core.midpoint
import dev.timetracker.phone.data.AppDatabase
import dev.timetracker.phone.data.PointRepository
import dev.timetracker.phone.sync.LatestPublisher
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LabelSheetViewModelTest {
    private val now = 1_000L
    private val utc: ZoneId = ZoneOffset.UTC

    private lateinit var db: AppDatabase
    private lateinit var repo: PointRepository
    private lateinit var vm: LabelSheetViewModel
    private lateinit var context: android.content.Context

    @Before fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PointRepository(db) { now }
        vm = LabelSheetViewModel(repo, LatestPublisher(Wearable.getDataClient(context))) { now }
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    /** Marks a@100, b@200, c@300 and returns the derived blocks (a, b, c-current). */
    private suspend fun threeBlocks(): List<Block> {
        repo.mark(Source.PHONE, 100, "a"); repo.mark(Source.PHONE, 200, "b"); repo.mark(Source.PHONE, 300, "c")
        return deriveBlocks(repo.points.first(), now)
    }

    @Test fun `toggleTag sets start point tag`() = runTest {
        val block = threeBlocks()[1]
        val tag = repo.createTag("Work")!!
        vm.toggleTag(block, tag.id)
        val b = repo.points.first { p -> p.first { it.id == "b" }.tagId == tag.id }.first { it.id == "b" }
        assertEquals(tag.id, b.tagId)
        assertNull(repo.points.first().first { it.id == "a" }.tagId)
    }

    @Test fun `toggleTag on the current tag clears it`() = runTest {
        repo.mark(Source.PHONE, 100, "a"); repo.mark(Source.PHONE, 200, "b")
        val tag = repo.createTag("Work")!!
        repo.setTag("a", tag.id)
        val block = deriveBlocks(repo.points.first(), now)[0]
        vm.toggleTag(block, tag.id)
        assertNull(repo.points.first { p -> p.first { it.id == "a" }.tagId == null }.first { it.id == "a" }.tagId)
    }

    @Test fun `toggleTag on another tag replaces it`() = runTest {
        repo.mark(Source.PHONE, 100, "a"); repo.mark(Source.PHONE, 200, "b")
        val work = repo.createTag("Work")!!
        val play = repo.createTag("Play")!!
        repo.setTag("a", work.id)
        val block = deriveBlocks(repo.points.first(), now)[0]
        vm.toggleTag(block, play.id)
        assertEquals(play.id, repo.points.first { p -> p.first { it.id == "a" }.tagId == play.id }.first { it.id == "a" }.tagId)
    }

    @Test fun `createAndApply rejects duplicate name`() = runTest {
        val block = threeBlocks()[1]
        repo.createTag("Work")
        assertFalse(vm.createAndApply(block, "work"))
        assertEquals(1, repo.tags.first().size)
        assertNull(repo.points.first().first { it.id == "b" }.tagId)

        assertTrue(vm.createAndApply(block, "Play"))
        val play = repo.tags.first().first { it.name == "Play" }
        assertEquals(play.id, repo.points.first { p -> p.first { it.id == "b" }.tagId != null }.first { it.id == "b" }.tagId)
    }

    @Test fun `createAndApply rejects blank name`() = runTest {
        val block = threeBlocks()[1]
        assertFalse(vm.createAndApply(block, "   "))
        assertTrue(repo.tags.first().isEmpty())
        assertNull(repo.points.first().first { it.id == "b" }.tagId)
    }

    @Test fun `moveStart out of range leaves point unchanged and emits message`() = runTest {
        val block = threeBlocks()[1]
        vm.moveStart(block, 12, 0, utc) // b sits at 00:00:00.200 on 1970-01-01, between 100 ms and 300 ms
        vm.moveRejected.first()
        assertEquals(200L, repo.points.first().first { it.id == "b" }.at)
    }

    @Test fun `moveStart across midnight resolves next day`() = runTest {
        fun at(day: Int, h: Int, m: Int) = LocalDateTime.of(2026, 10, day, h, m).atZone(utc).toInstant().toEpochMilli()
        repo.mark(Source.PHONE, at(25, 22, 0), "a"); repo.mark(Source.PHONE, at(25, 23, 50), "b"); repo.mark(Source.PHONE, at(26, 7, 0), "c")
        val block = deriveBlocks(repo.points.first(), at(26, 8, 0))[1]
        vm.moveStart(block, 0, 10, utc)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at != at(25, 23, 50) }.first { it.id == "b" }
        assertEquals(at(26, 0, 10), moved.at)
    }

    @Test fun `insertMidpoint creates unlabeled point at midpoint`() = runTest {
        val first = threeBlocks()[0]
        val block = first.copy(start = first.start.copy(tagId = "t"))
        val created = vm.insertMidpoint(block)
        assertEquals(midpoint(block), created.at)
        assertEquals(150L, created.at)
        assertNull(created.tagId)
        assertEquals(Source.MANUAL, created.source)
        assertEquals(4, repo.points.first().size)
    }

    private val step = 5 * 60_000L
    private val minuteNow = 60 * 60_000L

    private fun minuteVm(nowAt: Long = minuteNow) =
        LabelSheetViewModel(repo, LatestPublisher(Wearable.getDataClient(context))) { nowAt }

    private suspend fun markAt(vararg ats: Pair<String, Long>) {
        ats.forEach { (id, at) -> repo.mark(Source.PHONE, at, id) }
    }

    @Test fun `nudgeStart moves point by five minutes`() = runTest {
        markAt("a" to 10 * 60_000L, "b" to 20 * 60_000L, "c" to 30 * 60_000L)
        minuteVm().nudgeStart("b", step)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at == 25 * 60_000L }
        assertEquals(25 * 60_000L, moved.first { it.id == "b" }.at)
    }

    @Test fun `nudge clamps at previous neighbour`() = runTest {
        markAt("a" to 18 * 60_000L, "b" to 20 * 60_000L, "c" to 30 * 60_000L)
        minuteVm().nudgeStart("b", -step)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at == 18 * 60_000L }
        assertEquals(18 * 60_000L, moved.first { it.id == "b" }.at)
    }

    @Test fun `nudge clamps at next neighbour`() = runTest {
        markAt("a" to 10 * 60_000L, "b" to 25 * 60_000L, "c" to 27 * 60_000L)
        minuteVm().nudgeEnd("b", step)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at == 27 * 60_000L }
        assertEquals(27 * 60_000L, moved.first { it.id == "b" }.at)
    }

    @Test fun `nudge of last point clamps at now`() = runTest {
        markAt("a" to 10 * 60_000L, "b" to 56 * 60_000L)
        minuteVm().nudgeStart("b", step)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at == minuteNow }
        assertEquals(minuteNow, moved.first { it.id == "b" }.at)
    }

    @Test fun `nudge at bound is a no-op`() = runTest {
        markAt("a" to 20 * 60_000L, "b" to 20 * 60_000L, "c" to 30 * 60_000L)
        val vm = minuteVm()
        vm.nudgeStart("b", -step)
        vm.nudgeStart("b", -step)
        val points = repo.points.first()
        assertEquals(20 * 60_000L, points.first { it.id == "b" }.at)
        assertEquals(3, points.size)
    }

    @Test fun `two rapid nudges compose`() = runTest {
        markAt("a" to 10 * 60_000L, "b" to 20 * 60_000L, "c" to 40 * 60_000L)
        val vm = minuteVm()
        vm.nudgeStart("b", step)
        vm.nudgeStart("b", step)
        val moved = repo.points.first { p -> p.first { it.id == "b" }.at == 30 * 60_000L }
        assertEquals(30 * 60_000L, moved.first { it.id == "b" }.at)
    }

    @Test fun `endBounds is null for current block`() = runTest {
        val blocks = threeBlocks()
        val all = repo.points.first()
        assertNull(vm.endBounds(blocks[2], all))
        assertEquals(200L..now, vm.endBounds(blocks[1], all))
        assertEquals(100L..300L, vm.startBounds(blocks[1], all))
    }
}
