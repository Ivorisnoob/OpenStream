package com.ivor.openstream.presentation.update

/** A release's notes, taken apart so they can be shown as more than a wall of text. */
internal class ReleaseNotes(
    /** The picture at the top, if there is one. */
    val cover: String?,
    /** What is said before the first heading. */
    val intro: List<NoteLine>,
    val chapters: List<NoteChapter>
)

internal data class NoteChapter(val title: String, val lines: List<NoteLine>) {
    /** A list where every point has a name of its own: the big things, worth a card each. */
    val isHighlights: Boolean get() = lines.size > 1 && lines.all { it.name != null }
}

/** @param name what a point calls itself, when it starts with that in bold. */
internal data class NoteLine(val text: String, val isPoint: Boolean = false, val name: String? = null)

private val Picture = Regex("""!\[[^]]*]\(([^)\s]+)[^)]*\)""")
private val Heading = Regex("""^(#{1,6})\s+(.+?)\s*#*$""")
private val Point = Regex("""^\s*(?:[-*+]|\d+[.)])\s+(.+)$""")
private val Named = Regex("""^\*\*(.+?)\*\*[\s:–-]*(.+)$""")
private val Rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")

/**
 * Reads the Markdown GitHub release notes are written in. The title is dropped, as the page already
 * says which version this is, and so is a heading with nothing under it.
 */
internal fun parseReleaseNotes(markdown: String): ReleaseNotes {
    val cover = Picture.find(markdown)?.groupValues?.get(1)
    val intro = mutableListOf<NoteLine>()
    val chapters = mutableListOf<Pair<String, MutableList<NoteLine>>>()
    // Whether the next plain line carries on the one before, as wrapped text does.
    var open = false
    markdown.replace(Regex("(?s)<!--.*?-->"), "").replace(Picture, "").lines().forEach { raw ->
        val line = raw.trimEnd()
        val lines = chapters.lastOrNull()?.second ?: intro
        val heading = Heading.find(line)
        val point = Point.find(line)?.groupValues?.get(1)
        when {
            line.isBlank() || Rule.matches(line) -> open = false
            heading != null -> {
                open = false
                if (heading.groupValues[1].length > 1) chapters += heading.groupValues[2] to mutableListOf()
            }
            point != null -> {
                val named = Named.find(point)
                lines += NoteLine(
                    text = named?.groupValues?.get(2) ?: point,
                    isPoint = true,
                    name = named?.groupValues?.get(1)?.trimEnd('.', ':')
                )
                open = true
            }
            open -> lines += lines.removeAt(lines.lastIndex).let { it.copy(text = "${it.text} ${line.trim()}") }
            else -> {
                lines += NoteLine(line.trim())
                open = true
            }
        }
    }
    return ReleaseNotes(cover, intro, chapters.filter { it.second.isNotEmpty() }.map { NoteChapter(it.first, it.second) })
}
