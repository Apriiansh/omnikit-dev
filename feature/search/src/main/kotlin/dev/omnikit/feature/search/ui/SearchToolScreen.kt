package dev.omnikit.feature.search.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.core.designsystem.theme.OmniKitTheme
import dev.omnikit.core.designsystem.theme.OmniPreviews
import dev.omnikit.feature.search.data.SearchResultItem
import dev.omnikit.feature.search.data.WatchedFolder

@Composable
fun SearchToolScreen(
    onBack: () -> Unit,
    viewModel: SearchToolViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            if (uri == null) return@rememberLauncherForActivityResult
            SearchFileActions.takePersistableReadPermission(context, uri)
            val label = SearchFileActions.resolveFolderDisplayName(uri)
            viewModel.addWatchedFolder(uri.toString(), label)
        }

    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            val sources =
                uris.map { uri ->
                    SearchFileActions.takePersistableReadPermission(context, uri)
                    SearchFileActions.queryManualFileSource(context, uri)
                }
            viewModel.addManualFiles(sources)
        }

    SearchToolContent(
        state = state,
        onBack = onBack,
        onQueryChange = viewModel::onQueryChange,
        onAddFolder = { folderPicker.launch(null) },
        onAddFiles = { filePicker.launch(arrayOf("*/*")) },
        onIndexNow = viewModel::triggerIndexNow,
        onDownloadModel = viewModel::downloadModel,
        onRemoveFolder = viewModel::removeWatchedFolder,
        onRemoveManualFiles = viewModel::removeManualFiles,
        onClearIndex = viewModel::clearIndex,
        onOpenResult = { item -> SearchFileActions.openFileWithSystemViewer(context, item) },
        onShareResult = { item -> SearchFileActions.shareFile(context, item) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchToolContent(
    state: SearchUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onAddFolder: () -> Unit,
    onAddFiles: () -> Unit,
    onIndexNow: () -> Unit,
    onDownloadModel: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRemoveManualFiles: () -> Unit,
    onClearIndex: () -> Unit,
    onOpenResult: (SearchResultItem) -> Unit,
    onShareResult: (SearchResultItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val isPreview = LocalInspectionMode.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isPreview) {
        if (isPreview) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("File search") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    ModeStatusPill(mode = state.mode)
                    Spacer(modifier = Modifier.size(spacing.sm))
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier =
                    Modifier
                        .widthIn(max = 540.dp)
                        .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                item(key = "controls") {
                    SearchControlsCard(
                        state = state,
                        isPreview = isPreview,
                        onQueryChange = onQueryChange,
                        onAddFolder = onAddFolder,
                        onAddFiles = onAddFiles,
                        onIndexNow = onIndexNow,
                        onDownloadModel = onDownloadModel,
                        onRemoveFolder = onRemoveFolder,
                        onRemoveManualFiles = onRemoveManualFiles,
                        onClearIndex = onClearIndex,
                    )
                }

                if (state.isIndexing || state.isSearching) {
                    item(key = "progress") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                if (state.errorMessage != null) {
                    item(key = "error") {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }
                }

                val hasSources = state.watchedFolders.isNotEmpty() || state.manualFileCount > 0
                if (!hasSources) {
                    item(key = "empty_sources") {
                        EmptySearchCard(
                            title = "No indexed folders yet",
                            body = "Add a folder or pick files to search PDFs, screenshots, and notes offline.",
                        )
                    }
                } else if (state.query.isNotBlank() && state.results.isEmpty() && !state.isSearching) {
                    item(key = "empty_hits") {
                        EmptySearchCard(
                            title = "No matching files",
                            body = "Try another phrase or tap Index now to scan new files.",
                        )
                    }
                } else if (state.results.isNotEmpty()) {
                    item(key = "results_label") {
                        SectionLabel("Results (${state.results.size})")
                    }
                    items(items = state.results, key = { it.fileUri }) { item ->
                        SearchResultCard(
                            item = item,
                            onOpen = { onOpenResult(item) },
                            onShare = { onShareResult(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeStatusPill(mode: SearchMode) {
    val colors = LocalOmniColors.current
    val (label, dotColor) =
        when (mode) {
            SearchMode.SEMANTIC -> "Semantic AI" to colors.success
            SearchMode.MODEL_DOWNLOADABLE -> "Model downloadable" to colors.accentHighlight
            SearchMode.MODEL_DOWNLOADING -> "Downloading model" to colors.accentHighlight
            SearchMode.KEYWORD_ONLY -> "Keyword only" to colors.textMuted
        }
    OmniMetricPill(text = label, dotColor = dotColor)
}

@Composable
private fun SearchControlsCard(
    state: SearchUiState,
    isPreview: Boolean,
    onQueryChange: (String) -> Unit,
    onAddFolder: () -> Unit,
    onAddFiles: () -> Unit,
    onIndexNow: () -> Unit,
    onDownloadModel: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRemoveManualFiles: () -> Unit,
    onClearIndex: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    val hasSources = state.watchedFolders.isNotEmpty() || state.manualFileCount > 0

    OmniCard(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            readOnly = isPreview,
            singleLine = true,
            placeholder = { Text("Search by meaning or file name") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = !isPreview },
        )

        Spacer(modifier = Modifier.height(spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            OutlinedButton(
                onClick = onAddFolder,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Add folder")
            }
            OutlinedButton(
                onClick = onAddFiles,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Add files")
            }
        }

        if (state.mode == SearchMode.MODEL_DOWNLOADABLE) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Button(
                onClick = onDownloadModel,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Download AI model")
            }
        }

        if (hasSources) {
            Spacer(modifier = Modifier.height(spacing.sm))
            SourceChipsRow(
                watchedFolders = state.watchedFolders,
                manualFileCount = state.manualFileCount,
                onRemoveFolder = onRemoveFolder,
                onRemoveManualFiles = onRemoveManualFiles,
            )

            Spacer(modifier = Modifier.height(spacing.xs))
            IndexStatusSection(
                state = state,
                onIndexNow = onIndexNow,
                onClearIndex = onClearIndex,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IndexStatusSection(
    state: SearchUiState,
    onIndexNow: () -> Unit,
    onClearIndex: () -> Unit,
) {
    val statusText =
        if (state.isIndexing) {
            "Indexing ${state.indexingProcessed}/${state.indexingTotal}"
        } else {
            "Indexed ${state.indexedFileCount} files"
        }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = onIndexNow, enabled = !state.isIndexing) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Index now")
            }
            TextButton(onClick = onClearIndex, enabled = !state.isIndexing) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Clear")
            }
        }
    }
}

@Composable
private fun SourceChipsRow(
    watchedFolders: List<WatchedFolder>,
    manualFileCount: Int,
    onRemoveFolder: (String) -> Unit,
    onRemoveManualFiles: () -> Unit,
) {
    val colors = LocalOmniColors.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        watchedFolders.forEach { folder ->
            RemovableSourceChip(
                label = folder.displayName,
                onRemove = { onRemoveFolder(folder.treeUri) },
                borderColor = colors.hairline,
                containerColor = colors.surfaceRaised,
            )
        }
        if (manualFileCount > 0) {
            RemovableSourceChip(
                label = "Manual files ($manualFileCount)",
                onRemove = onRemoveManualFiles,
                borderColor = colors.hairline,
                containerColor = colors.surfaceRaised,
            )
        }
    }
}

@Composable
private fun RemovableSourceChip(
    label: String,
    onRemove: () -> Unit,
    borderColor: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color,
) {
    Surface(
        onClick = onRemove,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    OmniCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OmniMetricPill(text = SearchFileActions.shortTypeLabel(item.mimeType))
                    if (item.matchPercent != null) {
                        OmniMetricPill(text = "${item.matchPercent}% match", dotColor = colors.success)
                    }
                }
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Outlined.Share, contentDescription = "Share ${item.fileName}")
            }
        }
        if (item.snippet.isNotBlank() && item.snippet != item.fileName) {
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(
                text = item.snippet,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptySearchCard(
    title: String,
    body: String,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(spacing.xs))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OmniPreviews
@Composable
private fun SearchToolScreenPreview() {
    OmniKitTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            SearchToolContent(
                state =
                    SearchUiState(
                        query = "airport parking",
                        mode = SearchMode.SEMANTIC,
                        watchedFolders = listOf(WatchedFolder("tree://downloads", "Downloads")),
                        manualFileCount = 2,
                        indexedFileCount = 18,
                        results =
                            listOf(
                                SearchResultItem(
                                    fileUri = "content://doc/1",
                                    fileName = "receipt_terminal3.pdf",
                                    mimeType = "application/pdf",
                                    snippet = "Terminal 3 overnight parking receipt paid in full.",
                                    matchPercent = 92,
                                ),
                                SearchResultItem(
                                    fileUri = "content://doc/2",
                                    fileName = "airport_backup.zip",
                                    mimeType = "application/zip",
                                    snippet = "airport_backup.zip",
                                    matchPercent = null,
                                ),
                            ),
                    ),
                onBack = {},
                onQueryChange = {},
                onAddFolder = {},
                onAddFiles = {},
                onIndexNow = {},
                onDownloadModel = {},
                onRemoveFolder = {},
                onRemoveManualFiles = {},
                onClearIndex = {},
                onOpenResult = {},
                onShareResult = {},
                modifier = Modifier.safeDrawingPadding(),
            )
        }
    }
}
