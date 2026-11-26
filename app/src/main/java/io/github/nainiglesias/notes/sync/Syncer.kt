package io.github.nainiglesias.notes.sync

import java.io.File

data class PullResult(
    val updated: List<String>,
    val deleted: List<String>,
    /** (file, where GitHub's version was saved) */
    val conflicts: List<Pair<String, String>>,
) {
    val changed get() = updated.isNotEmpty() || deleted.isNotEmpty() || conflicts.isNotEmpty()
}

data class PushResult(
    val commit: String?,
    val files: List<String>,
    /** what came from GitHub first, when it had moved */
    val pulled: List<PullResult> = emptyList(),
)

/**
 * Keeps the notes folder in step with GitHub, without git: three-way, like android_nb's pull,
 * plus pushing. Local edits are never thrown away. Blocking: call from Dispatchers.IO, under
 * [syncLock].
 */
class Syncer(
    private val remote: Remote,
    private val dir: File,
    private val state: StateFile,
    private val maxFileBytes: Long = 50L * 1024 * 1024,
) {
    /** Bring GitHub's changes. Returns quickly when nothing changed there since the last sync. */
    fun pull(): PullResult {
        val head = remote.head()
        val current = state.read()
        if (head.commit == current.commit) return PullResult(emptyList(), emptyList(), emptyList())
        return pull(remote.snapshot(head), current)
    }

    private fun pull(snapshot: Snapshot, current: SyncState): PullResult {
        val remoteFiles = snapshot.files.filter { it.size <= maxFileBytes && safePath(it.path) }
            .associate { it.path to it.sha }
        val local = scanFolder(dir)
        val plan = SyncPlanner.plan(remoteFiles, current.files, local)

        val conflicts = mutableListOf<Pair<String, String>>()
        for (path in plan.download) writeAtomically(File(dir, path), remote.download(remoteFiles.getValue(path)))
        for (path in plan.conflicts) {
            val copy = conflictPath(path) { File(dir, it).exists() }
            writeAtomically(File(dir, copy), remote.download(remoteFiles.getValue(path)))
            conflicts += path to copy
        }
        for (path in plan.delete) {
            File(dir, path).delete()
            pruneEmptyParents(File(dir, path).parentFile)
        }
        state.write(SyncState(snapshot.head.commit, plan.base))
        return PullResult(plan.download, plan.delete, conflicts)
    }

    /** What changed here since the last sync: (changed or new path -> sha, deleted paths). */
    fun localChanges(): Pair<Map<String, String>, List<String>> {
        val base = state.read().files
        val local = scanFolder(dir)
        val changed = local.filter { (path, sha) -> base[path] != sha }
        val deleted = base.keys.filter { it !in local }.sorted()
        return changed to deleted
    }

    /**
     * Send the local changes as one commit. If GitHub moved since the last sync (the laptop pushed),
     * its changes come first ([pull]), with conflict copies when both sides changed a file.
     */
    fun push(device: String = "phone"): PushResult {
        val pulled = mutableListOf<PullResult>()
        repeat(4) {
            val current = state.read()
            val head = remote.head()
            if (head.commit != current.commit) {
                pulled += pull(remote.snapshot(head), current)
                return@repeat
            }
            val (changed, deleted) = localChanges()
            if (changed.isEmpty() && deleted.isEmpty()) return PushResult(null, emptyList(), pulled)

            val treeChanges = mutableListOf<TreeChange>()
            for (path in changed.keys.sorted()) {
                val uploaded = remote.createBlob(File(dir, path).readBytes())
                // edited again while uploading: the next push sends the newest
                treeChanges += TreeChange(path, uploaded)
            }
            deleted.forEach { treeChanges += TreeChange(it, null) }
            val tree = remote.createTree(head.tree, treeChanges)
            val commit = remote.createCommit("$device: ${describe(changed.keys, deleted, current.files.keys)}", tree, head.commit)
            if (!remote.updateBranch(commit)) return@repeat // someone pushed meanwhile: pull, then again

            val files = current.files.toMutableMap()
            treeChanges.forEach { c -> if (c.sha == null) files.remove(c.path) else files[c.path] = c.sha }
            state.write(SyncState(commit, files))
            return PushResult(commit, treeChanges.map { it.path }, pulled)
        }
        throw OfflineException("GitHub kept changing while pushing. It tries again later.")
    }

    private fun pruneEmptyParents(start: File?) {
        var d = start
        while (d != null && d != dir && d.list()?.isEmpty() == true) {
            d.delete()
            d = d.parentFile
        }
    }

    companion object {
        /** "edit a.md, b.md; add c.md; delete d.md", as notes-sync writes on the laptop */
        fun describe(changed: Collection<String>, deleted: Collection<String>, known: Collection<String>): String {
            val parts = linkedMapOf<String, List<String>>()
            val (edited, added) = changed.sorted().partition { it in known }
            if (edited.isNotEmpty()) parts["edit"] = edited
            if (added.isNotEmpty()) parts["add"] = added
            if (deleted.isNotEmpty()) parts["delete"] = deleted.sorted()
            return parts.entries.joinToString("; ") { (verb, files) ->
                verb + " " + files.take(4).joinToString(", ") + if (files.size > 4) " and ${files.size - 4} more" else ""
            }
        }
    }
}
