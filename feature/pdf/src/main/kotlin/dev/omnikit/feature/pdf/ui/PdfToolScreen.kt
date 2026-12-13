package dev.omnikit.feature.pdf.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import dev.omnikit.feature.pdf.engine.PdfCompressPreset
import dev.omnikit.feature.pdf.engine.PdfOperation
import dev.omnikit.feature.pdf.engine.PdfPageSize
import kotlinx.serialization.json.Json
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolScreen(
    initialUri: String?,
    onBack: () -> Unit,
    viewModel: PdfToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current

    val pdfMultiPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            viewModel.addFiles(uris, replace = state.operation != PdfOperation.MERGE)
        }
    val pdfSinglePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.addFiles(listOf(uri), replace = true)
        }
    val imageMultiPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
            viewModel.addFiles(uris, replace = false)
        }

    LaunchedEffect(initialUri) {
        if (!initialUri.isNullOrBlank()) {
            viewModel.setOperation(PdfOperation.COMPRESS)
            viewModel.addFiles(listOf(Uri.parse(initialUri)), replace = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PDF") },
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
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            ToolPageSubtitle("Merge, split, convert images to PDF, compress, or reorder pages")

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                PdfOperation.entries.forEach { op ->
                    FilterChip(
                        selected = state.operation == op,
                        onClick = { viewModel.setOperation(op) },
                        label = { Text(op.label) },
                    )
                }
            }

            if (state.operation == PdfOperation.ORGANIZE && state.files.isNotEmpty() && state.pages.isNotEmpty()) {
                VisualPageGridContent(
                    state = state,
                    onPickPdf = { pdfSinglePicker.launch(arrayOf("application/pdf")) },
                    onLoadThumbnail = viewModel::loadThumbnail,
                    onMovePage = viewModel::movePage,
                    onRotatePage = viewModel::rotatePage,
                    onDeletePage = viewModel::deletePage,
                    onRun = viewModel::startJob,
                    onOpen = viewModel::openOutput,
                    onShare = viewModel::shareOutput,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    FilePickerCard(
                        state = state,
                        onPick = {
                            when (state.operation) {
                                PdfOperation.MERGE -> pdfMultiPicker.launch(arrayOf("application/pdf"))
                                PdfOperation.IMAGES_TO_PDF ->
                                    imageMultiPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                else -> pdfSinglePicker.launch(arrayOf("application/pdf"))
                            }
                        },
                        onMoveFile = viewModel::moveFile,
                        onRemoveFile = viewModel::removeFile,
                    )

                    if (state.files.isNotEmpty()) {
                        OperationOptionsCard(
                            state = state,
                            onSplitRange = viewModel::setSplitRange,
                            onSplitEachPage = viewModel::setSplitEachPage,
                            onPageSize = viewModel::setPageSize,
                            onCompressPreset = viewModel::setCompressPreset,
                        )

                        val canRun =
                            when (state.operation) {
                                PdfOperation.MERGE -> state.files.size >= 2
                                else -> state.files.isNotEmpty()
                            }
                        val isRunning =
                            state.activeJob?.status == JobStatus.QUEUED ||
                                state.activeJob?.status == JobStatus.RUNNING

                        Button(
                            onClick = viewModel::startJob,
                            enabled = canRun && !isRunning,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (isRunning) "Processing" else "Run ${state.operation.label.lowercase()}")
                        }
                    }

                    state.activeJob?.let { job ->
                        PdfJobResultCard(
                            job = job,
                            beforeBytes = state.files.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                            onOpen = viewModel::openOutput,
                            onShare = viewModel::shareOutput,
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.md))
                }
            }
        }
    }
}

@Composable
private fun FilePickerCard(
    state: PdfToolUiState,
    onPick: () -> Unit,
    onMoveFile: (Int, Int) -> Unit,
    onRemoveFile: (Int) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val isMulti = state.operation == PdfOperation.MERGE || state.operation == PdfOperation.IMAGES_TO_PDF

    OmniCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(if (state.operation == PdfOperation.IMAGES_TO_PDF) "Images" else "PDF input")
            OutlinedButton(onClick = onPick, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text(if (state.files.isEmpty() || !isMulti) "Select" else "Add")
            }
        }

        if (state.files.isEmpty()) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Icon(
                    Icons.Outlined.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text =
                        when (state.operation) {
                            PdfOperation.MERGE -> "Select 2 or more PDF files"
                            PdfOperation.IMAGES_TO_PDF -> "Select 1 or more images"
                            else -> "Select a PDF file"
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Spacer(modifier = Modifier.height(spacing.xs))
            state.files.forEachIndexed { idx, file ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (file.sizeBytes > 0) OmniMetricPill(formatFileSize(file.sizeBytes))
                            if (file.pageCount > 0) OmniMetricPill("${file.pageCount} pages")
                        }
                    }
                    if (isMulti && state.files.size > 1) {
                        IconButton(onClick = { onMoveFile(idx, idx - 1) }, enabled = idx > 0) {
                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up")
                        }
                        IconButton(
                            onClick = { onMoveFile(idx, idx + 1) },
                            enabled = idx < state.files.lastIndex,
                        ) {
                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down")
                        }
                    }
                    IconButton(onClick = { onRemoveFile(idx) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove")
                    }
                }
            }
        }
    }
}

