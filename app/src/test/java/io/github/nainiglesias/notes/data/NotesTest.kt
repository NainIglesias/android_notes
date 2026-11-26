package io.github.nainiglesias.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun cleanAsStoreLua() {
        assertEquals("Ideas Symfony", Notes.clean("  Ideas Symfony.md "))
        assertEquals("proyectos/web", Notes.clean("/proyectos//web/"))
        assertEquals("a/b", Notes.clean("../a/./b"))
        assertEquals("what", Notes.clean("wh*a?t"))
    }

    @Test fun listsNotesNotOtherFiles() {
        val notes = Notes(tmp.root)
        notes.write("index", "x")
        notes.write("proyectos/web", "x")
        File(tmp.root, "img").mkdirs(); File(tmp.root, "img/a.png").writeText("png")
        File(tmp.root, ".git").mkdirs(); File(tmp.root, ".git/HEAD.md").writeText("x")
        assertEquals(listOf("index", "proyectos/web"), notes.list())
    }

    @Test fun newNoteIsLinkedAtTheEndOfTheNotasSection() {
        val notes = Notes(tmp.root)
        notes.write("index", "# Notas\n\n## Proyectos\n\n- [[supervised-learning]]\n## Notas\n\n- [[a]]\n\n## Later\nx\n")
        notes.create("ideas", "# ideas\n\nsomething")
        assertEquals(
            "# Notas\n\n## Proyectos\n\n- [[supervised-learning]]\n## Notas\n\n- [[a]]\n- [[ideas]]\n\n## Later\nx\n",
            notes.read("index"),
        )
        notes.create("ideas", "again") // already linked: the index stays
        assertEquals(1, Regex("\\[\\[ideas]]").findAll(notes.read("index")!!).count())
    }

    @Test fun withoutTheSectionTheLinkGoesAtTheEnd() {
        val notes = Notes(tmp.root)
        notes.write("index", "# Notas\n\n- [[a]]\n\n")
        notes.create("b", "b")
        assertEquals("# Notas\n\n- [[a]]\n- [[b]]\n\n", notes.read("index"))
        assertTrue(notes.exists("b"))
        assertFalse(notes.exists("c"))
    }

    @Test fun deleteTakesTheNoteItsEmptyFolderAndItsIndexLine() {
        val notes = Notes(tmp.root)
        notes.write("index", "# Notas\n\n## Notas\n- [[a]]\n- [[proyectos/x|the x]]\nsee [[a]] in text\n- [[b]]\n")
        notes.write("a", "a"); notes.write("b", "b"); notes.write("proyectos/x", "x")
        notes.delete("a")
        notes.delete("proyectos/x")
        notes.delete("index") // never
        assertEquals("# Notas\n\n## Notas\nsee [[a]] in text\n- [[b]]\n", notes.read("index"))
        assertFalse(notes.exists("a"))
        assertFalse(File(tmp.root, "proyectos").exists())
        assertEquals(listOf("b", "index"), notes.list())
    }

    @Test fun wikiLinksWithText() {
        val l = wikiLinks("see [[proyectos/web|the web]] and [[ideas]] and [[ ]]")
        assertEquals(listOf("proyectos/web" to "the web", "ideas" to "ideas"), l.map { it.target to it.text })
    }
}
