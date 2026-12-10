package com.grant.freestreaminghub.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A record of the film's sound as it plays, for lining subtitles up with the voices. The TV's
 * player hands each block of decoded audio to [feedPcm16]; this keeps one number per 10 ms of
 * video: the loudness of the voice band (300–3000 Hz, two simple filters), and with 5.1 sound
 * only the center channel, where dialogue lives. [SubtitleSync] does the matching.
 */
class SpeechTrack {
    private val lock = Any()
    /** Voice-band loudness (dB) per 10 ms frame; NaN = not heard. */
    private var frames = FloatArray(0)
    private var frame = -1L
    private var sum = 0.0
    private var count = 0
    private var frameLen = 0L
    private var rate = 0
    private val highPass = Biquad()
    private val lowPass = Biquad()

    /**
     * One block of 16-bit PCM (interleaved [channels]) whose first sample is at [mediaTimeUs]
     * (time in the video). Called on the player's audio thread; doesn't move [buffer]'s position.
     */
    fun feedPcm16(buffer: ByteBuffer, mediaTimeUs: Long, channels: Int, sampleRate: Int) {
        if (channels <= 0 || sampleRate <= 0 || mediaTimeUs < 0) return
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        val start = b.position()
        val frameBytes = 2 * channels
        val n = b.remaining() / frameBytes
        if (n == 0) return
        val center = if (channels >= 3) 2 else -1
        synchronized(lock) {
            if (sampleRate != rate) {
                rate = sampleRate
                frameLen = sampleRate / 100L
                highPass.set(highPass = true, f0 = 300.0, sampleRate = sampleRate)
                lowPass.set(highPass = false, f0 = 3000.0, sampleRate = sampleRate)
                frame = -1
            }
            val first = mediaTimeUs * sampleRate / 1_000_000
            var edge = (frame + 1) * frameLen
            for (i in 0 until n) {
                val s = first + i
                if (s >= edge || s < frame * frameLen) {
                    close()
                    frame = s / frameLen
                    edge = (frame + 1) * frameLen
                }
                val o = start + i * frameBytes
                val x = when {
                    center >= 0 -> b.getShort(o + 2 * center).toDouble()
                    channels >= 2 -> (b.getShort(o) + b.getShort(o + 2)) * 0.5
                    else -> b.getShort(o).toDouble()
                } / 32768.0
                val y = lowPass.step(highPass.step(x))
                sum += y * y
                count++
            }
        }
    }

    private fun close() {
        if (frame >= 0 && count >= frameLen / 2 && frame < MAX_FRAMES) {
            val i = frame.toInt()
            if (i >= frames.size) {
                val grown = FloatArray(maxOf(i + 1, frames.size * 2, 60_000)) { Float.NaN }
                frames.copyInto(grown)
                frames = grown
            }
            frames[i] = (10 * log10(sum / count + 1e-10)).toFloat()
        }
        sum = 0.0
        count = 0
    }

    /** The 10 ms values from [fromMs] to [toMs] (NaN where not heard). */
    fun snapshot(fromMs: Long, toMs: Long): FloatArray = synchronized(lock) {
        val a = (fromMs / FRAME_MS).toInt().coerceAtLeast(0)
        val b = (toMs / FRAME_MS).toInt().coerceAtLeast(a)
        FloatArray(b - a) { j -> frames.getOrElse(a + j) { Float.NaN } }
    }

    /** How much of [fromMs]..[toMs] has been heard, in ms. */
    fun heardMs(fromMs: Long, toMs: Long): Long = snapshot(fromMs, toMs).count { !it.isNaN() } * FRAME_MS

    /** A second-order filter (RBJ cookbook), Q = 0.707. */
    private class Biquad {
        private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

