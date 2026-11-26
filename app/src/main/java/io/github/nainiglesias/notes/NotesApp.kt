package io.github.nainiglesias.notes

import android.app.Application
import android.content.Context
import io.github.nainiglesias.notes.data.Notes
import io.github.nainiglesias.notes.sync.GitHubClient
import io.github.nainiglesias.notes.sync.StateFile
import io.github.nainiglesias.notes.sync.Syncer
import java.io.File

/** What the screen and the background push share: the notes folder, its sync state and the token. */
class NotesApp : Application() {
    val notes by lazy { Notes(File(filesDir, "notes").apply { mkdirs() }) }
    val syncState by lazy { StateFile(File(filesDir, "sync.json")) }
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    /** The GitHub token, only on this phone (app-private storage, never in the repo or a backup). */
    var token: String?
        get() = prefs.getString("token", null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString("token", value?.trim()).apply()

    /** The last error of a background push, shown on the screen until a sync works. */
    var pushError: String?
        get() = prefs.getString("push_error", null)
        set(value) = prefs.edit().putString("push_error", value).apply()

    fun syncer(token: String) = Syncer(GitHubClient(token), notes.dir, syncState)

    companion object {
        fun from(context: Context) = context.applicationContext as NotesApp
    }
}
