package dev.omnikit.feature.media.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegCommandBuilderTest {
    @Test
    fun parsesTimeFormats() {
        assertEquals(45.0, FfmpegCommandBuilder.parseTimeSeconds("45")!!, 0.001)
        assertEquals(90.0, FfmpegCommandBuilder.parseTimeSeconds("01:30")!!, 0.001)
        assertEquals(3661.5, FfmpegCommandBuilder.parseTimeSeconds("1:01:01.5")!!, 0.001)
        assertNull(FfmpegCommandBuilder.parseTimeSeconds("invalid"))
        assertNull(FfmpegCommandBuilder.parseTimeSeconds(""))
    }

    @Test
    fun computesTargetSizeBitrate() {
        val kbps =
            FfmpegCommandBuilder.computeVideoBitrateKbps(
                targetSizeMb = 10f,
                durationSeconds = 60.0,
                audioBitrateKbps = 128,
            )
        // 10 * 8192 * 0.96 / 60 - 128 = 1182 kbps
        assertEquals(1182, kbps)
    }

    @Test
    fun buildsAudioOnlyTrimmedCommand() {
        val args =
            FfmpegCommandBuilder.buildArgs(
                inputPath = "/in.mp4",
                outputPath = "/out.m4a",
                sourceDurationSeconds = 120.0,
                options =
                    MediaJobOptions(
                        container = MediaContainer.M4A,
                        audioOnly = true,
                        audioCodec = AudioCodec.AAC,
                        audioBitrateKbps = 192,
                        trimStartSec = 10.0,
                        trimEndSec = 40.0,
                    ),
            )
        assertTrue(args.contains("-vn"))
        assertTrue(args.contains("-ss"))
        assertTrue(args.contains("-t"))
        assertTrue(args.contains("192k"))
    }

    @Test
    fun parsesProgressLine() {
        assertEquals(0.5f, FfmpegProgressParser.parseFraction("out_time_us=5000000", 10_000_000L)!!, 0.001f)
        assertNull(FfmpegProgressParser.parseFraction("frame=120", 10_000_000L))
    }
}
