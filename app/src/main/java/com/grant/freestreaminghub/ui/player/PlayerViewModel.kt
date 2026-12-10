package com.grant.freestreaminghub.ui.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.CaptionMode
import com.grant.freestreaminghub.data.CaptionSyncer
import com.grant.freestreaminghub.data.SpeechTrack
import com.grant.freestreaminghub.data.SubtitleSync
import com.grant.freestreaminghub.data.SyncFit
import com.grant.freestreaminghub.data.EpisodeSegments
import com.grant.freestreaminghub.data.FoundStream
import com.grant.freestreaminghub.data.PlaybackPrefs
import com.grant.freestreaminghub.data.Segments
import com.grant.freestreaminghub.data.StreamSource
import com.grant.freestreaminghub.data.StreamTarget
import com.grant.freestreaminghub.data.Streams
import com.grant.freestreaminghub.data.SubtitleTrack
import com.grant.freestreaminghub.data.Subtitles
import com.grant.freestreaminghub.data.ThumbTrack
import com.grant.freestreaminghub.data.Thumbnails
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TmdbDetail
import com.grant.freestreaminghub.data.TmdbEpisode
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.data.WatchProgress
import com.grant.freestreaminghub.ui.PlayerRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * What's loaded in the player. [title] is the movie or show; [episodeLine] is "S1 E2 · The
 * Kingsroad" for episodes. [url] is one quality's playlist; [referer] goes with its requests.
 */
data class NowPlaying(
    val target: StreamTarget,
    val title: String,
    val episodeLine: String?,
    val description: String,
    val url: String,
    val referer: String?,
    val quality: StreamSource?,
    val startMs: Long,
)

/** A show's next episode, for the Next episode card. */
data class NextEpisode(val season: Int, val episode: Int, val name: String, val still: String?) {
    val label: String get() = "S$season E$episode" + (name.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
}

/**
 * Subtitle timing: a cue written for c ms shows at c × [scale] + [offsetMs]. [auto]: lined up
 * with the voices by itself ([matched] once it has found them); off after Earlier/Later.
 */
data class CaptionTiming(val offsetMs: Long = 0, val scale: Double = 1.0, val auto: Boolean = true, val matched: Boolean = false) {
    /** The subtitle-file time to show at video time [positionMs]. */
    fun cueTime(positionMs: Long): Long = ((positionMs - offsetMs) / scale).toLong()
}

/** Whether subtitles are loading, missing, or ready. */
enum class CaptionStatus { Off, Loading, Ready, NotFound }

sealed interface PlayerUi {
    /** Looking for the video (the loading screen shows the title and backdrop meanwhile). */
    data class Finding(val title: String, val episodeLine: String?, val backdrop: String?) : PlayerUi
    data class Playing(val now: NowPlaying) : PlayerUi
    data class Failed(val title: String, val message: String) : PlayerUi
}

/**
 * Runs the player screen's work off the UI: finding the stream for the title (Streams), then,
 * while it plays, preview thumbnails, subtitles, intro/credits times and the next episode.
 * Playing the next episode reuses this ViewModel (the screen stays; only the video changes).
 */
class PlayerViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {
    private val route = savedStateHandle.toRoute<PlayerRoute>()

    private val _ui = MutableStateFlow<PlayerUi>(PlayerUi.Finding("", null, null))
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    val prefs: StateFlow<PlaybackPrefs> = HubApp.settings.playback
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlaybackPrefs())

    private val _stream = MutableStateFlow<FoundStream?>(null)
    /** Every quality of the current video (for the Quality options). */
    val stream: StateFlow<FoundStream?> = _stream.asStateFlow()

    private val _thumbs = MutableStateFlow<ThumbTrack?>(null)
    val thumbs: StateFlow<ThumbTrack?> = _thumbs.asStateFlow()

    private val _subtitles = MutableStateFlow<SubtitleTrack?>(null)
    val subtitles: StateFlow<SubtitleTrack?> = _subtitles.asStateFlow()
    private val _captionStatus = MutableStateFlow(CaptionStatus.Off)
    val captionStatus: StateFlow<CaptionStatus> = _captionStatus.asStateFlow()

