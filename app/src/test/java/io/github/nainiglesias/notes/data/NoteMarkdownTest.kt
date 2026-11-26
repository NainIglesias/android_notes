package io.github.nainiglesias.notes.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class NoteMarkdownTest {
    private val dir = File("/data/notes")

    @Test fun wikiLinksBecomeNoteLinks() {
        assertEquals(
            "- [web](note:proyectos%2Fweb) and [Ideas Symfony](note:Ideas%20Symfony)",
            NoteMarkdown.prepare("- [[proyectos/web|web]] and [[Ideas Symfony]]", dir),
        )
        assertEquals("Ideas Symfony", NoteMarkdown.noteFromUri("note:Ideas%20Symfony"))
        assertEquals("proyectos/web", NoteMarkdown.noteFromUri("note:proyectos%2Fweb"))
    }

    @Test fun codeIsLeftAlone() {
        val text = "a `[[x]]` b [[y]]\n```\n[[z]] ![](img/a.png)\n```\n[[w]]"
        assertEquals(
            "a `[[x]]` b [y](note:y)\n```\n[[z]] ![](img/a.png)\n```\n[w](note:w)",
            NoteMarkdown.prepare(text, dir),
        )
    }

    @Test fun relativePicturesPointToTheFile() {
        assertEquals(
            "![g with a house](file:///data/notes/img/a%20b.png)",
            NoteMarkdown.prepare("![g with a house](img/a%20b.png)", dir),
        )
        assertEquals("![](https://x.org/a.png)", NoteMarkdown.prepare("![](https://x.org/a.png)", dir))
    }

    @Test fun keysStayVisibleButHtmlStaysHtml() {
        assertEquals("press \\<CR> or \\<leader>w <a id=\"x\"></a> <br> <https://x.org>",
            NoteMarkdown.prepare("press <CR> or <leader>w <a id=\"x\"></a> <br> <https://x.org>", dir))
        assertEquals("`<CR>`", NoteMarkdown.prepare("`<CR>`", dir))
    }

    @Test fun gluedTablesStayTwo() {
        val text = "    | a | b |\n    | --- | --- |\n    | 1 | 2 |\n    | c | d |\n    | --- | --- |\n    | 3 | 4 |"
        assertEquals(
            "    | a | b |\n    | --- | --- |\n    | 1 | 2 |\n    \n    | c | d |\n    | --- | --- |\n    | 3 | 4 |",
            NoteMarkdown.prepare(text, dir),
        )
        // a single table is left alone
        val one = "| a |\n| --- |\n| 1 |"
        assertEquals(one, NoteMarkdown.prepare(one, dir))
    }

    @Test fun aPictureAloneOnItsLineIsItsOwnBlock() {
        assertEquals(
            "Explanation\n\n![g](file:///data/notes/img/a.png)\n\nafter",
            NoteMarkdown.prepare("Explanation\n![g](img/a.png)\nafter", dir),
        )
        assertEquals("see ![g](file:///data/notes/img/a.png) inline", NoteMarkdown.prepare("see ![g](img/a.png) inline", dir))
    }

    @Test fun slugsLikeNotesNvim() {
        // the right side is what notes.nvim's slug() gives for the left side
        val nvim = mapOf(
            "Commonly vocabulary" to "commonly-vocabulary",
            "Data preparation" to "data-preparation",
            "¿Qué es XGBoost? (v2.0)" to "¿qué-es-xgboost-v20",
            "  Spaces   and_under-score  " to "spaces-and_under-score",
            "Ñandú: ÁRBOL" to "ñandú-árbol",
            "C++ & Rust/Go" to "c-rustgo",
        )
        nvim.forEach { (title, slug) -> assertEquals(title, slug, Anchors.slug(title)) }
    }

    @Test fun anchorsOfABlock() {
        assertEquals(listOf("data-preparation"), Anchors.of("## Data preparation\n"))
        assertEquals(listOf("top"), Anchors.of("<a id=\"top\"></a>"))
        assertEquals(emptyList<String>(), Anchors.of("just text #not-a-heading"))
        assertEquals("commonly-vocabulary", Anchors.target("#Commonly%20vocabulary"))
    }
}
