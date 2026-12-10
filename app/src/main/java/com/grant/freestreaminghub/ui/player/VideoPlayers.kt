package com.grant.freestreaminghub.ui.player

import android.net.Uri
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
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

// The TV app's video player: ExoPlayer behind the shared VideoPlayer interface.
// The Windows app (desktop/) has its own copy of this file that uses VLC.

/** A player for [now], already loading and set to play (and to start at its resume point). */
@Composable
@OptIn(UnstableApi::class)
fun rememberVideoPlayer(now: NowPlaying): VideoPlayer {
    val context = LocalContext.current
    return remember {
        // Some streams' servers only answer requests that name the player's site (Referer).
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(BROWSER_UA)
            .setAllowCrossProtocolRedirects(true)
            .apply { now.referer?.let { setDefaultRequestProperties(mapOf("Referer" to it)) } }
        val exo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .build()
        ExoVideoPlayer(exo, now)
    }
}

private const val BROWSER_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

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
        // PlayerView's own caption layer stays hidden; the player screen draws them.
        update = { view -> view.subtitleView?.visibility = android.view.View.GONE },
    )
}

private class ExoVideoPlayer(val exo: ExoPlayer, now: NowPlaying) : VideoPlayer {
    override var listener: VideoPlayer.Listener? = null

    private val events = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { listener?.onIsPlayingChanged(isPlaying) }
        override fun onCues(cueGroup: CueGroup) {
            listener?.onCues(cueGroup.cues.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) })
        }
        override fun onPlaybackStateChanged(state: Int) {
            listener?.onState(isBuffering = state == Player.STATE_BUFFERING, isEnded = state == Player.STATE_ENDED)
        }
    }

    init {
        val title = now.title
        val media = MediaItem.Builder()
            .setUri(now.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .apply {
                now.captions?.let {
                    setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(it))
                                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                                .setLanguage("en")
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build(),
                        ),
                    )
                }
            }
            .build()
        exo.addListener(events)
        exo.setMediaItem(media)
        if (now.startMs > 0) exo.seekTo(now.startMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    override val currentPosition get() = exo.currentPosition
    override val duration get() = exo.duration.coerceAtLeast(0)
    override val isPlaying get() = exo.isPlaying
    override fun play() = exo.play()
    override fun pause() = exo.pause()
    override fun seekTo(positionMs: Long) = exo.seekTo(positionMs)
    override fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)
    override fun release() {
        exo.removeListener(events)
        exo.release()
    }
}