    private val _captionTiming = MutableStateFlow(CaptionTiming())
    val captionTiming: StateFlow<CaptionTiming> = _captionTiming.asStateFlow()
    private val syncer = CaptionSyncer()
    private var syncJob: Job? = null

    private val _segments = MutableStateFlow(EpisodeSegments())
    val segments: StateFlow<EpisodeSegments> = _segments.asStateFlow()

    private val _next = MutableStateFlow<NextEpisode?>(null)
    val next: StateFlow<NextEpisode?> = _next.asStateFlow()

    /** Playback speed (1 = normal); kept across episodes and quality changes. */
    var speed: Float = 1f

    private var detail: TmdbDetail? = null
    private val seasons = HashMap<Int, List<TmdbEpisode>>()
    private var target = StreamTarget(route.mediaType, route.id, route.season.takeIf { route.mediaType == "tv" }, route.episode.takeIf { route.mediaType == "tv" })
    private var job: Job? = null
    private var extrasJob: Job? = null
    private var retriedFresh = false

    init {
        start(target, route.startMs)
    }

    /** Finds and plays [t] from [startMs]. */
    private fun start(t: StreamTarget, startMs: Long) {
        target = t
        retriedFresh = false
        job?.cancel()
        extrasJob?.cancel()
        _stream.value = null
        _thumbs.value = null
        useTrack(null)
        _segments.value = EpisodeSegments()
        _next.value = null
        job = viewModelScope.launch {
            val streamJob = async { runCatching { Streams.find(t) }.getOrNull() }
            val d = detail ?: runCatching {
                if (t.isTv) TmdbClient.api.tvDetail(t.tmdbId) else TmdbClient.api.movieDetail(t.tmdbId)
            }.getOrNull()?.also { detail = it }
            val ep = if (t.isTv) episodeInfo(t.season ?: 1, t.episode ?: 1) else null
            val title = d?.displayTitle ?: ""
            val line = if (t.isTv) "S${t.season} E${t.episode}" + (ep?.name?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") else d?.year
            _ui.value = PlayerUi.Finding(title, line, TmdbImages.backdrop(ep?.stillPath ?: d?.backdropPath) ?: TmdbImages.backdrop(d?.backdropPath))
            val found = streamJob.await() ?: runCatching { Streams.find(t, fresh = true) }.getOrNull()
            if (found == null) {
                _ui.value = PlayerUi.Failed(
                    title,
                    if (!Streams.configured) "Playing needs STREAM_FEED_URL in local.properties (then rebuild the app)."
                    else "Couldn't find this ${if (t.isTv) "episode" else "movie"} on the stream site. It may not be there yet, or the site didn't answer. Try again in a moment.",
                )
                return@launch
            }
            _stream.value = found
            val source = found.pick(prefs.value.quality)
            _ui.value = PlayerUi.Playing(
                NowPlaying(
                    target = t,
                    title = title,
                    episodeLine = line,
                    description = ep?.overview?.takeIf { it.isNotBlank() } ?: d?.overview.orEmpty(),
                    url = source.url,
                    referer = found.referer,
                    quality = source,
                    startMs = startMs,
                ),
            )
            loadExtras(t, found, d, ep)
        }
    }

    /** The extras that can arrive after the video starts. */
    private fun loadExtras(t: StreamTarget, found: FoundStream, d: TmdbDetail?, ep: TmdbEpisode?) {
        extrasJob = viewModelScope.launch {
            launch { _thumbs.value = found.thumbnails?.let { Thumbnails.load(it, found.referer) } }
            launch { loadSubtitles() }
            if (t.isTv && t.season != null && t.episode != null) {
                launch { _segments.value = runCatching { Segments.load(t.tmdbId, d?.imdbId, t.season, t.episode) }.getOrDefault(EpisodeSegments()) }
                launch { _next.value = runCatching { findNext(t.season, t.episode) }.getOrNull() }
            }
        }
    }

    private suspend fun loadSubtitles() {
        val mode = prefs.value.captions
        if (mode == CaptionMode.Off) {
            _captionStatus.value = CaptionStatus.Off
            return
        }
        val d = detail
        val imdb = d?.imdbId
        if (imdb == null) {
            _captionStatus.value = CaptionStatus.NotFound
            return
        }
        _captionStatus.value = CaptionStatus.Loading
        val runtime = if (target.isTv) target.season?.let { s -> seasons[s]?.firstOrNull { it.episodeNumber == target.episode }?.runtime } else d.runtime
        val track = Subtitles.load(imdb, target.season, target.episode, cc = mode == CaptionMode.EnglishCC, runtimeMin = runtime)
            ?: if (mode == CaptionMode.EnglishCC) Subtitles.load(imdb, target.season, target.episode, cc = false, runtimeMin = runtime) else null
        useTrack(track)
        _captionStatus.value = if (track != null) CaptionStatus.Ready else CaptionStatus.NotFound
    }

    fun setCaptions(mode: CaptionMode) {
        viewModelScope.launch {
            HubApp.settings.updatePlayback { it.copy(captions = mode) }
            prefs.first { it.captions == mode }
            useTrack(null)
            loadSubtitles()
        }
    }

    /** A new subtitle file: start from the timing found for it last time, and keep matching. */
    private fun useTrack(track: SubtitleTrack?) {
        syncer.reset()
        val saved = track?.tag?.takeIf { it.isNotEmpty() }?.let(Subtitles::savedSync)
        _captionTiming.value = if (saved != null) CaptionTiming(saved.offsetMs, saved.scale, auto = true, matched = true) else CaptionTiming()
        _subtitles.value = track
    }

    /** Earlier/Later: moves the captions by hand (auto-matching stops until Auto is chosen). */
    fun nudgeCaptions(deltaMs: Long) {
        val t = _captionTiming.value
        _captionTiming.value = t.copy(offsetMs = (t.offsetMs + deltaMs).coerceIn(-30_000, 30_000), auto = false)
    }

    /** Sound sync (Auto, or how long the picture waits); saved for every video. */
    fun setSoundSync(ms: Int) {
        viewModelScope.launch { HubApp.settings.updatePlayback { it.copy(soundSyncMs = ms) } }
    }

    /** Back to matching captions to the voices by itself. */
    fun autoCaptions() {
        syncer.reset()
        _captionTiming.value = _captionTiming.value.copy(auto = true)
    }

    /**
     * Lines subtitles up with the voices heard over the last few minutes (called every 30 s while
     * captions are on). The match moves the captions only when it's sure (see CaptionSyncer).
     */
    fun matchCaptions(speech: SpeechTrack, positionMs: Long) {
        val track = _subtitles.value ?: return
        if (!_captionTiming.value.auto || syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            val from = (positionMs - 6 * 60_000L).coerceAtLeast(0)
            val fit: SyncFit? = withContext(Dispatchers.Default) {
                SubtitleSync.fit(speech.snapshot(from, positionMs), from, track.cues)
            }
            val lock = syncer.add(fit) ?: return@launch
            val t = _captionTiming.value
            if (!t.auto || _subtitles.value !== track) return@launch
            _captionTiming.value = CaptionTiming(lock.offsetMs, lock.scale, auto = true, matched = true)
            if (track.tag.isNotEmpty()) withContext(Dispatchers.IO) { Subtitles.saveSync(track.tag, lock) }
        }
    }

    /** Switches picture quality, carrying on from [positionMs]; also saved as the default. */
    fun setQuality(source: StreamSource, positionMs: Long) {
        val now = (ui.value as? PlayerUi.Playing)?.now ?: return
        if (source == now.quality) return
        _ui.value = PlayerUi.Playing(now.copy(url = source.url, quality = source, startMs = positionMs))
        val q = com.grant.freestreaminghub.data.VideoQuality.entries.firstOrNull { it.height == source.height }
        if (q != null) viewModelScope.launch { HubApp.settings.updatePlayback { it.copy(quality = q) } }
    }

    /**
     * The video stopped with an error at [positionMs]: try the next quality down; when none are
     * left, find the title again once (its links may have expired), then give up.
     */
    fun onPlaybackError(positionMs: Long, message: String) {
        val now = (ui.value as? PlayerUi.Playing)?.now ?: return
        val found = _stream.value
        val lower = now.quality?.let { q -> found?.below(q) }
        if (lower != null) {
            _ui.value = PlayerUi.Playing(now.copy(url = lower.url, quality = lower, startMs = positionMs))
            return
        }
        if (!retriedFresh) {
            retriedFresh = true
            Streams.forget(target)
            viewModelScope.launch {
                _ui.value = PlayerUi.Finding(now.title, now.episodeLine, null)
                val again = runCatching { Streams.find(target, fresh = true) }.getOrNull()
                if (again == null) {
                    _ui.value = PlayerUi.Failed(now.title, "The video stopped and couldn't be found again ($message).")
                } else {
                    _stream.value = again
                    val s = again.pick(prefs.value.quality)
                    _ui.value = PlayerUi.Playing(now.copy(url = s.url, referer = again.referer, quality = s, startMs = positionMs))
                }
            }
            return
        }
        _ui.value = PlayerUi.Failed(now.title, "The video stopped playing ($message).")
    }

    fun retry() = start(target, 0)

    /** Plays the next episode now. */
    fun playNext() {
        val n = _next.value ?: return
        // The show's record moves to the next episode now, even if this one's credits run long.
        detail?.displayTitle?.let { title ->
            val upNext = WatchProgress(target.key, title, 0, 0, System.currentTimeMillis(), n.season, n.episode)
            HubApp.appScope.launch { HubApp.library.saveProgress(upNext) }
        }
        start(StreamTarget("tv", target.tmdbId, n.season, n.episode), 0)
    }

    /** Finds the next episode's video early (near the end of this one), so it starts at once. */
    fun prefetchNext() {
        val n = _next.value ?: return
        val t = StreamTarget("tv", target.tmdbId, n.season, n.episode)
        if (Streams.cached(t) == null) HubApp.appScope.launch { runCatching { Streams.find(t) } }
    }

    /**
     * Saves where playback is. When an episode is finished and there's a next one, the show's
     * record moves on to it, so Continue watching and Play offer the next episode.
     */
    fun saveProgress(t: StreamTarget, positionMs: Long, durationMs: Long) {
        // A save from the previous episode's player (closing after Next) is ignored.
        if (positionMs <= 0 || t != target) return
        val title = detail?.displayTitle ?: return
        val p = WatchProgress(t.key, title, positionMs, durationMs, System.currentTimeMillis(), t.season, t.episode)
        val n = _next.value
        val record = if (t.isTv && p.isFinished && n != null) {
            WatchProgress(t.key, title, 0, 0, System.currentTimeMillis(), n.season, n.episode)
        } else {
            p
        }
        HubApp.appScope.launch { HubApp.library.saveProgress(record) }
    }

    private suspend fun episodes(season: Int): List<TmdbEpisode> =
        seasons[season] ?: runCatching { TmdbClient.api.tvSeason(target.tmdbId, season).episodes }.getOrDefault(emptyList()).also { seasons[season] = it }

    private suspend fun episodeInfo(season: Int, episode: Int): TmdbEpisode? = episodes(season).firstOrNull { it.episodeNumber == episode }

    /** The episode after S[season]E[episode] that has aired: later in the season, else the next season's first. */
    private suspend fun findNext(season: Int, episode: Int): NextEpisode? {
        val today = LocalDate.now().toString()
        fun aired(e: TmdbEpisode) = e.airDate.isNullOrBlank() || e.airDate <= today
        episodes(season).filter { it.episodeNumber > episode }.minByOrNull { it.episodeNumber }?.takeIf(::aired)?.let {
            return NextEpisode(season, it.episodeNumber, it.name, it.stillPath)
        }
        val nextSeason = detail?.seasons?.map { it.seasonNumber }?.filter { it > season && it > 0 }?.minOrNull() ?: return null
        val first = episodes(nextSeason).minByOrNull { it.episodeNumber }?.takeIf(::aired) ?: return null
        return NextEpisode(nextSeason, first.episodeNumber, first.name, first.stillPath)
    }

    override fun onCleared() {
        job?.cancel()
        extrasJob?.cancel()
    }
}

