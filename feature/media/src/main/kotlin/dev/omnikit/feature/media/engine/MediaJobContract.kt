package dev.omnikit.feature.media.engine

import kotlinx.serialization.Serializable

@Serializable
enum class MediaContainer(
    val label: String,
    val extension: String,
    val mimeType: String,
    val isAudioOnly: Boolean,
) {
    MP4("MP4", "mp4", "video/mp4", false),
    MKV("MKV", "mkv", "video/x-matroska", false),
    WEBM("WEBM", "webm", "video/webm", false),
    MP3("MP3", "mp3", "audio/mpeg", true),
    M4A("M4A", "m4a", "audio/mp4", true),
    OPUS("OPUS", "opus", "audio/opus", true),
}

@Serializable
enum class VideoCodec(
    val label: String,
    val ffmpegName: String,
) {
    H264_HW("H.264 (HW)", "h264_mediacodec"),
    HEVC_HW("HEVC (HW)", "hevc_mediacodec"),
    COPY("Copy stream", "copy"),
}

@Serializable
enum class AudioCodec(
    val label: String,
    val ffmpegName: String,
) {
    AAC("AAC", "aac"),
    MP3("MP3", "libmp3lame"),
    OPUS("Opus", "opus"),
    COPY("Copy stream", "copy"),
}

@Serializable
enum class ResolutionPreset(
    val label: String,
    val heightPx: Int?,
) {
    ORIGINAL("Original", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480),
}

@Serializable
enum class RateControlMode(
    val label: String,
) {
    BITRATE("Bitrate"),
    TARGET_SIZE("Target size"),
}

@Serializable
data class MediaJobInput(
    val uri: String,
)

@Serializable
data class MediaJobOptions(
    val container: MediaContainer = MediaContainer.MP4,
    val audioOnly: Boolean = false,
    val videoCodec: VideoCodec = VideoCodec.H264_HW,
    val resolution: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val rateControlMode: RateControlMode = RateControlMode.BITRATE,
    val videoBitrateKbps: Int = 2500,
    val targetSizeMb: Float = 20f,
    val fps: Int? = null,
    val audioCodec: AudioCodec = AudioCodec.AAC,
    val audioBitrateKbps: Int = 128,
    val trimStartSec: Double? = null,
    val trimEndSec: Double? = null,
)
