package dev.omnikit.feature.image.engine

import android.net.Uri
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dev.omnikit.core.data.prefs.UserPreferencesRepository
import dev.omnikit.core.designsystem.format.formatFileSize
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.jobs.JobProgress
import dev.omnikit.core.jobs.JobResult
import dev.omnikit.core.jobs.JobRunner
import dev.omnikit.core.jobs.JobSpec
import dev.omnikit.core.jobs.ToolKey
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.core.storage.OutputCategory
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImageJobRunner
    @Inject
    constructor(
        private val encoder: ImageEncoder,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
    ) : JobRunner {
        override val tool: Tool = Tool.IMAGE

        override suspend fun run(
            spec: JobSpec,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val input = Json.decodeFromString<ImageJobInput>(spec.inputJson)
            val options = Json.decodeFromString<ImageJobOptions>(spec.optionsJson)
            require(input.uris.isNotEmpty()) { "Select at least one image." }

            val subfolder = prefsRepo.preferences.first().outputSubfolder
            val outputs = mutableListOf<String>()
            var totalInBytes = 0L
            var totalOutBytes = 0L
            var lastDimensions: TargetDimensions? = null

            input.uris.forEachIndexed { index, rawUri ->
                val uri = Uri.parse(rawUri)
                val meta = storage.readMetadata(uri)
                if (meta.sizeBytes > 0) totalInBytes += meta.sizeBytes

                onProgress(
                    JobProgress(
                        fraction = index.toFloat() / input.uris.size,
                        label = "Processing ${index + 1} of ${input.uris.size}",
                    ),
                )

                val encoded = encoder.process(uri, options)
                totalOutBytes += encoded.bytes.size.toLong()
                lastDimensions = TargetDimensions(encoded.width, encoded.height)

                val baseName = meta.displayName.substringBeforeLast('.').ifBlank { "image" }
                val stamp = System.currentTimeMillis() % 100_000
                val outName = "${baseName}_$stamp.${options.format.extension}"

                val savedUri =
                    storage.saveBytes(
                        bytes = encoded.bytes,
                        fileName = outName,
                        mimeType = options.format.mimeType,
                        category = OutputCategory.IMAGE,
                        subfolder = subfolder,
                    )
                outputs.add(savedUri.toString())

                onProgress(
                    JobProgress(
                        fraction = (index + 1).toFloat() / input.uris.size,
                        label = "Saved $outName",
                    ),
                )
            }

            val savings = ImageResizeMath.savingsPercent(totalInBytes, totalOutBytes)
            val dimText = lastDimensions?.let { " · ${it.width}×${it.height}" }.orEmpty()
            val deltaText = if (totalInBytes > 0L) " · ${if (savings >= 0) "-$savings%" else "+${-savings}%"}" else ""
            val summary =
                if (totalInBytes > 0L) {
                    "${formatFileSize(totalInBytes)} → ${formatFileSize(totalOutBytes)}$deltaText$dimText"
                } else {
                    "${formatFileSize(totalOutBytes)}$dimText"
                }

            return JobResult(outputUris = outputs, summary = summary)
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class ImageRunnerModule {
    @Binds
    @IntoMap
    @ToolKey(Tool.IMAGE)
    abstract fun bindImageRunner(runner: ImageJobRunner): JobRunner
}
