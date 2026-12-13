package dev.omnikit.feature.downloader.engine

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

interface DownloadProgressCallback {
    fun onProgress(
        fraction: Float,
        etaSeconds: Int,
    )
}

@Singleton
class YtDlpEngine
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val json = Json { ignoreUnknownKeys = true }

        private val overrideZipFile: File
            get() = File(context.filesDir, "yt_dlp_override.zip")

        private val ffmpegBinary: File
            get() = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")

        private val qjsBinary: File
            get() = File(context.applicationInfo.nativeLibraryDir, "libqjs.so")

        private fun ensurePython(): Python {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
            return Python.getInstance()
        }

        private fun activeOverridePath(): String? = overrideZipFile.takeIf { it.exists() }?.absolutePath

        suspend fun getVersion(): String =
            withContext(Dispatchers.IO) {
                val py = ensurePython()
                py.getModule("yt_bridge").callAttr("get_version", activeOverridePath()).toString()
            }

        suspend fun getInfo(url: String): VideoInfo =
            withContext(Dispatchers.IO) {
                val py = ensurePython()
                val qjs = qjsBinary.takeIf { it.exists() && it.canExecute() }?.absolutePath
                val raw =
                    py
                        .getModule("yt_bridge")
                        .callAttr("get_info", url, activeOverridePath(), qjs)
                        .toString()
                json.decodeFromString<VideoInfo>(raw)
            }

        suspend fun download(
            url: String,
            outDir: File,
            options: DownloadJobOptions,
            onProgress: (Float, Int) -> Unit,
        ): File =
            withContext(Dispatchers.IO) {
                val py = ensurePython()
                val ffmpeg = ffmpegBinary.takeIf { it.exists() && it.canExecute() }?.absolutePath
                val qjs = qjsBinary.takeIf { it.exists() && it.canExecute() }?.absolutePath
                val cb =
                    object : DownloadProgressCallback {
                        override fun onProgress(
                            fraction: Float,
                            etaSeconds: Int,
                        ) {
                            onProgress(fraction, etaSeconds)
                        }
                    }
                val resultPath =
                    py
                        .getModule("yt_bridge")
                        .callAttr(
                            "download",
                            url,
                            outDir.absolutePath,
                            options.preset.name,
                            options.trimStartSec,
                            options.trimEndSec,
                            ffmpeg,
                            qjs,
                            activeOverridePath(),
                            cb,
                        ).toString()
                File(resultPath)
            }

        /**
         * Downloads the latest yt-dlp zipimport release, verifies its SHA-256 checksum,
         * and runs a self-test before activating it. Rolls back on any failure.
         */
        suspend fun updateEngine(): String =
            withContext(Dispatchers.IO) {
                val sumsText = downloadText(SHA256_SUMS_URL)
                val expectedHash =
                    sumsText
                        .lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.endsWith(" yt-dlp") || it.endsWith("  yt-dlp") }
                        ?.substringBefore(' ')
                        ?.lowercase()
                        ?: error("Could not read yt-dlp SHA-256 checksum.")

                val staging = File(context.cacheDir, "yt_dlp_staging.zip")
                try {
                    downloadToFile(LATEST_ZIP_URL, staging)
                    val actualHash = sha256(staging)
                    check(actualHash == expectedHash) { "Checksum mismatch for yt-dlp update." }

                    val py = ensurePython()
                    val version =
                        py
                            .getModule("yt_bridge")
                            .callAttr("get_version", staging.absolutePath)
                            .toString()
                    staging.copyTo(overrideZipFile, overwrite = true)
                    version
                } finally {
                    staging.delete()
                }
            }

        private fun downloadText(url: String): String {
            val conn =
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                }
            return try {
                check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode} fetching $url" }
                conn.inputStream.bufferedReader().readText()
            } finally {
                conn.disconnect()
            }
        }

        private fun downloadToFile(
            url: String,
            target: File,
        ) {
            val conn =
                (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                }
            try {
                check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode} downloading update." }
                conn.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                conn.disconnect()
            }
        }

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private companion object {
            const val LATEST_ZIP_URL = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"
            const val SHA256_SUMS_URL = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS"
        }
    }
