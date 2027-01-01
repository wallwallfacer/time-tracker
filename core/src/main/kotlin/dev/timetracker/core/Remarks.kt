package dev.timetracker.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** One extracted `#label` and its inclusive character range in the original remark text. */
data class LabelSpan(val label: String, val range: IntRange)

/** Parsed freestyle remark: original text, deduplicated labels (preserving first casing), and highlight spans. */
data class Remark(val raw: String, val labels: List<String>, val spans: List<LabelSpan>)

private fun isLabelChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '-' || c == '/'

private fun isInvalidHashPrefix(c: Char): Boolean =
    c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '/' || c == '.' || c == ':'

/**
 * Extracts inline `#label` tokens from anywhere in [note].
 * Ignores URL fragments/anchors (e.g. `https://a.com#top`) and mid-word hashes (`foo#bar`, `C#`),
 * while allowing whitespace, punctuation, newlines, and CJK characters directly before `#`.
 */
fun parseRemark(note: String?): Remark {
    if (note.isNullOrBlank()) return Remark("", emptyList(), emptyList())
    val spans = mutableListOf<LabelSpan>()
    val seen = LinkedHashMap<String, String>()
    var i = 0
    while (i < note.length) {
        if (note[i] == '#' && (i == 0 || !isInvalidHashPrefix(note[i - 1]))) {
            val start = i
            var j = i + 1
            if (j < note.length && note[j] != '/') {
                while (j < note.length && isLabelChar(note[j])) {
                    if (note[j] == '/' && j + 1 < note.length && note[j + 1] == '/') break
                    j++
                }
                while (j > start + 1 && note[j - 1] == '/') j--
                val body = note.substring(start + 1, j)
                if (body.isNotEmpty() && !body.startsWith('/') && body.any { it.isLetterOrDigit() }) {
                    val label = "#$body"
                    spans += LabelSpan(label, start until j)
                    val key = label.lowercase()
                    if (key !in seen) seen[key] = label
                    i = j
                    continue
                }
            }
        }
        i++
    }
    return Remark(note, seen.values.toList(), spans)
}

/** Suggested `#label` chips for the label sheet: [previousLabels] from the immediately preceding block, plus ranked [labels]. */
data class LabelSuggestions(val previousLabels: List<String>, val labels: List<String>)

private data class LabelStats(
    var display: String,
    var sameTagDayType: Int = 0,
    var sameTagWindow: Int = 0,
    var sameTagOverall: Int = 0,
    var overall: Int = 0,
    var lastAt: Long = Long.MIN_VALUE,
)

private const val MINUTES_PER_DAY = 24 * 60

private fun minutesApart(a: Int, b: Int): Int =
    Math.floorMod(a - b, MINUTES_PER_DAY).let { minOf(it, MINUTES_PER_DAY - it) }

/**
 * Ranks historical `#label` tokens for [block]:
 * 1. same tag, within [windowMin] minutes of start time of day, same day type (weekday/weekend)
 * 2. same tag, within [windowMin] minutes
 * 3. same tag overall
 * 4. global count
 * 5. most recently used
 *
 * When [query] is non-null (user is actively typing `#...`), filters to labels containing [query]
 * (ignoring `#` and case), with prefix matches sorted first, and omits [previousLabels].
 */
fun suggestLabelsFor(
    block: Block,
    points: List<Point>,
    zone: ZoneId,
    query: String? = null,
    limit: Int = 8,
    windowMin: Int = SIMILAR_TIME_WINDOW_MIN,
    isWeekend: (DayOfWeek) -> Boolean = defaultWeekend,
): LabelSuggestions {
    fun local(at: Long): ZonedDateTime = Instant.ofEpochMilli(at).atZone(zone)
    fun minuteOfDay(t: ZonedDateTime) = t.hour * 60 + t.minute

    val previousLabels = if (query != null) {
        emptyList()
    } else {
        points.filter { it.at < block.start.at }
            .maxByOrNull { it.at }
            ?.let { parseRemark(it.note).labels }
            ?: emptyList()
    }

    val target = local(block.start.at)
    val targetMinute = minuteOfDay(target)
    val targetWeekend = isWeekend(target.dayOfWeek)
    val targetTagId = block.start.tagId

    val stats = HashMap<String, LabelStats>()
    for (p in points) {
        if (p.id == block.start.id) continue
        val labels = parseRemark(p.note).labels
        if (labels.isEmpty()) continue
        val sameTag = targetTagId != null && p.tagId == targetTagId
        val t = if (sameTag) local(p.at) else null
        val inWindow = t != null && minutesApart(minuteOfDay(t), targetMinute) <= windowMin
        val sameDayType = inWindow && isWeekend(t!!.dayOfWeek) == targetWeekend
        for (label in labels) {
            val key = label.lowercase()
            val s = stats.getOrPut(key) { LabelStats(label) }
            if (p.at >= s.lastAt) {
                s.lastAt = p.at
                s.display = label
            }
            s.overall++
            if (sameTag) s.sameTagOverall++
            if (inWindow) s.sameTagWindow++
            if (sameDayType) s.sameTagDayType++
        }
    }

    val q = query?.lowercase()
    val filtered = if (q == null) {
        stats.values.toList()
    } else {
        stats.values.filter { it.display.removePrefix("#").lowercase().contains(q) }
    }

    val comparator = if (q != null && q.isNotEmpty()) {
        compareByDescending<LabelStats> { it.display.removePrefix("#").lowercase().startsWith(q) }
            .thenByDescending { it.sameTagDayType }
            .thenByDescending { it.sameTagWindow }
            .thenByDescending { it.sameTagOverall }
            .thenByDescending { it.overall }
            .thenByDescending { it.lastAt }
    } else {
        compareByDescending<LabelStats> { it.sameTagDayType }
            .thenByDescending { it.sameTagWindow }
            .thenByDescending { it.sameTagOverall }
            .thenByDescending { it.overall }
            .thenByDescending { it.lastAt }
    }

    val ranked = filtered.sortedWith(comparator).take(limit).map { it.display }
    return LabelSuggestions(previousLabels, ranked)
}

