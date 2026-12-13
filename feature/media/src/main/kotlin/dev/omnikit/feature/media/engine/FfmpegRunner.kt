package dev.omnikit.feature.media.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class MediaProbeInfo(
    val durationMs: Long,
    val width: Int?,
    val height: Int?,
    val bitrateBps: Long?,
)

@Singleton
class FfmpegRunner
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val ffmpegBinary: File
            get() = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")

        fun isBinaryAvailable(): Boolean = ffmpegBinary.exists() && ffmpegBinary.canExecute()

        suspend fun probe(uri: Uri): MediaProbeInfo =
            withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val dur =
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    val br = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                    MediaProbeInfo(durationMs = dur, width = w, height = h, bitrateBps = br)
                } finally {
                    runCatching { retriever.release() }
                }
            }

        suspend fun run(
            args: List<String>,
            totalDurationUs: Long,
            onProgress: suspend (Float) -> Unit,
        ) = withContext(Dispatchers.IO) {
            val bin = ffmpegBinary
            check(bin.exists() && bin.canExecute()) {
                "FFmpeg binary (libffmpeg.so) is not bundled yet. Run the GitHub Actions FFmpeg workflow " +
                    "and place jniLibs into feature/media/src/main/jniLibs/."
            }

            val fullCmd = listOf(bin.absolutePath, "-y", "-hide_banner", "-progress", "pipe:1", "-nostats") + args
            val process = ProcessBuilder(fullCmd).redirectErrorStream(false).start()
            val stderrBuffer = StringBuilder()
            val stderrThread =
                Thread {
                    process.errorStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            if (stderrBuffer.length > 4000) stderrBuffer.delete(0, 2000)
                            stderrBuffer.appendLine(line)
                        }
                    }
                }.apply { start() }

            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        val fraction = FfmpegProgressParser.parseFraction(line, totalDurationUs)
                        if (fraction != null) {
                            onProgress(fraction)
                        }
                    }
                }
                val exitCode = process.waitFor()
                stderrThread.join(1_000)
                check(exitCode == 0) {
                    val tail = stderrBuffer.toString().trim().takeLast(600)
                    "FFmpeg failed (code $exitCode): $tail"
                }
            } finally {
                process.destroyForcibly()
            }
        }
    }
