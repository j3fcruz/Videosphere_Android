package com.patronhubdevs.videosphere.ui.security

import com.patronhubdevs.videosphere.ui.components.DrawerMenuButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.text.DateFormat
import java.util.Date
import com.patronhubdevs.videosphere.core.auth.BiometricAvailability
import com.patronhubdevs.videosphere.core.auth.BiometricEvent
import com.patronhubdevs.videosphere.ui.components.SecureScreen
import com.patronhubdevs.videosphere.ui.security.Biometrics.findFragmentActivity

private enum class Dlg { NONE, PIN, REMOVE_PIN, CHANGE_PASSWORD, BIO_TEST, INFO }

/** Shows status only (never passwords, PINs, keys or vault metadata). Changes need an unlocked vault, i.e. a fresh authentication. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityCenterScreen(onOpenVault: () -> Unit, vm: AuthViewModel = hiltViewModel()) {
    SecureScreen()
    val context = LocalContext.current
    val ui by vm.ui.collectAsState()
    val unlocked by vm.unlocked.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var dlg by remember { mutableStateOf(Dlg.NONE) }
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START) vm.refresh(Biometrics.availability(context)) }
        lifecycle.addObserver(o); vm.refresh(Biometrics.availability(context))
        onDispose { lifecycle.removeObserver(o) }
    }
    val p = ui.prefs
    val configured = vm.vaultInitialized

    fun toggleBiometric(on: Boolean) {
        if (!on) { vm.disableBiometric(); return }
        val activity = context.findFragmentActivity() ?: return
        val cipher = vm.biometricEnrollCipher() ?: return
        Biometrics.prompt(
            activity, "Enable biometric unlock", "Confirm with your fingerprint or face", "Cancel", cipher,
            onSuccess = { vm.biometricEnrollSucceeded(it) }, onEvent = { vm.biometricEvent(it) },
        )
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Security Center") }, navigationIcon = { DrawerMenuButton() }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState())) {
            ui.message?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary) }
            Head("Status")
            Row2("Master Password", if (configured) "Configured" else "Not configured")
            Row2("PIN Lock", if (p.pinEnabled) "Enabled" else "Disabled")
            Row2("Biometric Unlock", if (p.biometricEnabled) "Enabled" else if (p.biometricInvalidated) "Disabled (biometrics changed)" else "Disabled")
            Row2("Vault", if (unlocked) "Unlocked" else "Locked")
            Row2("Failed Master Password attempts", p.passwordFailures.toString())
            Row2("Failed PIN attempts", if (p.pinEnabled) p.throttle.failures.toString() else "-")
            Row2("Last successful unlock", if (p.lastUnlockMs > 0) DateFormat.getDateTimeInstance().format(Date(p.lastUnlockMs)) else "Not since installation")
            Row2("Available methods", buildList {
                add("Master Password"); if (p.pinEnabled) add("PIN")
                if (p.biometricEnabled && ui.biometric == BiometricAvailability.AVAILABLE) add("Biometrics")
            }.joinToString(", "))

            Head("Actions")
            if (!configured) {
                Text("Create your vault first; its passphrase is your Master Password.", Modifier.padding(16.dp, 4.dp))
                ListItem(headlineContent = { Text("Create vault") }, modifier = Modifier.clickable(role = Role.Button, onClick = onOpenVault))
            } else if (!unlocked) {
                Text("Unlock the vault to change security settings.", Modifier.padding(16.dp, 4.dp))
                ListItem(headlineContent = { Text("Open vault to unlock") }, modifier = Modifier.clickable(role = Role.Button, onClick = onOpenVault))
            } else {
                ListItem(headlineContent = { Text("Change Master Password") }, modifier = Modifier.clickable { dlg = Dlg.CHANGE_PASSWORD })
                ListItem(headlineContent = { Text(if (p.pinEnabled) "Change PIN" else "Set PIN") }, supportingContent = { Text("6 to 8 digits") }, modifier = Modifier.clickable { dlg = Dlg.PIN })
                com.patronhubdevs.videosphere.ui.components.SettingsToggleRow(
                    "PIN Lock", "Turning it off asks for your Master Password", p.pinEnabled,
                    { on -> dlg = if (on) Dlg.PIN else Dlg.REMOVE_PIN },
                )
                com.patronhubdevs.videosphere.ui.components.SettingsToggleRow(
                    "Biometric Unlock",
                    if (ui.biometric == BiometricAvailability.AVAILABLE) "Fingerprint or face, where your device supports it" else Biometrics.describe(ui.biometric),
                    p.biometricEnabled, { toggleBiometric(it) }, enabled = p.biometricEnabled || ui.biometric == BiometricAvailability.AVAILABLE,
                )
            }
            ListItem(headlineContent = { Text("Test biometric availability") }, modifier = Modifier.clickable { vm.refresh(Biometrics.availability(context)); dlg = Dlg.BIO_TEST })
            ListItem(headlineContent = { Text("Review security information") }, modifier = Modifier.clickable { dlg = Dlg.INFO })
        }
    }

    when (dlg) {
        Dlg.NONE -> {}
        Dlg.PIN -> TwoFieldDialog("PIN", "New PIN (6-8 digits)", "Confirm PIN", numeric = true, onDismiss = { dlg = Dlg.NONE }) { a, b -> vm.setPin(a, b); dlg = Dlg.NONE }
        Dlg.REMOVE_PIN -> OneFieldDialog("Turn off PIN", "Master Password", onDismiss = { dlg = Dlg.NONE }) { vm.removePin(it); dlg = Dlg.NONE }
        Dlg.CHANGE_PASSWORD -> ThreeFieldDialog(onDismiss = { dlg = Dlg.NONE }) { o, n, c -> vm.changeMasterPassword(o, n, c); dlg = Dlg.NONE }
        Dlg.BIO_TEST -> AlertDialog({ dlg = Dlg.NONE }, confirmButton = { TextButton({ dlg = Dlg.NONE }) { Text("Close") } },
            title = { Text("Biometric availability") }, text = { Text(Biometrics.describe(ui.biometric) + "\n\nNot every device supports every biometric type.") })
        Dlg.INFO -> AlertDialog({ dlg = Dlg.NONE }, confirmButton = { TextButton({ dlg = Dlg.NONE }) { Text("Close") } },
            title = { Text("Security information") }, text = { Text(SECURITY_INFO) })
    }
}

private const val SECURITY_INFO =
    "Your videos in the private vault are encrypted with a random vault key. Your Master Password protects that key.\n\n" +
        "A PIN or biometrics are shortcuts: they unlock the same vault key through Android Keystore. The PIN never becomes the vault key.\n\n" +
        "After 5 wrong PINs the PIN is delayed; after 10 it is disabled until you use the Master Password.\n\n" +
        "If you forget the Master Password and have no other unlock method active, vault contents cannot be recovered.\n\n" +
        "Biometric unlock turns off by itself if fingerprints or faces are added or removed on the device; then use your Master Password to enable it again."

@Composable private fun Head(t: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(t, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable private fun Row2(label: String, value: String) =
    ListItem(headlineContent = { Text(label) }, trailingContent = { Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant) })

@Composable private fun field(label: String, value: String, set: (String) -> Unit, numeric: Boolean) =
    OutlinedTextField(
        value, { set(if (numeric) it.filter(Char::isDigit).take(8) else it) }, label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Password),
        modifier = Modifier.padding(vertical = 4.dp),
    )

@Composable private fun OneFieldDialog(title: String, label: String, onDismiss: () -> Unit, onOk: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    AlertDialog(onDismiss, title = { Text(title) }, text = { field(label, a, { a = it }, false) },
        confirmButton = { TextButton({ val c = a.toCharArray(); a = ""; onOk(c) }, enabled = a.isNotEmpty()) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable private fun TwoFieldDialog(title: String, l1: String, l2: String, numeric: Boolean, onDismiss: () -> Unit, onOk: (CharArray, CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }
    AlertDialog(onDismiss, title = { Text(title) }, text = { Column { field(l1, a, { a = it }, numeric); field(l2, b, { b = it }, numeric) } },
        confirmButton = { TextButton({ val x = a.toCharArray(); val y = b.toCharArray(); a = ""; b = ""; onOk(x, y) }, enabled = a.isNotEmpty() && b.isNotEmpty()) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

@Composable private fun ThreeFieldDialog(onDismiss: () -> Unit, onOk: (CharArray, CharArray, CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var c by remember { mutableStateOf("") }
    AlertDialog(onDismiss, title = { Text("Change Master Password") },
        text = { Column { field("Current Master Password", a, { a = it }, false); field("New Master Password (8+ characters)", b, { b = it }, false); field("Confirm new password", c, { c = it }, false) } },
        confirmButton = { TextButton({ val x = a.toCharArray(); val y = b.toCharArray(); val z = c.toCharArray(); a = ""; b = ""; c = ""; onOk(x, y, z) }, enabled = a.isNotEmpty() && b.isNotEmpty() && c.isNotEmpty()) { Text("Change") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}
