package dev.omnikit.feature.watermark.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.ToolPageSubtitle
import dev.omnikit.core.designsystem.format.formatFileSize
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.core.designsystem.theme.OmniKitTheme
import dev.omnikit.core.designsystem.theme.OmniPreviews
import dev.omnikit.feature.watermark.engine.WatermarkCanvasRenderer
import dev.omnikit.feature.watermark.engine.WatermarkSpec
import kotlinx.serialization.json.Json

@Composable
fun WatermarkToolScreen(
    initialUri: String?,
    onBack: () -> Unit,
    viewModel: WatermarkToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)) { uris ->
            if (uris.isNotEmpty()) viewModel.selectImages(uris)
        }

    LaunchedEffect(initialUri) {
        if (!initialUri.isNullOrBlank()) {
            viewModel.selectImages(listOf(Uri.parse(initialUri)))
        }
    }

    WatermarkToolContent(
        state = state,
        onBack = onBack,
        onPickImages = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onAction = viewModel::onAction,
        onStartJob = viewModel::startJob,
        onOpenOutput = viewModel::openOutput,
        onShareOutput = viewModel::shareOutput,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatermarkToolContent(
    state: WatermarkUiState,
    onBack: () -> Unit,
    onPickImages: () -> Unit,
    onAction: (WatermarkAction) -> Unit,
    onStartJob: () -> Unit,
    onOpenOutput: (String) -> Unit,
    onShareOutput: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalOmniSpacing.current

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Watermark") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.selectedImages.isNotEmpty()) {
                        TextButton(onClick = onPickImages) {
                            Text("Change")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.selectedImages.isEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = spacing.md, vertical = spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                ToolPageSubtitle(
                    "Stamp custom text across photos, art, ID cards, or documents with automatic EXIF strip",
                )
                EmptySourcePickerCard(onPick = onPickImages)
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
            ) {
                // Pinned fixed-height preview dock stays visible while scrolling and never jumps while typing.
                PinnedWatermarkPreviewDock(
                    selectedImages = state.selectedImages,
                    bitmap = state.previewBitmap,
                    isLoading = state.isLoadingPreview,
                    error = state.previewError,
                    spec = state.spec,
                )

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = spacing.md, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    WatermarkTextCard(spec = state.spec, onAction = onAction)
                    WatermarkLayoutCard(spec = state.spec, onAction = onAction)
                    WatermarkStyleCard(spec = state.spec, onAction = onAction)

                    val isRunning =
                        state.activeJob?.status == JobStatus.QUEUED ||
                            state.activeJob?.status == JobStatus.RUNNING

                    Button(
                        onClick = onStartJob,
                        enabled = !isRunning && state.spec.text.isNotBlank(),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        val label =
                            when {
                                isRunning -> "Applying watermark"
                                state.selectedImages.size > 1 -> "Watermark ${state.selectedImages.size} images"
                                else -> "Apply watermark and save"
                            }
                        Text(label)
                    }

                    state.activeJob?.let { job ->
                        WatermarkResultCard(
                            job = job,
                            onOpen = onOpenOutput,
                            onShare = onShareOutput,
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.md))
                }
            }
        }
    }
}

@Composable
private fun EmptySourcePickerCard(onPick: () -> Unit) {
    val spacing = LocalOmniSpacing.current
    OmniCard(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.BrandingWatermark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Select photos, art, or ID cards", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pick 1 or up to 20 images (JPG, PNG, WEBP, HEIC)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PinnedWatermarkPreviewDock(
    selectedImages: List<SelectedWatermarkImage>,
    bitmap: Bitmap?,
    isLoading: Boolean,
    error: String?,
    spec: WatermarkSpec,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val first = selectedImages.first()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md, vertical = spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            if (selectedImages.size == 1) {
                                first.displayName
                            } else {
                                "${selectedImages.size} images selected"
                            },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (selectedImages.size == 1 && first.sizeBytes > 0) {
                            OmniMetricPill(text = formatFileSize(first.sizeBytes))
                        }
                        OmniMetricPill(text = "EXIF stripped")
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.35f, 3.5f)
                        Box(
                            modifier =
                                Modifier
                                    .aspectRatio(aspect, matchHeightConstraintsFirst = true),
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Watermark preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawIntoCanvas { canvas ->
                                    WatermarkCanvasRenderer.drawWatermark(
                                        canvas = canvas.nativeCanvas,
                                        width = size.width,
                                        height = size.height,
                                        spec = spec,
                                    )
                                }
                            }
                        }
                    }

                    if (isLoading) {
                        LinearProgressIndicator(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter),
                        )
                    }
                }

                error?.let { msg ->
                    Text(text = msg, style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
            }
            HorizontalDivider(color = colors.hairline)
        }
    }
}

@Composable
private fun WatermarkResultCard(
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
    val firstUri =
        remember(job.outputUrisJson) {
            job.outputUrisJson?.let { raw ->
                runCatching { Json.decodeFromString<List<String>>(raw).firstOrNull() }.getOrNull()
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

        job.outputSummary?.let { summary ->
            Spacer(modifier = Modifier.height(spacing.sm))
            OmniMetricPill(text = summary)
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

@OmniPreviews
@Composable
private fun WatermarkToolScreenPreview() {
    val sampleBitmap =
        remember {
            Bitmap.createBitmap(480, 300, Bitmap.Config.ARGB_8888).apply {
                eraseColor(0xFF475569.toInt())
            }
        }
    OmniKitTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            WatermarkToolContent(
                state =
                    WatermarkUiState(
                        selectedImages =
                            listOf(
                                SelectedWatermarkImage(
                                    uri = Uri.EMPTY,
                                    displayName = "sample_photo.jpg",
                                    sizeBytes = 1_450_000L,
                                ),
                            ),
                        previewBitmap = sampleBitmap,
                        spec = WatermarkSpec(text = "VERIFICATION ONLY\n26/12/2026"),
                    ),
                onBack = {},
                onPickImages = {},
                onAction = {},
                onStartJob = {},
                onOpenOutput = {},
                onShareOutput = {},
                modifier = Modifier.safeDrawingPadding(),
            )
        }
    }
}
