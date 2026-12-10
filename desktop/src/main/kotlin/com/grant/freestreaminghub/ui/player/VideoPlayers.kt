package com.grant.freestreaminghub.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.io.File
import java.nio.ByteBuffer
import javax.swing.SwingUtilities
import javax.swing.Timer
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat

// The Windows app's video player: VLC (the installed VLC app's engine, through the vlcj
// library, as in Sports LIVE for Windows) behind the shared VideoPlayer interface. VLC hands
// each decoded frame back to us and Compose draws it, so the shared controls and captions sit on
// top of the film just like on the TV. Sound goes straight from VLC to the speakers.

/** One VLC engine for every film; null when VLC isn't installed. */
private val factory: MediaPlayerFactory? by lazy {
    if (!NativeDiscovery().discover()) return@lazy null
    // No title overlay and no subtitles drawn by VLC (the player screen draws captions itself).
    // Test runs (Snapshot.kt) are silent: no film sound through the PC's speakers.
    val silent = if (System.getProperty("hub.silent") == "true") arrayOf("--no-audio") else emptyArray()
    MediaPlayerFactory("--no-video-title-show", "--no-snapshot-preview", "--quiet", "--no-sub-autodetect-file", *silent)
}

/** A player for [now], already loading and set to play (and to start at its resume point). */
@Composable
fun rememberVideoPlayer(now: NowPlaying): VideoPlayer = remember { VlcVideoPlayer(now) }

/** Where the picture is drawn: the newest frame, scaled to fit, centered. */
@Composable
fun VideoSurface(player: VideoPlayer, modifier: Modifier = Modifier) {
    val p = player as VlcVideoPlayer
    if (p.missingVlc) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("Videos play through VLC. Install it from videolan.org, then try again.", style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    Canvas(modifier) {
        val img = p.frame ?: return@Canvas
        val scale = minOf(size.width / img.width, size.height / img.height)
        val w = (img.width * scale).toInt()
        val h = (img.height * scale).toInt()
        drawImage(
            img,
            dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()),
            dstSize = IntSize(w, h),
            filterQuality = FilterQuality.Medium,
        )
    }
}

/**
 * One film in VLC. VLC calls back on its own threads; everything the screen hears is moved to
 * the UI thread first (SwingUtilities.invokeLater).
 */
private class VlcVideoPlayer(private val now: NowPlaying) : VideoPlayer {
    private val mp: EmbeddedMediaPlayer? = factory?.mediaPlayers()?.newEmbeddedMediaPlayer()
    val missingVlc = mp == null
    @Volatile private var released = false
    private val frames = Frames()
    private val captions: List<Cue> = now.captions?.let(::readSrt).orEmpty()
    private var shownCues = emptyList<String>()

    private var playing = false
    private var ended = false
    /** Where to start when a finished film is played again (VLC must reopen it). */
    private var restartAt = 0L
    private var speed = 1f

    /** The newest video frame (Compose state: the picture redraws when it changes). */
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set

    override var listener: VideoPlayer.Listener? = null

    // Captions follow the film's clock (VLC's own subtitle drawing is off).
    private val captionClock = Timer(200) { updateCues() }

