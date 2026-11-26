package io.github.nainiglesias.notes.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** Git's object id for a file: SHA-1 of "blob <size>\0" + content. GitHub's tree API returns the same id. */
fun gitBlobSha(bytes: ByteArray): String {
    val md = MessageDigest.getInstance("SHA-1")
    md.update("blob ${bytes.size}\u0000".encodeToByteArray())
    md.update(bytes)
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** One pull or push at a time: the screen pulls, the background worker pushes. */
val syncLock = Mutex()

/** What the folder matched on GitHub after the last sync: the commit and each file's blob sha. */
@Serializable
data class SyncState(val commit: String? = null, val files: Map<String, String> = emptyMap())

class StateFile(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): SyncState =
        if (!file.isFile) SyncState()
        else runCatching { json.decodeFromString<SyncState>(file.readText()) }.getOrDefault(SyncState())

    fun write(state: SyncState) = writeAtomically(file, json.encodeToString(state).encodeToByteArray())
}

/** Write through a temporary file and a rename, so a reader never sees half a file. */
fun writeAtomically(target: File, bytes: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, ".${target.name}.part")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(target)) {
        target.delete()
        if (!tmp.renameTo(target)) error("Couldn't write ${target.name}")
    }
}

/** Every file in the notes folder (relative path -> blob sha), without the temporary ".*.part" ones. */
fun scanFolder(dir: File): Map<String, String> =
    dir.walkTopDown()
        .filter { it.isFile && !(it.name.startsWith(".") && it.name.endsWith(".part")) }
        .associate { it.relativeTo(dir).invariantSeparatorsPath to gitBlobSha(it.readBytes()) }

/** Paths from the network must stay inside the notes folder. */
fun safePath(path: String) =
    path.isNotEmpty() && !path.startsWith("/") && path.split('/').none { it == ".." || it == "." || it.isEmpty() }

/**
 * Where the other side's version of a file changed in both places goes, as on the laptop
 * (notes-sync): "dir/name (conflict).md", or "(conflict 2)"… when that one is taken.
 */
fun conflictPath(path: String, taken: (String) -> Boolean): String {
    val dir = path.substringBeforeLast('/', "")
    val file = path.substringAfterLast('/')
    val dot = file.lastIndexOf('.')
    val stem = if (dot > 0) file.substring(0, dot) else file
    val ext = if (dot > 0) file.substring(dot) else ""
    for (n in 1..99) {
        val tag = if (n == 1) "conflict" else "conflict $n"
        val named = "$stem ($tag)$ext"
        val candidate = if (dir.isEmpty()) named else "$dir/$named"
        if (!taken(candidate)) return candidate
    }
    error("Too many conflict copies of $path")
}

/**
 * What a pull does to the notes folder. All maps go from relative path to blob sha.
 *
 * - [download]: write GitHub's version over the local file (or create it).
 * - [delete]: removed on GitHub and not changed here.
 * - [conflicts]: changed both here and on GitHub. The phone's version stays, and GitHub's is saved
 *   next to it (see [conflictPath]).
 * - [keptLocal]: removed on GitHub but changed here, so it stays.
 * - [base]: the GitHub versions the folder now matches, for the next sync.
 */
data class SyncPlan(
    val download: List<String>,
    val delete: List<String>,
    val conflicts: List<String>,
    val keptLocal: List<String>,
    val base: Map<String, String>,
)

object SyncPlanner {
    /** [remote] is the GitHub tree, [base] what the last sync left, [local] the files on disk now. */
    fun plan(remote: Map<String, String>, base: Map<String, String>, local: Map<String, String>): SyncPlan {
        val download = mutableListOf<String>()
        val delete = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        val keptLocal = mutableListOf<String>()
        val newBase = mutableMapOf<String, String>()

        for ((path, r) in remote) {
            val b = base[path]
            val l = local[path]
            newBase[path] = r
            when {
                l == r -> Unit
                // Unchanged here since the last sync (or new on GitHub): take GitHub's.
                l == b -> download += path
                // Deleted here, unchanged on GitHub: the push deletes it there.
                l == null && r == b -> Unit
                // Deleted here but changed on GitHub: it comes back, nothing is lost.
                l == null -> download += path
                // Changed here, nothing new on GitHub: the push sends it.
                r == b -> Unit
                else -> conflicts += path
            }
        }
        for ((path, b) in base) {
            if (path in remote) continue
            val l = local[path] ?: continue
            if (l == b) delete += path else keptLocal += path
        }
        return SyncPlan(download.sorted(), delete.sorted(), conflicts.sorted(), keptLocal.sorted(), newBase)
    }
}
