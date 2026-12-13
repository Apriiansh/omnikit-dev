package dev.omnikit.feature.media.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoFile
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.designsystem.component.BeforeAfterSizeMeter
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.component.ToolPageSubtitle
import dev.omnikit.core.designsystem.format.formatFileSize
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.feature.media.engine.AudioCodec
import dev.omnikit.feature.media.engine.MediaContainer
import dev.omnikit.feature.media.engine.RateControlMode
import dev.omnikit.feature.media.engine.ResolutionPreset
import dev.omnikit.feature.media.engine.VideoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaToolScreen(
    initialUri: String?,
    onBack: () -> Unit,
    viewModel: MediaToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.selectMedia(uri)
        }

    LaunchedEffect(initialUri) {
        if (!initialUri.isNullOrBlank()) {
            viewModel.selectMedia(Uri.parse(initialUri))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video and audio") },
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
            ToolPageSubtitle("Convert, compress, trim, or extract audio using hardware encoders")

            if (!state.ffmpegReady) {
                OmniCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionLabel("FFmpeg binary pending")
                        OmniMetricPill(text = "LGPL", dotColor = colors.warning)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text =
                            "Build libffmpeg.so with the GitHub Actions workflow in " +
                                ".github/workflows/build-ffmpeg.yml and place it in feature/media/src/main/jniLibs/.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SourceMediaCard(
                selected = state.selected,
                onPick = { picker.launch(arrayOf("video/*", "audio/*")) },
            )

            if (state.selected != null) {
                ContainerCard(
                    state = state,
                    onContainer = viewModel::setContainer,
                    onAudioOnly = viewModel::setAudioOnly,
                )

                val isAudio = state.options.audioOnly || state.options.container.isAudioOnly
                if (!isAudio) {
                    VideoControlsCard(
                        state = state,
                        onCodec = viewModel::setVideoCodec,
                        onResolution = viewModel::setResolution,
                        onRateControl = viewModel::setRateControl,
                        onBitrate = viewModel::setBitrateText,
                        onTargetMb = viewModel::setTargetMbText,
                        onFps = viewModel::setFps,
                    )
                }

                AudioControlsCard(
                    state = state,
                    onAudioCodec = viewModel::setAudioCodec,
                    onAudioBitrate = viewModel::setAudioBitrate,
                )

                TrimCard(
                    start = state.trimStartInput,
                    end = state.trimEndInput,
                    onStart = viewModel::setTrimStart,
                    onEnd = viewModel::setTrimEnd,
                )

                val isRunning =
                    state.activeJob?.status == JobStatus.QUEUED ||
                        state.activeJob?.status == JobStatus.RUNNING

                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Button(
                        onClick = viewModel::startJob,
                        enabled = !isRunning,
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (isRunning) "Encoding" else "Convert and save")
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

                state.activeJob?.let { job ->
                    MediaJobResultCard(
                        job = job,
                        beforeBytes = state.selected?.sizeBytes ?: 0L,
                        onOpen = viewModel::openOutput,
                        onShare = viewModel::shareOutput,
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.md))
        }
    }
}

@Composable
private fun SourceMediaCard(
    selected: SelectedMediaInfo?,
    onPick: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val context = LocalContext.current
    var frameBitmap by remember(selected?.uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(selected?.uri) {
        val uri = selected?.uri
        frameBitmap =
            if (uri != null && selected.probe.width != null) {
                withContext(Dispatchers.IO) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(context, uri)
                        mmr.getFrameAtTime(0L)
                    } catch (_: RuntimeException) {
                        null
                    } finally {
                        runCatching { mmr.release() }
                    }
                }
            } else {
                null
            }
    }

    OmniCard(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
        if (selected == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    Icons.Outlined.VideoFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    Text("Select a video or audio file", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "MP4, MKV, MOV, WEBM, MP3, M4A, WAV",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                frameBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = selected.displayName,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp)),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selected.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        if (selected.sizeBytes > 0) OmniMetricPill(formatFileSize(selected.sizeBytes))
                        if (selected.probe.durationMs > 0) {
                            OmniMetricPill(formatDuration(selected.probe.durationMs))
                        }
                        if (selected.probe.width != null && selected.probe.height != null) {
                            OmniMetricPill("${selected.probe.width}×${selected.probe.height}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContainerCard(
    state: MediaToolUiState,
    onContainer: (MediaContainer) -> Unit,
    onAudioOnly: (Boolean) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Output container")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            MediaContainer.entries.forEach { c ->
                FilterChip(
                    selected = state.options.container == c,
                    onClick = { onContainer(c) },
                    label = { Text(c.label) },
                )
            }
        }
        if (state.options.container == MediaContainer.WEBM) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "WEBM encoding can be slow on phones without hardware VP8/VP9 encoders.",
                style = MaterialTheme.typography.bodyMedium,
                color = LocalOmniColors.current.warning,
            )
        }
        if (!state.options.container.isAudioOnly) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Audio only (strip video)", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = state.options.audioOnly, onCheckedChange = onAudioOnly)
            }
        }
    }
}

