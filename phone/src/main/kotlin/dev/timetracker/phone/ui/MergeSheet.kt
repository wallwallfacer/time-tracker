package dev.timetracker.phone.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.timetracker.core.Block
import dev.timetracker.core.MergeDirection
import dev.timetracker.core.MergePreview
import dev.timetracker.core.Tag
import dev.timetracker.core.formatTime
import dev.timetracker.phone.R
import java.time.Instant
import java.time.ZoneId

/**
 * Formats a block's range as "HH:mm–HH:mm" (or "HH:mm–now" for the current block).
 * When the block spans multiple local dates, includes short date labels for both ends.
 */
@Composable
internal fun formatBlockRange(block: Block, zone: ZoneId): String {
    val locale = appLocale()
    val startDate = Instant.ofEpochMilli(block.start.at).atZone(zone).toLocalDate()
    val endDate = Instant.ofEpochMilli(block.endAt).atZone(zone).toLocalDate()
    val spansDays = startDate != endDate
    val startText = if (spansDays) {
        "${formatShortDate(block.start.at, zone, locale)} ${formatTime(block.start.at, zone)}"
    } else {
        formatTime(block.start.at, zone)
    }
    val endText = if (block.end == null) {
        stringResource(R.string.now)
    } else if (spansDays) {
        "${formatShortDate(block.endAt, zone, locale)} ${formatTime(block.endAt, zone)}"
    } else {
        formatTime(block.endAt, zone)
    }
    return "$startText–$endText"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeSheet(
    block: Block,
    previews: List<MergePreview>,
    tags: List<Tag>,
    zone: ZoneId,
    onMerge: (MergePreview) -> Unit,
    onDeleteOnly: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = LocalAppTheme.current.radii.sheet.let { RoundedCornerShape(topStart = it, topEnd = it) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        MergeSheetContent(
            block = block,
            previews = previews,
            tags = tags,
            zone = zone,
            onMerge = onMerge,
            onDeleteOnly = onDeleteOnly,
        )
    }
}

/** The merge sheet's body, free of windows so it can be tested or previewed on its own. */
@Composable
fun MergeSheetContent(
    block: Block,
    previews: List<MergePreview>,
    tags: List<Tag>,
    zone: ZoneId,
    onMerge: (MergePreview) -> Unit,
    onDeleteOnly: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val tagsById = remember(tags) { tags.associateBy { it.id } }
    val blockLabel = tagsById[block.start.tagId]?.name ?: stringResource(R.string.unlabeled)
    val blockRange = formatBlockRange(block, zone)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.merge_title, blockRange),
            style = type.titleMedium.tabular,
            color = scheme.onSurface,
        )
        Text(
            blockLabel,
            style = type.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        if (previews.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onDeleteOnly),
                shape = RoundedCornerShape(16.dp),
                color = scheme.errorContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.45f)),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(20.dp), tint = scheme.error)
                    Text(stringResource(R.string.delete_block), style = type.labelLarge, color = scheme.error)
                }
            }
        } else {
            val prevBlock = previews.firstOrNull { it.direction == MergeDirection.INTO_PREVIOUS }?.survivorBefore
            val nextBlock = previews.firstOrNull { it.direction == MergeDirection.INTO_NEXT }?.survivorBefore
            previews.forEach { preview ->
                MergeOptionCard(
                    preview = preview,
                    block = block,
                    prevBlock = prevBlock,
                    nextBlock = nextBlock,
                    tagsById = tagsById,
                    tag = tagsById[preview.survivorBefore.start.tagId],
                    zone = zone,
                    onClick = { onMerge(preview) },
                )
            }
        }
    }
}

