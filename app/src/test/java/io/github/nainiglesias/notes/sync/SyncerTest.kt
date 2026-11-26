package io.github.nainiglesias.notes.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SyncerTest {
    @get:Rule val tmp = TemporaryFolder()

    private val remote = FakeRemote()
    private val dir by lazy { tmp.newFolder("notes") }
    private val syncer by lazy { Syncer(remote, dir, StateFile(File(tmp.root, "sync.json"))) }

    private fun file(path: String) = File(dir, path)
    private fun write(path: String, text: String) = file(path).apply { parentFile?.mkdirs(); writeText(text) }

    @Test fun firstPullBringsEverything() {
        remote.laptopPush(mapOf("index.md" to "# Notas\n", "img/a.png" to "PNG", "proyectos/web.md" to "web"))
        val r = syncer.pull()
        assertEquals(listOf("img/a.png", "index.md", "proyectos/web.md"), r.updated)
        assertEquals("web", file("proyectos/web.md").readText())
    }

    @Test fun pullWithNothingNewDoesNothing() {
        remote.laptopPush(mapOf("index.md" to "a"))
        syncer.pull()
        assertFalse(syncer.pull().changed)
    }

    @Test fun pushSendsEditsNewFilesAndDeletesInOneCommit() {
        remote.laptopPush(mapOf("index.md" to "a", "old.md" to "old"))
        syncer.pull()
        write("index.md", "a edited")
        write("ideas.md", "new")
        file("old.md").delete()
        val r = syncer.push()
        assertEquals(listOf("ideas.md", "index.md", "old.md"), r.files)
        assertEquals("a edited", remote.text("index.md"))
        assertEquals("new", remote.text("ideas.md"))
        assertNull(remote.text("old.md"))
        assertEquals("phone: edit index.md; add ideas.md; delete old.md", remote.messages.last())
        assertNull(syncer.push().commit) // nothing left
    }

    @Test fun laptopChangesArriveWithoutTouchingPhoneEdits() {
        remote.laptopPush(mapOf("a.md" to "a", "b.md" to "b"))
        syncer.pull()
        write("a.md", "a phone")
        remote.laptopPush(mapOf("b.md" to "b laptop"))
        syncer.pull()
        assertEquals("a phone", file("a.md").readText())
        assertEquals("b laptop", file("b.md").readText())
        syncer.push()
        assertEquals("a phone", remote.text("a.md"))
        assertEquals("b laptop", remote.text("b.md"))
    }

    @Test fun sameFileOnBothSidesKeepsThePhonesAndSavesTheLaptops() {
        remote.laptopPush(mapOf("a.md" to "a"))
        syncer.pull()
        write("a.md", "a phone")
        remote.laptopPush(mapOf("a.md" to "a laptop"))
        val r = syncer.pull()
        assertEquals(listOf("a.md" to "a (conflict).md"), r.conflicts)
        assertEquals("a phone", file("a.md").readText())
        assertEquals("a laptop", file("a (conflict).md").readText())
        syncer.push()
        assertEquals("a phone", remote.text("a.md"))
        assertEquals("a laptop", remote.text("a (conflict).md"))
    }

    @Test fun secondConflictGetsANumber() {
        assertEquals("d/a (conflict 2).md", conflictPath("d/a.md") { it == "d/a (conflict).md" })
        assertEquals("README (conflict)", conflictPath("README") { false })
    }

    @Test fun laptopPushingMeanwhileIsMergedFirst() {
        remote.laptopPush(mapOf("a.md" to "a", "b.md" to "b"))
        syncer.pull()
        write("a.md", "a phone")
        remote.beforeUpdate = { remote.laptopPush(mapOf("b.md" to "b laptop")) }
        val r = syncer.push()
        assertTrue(r.commit != null)
        assertEquals("a phone", remote.text("a.md"))
        assertEquals("b laptop", remote.text("b.md"))
        assertEquals("b laptop", file("b.md").readText())
    }

    @Test fun pushWhenGitHubMovedSinceTheLastPullBringsItFirst() {
        remote.laptopPush(mapOf("a.md" to "a"))
        syncer.pull()
        remote.laptopPush(mapOf("new.md" to "from the laptop"))
        write("a.md", "a phone")
        val r = syncer.push()
        assertEquals(listOf("new.md"), r.pulled.single().updated)
        assertEquals("from the laptop", file("new.md").readText())
        assertEquals("a phone", remote.text("a.md"))
    }

    @Test fun deletedOnTheLaptopGoesUnlessChangedHere() {
        remote.laptopPush(mapOf("gone.md" to "x", "kept.md" to "y"))
        syncer.pull()
        write("kept.md", "y phone")
        remote.laptopPush(mapOf("gone.md" to null, "kept.md" to null))
        val r = syncer.pull()
        assertEquals(listOf("gone.md"), r.deleted)
        assertFalse(file("gone.md").exists())
        assertEquals("y phone", file("kept.md").readText())
    }

    @Test fun deletedHereButChangedOnTheLaptopComesBack() {
        remote.laptopPush(mapOf("a.md" to "a"))
        syncer.pull()
        file("a.md").delete()
        remote.laptopPush(mapOf("a.md" to "a laptop"))
        syncer.pull()
        assertEquals("a laptop", file("a.md").readText())
    }

    @Test fun pathsLeavingTheFolderAreIgnored() {
        remote.laptopPush(mapOf("../evil.md" to "x", "ok.md" to "y"))
        assertEquals(listOf("ok.md"), syncer.pull().updated)
        assertFalse(File(tmp.root, "evil.md").exists())
    }
}
