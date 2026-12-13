package dev.omnikit.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.omnikit.core.data.prefs.ThemeMode
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing

@Composable
fun SettingsScreen(
    versionName: String,
    flavorLabel: String,
    youtubeEnabled: Boolean,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current
    val context = LocalContext.current
    var folderInput by remember { mutableStateOf(prefs.outputSubfolder) }

    LaunchedEffect(prefs.outputSubfolder) {
        folderInput = prefs.outputSubfolder
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Appearance")
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }
        }

        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Output folder")
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Saved under Pictures, Movies, Music, and Documents",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(spacing.xs))
            OutlinedTextField(
                value = folderInput,
                onValueChange = {
                    folderInput = it
                    viewModel.setOutputSubfolder(it)
                },
                singleLine = true,
                label = { Text("Subfolder name") },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Privacy and telemetry")
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "All file processing runs on this device. Telemetry never includes file names, URLs, or personal data.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            ToggleRow(
                title = "Crash reports",
                subtitle = "Send crash traces to help fix bugs",
                checked = prefs.crashReportsEnabled,
                onCheckedChange = viewModel::setCrashReports,
            )
            Spacer(modifier = Modifier.height(spacing.xs))
            ToggleRow(
                title = "Anonymous usage analytics",
                subtitle = "Count tool completions without identifiers",
                checked = prefs.analyticsEnabled,
                onCheckedChange = viewModel::setAnalytics,
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            OutlinedButton(
                onClick = {
                    val url = "https://apriiansh.github.io/omnikit-dev/privacy-policy.html"
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                },
            ) {
                Text("Read privacy policy")
            }
        }

        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Open-source licenses")
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text =
                    "Uses FFmpeg (LGPL-2.1, no GPL components, built from native-build/ffmpeg/build-android.sh), " +
                        "PdfBox-Android (Apache-2.0), CameraX (Apache-2.0), Coil (Apache-2.0), and ML Kit.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Build")
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                OmniMetricPill(text = "v$versionName")
                OmniMetricPill(text = flavorLabel)
                OmniMetricPill(text = if (youtubeEnabled) "YT enabled" else "YT off")
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