@Composable
private fun OperationOptionsCard(
    state: PdfToolUiState,
    onSplitRange: (String) -> Unit,
    onSplitEachPage: (Boolean) -> Unit,
    onPageSize: (PdfPageSize) -> Unit,
    onCompressPreset: (PdfCompressPreset) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    when (state.operation) {
        PdfOperation.SPLIT -> {
            OmniCard(modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Page range")
                Spacer(modifier = Modifier.height(spacing.xs))
                OutlinedTextField(
                    value = state.splitRange,
                    onValueChange = onSplitRange,
                    placeholder = { Text("Example: 1-3, 5, 8-10 (empty = all)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = spacing.xs),
                ) {
                    Checkbox(checked = state.splitEachPage, onCheckedChange = onSplitEachPage)
                    Text("Save each page as its own PDF", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        PdfOperation.IMAGES_TO_PDF -> {
            OmniCard(modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Page size")
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    PdfPageSize.entries.forEach { size ->
                        FilterChip(
                            selected = state.pageSize == size,
                            onClick = { onPageSize(size) },
                            label = { Text(size.label) },
                        )
                    }
                }
            }
        }
        PdfOperation.COMPRESS -> {
            OmniCard(modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Compression preset")
                Spacer(modifier = Modifier.height(spacing.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    PdfCompressPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.compressPreset == preset,
                            onClick = { onCompressPreset(preset) },
                            label = { Text(preset.label) },
                        )
                    }
                }
            }
        }
        PdfOperation.MERGE, PdfOperation.ORGANIZE -> Unit
    }
}

@Composable
private fun VisualPageGridContent(
    state: PdfToolUiState,
    onPickPdf: () -> Unit,
    onLoadThumbnail: suspend (Uri, Int) -> Bitmap?,
    onMovePage: (Int, Int) -> Unit,
    onRotatePage: (String) -> Unit,
    onDeletePage: (String) -> Unit,
    onRun: () -> Unit,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalOmniSpacing.current
    val uri = state.files.first().uri
    val gridState = rememberLazyGridState()
    val reorderState =
        rememberReorderableLazyGridState(gridState) { from, to ->
            onMovePage(from.index, to.index)
        }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Hold and drag to reorder · ${state.pages.size} pages",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onPickPdf, shape = RoundedCornerShape(10.dp)) {
                Text("Change PDF")
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            modifier = Modifier.weight(1f),
        ) {
            items(state.pages, key = { it.key }) { item ->
                ReorderableItem(reorderState, key = item.key) {
                    PageThumbCard(
                        uri = uri,
                        item = item,
                        onLoadThumbnail = onLoadThumbnail,
                        onRotate = { onRotatePage(item.key) },
                        onDelete = { onDeletePage(item.key) },
                        canDelete = state.pages.size > 1,
                        modifier = Modifier.longPressDraggableHandle(),
                    )
                }
            }
        }

        state.activeJob?.let { job ->
            PdfJobResultCard(
                job = job,
                beforeBytes = state.files.firstOrNull()?.sizeBytes ?: 0L,
                onOpen = onOpen,
                onShare = onShare,
            )
        }

        val isRunning =
            state.activeJob?.status == JobStatus.QUEUED ||
                state.activeJob?.status == JobStatus.RUNNING
        Button(
            onClick = onRun,
            enabled = !isRunning,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(if (isRunning) "Saving" else "Save edited PDF")
        }
    }
}

@Composable
private fun PageThumbCard(
    uri: Uri,
    item: EditablePageItem,
    onLoadThumbnail: suspend (Uri, Int) -> Bitmap?,
    onRotate: () -> Unit,
    onDelete: () -> Unit,
    canDelete: Boolean,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(uri, item.originalIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri, item.originalIndex) {
        bitmap = onLoadThumbnail(uri, item.originalIndex)
    }

    OmniCard(modifier = modifier.fillMaxWidth(), contentPadding = 10.dp) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${item.originalIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .rotate(item.extraRotation.toFloat()),
                )
            } else {
                Text("Page ${item.originalIndex + 1}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OmniMetricPill(text = "#${item.originalIndex + 1}")
            Row {
                IconButton(onClick = onRotate, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.RotateRight,
                        contentDescription = "Rotate",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun PdfJobResultCard(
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
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
