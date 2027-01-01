package dev.timetracker.phone.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.timetracker.core.Block
import dev.timetracker.core.LabelSuggestions
import dev.timetracker.core.Tag
import dev.timetracker.core.activeLabelQuery
import dev.timetracker.core.applyLabelSuggestion
import dev.timetracker.core.applyPreviousLabels
import dev.timetracker.core.formatDuration
import dev.timetracker.core.formatTime
import dev.timetracker.core.orderTagsFor
import dev.timetracker.core.suggestLabelsFor
import dev.timetracker.phone.R
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/** A pending time edit: the picker opens on [at]; [onPick] gets the picked hour and minute. */
private class TimeEdit(val at: Long, val onPick: (hour: Int, minute: Int) -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabelSheet(block: Block, vm: LabelSheetViewModel, zone: ZoneId, onDeleteStart: (Block) -> Unit, onDismiss: () -> Unit) {
    val allTags by vm.tags.collectAsStateWithLifecycle()
    val points by vm.points.collectAsStateWithLifecycle()
    // Tags usual at this block's time of day first; see orderTagsFor.
    val tags = remember(allTags, points, block.start.id, zone) { orderTagsFor(block, allTags, points, zone) }
    val scope = rememberCoroutineScope()
    var noteField by remember(block.start.id) {
        val initial = block.start.note ?: ""
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    var edit by remember { mutableStateOf<TimeEdit?>(null) }
    var newTagOpen by remember { mutableStateOf(false) }
    var outOfRange by remember { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.moveRejected.collect { outOfRange = true } }

    val activeQuery = activeLabelQuery(noteField.text, noteField.selection.end)
    val suggestions = remember(points, block.start.id, block.start.tagId, zone, activeQuery?.second) {
        suggestLabelsFor(block, points, zone, query = activeQuery?.second)
    }

    fun saveNote() {
        if (noteField.text.trim() != (block.start.note ?: "")) vm.setNote(block, noteField.text)
    }
    fun close() {
        saveNote()
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = ::close,
        shape = LocalAppTheme.current.radii.sheet.let { RoundedCornerShape(topStart = it, topEnd = it) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        LabelSheetContent(
            block, tags, zone, noteField.text, outOfRange,
            onNoteChange = { noteField = noteField.copy(text = it) },
            onNoteBlur = ::saveNote,
            onEditStart = { edit = TimeEdit(block.start.at, { h, m -> vm.moveStart(block, h, m, zone) }) },
            onEditEnd = { edit = TimeEdit(block.endAt, { h, m -> vm.moveEnd(block, h, m, zone) }) },
            onTag = {
                vm.toggleTag(block, it.id)
                if (noteField.text.isBlank()) close()
            },
            onNewTag = { newTagOpen = true },
            onInsert = {
                scope.launch {
                    val created = vm.insertMidpoint(block)
                    // The sheet stays open on the first half, so a rejected time can be reported.
                    edit = TimeEdit(created.at) { h, m -> vm.moveStart(block.copy(start = created), h, m, zone) }
                }
            },
            onDelete = { onDeleteStart(block) },
            onNudgeStart = { delta -> vm.nudgeStart(block.start.id, delta) },
            onNudgeEnd = { delta -> block.end?.let { vm.nudgeEnd(it.id, delta) } },
            suggestions = suggestions,
            activeQuery = activeQuery?.second,
            noteSelection = noteField.selection,
            onNoteSelectionChange = { noteField = noteField.copy(selection = it) },
            onApplyPrevious = {
                val updated = applyPreviousLabels(noteField.text, suggestions.previousLabels)
                noteField = TextFieldValue(updated, TextRange(updated.length))
            },
            onApplyLabel = { label ->
                val (updated, newCursor) = applyLabelSuggestion(noteField.text, noteField.selection.end, label)
                noteField = TextFieldValue(updated, TextRange(newCursor))
            },
        )
    }

    edit?.let { e ->
        TimePickerDialog(
            initialAt = e.at,
            zone = zone,
            onConfirm = { h, m -> outOfRange = false; e.onPick(h, m); edit = null },
            onDismiss = { edit = null },
        )
    }
    if (newTagOpen) {
        NewTagDialog(onCreate = { vm.createAndApply(block, it) }, onCreated = ::close, onDismiss = { newTagOpen = false })
    }
}

/** The sheet's body, free of view models and windows so it can be rendered on its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelSheetContent(
    block: Block,
    tags: List<Tag>,
    zone: ZoneId,
    note: String,
    outOfRange: Boolean,
    onNoteChange: (String) -> Unit,
    onNoteBlur: () -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
    onTag: (Tag) -> Unit,
    onNewTag: () -> Unit,
    onInsert: () -> Unit,
    onDelete: () -> Unit,
    onNudgeStart: (Long) -> Unit = {},
    onNudgeEnd: (Long) -> Unit = {},
    suggestions: LabelSuggestions = LabelSuggestions(emptyList(), emptyList()),
    activeQuery: String? = null,
    noteSelection: TextRange = TextRange(note.length),
    onNoteSelectionChange: (TextRange) -> Unit = {},
    onApplyPrevious: () -> Unit = {},
    onApplyLabel: (String) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val locale = appLocale()
    val startDate = Instant.ofEpochMilli(block.start.at).atZone(zone).toLocalDate()
    val endDate = Instant.ofEpochMilli(block.endAt).atZone(zone).toLocalDate()
    val spansDays = startDate != endDate
    val startDateLabel = if (spansDays) formatShortDate(block.start.at, zone, locale) else null
    val endDateLabel = if (spansDays) formatShortDate(block.endAt, zone, locale) else null
    val tileHeight = if (spansDays) 78.dp else 68.dp
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp),
    ) {
        Text(stringResource(R.string.label_block).uppercase(), style = type.labelSmall, color = scheme.onSurfaceVariant)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoundaryColumn(formatTime(block.start.at, zone), startDateLabel, tileHeight, onEditStart, onNudgeStart, Modifier.weight(1f))
            Box(Modifier.height(tileHeight), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = scheme.onSurfaceVariant)
            }
            if (block.end == null) BoundaryColumn(stringResource(R.string.now), endDateLabel, tileHeight, onClick = null, onNudge = null, Modifier.weight(1f))
            else BoundaryColumn(formatTime(block.endAt, zone), endDateLabel, tileHeight, onEditEnd, onNudgeEnd, Modifier.weight(1f))
        }
        if (outOfRange) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = scheme.error)
                Text(stringResource(R.string.move_out_of_range), style = type.labelMedium, color = scheme.error)
            }
        }
        // "1h 47m · tap a time to change it" with the duration emphasised.
        val duration = formatDuration(block.durationMs, appLocale())
        val hint = stringResource(R.string.tap_to_change, duration)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = scheme.onSurface, fontWeight = type.labelLarge.fontWeight)) { append(duration) }
                append(hint.removePrefix(duration))
            },
            Modifier.padding(top = 10.dp, start = 2.dp),
            style = type.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 10.dp, start = 2.dp, end = 2.dp)) {
            Text(stringResource(R.string.tags_label), Modifier.weight(1f), style = type.labelMedium, color = scheme.onSurfaceVariant)
            Text(stringResource(R.string.usual_at_this_time_first), style = type.bodySmall, color = scheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { tag -> TagChip(tag, selected = tag.id == block.start.tagId) { onTag(tag) } }
            Row(
                Modifier.height(44.dp).clip(ChipShape).border(1.5.dp, scheme.outlineVariant, ChipShape)
                    .clickable(onClick = onNewTag).padding(start = 10.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Add, null, Modifier.size(20.dp), tint = scheme.primary)
                Text(stringResource(R.string.new_tag), style = type.labelLarge, color = scheme.primary)
            }
        }
        val showSuggestions = (activeQuery == null && suggestions.previousLabels.isNotEmpty()) || suggestions.labels.isNotEmpty()
        if (showSuggestions) {
            LazyRow(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (activeQuery == null && suggestions.previousLabels.isNotEmpty()) {
                    item(key = "prev") {
                        LabelSuggestionChip(
                            text = stringResource(R.string.same_as_previous, suggestions.previousLabels.joinToString(" ")),
                            highlighted = true,
                            onClick = onApplyPrevious,
                        )
                    }
                }
                items(suggestions.labels, key = { it.lowercase() }) { label ->
                    LabelSuggestionChip(text = label, highlighted = false, onClick = { onApplyLabel(label) })
                }
            }
        }
        val highlight = remember(scheme.primary, scheme.primaryContainer) {
            RemarkHighlightTransformation(scheme.primary, scheme.primaryContainer)
        }
        OutlinedTextField(
            value = TextFieldValue(note, noteSelection),
            onValueChange = { updated ->
                if (updated.text != note) onNoteChange(updated.text)
                if (updated.selection != noteSelection) onNoteSelectionChange(updated.selection)
            },
            Modifier.fillMaxWidth().padding(top = if (showSuggestions) 10.dp else 18.dp)
                .onFocusChanged { if (!it.isFocused) onNoteBlur() },
            placeholder = { Text(stringResource(R.string.remark_hint)) },
            singleLine = false,
            minLines = 2,
            maxLines = 6,
            visualTransformation = highlight,
            shape = RoundedCornerShape(16.dp),
        )
        Button(
            onClick = onInsert,
            Modifier.fillMaxWidth().padding(top = 18.dp).height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer),
        ) {
            Icon(Icons.Filled.Add, null, Modifier.size(20.dp))
            Text(stringResource(R.string.insert_point), Modifier.padding(start = 8.dp), style = type.labelLarge)
        }
        OutlinedButton(
            onClick = onDelete,
            Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp),
            border = BorderStroke(1.5.dp, scheme.error.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
        ) {
            Icon(Icons.Outlined.Delete, null, Modifier.size(20.dp))
            Text(stringResource(R.string.delete_start), Modifier.padding(start = 8.dp), style = type.labelLarge)
        }
    }
}

private val ChipShape: RoundedCornerShape @Composable get() = RoundedCornerShape(LocalAppTheme.current.radii.chip)

private const val StepMs = 5 * 60_000L

/** One boundary: its time tile and, when editable, a pair of ±5m stepping buttons underneath. */
@Composable
private fun BoundaryColumn(
    text: String,
    dateLabel: String?,
    tileHeight: Dp,
    onClick: (() -> Unit)?,
    onNudge: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        TimeTile(text, dateLabel, tileHeight, onClick)
        if (onNudge != null) {
            val label = formatDuration(StepMs, appLocale())
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepperButton("−$label", Modifier.weight(1f)) { onNudge(-StepMs) }
                StepperButton("+$label", Modifier.weight(1f)) { onNudge(StepMs) }
            }
        }
    }
}

@Composable
private fun StepperButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = ChipShape,
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge.tabular, maxLines = 1)
    }
}

