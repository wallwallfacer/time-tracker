package dev.timetracker.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Minutes either side of a block's start time of day that count as "around the same time". */
const val SIMILAR_TIME_WINDOW_MIN = 60

/** Saturday and Sunday. Pass another predicate to [orderTagsFor] for a different weekend. */
val defaultWeekend: (DayOfWeek) -> Boolean = { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }

private const val MINUTES_PER_DAY = 24 * 60

/** Distance around the clock, so 23:50 and 00:10 are 20 minutes apart. */
private fun minutesApart(a: Int, b: Int): Int =
    Math.floorMod(a - b, MINUTES_PER_DAY).let { minOf(it, MINUTES_PER_DAY - it) }

/**
 * Orders [tags] for labeling [block], comparing each other tagged block by its start in [zone]:
 * 1. uses within [windowMin] minutes of this block's start time of day, on the same day type (weekday or weekend);
 * 2. uses within that window on any day, so a sparse weekend still gets a time-of-day signal;
 * 3. uses overall;
 * 4. the incoming order, which is last used first.
 * The block's own start point is left out, so the tag it already has does not vote for itself. Each block counts
 * once, whatever its length. Does not mutate [tags].
 */
fun orderTagsFor(
    block: Block,
    tags: List<Tag>,
    points: List<Point>,
    zone: ZoneId,
    windowMin: Int = SIMILAR_TIME_WINDOW_MIN,
    isWeekend: (DayOfWeek) -> Boolean = defaultWeekend,
): List<Tag> {
    fun local(at: Long): ZonedDateTime = Instant.ofEpochMilli(at).atZone(zone)
    fun minuteOfDay(t: ZonedDateTime) = t.hour * 60 + t.minute

    val target = local(block.start.at)
    val targetMinute = minuteOfDay(target)
    val targetWeekend = isWeekend(target.dayOfWeek)

    val overall = HashMap<String, Int>()
    val inWindow = HashMap<String, Int>()
    val sameDayType = HashMap<String, Int>()
    for (p in points) {
        val tagId = p.tagId ?: continue
        if (p.id == block.start.id) continue
        overall[tagId] = (overall[tagId] ?: 0) + 1
        val t = local(p.at)
        if (minutesApart(minuteOfDay(t), targetMinute) > windowMin) continue
        inWindow[tagId] = (inWindow[tagId] ?: 0) + 1
        if (isWeekend(t.dayOfWeek) == targetWeekend) sameDayType[tagId] = (sameDayType[tagId] ?: 0) + 1
    }
    // sortedWith is stable, so equal counts keep the last-used-first order.
    return tags.sortedWith(
        compareByDescending<Tag> { sameDayType[it.id] ?: 0 }
            .thenByDescending { inWindow[it.id] ?: 0 }
            .thenByDescending { overall[it.id] ?: 0 },
    )
}
