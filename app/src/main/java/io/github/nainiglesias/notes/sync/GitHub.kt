package io.github.nainiglesias.notes.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** The one repo this app syncs: the notes, private. The laptop's notes-sync (arch-l480) uses it too. */
object NotesRepo {
    const val OWNER = "NainIglesias"
    const val NAME = "notes"
    const val BRANCH = "main"
    const val SLUG = "$OWNER/$NAME"
}

/** No connection, or GitHub didn't answer: try again later. */
class OfflineException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** GitHub said no (bad token, no access): trying again won't help until the token changes. */
class GitHubException(message: String) : IOException(message)

data class RemoteFile(val path: String, val sha: String, val size: Long)

data class Head(val commit: String, val tree: String)

data class Snapshot(val head: Head, val files: List<RemoteFile>)

data class TreeChange(val path: String, val sha: String?) // sha null: delete

/** What syncing needs from GitHub. [GitHubClient] in the app, a fake in tests. */
interface Remote {
    fun head(): Head
    fun snapshot(head: Head): Snapshot
    fun download(sha: String): ByteArray
    fun createBlob(bytes: ByteArray): String
    fun createTree(base: String, changes: List<TreeChange>): String
    fun createCommit(message: String, tree: String, parent: String): String

    /** Move the branch to [commit]; false if it moved meanwhile (someone else pushed). */
    fun updateBranch(commit: String): Boolean
}

/** The GitHub REST calls (git data API), for [NotesRepo]. Blocking: call from Dispatchers.IO. */
class GitHubClient(private val token: String) : Remote {
    private val json = Json { ignoreUnknownKeys = true }
    private val base = "https://api.github.com/repos/${NotesRepo.OWNER}/${NotesRepo.NAME}"

    @Serializable private class ShaRef(val sha: String)
    @Serializable private class CommitBody(val tree: ShaRef)
    @Serializable private class CommitInfo(val sha: String, val commit: CommitBody)
    @Serializable private class Tree(val tree: List<TreeEntry>, val truncated: Boolean = false)
    @Serializable private class TreeEntry(val path: String, val mode: String, val type: String, val sha: String, val size: Long = 0)
    @Serializable private class Created(val sha: String)
    @Serializable private class RefObject(@SerialName("object") val obj: ShaRef)

    override fun head(): Head {
        val info = json.decodeFromString<CommitInfo>(call("GET", "$base/commits/${NotesRepo.BRANCH}").decodeToString())
        return Head(info.sha, info.commit.tree.sha)
    }

    override fun snapshot(head: Head): Snapshot {
        val tree = json.decodeFromString<Tree>(call("GET", "$base/git/trees/${head.tree}?recursive=1").decodeToString())
        if (tree.truncated) throw GitHubException("The notes repo has too many files.")
        val files = tree.tree
            .filter { it.type == "blob" && it.mode != "120000" } // files, not folders, submodules or symlinks
            .map { RemoteFile(it.path, it.sha, it.size) }
        return Snapshot(head, files)
    }

    override fun download(sha: String): ByteArray =
        call("GET", "$base/git/blobs/$sha", accept = "application/vnd.github.raw+json")

    override fun createBlob(bytes: ByteArray): String {
        val body = buildJsonObject {
            put("content", Base64.getEncoder().encodeToString(bytes))
            put("encoding", "base64")
        }
        return created(call("POST", "$base/git/blobs", body))
    }

    override fun createTree(base: String, changes: List<TreeChange>): String {
        val body = buildJsonObject {
            put("base_tree", base)
            put("tree", buildJsonArray {
                for (c in changes) add(buildJsonObject {
                    put("path", c.path)
                    put("mode", "100644")
                    put("type", "blob")
                    put("sha", c.sha?.let(::JsonPrimitive) ?: JsonNull)
                })
            })
        }
        return created(call("POST", "${this.base}/git/trees", body))
    }

    override fun createCommit(message: String, tree: String, parent: String): String {
        val body = buildJsonObject {
            put("message", message)
            put("tree", tree)
            put("parents", buildJsonArray { add(JsonPrimitive(parent)) })
        }
        return created(call("POST", "$base/git/commits", body))
    }

    override fun updateBranch(commit: String): Boolean {
        val body = buildJsonObject {
            put("sha", commit)
            put("force", false)
        }
        return try {
            val ref = json.decodeFromString<RefObject>(call("PATCH", "$base/git/refs/heads/${NotesRepo.BRANCH}", body).decodeToString())
            ref.obj.sha == commit
        } catch (e: NotFastForward) {
            false
        }
    }

    private class NotFastForward : IOException()

    private fun created(bytes: ByteArray) = json.decodeFromString<Created>(bytes.decodeToString()).sha

    private fun call(method: String, url: String, body: JsonObject? = null, accept: String = "application/vnd.github+json"): ByteArray {
        val conn = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "android-notes")
                setRequestProperty("Accept", accept)
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Authorization", "Bearer ${token.trim()}")
            }
        } catch (e: IOException) {
            throw OfflineException("No connection.", e)
        }
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().encodeToByteArray()) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn.inputStream.use { it.readBytes() }
            if (code == 422 && method == "PATCH") throw NotFastForward()
            throw when {
                code == 401 -> GitHubException("GitHub rejected the token. Paste a new one in Settings.")
                code == 403 && conn.getHeaderField("X-RateLimit-Remaining") == "0" ->
                    OfflineException("GitHub's hourly limit was reached. It tries again later.")
                code == 403 || code == 404 ->
                    GitHubException("The token can't use ${NotesRepo.SLUG}. It needs Contents: Read and write on that repo.")
                code >= 500 -> OfflineException("GitHub had a problem (HTTP $code). It tries again later.")
                else -> GitHubException("GitHub answered HTTP $code.")
            }
        } catch (e: IOException) {
            if (e is GitHubException || e is OfflineException || e is NotFastForward) throw e
            throw OfflineException("No connection.", e)
        } finally {
            conn.disconnect()
        }
    }
}
