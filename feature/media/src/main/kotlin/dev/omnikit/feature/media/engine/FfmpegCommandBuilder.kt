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
        val values = text.split(':').map { it.toDoubleOrNull() }
        if (values.size !in 1..3 || values.any { it == null || it < 0.0 }) return null
        return values.filterNotNull().fold(0.0) { acc, part -> acc * 60.0 + part }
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

        if (options.videoCodec == VideoCodec.H264_HW || options.videoCodec == VideoCodec.HEVC_HW) {
            args += listOf("-ndk_codec", "1")
        }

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
