package io.github.nainiglesias.notes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.nainiglesias.notes.sync.NotesRepo
import kotlinx.coroutines.launch

/** First run (or a new token): the only thing to set up is the GitHub token. */
@Composable
fun SetupScreen(onConnect: suspend (String) -> String?) {
    var token by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uris = LocalUriHandler.current

    Scaffold { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Notes", style = MaterialTheme.typography.headlineMedium)
            Text("Your notes from the laptop, in the private repo ${NotesRepo.SLUG}. This app needs a GitHub token to read and change them:")
            Text(
                "1. Create a fine-grained token.\n" +
                    "2. Repository access: Only select repositories → ${NotesRepo.NAME}.\n" +
                    "3. Permissions → Repository → Contents: Read and write.\n" +
                    "4. Generate it, copy it and paste it here.",
            )
            OutlinedButton(onClick = { uris.openUri("https://github.com/settings/personal-access-tokens/new") }) {
                Text("Create the token on GitHub")
            }
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; problem = null },
                label = { Text("Token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "It stays on this phone only. If it ever leaks, delete it on GitHub and paste a new one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = token.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        problem = onConnect(token.trim())
                        busy = false
                    }
                },
            ) { Text(if (busy) "Checking…" else "Connect") }
        }
    }
}