        fun set(highPass: Boolean, f0: Double, sampleRate: Int) {
            val w = 2 * Math.PI * f0 / sampleRate
            val alpha = sin(w) / (2 * 0.707)
            val c = cos(w)
            val a0 = 1 + alpha
            if (highPass) { b0 = (1 + c) / 2; b1 = -(1 + c); b2 = (1 + c) / 2 } else { b0 = (1 - c) / 2; b1 = 1 - c; b2 = (1 - c) / 2 }
            b0 /= a0; b1 /= a0; b2 /= a0
            a1 = -2 * c / a0; a2 = (1 - alpha) / a0
            x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
        }

        fun step(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    companion object {
        const val FRAME_MS = 10L
        /** Up to 6 hours of video. */
        private const val MAX_FRAMES = 6 * 3600 * 100L
    }
}

/**
 * How subtitles line up with the video: a cue written for c ms shows at c × [scale] + [offsetMs].
 * [scale] is 1 unless the subtitle file was made for a version at another frame rate (PAL 25 fps
 * vs film 23.976 fps drifts 4%). [confidence]: how far the match stands above chance; [margin]:
 * how far it beats the best other timing more than 1.5 s away.
 */
data class SyncFit(val offsetMs: Long, val scale: Double, val confidence: Double, val margin: Double) {
    /** Good enough to count as one vote (two agreeing votes move the captions). */
    val usable: Boolean get() = confidence >= 2.8 && margin >= 1.5
}

/**
 * Finds the subtitle timing that best matches when people talk, the idea behind tools like
 * ffsubsync. Speech is where the voice band is loud *and* its loudness jumps around the way
 * syllables do (music and engine noise are loud but steady). Every shift up to ±20 s in 50 ms
 * steps is tried, at the usual frame rates, and the one where cues land on speech most wins.
 * Tuned on real films (Hub Movies' SyncCheck): matches stay within ~0.2 s, and another title's
 * subtitles never pass.
 */
object SubtitleSync {
    private const val BIN = 5            // 10 ms frames per 50 ms bin
    private const val RANGE_BINS = 400   // ±20 s
    private val SCALES = doubleArrayOf(1.0, 25.0 / 23.976, 23.976 / 25.0)

    /** [frames] from [SpeechTrack.snapshot] starting at [fromMs]. Null if too little to judge. */
    fun fit(frames: FloatArray, fromMs: Long, cues: List<Cue>): SyncFit? {
        val f = speechness(frames) ?: return null
        val n = f.size
        val heard = BooleanArray(n) { !f[it].isNaN() }
        var mean = 0.0
        var cnt = 0
        for (i in 0 until n) if (heard[i]) { mean += f[i]; cnt++ }
        if (cnt < 90_000 / 50) return null
        mean /= cnt
        val v = FloatArray(n) { if (heard[it]) (f[it] - mean).toFloat() else 0f }
        val toMs = fromMs + n * 50L
        val r = RANGE_BINS
        var best: SyncFit? = null
        for (k in SCALES) {
            val subs = FloatArray(n + 2 * r)
            var inside = 0
            for (c in cues) {
                val s = (c.startMs * k).toLong()
                val e = (c.endMs * k).toLong()
                if (e < fromMs - 20_000 || s > toMs + 20_000) continue
                if (s >= fromMs && e <= toMs) inside++
                val a = ((s - fromMs) / 50 + r).toInt().coerceIn(0, subs.size)
                val z = ((e - fromMs) / 50 + r).toInt().coerceIn(0, subs.size)
                for (j in a until z) subs[j] = 1f
            }
            if (inside < 10) continue
            val scores = DoubleArray(2 * r + 1)
            for (di in 0..2 * r) {
                val d = di - r
                var acc = 0.0
                val base = r - d
                for (i in 0 until n) acc += v[i] * subs[base + i]
                scores[di] = acc
            }
            var bi = 0
            for (i in scores.indices) if (scores[i] > scores[bi]) bi = i
            val m = scores.average()
            val sd = sqrt(scores.sumOf { (it - m) * (it - m) } / scores.size)
            if (sd <= 0) continue
            var second = Double.NEGATIVE_INFINITY
            for (i in scores.indices) if (abs(i - bi) > 30 && scores[i] > second) second = scores[i]
            val conf = (scores[bi] - m) / sd
            val margin = if (second > m) (scores[bi] - m) / (second - m) else 9.0
            if (best == null || conf > best.confidence) best = SyncFit((bi - r) * 50L, k, conf, margin)
        }
        return best
    }

