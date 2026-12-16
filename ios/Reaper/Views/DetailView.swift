import SwiftUI

@MainActor
final class DetailModel: ObservableObject {
    @Published var detail: Detail?
    @Published var season: Int?
    @Published var episodes: [Episode] = []
    @Published var loadingEpisodes = false
    @Published var failed = false
    let title: Title
    init(title: Title) { self.title = title }

    func load() async {
        guard detail == nil else { return }
        failed = false
        do {
            let d = try await TMDB.detail(title.kind, title.id)
            detail = d
            if title.isTV {
                let started = Library.shared.resume(title)?.season
                let first = d.seasonList.first?.seasonNumber
                await select(season: started ?? first ?? 1)
            }
        } catch { failed = true }
    }

    func select(season s: Int) async {
        season = s
        loadingEpisodes = true
        episodes = (try? await TMDB.season(title.id, s).episodes) ?? []
        loadingEpisodes = false
    }

    /// What Play does: resume, the next episode, or the start.
    func playItem() -> (PlayItem, String) {
        let lib = Library.shared
        if !title.isTV {
            if let r = lib.resume(title), !r.finished, r.positionMs > 60_000 {
                return (PlayItem(title: title, startMs: r.positionMs), "Resume · \(r.minutesLeft) min left")
            }
            return (PlayItem(title: title), "Play")
        }
        if let r = lib.resume(title), let s = r.season, let e = r.episode {
            if !r.finished {
                return (PlayItem(title: title, season: s, episode: e, episodeName: r.episodeName, startMs: r.positionMs), "Resume S\(s) E\(e)")
            }
            let count = detail?.seasonList.first { $0.seasonNumber == s }?.episodeCount ?? 0
            if e < count { return (PlayItem(title: title, season: s, episode: e + 1), "Play S\(s) E\(e + 1)") }
            if let next = detail?.seasonList.first(where: { $0.seasonNumber == s + 1 }) {
                return (PlayItem(title: title, season: next.seasonNumber, episode: 1), "Play S\(next.seasonNumber) E1")
            }
        }
        let s = detail?.seasonList.first?.seasonNumber ?? 1
        return (PlayItem(title: title, season: s, episode: 1), "Play S\(s) E1")
    }
}

struct DetailView: View {
    let title: Title
    @StateObject private var model: DetailModel
    @ObservedObject private var library = Library.shared
    @Environment(\.openURL) private var openURL
    @State private var sendItem: PlayItem?
    @State private var showAllText = false

