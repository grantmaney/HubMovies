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

    /**
     * Lip sync for a soundbar or receiver: [com.grant.freestreaminghub.data.SOUND_SYNC_AUTO]
     * lets the device's own video hardware keep them together; 0 or more holds the picture back
     * that many ms (the sound comes out of the speakers late).
     */
    fun setSoundSync(ms: Int)

    /** The sound so far, for lining subtitles up with voices; null where the player can't share it. */
    val speech: com.grant.freestreaminghub.data.SpeechTrack?
    /** Checks the player's clock still matches the video (called 10 times a second). */
    fun checkClock() {}

    /** Hears what changes (on the UI thread). */
    var listener: Listener?

    interface Listener {
        fun onIsPlayingChanged(isPlaying: Boolean)
        fun onState(isBuffering: Boolean, isEnded: Boolean)

        /** The video can't play (link refused, network gone); [message] is for the error line. */
        fun onError(message: String)
    }
}
