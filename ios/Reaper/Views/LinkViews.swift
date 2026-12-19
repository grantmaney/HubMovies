import SwiftUI

/// First run (and Settings › Pair again): find Reaper on a TV and type the code it shows.
struct PairingView: View {
    var firstRun = false
    var onDone: (() -> Void)?
    @StateObject private var link = TVLink.shared
    @State private var chosen: FoundTV?
    @State private var code = ""
    @State private var error: String?
    @State private var working = false
    @FocusState private var codeFocused: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if firstRun {
                    LogoMark(size: 54).padding(.top, 30)
                    Text("Welcome to Reaper").font(.display(40)).foregroundStyle(Hub.text)
                }
                Text("Pair with Reaper on your TV").font(firstRun ? .body(18, .semibold) : .display(30)).foregroundStyle(Hub.text)
                Text("Once, at home: the TV shares what Reaper needs, then this \(Metrics.isPad ? "iPad" : "iPhone") works anywhere, plays on its own and casts with AirPlay or Chromecast.")
                    .font(.body(15)).foregroundStyle(Hub.textDim)
                VStack(alignment: .leading, spacing: 8) {
                    step(1, "On the TV, open Reaper › Settings › Phones & tablets.")
                    step(2, "Make sure this \(Metrics.isPad ? "iPad" : "iPhone") is on the same Wi-Fi.")
                    step(3, "Choose the TV below and type the 6-digit code it shows.")
                }
                .padding(.vertical, 6)

                if let tv = chosen {
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Code on \(tv.displayName)").font(.body(15, .semibold)).foregroundStyle(Hub.textDim)
                        TextField("123456", text: $code)
                            .keyboardType(.numberPad).textContentType(.oneTimeCode)
                            .font(.display(44)).foregroundStyle(Hub.amber).kerning(8)
                            .padding(.horizontal, 16).padding(.vertical, 8)
                            .background(Hub.surface, in: RoundedRectangle(cornerRadius: 14))
                            .focused($codeFocused)
                            .onChange(of: code) { _, c in
                                code = String(c.filter(\.isNumber).prefix(6))
                                if code.count == 6 { pair(tv) }
                            }
                        HStack {
                            Button(working ? "Pairing…" : "Pair") { pair(tv) }.buttonStyle(HubButtonStyle()).disabled(code.count != 6 || working)
                            Button("Choose another TV") { chosen = nil; code = ""; error = nil }.buttonStyle(HubButtonStyle(primary: false))
                        }
                    }
                    .onAppear { codeFocused = true }
                } else {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Text("TVs on this Wi-Fi").font(.body(15, .semibold)).foregroundStyle(Hub.textDim)
                            ProgressView().tint(Hub.textDim).scaleEffect(0.8)
                        }
                        if link.tvs.isEmpty {
                            Text("Looking… Open Reaper on the TV if it doesn't show up. (If asked, allow Reaper to find devices on your network.)")
                                .font(.body(14)).foregroundStyle(Hub.textFaint)
                        }
                        ForEach(link.tvs) { tv in
                            Button { chosen = tv; error = nil } label: {
                                HStack {
                                    Image(systemName: "tv").font(.system(size: 20)).foregroundStyle(Hub.amber)
                                    Text(tv.displayName).font(.body(17, .semibold)).foregroundStyle(Hub.text)
                                    Spacer()
                                    Image(systemName: "chevron.right").foregroundStyle(Hub.textFaint)
                                }
                                .padding(16).background(Hub.surface, in: RoundedRectangle(cornerRadius: 14))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if let error { Text(error).font(.body(14, .semibold)).foregroundStyle(Hub.red) }
            }
            .padding(Metrics.margin)
            .frame(maxWidth: 640, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .background(Hub.ink.ignoresSafeArea())
        .onAppear { link.startBrowsing() }
    }

    private func step(_ n: Int, _ s: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text("\(n)").font(.body(13, .bold)).foregroundStyle(Hub.ink).frame(width: 22, height: 22).background(Hub.amber, in: Circle())
            Text(s).font(.body(15)).foregroundStyle(Hub.text)
        }
    }

    private func pair(_ tv: FoundTV) {
        guard !working, code.count == 6 else { return }
        working = true; error = nil
        Task {
            do {
                try await link.pair(tv, code: code)
                onDone?()
            } catch {
                self.error = error.localizedDescription
                code = ""
            }
            working = false
        }
    }
}

