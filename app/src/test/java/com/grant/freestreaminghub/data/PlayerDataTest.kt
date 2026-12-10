package com.grant.freestreaminghub.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player's parsers: subtitles, timeline thumbnails, and the stream's quality list. */
class PlayerDataTest {
    @Test
    fun srtCuesAreFoundByTimeAndAdsDropped() {
        val track = Subtitles.parseSrt(
            """
            1
            00:00:01,000 --> 00:00:03,500
            <i>All aboard!</i>

            2
            00:00:04,000 --> 00:00:06,000
            Subtitles by www.example.org

            3
            00:01:00,250 --> 00:01:02,000
            First line
            Second line
            """.trimIndent(),
        )
        assertEquals(2, track.cues.size)
        assertEquals(listOf("All aboard!"), track.at(2_000))
        assertTrue(track.at(3_600).isEmpty())
        assertTrue(track.at(5_000).isEmpty()) // the ad cue is gone
        assertEquals(listOf("First line", "Second line"), track.at(60_300))
    }

    @Test
    fun thumbnailsResolveAgainstTheStreamFolder() {
        val vtt = """
            WEBVTT

            00:00:00.000 --> 00:00:10.000
            thumbs/sprite-001.jpg#xywh=0,0,160,66

            00:00:10.000 --> 00:00:20.000
            thumbs/sprite-001.jpg#xywh=160,0,160,66
        """.trimIndent()
        val track = Thumbnails.parse(vtt, "https://cdn.example.com/v/abc/thumbs/thumbs.vtt?s=1")!!
        val t = track.at(12_000)!!
        assertEquals("https://cdn.example.com/v/abc/thumbs/sprite-001.jpg", t.image)
        assertEquals(160, t.x)
        assertEquals(10_000L, t.startMs)
        assertNull(Thumbnails.parse("WEBVTT\n", "https://cdn.example.com/x.vtt"))
    }

    @Test
    fun qualityPickFallsToTheBestBelow() {
        val found = Streams.parse(
            PageCatch(
                """{"sources":[{"quality":"720p","url":"/a/720.m3u8"},{"quality":"2160p","url":"/a/2160.m3u8"},{"quality":"1080p","url":"https://cdn.example.com/1080.m3u8"}],"thumbnail":"/a/thumbs.vtt"}""",
                "https://player.example.com",
            ),
        )!!
        assertEquals(listOf(2160, 1080, 720), found.sources.map { it.height })
        assertEquals("https://player.example.com/", found.referer)
        assertEquals("https://player.example.com/a/2160.m3u8", found.sources[0].url)
        assertEquals("https://player.example.com/a/thumbs.vtt", found.thumbnails)
        assertEquals(1080, found.pick(VideoQuality.Q1080).height)
        assertEquals(2160, found.pick(VideoQuality.Best).height)
        assertEquals(720, found.below(found.pick(VideoQuality.Q1080))!!.height)
        assertEquals(720, found.pick(VideoQuality.Q480).height) // nothing that low: the lowest there is
        assertNull(Streams.parse(PageCatch("""{"sources":[]}""", "https://player.example.com")))
    }
}
