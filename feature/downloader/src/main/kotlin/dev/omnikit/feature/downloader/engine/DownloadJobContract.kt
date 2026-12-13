package dev.omnikit.feature.downloader.engine

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadPreset(
    val label: String,
    val isAudio: Boolean,
) {
    BEST_MP4("Best MP4", false),
    P1080("1080p MP4", false),
    P720("720p MP4", false),
    P480("480p MP4", false),
    P360("360p MP4", false),
    MP3("MP3 audio", true),
    M4A("M4A audio", true),
}

@Serializable
data class VideoInfo(
    val title: String,
    val uploader: String = "",
    val durationSec: Int = 0,
    val thumbnail: String = "",
    val webpageUrl: String = "",
)

@Serializable
data class DownloadJobInput(
    val url: String,
)

@Serializable
data class DownloadJobOptions(
    val preset: DownloadPreset = DownloadPreset.P720,
    val trimStartSec: Double? = null,
    val trimEndSec: Double? = null,
)
