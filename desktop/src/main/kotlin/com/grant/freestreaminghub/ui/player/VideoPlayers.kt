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
import com.grant.freestreaminghub.data.BROWSER_UA
import java.nio.ByteBuffer
import javax.swing.SwingUtilities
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
fun rememberVideoPlayer(now: NowPlaying, soundSyncMs: Int): VideoPlayer = remember { VlcVideoPlayer(now).also { it.setSoundSync(soundSyncMs) } }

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

    private var playing = false
    private var ended = false
    /** Where to start when a finished film is played again (VLC must reopen it). */
    private var restartAt = 0L
    private var speed = 1f

    /** The newest video frame (Compose state: the picture redraws when it changes). */
    var frame by mutableStateOf<ImageBitmap?>(null)
        private set

    override var listener: VideoPlayer.Listener? = null

    /** VLC can't share its sound with the app, so subtitles keep their own timing on the PC. */
    override val speech: com.grant.freestreaminghub.data.SpeechTrack? = null
    private var soundSyncMs = 0

    /** VLC plays the sound early instead of holding the picture back (same effect). */
    override fun setSoundSync(ms: Int) {
        soundSyncMs = ms.coerceAtLeast(0)
        mp?.audio()?.setDelay(-soundSyncMs * 1000L)
    }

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
                    if (soundSyncMs > 0) mp.audio().setDelay(-soundSyncMs * 1000L)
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
                    listener?.onError("VLC couldn't open the video")
                }
            })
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
            add(":http-user-agent=$BROWSER_UA")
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
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        mp?.controls()?.setRate(speed)
    }

    override fun release() {
        if (released) return
        released = true
        frame = null
        val mp = mp ?: return
        // Stopping VLC can take a moment; don't hold up the screen.
        Thread { runCatching { mp.controls().stop(); mp.release() } }.apply { isDaemon = true }.start()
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
