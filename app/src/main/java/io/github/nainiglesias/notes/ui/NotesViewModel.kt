package io.github.nainiglesias.notes.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nainiglesias.notes.NotesApp
import io.github.nainiglesias.notes.data.Notes
import io.github.nainiglesias.notes.sync.GitHubClient
import io.github.nainiglesias.notes.sync.GitHubException
import io.github.nainiglesias.notes.sync.OfflineException
import io.github.nainiglesias.notes.sync.PullResult
import io.github.nainiglesias.notes.sync.PushWorker
import io.github.nainiglesias.notes.sync.syncLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The screen's state. Syncing, as agreed with the laptop: bring GitHub's notes when the app is
 * opened (or comes back), never while it is in use; push after each change once it has been quiet
 * a while, and always when leaving the app.
 */
class NotesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = NotesApp.from(application)
    val notes: Notes = app.notes

    var hasToken by mutableStateOf(app.token != null)
        private set

    /** The note on screen and its text (null: it doesn't exist yet). */
    var name by mutableStateOf(Notes.INDEX)
        private set
    var text by mutableStateOf<String?>(null)
        private set

    var editing by mutableStateOf(false)
        private set
    var draft by mutableStateOf("")
        private set

    /** Bringing GitHub's notes: editing waits until it is done. */
    var pulling by mutableStateOf(false)
        private set
    var offline by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    /** A heading to scroll to, from a [](#anchor) link; the screen clears it once there. */
    var anchor by mutableStateOf<String?>(null)

    /** Short messages for the snackbar, one after the other. */
    val messages = Channel<String>(Channel.UNLIMITED)

    fun say(message: String) {
        messages.trySend(message)
    }

    var noteList by mutableStateOf(emptyList<String>())
        private set

    private val history = ArrayDeque<String>()
    var canGoBack by mutableStateOf(false)
        private set
    private var saveJob: Job? = null

    init {
        reload()
    }

    // --- token ---------------------------------------------------------------------------------

    /** Check the token against GitHub, keep it and bring the notes. Returns the problem, or null. */
    suspend fun connect(token: String): String? = withContext(Dispatchers.IO) {
        try {
            GitHubClient(token).head()
            app.token = token
            hasToken = true
            null
        } catch (e: OfflineException) {
            "No connection: ${e.message}"
        } catch (e: GitHubException) {
            e.message
        }
    }.also { if (it == null) pull() }

    fun forgetToken() {
        app.token = null
        hasToken = false
    }

    // --- syncing -------------------------------------------------------------------------------

    /** The app was opened or came back. */
    fun onStart() {
        if (hasToken) pull()
    }

    /** The app went to the background: save, and push at once (it carries on after closing). */
    fun onStop() {
        saveDraft()
        if (hasToken) PushWorker.schedule(getApplication(), 0)
    }

    fun pull() {
        val token = app.token ?: return
        if (pulling) return
        pulling = true
        saveDraft()
        viewModelScope.launch {
            try {
                val first = app.syncState.read().commit == null // the first time everything comes
                val result = syncLock.withLock { withContext(Dispatchers.IO) { app.syncer(token).pull() } }
                offline = false
                problem = app.pushError
                if (!first) report(result)
            } catch (e: OfflineException) {
                offline = true
            } catch (e: GitHubException) {
                problem = e.message
            } finally {
                pulling = false
                reload(keepDraft = false)
                // something left from before (written offline, or the app was killed): send it
                PushWorker.schedule(getApplication(), 0)
            }
        }
    }

    private fun report(r: PullResult) {
        if (!r.changed) return
        val came = (r.updated + r.deleted).filter { it.endsWith(".md") }.map { it.removeSuffix(".md") }
        if (came.isNotEmpty()) {
            say("From the laptop: " + came.take(5).joinToString(", ") + if (came.size > 5) " …" else "")
        }
        for ((file, copy) in r.conflicts) {
            say("${file.removeSuffix(".md")} changed in both places. Yours stays; the laptop's is in " +
                "\"${copy.removeSuffix(".md")}\".")
        }
    }

    // --- notes ---------------------------------------------------------------------------------

    fun open(target: String, anchor: String? = null) {
        val clean = Notes.clean(target)
        if (clean.isEmpty()) return
        finishEditing()
        if (clean != name) {
            history.addLast(name)
            canGoBack = true
            name = clean
        }
        this.anchor = anchor
        reload()
    }

    /** Back: out of the editor, then the previous note. False when there is nothing to go back to. */
    fun back(): Boolean {
        if (editing) {
            finishEditing()
            return true
        }
        val previous = history.removeLastOrNull() ?: return false
        canGoBack = history.isNotEmpty()
        name = previous
        reload()
        return true
    }

    fun startEditing() {
        if (pulling) {
            say("Bringing the changes from GitHub first…")
            return
        }
        draft = text ?: notes.template(name)
        editing = true
    }

    fun finishEditing() {
        if (!editing) return
        saveDraft()
        editing = false
    }

    fun edit(value: String) {
        draft = value
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1_000)
            saveDraft()
        }
    }

    /** Write the draft if it changed, and push once it has been quiet [PushWorker.IDLE_SECONDS]. */
    private fun saveDraft() {
        saveJob?.cancel()
        if (!editing) return
        val current = text
        if (draft == current) return
        if (current == null) {
            if (draft == notes.template(name) || draft.isBlank()) return // nothing written yet
            notes.create(name, draft) // linked from the index, as in notes.nvim
        } else {
            notes.write(name, draft)
        }
        text = draft
        noteList = notes.list()
        if (hasToken) PushWorker.schedule(getApplication(), PushWorker.IDLE_SECONDS)
    }

    private fun reload(keepDraft: Boolean = true) {
        text = notes.read(name)
        noteList = notes.list()
        if (editing && !keepDraft) draft = text ?: notes.template(name)
    }

    /** Delete the note on screen (never the index) and go back; the push deletes it on GitHub too. */
    fun deleteNote() {
        val target = name
        if (target == Notes.INDEX) return
        saveJob?.cancel()
        editing = false
        notes.delete(target)
        history.removeAll { it == target }
        name = history.removeLastOrNull() ?: Notes.INDEX
        canGoBack = history.isNotEmpty()
        reload()
        say("Deleted \"$target\".")
        if (hasToken) PushWorker.schedule(getApplication(), PushWorker.IDLE_SECONDS)
    }

    fun newNote(target: String) {
        val clean = Notes.clean(target)
        if (clean.isEmpty()) return
        open(clean)
        if (text == null) startEditing()
    }
}