    init(title: Title) {
        self.title = title
        _model = StateObject(wrappedValue: DetailModel(title: title))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                header
                if let d = model.detail {
                    actions(d)
                    if title.isTV { episodes(d) }
                    if let recs = d.recommendations?.results.filter({ $0.posterPath != nil }), !recs.isEmpty {
                        PosterShelf(title: "More like this", items: recs.map { var t = $0; if t.mediaType == nil { t.mediaType = title.kind }; return t })
                    }
                } else if model.failed {
                    ErrorView(message: "Couldn't load this title.") { Task { await model.load() } }
                } else {
                    LoadingView().frame(height: 200)
                }
            }
            .padding(.bottom, 40)
        }
        .scrollIndicators(.hidden)
        .ignoresSafeArea(edges: .top)
        .toolbarBackground(.hidden, for: .navigationBar)
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.load() }
        .sheet(item: $sendItem) { item in SendToTVSheet(item: item) }
    }

    private var header: some View {
        ZStack(alignment: .bottomLeading) {
            RemoteImage(url: Img.backdrop(model.detail?.backdropPath ?? title.backdropPath))
                .frame(height: Metrics.isPad ? 520 : 420)
                .frame(maxWidth: .infinity)
                .clipped()
                .overlay {
                    LinearGradient(stops: [.init(color: Hub.ink.opacity(0.35), location: 0), .init(color: .clear, location: 0.25),
                                           .init(color: Hub.ink.opacity(0.8), location: 0.72), .init(color: Hub.ink, location: 1)],
                                   startPoint: .top, endPoint: .bottom)
                }
            VStack(alignment: .leading, spacing: 10) {
                TitleArt(title: title, height: Metrics.isPad ? 110 : 84, fontSize: 44)
                facts
            }
            .padding(.horizontal, Metrics.margin)
        }
    }

    private var facts: some View {
        let d = model.detail
        var parts: [String] = []
        if let y = d?.year ?? title.year { parts.append(y) }
        if let r = d?.voteAverage ?? title.voteAverage, r > 0 { parts.append("★ " + String(format: "%.1f", r)) }
        if title.isTV, let n = d?.numberOfSeasons { parts.append(n == 1 ? "1 season" : "\(n) seasons") }
        else if let m = d?.runtime, m > 0 { parts.append(m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min") }
        if let g = d?.genres?.prefix(3).map(\.name), !g.isEmpty { parts.append(g.joined(separator: ", ")) }
        return Text(parts.joined(separator: "  ·  ")).font(.body(14, .semibold)).foregroundStyle(Hub.amber)
    }

    private func actions(_ d: Detail) -> some View {
        let (item, label) = model.playItem()
        let resume = library.resume(title)
        return VStack(alignment: .leading, spacing: 14) {
            if let tag = d.tagline, !tag.isEmpty {
                Text(tag).font(.displayItalic(22)).foregroundStyle(Hub.text.opacity(0.9))
            }
            if let o = d.overview, !o.isEmpty {
                Text(o).font(.body(15)).foregroundStyle(Hub.textDim).lineLimit(showAllText ? nil : 4)
                    .onTapGesture { withAnimation { showAllText.toggle() } }
            }
            Button { Player.shared.play(item) } label: {
                Label(label, systemImage: "play.fill").frame(maxWidth: Metrics.isPad ? 360 : .infinity)
            }
            .buttonStyle(HubButtonStyle())
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    if let r = resume, r.positionMs > 60_000, !title.isTV {
                        Button { Player.shared.play(PlayItem(title: title)) } label: { Label("Start over", systemImage: "arrow.counterclockwise") }
                            .buttonStyle(HubButtonStyle(primary: false))
                    }
                    Button { library.toggleList(title) } label: {
                        Label(library.inList(title) ? "In My List" : "My List", systemImage: library.inList(title) ? "checkmark" : "plus")
                    }
                    .buttonStyle(HubButtonStyle(primary: false))
                    Button { sendItem = item } label: { Label("Send to TV", systemImage: "tv") }
                        .buttonStyle(HubButtonStyle(primary: false))
                    if let key = d.trailerKey, let url = URL(string: "https://www.youtube.com/watch?v=\(key)") {
                        Button { openURL(url) } label: { Label("Trailer", systemImage: "play.rectangle") }
                            .buttonStyle(HubButtonStyle(primary: false))
                    }
                    if resume != nil {
                        Button { library.remove(title) } label: { Label("Remove from Continue watching", systemImage: "xmark") }
                            .buttonStyle(HubButtonStyle(primary: false))
                    }
                }
            }
        }
        .padding(.horizontal, Metrics.margin)
    }

    private func episodes(_ d: Detail) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionTitle(text: "Episodes").padding(.horizontal, Metrics.margin)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 18) {
                    ForEach(d.seasonList, id: \.seasonNumber) { s in
                        let on = model.season == s.seasonNumber
                        Button { Task { await model.select(season: s.seasonNumber) } } label: {
                            VStack(spacing: 6) {
                                Text(s.seasonNumber == 0 ? "Specials" : "Season \(s.seasonNumber)")
                                    .font(.body(16, on ? .bold : .medium)).foregroundStyle(on ? Hub.text : Hub.textDim)
                                Capsule().fill(on ? Hub.amber : .clear).frame(width: 26, height: 3)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, Metrics.margin)
            }
            if model.loadingEpisodes { ProgressView().tint(Hub.amber).frame(maxWidth: .infinity).padding() }
            LazyVGrid(columns: [GridItem(.adaptive(minimum: Metrics.isPad ? 420 : 320), spacing: 16)], alignment: .leading, spacing: 16) {
                ForEach(model.episodes) { e in
                    let p = library.resume(title, season: e.seasonNumber, episode: e.episodeNumber)
                    Button {
                        Player.shared.play(PlayItem(title: title, season: e.seasonNumber, episode: e.episodeNumber, episodeName: e.name,
                                                    startMs: (p?.finished ?? true) ? 0 : (p?.positionMs ?? 0)))
                    } label: { EpisodeRow(episode: e, progress: p) }
                    .buttonStyle(.plain)
                    .contextMenu {
                        Button { sendItem = PlayItem(title: title, season: e.seasonNumber, episode: e.episodeNumber, episodeName: e.name) } label: {
                            Label("Send to TV", systemImage: "tv")
                        }
                    }
                }
            }
            .padding(.horizontal, Metrics.margin)
        }
    }
}

struct EpisodeRow: View {
    let episode: Episode
    let progress: Progress?
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            RemoteImage(url: Img.still(episode.stillPath))
                .frame(width: 150, height: 84)
                .overlay(alignment: .bottom) {
                    if let p = progress, p.fraction > 0.02 {
                        GeometryReader { g in
                            ZStack(alignment: .leading) {
                                Rectangle().fill(.white.opacity(0.25))
                                Rectangle().fill(Hub.amber).frame(width: g.size.width * p.fraction)
                            }
                        }.frame(height: 3)
                    }
                }
                .overlay { Image(systemName: "play.fill").foregroundStyle(.white.opacity(0.9)).shadow(radius: 4) }
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                Text("\(episode.episodeNumber). \(episode.name ?? "Episode \(episode.episodeNumber)")")
                    .font(.body(15, .semibold)).foregroundStyle(Hub.text).lineLimit(2)
                if let r = episode.runtime, r > 0 { Text("\(r) min").font(.body(12)).foregroundStyle(Hub.textFaint) }
                Text(episode.overview ?? "").font(.body(13)).foregroundStyle(Hub.textDim).lineLimit(3)
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}
