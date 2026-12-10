package com.grant.freestreaminghub.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subtitle auto-sync on made-up sound: syllable-like speech where the cues are, over steady music. */
class SubtitleSyncTest {
    private val rate = 16_000

    /** Cues every few seconds for [minutes]; speech plays [shiftMs] after each cue's time. */
    private fun scene(minutes: Int, shiftMs: Long, seed: Int = 1): Pair<List<Cue>, SpeechTrack> {
        val rnd = Random(seed)
        val cues = ArrayList<Cue>()
        var t = 2_000L
        while (t < minutes * 60_000L - 5_000) {
            val len = 1_200L + rnd.nextLong(2_500)
            cues += Cue(t, t + len, listOf("line"))
            t += len + 800 + rnd.nextLong(5_000)
        }
        val n = minutes * 60 * rate
        val pcm = ShortArray(n)
        for (i in 0 until n) {
            val ms = i * 1000L / rate
            // Music: a loud steady chord all the way through.
            var x = 0.25 * sin(2 * PI * 220 * i / rate) + 0.2 * sin(2 * PI * 660 * i / rate)
            // Speech: noise in bursts at ~4 syllables a second, while a cue (shifted) is up.
            val talking = cues.any { ms >= it.startMs + shiftMs && ms < it.endMs + shiftMs }
            if (talking) {
                val syllable = 0.5 + 0.5 * sin(2 * PI * 4.0 * i / rate)
                x += 0.5 * syllable * (rnd.nextDouble() * 2 - 1)
            }
            pcm[i] = (x.coerceIn(-1.0, 1.0) * 20_000).toInt().toShort()
        }
        val speech = SpeechTrack()
        val chunk = rate / 10
        var i = 0
        while (i + chunk <= n) {
            val bb = ByteBuffer.allocate(chunk * 2).order(ByteOrder.nativeOrder())
            for (j in 0 until chunk) bb.putShort(pcm[i + j])
            bb.flip()
            speech.feedPcm16(bb, i * 1_000_000L / rate, 1, rate)
            i += chunk
        }
        return cues to speech
    }

    @Test
    fun findsTheShiftBetweenSubtitlesAndSpeech() {
        val (cues, speech) = scene(minutes = 5, shiftMs = 1_200)
        val fit = SubtitleSync.fit(speech.snapshot(0, 300_000), 0, cues)
        assertNotNull(fit)
        assertTrue("offset ${fit!!.offsetMs}", abs(fit.offsetMs - 1_200) <= 100)
        assertEquals(1.0, fit.scale, 0.0)
        assertTrue(fit.usable)
    }

    @Test
    fun tooLittleSoundGivesNoAnswer() {
        val (cues, speech) = scene(minutes = 1, shiftMs = 0)
        assertNull(SubtitleSync.fit(speech.snapshot(0, 60_000), 0, cues))
    }

    @Test
    fun captionsMoveOnlyWhenTwoVotesAgree() {
        val s = CaptionSyncer()
        val good = SyncFit(-800, 1.0, 4.0, 2.5)
        assertNull(s.add(good))
        assertNull(s.add(SyncFit(5_000, 1.0, 1.0, 1.0))) // not usable
        assertEquals(-775L, s.add(good.copy(offsetMs = -750))!!.offsetMs)
        // A big shift needs all three votes.
        val big = CaptionSyncer()
        val far = SyncFit(15_000, 1.0, 4.0, 2.5)
        assertNull(big.add(far))
        assertNull(big.add(far))
        assertNotNull(big.add(far))
    }
}
