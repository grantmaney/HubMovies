package com.grant.freestreaminghub.ui.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.grant.freestreaminghub.data.BROWSER_UA
import com.grant.freestreaminghub.data.SOUND_SYNC_AUTO
import com.grant.freestreaminghub.data.SpeechTrack
import java.nio.ByteBuffer

// The TV app's video player: ExoPlayer behind the shared VideoPlayer interface.
// The Windows app (desktop/) has its own copy of this file that uses VLC.

/** A player for [now], already loading and set to play (from [NowPlaying.startMs]). */
@Composable
@OptIn(UnstableApi::class)
fun rememberVideoPlayer(now: NowPlaying, soundSyncMs: Int): VideoPlayer {
    val context = LocalContext.current
    return remember {
        // Some streams' servers only answer requests that name the player's site (Referer).
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(BROWSER_UA)
            .setAllowCrossProtocolRedirects(true)
            .apply { now.referer?.let { setDefaultRequestProperties(mapOf("Referer" to it)) } }
        val speech = SpeechTrack()
        var sink: HubAudioSink? = null
        // The sound goes through HubAudioSink: it shares the decoded sound with SpeechTrack and
        // can hold the picture back for a slow soundbar.
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? {
                val base = super.buildAudioSink(context, false, enableAudioTrackPlaybackParams) ?: return null
                return HubAudioSink(base, speech).also { sink = it }
            }
        }
        val selector = DefaultTrackSelector(context)
        val exo = ExoPlayer.Builder(context, renderers)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
        ExoVideoPlayer(exo, selector, sink, speech, now, soundSyncMs)
    }
}

/** Where the picture is drawn: ExoPlayer's own view, with its controls and caption layer off. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: VideoPlayer, modifier: Modifier = Modifier) {
    val exo = (player as ExoVideoPlayer).exo
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = exo
                useController = false // The shared Compose controls instead.
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                keepScreenOn = true
                isFocusable = false
            }
        },
        // PlayerView's own caption layer stays hidden; the player screen draws captions.
        update = { view -> view.subtitleView?.visibility = android.view.View.GONE },
    )
}

@OptIn(UnstableApi::class)
private class ExoVideoPlayer(
    val exo: ExoPlayer,
    private val selector: DefaultTrackSelector,
    private val sink: HubAudioSink?,
    override val speech: SpeechTrack,
    now: NowPlaying,
    soundSyncMs: Int,
) : VideoPlayer {
    override var listener: VideoPlayer.Listener? = null
        set(value) {
            field = value
            // A video that couldn't even start is reported once the screen is listening.
            startError?.let { err -> startError = null; value?.onError(err) }
        }
    /** Set when the video couldn't be loaded at all (e.g. a stream format the app can't play). */
    private var startError: String? = null
    private var syncMs = soundSyncMs
    private var speed = 1f
    /** Tunneling failed once on this video; it stays off. */
    private var tunnelingBroken = false

    private val events = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { listener?.onIsPlayingChanged(isPlaying) }
        override fun onPlayerError(error: PlaybackException) {
            // A decoder that claims tunneled playback but can't do it: play the normal way.
            if (tunneled() && !tunnelingBroken) {
                tunnelingBroken = true
                applySync()
                exo.prepare()
                exo.play()
                return
            }
            listener?.onError(error.errorCodeName)
        }
        override fun onPlaybackStateChanged(state: Int) {
            listener?.onState(isBuffering = state == Player.STATE_BUFFERING, isEnded = state == Player.STATE_ENDED)
        }
    }

    init {
        val media = MediaItem.Builder()
            .setUri(now.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(now.title).build())
            .build()
        applySync()
        exo.addListener(events)
        // A stream the player can't load shows the player's error (which tries the next quality
        // or finds the video again) instead of closing the app.
        try {
            exo.setMediaItem(media)
            if (now.startMs > 0) exo.seekTo(now.startMs)
            exo.prepare()
            exo.playWhenReady = true
        } catch (e: RuntimeException) {
            startError = "ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED"
        }
    }

    /**
     * Automatic: "tunneled" playback, where the TV's video hardware times each picture to the
     * sound's real way out (how the streaming apps keep a soundbar in sync). Not while playing
     * faster or slower (most TVs can't tunnel then). A set delay: the normal way, picture held back.
     */
    private fun tunneled() = syncMs == SOUND_SYNC_AUTO && speed == 1f && !tunnelingBroken

    private fun applySync() {
        val tunnel = tunneled()
        if (selector.parameters.tunnelingEnabled != tunnel) {
            selector.setParameters(selector.buildUponParameters().setTunnelingEnabled(tunnel))
        }
        sink?.delayUs = if (syncMs > 0) syncMs * 1000L else 0L
    }

    override fun setSoundSync(ms: Int) {
        if (ms == syncMs) return
        syncMs = ms
        applySync()
    }

    override val currentPosition get() = exo.currentPosition
    override val duration get() = exo.duration.coerceAtLeast(0)
    override val isPlaying get() = exo.isPlaying
    override fun play() = exo.play()
    override fun pause() = exo.pause()
    override fun seekTo(positionMs: Long) {
        lastSeekAt = android.os.SystemClock.elapsedRealtime()
        clockStrikes = 0
        exo.seekTo(positionMs)
    }

    private var lastSeekAt = 0L
    private var clockStrikes = 0

    /**
     * With tunneled playback the TV's video chip keeps picture and sound together, and the
     * position it reports back can go wrong after a jump (Skip intro, skipping ahead) on some
     * TVs, which throws the captions off. The sound being handed over says where the video
     * really is (just ahead of what's heard): if the reported position stays more than a few
     * seconds away from it, this video goes back to the normal clock from the right place.
     */
    override fun checkClock() {
        val s = sink ?: return
        if (!tunneled() || !exo.isPlaying) { clockStrikes = 0; return }
        val now = android.os.SystemClock.elapsedRealtime()
        val fed = s.lastMediaMs
        if (fed < 0 || now - lastSeekAt < 3_000 || now - s.lastFedAt > 1_500) return
        val gap = exo.currentPosition - fed
        clockStrikes = if (gap > 2_500 || gap < -6_000) clockStrikes + 1 else 0
        if (clockStrikes >= 20) { // ~2 s of a steady mismatch (checked 10 times a second)
            android.util.Log.i("Reaper", "Player clock off by $gap ms after a jump: leaving tunneled playback")
            tunnelingBroken = true
            clockStrikes = 0
            applySync()
            seekTo((fed - 1_000).coerceAtLeast(0))
        }
    }
    override fun setSpeed(speed: Float) {
        this.speed = speed
        exo.setPlaybackSpeed(speed)
        applySync()
    }
    override fun release() {
        exo.removeListener(events)
        exo.release()
    }
}