    init {
        if (mp != null) {
            mp.videoSurface().set(factory!!.videoSurfaces().newVideoSurface(frames, frames, true))
            mp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                override fun opening(mediaPlayer: MediaPlayer) = ui { listener?.onState(isBuffering = true, isEnded = false) }
                override fun buffering(mediaPlayer: MediaPlayer, newCache: Float) = ui {
                    if (!ended) listener?.onState(isBuffering = newCache < 100f, isEnded = false)
                }
                override fun playing(mediaPlayer: MediaPlayer) = ui {
                    ended = false
                    setPlaying(true)
                    listener?.onState(isBuffering = false, isEnded = false)
                    if (speed != 1f) mp.controls().setRate(speed)
                }
                override fun paused(mediaPlayer: MediaPlayer) = ui { setPlaying(false) }
                override fun stopped(mediaPlayer: MediaPlayer) = ui { setPlaying(false) }
                override fun finished(mediaPlayer: MediaPlayer) = ui {
                    ended = true
                    restartAt = 0
                    setPlaying(false)
                    listener?.onState(isBuffering = false, isEnded = true)
                }
                override fun error(mediaPlayer: MediaPlayer) = ui {
                    setPlaying(false)
                    listener?.onState(isBuffering = false, isEnded = false)
                }
            })
            captionClock.start()
            open(now.startMs)
        } else {
            SwingUtilities.invokeLater { listener?.onState(isBuffering = false, isEnded = false) }
        }
    }

    private fun ui(block: () -> Unit) = SwingUtilities.invokeLater { if (!released) block() }

    private fun setPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        listener?.onIsPlayingChanged(value)
    }

    private fun open(startMs: Long) {
        val options = buildList {
            if (startMs > 0) add(":start-time=${startMs / 1000.0}")
            // A 3 s cushion against a slow server.
            add(":network-caching=3000")
            // Some streams' servers only answer requests that name the player's site.
            now.referer?.let { add(":http-referrer=$it") }
        }
        mp?.media()?.play(now.url, *options.toTypedArray())
    }

    override val currentPosition: Long
        get() = if (ended) duration else mp?.status()?.time()?.coerceAtLeast(0) ?: 0

    override val duration: Long
        get() = mp?.status()?.length()?.coerceAtLeast(0) ?: 0

    override val isPlaying: Boolean get() = playing

    override fun play() {
        val mp = mp ?: return
        if (ended) {
            ended = false
            listener?.onState(isBuffering = true, isEnded = false)
            open(restartAt)
        } else {
            mp.controls().setPause(false)
        }
    }

    override fun pause() { mp?.controls()?.setPause(true) }

    override fun seekTo(positionMs: Long) {
        val mp = mp ?: return
        if (ended) restartAt = positionMs else mp.controls().setTime(positionMs)
        updateCues()
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        mp?.controls()?.setRate(speed)
    }

    override fun release() {
        if (released) return
        released = true
        captionClock.stop()
        frame = null
        val mp = mp ?: return
        // Stopping VLC can take a moment; don't hold up the screen.
        Thread { runCatching { mp.controls().stop(); mp.release() } }.apply { isDaemon = true }.start()
    }

    private fun updateCues() {
        if (released || captions.isEmpty()) return
        val t = currentPosition
        val lines = captions.filter { t >= it.startMs && t < it.endMs }.flatMap { it.lines }
        if (lines != shownCues) {
            shownCues = lines
            listener?.onCues(lines)
        }
    }

    /** Receives VLC's decoded frames (BGRA) and turns each into a Compose picture. */
    private inner class Frames : BufferFormatCallback, RenderCallback {
        private var info = ImageInfo(1, 1, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
        private var bytes = ByteArray(4)
        // Three pictures in turn, so the one on screen is never the one being filled.
        private val ring = Array(3) { Bitmap() }
        private var next = 0
        private val lock = Any()

        override fun getBufferFormat(sourceWidth: Int, sourceHeight: Int): BufferFormat {
            synchronized(lock) {
                info = ImageInfo(sourceWidth, sourceHeight, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
                bytes = ByteArray(sourceWidth * sourceHeight * 4)
            }
            return RV32BufferFormat(sourceWidth, sourceHeight)
        }

        override fun newFormatSize(bufferWidth: Int, bufferHeight: Int, displayWidth: Int, displayHeight: Int) = Unit
        override fun allocatedBuffers(buffers: Array<out ByteBuffer>) = Unit
        override fun lock(mediaPlayer: MediaPlayer) = Unit
        override fun unlock(mediaPlayer: MediaPlayer) = Unit

        override fun display(mediaPlayer: MediaPlayer, nativeBuffers: Array<out ByteBuffer>, bufferFormat: BufferFormat, displayWidth: Int, displayHeight: Int) {
            if (released) return
            val buffer = nativeBuffers[0]
            buffer.rewind()
            val bitmap: Bitmap
            synchronized(lock) {
                if (buffer.remaining() < bytes.size) return
                buffer.get(bytes)
                bitmap = ring[next]
                next = (next + 1) % ring.size
                bitmap.installPixels(info, bytes, info.width * 4)
            }
            frame = bitmap.asComposeImageBitmap()
        }
    }
}

/** One caption: shown from [startMs] until [endMs]. */
private class Cue(val startMs: Long, val endMs: Long, val lines: List<String>)

/** Reads an .srt file (Captions.localFile has already fixed the Archive's 2-digit milliseconds). */
private fun readSrt(file: File): List<Cue> = runCatching {
    val time = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")
    fun ms(m: MatchResult): Long {
        val (h, min, s, frac) = m.destructured
        return ((h.toLong() * 60 + min.toLong()) * 60 + s.toLong()) * 1000 + frac.padEnd(3, '0').toLong()
    }
    file.readText().replace("\r", "").split(Regex("\n\\s*\n")).mapNotNull { block ->
        val rows = block.trim().lines()
        val timing = rows.indexOfFirst { "-->" in it }.takeIf { it >= 0 } ?: return@mapNotNull null
        val stamps = time.findAll(rows[timing]).toList()
        if (stamps.size < 2) return@mapNotNull null
        // Strip simple tags (<i>, {\an8}) the TV's player also ignores.
        val text = rows.drop(timing + 1).map { it.replace(Regex("<[^>]+>|\\{[^}]+\\}"), "").trim() }.filter { it.isNotEmpty() }
        Cue(ms(stamps[0]), ms(stamps[1]), text).takeIf { text.isNotEmpty() }
    }
}.getOrDefault(emptyList())
