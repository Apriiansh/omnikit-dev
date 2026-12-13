package dev.omnikit.feature.image.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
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
import dev.omnikit.feature.image.engine.CompressionMode
import dev.omnikit.feature.image.engine.EditToolMode
import dev.omnikit.feature.image.engine.ImageFormat
import dev.omnikit.feature.image.engine.ResizeMode
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageToolScreen(
    initialUri: String?,
    onBack: () -> Unit,
    viewModel: ImageToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.selectImage(uri)
        }

    LaunchedEffect(initialUri) {
        if (!initialUri.isNullOrBlank()) {
            viewModel.selectImage(Uri.parse(initialUri))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Image") },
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
                    .verticalScroll(
                        state = rememberScrollState(),
                        enabled = state.editor.toolMode == EditToolMode.NONE,
                    ).padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            ToolPageSubtitle("Crop, remove background, blur or draw, and convert JPG, PNG, or WEBP")

            SourceImageCard(
                selected = state.selected,
                onPick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )

            if (state.selected != null) {
                ImageEditorSection(
                    edit = state.options.edit,
                    editor = state.editor,
                    onAction = viewModel::onEditAction,
                )

                FormatSection(
                    selected = state.options.format,
                    onSelect = viewModel::setFormat,
                )

                CompressionSection(
                    state = state,
                    onModeChange = viewModel::setCompressionMode,
                    onQualityChange = viewModel::setQuality,
                    onTargetKbChange = viewModel::setTargetKbText,
                )

                ResizeSection(
                    state = state,
                    onModeChange = viewModel::setResizeMode,
                    onScaleChange = viewModel::setScalePercent,
                    onWidthChange = viewModel::setWidthText,
                    onHeightChange = viewModel::setHeightText,
                    onKeepAspectChange = viewModel::setKeepAspectRatio,
                )

                val isRunning =
                    state.activeJob?.status == JobStatus.QUEUED ||
                        state.activeJob?.status == JobStatus.RUNNING

                Button(
                    onClick = viewModel::startJob,
                    enabled = !isRunning,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (isRunning) "Processing" else "Convert and save")
                }

                state.activeJob?.let { job ->
                    ActiveJobCard(
                        job = job,
                        beforeUri = state.selected?.uri,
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
private fun SourceImageCard(
    selected: SelectedImageInfo?,
    onPick: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
        if (selected == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    Text("Select an image", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "JPG, PNG, WEBP, or HEIC",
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
                AsyncImage(
                    model = selected.uri,
                    contentDescription = selected.displayName,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = selected.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        if (selected.sizeBytes > 0) {
                            OmniMetricPill(text = formatFileSize(selected.sizeBytes))
                        }
                        selected.dimensions?.let { dims ->
                            OmniMetricPill(text = "${dims.width}×${dims.height}")
                        }
                        OmniMetricPill(text = "EXIF stripped")
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatSection(
    selected: ImageFormat,
    onSelect: (ImageFormat) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Output format")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            ImageFormat.entries.forEach { format ->
                FilterChip(
                    selected = selected == format,
                    onClick = { onSelect(format) },
                    label = { Text(format.label) },
                )
            }
        }
    }
}

@Composable
private fun CompressionSection(
    state: ImageToolUiState,
    onModeChange: (CompressionMode) -> Unit,
    onQualityChange: (Int) -> Unit,
    onTargetKbChange: (String) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Compression")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            FilterChip(
                selected = state.options.compressionMode == CompressionMode.QUALITY,
                onClick = { onModeChange(CompressionMode.QUALITY) },
                label = { Text("Quality") },
            )
            FilterChip(
                selected = state.options.compressionMode == CompressionMode.TARGET_SIZE,
                onClick = { onModeChange(CompressionMode.TARGET_SIZE) },
                label = { Text("Target size") },
            )
        }
        Spacer(modifier = Modifier.height(spacing.sm))
        if (state.options.compressionMode == CompressionMode.QUALITY) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Quality level", style = MaterialTheme.typography.bodyMedium)
                OmniMetricPill(text = "${state.options.quality}%")
            }
            Slider(
                value = state.options.quality.toFloat(),
                onValueChange = { onQualityChange(it.roundToInt()) },
                valueRange = 10f..100f,
            )
        } else {
            OutlinedTextField(
                value = state.targetKbInput,
                onValueChange = onTargetKbChange,
                label = { Text("Max file size (KB)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ResizeSection(
    state: ImageToolUiState,
    onModeChange: (ResizeMode) -> Unit,
    onScaleChange: (Int) -> Unit,
    onWidthChange: (String) -> Unit,
    onHeightChange: (String) -> Unit,
    onKeepAspectChange: (Boolean) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Resize")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            FilterChip(
                selected = state.options.resizeMode == ResizeMode.ORIGINAL,
                onClick = { onModeChange(ResizeMode.ORIGINAL) },
                label = { Text("Original") },
            )
            FilterChip(
                selected = state.options.resizeMode == ResizeMode.PERCENT,
                onClick = { onModeChange(ResizeMode.PERCENT) },
                label = { Text("Scale %") },
            )
            FilterChip(
                selected = state.options.resizeMode == ResizeMode.PIXELS,
                onClick = { onModeChange(ResizeMode.PIXELS) },
                label = { Text("Pixels") },
            )
        }

        when (state.options.resizeMode) {
            ResizeMode.ORIGINAL -> Unit
            ResizeMode.PERCENT -> {
                Spacer(modifier = Modifier.height(spacing.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Scale", style = MaterialTheme.typography.bodyMedium)
                    OmniMetricPill(text = "${state.options.scalePercent}%")
                }
                Slider(
                    value = state.options.scalePercent.toFloat(),
                    onValueChange = { onScaleChange(it.roundToInt()) },
                    valueRange = 10f..200f,
                )
            }
            ResizeMode.PIXELS -> {
                Spacer(modifier = Modifier.height(spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    OutlinedTextField(
                        value = state.widthInput,
                        onValueChange = onWidthChange,
                        label = { Text("Width (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = state.heightInput,
                        onValueChange = onHeightChange,
                        label = { Text("Height (px)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = spacing.xs),
                ) {
                    Checkbox(
                        checked = state.options.keepAspectRatio,
                        onCheckedChange = onKeepAspectChange,
                    )
                    Text("Keep aspect ratio", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ActiveJobCard(
    job: JobEntity,
    beforeUri: Uri?,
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
            Spacer(modifier = Modifier.height(spacing.sm))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (job.status == JobStatus.DONE && beforeUri != null && firstUri != null) {
            Spacer(modifier = Modifier.height(spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AsyncImage(
                        model = beforeUri,
                        contentDescription = "Before",
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                    )
                    Text("Before", style = MaterialTheme.typography.labelMedium, color = colors.textMuted)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AsyncImage(
                        model = Uri.parse(firstUri),
                        contentDescription = "After",
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                    )
                    Text("After", style = MaterialTheme.typography.labelMedium, color = colors.accentHighlight)
                }
            }
            if (beforeBytes > 0L && afterBytes > 0L) {
                Spacer(modifier = Modifier.height(spacing.sm))
                BeforeAfterSizeMeter(beforeBytes = beforeBytes, afterBytes = afterBytes)
            }
        } else {
            job.outputSummary?.let { summary ->
                Spacer(modifier = Modifier.height(spacing.sm))
                OmniMetricPill(text = summary)
            }
        }

        job.error?.let { err ->
            Spacer(modifier = Modifier.height(spacing.sm))
            Text(err, style = MaterialTheme.typography.bodyMedium, color = colors.error)
        }

        if (job.status == JobStatus.DONE && firstUri != null) {
            Spacer(modifier = Modifier.height(spacing.sm))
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
