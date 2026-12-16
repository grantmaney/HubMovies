package com.grant.freestreaminghub.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.grant.freestreaminghub.data.BROWSER_UA
import com.grant.freestreaminghub.data.CaptionBackground
import com.grant.freestreaminghub.data.CaptionMode
import com.grant.freestreaminghub.data.PlaybackPrefs
import com.grant.freestreaminghub.data.SOUND_SYNC_AUTO
import com.grant.freestreaminghub.data.StreamSource
import com.grant.freestreaminghub.data.ThumbTrack
import com.grant.freestreaminghub.data.Thumb
import androidx.compose.runtime.collectAsState
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.ui.components.PrimaryButton
import com.grant.freestreaminghub.ui.components.SecondaryButton
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.theme.Hub
import com.grant.freestreaminghub.ui.theme.Manrope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@Composable
fun PlayerScreen(onExit: () -> Unit, viewModel: PlayerViewModel = viewModel { PlayerViewModel(createSavedStateHandle()) }) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = ui) {
            is PlayerUi.Finding -> Finding(s, onExit)
            is PlayerUi.Failed -> Failed(s, onRetry = viewModel::retry, onExit = onExit)
            // A new video (next episode, other quality) gets a fresh player.
            is PlayerUi.Playing -> key(s.now.target, s.now.url, s.now.startMs) { Player(s.now, viewModel, onExit) }
        }
    }
}

/** While the stream is being found: the title over its picture, and a spinner. */
@Composable
private fun Finding(s: PlayerUi.Finding, onExit: () -> Unit) {
    BackHandler { onExit() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(s) { slow = false; delay(6_000); slow = true }
    Box(Modifier.fillMaxSize().focusRequester(focus).focusable()) {
        s.backdrop?.let {
            AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f })
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 64.dp, end = 64.dp)) {
            s.episodeLine?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.7f)) }
            Text(s.title, style = MaterialTheme.typography.displaySmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Spinner(Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Text(
                    if (slow) "Still looking… the site is slow right now" else "Getting the video ready…",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.75f),
                )
            }
        }
    }
}