/// Send to TV: the title plays on a Reaper TV (it finds the video itself, with its captions and skips).
struct SendToTVSheet: View {
    let item: PlayItem
    @StateObject private var link = TVLink.shared
    @ObservedObject private var app = AppState.shared
    @Environment(\.dismiss) private var dismiss
    @State private var status: String?
    @State private var sending = false

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                Text(itemLabel).font(.body(15)).foregroundStyle(Hub.textDim)
                if app.config == nil {
                    Text("Pair with Reaper on a TV first (Settings › Pair with a TV).").font(.body(15)).foregroundStyle(Hub.text)
                } else if link.tvs.isEmpty {
                    HStack(spacing: 10) {
                        ProgressView().tint(Hub.amber)
                        Text("Looking for Reaper on your TVs… Open Reaper on the TV, on the same Wi-Fi.").font(.body(15)).foregroundStyle(Hub.textDim)
                    }
                }
                ForEach(link.tvs) { tv in
                    Button { send(tv) } label: {
                        HStack {
                            Image(systemName: "tv").foregroundStyle(Hub.amber)
                            Text(tv.displayName).font(.body(17, .semibold)).foregroundStyle(Hub.text)
                            Spacer()
                            if sending { ProgressView() } else { Image(systemName: "arrow.up.forward.app").foregroundStyle(Hub.textFaint) }
                        }
                        .padding(16).background(Hub.surface, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(.plain)
                    .disabled(sending)
                }
                if let status { Text(status).font(.body(15, .semibold)).foregroundStyle(Hub.amber) }
                Spacer()
            }
            .padding(Metrics.margin)
            .background(Hub.ink.ignoresSafeArea())
            .navigationTitle("Send to TV")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .onAppear { link.startBrowsing() }
    }

    private var itemLabel: String {
        var s = item.title.displayTitle
        if let se = item.season, let e = item.episode { s += " · S\(se) E\(e)" }
        if item.startMs > 60_000 { s += " · from \(item.startMs / 60_000) min" }
        return s
    }

    private func send(_ tv: FoundTV) {
        sending = true; status = nil
        Task {
            do {
                let onScreen = try await link.send(to: tv, kind: item.title.kind, id: item.title.id, season: item.season,
                                                   episode: item.episode, startMs: item.startMs)
                status = onScreen ? "Playing on \(tv.displayName)." : "Sent. Open Reaper on \(tv.displayName) and it starts playing."
                if onScreen { try? await Task.sleep(nanoseconds: 1_200_000_000); dismiss() }
            } catch {
                status = error.localizedDescription
            }
            sending = false
        }
    }
}

struct SettingsView: View {
    @ObservedObject private var app = AppState.shared
    @Environment(\.dismiss) private var dismiss
    @AppStorage("captions") private var captions = "off"
    @AppStorage("quality") private var quality = 1080
    @AppStorage("autoNext") private var autoNext = true
    @AppStorage("autoSkipIntro") private var autoSkip = false
    @State private var pairing = false
    @State private var castLog: [String] = []

    var body: some View {
        NavigationStack {
            Form {
                Section("Playback") {
                    Picker("Subtitles", selection: $captions) {
                        Text("Off").tag("off"); Text("English").tag("en"); Text("English (CC)").tag("cc")
                    }
                    Picker("Picture quality", selection: $quality) {
                        Text("4K").tag(2160); Text("1080p HD").tag(1080); Text("720p HD").tag(720); Text("480p (saves data)").tag(480)
                    }
                    Toggle("Play the next episode", isOn: $autoNext)
                    Toggle("Skip intros automatically", isOn: $autoSkip)
                }
                Section {
                    if let c = app.config {
                        LabeledContent("Paired with", value: c.tvName)
                    }
                    Button(app.config == nil ? "Pair with a TV" : "Pair again") { pairing = true }
                } header: { Text("TV") } footer: {
                    Text("Send to TV plays a title on Reaper on your TV. AirPlay and Chromecast play on any TV that has them: start playing, then tap the AirPlay or Cast button.")
                }
                Section {
                    if castLog.isEmpty {
                        Text("Nothing yet. Play something and tap AirPlay or Cast, then look here.")
                    } else {
                        ForEach(Array(castLog.enumerated()), id: \.offset) { _, line in
                            Text(line).font(.system(size: 12, design: .monospaced))
                        }
                    }
                } header: { Text("Casting check") } footer: {
                    Text("What a TV asked this phone for during AirPlay or Chromecast, and how it went. If casting doesn't play, a screenshot of this helps find out why.")
                }
                .font(.body(13)).foregroundStyle(Hub.textDim)
                Section("About") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0")
                    Text("Movie and TV data from TMDB (themoviedb.org). This product uses the TMDB API but is not endorsed or certified by TMDB.")
                    Text("Top 10 from JustWatch. Subtitles from OpenSubtitles.org. Intro times from TheIntroDB and IntroDB.")
                    Text("Fonts: Manrope and Instrument Serif (SIL Open Font License). A personal project; videos come from third-party websites and this app hosts nothing.")
                }
                .font(.body(13)).foregroundStyle(Hub.textDim)
            }
            .scrollContentBackground(.hidden)
            .background(Hub.ink.ignoresSafeArea())
            .navigationTitle("Settings")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .sheet(isPresented: $pairing) { PairingView(onDone: { pairing = false }) }
            .onAppear { castLog = StreamProxy.shared.castLog }
        }
    }
}
