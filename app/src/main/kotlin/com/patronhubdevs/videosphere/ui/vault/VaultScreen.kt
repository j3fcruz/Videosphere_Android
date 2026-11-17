package com.patronhubdevs.videosphere.ui.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.core.format.TimeFormat
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.playback.QueueItem
import com.patronhubdevs.videosphere.core.repository.VaultResult
import com.patronhubdevs.videosphere.data.repo.SourceResolverImpl
import com.patronhubdevs.videosphere.data.vault.VaultRepositoryImpl
import com.patronhubdevs.videosphere.ui.AppViewModel
import com.patronhubdevs.videosphere.ui.components.EmptyState
import com.patronhubdevs.videosphere.ui.components.SecureScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(vm: AppViewModel, onBack: () -> Unit) {
    SecureScreen() // no screenshots / Recents thumbnail while the vault UI is shown; cleared on leaving
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vault = vm.vault
    val unlocked by vault.unlocked.collectAsState()
    val itemsFlow = remember(vault) { vault.observeItems() }
    val items by itemsFlow.collectAsState(initial = emptyList())
    var initialized by remember { mutableStateOf(vault.isInitialized) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDestroy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Video"
            error = when (val r = vault.importVideo(uri.toString(), name)) {
                VaultResult.Ok -> null
                is VaultResult.Failed -> r.message
                VaultResult.WrongPassphrase -> "Wrong passphrase"
            }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Private vault") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    if (unlocked) {
                        IconButton({ importer.launch(arrayOf("video/*", "application/x-matroska")) }, enabled = !busy) { Icon(Icons.Rounded.Add, "Import a video") }
                        IconButton({ vault.lock() }) { Icon(Icons.Rounded.Lock, "Lock vault") }
                    }
                },
            )
        },
    ) { padding ->
        when {
            !initialized -> PassphraseForm(
                title = "Create your vault", confirmLabel = "Create vault", busy = busy, error = error, needsRepeat = true,
                hint = "Videos you import are encrypted on this device (AES-256-GCM). If you forget the passphrase they cannot be recovered. " +
                    "Imported originals are NOT deleted automatically.",
                modifier = Modifier.padding(padding),
            ) { pass ->
                scope.launch {
                    busy = true
                    error = when (val r = vault.setUp(pass)) {
                        VaultResult.Ok -> { initialized = true; null }
                        is VaultResult.Failed -> r.message
                        VaultResult.WrongPassphrase -> "Wrong passphrase"
                    }
                    busy = false
                }
            }
            !unlocked -> PassphraseForm(
                title = "Vault locked", confirmLabel = "Unlock", busy = busy, error = error, needsRepeat = false, hint = null,
                modifier = Modifier.padding(padding),
            ) { pass ->
                scope.launch {
                    busy = true
                    error = when (val r = vault.unlock(pass)) {
                        VaultResult.Ok -> null
                        VaultResult.WrongPassphrase -> "Wrong passphrase"
                        is VaultResult.Failed -> r.message
                    }
                    busy = false
                }
            }
            else -> Column(Modifier.fillMaxSize().padding(padding)) {
                error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
                if (items.isEmpty()) {
                    EmptyState(Icons.Rounded.Lock, "Vault is empty", "Use + to import a video. It is encrypted; the original stays where it is until you delete it yourself.")
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(items, key = { it.id }) { item ->
                            ListItem(
                                headlineContent = { Text(item.name, maxLines = 2) },
                                supportingContent = { Text(TimeFormat.bytes(item.sizeBytes)) },
                                leadingContent = { Icon(Icons.Rounded.Movie, null) },
                                trailingContent = { IconButton({ confirmDelete = item.id }) { Icon(Icons.Rounded.Delete, "Delete ${item.name}") } },
                                modifier = Modifier.clickable {
                                    val queue = items.map { QueueItem(SourceResolverImpl.VAULT_PREFIX + it.id, it.name, MediaOrigin.VAULT) }
                                    vm.playVault(context, queue, items.indexOf(item))
                                },
                            )
                        }
                    }
                }
                TextButton({ confirmDestroy = true }, Modifier.padding(horizontal = 8.dp)) {
                    Text("Erase vault and key…", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmDestroy) {
        AlertDialog(
            onDismissRequest = { confirmDestroy = false },
            title = { Text("Erase the vault?") },
            text = { Text("Deletes the key and every encrypted file. This cannot be undone.") },
            confirmButton = { TextButton({ scope.launch { vault.destroyEverything(); initialized = false; confirmDestroy = false } }) { Text("Erase") } },
            dismissButton = { TextButton({ confirmDestroy = false }) { Text("Cancel") } },
        )
    }
    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete from vault?") },
            text = { Text("The encrypted copy is removed. Flash storage cannot guarantee secure overwrite; see the documentation.") },
            confirmButton = { TextButton({ scope.launch { vault.delete(id); confirmDelete = null } }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PassphraseForm(
    title: String, confirmLabel: String, busy: Boolean, error: String?, needsRepeat: Boolean, hint: String?,
    modifier: Modifier, onSubmit: (CharArray) -> Unit,
) {
    var pass by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val min = VaultRepositoryImpl.MIN_PASSPHRASE
    val valid = pass.length >= min && (!needsRepeat || pass == repeat)
    Column(modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        OutlinedTextField(
            pass, { pass = it }, label = { Text("Passphrase (min $min characters)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        if (needsRepeat) {
            OutlinedTextField(
                repeat, { repeat = it }, label = { Text("Repeat passphrase") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                isError = repeat.isNotEmpty() && repeat != pass, modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ onSubmit(pass.toCharArray()); pass = ""; repeat = "" }, enabled = valid && !busy) {
            Text(if (busy) "Working…" else confirmLabel)
        }
        if (busy) Text("Deriving the key takes a moment by design.", style = MaterialTheme.typography.bodySmall)
    }
}
