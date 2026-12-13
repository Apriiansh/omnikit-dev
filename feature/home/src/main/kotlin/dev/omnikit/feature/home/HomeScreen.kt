package dev.omnikit.feature.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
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
                    if (primary == Tool.IMAGE || primary == Tool.PDF || primary == Tool.VIDEO) {
                        onOpenTool(primary, uri.toString())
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
                .padding(horizontal = spacing.md, vertical = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = appName, style = MaterialTheme.typography.headlineMedium)
            OmniMetricPill(text = "On-device", dotColor = colors.success)
        }

        // Smart Input bar
        OmniCard(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = inputText,
                onValueChange = {
                    inputText = it
                    feedback = null
                },
                placeholder = { Text("Paste a link or pick a file") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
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
                                onClick = { onOpenTool(Tool.DOWNLOAD, urlDetection.url) },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Open")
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
                    shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Pick file")
                }
            }
        }

        // Clean 2-column tool grid (descriptions live inside each tool page)
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionLabel("Tools")

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GridToolTile(
                    title = "Image",
                    icon = Icons.Outlined.Image,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenTool(Tool.IMAGE, null) },
                )
                GridToolTile(
                    title = "PDF",
                    icon = Icons.Outlined.PictureAsPdf,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenTool(Tool.PDF, null) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GridToolTile(
                    title = "Text scan",
                    icon = Icons.Outlined.DocumentScanner,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenTool(Tool.OCR, null) },
                )
                GridToolTile(
                    title = "Video",
                    icon = Icons.Outlined.VideoSettings,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenTool(Tool.VIDEO, null) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GridToolTile(
                    title = "Downloader",
                    icon = Icons.Outlined.Download,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenTool(Tool.DOWNLOAD, null) },
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GridToolTile(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    OmniCard(
        onClick = onClick,
        modifier = modifier,
        contentPadding = spacing.md,
        cornerRadius = 20.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceRaised),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(spacing.sm))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}