/**
 * ExoPlayer's normal sound output with two additions: each block of decoded sound is also
 * handed to [speech] (with its time in the video), and the reported sound clock can run [delayUs]
 * behind, which makes ExoPlayer show each picture that much later (to match a soundbar's delay).
 */
@OptIn(UnstableApi::class)
private class HubAudioSink(sink: AudioSink, private val speech: SpeechTrack) : ForwardingAudioSink(sink) {
    @Volatile var delayUs = 0L
    private var pcm16 = false
    private var channels = 0
    private var rate = 0
    private var streamOffsetUs = 0L
    private var lastFedUs = Long.MIN_VALUE
    /** Video time (ms) of the latest sound handed to the TV, and when (elapsedRealtime). */
    @Volatile var lastMediaMs = -1L
    @Volatile var lastFedAt = 0L

    override fun flush() {
        lastMediaMs = -1L
        lastFedUs = Long.MIN_VALUE
        super.flush()
    }

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val f = config.format
        pcm16 = f.sampleMimeType == MimeTypes.AUDIO_RAW && f.pcmEncoding == C.ENCODING_PCM_16BIT
        channels = f.channelCount
        rate = f.sampleRate
        super.configure(config)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // The same block comes back until it's all written; share it once.
        if (presentationTimeUs != lastFedUs) {
            lastFedUs = presentationTimeUs
            lastMediaMs = (presentationTimeUs - streamOffsetUs) / 1000
            lastFedAt = android.os.SystemClock.elapsedRealtime()
            if (pcm16) runCatching { speech.feedPcm16(buffer, presentationTimeUs - streamOffsetUs, channels, rate) }
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val p = super.getCurrentPositionUs(sourceEnded)
        val d = delayUs
        return if (p == AudioSink.CURRENT_POSITION_NOT_SET || d == 0L) p else p - d
    }
}
