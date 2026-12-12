package dev.omnikit.core.jobs

import dagger.MapKey
import dev.omnikit.core.detect.Tool

data class JobSpec(
    val id: String,
    val tool: Tool,
    val title: String,
    val inputJson: String,
    val optionsJson: String,
)

data class JobProgress(
    val fraction: Float?,
    val label: String? = null,
)

data class JobResult(
    val outputUris: List<String>,
    val summary: String? = null,
)

interface JobRunner {
    val tool: Tool

    suspend fun run(
        spec: JobSpec,
        onProgress: suspend (JobProgress) -> Unit,
    ): JobResult
}

@MapKey
@Retention(AnnotationRetention.RUNTIME)
annotation class ToolKey(
    val value: Tool,
)
