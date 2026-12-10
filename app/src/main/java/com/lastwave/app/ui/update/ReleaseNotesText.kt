package com.lastwave.app.ui.update

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/** One rendered line of release notes; the dialog lays each out on its own. */
internal sealed interface NoteBlock {
    data class Heading(val text: AnnotatedString, val level: Int) : NoteBlock
    /** Its own block so wrapped lines hang under the text, not under the bullet. */
    data class Bullet(val text: AnnotatedString, val depth: Int) : NoteBlock
    data class Paragraph(val text: AnnotatedString) : NoteBlock
    data object Rule : NoteBlock
    data object Gap : NoteBlock
}

/**
 * GitHub release notes (Markdown) as blocks for the update dialog.
 *
 * Covers what release bodies actually use: `#` headings, `-`/`*`/`+` bullets
 * (nested by indent), `**bold**`, `` `code` ``, `[links](url)` (tappable) and
 * horizontal rules. Images are dropped; anything else stays as plain text, so
 * an unknown construct degrades to readable words rather than disappearing.
 */
internal fun releaseNotesBlocks(markdown: String, linkColor: Color = Color.Unspecified): List<NoteBlock> {
    val blocks = mutableListOf<NoteBlock>()
    for (raw in markdown.replace("\r\n", "\n").lines()) {
        val line = raw.trimEnd()
        val trimmed = line.trimStart()
        val block = when {
            trimmed.isEmpty() -> NoteBlock.Gap
            HORIZONTAL_RULE.matches(trimmed) -> NoteBlock.Rule
            HEADING.containsMatchIn(trimmed) -> {
                val level = trimmed.takeWhile { it == '#' }.length
                NoteBlock.Heading(inline(trimmed.drop(level).trim(), linkColor), level)
            }
            BULLET.containsMatchIn(trimmed) ->
                NoteBlock.Bullet(inline(trimmed.drop(2).trim(), linkColor), ((line.length - trimmed.length) / 2).coerceAtMost(3))
            else -> NoteBlock.Paragraph(inline(trimmed, linkColor))
        }
        // An image-only line leaves nothing to show.
        if (block is NoteBlock.Paragraph && block.text.isBlank()) continue
        // One gap between sections, none at the edges.
        if (block == NoteBlock.Gap && (blocks.isEmpty() || blocks.last() == NoteBlock.Gap)) continue
        blocks += block
    }
    if (blocks.lastOrNull() == NoteBlock.Gap) blocks.removeAt(blocks.lastIndex)
    return blocks
}

private fun inline(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE.findAll(text)) {
        append(text.substring(cursor, match.range.first))
        val (bold, boldAlt, code, label, url) = match.destructured
        when {
            match.value.startsWith("!") -> Unit
            bold.isNotEmpty() || boldAlt.isNotEmpty() ->
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold.ifEmpty { boldAlt }) }
            code.isNotEmpty() ->
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            label.isNotEmpty() ->
                withLink(
                    LinkAnnotation.Url(
                        url,
                        TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    ),
                ) { append(label) }
            else -> append(match.value)
        }
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}

// "#123 fixed" is an issue reference, not a heading: Markdown needs the space.
private val HEADING = Regex("""^#{1,6}\s""")
private val BULLET = Regex("""^[-*+]\s""")
private val HORIZONTAL_RULE = Regex("""^([-*_])\1{2,}$""")
private val INLINE = Regex("""!\[[^\]]*]\([^)]*\)|\*\*(.+?)\*\*|__(.+?)__|`([^`]+)`|\[([^\]]+)]\(([^)\s]+)\)""")
