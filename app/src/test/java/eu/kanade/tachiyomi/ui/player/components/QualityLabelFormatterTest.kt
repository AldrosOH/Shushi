package eu.kanade.tachiyomi.ui.player.components

import eu.kanade.tachiyomi.animesource.model.Video
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class QualityLabelFormatterTest {

    @Test
    fun mapsAniPmResolutionAndBitrateStringsToQualityTiers() {
        assertEquals(
            "FULL HD",
            formatVideoQualityLabel(Video(videoUrl = "https://a", videoTitle = "1080p (1920x1080) · 4.50 Mbps")),
        )
        assertEquals(
            "HD",
            formatVideoQualityLabel(Video(videoUrl = "https://b", videoTitle = "720p (1280x720) · 1.80 Mbps")),
        )
        assertEquals(
            "MID",
            formatVideoQualityLabel(Video(videoUrl = "https://c", videoTitle = "480p · 950 kbps")),
        )
        assertEquals(
            "LOW",
            formatVideoQualityLabel(Video(videoUrl = "https://d", videoTitle = "360p (420 kbps)")),
        )
    }

    @Test
    fun mapsBitrateOnlyStreamsToQualityTiers() {
        assertEquals(
            "FULL HD",
            formatVideoQualityLabel(Video(videoUrl = "https://a", videoTitle = "4.20 Mbps")),
        )
        assertEquals(
            "HD",
            formatVideoQualityLabel(Video(videoUrl = "https://b", videoTitle = "2000 kbps")),
        )
        assertEquals(
            "MID",
            formatVideoQualityLabel(Video(videoUrl = "https://c", videoTitle = "900 kbps")),
        )
        assertEquals(
            "LOW",
            formatVideoQualityLabel(Video(videoUrl = "https://d", videoTitle = "400 kbps")),
        )
    }

    @Test
    fun preservesAudioAndServerTagsWhileStrippingBitrate() {
        assertEquals(
            "FULL HD · [Sub]",
            formatVideoQualityLabel(Video(videoUrl = "https://a", videoTitle = "[Sub] 1080p (1920x1080) - 4.10 Mbps")),
        )
        assertEquals(
            "HD · [Dub]",
            formatVideoQualityLabel(Video(videoUrl = "https://b", videoTitle = "[Dub] 1.85 Mbps")),
        )
        assertEquals(
            "FULL HD · Vidstreaming",
            formatVideoQualityLabel(Video(videoUrl = "https://c", videoTitle = "Vidstreaming - 1080p")),
        )
    }

    @Test
    fun keepsNonQualityLabelsUnchangedAndHandlesExplicitFields() {
        assertEquals(
            "Local source: /ep1.mp4",
            formatVideoQualityLabel(Video(videoUrl = "file://ep1.mp4", videoTitle = "Local source: /ep1.mp4")),
        )
        assertEquals(
            "FULL HD",
            formatVideoQualityLabel(
                Video(videoUrl = "https://a", videoTitle = "", resolution = 1080, bitrate = 4_500_000),
            ),
        )
    }
}
