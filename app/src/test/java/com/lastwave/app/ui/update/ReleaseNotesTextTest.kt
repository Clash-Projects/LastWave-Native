package com.lastwave.app.ui.update

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTextTest {

    /** Blocks as plain strings, so each case reads like the dialog does. */
    private fun render(markdown: String): List<String> = releaseNotesBlocks(markdown).map { block ->
        when (block) {
            is NoteBlock.Heading -> "H${block.level} ${block.text}"
            is NoteBlock.Bullet -> "${"  ".repeat(block.depth)}• ${block.text}"
            is NoteBlock.Paragraph -> block.text.text
            NoteBlock.Rule -> "---"
            NoteBlock.Gap -> ""
        }
    }

    @Test
    fun `renders headings bullets and inline markup as readable blocks`() {
        val notes = """

            ## What's new
            - **Bold** change with `code`
              - nested [link](https://example.test/x)
            ![shot](https://example.test/shot.png)


            ---
            Plain line
        """.trimIndent()

        assertEquals(
            listOf(
                "H2 What's new",
                "• Bold change with code",
                "  • nested link",
                "",
                "---",
                "Plain line",
            ),
            render(notes),
        )
    }

    @Test
    fun `unknown markup stays as text`() {
        assertEquals(listOf("a *b* c"), render("a *b* c"))
    }

    @Test
    fun `an issue reference is not a heading`() {
        assertEquals(listOf("#123 fixed playback"), render("#123 fixed playback"))
    }

    @Test
    fun `empty or blank notes give no blocks`() {
        assertEquals(emptyList<String>(), render("\n\n  \n"))
    }
}