@Composable
private fun Failed(s: PlayerUi.Failed, onRetry: () -> Unit, onExit: () -> Unit) {
    BackHandler { onExit() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(64.dp), verticalArrangement = Arrangement.Center) {
        Text(s.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
        Text(s.message, style = MaterialTheme.typography.bodyLarge, color = Hub.TextDim, modifier = Modifier.padding(top = 10.dp, bottom = 24.dp).widthIn(max = 760.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PrimaryButton("Try again", onRetry, Modifier.focusRequester(focus))
            SecondaryButton("Back", onExit)
        }
    }
}

private val Speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * Fast-forward/rewind speeds; Right/Left step through them while fast-forwarding (holding steps
 * up by itself). 400× crosses a 2-hour film in about 18 seconds; 10× is for landing precisely.
 */
private val TrickDial = listOf(-400, -120, -40, -10, 10, 40, 120, 400)
private val ClockFmt = DateTimeFormatter.ofPattern("h:mm a")

/** The button in the bottom-right corner: Skip intro/recap, or the next episode. */
private sealed interface Corner {
    data class Skip(val label: String, val toMs: Long) : Corner
    data class Next(val next: NextEpisode, val secondsLeft: Int?) : Corner
}

@Composable
private fun Player(now: NowPlaying, vm: PlayerViewModel, onExit: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val stream by vm.stream.collectAsStateWithLifecycle()
    val thumbs by vm.thumbs.collectAsStateWithLifecycle()
    val subtitles by vm.subtitles.collectAsStateWithLifecycle()
    val captionStatus by vm.captionStatus.collectAsStateWithLifecycle()
    val captionTiming by vm.captionTiming.collectAsStateWithLifecycle()
    val segments by vm.segments.collectAsStateWithLifecycle()
    val next by vm.next.collectAsStateWithLifecycle()
    // ExoPlayer on the TV, VLC on the PC (VideoPlayers.kt in each app).
    val player = rememberVideoPlayer(now, prefs.soundSyncMs)

    // ---- State the overlay reads ----
    var position by remember { mutableLongStateOf(now.startMs) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var ended by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(vm.speed) }
    var controlsVisible by remember { mutableStateOf(now.startMs == 0L) }
    var panelOpen by remember { mutableStateOf(false) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Scrubbing: arrows move a target time; the player jumps there once you stop pressing.
    var scrubTarget by remember { mutableStateOf<Long?>(null) }
    var lastScrubAt by remember { mutableLongStateOf(0L) }
    // Quick skips with the controls hidden: direction, when the streak started, and total seconds so far.
    var skipFlash by remember { mutableStateOf<Triple<Int, Long, Int>?>(null) }
    var lastSkipAt by remember { mutableLongStateOf(0L) }
    // Fast-forward/rewind ("trick play"): speed (0 = off) and where it has got to. The video
    // pauses meanwhile; the preview pictures show where you are.
    var trick by remember { mutableIntStateOf(0) }
    var trickPos by remember { mutableLongStateOf(0L) }
    var trickResume by remember { mutableStateOf(true) }
    var lastTrickStep by remember { mutableLongStateOf(0L) }
    // Holding an arrow: the remote repeats the key quickly.
    var holdDir by remember { mutableIntStateOf(0) }
    var holdCount by remember { mutableIntStateOf(0) }
    var lastDirAt by remember { mutableLongStateOf(0L) }
    // Next episode: dismissed with Back (to watch the credits).
    var upNextDismissed by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    val autoSkipped = remember { mutableSetOf<Long>() }
    var notice by remember { mutableStateOf<Pair<String, Long>?>(null) }
    // Current caption lines, drawn by Compose (on top of the controls' shading, never under it).
    var cues by remember { mutableStateOf(emptyList<String>()) }
    val timelineFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }
    val cornerFocus = remember { FocusRequester() }
    var cornerFocused by remember { mutableStateOf(false) }
    var refocus by remember { mutableIntStateOf(0) }
    // A Back press handled here (closing a layer) must not also leave when the key comes up.
    var backUsed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save() {
        // Read the player on the main thread (ExoPlayer requires it); only the numbers go to the save.
        vm.saveProgress(now.target, player.currentPosition, player.duration)
    }

    fun poke() {
        lastInteraction = System.currentTimeMillis()
        controlsVisible = true
    }

    fun flash(text: String) {
        notice = text to System.currentTimeMillis()
    }

    /** Taps on the timeline add up: 10 s per press; the player seeks 700 ms after the last one. */
    fun scrub(direction: Int) {
        val nowMs = System.currentTimeMillis()
        lastScrubAt = nowMs
        val base = scrubTarget ?: player.currentPosition
        val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        scrubTarget = (base + direction * 10_000L).coerceIn(0, max)
        SoundFx.tick()
        scope.launch {
            val mine = lastScrubAt
            delay(700)
            if (lastScrubAt == mine && trick == 0) {
                scrubTarget?.let { player.seekTo(it) }
                scrubTarget = null
            }
        }
    }

    fun startTrick(direction: Int) {
        trickPos = scrubTarget ?: player.currentPosition
        scrubTarget = null
        trickResume = player.isPlaying || ended
        player.pause()
        trick = if (direction > 0) 10 else -10
        lastTrickStep = System.currentTimeMillis()
        poke()
        SoundFx.move()
    }

    fun stepTrick(direction: Int) {
        val i = TrickDial.indexOf(trick).takeIf { it >= 0 } ?: return
        trick = TrickDial[(i + direction).coerceIn(0, TrickDial.lastIndex)]
        lastTrickStep = System.currentTimeMillis()
        SoundFx.tick()
        poke()
    }

    /** Plays from where fast-forwarding got to. */
    fun endTrick(commit: Boolean) {
        if (trick == 0) return
        trick = 0
        if (commit) player.seekTo(trickPos)
        if (commit || trickResume) player.play()
        poke()
        SoundFx.select()
    }

    fun playPause() {
        when {
            ended -> { player.seekTo(0); player.play() }
            player.isPlaying -> player.pause()
            else -> player.play()
        }
        SoundFx.select()
    }

    // ---- Skip intro / Next episode ----
    val introSpan = segments.recap?.takeIf { it.endMs != null && it.contains(position) && position < it.endMs - 2_000 }?.let { "Skip recap" to it }
        ?: segments.intro?.takeIf { it.endMs != null && it.contains(position) && position < it.endMs - 2_000 }?.let { "Skip intro" to it }
    // Credits: from the intro database when it's marked (and plausible), else the last 35 seconds.
    val creditsAt = segments.credits?.startMs?.takeIf { duration > 0 && it > duration * 0.6 && it < duration }
        ?: duration.takeIf { it > 300_000 }?.let { it - 35_000 }
    val upNextDue = next != null && !upNextDismissed && ((creditsAt != null && position >= creditsAt) || ended)
    val corner: Corner? = when {
        trick != 0 -> null
        upNextDue -> Corner.Next(next!!, countdown)
        introSpan != null && !prefs.autoSkipIntro -> Corner.Skip(introSpan.first, introSpan.second.endMs!!)
        else -> null
    }

    fun cornerAction(c: Corner) {
        when (c) {
            is Corner.Skip -> { player.seekTo(c.toMs); SoundFx.select() }
            is Corner.Next -> { save(); vm.playNext() }
        }
    }

    // Skip intros by themselves when that's switched on (once per intro, so you can go back to it).
    LaunchedEffect(introSpan?.second?.startMs, prefs.autoSkipIntro) {
        val (label, span) = introSpan ?: return@LaunchedEffect
        if (prefs.autoSkipIntro && span.startMs !in autoSkipped && span.endMs != null) {
            autoSkipped += span.startMs
            player.seekTo(span.endMs)
            flash(if (label == "Skip recap") "Skipped the recap" else "Skipped the intro")
        }
    }

    // Next episode countdown: 15 s, then it plays (Back cancels it). Without auto-play, the card just waits.
    LaunchedEffect(upNextDue, prefs.autoplayNext) {
        countdown = null
        if (!upNextDue || !prefs.autoplayNext) return@LaunchedEffect
        for (s in 15 downTo 1) {
            countdown = s
            delay(1_000)
        }
        save()
        vm.playNext()
    }
    // Ended before the countdown finished (no credits): go straight on.
    LaunchedEffect(ended) {
        if (ended && next != null && prefs.autoplayNext && !upNextDismissed) {
            save()
            vm.playNext()
        }
    }
    // Find the next episode's video a few minutes early, so it starts at once.
    val nearEnd = duration > 0 && duration - position < 180_000
    LaunchedEffect(nearEnd, next) { if (nearEnd && next != null) vm.prefetchNext() }

    DisposableEffect(player) {
        player.setSpeed(vm.speed)
        player.listener = object : VideoPlayer.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onState(isBuffering: Boolean, isEnded: Boolean) {
                buffering = isBuffering
                if (isEnded != ended) {
                    ended = isEnded
                    if (isEnded) save()
                }
            }
            override fun onError(message: String) {
                vm.onPlaybackError(player.currentPosition.takeIf { it > 0 } ?: now.startMs, message)
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // Pause only when the app goes out of sight (Home on the TV, minimized on the PC).
                // ON_PAUSE alone also fires on the PC whenever another window is clicked.
                Lifecycle.Event.ON_STOP -> {
                    player.pause()
                    save()
                }
                // Coming back (e.g. clicking the PC window again) can leave nothing focused, so
                // keys and Back would go nowhere: give focus back to what was focused.
                Lifecycle.Event.ON_RESUME -> refocus++
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.listener = null
            save()
            player.release()
        }
    }

    // Clock: update times, save progress every 10 s, hide controls after 5 s idle.
    LaunchedEffect(player) {
        var ticks = 0
        while (true) {
            position = player.currentPosition
            duration = player.duration
            if (++ticks % 40 == 0 && player.isPlaying) save()
            if (controlsVisible && !panelOpen && trick == 0 && player.isPlaying && scrubTarget == null &&
                System.currentTimeMillis() - lastInteraction > 5_000
            ) {
                controlsVisible = false
            }
            delay(250)
        }
    }

    // Captions follow the video closely (10 times a second).
    LaunchedEffect(player, subtitles, prefs.captionsOn, captionTiming) {
        val track = subtitles
        if (!prefs.captionsOn || track == null) {
            cues = emptyList()
            return@LaunchedEffect
        }
        while (true) {
            player.checkClock()
            val lines = track.at(captionTiming.cueTime(player.currentPosition))
            if (lines != cues) cues = lines
            delay(100)
        }
    }

    // Every 30 s while captions are on: line them up with the voices heard so far.
    LaunchedEffect(player, subtitles, prefs.captionsOn) {
        val speech = player.speech ?: return@LaunchedEffect
        if (!prefs.captionsOn || subtitles == null) return@LaunchedEffect
        while (true) {
            delay(30_000)
            if (player.isPlaying) vm.matchCaptions(speech, player.currentPosition)
        }
    }

    // Sound sync changes (panel or Settings) apply at once.
    LaunchedEffect(prefs.soundSyncMs) { player.setSoundSync(prefs.soundSyncMs) }

    // Fast-forward: move the preview position at the chosen speed, by the time that really passed
    // (a busy TV can't slow it down); stop at either end.
    LaunchedEffect(trick != 0) {
        var last = System.nanoTime()
        while (trick != 0) {
            delay(50)
            val t = System.nanoTime()
            val elapsedMs = (t - last) / 1_000_000
            last = t
            val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
            trickPos = (trickPos + trick * elapsedMs).coerceIn(0, max)
            if ((trick < 0 && trickPos == 0L) || (trick > 0 && trickPos >= max - 1_000)) endTrick(commit = true)
        }
    }

    LaunchedEffect(ended) { if (ended && next == null) controlsVisible = true }

    LaunchedEffect(controlsVisible, panelOpen, refocus) {
        when {
            !controlsVisible -> { panelOpen = false; runCatching { rootFocus.requestFocus() } }
            panelOpen -> runCatching { panelFocus.requestFocus() }
            else -> runCatching { timelineFocus.requestFocus() }
        }
    }
    // The corner button keeps focus only while it's there.
    LaunchedEffect(corner == null) { if (corner == null && cornerFocused) runCatching { timelineFocus.requestFocus() } }

    // Back: stop fast-forwarding, close the panel, hide the controls, close Next episode, then leave.
    BackHandler(enabled = !controlsVisible && trick == 0 && !upNextDue) { onExit() }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { e ->
                val dir = when (e.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                val isBack = e.key == Key.Back || e.key == Key.Escape
                if (e.type == KeyEventType.KeyUp) {
                    if (dir != 0) holdCount = 0
                    if (isBack && backUsed) {
                        backUsed = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val nowMs = System.currentTimeMillis()
                // A held arrow repeats every ~50 ms: four quick repeats in a row = holding.
                if (dir != 0) {
                    holdCount = if (dir == holdDir && nowMs - lastDirAt < 200) holdCount + 1 else 1
                    holdDir = dir
                    lastDirAt = nowMs
                }
                val wasHidden = !controlsVisible
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter
                // The remote's Back, or Esc / the mouse's back button on the PC.
                val back = isBack
                backUsed = back && (trick != 0 || panelOpen || controlsVisible || upNextDue)
                val ff = e.key == Key.MediaFastForward
                val rew = e.key == Key.MediaRewind
                when {
                    trick != 0 -> {
                        when {
                            back -> endTrick(commit = false)
                            ok || e.key == Key.MediaPlayPause || e.key == Key.MediaPlay -> endTrick(commit = true)
                            // Taps step the speed; holding steps it up every 1.5 s.
                            dir != 0 || ff || rew -> {
                                val d = if (ff) 1 else if (rew) -1 else dir
                                if (holdCount <= 1 || nowMs - lastTrickStep > 1_500) stepTrick(d)
                            }
                            else -> poke()
                        }
                        true
                    }
                    // Back steps out one level: panel, then controls, then (BackHandler) the player.
                    // Handled here because Compose would otherwise use Back to move focus to this Box.
                    back && panelOpen -> { panelOpen = false; true }
                    back && controlsVisible -> { controlsVisible = false; true }
                    back && upNextDue -> { upNextDismissed = true; SoundFx.back(); true }
                    back -> false
                    e.key == Key.MediaPlayPause -> { playPause(); poke(); true }
                    ff || rew -> { startTrick(if (ff) 1 else -1); true }
                    // Holding Left/Right (not in the panel): fast-forward or rewind.
                    dir != 0 && holdCount >= 4 && !panelOpen && !cornerFocused -> { startTrick(dir); true }
                    wasHidden && ok && corner != null -> { cornerAction(corner); true }
                    wasHidden && ok -> { playPause(); poke(); true }
                    wasHidden && dir != 0 -> {
                        player.seekTo((player.currentPosition + dir * 10_000).coerceAtLeast(0))
                        val prev = skipFlash
                        // Presses in a row (same direction, within 1.2 s) add up in one bubble: 10, 20, 30...
                        skipFlash = if (prev != null && prev.first == dir && nowMs - lastSkipAt < 1_200) {
                            Triple(dir, prev.second, prev.third + 10)
                        } else {
                            Triple(dir, nowMs, 10)
                        }
                        lastSkipAt = nowMs
                        SoundFx.tick()
                        true
                    }
                    // Down from playback goes straight to subtitles, quality & speed.
                    wasHidden && e.key == Key.DirectionDown -> { poke(); panelOpen = true; SoundFx.move(); true }
                    wasHidden -> { poke(); true }
                    else -> { lastInteraction = nowMs; false }
                }
            },
    ) {
        VideoSurface(player, Modifier.fillMaxSize())

        if (buffering && !ended && trick == 0) Spinner(Modifier.align(Alignment.Center))

        skipFlash?.let { (dir, at, total) ->
            key(at) { SkipBubble(dir, total, lastSkipAt, Modifier.align(if (dir < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 140.dp)) }
        }

        AnimatedVisibility(visible = controlsVisible, enter = fadeIn(tween(220)), exit = fadeOut(tween(320))) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 1f to Color.Transparent)))
                // Top: the time of day, and the picture quality.
                Row(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    now.quality?.takeIf { it.height > 0 }?.let {
                        Text(
                            it.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.width(18.dp))
                    }
                    Text(
                        LocalTime.now().format(ClockFmt),
                        style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 12f)),
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f)))
                        .padding(start = 64.dp, end = 64.dp, top = 160.dp, bottom = 30.dp),
                ) {
                    now.episodeLine?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.65f)) }
                    Text(
                        now.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, bottom = 18.dp),
                    )
                    Timeline(
                        position = position,
                        duration = duration,
                        target = if (trick != 0) trickPos else scrubTarget,
                        trick = trick,
                        playing = playing && !ended,
                        speed = speed,
                        thumbs = thumbs,
                        referer = now.referer,
                        focus = timelineFocus,
                        onPlayPause = { playPause(); poke() },
                        onScrub = { scrub(it); poke() },
                        onDown = { panelOpen = true; poke(); SoundFx.move() },
                        onUp = { if (corner != null) runCatching { cornerFocus.requestFocus() } },
                        onInteract = ::poke,
                    )
                    AnimatedVisibility(
                        visible = panelOpen,
                        enter = expandVertically(tween(260)) + fadeIn(tween(260)),
                        exit = shrinkVertically(tween(200)) + fadeOut(tween(200)),
                    ) {
                        InfoPanel(
                            now = now,
                            prefs = prefs,
                            captionStatus = captionStatus,
                            captionTiming = captionTiming,
                            qualities = stream?.sources.orEmpty(),
                            speed = speed,
                            firstFocus = panelFocus,
                            onCaptions = { vm.setCaptions(it); SoundFx.select() },
                            onNudge = { vm.nudgeCaptions(it); SoundFx.tick() },
                            onAutoTiming = { vm.autoCaptions(); SoundFx.select() },
                            onSoundSync = { ms -> vm.setSoundSync(ms); SoundFx.tick() },
                            onQuality = { q -> save(); vm.setQuality(q, player.currentPosition); SoundFx.select() },
                            onSpeed = { s -> speed = s; vm.speed = s; player.setSpeed(s); SoundFx.select() },
                            onClose = { panelOpen = false; SoundFx.move() },
                            onInteract = ::poke,
                        )
                    }
                    if (!panelOpen) {
                        Text(
                            "▾  Subtitles, quality & speed      Hold ▸ to fast-forward",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                }
            }
        }

        // Captions sit just above the controls while they show, and hide while the panel is open.
        val captionLift by animateDpAsState(if (controlsVisible) 230.dp else 44.dp, tween(260), label = "captionLift")
        if (prefs.captionsOn && !panelOpen && cues.isNotEmpty() && trick == 0) {
            Captions(cues, prefs, Modifier.align(Alignment.BottomCenter).padding(bottom = captionLift))
        }

        // Skip intro / Next episode, bottom right (above the controls when they show).
        val cornerLift by animateDpAsState(if (controlsVisible) 250.dp else 56.dp, tween(260), label = "cornerLift")
        AnimatedVisibility(
            visible = corner != null,
            enter = fadeIn(tween(250)) + slideInHorizontally(tween(300)) { it / 3 },
            exit = fadeOut(tween(200)) + slideOutHorizontally(tween(250)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 64.dp, bottom = cornerLift),
        ) {
            val shown = remember { mutableStateOf(corner) }
            if (corner != null) shown.value = corner
            shown.value?.let { c ->
                CornerButton(
                    corner = c,
                    focus = cornerFocus,
                    controlsVisible = controlsVisible,
                    onFocused = { cornerFocused = it },
                    onClick = { cornerAction(c) },
                    onDown = { runCatching { timelineFocus.requestFocus() } },
                )
            }
        }

        notice?.let { (text, at) ->
            key(at) { Notice(text, Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 44.dp)) }
        }
    }
}

