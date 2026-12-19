import SwiftUI

/// What's playing right now (a full-screen player over everything).
struct PlayItem: Identifiable, Equatable {
    let title: Title
    var season: Int?
    var episode: Int?
    var episodeName: String?
    var startMs: Int64 = 0
    var id: String { "\(title.key)-\(season ?? 0)-\(episode ?? 0)-\(startMs)" }
}

@MainActor
final class Player: ObservableObject {
    static let shared = Player()
    @Published var item: PlayItem?
    func play(_ i: PlayItem) { item = i }
}

struct RootView: View {
    @StateObject private var app = AppState.shared
    @StateObject private var player = Player.shared
    @State private var tab = 0
    @State private var demoRoute: Route?
    @State private var demoReady = !AppState.shared.demo

    var body: some View {
        Group {
            if !demoReady {
                Hub.ink.ignoresSafeArea()
            } else if app.isReady && Demo.screen != "pairing" {
                tabs
            } else {
                PairingView(firstRun: true)
            }
        }
        .preferredColorScheme(.dark)
        .tint(Hub.amber)
        .fullScreenCover(item: $player.item) { item in
            PlayerView(item: item)
        }
        .task {
            guard app.demo else { return }
            let r = await Demo.prepare()
            tab = r.tab
            demoRoute = r.route
            demoReady = true
            if let p = r.play {
                UserDefaults.standard.set("en", forKey: "captions")
                try? await Task.sleep(nanoseconds: 500_000_000)
                player.play(p)
            }
        }
    }

    @ViewBuilder private var tabs: some View {
        let view = TabView(selection: $tab) {
            NavStack(initial: tab == 0 ? demoRoute : nil) { HomeView() }.tabItem { Label("Home", systemImage: "house") }.tag(0)
            NavStack { CatalogView(kind: "movie") }.tabItem { Label("Movies", systemImage: "film") }.tag(1)
            NavStack { CatalogView(kind: "tv") }.tabItem { Label("Shows", systemImage: "tv") }.tag(2)
            NavStack { SearchView() }.tabItem { Label("Search", systemImage: "magnifyingglass") }.tag(3)
            NavStack { MyListView() }.tabItem { Label("My List", systemImage: "bookmark") }.tag(4)
        }
        if #available(iOS 18.0, *) {
            view.tabViewStyle(.sidebarAdaptable)
        } else {
            view
        }
    }
}

/// A navigation stack with the app's destinations and dark background.
struct NavStack<Content: View>: View {
    @State private var path: [Route]
    var content: () -> Content

    init(initial: Route? = nil, @ViewBuilder content: @escaping () -> Content) {
        _path = State(initialValue: initial.map { [$0] } ?? [])
        self.content = content
    }

    var body: some View {
        NavigationStack(path: $path) {
            content()
                .navigationDestination(for: Route.self) { r in
                    switch r {
                    case .title(let t): DetailView(title: t)
                    case let .grid(kind, genre, sort): GridView(kind: kind, genre: genre.flatMap(Genre.init(rawValue:)), sort: sort)
                    }
                }
                .background(Hub.ink.ignoresSafeArea())
        }
    }
}

/// Demo mode for CI screenshots (`-demo -screen home|movies|shows|search|mylist|show|movie|pairing|settings`):
/// saved TMDB answers, some sample progress, and the page to open.
@MainActor
enum Demo {
    static let got = Title(id: 1399, mediaType: "tv", name: "Game of Thrones")

    static var screen: String {
        let a = ProcessInfo.processInfo.arguments
        guard let i = a.firstIndex(of: "-screen"), i + 1 < a.count else { return "home" }
        return a[i + 1]
    }

    static func prepare() async -> (tab: Int, route: Route?, play: PlayItem?) {
        let shows = (try? await TMDB.trending("tv", window: "day")) ?? []
        let movies = (try? await TMDB.trending("movie", window: "day")) ?? []
        let lib = Library.shared
        if lib.continueWatching.isEmpty {
            if let s = shows.first { lib.record(s, season: 1, episode: 3, episodeName: "The Long Night", positionMs: 1_260_000, durationMs: 3_000_000) }
            if let m = movies.first { lib.record(m, season: nil, episode: nil, episodeName: nil, positionMs: 3_100_000, durationMs: 6_900_000) }
            for t in shows.dropFirst().prefix(3) + movies.dropFirst().prefix(3) where !lib.inList(t) { lib.toggleList(t) }
        }
        switch screen {
        case "movies": return (1, nil, nil)
        case "shows": return (2, nil, nil)
        case "search": return (3, nil, nil)
        case "mylist": return (4, nil, nil)
        case "show": return (0, shows.first.map { .title($0) }, nil)
        case "movie": return (0, movies.first.map { .title($0) }, nil)
        case "player": return (0, nil, movies.first.map { PlayItem(title: $0, startMs: 30_000) })
        // A DASH (.mpd) stream turned into HLS on the phone (Big Buck Bunny, a public test stream).
        case "dash": return (0, nil, movies.first.map { PlayItem(title: $0, startMs: 30_000) })
        // Game of Thrones S1 E1: captions (dialogue from 1:40) and Skip intro (7:26–9:05).
        case "episode": return (0, nil, PlayItem(title: got, season: 1, episode: 1, episodeName: "Winter Is Coming", startMs: 100_000))
        case "intro": return (0, nil, PlayItem(title: got, season: 1, episode: 1, episodeName: "Winter Is Coming", startMs: 452_000))
        default: return (0, nil, nil)
        }
    }
}