/**
 * If [cursor] is right after an active `#label` token in [text], returns its inclusive range
 * (including `#`) and the query string after `#`; otherwise returns null.
 */
fun activeLabelQuery(text: String, cursor: Int): Pair<IntRange, String>? {
    val c = cursor.coerceIn(0, text.length)
    var i = c
    while (i > 0 && isLabelChar(text[i - 1])) i--
    if (i == 0 || text[i - 1] != '#') return null
    val hashIndex = i - 1
    if (hashIndex > 0 && isInvalidHashPrefix(text[hashIndex - 1])) return null
    val query = text.substring(hashIndex + 1, c)
    if (query.startsWith('/') || query.contains("//")) return null
    return (hashIndex until c) to query
}

/**
 * Applies [label] into [text] at [cursor]:
 * - Replaces an active `#query` token if present.
 * - Otherwise skips if [text] already contains [label] (case-insensitive).
 * - Otherwise inserts [label] at [cursor] with spacing as needed.
 */
fun applyLabelSuggestion(text: String, cursor: Int, label: String): Pair<String, Int> {
    val c = cursor.coerceIn(0, text.length)
    val active = activeLabelQuery(text, c)
    if (active != null) {
        val range = active.first
        val after = text.substring(range.last + 1)
        val trailingSpace = if (after.isNotEmpty() && after[0].isWhitespace()) "" else " "
        val replacement = "$label$trailingSpace"
        val updated = text.substring(0, range.first) + replacement + after
        return updated to (range.first + replacement.length)
    }

    if (parseRemark(text).labels.any { it.equals(label, ignoreCase = true) }) {
        return text to c
    }

    val before = text.substring(0, c)
    val after = text.substring(c)
    val leadingSpace = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
    val trailingSpace = if (after.isNotEmpty() && after[0].isWhitespace()) "" else " "
    val insert = "$leadingSpace$label$trailingSpace"
    return (before + insert + after) to (before.length + insert.length)
}

/** Appends any [labels] not already present in [text] (case-insensitive), separated by spaces. */
fun applyPreviousLabels(text: String, labels: List<String>): String {
    val existing = parseRemark(text).labels.mapTo(HashSet()) { it.lowercase() }
    val missing = labels.filter { it.lowercase() !in existing }
    if (missing.isEmpty()) return text
    val prefix = if (text.isNotEmpty() && !text.last().isWhitespace()) "$text " else text
    return prefix + missing.joinToString(" ")
}

/** One `#label` and its accumulated duration inside a period. */
data class LabelTotal(val label: String, val ms: Long)

/** Duration breakdown by `#label` for a single tag within `[from, to)`. */
data class LabelBreakdown(
    val items: List<LabelTotal>,
    val unlabeledMs: Long,
    val totalMs: Long,
    val hasMultiLabel: Boolean,
)

/**
 * Computes time spent per `#label` among blocks belonging to [tagId] overlapping `[from, to)`.
 * A block with multiple `#labels` contributes its clipped duration to each of them.
 */
fun labelBreakdownFor(
    blocks: List<Block>,
    tagId: String,
    from: Long,
    to: Long,
    limit: Int = 6,
): LabelBreakdown {
    var totalMs = 0L
    var unlabeledMs = 0L
    var hasMultiLabel = false
    val totals = HashMap<String, Pair<String, Long>>() // lowercase -> (latest display, ms)
    val latestAt = HashMap<String, Long>()

    for (b in blocks) {
        if (b.start.tagId != tagId) continue
        if (b.start.at >= to || b.endAt <= from) continue
        val dur = minOf(b.endAt, to) - maxOf(b.start.at, from)
        if (dur <= 0L) continue
        totalMs += dur
        val labels = parseRemark(b.start.note).labels
        if (labels.isEmpty()) {
            unlabeledMs += dur
        } else {
            if (labels.size > 1) hasMultiLabel = true
            for (label in labels) {
                val key = label.lowercase()
                val prev = totals[key]
                val prevAt = latestAt[key] ?: Long.MIN_VALUE
                val display = if (b.start.at >= prevAt) {
                    latestAt[key] = b.start.at
                    label
                } else {
                    prev?.first ?: label
                }
                totals[key] = display to ((prev?.second ?: 0L) + dur)
            }
        }
    }

    val items = totals.values
        .map { (label, ms) -> LabelTotal(label, ms) }
        .sortedWith(compareByDescending<LabelTotal> { it.ms }.thenBy { it.label.lowercase() })
        .take(limit)
    return LabelBreakdown(items, unlabeledMs, totalMs, hasMultiLabel)
}
