package dev.omnikit.feature.downloader.engine

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dev.omnikit.core.data.prefs.UserPreferencesRepository
import dev.omnikit.core.designsystem.format.formatFileSize
import dev.omnikit.core.detect.DetectionResult
import dev.omnikit.core.detect.Tool
import dev.omnikit.core.detect.ToolDetector
import dev.omnikit.core.jobs.JobProgress
import dev.omnikit.core.jobs.JobResult
import dev.omnikit.core.jobs.JobRunner
import dev.omnikit.core.jobs.JobSpec
import dev.omnikit.core.jobs.ToolKey
import dev.omnikit.core.storage.OmniStorage
import dev.omnikit.core.storage.OutputCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class DownloaderJobRunner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @Named("youtubeEnabled") private val youtubeEnabled: Boolean,
        private val engine: YtDlpEngine,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
    ) : JobRunner {
        override val tool: Tool = Tool.DOWNLOAD

        override suspend fun run(
            spec: JobSpec,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val input = Json.decodeFromString<DownloadJobInput>(spec.inputJson)
            val options = Json.decodeFromString<DownloadJobOptions>(spec.optionsJson)

            val detector = ToolDetector(youtubeEnabled)
            if (detector.fromUrl(input.url) is DetectionResult.BlockedYoutubeUrl) {
                error("YouTube downloads are disabled in the Play build.")
            }

            val workDir = File(context.cacheDir, "omni_dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                onProgress(JobProgress(null, "Starting download"))
                val outFile =
                    @Suppress("TooGenericExceptionCaught")
                    try {
                        engine.download(input.url, workDir, options) { frac, eta ->
                            val normalized = if (frac >= 0f) frac.coerceIn(0f, 1f) else null
                            val etaText = if (eta > 0) " · ${eta}s left" else ""
                            val pctText = normalized?.let { "${(it * 100).toInt()}%" } ?: "Downloading"
                            runBlocking { onProgress(JobProgress(normalized, "$pctText$etaText")) }
                        }
                    } catch (e: Exception) {
                        error(YtDlpErrorMapper.toUserMessage(e.message))
                    }

                val subfolder = prefsRepo.preferences.first().outputSubfolder
                val ext = outFile.extension.lowercase().ifBlank { if (options.preset.isAudio) "m4a" else "mp4" }
                val category = if (options.preset.isAudio) OutputCategory.AUDIO else OutputCategory.VIDEO
                val savedUri =
                    storage.saveFile(
                        sourceFile = outFile,
                        fileName = outFile.name,
                        mimeType = resolveMime(ext),
                        category = category,
                        subfolder = subfolder,
                    )

                val summary = "${options.preset.label} · ${formatFileSize(outFile.length())}"
                return JobResult(outputUris = listOf(savedUri.toString()), summary = summary)
            } finally {
                workDir.deleteRecursively()
            }
        }

        private fun resolveMime(ext: String): String =
            when (ext) {
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                else -> "video/mp4"
            }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloaderRunnerModule {
    @Binds
    @IntoMap
    @ToolKey(Tool.DOWNLOAD)
    abstract fun bindDownloaderRunner(runner: DownloaderJobRunner): JobRunner
}
