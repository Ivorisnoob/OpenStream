package com.ivor.openstream.presentation.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {

    @Test
    fun `takes a full release apart`() {
        val notes = parseReleaseNotes(
            """
            ![OpenStream](https://raw.githubusercontent.com/a/b/cover.png)

            # OpenStream 2.3

            A new Settings.

            ## Highlights

            - **New Settings.** A short list.
            - **Upcoming.** A calendar.

            ## What's new

            ### Player
            - Redesigned **touch** controls
            - Gestures
            """.trimIndent()
        )
        assertEquals("https://raw.githubusercontent.com/a/b/cover.png", notes.cover)
        assertEquals(listOf(NoteLine("A new Settings.")), notes.intro)
        // "What's new" has nothing of its own under it, so it is not a chapter.
        assertEquals(listOf("Highlights", "Player"), notes.chapters.map { it.title })
        assertTrue(notes.chapters[0].isHighlights)
        assertEquals(NoteLine("A short list.", isPoint = true, name = "New Settings"), notes.chapters[0].lines[0])
        assertFalse(notes.chapters[1].isHighlights)
        assertEquals("Redesigned **touch** controls", notes.chapters[1].lines[0].text)
    }

    @Test
    fun `wrapped lines stay together and rules are dropped`() {
        val notes = parseReleaseNotes("- one\n  goes on\n- two\n\n---\nafter\n1. first")
        assertEquals(listOf("one goes on", "two", "after", "first"), notes.intro.map { it.text })
        assertEquals(listOf(true, true, false, true), notes.intro.map { it.isPoint })
    }

    @Test
    fun `plain text and empty notes are fine`() {
        assertEquals("Fixes.", parseReleaseNotes("Fixes.\r\n").intro.single().text)
        val none = parseReleaseNotes("")
        assertNull(none.cover)
        assertTrue(none.intro.isEmpty() && none.chapters.isEmpty())
    }
}
