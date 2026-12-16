import SwiftUI

@MainActor
final class HomeModel: ObservableObject {
    @Published var hero: [Title] = []
    @Published var top10Shows: [Title] = []
    @Published var top10Movies: [Title] = []
    @Published var trending: [Title] = []
    @Published var popularMovies: [Title] = []
    @Published var popularShows: [Title] = []
    @Published var topRated: [Title] = []
    @Published var failed = false
    @Published var picks: (from: Title, items: [Title])?
    private var loaded = false

    /// "Because you watched": TMDB's picks for the latest title in Continue watching.
    func loadPicks() async {
        guard let last = Library.shared.continueWatching.first?.title else { picks = nil; return }
        if picks?.from.key == last.key { return }
        let recs = (try? await TMDB.detail(last.kind, last.id))?.recommendations?.results ?? []
        let items = recs.filter { $0.posterPath != nil }.map { t -> Title in var t = t; if t.mediaType == nil { t.mediaType = last.kind }; return t }
        picks = items.isEmpty ? nil : (last, Array(items.prefix(20)))
    }

    func load(force: Bool = false) async {
        if loaded && !force { return }
        failed = false
        async let shows = TopTen.load("tv")
        async let movies = TopTen.load("movie")
        async let trend = try? TMDB.trending()
        async let pm = try? TMDB.discover("movie")
        async let ps = try? TMDB.discover("tv")
        async let tr = try? TMDB.discover("movie", sort: .topRated)
        let (s, m, t, a, b, c) = await (shows, movies, trend, pm, ps, tr)
        top10Shows = s; top10Movies = m
        trending = t ?? []; popularMovies = a ?? []; popularShows = b ?? []; topRated = c ?? []
        hero = Array(trending.filter { $0.backdropPath != nil }.prefix(6))
        failed = trending.isEmpty && s.isEmpty && m.isEmpty
        loaded = !failed
    }
}

struct HomeView: View {
    @StateObject private var model = HomeModel()
    @ObservedObject private var library = Library.shared
    @State private var showSettings = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 26) {
                if !model.hero.isEmpty { HeroCarousel(items: model.hero) }
                if !library.continueWatching.isEmpty {
                    Shelf(title: "Continue watching") {
                        ForEach(library.continueWatching, id: \.title.key) { p in
                            Button {
                                Player.shared.play(PlayItem(title: p.title, season: p.season, episode: p.episode,
                                                            episodeName: p.episodeName, startMs: p.finished ? 0 : p.positionMs))
                            } label: { WideCard(progress: p, width: Metrics.wide) }
                            .buttonStyle(.plain)
                            .contextMenu {
                                NavigationLink(value: Route.title(p.title)) { Label("Go to title", systemImage: "info.circle") }
                                Button(role: .destructive) { library.remove(p.title) } label: { Label("Remove from Continue watching", systemImage: "xmark") }
                            }
                        }
                    }
                }
                if let p = model.picks { PosterShelf(title: "Because you watched \(p.from.displayTitle)", items: p.items) }
                PosterShelf(title: "Top 10 shows in the U.S. today", items: model.top10Shows, ranked: true)
                PosterShelf(title: "Top 10 movies in the U.S. today", items: model.top10Movies, ranked: true)
                PosterShelf(title: "Trending this week", items: model.trending)
                PosterShelf(title: "Popular movies", items: model.popularMovies)
                PosterShelf(title: "Popular shows", items: model.popularShows)
                PosterShelf(title: "Top rated movies", items: model.topRated)
                if model.failed {
                    ErrorView(message: "Couldn't load. Check your connection.") { Task { await model.load(force: true) } }
                }
            }
            .padding(.bottom, 30)
        }
        .scrollIndicators(.hidden)
        .ignoresSafeArea(edges: model.hero.isEmpty ? [] : .top)
        .overlay(alignment: .topTrailing) {
            Button { showSettings = true } label: {
                Image(systemName: "gearshape.fill").font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(Hub.text).frame(width: 40, height: 40)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .padding(.trailing, Metrics.margin).padding(.top, 4)
            .accessibilityLabel("Settings")
        }
        .overlay(alignment: .topLeading) {
            LogoMark(size: 30).padding(.leading, Metrics.margin).padding(.top, 8)
        }
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showSettings) { SettingsView() }
        .task {
            await model.load()
            await model.loadPicks()
            if AppState.shared.demo && Demo.screen == "settings" { showSettings = true }
        }
        .refreshable { await model.load(force: true) }
        .onChange(of: library.continueWatching.first?.title.key) { _, _ in Task { await model.loadPicks() } }
    }
}

/// Big pictures of this week's trending titles, swipeable, with Play and My List.
struct HeroCarousel: View {
    let items: [Title]
    @State private var index = 0
    @ObservedObject private var library = Library.shared

    var body: some View {
        let h: CGFloat = Metrics.isPad ? 560 : 520
        TabView(selection: $index) {
            ForEach(Array(items.enumerated()), id: \.element.key) { i, t in
                ZStack(alignment: .bottomLeading) {
                    NavigationLink(value: Route.title(t)) {
                        ZStack {
                            RemoteImage(url: Img.backdrop(t.backdropPath))
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .clipped()
                            LinearGradient(stops: [.init(color: .clear, location: 0.25), .init(color: Hub.ink.opacity(0.75), location: 0.7), .init(color: Hub.ink, location: 1)],
                                           startPoint: .top, endPoint: .bottom)
                            LinearGradient(colors: [Hub.ink.opacity(0.5), .clear], startPoint: .top, endPoint: .init(x: 0.5, y: 0.25))
                        }
                    }
                    .buttonStyle(.plain)
                    VStack(alignment: .leading, spacing: 10) {
                            TitleArt(title: t, height: Metrics.isPad ? 96 : 72, fontSize: 42)
                            HStack(spacing: 8) {
                                if let y = t.year { Text(y) }
                                Text(t.isTV ? "Series" : "Movie")
                                if let r = t.voteAverage, r > 0 { Text("★ " + String(format: "%.1f", r)) }
                            }
                            .font(.body(14, .semibold)).foregroundStyle(Hub.amber)
                            Text(t.overview ?? "").font(.body(14)).foregroundStyle(Hub.textDim).lineLimit(2)
                                .frame(maxWidth: 560, alignment: .leading)
                            HStack(spacing: 10) {
                                Button { Player.shared.play(playItem(t)) } label: { Label("Play", systemImage: "play.fill") }
                                    .buttonStyle(HubButtonStyle())
                                Button { library.toggleList(t) } label: {
                                    Label("My List", systemImage: library.inList(t) ? "checkmark" : "plus")
                                }
                                .buttonStyle(HubButtonStyle(primary: false))
                            }
                            .padding(.top, 4)
                        }
                    .padding(.horizontal, Metrics.margin).padding(.bottom, 34)
                }
                .tag(i)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .always))
        .frame(height: h)
    }

    private func playItem(_ t: Title) -> PlayItem {
        if t.isTV {
            return PlayItem(title: t, season: 1, episode: 1)
        }
        let r = Library.shared.resume(t)
        return PlayItem(title: t, startMs: (r?.finished ?? true) ? 0 : (r?.positionMs ?? 0))
    }
}
