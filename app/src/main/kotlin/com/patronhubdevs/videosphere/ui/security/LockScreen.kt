package com.patronhubdevs.videosphere.ui.security

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.hilt.navigation.compose.hiltViewModel
import com.patronhubdevs.videosphere.core.auth.BiometricAvailability
import com.patronhubdevs.videosphere.core.auth.PinPolicy
import com.patronhubdevs.videosphere.core.auth.UnlockMethod
import com.patronhubdevs.videosphere.ui.security.Biometrics.findFragmentActivity
import kotlinx.coroutines.delay

/**
 * Unlock screen for the private vault ("Welcome Back"). Shows no media, titles or previews.
 * Master Password is always reachable; PIN and biometrics appear only when enabled and usable.
 * The vault is locked after every app restart, so nothing here can auto-unlock.
 */
@Composable
fun LockScreen(modifier: Modifier = Modifier, vm: AuthViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var usePassword by remember { mutableStateOf(false) }

    // Re-read availability whenever we return to the foreground (enrollment may have changed in system settings).
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START) vm.refresh(Biometrics.availability(context)) }
        lifecycle.addObserver(obs); vm.refresh(Biometrics.availability(context))
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(ui.pinWaitMs > 0) { while (vm.ui.value.pinWaitMs > 0) { delay(1000); vm.tick() } }

    val methods = vm.methods()
    val pinOn = UnlockMethod.PIN in methods
    val bioOn = UnlockMethod.BIOMETRIC in methods
    val showPin = pinOn && !usePassword

    fun startBiometric() {
        val activity = context.findFragmentActivity() ?: return
        val cipher = vm.biometricUnlockCipher() ?: return
        Biometrics.prompt(
            activity, "Unlock VideoSphere", "Confirm it is you", "Use PIN or Master Password", cipher,
            onSuccess = { vm.biometricUnlockSucceeded(it) }, onEvent = { vm.biometricEvent(it) },
        )
    }

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("Welcome Back", style = MaterialTheme.typography.headlineMedium)
        Text("Unlock your private vault", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))

        if (showPin) {
            PinEntry(ui.pinWaitMs > 0 || ui.busy) { vm.unlockWithPin(it) }
        } else {
            PasswordEntry(ui.busy) { vm.unlockWithPassword(it) }
        }

        ui.message?.let { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        if (ui.pinWaitMs > 0 && showPin) {
            Text("PIN locked for ${ui.pinWaitMs / 1000 + 1} s", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(16.dp))
        if (bioOn) FilledTonalButton({ startBiometric() }) {
            Icon(Icons.Rounded.Fingerprint, null); Text("  Use biometrics")
        }
        if (pinOn) TextButton({ usePassword = !usePassword; vm.clearMessage() }) { Text(if (usePassword) "Use PIN instead" else "Use Master Password instead") }
        if (ui.prefs.biometricInvalidated) {
            Text("Biometrics changed on this device. Unlock with your Master Password, then re-enable biometric unlock in Security Center.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PasswordEntry(busy: Boolean, onSubmit: (CharArray) -> Unit) {
    var text by remember { mutableStateOf("") }
    OutlinedTextField(
        text, { text = it }, label = { Text("Master Password") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(12.dp))
    Button({ val c = text.toCharArray(); text = ""; onSubmit(c) }, enabled = !busy && text.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Unlock") }
}

/** Own keypad: no system keyboard, so no IME suggestions or clipboard for the PIN. Input is cleared after each submit. */
@Composable
private fun PinEntry(disabled: Boolean, onSubmit: (CharArray) -> Unit) {
    var digits by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.semantics { contentDescription = "${digits.length} digits entered" }) {
        repeat(PinPolicy.MAX_LENGTH) { i ->
            Spacer(Modifier.size(14.dp).background(if (i < digits.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape))
        }
    }
    Spacer(Modifier.height(20.dp))
    val rows = listOf("123", "456", "789")
    rows.forEach { r ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            r.forEach { ch -> Key(ch.toString(), !disabled) { if (digits.length < PinPolicy.MAX_LENGTH) digits += ch } }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ digits = digits.dropLast(1) }, Modifier.size(64.dp), enabled = digits.isNotEmpty()) { Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete last digit") }
        Key("0", !disabled) { if (digits.length < PinPolicy.MAX_LENGTH) digits += "0" }
        Spacer(Modifier.size(64.dp))
    }
    Spacer(Modifier.height(8.dp))
    Button({ val c = digits.toCharArray(); digits = ""; onSubmit(c) }, enabled = !disabled && digits.length >= PinPolicy.MIN_LENGTH, modifier = Modifier.fillMaxWidth()) { Text("Unlock") }
}

@Composable
private fun Key(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.size(64.dp), enabled = enabled, shape = CircleShape, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text(label, style = MaterialTheme.typography.titleLarge)
    }
}
