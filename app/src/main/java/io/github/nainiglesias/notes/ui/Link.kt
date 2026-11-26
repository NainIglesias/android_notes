package io.github.nainiglesias.notes.ui

import io.github.nainiglesias.notes.data.NoteMarkdown
import io.github.nainiglesias.notes.data.Notes
import java.net.URLDecoder

/** Where a tapped link in a note goes. */
sealed interface Link {
    data class Note(val name: String, val anchor: String? = null) : Link
    data class Anchor(val anchor: String) : Link
    data class Web(val url: String) : Link
    data class Unknown(val href: String) : Link

    companion object {
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

        /** [href] as the renderer gives it, from the note [from] (for relative links). */
        fun of(href: String, from: String): Link {
            val link = href.trim()
            if (link.startsWith(NoteMarkdown.NOTE_SCHEME)) return Note(NoteMarkdown.noteFromUri(link))
            if (link.startsWith("#")) return Anchor(link)
            if (SCHEME.containsMatchIn(link)) return Web(link)
            // a relative Markdown link to another note: [web](proyectos/web.md#setup)
            val path = decode(link.substringBefore('#'))
            val anchor = link.substringAfter('#', "").ifEmpty { null }?.let { "#$it" }
            if (!path.endsWith(".md")) return Unknown(link)
            val dir = from.substringBeforeLast('/', "")
            val name = if (path.startsWith("/")) path else if (dir.isEmpty()) path else "$dir/$path"
            return Note(normalize(name), anchor)
        }

        /** "a/b/../c" -> "a/c", without leaving the notes folder */
        private fun normalize(path: String): String {
            val parts = ArrayDeque<String>()
            for (p in path.split('/')) when (p) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(p)
            }
            return Notes.clean(parts.joinToString("/"))
        }

        private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}
