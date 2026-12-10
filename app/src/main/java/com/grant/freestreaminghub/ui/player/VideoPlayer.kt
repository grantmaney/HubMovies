package com.grant.freestreaminghub.ui.player

/**
 * What the player screen needs from a video player. The TV app builds one on ExoPlayer
 * and the Windows app on VLC (each app's VideoPlayers.kt has rememberVideoPlayer and
 * VideoSurface), so PlayerScreen's controls, captions and Next episode are shared.
 * Every call happens on the UI thread.
 */
interface VideoPlayer {
    /** Milliseconds into the video. */
    val currentPosition: Long

    /** The video's length in milliseconds; 0 until it's known. */
    val duration: Long
    val isPlaying: Boolean

    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(speed: Float)
    fun release()

    /** Hears what changes (on the UI thread). */
    var listener: Listener?

    interface Listener {
        fun onIsPlayingChanged(isPlaying: Boolean)
        fun onState(isBuffering: Boolean, isEnded: Boolean)

        /** The video can't play (link refused, network gone); [message] is for the error line. */
        fun onError(message: String)
    }
}
