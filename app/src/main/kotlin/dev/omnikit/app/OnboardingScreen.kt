package dev.omnikit.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing

@Composable
fun OnboardingScreen(
    appName: String,
    youtubeEnabled: Boolean,
    onContinue: (crashReports: Boolean, analytics: Boolean) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    var crashReports by remember { mutableStateOf(true) }
    var analytics by remember { mutableStateOf(true) }

    Scaffold { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Spacer(modifier = Modifier.height(spacing.sm))
            OmniMetricPill(text = "Offline workbench", dotColor = colors.success)
            Text(text = appName, style = MaterialTheme.typography.headlineMedium)
            Text(
                text =
                    "Convert, compress, scan, and manage files directly on your phone. " +
                        "Your files never leave this device.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            OmniCard(modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Privacy and telemetry")
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = "You can change these settings at any time. No file names, URLs, or personal data are sent.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                OnboardingToggle(
                    title = "Crash reports",
                    subtitle = "Send crash traces to fix bugs",
                    checked = crashReports,
                    onCheckedChange = { crashReports = it },
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                OnboardingToggle(
                    title = "Anonymous usage analytics",
                    subtitle = "Count completed tools without identifiers",
                    checked = analytics,
                    onCheckedChange = { analytics = it },
                )
            }

            if (youtubeEnabled) {
                OmniCard(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel("Downloader notice")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Download only content that you own or have permission to download.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { onContinue(crashReports, analytics) },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Continue")
            }
        }
    }
}

@Composable
private fun OnboardingToggle(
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
