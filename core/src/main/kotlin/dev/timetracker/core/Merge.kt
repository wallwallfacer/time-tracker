package dev.timetracker.core

/** Which neighbour absorbs a block when merging it away. */
enum class MergeDirection { INTO_PREVIOUS, INTO_NEXT }

/** A merge option for a block: which neighbour absorbs it and how that neighbour changes. */
data class MergePreview(
    val direction: MergeDirection,
    val survivorBefore: Block,
    val survivorAfter: Block,
)

/**
 * Computes the available merge options for [block] within [points], ordered INTO_PREVIOUS then INTO_NEXT.
 * - INTO_PREVIOUS requires a preceding block; deleting [block.start] extends the previous block to [block.endAt].
 * - INTO_NEXT requires a following block; moving [block.end] to [block.start.at] and deleting [block.start]
 *   extends the next block back to [block.start.at] while keeping its id, tag, note, and source.
 * Returns an empty list when [block] is the only block (no neighbour exists) or is not found in [points].
 */
fun mergePreviews(points: List<Point>, block: Block, now: Long): List<MergePreview> {
    val blocks = deriveBlocks(points, now)
    val i = blocks.indexOfFirst { it.start.id == block.start.id }
    if (i < 0) return emptyList()
    val current = blocks[i]
    val previews = mutableListOf<MergePreview>()
    if (i > 0) {
        val prev = blocks[i - 1]
        previews += MergePreview(
            direction = MergeDirection.INTO_PREVIOUS,
            survivorBefore = prev,
            survivorAfter = prev.copy(end = current.end, endAt = current.endAt),
        )
    }
    if (current.end != null && i + 1 < blocks.size) {
        val next = blocks[i + 1]
        previews += MergePreview(
            direction = MergeDirection.INTO_NEXT,
            survivorBefore = next,
            survivorAfter = next.copy(start = next.start.copy(at = current.start.at)),
        )
    }
    return previews
}
