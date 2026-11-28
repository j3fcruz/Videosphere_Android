package com.patronhubdevs.videosphere.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.BuildConfig
import com.patronhubdevs.videosphere.core.about.PublisherIdentity
import com.patronhubdevs.videosphere.core.about.ReleaseNotes
import java.time.Year

/** Settings > About, per the PatronHubDevs About Signature standard 1.1. Works fully offline; links open in the default browser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = BuildConfig.VERSION_NAME
    val notes = ReleaseNotes.forVersion(version)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("About") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Header("Application")
            Info("Application", "PatronHubDevs VideoSphere")
            Info("Version", version)
            Info("Build number", BuildConfig.VERSION_CODE.toString())
            Info("Publisher", PublisherIdentity.NAME)
            Info("Package", context.packageName)
            Info("Build type", BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() })

            Header("Device")
            Info("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")

            Header("Technology")
            Info("LibVLC", BuildConfig.LIBVLC_VERSION)
            Text(
                "Bundled LibVLC library version. Licence: LGPL-2.1+. VideoSphere contains no VLC application code.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Header("What's new in $version")
            if (notes.isEmpty()) {
                Text("No release notes recorded for this version.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            } else {
                notes.groupBy { it.kind }.forEach { (kind, items) ->
                    Text(kind.title, Modifier.padding(16.dp, 8.dp, 16.dp, 2.dp), style = MaterialTheme.typography.labelLarge)
                    items.forEach { Text("\u2022 ${it.text}", Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
                }
            }

            IntegritySection()

            if (PublisherIdentity.isSafeHttps(PublisherIdentity.PRODUCT_WEBSITE)) {
                Header(PublisherIdentity.PRODUCT_WEBSITE_LABEL)
                LinkRow(PublisherIdentity.PRODUCT_WEBSITE) { open(context, PublisherIdentity.PRODUCT_WEBSITE) }
            }
            Header(PublisherIdentity.WEBSITE_LABEL)
            LinkRow(PublisherIdentity.WEBSITE) { open(context, PublisherIdentity.WEBSITE) }

            HorizontalDivider(Modifier.padding(top = 24.dp))
            Text(
                PublisherIdentity.copyright(Year.now().value),
                Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun open(context: android.content.Context, url: String) {
    if (!PublisherIdentity.isSafeHttps(url)) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing to open. The URL stays visible on screen.
    }
}

@Composable
private fun Header(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun LinkRow(url: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open $url in browser", onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(url, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    }
}