/**
 * The timeline: a thin line that thickens when focused, with a playhead dot. While scrubbing or
 * fast-forwarding, a preview picture and the target time float above the line.
 */
@Composable
private fun Timeline(
    position: Long,
    duration: Long,
    target: Long?,
    trick: Int,
    playing: Boolean,
    speed: Float,
    thumbs: ThumbTrack?,
    referer: String?,
    focus: FocusRequester,
    onPlayPause: () -> Unit,
    onScrub: (Int) -> Unit,
    onDown: () -> Unit,
    onUp: () -> Unit,
    onInteract: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    fun frac(t: Long) = if (duration > 0) (t.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shown = target ?: position
    val track by animateDpAsState(if (focused) 7.dp else 4.dp, label = "track")
    val dot by animateDpAsState(if (focused) 16.dp else 0.dp, label = "dot")
    val head by animateFloatAsState(frac(shown), tween(if (target != null) 110 else 450), label = "head")
    val preview = target != null && thumbs != null
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().height(if (preview) 190.dp else if (target != null) 52.dp else 18.dp), contentAlignment = Alignment.BottomStart) {
            val w = maxWidth
            if (target != null) {
                // Preview picture and time above the playhead.
                val bubbleW = if (preview) 256.dp else 120.dp
                Column(
                    Modifier
                        .offset(x = (w * head - bubbleW / 2).coerceIn(0.dp, w - bubbleW), y = (-26).dp)
                        .width(bubbleW),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (preview) {
                        ThumbPreview(thumbs, shown, referer, Modifier.width(bubbleW).height(106.dp).clip(RoundedCornerShape(10.dp)).border(2.dp, Color.White, RoundedCornerShape(10.dp)))
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(
                        Modifier.background(Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (trick != 0) {
                            Text(
                                (if (trick > 0) "▶▶ " else "◀◀ ") + "${abs(trick)}×   ",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = Hub.Violet.copy(red = 0.75f),
                            )
                        }
                        Text(formatTime(shown), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), color = Hub.Ink)
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .focusRequester(focus)
                    .onFocusChanged {
                        focused = it.isFocused
                        if (it.isFocused) onInteract()
                    }
                    .onKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { onScrub(-1); true }
                            Key.DirectionRight -> { onScrub(1); true }
                            Key.DirectionCenter, Key.Enter -> { onPlayPause(); true }
                            Key.DirectionDown -> { onDown(); true }
                            Key.DirectionUp -> { onUp(); true }
                            else -> false
                        }
                    }
                    .focusable(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(track).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
                // Played part (where the video actually is).
                Box(Modifier.width(w * frac(position)).height(track).clip(CircleShape).background(Color.White.copy(alpha = if (target != null) 0.45f else 1f)))
                if (target != null) {
                    Box(Modifier.width(w * head).height(track).clip(CircleShape).background(Hub.Accent))
                }
                if (dot > 0.dp) {
                    Box(
                        Modifier
                            .offset(x = (w * head - dot / 2).coerceAtLeast(0.dp))
                            .size(dot)
                            .shadow(8.dp, CircleShape)
                            .background(Color.White, CircleShape),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayStateIcon(playing, Modifier.padding(end = 10.dp))
            Text(formatTime(shown), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = 0.9f))
            if (speed != 1f) {
                Text("   ${speedLabel(speed)}", style = MaterialTheme.typography.labelLarge, color = Hub.Violet)
            }
            Spacer(Modifier.weight(1f))
            if (duration > 0) {
                val remaining = ((duration - shown).coerceAtLeast(0) / speed).toLong()
                val ends = LocalTime.now().plusSeconds(remaining / 1000).format(ClockFmt)
                Text(
                    "−" + formatTime(remaining) + "   ·   Ends $ends",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

/**
 * One preview picture from the stream's sprite sheets: the sheet loads once (with the Referer
 * its server wants) and only this picture's part of it is drawn.
 */
@Composable
private fun ThumbPreview(thumbs: ThumbTrack, at: Long, referer: String?, modifier: Modifier = Modifier) {
    val t = thumbs.at(at) ?: return
    val ctx = LocalPlatformContext.current
    fun request(url: String) = ImageRequest.Builder(ctx)
        .data(url)
        .httpHeaders(NetworkHeaders.Builder().set("User-Agent", BROWSER_UA).apply { referer?.let { set("Referer", it) } }.build())
        .size(coil3.size.Size.ORIGINAL)
        .build()
    // Every sprite sheet loads up front (a film has a few dozen), so fast-forwarding at 400x
    // never waits on the network.
    LaunchedEffect(thumbs) {
        val loader = coil3.SingletonImageLoader.get(ctx)
        thumbs.images.forEach { loader.enqueue(request(it)) }
    }
    val req = remember(t.image) { request(t.image) }
    val painter = rememberAsyncImagePainter(req)
    val state by painter.state.collectAsState()
    // The last picture that was ready stays up until the next one is (no blank frames).
    var lastGood by remember { mutableStateOf<Pair<Thumb, androidx.compose.ui.graphics.painter.Painter>?>(null) }
    val ready = (state as? coil3.compose.AsyncImagePainter.State.Success)?.painter
    if (ready != null && lastGood?.let { it.first == t && it.second === ready } != true) lastGood = t to ready
    val (thumb, sheetPainter) = (if (ready != null) t to ready else lastGood) ?: run {
        Box(modifier.background(Color.Black))
        return
    }
    Canvas(modifier.background(Color.Black)) {
        val sheet = sheetPainter.intrinsicSize
        if (sheet.isUnspecified || sheet.width <= 0f) return@Canvas
        val scale = size.width / thumb.w
        val drawH = thumb.h * scale
        val top = (size.height - drawH) / 2
        clipRect(0f, top, size.width, top + drawH) {
            translate(-thumb.x * scale, top - thumb.y * scale) {
                with(sheetPainter) { draw(Size(sheet.width * scale, sheet.height * scale)) }
            }
        }
    }
}

/** Skip intro (a white pill) or Next episode (a card with the episode's picture and a countdown ring). */
@Composable
private fun CornerButton(
    corner: Corner,
    focus: FocusRequester,
    controlsVisible: Boolean,
    onFocused: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDown: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // With the controls hidden, OK presses this button (it looks focused).
    val lit = focused || !controlsVisible
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "cornerScale")
    val base = Modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .focusRequester(focus)
        .onFocusChanged { focused = it.isFocused; onFocused(it.isFocused); if (it.isFocused) SoundFx.move() }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.key) {
                Key.DirectionCenter, Key.Enter -> { onClick(); true }
                Key.DirectionDown -> { onDown(); true }
                Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp -> true
                else -> false
            }
        }
        .focusable()
    when (corner) {
        is Corner.Skip -> Text(
            corner.label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (lit) Hub.Ink else Color.White,
            modifier = base
                .background(if (lit) Color.White else Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .border(1.5.dp, Color.White.copy(alpha = if (lit) 0f else 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 26.dp, vertical = 12.dp),
        )
        is Corner.Next -> Row(
            base
                .width(470.dp)
                .background(Color(0xF0101118), RoundedCornerShape(16.dp))
                .border(2.dp, if (lit) Color.White else Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(width = 160.dp, height = 90.dp).clip(RoundedCornerShape(10.dp)).background(Hub.Surface), contentAlignment = Alignment.Center) {
                AsyncImage(model = TmdbImages.still(corner.next.still), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
                CountdownRing(corner.secondsLeft)
            }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text("Next episode", style = MaterialTheme.typography.labelMedium, color = Hub.Violet)
                Text(corner.next.label, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when (val s = corner.secondsLeft) {
                        null -> "OK to play  ·  Back to watch the credits"
                        else -> "Plays in $s  ·  Back to watch the credits"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** A play mark with a ring that fills as the 15-second countdown runs (just the mark without one). */
@Composable
private fun CountdownRing(secondsLeft: Int?) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(secondsLeft != null) {
        if (secondsLeft != null) {
            progress.snapTo(1f - secondsLeft / 15f)
            progress.animateTo(1f, tween(secondsLeft * 1000, easing = LinearEasing))
        }
    }
    Canvas(Modifier.size(46.dp)) {
        if (secondsLeft != null) {
            drawArc(Color.White.copy(alpha = 0.25f), 0f, 360f, false, style = Stroke(3.dp.toPx()))
            drawArc(Color.White, -90f, 360f * progress.value, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        val r = size.minDimension * 0.22f
        val c = center
        val path = Path().apply {
            moveTo(c.x - r * 0.7f, c.y - r)
            lineTo(c.x + r, c.y)
            lineTo(c.x - r * 0.7f, c.y + r)
            close()
        }
        drawPath(path, Color.White)
    }
}

/** Slides up under the timeline: the description, subtitles, quality and speed. */
@Composable
private fun InfoPanel(
    now: NowPlaying,
    prefs: PlaybackPrefs,
    captionStatus: CaptionStatus,
    captionTiming: CaptionTiming,
    qualities: List<StreamSource>,
    speed: Float,
    firstFocus: FocusRequester,
    onCaptions: (CaptionMode) -> Unit,
    onNudge: (Long) -> Unit,
    onAutoTiming: () -> Unit,
    onSoundSync: (Int) -> Unit,
    onQuality: (StreamSource) -> Unit,
    onSpeed: (Float) -> Unit,
    onClose: () -> Unit,
    onInteract: () -> Unit,
) {
    // Which row has focus: Up from the top row closes the panel.
    var row by remember { mutableIntStateOf(0) }
    Row(
        Modifier
            .padding(top = 22.dp)
            .fillMaxWidth()
            .background(Color(0xD9101118), RoundedCornerShape(18.dp))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(horizontal = 26.dp, vertical = 16.dp)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp && row == 0) { onClose(); true } else false
            },
        horizontalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("About", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.5f))
            Text(
                now.description.ifBlank { "No description available." },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PanelRow("Subtitles", note = when (captionStatus) {
                CaptionStatus.Loading -> "finding…"
                CaptionStatus.NotFound -> "none found"
                else -> null
            }) {
                CaptionMode.entries.forEach { m ->
                    val sel = prefs.captions == m
                    PanelOption(m.label, sel, if (sel) Modifier.focusRequester(firstFocus) else Modifier, onFocus = { row = 0 }, onClick = { onCaptions(m) }, onInteract = onInteract)
                }
            }
            var r = 1
            if (prefs.captionsOn && captionStatus == CaptionStatus.Ready) {
                val myRow = r++
                val t = captionTiming
                PanelRow("Timing", note = when {
                    t.auto && t.matched -> "matched to voices"
                    t.auto -> "matching…"
                    else -> "%+.2f s".format(t.offsetMs / 1000.0)
                }) {
                    PanelOption("Auto", t.auto, onFocus = { row = myRow }, onClick = onAutoTiming, onInteract = onInteract)
                    PanelOption("Earlier", false, onFocus = { row = myRow }, onClick = { onNudge(-250) }, onInteract = onInteract)
                    PanelOption("Later", false, onFocus = { row = myRow }, onClick = { onNudge(250) }, onInteract = onInteract)
                }
            }
            if (qualities.size > 1) {
                val myRow = r++
                PanelRow("Quality") {
                    qualities.distinctBy { it.label }.forEach { q ->
                        PanelOption(q.label, q == now.quality, onFocus = { row = myRow }, onClick = { onQuality(q) }, onInteract = onInteract)
                    }
                }
            }
            val soundRow = r++
            val sync = prefs.soundSyncMs
            // Sound out of step with lips (soundbars add delay): Earlier holds the picture back.
            PanelRow("Sound sync", note = if (sync < 0) "automatic" else if (sync == 0) "off" else "picture +$sync ms") {
                PanelOption("Auto", sync < 0, onFocus = { row = soundRow }, onClick = { onSoundSync(SOUND_SYNC_AUTO) }, onInteract = onInteract)
                PanelOption("Earlier", false, onFocus = { row = soundRow }, onClick = { onSoundSync((sync.coerceAtLeast(0) + 25).coerceAtMost(800)) }, onInteract = onInteract)
                PanelOption("Later", false, onFocus = { row = soundRow }, onClick = { onSoundSync((sync.coerceAtLeast(0) - 25).coerceAtLeast(0)) }, onInteract = onInteract)
            }
            val speedRow = r
            PanelRow("Speed") {
                Speeds.forEach { s ->
                    PanelOption(speedLabel(s), selected = speed == s, onFocus = { row = speedRow }, onClick = { onSpeed(s) }, onInteract = onInteract)
                }
            }
        }
    }
}

/** One line of the panel: its name (and a note under it) on the left, the options beside it. */
@Composable
private fun PanelRow(label: String, note: String? = null, options: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(128.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.55f))
            note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Hub.Violet.copy(alpha = 0.9f), maxLines = 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { options() }
    }
}

private fun speedLabel(s: Float) = if (s == 1f) "Normal" else "${s}×".replace(".0×", "×")

/** Text option in the panel: dim, bright when focused, a dot under the selected one. */
@Composable
private fun PanelOption(label: String, selected: Boolean, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit, onInteract: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (focused) 1f else if (selected) 0.9f else 0.5f, label = "a")
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "s")
    val pill by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "pill")
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) { onFocus(); onInteract(); SoundFx.move() }
            }
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionCenter || e.key == Key.Enter)) { onClick(); onInteract(); true } else false
            }
            .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold),
            color = lerp(Color.White.copy(alpha = alpha), Color.Black, pill),
            modifier = Modifier
                .background(Color.White.copy(alpha = pill), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
        Box(Modifier.padding(top = 2.dp).size(4.dp).background(if (selected) Color.White else Color.Transparent, CircleShape))
    }
}

