package io.github.nainiglesias.notes.data

import io.github.nainiglesias.notes.sync.writeAtomically
import java.io.File

/**
 * The notes on the phone: the same folder as ~/notas on the laptop (notes.nvim), so the names and
 * rules are the same as in notes.nvim's store.lua.
 *   [[Ideas Symfony]]  -> <dir>/Ideas Symfony.md
 *   [[proyectos/web]]  -> <dir>/proyectos/web.md
 */
class Notes(val dir: File) {

    fun path(name: String) = File(dir, clean(name) + ".md")

    fun exists(name: String) = path(name).isFile

    fun read(name: String): String? = path(name).takeIf { it.isFile }?.readText()

    fun write(name: String, text: String) = writeAtomically(path(name), text.encodeToByteArray())

    /** Every note, sorted by name, without hidden files. */
    fun list(): List<String> =
        dir.walkTopDown()
            .onEnter { it == dir || !it.name.startsWith(".") }
            .filter { it.isFile && it.name.endsWith(".md") && !it.name.startsWith(".") }
            .map { it.relativeTo(dir).invariantSeparatorsPath.removeSuffix(".md") }
            .sortedBy { it.lowercase() }
            .toList()

    /** A new note's first text, as notes.nvim's template: its title. */
    fun template(name: String) = "# ${name.substringAfterLast('/')}\n\n"

    /**
     * Save a note that didn't exist yet, and link it from the index ("- [[name]]" at the end of its
     * "## Notas" section, or at the end), as notes.nvim does, so it can be found later.
     */
    fun create(name: String, text: String) {
        write(name, text)
        if (clean(name) != INDEX) linkFromIndex(clean(name))
    }

    /**
     * Delete a note, its folder if that leaves it empty, and the index lines that only link it
     * ("- [[name]]"), as notes.nvim's delete. Pictures stay: other notes may show them.
     */
    fun delete(name: String) {
        val clean = clean(name)
        if (clean == INDEX) return
        val file = path(clean)
        file.delete()
        var d = file.parentFile
        while (d != null && d != dir && d.list()?.isEmpty() == true) {
            d.delete()
            d = d.parentFile
        }
        unlinkFromIndex(clean)
    }

    private fun unlinkFromIndex(name: String) {
        val index = read(INDEX) ?: return
        val lines = index.split("\n")
        val kept = lines.filterNot { line ->
            val l = wikiLinks(line).singleOrNull()
            l != null && clean(l.target) == name &&
                line.substring(0, l.range.first).trim().let { it.isEmpty() || it == "-" || it == "*" } &&
                line.substring(l.range.last + 1).isBlank()
        }
        if (kept.size != lines.size) write(INDEX, kept.joinToString("\n"))
    }

    fun linkFromIndex(name: String) {
        val index = read(INDEX) ?: return
        val lines = index.split("\n").toMutableList()
        if (lines.any { line -> wikiLinks(line).any { clean(it.target) == name } }) return
        var at = lines.size
        val section = lines.indexOfFirst { it.trim().matches(Regex("##\\s+Notas")) }
        if (section >= 0) {
            at = section + 1
            for (j in section + 1 until lines.size) {
                if (lines[j].startsWith("#")) break
                if (lines[j].isNotBlank()) at = j + 1
            }
        }
        while (at > 0 && lines[at - 1].isBlank()) at--
        lines.add(at, "- [[$name]]")
        write(INDEX, lines.joinToString("\n"))
    }

    companion object {
        const val INDEX = "index"

        /**
         * A name as a file can have it: no characters that files can't have, no ".md", no slashes at
         * the ends, and no way out of the folder (store.lua's clean).
         */
        fun clean(name: String): String {
            val s = name.trim().removeSuffix(".md").replace(Regex("[\\\\:*?\"<>|]"), "")
            return s.split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }
                .joinToString("/")
        }
    }
}

/** A [[note]] or [[note|text shown]] link, at [range] of its line. */
data class WikiLink(val target: String, val text: String, val range: IntRange)

private val WIKI = Regex("\\[\\[(.*?)]]")

fun wikiLinks(line: String): List<WikiLink> = WIKI.findAll(line).mapNotNull { m ->
    val inner = m.groupValues[1]
    val target = inner.substringBefore('|').trim()
    if (target.isEmpty()) null
    else WikiLink(target, inner.substringAfter('|', target).trim().ifEmpty { target }, m.range)
}.toList()
