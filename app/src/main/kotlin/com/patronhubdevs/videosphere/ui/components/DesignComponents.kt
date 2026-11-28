package com.patronhubdevs.videosphere.ui.components

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.patronhubdevs.videosphere.ui.theme.LocalStatusColors

/** 4 dp spacing scale. Use these instead of ad-hoc numbers. */
object Spacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 48.dp
}

enum class StatusKind { SUCCESS, WARNING, INFO, ERROR }

/** Status pill: icon + text (never colour alone), using the semantic status colours. */
@Composable
fun StatusChip(kind: StatusKind, text: String, modifier: Modifier = Modifier) {
    val s = LocalStatusColors.current; val c = MaterialTheme.colorScheme
    val (bg, fg, icon) = when (kind) {
        StatusKind.SUCCESS -> Triple(s.successContainer, s.onSuccessContainer, Icons.Rounded.CheckCircle)
        StatusKind.WARNING -> Triple(s.warningContainer, s.onWarningContainer, Icons.Rounded.Warning)
        StatusKind.INFO -> Triple(s.infoContainer, s.onInfoContainer, Icons.Rounded.Info)
        StatusKind.ERROR -> Triple(c.errorContainer, c.onErrorContainer, Icons.Rounded.Error)
    }
    Surface(modifier, shape = RoundedCornerShape(50), color = bg, contentColor = fg) {
        Row(Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Icon(icon, contentDescription = null, Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Section title with a divider; announced as a heading by screen readers. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        HorizontalDivider(Modifier.padding(top = Spacing.xs), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            title, Modifier.semantics { heading() }.padding(Spacing.md, Spacing.sm, Spacing.md, Spacing.xxs),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Label/value pair. Value wraps instead of truncating so long values stay readable at large font sizes. */
@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = Spacing.md, vertical = Spacing.xxs), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(132.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Settings row where the whole row toggles and TalkBack announces one "switch" control (the Switch itself is not a separate
 * focus target). Use for every on/off preference.
 */
@Composable
fun SettingsToggleRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

/** True when the user turned system animations off (Developer options / Remove animations). Skip decorative motion then. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        try { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (_: Exception) { false }
    }
}
