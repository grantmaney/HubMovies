import AVKit
import SwiftUI

/// Full-screen player: Apple's own controls (scrubbing, AirPlay, Picture in Picture, speed),
/// plus Reaper's captions, Skip intro, Next episode, Chromecast and Send to TV.
struct PlayerView: View {
    @StateObject private var model: PlayerModel
    @ObservedObject private var cast = Cast.shared
    @Environment(\.dismiss) private var dismiss
    @State private var chrome = true
    @State private var chromeTask: Task<Void, Never>?
    @State private var sendItem: PlayItem?
    @State private var castStarted = false

    init(item: PlayItem) { _model = StateObject(wrappedValue: PlayerModel(item: item)) }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            switch model.phase {
            case .finding:
                finding
            case .failed(let msg):
                problem(msg)
            case .unsupported:
                problem("This one only comes in a format iPhone and iPad can't play. Send it to Reaper on your TV instead.", send: true)
            case .playing:
                if cast.connected && castStarted {
                    CastRemote(model: model)
                } else {
                    VideoSurface(player: model.player, onTap: showChrome)
                        .ignoresSafeArea()
                    overlays
                }
            }
            topBar
        }
        .statusBarHidden(!chrome)
        .persistentSystemOverlays(.hidden)
        .task { await model.start() }
        .onAppear { showChrome(); Orientation.set(.landscape) }
        .onDisappear { model.stop(); Orientation.set(.allButUpsideDown) }
        .onChange(of: cast.connected) { _, on in if on { startCasting() } else if castStarted { stopCasting() } }
        .onChange(of: model.phase) { _, p in if p == .playing && cast.connected && !castStarted { startCasting() } }
        .sheet(item: $sendItem) { SendToTVSheet(item: $0) }
    }

    // MARK: Pieces

    private var finding: some View {
        VStack(spacing: 18) {
            LogoMark(size: 56)
            Text(model.title.displayTitle).font(.display(34)).foregroundStyle(.white).multilineTextAlignment(.center)
            if let e = model.episodeLabel { Text(e).font(.body(15)).foregroundStyle(Hub.textDim) }
            HStack(spacing: 10) {
                ProgressView().tint(Hub.amber)
                Text("Finding the video…").font(.body(15, .semibold)).foregroundStyle(Hub.textDim)
            }
        }
        .padding(30)
    }

    private func problem(_ msg: String, send: Bool = false) -> some View {
        VStack(spacing: 16) {
            Image(systemName: "exclamationmark.triangle").font(.system(size: 34)).foregroundStyle(Hub.amber)
            Text(msg).font(.body(16)).foregroundStyle(.white).multilineTextAlignment(.center).frame(maxWidth: 420)
            HStack {
                if send {
                    Button { sendItem = model.sendItem } label: { Label("Send to TV", systemImage: "tv") }.buttonStyle(HubButtonStyle())
                } else {
                    Button("Try again") { model.retry() }.buttonStyle(HubButtonStyle())
                }
                Button("Close") { dismiss() }.buttonStyle(HubButtonStyle(primary: false))
            }
        }
        .padding(30)
    }

    private var topBar: some View {
        VStack {
            HStack(spacing: 14) {
                Button { dismiss() } label: {
                    Image(systemName: "xmark").font(.system(size: 17, weight: .bold)).foregroundStyle(.white)
                        .frame(width: 40, height: 40).background(.black.opacity(0.45), in: Circle())
                }
                .accessibilityLabel("Close")
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.title.displayTitle).font(.body(15, .bold)).foregroundStyle(.white).lineLimit(1)
                    if let e = model.episodeLabel { Text(e).font(.body(12)).foregroundStyle(.white.opacity(0.75)).lineLimit(1) }
                }
                Spacer()
                if model.phase == .playing {
                    if !model.qualityLabel.isEmpty {
                        Text(model.qualityLabel).font(.body(11, .bold)).foregroundStyle(.white.opacity(0.85))
                            .padding(.horizontal, 7).padding(.vertical, 3)
                            .overlay(RoundedRectangle(cornerRadius: 5).stroke(.white.opacity(0.5)))
                    }
                    Button { model.toggleCaptions(); if castStarted { cast.setCaptions(model.captionsOn) } } label: {
                        Image(systemName: model.captionsOn ? "captions.bubble.fill" : "captions.bubble")
                            .font(.system(size: 19)).foregroundStyle(.white)
                    }
                    .accessibilityLabel("Subtitles")
                    Button { model.player.pause(); sendItem = model.sendItem } label: {
                        Image(systemName: "tv").font(.system(size: 18)).foregroundStyle(.white)
                    }
                    .accessibilityLabel("Send to Reaper on TV")
                    CastButton().frame(width: 30, height: 30)
                    AirPlayButton().frame(width: 32, height: 32)
                }
            }
            .padding(.horizontal, 16).padding(.top, 8)
            .background(LinearGradient(colors: [.black.opacity(0.6), .clear], startPoint: .top, endPoint: .bottom).ignoresSafeArea().allowsHitTesting(false))
            Spacer()
        }
        .opacity(chrome || model.phase != .playing || castStarted ? 1 : 0)
        .animation(.easeInOut(duration: 0.25), value: chrome)
    }

    private var overlays: some View {
        VStack {
            Spacer()
            if model.external {
                Label("Playing on AirPlay", systemImage: "airplayvideo").font(.body(16, .semibold)).foregroundStyle(.white)
                    .padding(.bottom, 140)
            }
            HStack(alignment: .bottom) {
                Spacer()
                if let s = model.skip {
                    Button { model.seek(to: s.to) } label: { Text(s.label).padding(.horizontal, 6) }
                        .buttonStyle(HubButtonStyle())
                        .transition(.opacity)
                }
                if let n = model.nextUp {
                    NextUpCard(item: n, countdown: model.countdown, play: { model.playNext(n) }, dismiss: { model.dismissNext() })
                        .transition(.move(edge: .trailing).combined(with: .opacity))
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, chrome ? 110 : 40)
            if let c = model.caption, !model.external {
                Text(c)
                    .font(.system(size: Metrics.isPad ? 26 : 19, weight: .semibold))
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 10).padding(.vertical, 4)
                    .background(.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 6))
                    .shadow(color: .black, radius: 2)
                    .padding(.bottom, chrome ? 96 : 26)
                    .padding(.horizontal, 30)
                    .allowsHitTesting(false)
            }
        }
        .animation(.easeOut(duration: 0.25), value: chrome)
        .animation(.easeOut(duration: 0.25), value: model.skip?.label)
        .animation(.easeOut(duration: 0.3), value: model.nextUp)
    }

    private func showChrome() {
        chrome = true
        chromeTask?.cancel()
        chromeTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            if !Task.isCancelled { chrome = false }
        }
    }

    private func startCasting() {
        guard let url = model.currentStreamURL else { return }
        model.player.pause()
        castStarted = true
        model.casting = true
        let subs: URL? = model.subtitleVTT != nil && !model.session.isEmpty ? StreamProxy.shared.subtitlesURL(session: model.session) : nil
        Task { @MainActor in
            // The piece format is known once the phone has read a track playlist (normally at once).
            var fmp4 = StreamProxy.shared.piecesAreFMP4(model.session)
            for _ in 0..<20 where fmp4 == nil {
                try? await Task.sleep(nanoseconds: 250_000_000)
                fmp4 = StreamProxy.shared.piecesAreFMP4(model.session)
            }
            cast.load(url: url, title: model.title.displayTitle, subtitle: model.episodeLabel, poster: Img.poster(model.title.posterPath),
                      startAt: model.time, subtitles: model.captionsOn ? subs : nil, fmp4: fmp4)
        }
    }

    private func stopCasting() {
        castStarted = false
        model.casting = false
        if cast.position > 1 { model.seek(to: cast.position) }
        model.player.play()
    }
}

