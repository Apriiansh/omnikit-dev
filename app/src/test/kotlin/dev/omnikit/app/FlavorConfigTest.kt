package dev.omnikit.app

import org.junit.Assert.assertEquals
import org.junit.Test

class FlavorConfigTest {
    @Test
    fun flavorLabelMatchesYoutubeFlag() {
        val expectedYoutube = BuildConfig.FLAVOR_LABEL == "Full"
        assertEquals(expectedYoutube, BuildConfig.YOUTUBE_ENABLED)
    }
}
