package dev.omnikit.feature.media.engine

import android.content.Context
import android.net.Uri
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaJobRunner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val runner: FfmpegRunner,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
    ) : JobRunner {
        override val tool: Tool = Tool.VIDEO

        override suspend fun run(
            spec: JobSpec,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val input = Json.decodeFromString<MediaJobInput>(spec.inputJson)
            val options = Json.decodeFromString<MediaJobOptions>(spec.optionsJson)
            val uri = Uri.parse(input.uri)

            val meta = storage.readMetadata(uri)
            val probe = runner.probe(uri)
            val sourceDurationSec = (probe.durationMs / 1000.0).coerceAtLeast(0.1)
            val effectiveDurationUs =
                (FfmpegCommandBuilder.effectiveDurationSeconds(sourceDurationSec, options) * 1_000_000.0).toLong()

            val stamp = System.currentTimeMillis() % 100_000
            val baseName = meta.displayName.substringBeforeLast('.').ifBlank { "media" }
            val inExt = meta.displayName.substringAfterLast('.', "bin")
            val tempIn = File(context.cacheDir, "omni_in_$stamp.$inExt")
            val tempOut = File(context.cacheDir, "omni_out_$stamp.${options.container.extension}")

            try {
                onProgress(JobProgress(null, "Preparing media"))
                copyUriToFile(uri, tempIn)

                val args =
                    FfmpegCommandBuilder.buildArgs(
                        inputPath = tempIn.absolutePath,
                        outputPath = tempOut.absolutePath,
                        sourceDurationSeconds = sourceDurationSec,
                        options = options,
                    )

                runner.run(args, effectiveDurationUs) { fraction ->
                    onProgress(JobProgress(fraction, "Encoding ${(fraction * 100).toInt()}%"))
                }

                val subfolder = prefsRepo.preferences.first().outputSubfolder
                val outName = "${baseName}_$stamp.${options.container.extension}"
                val isAudio = options.audioOnly || options.container.isAudioOnly
                val category = if (isAudio) OutputCategory.AUDIO else OutputCategory.VIDEO

                val outBytes = tempOut.readBytes()
                val savedUri =
                    storage.saveBytes(
                        bytes = outBytes,
                        fileName = outName,
                        mimeType = options.container.mimeType,
                        category = category,
                        subfolder = subfolder,
                    )

                val summary = formatSizeSummary(meta.sizeBytes, outBytes.size.toLong())
                return JobResult(outputUris = listOf(savedUri.toString()), summary = summary)
            } finally {
                tempIn.delete()
                tempOut.delete()
            }
        }

        private suspend fun copyUriToFile(
            uri: Uri,
            target: File,
        ) = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot read the selected media file.")
        }

        private fun formatSizeSummary(
            inBytes: Long,
            outBytes: Long,
        ): String {
            if (inBytes <= 0L) return formatFileSize(outBytes)
            val savedPct = (((inBytes - outBytes).toDouble() / inBytes) * 100.0).toInt()
            val delta = if (savedPct >= 0) "-$savedPct%" else "+${-savedPct}%"
            return "${formatFileSize(inBytes)} → ${formatFileSize(outBytes)} · $delta"
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaRunnerModule {
    @Binds
    @IntoMap
    @ToolKey(Tool.VIDEO)
    abstract fun bindMediaRunner(runner: MediaJobRunner): JobRunner
}
