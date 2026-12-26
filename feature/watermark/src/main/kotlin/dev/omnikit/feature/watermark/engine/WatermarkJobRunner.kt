package dev.omnikit.feature.watermark.engine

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
class WatermarkJobRunner
    @Inject
    constructor(
        private val processor: WatermarkImageProcessor,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
    ) : JobRunner {
        override val tool: Tool = Tool.WATERMARK

        override suspend fun run(
            spec: JobSpec,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val input = Json.decodeFromString<WatermarkJobInput>(spec.inputJson)
            val options = Json.decodeFromString<WatermarkJobOptions>(spec.optionsJson)
            require(input.uris.isNotEmpty()) { "Select at least one image." }
            require(options.spec.text.isNotBlank()) { "Enter watermark text." }

            val subfolder = prefsRepo.preferences.first().outputSubfolder
            val outputs = mutableListOf<String>()
            var totalOutBytes = 0L

            input.uris.forEachIndexed { index, rawUri ->
                val uri = Uri.parse(rawUri)
                val meta = storage.readMetadata(uri)

                onProgress(
                    JobProgress(
                        fraction = index.toFloat() / input.uris.size,
                        label = "Watermarking ${index + 1} of ${input.uris.size}",
                    ),
                )

                val result = processor.process(uri, options)
                totalOutBytes += result.bytes.size.toLong()

                val baseName = meta.displayName.substringBeforeLast('.').ifBlank { "watermark" }
                val stamp = System.currentTimeMillis() % 100_000
                val outName = "${baseName}_wm_$stamp.jpg"

                val savedUri =
                    storage.saveBytes(
                        bytes = result.bytes,
                        fileName = outName,
                        mimeType = "image/jpeg",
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

            val countLabel = if (outputs.size == 1) "1 image" else "${outputs.size} images"
            val summary = "$countLabel · ${formatFileSize(totalOutBytes)} · EXIF stripped"
            return JobResult(outputUris = outputs, summary = summary)
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class WatermarkRunnerModule {
    @Binds
    @IntoMap
    @ToolKey(Tool.WATERMARK)
    abstract fun bindWatermarkRunner(runner: WatermarkJobRunner): JobRunner
}