/// What the phone shows while the video plays on a Chromecast: a remote.
struct CastRemote: View {
    @ObservedObject var model: PlayerModel
    @ObservedObject private var cast = Cast.shared
    @State private var scrub: Double?

    var body: some View {
        VStack(spacing: 22) {
            Spacer()
            RemoteImage(url: Img.poster(model.title.posterPath)).frame(width: 150, height: 225)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            Label("Playing on \(cast.deviceName ?? "Chromecast")", systemImage: "tv.and.mediabox").font(.body(16, .semibold)).foregroundStyle(Hub.amber)
            VStack(spacing: 6) {
                Slider(value: Binding(get: { scrub ?? cast.position }, set: { scrub = $0 }), in: 0...max(1, cast.duration), onEditingChanged: { editing in
                    if !editing, let s = scrub { cast.seek(to: s); scrub = nil }
                })
                HStack {
                    Text(clock(scrub ?? cast.position)); Spacer(); Text("-" + clock(max(0, cast.duration - (scrub ?? cast.position))))
                }
                .font(.body(12).monospacedDigit()).foregroundStyle(Hub.textDim)
            }
            .frame(maxWidth: 480)
            HStack(spacing: 44) {
                Button { cast.seek(to: cast.position - 10) } label: { Image(systemName: "gobackward.10") }
                Button { cast.togglePlay() } label: { Image(systemName: cast.playing ? "pause.fill" : "play.fill").font(.system(size: 44)) }
                Button { cast.seek(to: cast.position + 10) } label: { Image(systemName: "goforward.10") }
            }
            .font(.system(size: 30)).foregroundStyle(.white)
            if let s = model.skip {
                Button(s.label) { model.seek(to: s.to) }.buttonStyle(HubButtonStyle(primary: false))
            }
            Button("Stop casting") { cast.stopCasting() }.buttonStyle(HubButtonStyle(primary: false))
            Spacer()
        }
        .padding(30)
        .onChange(of: cast.position) { _, p in
            model.castTick(p, duration: cast.duration)
        }
    }

