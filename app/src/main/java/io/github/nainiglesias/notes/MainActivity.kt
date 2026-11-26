package io.github.nainiglesias.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.nainiglesias.notes.ui.NoteScreen
import io.github.nainiglesias.notes.ui.NotesViewModel
import io.github.nainiglesias.notes.ui.SetupScreen
import io.github.nainiglesias.notes.ui.theme.NotesTheme

class MainActivity : ComponentActivity() {
    private val vm: NotesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // opening the app (or coming back to it) brings GitHub's notes; leaving pushes the changes
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = vm.onStart()
            override fun onStop(owner: LifecycleOwner) = vm.onStop()
        })
        setContent {
            NotesTheme {
                if (vm.hasToken) NoteScreen(vm) else SetupScreen(vm::connect)
            }
        }
    }
}
