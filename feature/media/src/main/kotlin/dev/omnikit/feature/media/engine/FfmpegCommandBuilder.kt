package dev.omnikit.feature.media.engine

import java.util.Locale

object FfmpegCommandBuilder {
    private const val MIN_VIDEO_BITRATE_KBPS = 150

    /**
     * Parses time input like "90", "01:30", or "00:01:30.5" into seconds.
     */
    fun parseTimeSeconds(raw: String): Double? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val parts = text.split(':')
        return when (parts.size) {
            1 -> parts[0].toDoubleOrNull()?.takeIf { it >= 0.0 }
            2 -> {
                val m = parts[0].toDoubleOrNull() ?: return null
                val s = parts[1].toDoubleOrNull() ?: return null
                if (m < 0.0 || s < 0.0) null else m * 60.0 + s
            }
            3 -> {
                val h = parts[0].toDoubleOrNull() ?: return null
                val m = parts[1].toDoubleOrNull() ?: return null
                val s = parts[2].toDoubleOrNull() ?: return null
                if (h < 0.0 || m < 0.0 || s < 0.0) null else h * 3600.0 + m * 60.0 + s
            }
            else -> null
        }
    }

    /**
     * Computes target video bitrate in kbps from target file size (MB), duration (seconds), and audio bitrate (kbps).
     */
    fun computeVideoBitrateKbps(
        targetSizeMb: Float,
        durationSeconds: Double,
        audioBitrateKbps: Int,
    ): Int {
        if (durationSeconds <= 0.0 || targetSizeMb <= 0f) return MIN_VIDEO_BITRATE_KBPS
        val totalKbits = targetSizeMb.toDouble() * 8_192.0 * 0.96
        val totalKbps = totalKbits / durationSeconds
        return (totalKbps - audioBitrateKbps).toInt().coerceAtLeast(MIN_VIDEO_BITRATE_KBPS)
    }

    fun effectiveDurationSeconds(
        sourceDurationSeconds: Double,
        options: MediaJobOptions,
    ): Double {
        val start = options.trimStartSec ?: 0.0
        val end = options.trimEndSec ?: sourceDurationSeconds
        return (end - start).coerceAtLeast(0.1)
    }

    fun buildArgs(
        inputPath: String,
        outputPath: String,
        sourceDurationSeconds: Double,
        options: MediaJobOptions,
    ): List<String> {
        val args = mutableListOf<String>()

        options.trimStartSec?.takeIf { it > 0.0 }?.let { start ->
            args += listOf("-ss", String.format(Locale.US, "%.3f", start))
        }
        args += listOf("-i", inputPath)
        options.trimEndSec?.let { end ->
            val start = options.trimStartSec ?: 0.0
            val len = end - start
            if (len > 0.0) {
                args += listOf("-t", String.format(Locale.US, "%.3f", len))
            }
        }

        val isAudioOutput = options.audioOnly || options.container.isAudioOnly
        if (isAudioOutput) {
            args += "-vn"
        } else {
            appendVideoArgs(args, sourceDurationSeconds, options)
        }

        appendAudioArgs(args, options)

        if (options.container == MediaContainer.MP4) {
            args += listOf("-movflags", "+faststart")
        }

        args += outputPath
        return args
    }

    private fun appendVideoArgs(
        args: MutableList<String>,
        sourceDurationSeconds: Double,
        options: MediaJobOptions,
    ) {
        args += listOf("-c:v", options.videoCodec.ffmpegName)
        if (options.videoCodec == VideoCodec.COPY) return

        options.resolution.heightPx?.let { h ->
            args += listOf("-vf", "scale=-2:$h")
        }
        options.fps?.takeIf { it > 0 }?.let { fps ->
            args += listOf("-r", fps.toString())
        }

        val videoKbps =
            when (options.rateControlMode) {
                RateControlMode.BITRATE -> options.videoBitrateKbps.coerceAtLeast(MIN_VIDEO_BITRATE_KBPS)
                RateControlMode.TARGET_SIZE -> {
                    val dur = effectiveDurationSeconds(sourceDurationSeconds, options)
                    computeVideoBitrateKbps(options.targetSizeMb, dur, options.audioBitrateKbps)
                }
            }
        args += listOf("-b:v", "${videoKbps}k")
    }

    private fun appendAudioArgs(
        args: MutableList<String>,
        options: MediaJobOptions,
    ) {
        val codec =
            when (options.container) {
                MediaContainer.OPUS -> AudioCodec.OPUS
                MediaContainer.MP3 -> AudioCodec.MP3
                else -> options.audioCodec
            }
        args += listOf("-c:a", codec.ffmpegName)
        if (codec != AudioCodec.COPY) {
            args += listOf("-b:a", "${options.audioBitrateKbps.coerceIn(32, 320)}k")
        }
    }
}
