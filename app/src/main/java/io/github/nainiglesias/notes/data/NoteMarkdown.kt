package io.github.nainiglesias.notes.data

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * A note made ready for the Markdown renderer, which knows nothing of notes.nvim:
 * - [[note]] and [[note|text]] become links "note:<name>", which the app opens itself;
 * - relative pictures (img/x.png) point to the file on the phone;
 * - <CR>, <leader> and other keys written in notes stay visible, instead of being read as HTML;
 * - two tables written one right after the other (no blank line between) stay two tables;
 * - a picture alone on its line is its own block, so it can fill the width.
 * Code (fenced blocks and `inline`) is left as it is.
 */
object NoteMarkdown {
    const val NOTE_SCHEME = "note:"

    private val FENCE = Regex("^\\s{0,3}(```|~~~)")
    private val IMAGE = Regex("!\\[([^\\]]*)]\\(([^)\\s]+)((?:\\s+\"[^\"]*\")?)\\)")
    private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

    // a tag the renderer may treat as HTML; anything else in <…> is text, such as <CR> or <C-o>
    private val NOT_HTML = Regex(
        "<(?!/?(?:a|abbr|b|br|code|del|details|div|em|hr|i|img|ins|kbd|mark|p|pre|s|small|span|strong|" +
            "sub|summary|sup|table|tbody|td|th|thead|tr|u)\\b|!--|(?:https?|mailto):)",
        RegexOption.IGNORE_CASE,
    )
    private val PICTURE_LINE = Regex("^\\s*(?:[-*+]\\s+)?!\\[[^\\]]*]\\([^)]+\\)\\s*$")
    private val TABLE_ROW = Regex("^\\s*\\|.*\\|\\s*$")
    private val TABLE_DELIMITER = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)*\\|?\\s*$")

    fun prepare(text: String, noteDir: File): String {
        var fence: String? = null
        val out = mutableListOf<String>()
        val lines = text.split("\n")
        for ((i, line) in lines.withIndex()) {
            val f = FENCE.find(line)?.groupValues?.get(1)
            when {
                fence != null -> { if (f == fence) fence = null; out += line }
                f != null -> { fence = f; out += line }
                else -> {
                    // "| a | b |" + "| --- | --- |" right below a table's rows: a second table, as
                    // it reads, not two more rows of the first one
                    if (TABLE_DELIMITER.matches(line) && i >= 2 && TABLE_ROW.matches(lines[i - 1]) &&
                        TABLE_ROW.matches(lines[i - 2]) && out.size >= 1
                    ) {
                        val header = out.removeAt(out.lastIndex)
                        out += header.takeWhile { it == ' ' || it == '\t' } // a blank line, in the same list item
                        out += header
                    }
                    val picture = PICTURE_LINE.matches(line) && !line.trimStart().let { it.startsWith("-") || it.startsWith("*") || it.startsWith("+") }
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    if (picture && out.isNotEmpty() && out.last().isNotBlank()) out += indent
                    out += outsideCode(line) { rewrite(it, noteDir) }
                    if (picture && i + 1 < lines.size && lines[i + 1].isNotBlank()) out += indent
                }
            }
        }
        return out.joinToString("\n")
    }

    fun noteUri(name: String) = NOTE_SCHEME + URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    fun noteFromUri(uri: String) = URLDecoder.decode(uri.removePrefix(NOTE_SCHEME).replace("+", "%2B"), "UTF-8")

    private fun rewrite(part: String, noteDir: File): String {
        var s = NOT_HTML.replace(part, "\\\\<")
        // [[a|b]] -> [b](note:a)
        val links = wikiLinks(s)
        for (l in links.asReversed()) {
            val label = l.text.replace("[", "\\[").replace("]", "\\]")
            s = s.replaceRange(l.range, "[$label](${noteUri(l.target)})")
        }
        // ![x](img/a.png) -> ![x](file:///…/img/a.png)
        s = IMAGE.replace(s) { m ->
            val (alt, src, title) = m.destructured
            if (SCHEME.containsMatchIn(src) || src.startsWith("/")) m.value
            else {
                val file = File(noteDir, decode(src)).normalize()
                "![$alt](file://${file.toURI().rawPath}$title)"
            }
        }
        return s
    }

    /** Apply [f] to the parts of [line] outside `code spans`. */
    private fun outsideCode(line: String, f: (String) -> String): String {
        if ('`' !in line) return f(line)
        val out = StringBuilder()
        var i = 0
        while (i < line.length) {
            val tick = line.indexOf('`', i)
            if (tick < 0) { out.append(f(line.substring(i))); break }
            out.append(f(line.substring(i, tick)))
            var n = 0
            while (tick + n < line.length && line[tick + n] == '`') n++
            val fence = "`".repeat(n)
            val close = line.indexOf(fence, tick + n)
            if (close < 0) { out.append(line.substring(tick)); break }
            out.append(line, tick, close + n)
            i = close + n
        }
        return out.toString()
    }

    private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
}

/**
 * Anchors, as notes.nvim's images.lua: "[text](#a-title)" goes to the heading "A title" (or to an
 * <a id="…">). Lowercase, punctuation out except - and _, spaces to dashes.
 */
object Anchors {
    private val PUNCT = Regex("[!\"#$%&'()*+,./:;<=>?@\\[\\\\\\]^`{|}~]")
    private val HEADING = Regex("^#{1,6}\\s+(.*?)\\s*#*\\s*$")
    private val ID = Regex("<a\\s[^>]*(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']")

    fun slug(title: String): String =
        title.lowercase().replace(PUNCT, "").trim().replace(Regex("\\s+"), "-")

    /** The slugs a block of Markdown answers to: its heading, and any <a id> in it. */
    fun of(block: String): List<String> {
        val out = mutableListOf<String>()
        val first = block.trimStart().lineSequence().firstOrNull().orEmpty()
        HEADING.find(first)?.let { out += slug(it.groupValues[1]) }
        ID.findAll(block).forEach { out += slug(it.groupValues[1]) }
        return out
    }

    fun target(href: String): String = slug(runCatching { URLDecoder.decode(href.removePrefix("#"), "UTF-8") }
        .getOrDefault(href.removePrefix("#")))
}