@Composable
private fun VideoControlsCard(
    state: MediaToolUiState,
    onCodec: (VideoCodec) -> Unit,
    onResolution: (ResolutionPreset) -> Unit,
    onRateControl: (RateControlMode) -> Unit,
    onBitrate: (String) -> Unit,
    onTargetMb: (String) -> Unit,
    onFps: (Int?) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Video settings")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            VideoCodec.entries.forEach { codec ->
                FilterChip(
                    selected = state.options.videoCodec == codec,
                    onClick = { onCodec(codec) },
                    label = { Text(codec.label) },
                )
            }
        }

        if (state.options.videoCodec != VideoCodec.COPY) {
            Spacer(modifier = Modifier.height(spacing.sm))
            Text("Resolution", style = MaterialTheme.typography.bodyMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                ResolutionPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = state.options.resolution == preset,
                        onClick = { onResolution(preset) },
                        label = { Text(preset.label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))
            Text("Frame rate", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                listOf(null to "Original", 60 to "60 fps", 30 to "30 fps", 24 to "24 fps").forEach { (fps, label) ->
                    FilterChip(
                        selected = state.options.fps == fps,
                        onClick = { onFps(fps) },
                        label = { Text(label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                RateControlMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.options.rateControlMode == mode,
                        onClick = { onRateControl(mode) },
                        label = { Text(mode.label) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing.xs))
            if (state.options.rateControlMode == RateControlMode.BITRATE) {
                OutlinedTextField(
                    value = state.bitrateInput,
                    onValueChange = onBitrate,
                    label = { Text("Video bitrate (kbps)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = state.targetMbInput,
                    onValueChange = onTargetMb,
                    label = { Text("Target file size (MB)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AudioControlsCard(
    state: MediaToolUiState,
    onAudioCodec: (AudioCodec) -> Unit,
    onAudioBitrate: (Int) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Audio settings")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            AudioCodec.entries.forEach { codec ->
                FilterChip(
                    selected = state.options.audioCodec == codec,
                    onClick = { onAudioCodec(codec) },
                    label = { Text(codec.label) },
                )
            }
        }
        if (state.options.audioCodec != AudioCodec.COPY) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                listOf(96, 128, 192, 320).forEach { kbps ->
                    FilterChip(
                        selected = state.options.audioBitrateKbps == kbps,
                        onClick = { onAudioBitrate(kbps) },
                        label = { Text("${kbps}k") },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrimCard(
    start: String,
    end: String,
    onStart: (String) -> Unit,
    onEnd: (String) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Trim (optional)")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            OutlinedTextField(
                value = start,
                onValueChange = onStart,
                label = { Text("Start (00:00)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = end,
                onValueChange = onEnd,
                label = { Text("End (00:30)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MediaJobResultCard(
    job: JobEntity,
    beforeBytes: Long,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val context = LocalContext.current
    val dotColor =
        when (job.status) {
            JobStatus.DONE -> colors.success
            JobStatus.FAILED -> colors.error
            JobStatus.RUNNING, JobStatus.QUEUED -> colors.warning
            JobStatus.CANCELLED -> colors.textMuted
        }
    val firstUri =
        remember(job.outputUrisJson) {
            job.outputUrisJson?.let { raw ->
                runCatching { Json.decodeFromString<List<String>>(raw).firstOrNull() }.getOrNull()
            }
        }
    var afterBytes by remember(firstUri) { mutableStateOf(0L) }
    LaunchedEffect(firstUri) {
        if (firstUri != null) {
            afterBytes =
                runCatching {
                    context.contentResolver.openAssetFileDescriptor(Uri.parse(firstUri), "r")?.use { it.length } ?: 0L
                }.getOrDefault(0L)
        }
    }

    OmniCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Result", style = MaterialTheme.typography.titleMedium)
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
        if (job.status == JobStatus.DONE && beforeBytes > 0L && afterBytes > 0L) {
            Spacer(modifier = Modifier.height(spacing.sm))
            BeforeAfterSizeMeter(beforeBytes = beforeBytes, afterBytes = afterBytes)
        } else {
            job.outputSummary?.let { summary ->
                Spacer(modifier = Modifier.height(spacing.xs))
                OmniMetricPill(text = summary)
            }
        }
        job.error?.let { err ->
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(err, style = MaterialTheme.typography.bodyMedium, color = colors.error)
        }
        if (job.status == JobStatus.DONE && firstUri != null) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                OutlinedButton(
                    onClick = { onOpen(firstUri) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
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
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
