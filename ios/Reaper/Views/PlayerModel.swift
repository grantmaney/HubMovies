import AVKit
import SwiftUI

@MainActor
final class PlayerModel: NSObject, ObservableObject {
    enum Phase: Equatable { case finding, playing, failed(String), unsupported }

    @Published var phase: Phase = .finding
    @Published var time: Double = 0
    @Published var duration: Double = 0
    @Published var isPlaying = false
    @Published var buffering = true
    @Published var caption: String?
    @Published var skip: (label: String, to: Double)?
    @Published var nextUp: PlayItem?
    @Published var countdown: Int?
    @Published var external = false
    @Published var qualityLabel = ""
    @Published var captionsOn: Bool
    @Published var speed: Float = 1

    let item: PlayItem
    let player = AVPlayer()
    private(set) var detail: Detail?
    private var found: FoundStream?
    private var source: StreamSource?
    private(set) var session = ""
    private var triedFresh = false
    private var cues: [Cue] = []
    private var segments = Segments()
    private var timeObserver: Any?
    private var statusObs: NSKeyValueObservation?
    private var extObs: NSKeyValueObservation?
    private var rateObs: NSKeyValueObservation?
    private var bufferObs: NSKeyValueObservation?
    private var lastSave = Date.distantPast
    private var autoSkipped = Set<Double>()
    private var nextDismissed = false
    private var countdownTask: Task<Void, Never>?
    private var started = false

