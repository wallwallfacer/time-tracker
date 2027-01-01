package dev.timetracker.phone.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dev.timetracker.core.ClippedBlock
import dev.timetracker.core.formatDuration
import dev.timetracker.core.formatTime
import dev.timetracker.phone.R
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Short localized calendar date for [epochMs], e.g. `Oct 25` or `10月25日`. */
fun formatShortDate(epochMs: Long, zone: ZoneId, locale: Locale): String =
    Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().format(dateFormat(locale, "MMMd"))

/** Short localized date and time for [epochMs], e.g. `Oct 25 23:30` or `10月25日 23:30`. */
fun formatShortDateTime(epochMs: Long, zone: ZoneId, locale: Locale): String =
    "${formatShortDate(epochMs, zone, locale)} ${formatTime(epochMs, zone)}"

/** Subtitle explaining a block's cross-day context, or null when it stays within the day. */
fun crossDaySubtitle(context: Context, clipped: ClippedBlock, zone: ZoneId, locale: Locale): String? {
    if (!clipped.crossesDay) return null
    val block = clipped.block
    val total = formatDuration(block.durationMs, locale)
    return when {
        clipped.startedBeforeDay && clipped.continuesAfterDay -> {
            if (block.isCurrent) {
                context.getString(R.string.cross_day_span_ongoing, formatShortDateTime(block.start.at, zone, locale), total)
            } else {
                context.getString(
                    R.string.cross_day_span,
                    formatShortDateTime(block.start.at, zone, locale),
                    formatShortDateTime(block.endAt, zone, locale),
                    total,
                )
            }
        }
        clipped.startedBeforeDay && clipped.isLiveInDay ->
            context.getString(
                R.string.cross_day_from_live,
                formatShortDateTime(block.start.at, zone, locale),
                formatDuration(clipped.visibleDurationMs, locale),
            )
        clipped.startedBeforeDay ->
            context.getString(R.string.cross_day_from, formatShortDateTime(block.start.at, zone, locale), total)
        clipped.continuesAfterDay && block.isCurrent ->
            context.getString(R.string.cross_day_ongoing, total)
        else ->
            context.getString(R.string.cross_day_until, formatShortDateTime(block.endAt, zone, locale), total)
    }
}

@Composable
fun crossDaySubtitle(clipped: ClippedBlock, zone: ZoneId): String? =
    crossDaySubtitle(LocalContext.current, clipped, zone, appLocale())
