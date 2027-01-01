package dev.timetracker.phone.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import dev.timetracker.core.parseRemark

private val CollapseNewlines = Regex("\\s*\\n+\\s*")

/** Returns [text] with every inline `#label` highlighted using [accent] text and [chipBg] background. */
fun highlightRemark(text: String, accent: Color, chipBg: Color): AnnotatedString {
    val spans = parseRemark(text).spans
    if (spans.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val style = SpanStyle(color = accent, background = chipBg, fontWeight = FontWeight.SemiBold)
        for (span in spans) {
            addStyle(style, span.range.first, span.range.last + 1)
        }
    }
}

/** Highlights inline `#label` tokens inside text fields without altering character offsets. */
class RemarkHighlightTransformation(
    private val accent: Color,
    private val chipBg: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(highlightRemark(text.text, accent, chipBg), OffsetMapping.Identity)
}

/** Renders up to two lines of a block's freestyle remark with inline `#label` highlighting; emits nothing when blank. */
@Composable
fun RemarkPreview(note: String?, ink: Color, modifier: Modifier = Modifier) {
    if (note.isNullOrBlank()) return
    val normalized = note.trim().replace(CollapseNewlines, " ")
    val annotated = highlightRemark(normalized, accent = ink, chipBg = ink.copy(alpha = 0.14f))
    Text(
        annotated,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = ink.copy(alpha = 0.86f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
