package dev.omnikit.feature.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.VideoSettings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.core.detect.DetectionResult
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.detect.ToolDetector

@Suppress("DEPRECATION")
@Composable
fun HomeScreen(
    appName: String,
    youtubeEnabled: Boolean,
    onOpenTool: (Tool, String?) -> Unit,
    onUpcomingTool: (Tool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val detector = remember(youtubeEnabled) { ToolDetector(youtubeEnabled) }

    var inputText by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            val mime = context.contentResolver.getType(uri)
            when (val detected = detector.fromMime(mime)) {
                is DetectionResult.MatchingTools -> {
                    val primary = detected.tools.first()
                    if (primary == Tool.IMAGE) {
                        onOpenTool(Tool.IMAGE, uri.toString())
                    } else {
                        onUpcomingTool(primary)
                    }
                }
                else -> feedback = "Unsupported file type"
            }
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.md, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(text = appName, style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Offline file and media workbench",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OmniMetricPill(text = "On-device", dotColor = colors.success)
        }

        // Hero moment: Smart Input Bar
        OmniCard(modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Smart input")
            Spacer(modifier = Modifier.height(spacing.xs))
            OutlinedTextField(
                value = inputText,
                onValueChange = {
                    inputText = it
                    feedback = null
                },
                placeholder = { Text("Paste a video link") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            val urlDetection = remember(inputText) { detector.fromUrl(inputText) }
            if (inputText.isNotBlank()) {
                Spacer(modifier = Modifier.height(spacing.xs))
                when (urlDetection) {
                    is DetectionResult.DownloadUrl -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OmniMetricPill(text = urlDetection.host, dotColor = colors.accentHighlight)
                            Button(
                                onClick = { onUpcomingTool(Tool.DOWNLOAD) },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Open downloader")
                            }
                        }
                    }
                    is DetectionResult.BlockedYoutubeUrl -> {
                        Text(
                            text = "YouTube links are disabled in the Play build",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }
                    else -> {
                        Text(
                            text = "Link host is not recognized",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textMuted,
                        )
                    }
                }
            }

            feedback?.let { msg ->
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = colors.error)
            }

            Spacer(modifier = Modifier.height(spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                OutlinedButton(
                    onClick = {
                        val text = clipboard.getText()?.text.orEmpty()
                        if (text.isNotBlank()) inputText = text
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Paste")
                }
                OutlinedButton(
                    onClick = {
                        filePicker.launch(arrayOf("image/*", "application/pdf", "video/*", "audio/*"))
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Pick file")
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionLabel("Tools")

            ToolTile(
                title = "Image convert and compress",
                subtitle = "JPG, PNG, WEBP, target size, resize",
                icon = Icons.Outlined.Image,
                badge = "Ready",
                ready = true,
                onClick = { onOpenTool(Tool.IMAGE, null) },
            )

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                CompactToolTile(
                    title = "PDF tools",
                    subtitle = "Merge, split, compress",
                    icon = Icons.Outlined.PictureAsPdf,
                    milestone = "M2",
                    modifier = Modifier.weight(1f),
                    onClick = { onUpcomingTool(Tool.PDF) },
                )
                CompactToolTile(
                    title = "Text scanner",
                    subtitle = "Camera, image, screen",
                    icon = Icons.Outlined.DocumentScanner,
                    milestone = "M3",
                    modifier = Modifier.weight(1f),
                    onClick = { onUpcomingTool(Tool.OCR) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                CompactToolTile(
                    title = "Video and audio",
                    subtitle = "Convert and compress",
                    icon = Icons.Outlined.VideoSettings,
                    milestone = "M4",
                    modifier = Modifier.weight(1f),
                    onClick = { onUpcomingTool(Tool.VIDEO) },
                )
                CompactToolTile(
                    title = "Downloader",
                    subtitle = if (youtubeEnabled) "YT, X, IG, TikTok, FB" else "X, IG, TikTok, FB",
                    icon = Icons.Outlined.Download,
                    milestone = "M5",
                    modifier = Modifier.weight(1f),
                    onClick = { onUpcomingTool(Tool.DOWNLOAD) },
                )
            }
        }
    }
}

@Composable
private fun ToolTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String,
    ready: Boolean,
    onClick: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    OmniCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OmniMetricPill(
                text = badge,
                dotColor = if (ready) colors.success else colors.textMuted,
            )
        }
    }
}

@Composable
private fun CompactToolTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    milestone: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(onClick = onClick, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OmniMetricPill(text = milestone)
        }
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