    init(item: PlayItem) {
        self.item = item
        self.captionsOn = (UserDefaults.standard.string(forKey: "captions") ?? "off") != "off"
        super.init()
        player.allowsExternalPlayback = true
        player.usesExternalPlaybackWhileExternalScreenIsActive = true
        player.preventsDisplaySleepDuringVideoPlayback = true
        extObs = player.observe(\.isExternalPlaybackActive, options: [.initial, .new]) { [weak self] p, _ in
            let on = p.isExternalPlaybackActive
            Task { @MainActor in
                if self?.external != on, self?.started == true {
                    StreamProxy.shared.log(on ? "AirPlay: video playing on the TV" : "AirPlay: video back on the phone")
                }
                self?.external = on
            }
        }
        rateObs = player.observe(\.timeControlStatus, options: [.initial, .new]) { [weak self] p, _ in
            let s = p.timeControlStatus
            Task { @MainActor in
                self?.isPlaying = s == .playing
                self?.buffering = s == .waitingToPlayAtSpecifiedRate
            }
        }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 4), queue: .main) { [weak self] t in
            MainActor.assumeIsolated { self?.tick(t.seconds) }
        }
    }

    var title: Title { item.title }
    var episodeLabel: String? {
        guard let s = item.season, let e = item.episode else { return nil }
        return "S\(s) E\(e)" + (item.episodeName.map { " · \($0)" } ?? "")
    }

    // MARK: Start

    func start() async {
        guard !started else { return }
        started = true
        async let d = try? TMDB.detail(title.kind, title.id)
        await find(fresh: false)
        detail = await d
        await loadExtras()
    }

    func retry() {
        phase = .finding
        triedFresh = true
        Task { await find(fresh: true) }
    }

    private func find(fresh: Bool) async {
        let target = StreamTarget(kind: title.kind, tmdbId: title.id, season: item.season, episode: item.episode)
        // Demo mode (CI): Apple's public test stream through the same playlist server.
        // `-screen dash`: a public DASH test stream (Big Buck Bunny), which goes through the DASH-to-HLS path.
        let demoURL = Demo.screen == "dash" ? "https://dash.akamaized.net/akamai/bbb_30fps/bbb_30fps.mpd"
            : "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"
        let demoStream = AppState.shared.demo ? FoundStream(sources: [StreamSource(height: Demo.screen == "dash" ? 0 : 1080,
            url: URL(string: demoURL)!)], referer: "https://example.com/", foundAt: Date()) : nil
        var finding = demoStream
        if finding == nil { finding = await StreamFinder.shared.find(target, fresh: fresh) }
        guard let f = finding else {
            phase = .failed("Couldn't find this one right now.")
            return
        }
        found = f
        let want = UserDefaults.standard.object(forKey: "quality") as? Int ?? 1080
        // HLS when there is any (as before); otherwise DASH, which StreamProxy turns into HLS.
        let hls = f.sources.filter(\.isHLS)
        let pool = hls.isEmpty ? f.sources.filter(\.isDASH) : hls
        guard let pick = pool.first(where: { $0.height > 0 && $0.height <= want }) ?? pool.last else {
            phase = .unsupported
            return
        }
        Self.diag("source: \(pick.isDASH ? "DASH" : "HLS"), \(pick.label)")
        await use(pick, at: Double(item.startMs) / 1000)
    }

    private func use(_ s: StreamSource, at start: Double) async {
        guard let f = found, await StreamProxy.shared.ready() else { phase = .failed("Couldn't start the player."); return }
        source = s
        qualityLabel = s.label
        session = StreamProxy.shared.open(referer: f.referer, vtt: cues.isEmpty ? nil : Subtitles.vtt(cues))
        // The Wi-Fi address works for this phone and for a TV over AirPlay; 127.0.0.1 off Wi-Fi.
        guard let url = proxyURL(s, forTV: true) ?? proxyURL(s, forTV: false) else { return }
        let playerItem = AVPlayerItem(url: url)
        playerItem.preferredForwardBufferDuration = 30
        playerItem.externalMetadata = metadata()
        statusObs = playerItem.observe(\.status, options: [.new]) { [weak self] it, _ in
            let failed = it.status == .failed
            if failed { Self.diag("item failed: \(it.error.map { "\($0)" } ?? "?")") }
            if it.status == .readyToPlay { Self.diag("item ready: \(Int(it.duration.seconds)) s") }
            Task { @MainActor in if failed { self?.itemFailed() } }
        }
        player.replaceCurrentItem(with: playerItem)
        if start > 1 { await player.seek(to: CMTime(seconds: start, preferredTimescale: 600)) }
        player.play()
        player.rate = speed
        phase = .playing
    }

    /// A quality that won't play: the next one down (HLS ones, then DASH ones), then a fresh find once.
    private func itemFailed() {
        let at = time > 1 ? time : Double(item.startMs) / 1000
        if let f = found, let s = source, let i = f.ordered.firstIndex(of: s), i + 1 < f.ordered.count {
            let next = f.ordered[i + 1]
            Task { await use(next, at: at) }
        } else if !triedFresh {
            triedFresh = true
            phase = .finding
            Task { await find(fresh: true) }
        } else if source?.isDASH == true {
            // A DASH stream the converter couldn't make playable (e.g. DRM or WebM): the TV can still play it.
            phase = .unsupported
        } else {
            phase = .failed("This video won't play right now.")
        }
    }

    /// The address the player (or AirPlay/Chromecast) loads [s] from: StreamProxy's playlist.
    private func proxyURL(_ s: StreamSource, forTV: Bool) -> URL? {
        let want = UserDefaults.standard.object(forKey: "quality") as? Int ?? 1080
        return StreamProxy.shared.playlistURL(s.url, session: session, forTV: forTV, dash: s.isDASH, maxHeight: want)
    }

    private func loadExtras() async {
        let imdb = detail?.imdb
        Self.diag("extras: imdb \(imdb != nil), captions \(captionsOn)")
        async let caps: Void = captionsOn && imdb != nil ? loadCaptions(imdb!) : ()
        if let s = item.season, let e = item.episode {
            var seg = await SegmentsAPI.load(tmdbId: title.id, imdb: imdb, season: s, episode: e)
            // CI: TheIntroDB refuses cloud machines; use its known answer for GoT S1E1 to check the button.
            if AppState.shared.demo, seg.intro == nil, title.id == 1399, s == 1, e == 1 { seg.intro = 446.3...545.2 }
            segments = seg
            Self.diag("segments: intro \(seg.intro.map { "\(Int($0.lowerBound))-\(Int($0.upperBound))" } ?? "none"), credits \(seg.creditsStart.map { Int($0) } ?? -1)")
        }
        await caps
        Self.diag("captions: \(cues.count) cues")
    }

    /// Demo-mode (CI) progress lines: counts and times only.
    nonisolated static func diag(_ s: String) {
        if ProcessInfo.processInfo.arguments.contains("-demo") { NSLog("ReaperDiag %@", s) }
    }

    private func loadCaptions(_ imdb: String) async {
        let cc = UserDefaults.standard.string(forKey: "captions") == "cc"
        let rt = detail?.runtimeMinutes
        var c = await Subtitles.load(imdb: imdb, season: item.season, episode: item.episode, cc: cc, runtimeMin: rt)
        if c == nil && cc { c = await Subtitles.load(imdb: imdb, season: item.season, episode: item.episode, cc: false, runtimeMin: rt) }
        cues = c ?? []
        if !session.isEmpty { StreamProxy.shared.setSubtitles(session, vtt: cues.isEmpty ? nil : Subtitles.vtt(cues)) }
    }

    func toggleCaptions() {
        captionsOn.toggle()
        if captionsOn {
            if UserDefaults.standard.string(forKey: "captions") == "off" { UserDefaults.standard.set("en", forKey: "captions") }
            if cues.isEmpty, let imdb = detail?.imdb { Task { await loadCaptions(imdb) } }
        } else {
            caption = nil
            UserDefaults.standard.set("off", forKey: "captions")
        }
    }

    var subtitleVTT: String? { cues.isEmpty ? nil : Subtitles.vtt(cues) }

    private func metadata() -> [AVMetadataItem] {
        func m(_ id: AVMetadataIdentifier, _ v: String) -> AVMetadataItem {
            let i = AVMutableMetadataItem(); i.identifier = id; i.value = v as NSString; i.extendedLanguageTag = "und"; return i
        }
        var out = [m(.commonIdentifierTitle, title.displayTitle)]
        if let e = episodeLabel { out.append(m(.iTunesMetadataTrackSubTitle, e)) }
        return out
    }

    // MARK: Every quarter second

    /// True while a Chromecast plays the video (the phone's player is paused; times come from the TV).
    var casting = false
    private var loggedCaption = false

    private func tick(_ t: Double) {
        guard t.isFinite, !casting else { return }
        if let d = player.currentItem?.duration.seconds, d.isFinite, d > 0 { duration = d }
        update(t)
    }

    func castTick(_ t: Double, duration d: Double) {
        guard casting, t.isFinite else { return }
        if d.isFinite, d > 0 { duration = d }
        update(t)
    }

    private func update(_ t: Double) {
        time = t
        let shown = captionsOn && !cues.isEmpty ? Subtitles.at(cues, t) : nil
        if shown != nil && caption == nil && !loggedCaption { loggedCaption = true; Self.diag("caption on screen at \(Int(t)) s") }
        caption = shown
        // Skip intro / recap.
        if let r = segments.recap, r.contains(t), r.upperBound - t > 2 { skip = ("Skip recap", r.upperBound) }
        else if let i = segments.intro, i.contains(t), i.upperBound - t > 2 {
            if UserDefaults.standard.bool(forKey: "autoSkipIntro"), !autoSkipped.contains(i.lowerBound) {
                autoSkipped.insert(i.lowerBound)
                seek(to: i.upperBound)
            } else { skip = ("Skip intro", i.upperBound) }
        } else { skip = nil }
        // Next episode at the credits (or the last 35 s).
        if item.season != nil, duration > 60, nextUp == nil, !nextDismissed {
            let creditsAt = segments.creditsStart ?? (duration - 35)
            if t >= creditsAt, t < duration - 1, let n = nextEpisode() {
                nextUp = n
                if UserDefaults.standard.object(forKey: "autoNext") as? Bool ?? true { startCountdown() }
            }
        }
        if Date().timeIntervalSince(lastSave) > 10 { save() }
        if duration > 0, t >= duration - 0.5, let n = nextUp ?? nextEpisode(),
           UserDefaults.standard.object(forKey: "autoNext") as? Bool ?? true, !nextDismissed {
            playNext(n)
        }
    }

    private func nextEpisode() -> PlayItem? {
        guard let s = item.season, let e = item.episode, let d = detail else { return nil }
        let count = d.seasonList.first { $0.seasonNumber == s }?.episodeCount ?? 0
        if e < count { return PlayItem(title: title, season: s, episode: e + 1) }
        if let n = d.seasonList.first(where: { $0.seasonNumber == s + 1 }) { return PlayItem(title: title, season: n.seasonNumber, episode: 1) }
        return nil
    }

    private func startCountdown() {
        countdownTask?.cancel()
        countdown = 15
        countdownTask = Task { @MainActor in
            while let c = countdown, c > 0 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                if Task.isCancelled { return }
                countdown = (countdown ?? 1) - 1
            }
            if let n = nextUp, !Task.isCancelled { playNext(n) }
        }
    }

    func dismissNext() {
        countdownTask?.cancel()
        countdown = nil
        nextUp = nil
        nextDismissed = true
    }

    func playNext(_ n: PlayItem) {
        countdownTask?.cancel()
        save(finished: true)
        stop()
        Player.shared.item = n
    }

    // MARK: Controls

    func togglePlay() {
        if isPlaying { player.pause() } else { player.play(); player.rate = speed }
    }

    func seek(to t: Double) {
        if casting { Cast.shared.seek(to: t); return }
        let target = max(0, min(t, duration > 0 ? duration - 1 : t))
        time = target
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    func setSpeed(_ r: Float) {
        speed = r
        if isPlaying { player.rate = r }
    }

    func save(finished: Bool = false) {
        lastSave = Date()
        guard duration > 0, phase == .playing else { return }
        let pos = finished ? duration : time
        Library.shared.record(title, season: item.season, episode: item.episode, episodeName: item.episodeName,
                              positionMs: Int64(pos * 1000), durationMs: Int64(duration * 1000))
    }

    func stop() {
        save()
        countdownTask?.cancel()
        player.pause()
        if let o = timeObserver { player.removeTimeObserver(o); timeObserver = nil }
        player.replaceCurrentItem(with: nil)
    }

    /// Where this title plays from, for Send to TV.
    var sendItem: PlayItem {
        var i = item
        i.startMs = Int64(time * 1000)
        return i
    }

    var currentStreamURL: URL? {
        guard let s = source else { return nil }
        return proxyURL(s, forTV: true)
    }
}