@Composable
private fun MergeOptionCard(
    preview: MergePreview,
    block: Block,
    prevBlock: Block?,
    nextBlock: Block?,
    tagsById: Map<String, Tag>,
    tag: Tag?,
    zone: ZoneId,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val tones = tag?.let { tagTones(it.color) }
    val survivorColor = tones?.rail ?: scheme.outlineVariant
    val directionLabel = stringResource(
        when (preview.direction) {
            MergeDirection.INTO_PREVIOUS -> R.string.merge_into_previous
            MergeDirection.INTO_NEXT -> R.string.merge_into_next
        },
    )
    val directionIcon = when (preview.direction) {
        MergeDirection.INTO_PREVIOUS -> Icons.Filled.KeyboardArrowUp
        MergeDirection.INTO_NEXT -> Icons.Filled.KeyboardArrowDown
    }
    val tagName = tag?.name ?: stringResource(R.string.unlabeled)
    val beforeRange = formatBlockRange(preview.survivorBefore, zone)
    val afterRange = formatBlockRange(preview.survivorAfter, zone)
    val slice = remember(prevBlock, block, nextBlock) { listOfNotNull(prevBlock, block, nextBlock) }

    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(directionIcon, null, Modifier.size(20.dp), tint = scheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(directionLabel, style = type.labelLarge, color = scheme.onSurface)
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(survivorColor),
                    )
                    Text(
                        tagName,
                        style = type.bodyMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MiniMergeDiff(
                    slice = slice,
                    targetId = block.start.id,
                    survivorId = preview.survivorBefore.start.id,
                    survivorColor = survivorColor,
                    tagsById = tagsById,
                )
                Text(
                    "$beforeRange → $afterRange",
                    style = type.bodySmall.tabular,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Mini before → after horizontal bar previewing which neighbour absorbs [targetId]. */
@Composable
private fun MiniMergeDiff(
    slice: List<Block>,
    targetId: String,
    survivorId: String,
    survivorColor: Color,
    tagsById: Map<String, Tag>,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val weights = remember(slice) {
        val raw = slice.map { maxOf(it.durationMs, 60_000L).toFloat() }
        val total = raw.sum().coerceAtLeast(1f)
        raw.map { maxOf(0.18f, it / total) }
    }
    val segShape = RoundedCornerShape(4.dp)

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Before bar
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.merge_before), style = type.labelSmall, color = scheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(6.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                slice.forEachIndexed { idx, b ->
                    val segColor = tagsById[b.start.tagId]?.let { tagTones(it.color).rail } ?: scheme.outlineVariant
                    val isTarget = b.start.id == targetId
                    Box(
                        Modifier
                            .weight(weights[idx])
                            .height(16.dp)
                            .clip(segShape)
                            .background(segColor.copy(alpha = if (isTarget) 0.95f else 0.72f))
                            .then(
                                if (isTarget) Modifier.border(1.5.dp, scheme.onSurface.copy(alpha = 0.55f), segShape)
                                else Modifier,
                            ),
                    )
                }
            }
        }
        Text(
            "→",
            style = type.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp),
        )
        // After bar
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.merge_after), style = type.labelSmall, color = scheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(6.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                slice.forEachIndexed { idx, b ->
                    when (b.start.id) {
                        targetId -> {
                            Box(
                                Modifier
                                    .weight(weights[idx])
                                    .height(16.dp)
                                    .clip(segShape)
                                    .background(survivorColor)
                                    .drawWithContent {
                                        drawContent()
                                        val stripe = 6.dp.toPx()
                                        val strokeWidth = 2.5.dp.toPx()
                                        var x = -size.height
                                        while (x < size.width + size.height) {
                                            drawLine(
                                                color = Color.White.copy(alpha = 0.62f),
                                                start = Offset(x, size.height),
                                                end = Offset(x + size.height, 0f),
                                                strokeWidth = strokeWidth,
                                            )
                                            x += stripe
                                        }
                                    }
                                    .border(2.dp, survivorColor, segShape),
                            )
                        }
                        survivorId -> {
                            Box(
                                Modifier
                                    .weight(weights[idx])
                                    .height(16.dp)
                                    .clip(segShape)
                                    .background(survivorColor),
                            )
                        }
                        else -> {
                            val segColor = tagsById[b.start.tagId]?.let { tagTones(it.color).rail } ?: scheme.outlineVariant
                            Box(
                                Modifier
                                    .weight(weights[idx])
                                    .height(16.dp)
                                    .clip(segShape)
                                    .background(segColor.copy(alpha = 0.4f)),
                            )
                        }
                    }
                }
            }
        }
    }
}