/** A large tonal boundary-time button; [onClick] null shows a fixed value ("now"). */
@Composable
private fun TimeTile(text: String, dateLabel: String?, height: Dp, onClick: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(22.dp)).background(scheme.secondaryContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (dateLabel != null) {
                Text(dateLabel, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            Text(text, style = MaterialTheme.typography.headlineMedium.tabular, color = scheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun LabelSuggestionChip(text: String, highlighted: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val bg = if (highlighted) scheme.primaryContainer else scheme.surfaceContainerHigh
    val fg = if (highlighted) scheme.onPrimaryContainer else scheme.primary
    Box(
        Modifier.height(34.dp).clip(shape).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

@Composable
private fun TagChip(tag: Tag, selected: Boolean, onClick: () -> Unit) {
    val tones = tagTones(tag.color)
    Row(
        Modifier.height(44.dp).clip(ChipShape).background(tones.container)
            .then(if (selected) Modifier.border(2.dp, tones.onContainer, ChipShape) else Modifier)
            .clickable(onClick = onClick).padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (selected) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = tones.onContainer)
        else Box(Modifier.size(12.dp).clip(ChipShape).background(tones.rail))
        Text(tag.name, style = MaterialTheme.typography.labelLarge, color = tones.onContainer)
    }
}

@Composable
private fun NewTagDialog(onCreate: suspend (String) -> Boolean, onCreated: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var duplicate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { scope.launch { if (onCreate(name)) onCreated() else duplicate = true } },
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; duplicate = false },
                label = { Text(stringResource(R.string.tag_name)) },
                singleLine = true,
                isError = duplicate,
                supportingText = { if (duplicate) Text(stringResource(R.string.tag_exists)) },
            )
        },
    )
}