    /**
     * Per 50 ms: how speech-like the sound is, 0..1 (rank of loudness × rank of how much the
     * loudness varies over ~0.3 s, both within this stretch). NaN where not heard.
     */
    internal fun speechness(frames: FloatArray): FloatArray? {
        val idx = frames.indices.filter { !frames[it].isNaN() }.toIntArray()
        if (idx.size < 2 * 60 * 100) return null
        // Variation: standard deviation over the surrounding 30 frames (heard ones).
        val mod = FloatArray(frames.size) { Float.NaN }
        val half = 15
        for (i in idx) {
            var s = 0.0; var s2 = 0.0; var c = 0
            for (j in maxOf(0, i - half) until minOf(frames.size, i + half)) {
                val x = frames[j]
                if (!x.isNaN()) { s += x; s2 += x * x; c++ }
            }
            if (c >= 10) { val m = s / c; mod[i] = sqrt(maxOf(0.0, s2 / c - m * m)).toFloat() }
        }
        val level = rank(frames, idx)
        val vari = rank(mod, idx)
        val bins = frames.size / BIN
        return FloatArray(bins) { b ->
            var s = 0.0; var c = 0
            for (j in b * BIN until b * BIN + BIN) {
                val a = level[j]; val m = vari[j]
                if (!a.isNaN() && !m.isNaN()) { s += a * m; c++ }
            }
            if (c >= 3) (s / c).toFloat() else Float.NaN
        }
    }

    /** Each heard value's rank within the stretch, 0..1 (NaN elsewhere). */
    private fun rank(values: FloatArray, idx: IntArray): FloatArray {
        val heard = idx.filter { !values[it].isNaN() }
        val order = heard.sortedBy { values[it] }
        val out = FloatArray(values.size) { Float.NaN }
        val n = order.size.coerceAtLeast(1)
        order.forEachIndexed { rnk, i -> out[i] = rnk.toFloat() / n }
        return out
    }
}

/**
 * Decides when to move the captions. A fit is one vote; the timing changes only when two of
 * the last three usable votes agree (within 0.3 s; all three, each clearly ahead, when the shift
 * is over 8 s or the frame rate differs). Later agreeing votes keep it tracking.
 */
class CaptionSyncer {
    private val votes = ArrayDeque<SyncFit?>()

    /** Adds a fit; returns the timing to use now, or null to keep the current one. */
    fun add(fit: SyncFit?): SyncFit? {
        votes.addLast(fit?.takeIf { it.usable })
        while (votes.size > 4) votes.removeFirst()
        val recent = votes.toList().takeLast(3).filterNotNull()
        for (a in recent.indices.reversed()) {
            val agreeing = recent.filter { it.scale == recent[a].scale && abs(it.offsetMs - recent[a].offsetMs) <= 300 }
            // Big shifts (or a frame-rate change) are rarer and easier to fake: all three votes,
            // each clearly ahead of any other timing.
            val big = abs(recent[a].offsetMs) > 8_000 || recent[a].scale != 1.0
            val ok = if (big) agreeing.size >= 3 && agreeing.all { it.margin >= 2.0 } else agreeing.size >= 2
            if (ok) {
                val off = agreeing.map { it.offsetMs }.average().toLong()
                return SyncFit((off / 25) * 25, recent[a].scale, agreeing.maxOf { it.confidence }, agreeing.maxOf { it.margin })
            }
        }
        return null
    }

    fun reset() = votes.clear()
}