/** A quick "↺ 10" / "10 ↻" that fades out where you pressed. */
@Composable
private fun SkipBubble(direction: Int, seconds: Int, pressedAt: Long, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    val pop = remember { Animatable(0.8f) }
    // Each new press (pressedAt changes) pops the bubble and restarts its fade.
    LaunchedEffect(pressedAt) {
        alpha.snapTo(1f)
        pop.snapTo(1.12f)
        pop.animateTo(1f, tween(180))
        delay(700)
        alpha.animateTo(0f, tween(400))
    }
    Box(
        modifier
            .size(118.dp)
            .graphicsLayer { this.alpha = alpha.value; scaleX = pop.value; scaleY = pop.value }
            .background(Color.Black.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (direction < 0) "↺ $seconds" else "$seconds ↻", style = MaterialTheme.typography.titleLarge, color = Color.White)
    }
}

/** A short message in the corner ("Skipped the intro") that fades after 2.5 s. */
@Composable
private fun Notice(text: String, modifier: Modifier = Modifier) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(200))
        delay(2_500)
        alpha.animateTo(0f, tween(400))
    }
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = Color.White,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha.value }
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** A thin spinning ring while video loads. */
@Composable
internal fun Spinner(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle")
    Canvas(modifier.size(46.dp)) {
        drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, style = Stroke(4.dp.toPx()))
        drawArc(Color.White, angle, 90f, false, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Caption lines in the viewer's chosen size, color and background, in the app font. */
@Composable
private fun Captions(lines: List<String>, prefs: PlaybackPrefs, modifier: Modifier = Modifier) {
    val outline = prefs.captionBackground == CaptionBackground.None
    val scale = prefs.captionSize.scale
    Column(modifier.fillMaxWidth(0.8f), horizontalAlignment = Alignment.CenterHorizontally) {
        lines.forEach { line ->
            Text(
                line,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = (28 * scale).sp,
                    lineHeight = (37 * scale).sp,
                    color = Color(prefs.captionColor.argb),
                    shadow = if (outline) Shadow(Color.Black, Offset(0f, 2f), blurRadius = 8f) else null,
                ),
                modifier = Modifier
                    .background(Color(prefs.captionBackground.argb), RoundedCornerShape(6.dp))
                    .padding(horizontal = 14.dp, vertical = 3.dp),
            )
        }
    }
}

/** A small drawn play/pause mark next to the time: two rounded bars, or a soft triangle. */
@Composable
private fun PlayStateIcon(playing: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(12.dp)) {
        val c = Color.White.copy(alpha = 0.9f)
        if (playing) {
            val w = size.width * 0.3f
            val r = CornerRadius(w / 2, w / 2)
            drawRoundRect(c, topLeft = Offset(size.width * 0.08f, 0f), size = Size(w, size.height), cornerRadius = r)
            drawRoundRect(c, topLeft = Offset(size.width * 0.62f, 0f), size = Size(w, size.height), cornerRadius = r)
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.12f, 0f)
                lineTo(size.width, size.height / 2)
                lineTo(size.width * 0.12f, size.height)
                close()
            }
            drawPath(path, c)
        }
    }
}

/** 1:05:09 or 4:07. */
fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
