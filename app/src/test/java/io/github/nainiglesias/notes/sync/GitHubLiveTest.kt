package io.github.nainiglesias.notes.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Read-only check against the real repo; runs only with NOTES_TOKEN set (NOTES_TOKEN=$(gh auth token)). */
class GitHubLiveTest {
    @Test fun readsTheNotesRepo() {
        val token = System.getenv("NOTES_TOKEN")
        assumeTrue("NOTES_TOKEN not set", !token.isNullOrBlank())
        val gh = GitHubClient(token!!)
        val head = gh.head()
        val snap = gh.snapshot(head)
        val index = snap.files.first { it.path == "index.md" }
        val bytes = gh.download(index.sha)
        assertEquals(index.sha, gitBlobSha(bytes))
        assertTrue(bytes.decodeToString().startsWith("# Notas"))
        println("live: ${snap.files.size} files at ${head.commit.take(7)}")

        // writing, without moving the branch: the objects stay loose and GitHub drops them
        val bytes2 = "live test ${System.currentTimeMillis()}\n".encodeToByteArray()
        val blob = gh.createBlob(bytes2)
        assertEquals(gitBlobSha(bytes2), blob)
        val tree = gh.createTree(head.tree, listOf(TreeChange("live-test.md", blob), TreeChange("index.md", null)))
        val commit = gh.createCommit("phone: live test (never on the branch)", tree, head.commit)
        assertTrue(commit.length == 40)
        assertEquals(head.commit, gh.head().commit)
        println("live: blob, tree and commit created; branch untouched")
    }
}
