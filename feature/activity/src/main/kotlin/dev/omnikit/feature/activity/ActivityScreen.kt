package dev.omnikit.feature.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.omnikit.core.data.db.JobEntity
import dev.omnikit.core.data.db.JobStatus
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing

@Composable
fun ActivityScreen(
    modifier: Modifier = Modifier,
    viewModel: ActivityViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val spacing = LocalOmniSpacing.current

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = spacing.md, vertical = spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Activity", style = MaterialTheme.typography.headlineMedium)
            if (state.jobs.isNotEmpty()) {
                TextButton(onClick = viewModel::clearCompleted) {
                    Text("Clear finished")
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            ActivityFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { viewModel.setFilter(filter) },
                    label = { Text(filter.label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.md))

        if (state.jobs.isEmpty()) {
            OmniCard(modifier = Modifier.fillMaxWidth()) {
                Text("No jobs yet", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Converted files, scans, and downloads appear here",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                items(state.jobs, key = { it.id }) { job ->
                    JobRowCard(
                        job = job,
                        onOpen = { viewModel.openFirstOutput(job) },
                        onShare = { viewModel.shareFirstOutput(job) },
                        onRetry = { viewModel.retry(job.id) },
                        onCancel = { viewModel.cancel(job.id) },
                        onDelete = { viewModel.delete(job.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun JobRowCard(
    job: JobEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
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
            Text(
                text = job.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.size(spacing.xs))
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

        Spacer(modifier = Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (job.status == JobStatus.DONE) {
                IconButton(onClick = onOpen) {
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Open",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share", modifier = Modifier.size(20.dp))
                }
            }
            if (job.status == JobStatus.FAILED || job.status == JobStatus.CANCELLED) {
                IconButton(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Retry", modifier = Modifier.size(20.dp))
                }
            }
            if (job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(20.dp))
                }
            } else {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