    private func clock(_ s: Double) -> String {
        let v = Int(max(0, s))
        return v >= 3600 ? String(format: "%d:%02d:%02d", v / 3600, v / 60 % 60, v % 60) : String(format: "%d:%02d", v / 60, v % 60)
    }
}

struct NextUpCard: View {
    let item: PlayItem
    let countdown: Int?
    let play: () -> Void
    let dismiss: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Next episode").font(.body(12, .bold)).foregroundStyle(Hub.amber)
            Text("S\(item.season ?? 1) E\(item.episode ?? 1)").font(.display(26)).foregroundStyle(.white)
            HStack(spacing: 10) {
                Button(action: play) {
                    Label(countdown.map { "Play in \($0)" } ?? "Play now", systemImage: "play.fill")
                }
                .buttonStyle(HubButtonStyle())
                Button("Watch credits", action: dismiss).buttonStyle(HubButtonStyle(primary: false))
            }
        }
        .padding(16)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
        .environment(\.colorScheme, .dark)
    }
}

/// iPhone: the player turns the screen sideways (and back when it closes). iPad stays as it is.
@MainActor
enum Orientation {
    static func set(_ o: UIInterfaceOrientationMask) {
        guard UIDevice.current.userInterfaceIdiom == .phone,
              let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        AppDelegate.orientations = o
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: o == .landscape ? .landscapeRight : .portrait)) { _ in }
        scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
    }
}

/// Apple's AirPlay button.
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = .white
        v.activeTintColor = UIColor(Hub.amber)
        v.prioritizesVideoDevices = true
        return v
    }
    func updateUIView(_ v: AVRoutePickerView, context: Context) {}
}

/// AVPlayerViewController (scrubbing, PiP, AirPlay, speed), with a tap watcher for Reaper's own buttons.
struct VideoSurface: UIViewControllerRepresentable {
    let player: AVPlayer
    let onTap: () -> Void

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.player = player
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        vc.updatesNowPlayingInfoCenter = true
        vc.entersFullScreenWhenPlaybackBegins = false
        vc.exitsFullScreenWhenPlaybackEnds = false
        vc.videoGravity = .resizeAspect
        vc.speeds = [AVPlaybackSpeed(rate: 0.75, localizedName: "0.75×"), AVPlaybackSpeed(rate: 1, localizedName: "1×"),
                     AVPlaybackSpeed(rate: 1.25, localizedName: "1.25×"), AVPlaybackSpeed(rate: 1.5, localizedName: "1.5×"),
                     AVPlaybackSpeed(rate: 2, localizedName: "2×")]
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tapped))
        tap.cancelsTouchesInView = false
        tap.delegate = context.coordinator
        vc.view.addGestureRecognizer(tap)
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {
        context.coordinator.onTap = onTap
        if vc.player !== player { vc.player = player }
    }

    func makeCoordinator() -> Coordinator { Coordinator(onTap: onTap) }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var onTap: () -> Void
        init(onTap: @escaping () -> Void) { self.onTap = onTap }
        @objc func tapped() { onTap() }
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
    }
}
