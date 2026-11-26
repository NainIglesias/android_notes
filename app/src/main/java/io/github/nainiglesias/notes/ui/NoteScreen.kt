package io.github.nainiglesias.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nainiglesias.notes.BuildConfig
import io.github.nainiglesias.notes.sync.NotesRepo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(vm: NotesViewModel) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var askNew by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        for (message in vm.messages) {
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
        }
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && (vm.editing || vm.canGoBack)) { vm.back() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                NotesList(
                    notes = vm.noteList,
                    current = vm.name,
                    onOpen = { scope.launch { drawer.close() }; vm.open(it) },
                    onNew = { scope.launch { drawer.close() }; askNew = true },
                    onSettings = { scope.launch { drawer.close() }; settings = true },
                )
            }
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, "Notes") }
                    },
                    title = { Text(vm.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = {
                        when {
                            vm.pulling -> CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                            vm.offline || vm.problem != null -> IconButton(onClick = {
                                vm.say(vm.problem ?: "Offline: the changes are kept and go to GitHub when the connection is back.")
                            }) { Icon(Icons.Default.Warning, "Sync problem", tint = MaterialTheme.colorScheme.error) }
                        }
                        if (vm.name != "index" && !vm.editing) {
                            IconButton(onClick = { vm.open("index") }) { Icon(Icons.Default.Home, "Index") }
                        }
                        if (vm.editing) {
                            IconButton(onClick = vm::finishEditing) { Icon(Icons.Default.Check, "Done") }
                        } else {
                            IconButton(onClick = vm::startEditing) { Icon(Icons.Default.Edit, "Edit") }
                        }
                        if (vm.name != "index" && vm.text != null) {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Delete note") },
                                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                                        onClick = { menu = false; askDelete = true },
                                    )
                                }
                            }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                val text = vm.text
                when {
                    vm.editing -> Editor(vm.draft, readOnly = vm.pulling, onChange = vm::edit)
                    text == null -> Column(Modifier.padding(24.dp)) {
                        Text(
                            if (vm.pulling) "Bringing the notes from GitHub…"
                            else "\"${vm.name}\" doesn't exist yet. Tap the pencil to write it.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> NoteLinks(vm) {
                        NoteView(text, vm.notes.path(vm.name).parentFile!!, vm.anchor) { found ->
                            if (!found) vm.say("There is no heading ${vm.anchor} in this note.")
                            vm.anchor = null
                        }
                    }
                }
            }
        }
    }

    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false },
        title = { Text("Delete \"${vm.name}\"?") },
        text = { Text("It is deleted on the laptop too, and its link leaves the index. Pictures stay.") },
        confirmButton = {
            TextButton(onClick = { askDelete = false; vm.deleteNote() }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancel") } },
    )
    if (askNew) NewNoteDialog(onDismiss = { askNew = false }) { askNew = false; vm.newNote(it) }
    if (settings) SettingsDialog(onDismiss = { settings = false }, onForget = { settings = false; vm.forgetToken() })
}

@Composable
private fun Editor(text: String, readOnly: Boolean, onChange: (String) -> Unit) {
    TextField(
        value = text,
        onValueChange = onChange,
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxSize().imePadding(),
    )
}

@Composable
private fun NotesList(
    notes: List<String>,
    current: String,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Notes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onNew) { Icon(Icons.Default.Add, "New note") }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(notes, key = { it }) { note ->
                val folder = note.substringBeforeLast('/', "")
                NavigationDrawerItem(
                    label = {
                        Column {
                            if (folder.isNotEmpty()) {
                                Text(folder, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                            Text(note.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                    selected = note == current,
                    onClick = { onOpen(note) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun NewNoteDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New note") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Name") },
                    placeholder = { Text("ideas, or proyectos/web") },
                )
                Spacer(Modifier.height(8.dp))
                Text("It is linked from the index, as on the laptop.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsDialog(onDismiss: () -> Unit, onForget: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Notes from the private repo ${NotesRepo.SLUG}.")
                Text(
                    "They come from GitHub when the app opens, and each change goes there " +
                        "${io.github.nainiglesias.notes.sync.PushWorker.IDLE_SECONDS} s after the last one, " +
                        "or when you leave the app.",
                )
                Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onForget) { Text("Change the token") } },
    )
}

/** Links in a note: other notes and headings open here, web links in the browser. */
@Composable
private fun NoteLinks(vm: NotesViewModel, content: @Composable () -> Unit) {
    val system = androidx.compose.ui.platform.LocalUriHandler.current
    val handler = remember(vm, system) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                when (val link = Link.of(uri, vm.name)) {
                    is Link.Note -> vm.open(link.name, link.anchor)
                    is Link.Anchor -> vm.anchor = link.anchor
                    is Link.Web -> runCatching { system.openUri(link.url) }
                        .onFailure { vm.say("No app can open ${link.url}") }
                    is Link.Unknown -> vm.say("${link.href} isn't a note.")
                }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalUriHandler provides handler,
        content = content,
    )
}
