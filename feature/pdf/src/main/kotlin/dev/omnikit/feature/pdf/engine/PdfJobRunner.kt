package dev.omnikit.feature.pdf.engine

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
class PdfJobRunner
    @Inject
    constructor(
        private val engine: PdfEngine,
        private val storage: OmniStorage,
        private val prefsRepo: UserPreferencesRepository,
    ) : JobRunner {
        override val tool: Tool = Tool.PDF

        override suspend fun run(
            spec: JobSpec,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val input = Json.decodeFromString<PdfJobInput>(spec.inputJson)
            val options = Json.decodeFromString<PdfJobOptions>(spec.optionsJson)
            val uris = input.uris.map(Uri::parse)
            require(uris.isNotEmpty()) { "Select at least one input file." }

            val subfolder = prefsRepo.preferences.first().outputSubfolder
            val stamp = System.currentTimeMillis() % 100_000
            val totalInputBytes = uris.sumOf { storage.readMetadata(it).sizeBytes.coerceAtLeast(0L) }

            return when (options.operation) {
                PdfOperation.MERGE -> {
                    val bytes = engine.merge(uris) { p -> onProgress(JobProgress(p, "Merging PDFs")) }
                    saveSingle("merged_$stamp.pdf", bytes, subfolder, totalInputBytes)
                }
                PdfOperation.SPLIT -> runSplit(uris.first(), options, stamp, subfolder, onProgress)
                PdfOperation.IMAGES_TO_PDF -> {
                    val bytes =
                        engine.imagesToPdf(uris, options.pageSize, options.marginPt) { p ->
                            onProgress(JobProgress(p, "Creating PDF"))
                        }
                    saveSingle("images_$stamp.pdf", bytes, subfolder, totalInputBytes)
                }
                PdfOperation.COMPRESS -> {
                    val bytes =
                        engine.compress(uris.first(), options.compressPreset) { p ->
                            onProgress(JobProgress(p, "Compressing PDF"))
                        }
                    val base = baseNameOf(uris.first())
                    saveSingle("${base}_compressed_$stamp.pdf", bytes, subfolder, totalInputBytes)
                }
                PdfOperation.ORGANIZE -> {
                    val bytes =
                        engine.organizePages(uris.first(), options.pageEdits) { p ->
                            onProgress(JobProgress(p, "Saving reordered PDF"))
                        }
                    val base = baseNameOf(uris.first())
                    saveSingle("${base}_edited_$stamp.pdf", bytes, subfolder, totalInputBytes)
                }
            }
        }

        private suspend fun runSplit(
            uri: Uri,
            options: PdfJobOptions,
            stamp: Long,
            subfolder: String,
            onProgress: suspend (JobProgress) -> Unit,
        ): JobResult {
            val files =
                engine.split(uri, options.splitRange, options.splitEachPage) { p ->
                    onProgress(JobProgress(p, "Splitting PDF"))
                }
            val baseName = baseNameOf(uri)
            val saved =
                files.map { (suffix, bytes) ->
                    storage
                        .saveBytes(
                            bytes = bytes,
                            fileName = "${baseName}_${stamp}_$suffix",
                            mimeType = PDF_MIME,
                            category = OutputCategory.DOCUMENT,
                            subfolder = subfolder,
                        ).toString()
                }
            val totalOut = files.sumOf { it.second.size.toLong() }
            return JobResult(
                outputUris = saved,
                summary = "${files.size} file(s) · ${formatFileSize(totalOut)}",
            )
        }

        private suspend fun baseNameOf(uri: Uri): String =
            storage
                .readMetadata(uri)
                .displayName
                .substringBeforeLast('.')
                .ifBlank { "pdf" }

        private suspend fun saveSingle(
            fileName: String,
            bytes: ByteArray,
            subfolder: String,
            inputBytes: Long,
        ): JobResult {
            val uri =
                storage.saveBytes(
                    bytes = bytes,
                    fileName = fileName,
                    mimeType = PDF_MIME,
                    category = OutputCategory.DOCUMENT,
                    subfolder = subfolder,
                )
            val outBytes = bytes.size.toLong()
            val summary =
                if (inputBytes > 0L) {
                    val diffPct = (((inputBytes - outBytes).toDouble() / inputBytes) * 100.0).toInt()
                    val delta = if (diffPct >= 0) "-$diffPct%" else "+${-diffPct}%"
                    "${formatFileSize(inputBytes)} → ${formatFileSize(outBytes)} · $delta"
                } else {
                    formatFileSize(outBytes)
                }
            return JobResult(outputUris = listOf(uri.toString()), summary = summary)
        }

        private companion object {
            const val PDF_MIME = "application/pdf"
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class PdfRunnerModule {
    @Binds
    @IntoMap
    @ToolKey(Tool.PDF)
    abstract fun bindPdfRunner(runner: PdfJobRunner): JobRunner
}
