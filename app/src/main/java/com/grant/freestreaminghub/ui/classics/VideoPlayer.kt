package com.grant.freestreaminghub.ui.classics

/**
 * What the classics player screen needs from a video player. The TV app builds one on ExoPlayer
 * and the Windows app on VLC (each app's VideoPlayers.kt has rememberVideoPlayer and
 * VideoSurface), so PlayerScreen's controls, captions and Up next are shared.
 * Every call happens on the UI thread.
 */
interface VideoPlayer {
    /** Milliseconds into the film. */
    val currentPosition: Long

    /** The film's length in milliseconds; 0 until it's known. */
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

        /** The caption lines to show right now (empty = none); the screen draws them itself. */
        fun onCues(lines: List<String>)
        fun onState(isBuffering: Boolean, isEnded: Boolean)
    }
}
