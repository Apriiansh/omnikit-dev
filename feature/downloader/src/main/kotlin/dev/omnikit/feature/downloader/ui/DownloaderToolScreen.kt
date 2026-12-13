package dev.omnikit.feature.downloader.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.component.ToolPageSubtitle
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.feature.downloader.engine.DownloadPreset
import dev.omnikit.feature.downloader.engine.VideoInfo
import kotlinx.serialization.json.Json
import java.util.Locale

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloaderToolScreen(
    initialUrl: String?,
    youtubeEnabled: Boolean,
    onBack: () -> Unit,
    viewModel: DownloaderToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(initialUrl) {
        if (!initialUrl.isNullOrBlank()) {
            viewModel.setUrl(initialUrl)
            viewModel.fetchInfo()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Downloader") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            ToolPageSubtitle(
                if (youtubeEnabled) {
                    "Download MP4, MP3, or M4A from YouTube, Facebook, X, Threads, Instagram, and TikTok"
                } else {
                    "Download MP4, MP3, or M4A from Facebook, X, Threads, Instagram, and TikTok"
                },
            )

            OmniCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("Video link")
                    if (state.engineVersion.isNotBlank()) {
                        OmniMetricPill(text = "yt-dlp ${state.engineVersion}")
                    }
                }
                Spacer(modifier = Modifier.height(spacing.xs))
                OutlinedTextField(
                    value = state.url,
                    onValueChange = viewModel::setUrl,
                    placeholder = {
                        Text(
                            if (youtubeEnabled) {
                                "YT, FB, X, Threads, IG, or TikTok link"
                            } else {
                                "FB, X, Threads, IG, or TikTok link"
                            },
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    OutlinedButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            if (pasted.isNotBlank()) viewModel.setUrl(pasted)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Paste")
                    }
                    Button(
                        onClick = viewModel::fetchInfo,
                        enabled = state.url.isNotBlank() && !state.isFetching,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (state.isFetching) "Fetching" else "Get info")
                    }
                }
                if (state.isFetching) {
                    Spacer(modifier = Modifier.height(spacing.xs))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                state.fetchError?.let { err ->
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(err, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                }
            }

            state.info?.let { info ->
                VideoInfoCard(info)
            }

            if (state.url.isNotBlank()) {
                OmniCard(modifier = Modifier.fillMaxWidth()) {
                    SectionLabel("Format and quality")
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        DownloadPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.preset == preset,
                                onClick = { viewModel.setPreset(preset) },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                    SectionLabel("Trim before download (optional)")
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        OutlinedTextField(
                            value = state.trimStartInput,
                            onValueChange = viewModel::setTrimStart,
                            label = { Text("Start (00:00)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.trimEndInput,
                            onValueChange = viewModel::setTrimEnd,
                            label = { Text("End (00:30)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                val isRunning =
                    state.activeJob?.status == JobStatus.QUEUED ||
                        state.activeJob?.status == JobStatus.RUNNING

                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Button(
                        onClick = viewModel::startDownload,
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(if (isRunning) "Queue another" else "Download")
                    }
                    if (isRunning) {
                        OutlinedButton(
                            onClick = viewModel::cancelActiveJob,
                            modifier = Modifier.height(52.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }

            state.activeJob?.let { job ->
                DownloadJobCard(
                    job = job,
                    onOpen = viewModel::openOutput,
                    onShare = viewModel::shareOutput,
                )
            }

            OmniCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Downloader engine", style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.updateNotice ?: "Update yt-dlp if a site stops working",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = viewModel::updateEngine,
                        enabled = !state.isUpdatingEngine,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            Icons.Outlined.SystemUpdateAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(if (state.isUpdatingEngine) "Updating" else "Update")
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun VideoInfoCard(info: VideoInfo) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        if (info.thumbnail.isNotBlank()) {
            AsyncImage(
                model = info.thumbnail,
                contentDescription = info.title,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp)),
            )
            Spacer(modifier = Modifier.height(spacing.sm))
        }
        Text(
            text = info.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            if (info.uploader.isNotBlank()) OmniMetricPill(info.uploader)
            if (info.durationSec > 0) OmniMetricPill(formatSeconds(info.durationSec))
        }
    }
}

@Composable
private fun DownloadJobCard(
    job: JobEntity,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val dotColor =
        when (job.status) {
            JobStatus.DONE -> colors.success
            JobStatus.FAILED -> colors.error
            JobStatus.RUNNING, JobStatus.QUEUED -> colors.warning
            JobStatus.CANCELLED -> colors.textMuted
        }

    OmniCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Download status", style = MaterialTheme.typography.titleMedium)
            OmniMetricPill(
                text =
                    job.status.name
                        .lowercase()
                        .replaceFirstChar { it.uppercase() },
                dotColor = dotColor,
            )
        }
        if (job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED) {
            Spacer(modifier = Modifier.height(spacing.xs))
            val fraction = job.progress
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        job.outputSummary?.let { summary ->
            Spacer(modifier = Modifier.height(spacing.xs))
            OmniMetricPill(text = summary)
        }
        job.error?.let { err ->
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(err, style = MaterialTheme.typography.bodyMedium, color = colors.error)
        }
        if (job.status == JobStatus.DONE && !job.outputUrisJson.isNullOrBlank()) {
            val firstUri =
                runCatching { Json.decodeFromString<List<String>>(job.outputUrisJson!!).firstOrNull() }
                    .getOrNull()
            if (firstUri != null) {
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    OutlinedButton(
                        onClick = { onOpen(firstUri) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Open")
                    }
                    OutlinedButton(
                        onClick = { onShare(firstUri) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Share")
                    }
                }
            }
        }
    }
}

private fun formatSeconds(totalSec: Int): String {
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
