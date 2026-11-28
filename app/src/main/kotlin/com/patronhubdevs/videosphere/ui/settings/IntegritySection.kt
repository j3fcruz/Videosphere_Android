package com.patronhubdevs.videosphere.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.hilt.navigation.compose.hiltViewModel
import com.patronhubdevs.videosphere.BuildConfig
import com.patronhubdevs.videosphere.core.integrity.Check
import com.patronhubdevs.videosphere.core.integrity.Overall
import com.patronhubdevs.videosphere.core.integrity.ReleaseManifest
import com.patronhubdevs.videosphere.core.integrity.Verification
import com.patronhubdevs.videosphere.integrity.IntegrityViewModel
import com.patronhubdevs.videosphere.integrity.StoredManifest
import java.text.DateFormat
import java.util.Date

private const val TRUST_NOTE = "Importing a JSON file does not automatically prove that the file was issued by PatronHubDevs. " +
    "Get the manifest only from an official PatronHubDevs channel. This app cannot verify who issued it."

/** About > "PatronHubDevs Release Integrity". The final APK hash is never embedded in the APK: it can only come from an imported manifest. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun IntegritySection(vm: IntegrityViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    var showDetails by rememberSaveable { mutableStateOf(false) }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.onPicked(uri) }
    val pick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }

    val stored = ui.stored
    val manifest = (stored as? StoredManifest.Present)?.manifest
    val status = when {
        stored is StoredManifest.None -> "MANIFEST NOT IMPORTED"
        stored is StoredManifest.Corrupted -> "INVALID RELEASE MANIFEST"
        else -> "MANIFEST IMPORTED"
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("PatronHubDevs Release Integrity", Modifier.semantics { heading() }.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row2("Publisher", "PatronHubDevs IT Services")
        Row2("Application", manifest?.applicationName ?: "PatronHubDevs VideoSphere")
        Row2("Package ID", context.packageName)
        Row2("Version name", BuildConfig.VERSION_NAME)
        Row2("Version code", BuildConfig.VERSION_CODE.toString())
        Row2("Build date", manifest?.buildTimestampUtc ?: "Import the release manifest to see it")
        Row2("Release channel", manifest?.releaseChannel ?: "Not available until a manifest is imported")
        Row2("Signature scheme", manifest?.signatureScheme?.let { "$it (from manifest)" } ?: "Not available until a manifest is imported")
        Hex("APK SHA-256 (from imported manifest)", manifest?.apkSha256, "APK SHA-256") { copy(context, "APK SHA-256", it) }
        Hex("Installed signing certificate SHA-256 (read from this device)", ui.installedCerts?.joinToString("\n"), "certificate fingerprint") { copy(context, "Signing certificate SHA-256", it) }
        Row2("Manifest import status", status)
        Row2("Authenticity", Verification.AUTHENTICITY_NOT_VERIFIED)
        Row2("Verification status", ui.verification?.overall?.title ?: if (manifest == null) "Import a manifest first" else "Not run yet")

        ui.message?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
        (stored as? StoredManifest.Corrupted)?.let { Text("${it.reason} Remove it and import a fresh copy.", color = MaterialTheme.colorScheme.error) }
        ui.rejection?.let { r ->
            Text("INVALID RELEASE MANIFEST — not imported. Your previous manifest (if any) was kept.", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            r.take(6).forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        (stored as? StoredManifest.Present)?.let { s ->
            val name = s.fileName ?: "unknown file name"; val at = s.importedAtMs?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "unknown date"
            Text("Imported: $name · $at", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ui.verification?.let { VerificationResult(it) }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { pick() }, enabled = !ui.busy) { Text(if (manifest != null || stored is StoredManifest.Corrupted) "Replace release manifest" else "Import release manifest") }
            if (manifest != null) {
                Button(onClick = { vm.verify() }, enabled = !ui.busy) { Text("Verify installed application") }
                OutlinedButton(onClick = { showDetails = true }) { Text("View imported manifest") }
            }
            if (stored !is StoredManifest.None) OutlinedButton(onClick = { confirmRemove = true }) { Text("Remove imported manifest") }
            OutlinedButton(onClick = { showHelp = true }) { Text("Verification instructions") }
        }
        Text(TRUST_NOTE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    ui.pending?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.cancelImport() },
            title = { Text("Import this manifest?") },
            text = {
                Column {
                    ManifestFields(p.manifest)
                    Text("\n${p.fileName ?: "Selected file"}", style = MaterialTheme.typography.bodySmall)
                    p.incompatible?.let { Text("\nINCOMPATIBLE: $it It can be kept for inspection but will not verify this app.", color = MaterialTheme.colorScheme.error) }
                    Text("\n$TRUST_NOTE", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ vm.confirmImport() }) { Text("Import") } },
            dismissButton = { TextButton({ vm.cancelImport() }) { Text("Cancel") } },
        )
    }
    if (showDetails && manifest != null) AlertDialog(
        onDismissRequest = { showDetails = false }, title = { Text("Imported manifest") },
        text = { Column { ManifestFields(manifest); Text("\n" + (stored as StoredManifest.Present).raw, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton({ showDetails = false }) { Text("Close") } },
    )
    if (showHelp) AlertDialog(
        onDismissRequest = { showHelp = false }, title = { Text("How to verify") },
        text = { Text(HELP) }, confirmButton = { TextButton({ showHelp = false }) { Text("Close") } },
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false }, title = { Text("Remove imported manifest?") },
        text = { Text("Only this app's private copy is removed. The file you imported stays where it is.") },
        confirmButton = { TextButton({ confirmRemove = false; vm.remove() }) { Text("Remove") } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } },
    )
}

@Composable
private fun VerificationResult(v: Verification) {
    val bad = v.overall != Overall.VERIFIED
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(v.overall.title, fontWeight = FontWeight.Bold, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Text("Application ID: ${label(v.appId, "APPLICATION ID MATCH", "APPLICATION ID MISMATCH")}")
        Text("Version: ${label(v.version, "VERSION MATCH", "VERSION MISMATCH")}")
        Text("Signing certificate: ${label(v.signature, "SIGNING CERTIFICATE MATCH", "SIGNATURE MISMATCH")}")
        Text("APK hash: ${label(v.apkHash, "APK HASH MATCH", "APK HASH MISMATCH")}")
        Text("APK size: ${label(v.size, "MATCH", "MISMATCH")}")
        Text(Verification.AUTHENTICITY_NOT_VERIFIED, style = MaterialTheme.typography.bodySmall)
        v.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun label(c: Check, ok: String, bad: String) = when (c) { Check.MATCH -> ok; Check.MISMATCH -> bad; Check.NOT_CHECKED -> "INCOMPLETE VERIFICATION (not checked)" }

@Composable
private fun ManifestFields(m: ReleaseManifest) {
    SelectionContainer {
        Column {
            listOf(
                "Publisher" to m.publisher, "Application" to m.applicationName, "Package ID" to m.packageId, "Version name" to m.versionName,
                "Version code" to m.versionCode.toString(), "APK file" to m.apkFileName, "APK size (bytes)" to m.apkSizeBytes.toString(),
                "APK SHA-256" to m.apkSha256, "Signing certificate SHA-256" to m.signingCertSha256, "Signature scheme" to m.signatureScheme,
                "Release channel" to m.releaseChannel, "Build time (UTC)" to m.buildTimestampUtc, "Schema version" to m.schemaVersion.toString(),
            ).forEach { (k, v) ->
                Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(v, fontFamily = if (v.length >= 40) FontFamily.Monospace else FontFamily.Default, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

@Composable private fun Row2(k: String, v: String) {
    Column { Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(v) }
}

@Composable private fun Hex(title: String, value: String?, what: String, onCopy: (String) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value == null) Text("Not available") else {
            SelectionContainer { Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            TextButton({ onCopy(value) }) { Text("Copy $what") }
        }
    }
}

private fun copy(context: Context, label: String, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    android.widget.Toast.makeText(context, "$label copied", android.widget.Toast.LENGTH_SHORT).show()
}

private const val HELP = "1. Download the release manifest (release-manifest.json) from an official PatronHubDevs channel, not from a source you cannot vouch for.\n" +
    "2. Tap \"Import release manifest\" and choose the file. Check the preview and import it.\n" +
    "3. Tap \"Verify installed application\". The app compares the package, version, signing certificate and the installed APK's SHA-256 with the manifest.\n" +
    "4. To check the APK file itself before installing, use tools/verify_apk.py on a computer with the manifest and the publisher's certificate fingerprint.\n\n" +
    "Limits: a matching manifest shows the install matches that manifest, not who wrote the manifest. The app cannot verify itself. " +
    "A hash mismatch can have harmless causes (split APKs, store re-signing), but then the install is not byte-identical to the manifest's APK."
