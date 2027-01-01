package dev.timetracker.core

/** A [block] together with the part of it that is visible inside one day window. */
data class ClippedBlock(val block: Block, val visibleStart: Long, val visibleEnd: Long) {
    val visibleDurationMs: Long get() = visibleEnd - visibleStart
    val startedBeforeDay: Boolean get() = block.start.at < visibleStart
    val continuesAfterDay: Boolean get() = block.endAt > visibleEnd
    val crossesDay: Boolean get() = startedBeforeDay || continuesAfterDay
    val isLiveInDay: Boolean get() = block.isCurrent && !continuesAfterDay
}

/** Keeps blocks overlapping `[dayStart, dayEnd)` and reports each one's visible span within that window. */
fun clipToDay(blocks: List<Block>, dayStart: Long, dayEnd: Long): List<ClippedBlock> =
    blocks.filter { it.start.at < dayEnd && it.endAt > dayStart }
        .map { ClippedBlock(it, maxOf(it.start.at, dayStart), minOf(it.endAt, dayEnd)) }
