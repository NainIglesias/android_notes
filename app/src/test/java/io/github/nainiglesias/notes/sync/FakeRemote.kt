package io.github.nainiglesias.notes.sync

/** A GitHub in memory: blobs, trees, commits and the branch, enough for [Syncer]. */
class FakeRemote : Remote {
    val blobs = mutableMapOf<String, ByteArray>()
    private val trees = mutableMapOf<String, Map<String, String>>()
    private val commits = mutableMapOf<String, Pair<String, String?>>() // commit -> (tree, parent)
    val messages = mutableListOf<String>()
    var branch: String
    private var n = 0

    /** Called just before the branch moves, to simulate the laptop pushing first. */
    var beforeUpdate: (() -> Unit)? = null

    init {
        val tree = tree(emptyMap())
        branch = commit(tree, null, "init")
    }

    private fun tree(files: Map<String, String>): String {
        val sha = "tree" + gitBlobSha(files.toSortedMap().toString().encodeToByteArray())
        trees[sha] = files
        return sha
    }

    private fun commit(tree: String, parent: String?, message: String): String {
        val sha = "commit${n++}"
        commits[sha] = tree to parent
        messages += message
        return sha
    }

    fun files(commit: String = branch): Map<String, String> = trees.getValue(commits.getValue(commit).first)

    fun text(path: String) = files()[path]?.let { blobs.getValue(it).decodeToString() }

    /** Another device (the laptop) pushes these files ("" deletes). */
    fun laptopPush(changes: Map<String, String?>) {
        val files = files().toMutableMap()
        for ((path, text) in changes) {
            if (text == null) files.remove(path) else files[path] = createBlob(text.encodeToByteArray())
        }
        branch = commit(tree(files), branch, "laptop: edit")
    }

    override fun head() = Head(branch, commits.getValue(branch).first)

    override fun snapshot(head: Head) =
        Snapshot(head, trees.getValue(head.tree).map { (p, s) -> RemoteFile(p, s, blobs.getValue(s).size.toLong()) })

    override fun download(sha: String) = blobs.getValue(sha)

    override fun createBlob(bytes: ByteArray): String = gitBlobSha(bytes).also { blobs[it] = bytes }

    override fun createTree(base: String, changes: List<TreeChange>): String {
        val files = trees.getValue(base).toMutableMap()
        for (c in changes) if (c.sha == null) files.remove(c.path) else files[c.path] = c.sha
        return tree(files)
    }

    override fun createCommit(message: String, tree: String, parent: String) = commit(tree, parent, message)

    override fun updateBranch(commit: String): Boolean {
        beforeUpdate?.invoke()
        beforeUpdate = null
        if (commits.getValue(commit).second != branch) return false // not a fast-forward
        branch = commit
        return true
    }
}
