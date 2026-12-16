import SwiftUI

@MainActor
final class CatalogModel: ObservableObject {
    struct Row: Identifiable { let title: String; let items: [Title]; var ranked = false; var genre: Genre?; var sort: SortOption = .popular; var id: String { title } }
    @Published var rows: [Row] = []
    @Published var failed = false
    let kind: String
    init(kind: String) { self.kind = kind }

    func load() async {
        guard rows.isEmpty else { return }
        failed = false
        let kind = self.kind
        let noun = kind == "tv" ? "shows" : "movies"
        async let top = TopTen.load(kind)
        async let popular = try? TMDB.discover(kind)
        async let newest = try? TMDB.discover(kind, sort: .newest)
        async let rated = try? TMDB.discover(kind, sort: .topRated)
        let genres = kind == "tv" ? Genre.showRows : Genre.movieRows
        let genreRows: [Row] = await withTaskGroup(of: (Int, Row?).self) { g in
            for (i, genre) in genres.enumerated() {
                g.addTask {
                    let items = (try? await TMDB.discover(kind, genre: genre)) ?? []
                    return (i, items.isEmpty ? nil : Row(title: genre.rawValue, items: items, genre: genre))
                }
            }
            var out: [(Int, Row?)] = []
            for await r in g { out.append(r) }
            return out.sorted { $0.0 < $1.0 }.compactMap { $0.1 }
        }
        var r: [Row] = []
        let t = await top
        if !t.isEmpty { r.append(Row(title: "Top 10 \(noun) in the U.S. today", items: t, ranked: true)) }
        if let p = await popular, !p.isEmpty { r.append(Row(title: "Popular \(noun)", items: p)) }
        if let n = await newest, !n.isEmpty { r.append(Row(title: "New \(noun)", items: n, sort: .newest)) }
        if let tr = await rated, !tr.isEmpty { r.append(Row(title: "Top rated", items: tr, sort: .topRated)) }
        rows = r + genreRows
        failed = rows.isEmpty
    }
}

/// The Movies or Shows tab: Top 10, Popular, New, Top rated, then one row per genre.
struct CatalogView: View {
    let kind: String
    @StateObject private var model: CatalogModel

    init(kind: String) {
        self.kind = kind
        _model = StateObject(wrappedValue: CatalogModel(kind: kind))
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 26) {
                ForEach(model.rows) { row in
                    PosterShelf(title: row.title, items: row.items, ranked: row.ranked,
                                seeAll: row.ranked ? nil : Route.grid(kind: kind, genre: row.genre?.rawValue, sort: row.sort))
                }
                if model.failed { ErrorView(message: "Couldn't load. Check your connection.") { Task { await model.load() } } }
                if model.rows.isEmpty && !model.failed { LoadingView().frame(height: 300) }
            }
            .padding(.vertical, 12)
        }
        .navigationTitle(kind == "tv" ? "Shows" : "Movies")
        .toolbarBackground(Hub.ink, for: .navigationBar)
        .task { await model.load() }
    }
}

@MainActor
final class GridModel: ObservableObject {
    @Published var items: [Title] = []
    @Published var loading = false
    private var page = 0
    private var done = false
    let kind: String
    var genre: Genre?
    var sort: SortOption
    init(kind: String, genre: Genre?, sort: SortOption) { self.kind = kind; self.genre = genre; self.sort = sort }

    func reset(sort: SortOption) async {
        self.sort = sort
        items = []; page = 0; done = false
        await more()
    }

    func more() async {
        guard !loading, !done else { return }
        loading = true
        page += 1
        let next = (try? await TMDB.discover(kind, genre: genre, sort: sort, page: page)) ?? []
        if next.isEmpty || page >= 25 { done = true }
        let seen = Set(items.map(\.key))
        items += next.filter { !seen.contains($0.key) }
        loading = false
    }
}

/// "See all": every title of a kind (and genre), sorted Popular / Top rated / Newest.
struct GridView: View {
    let kind: String
    let genre: Genre?
    @State var sort: SortOption
    @StateObject private var model: GridModel

    init(kind: String, genre: Genre?, sort: SortOption) {
        self.kind = kind; self.genre = genre
        _sort = State(initialValue: sort)
        _model = StateObject(wrappedValue: GridModel(kind: kind, genre: genre, sort: sort))
    }

    var body: some View {
        ScrollView {
            Picker("Sort", selection: $sort) {
                ForEach(SortOption.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, Metrics.margin).padding(.vertical, 10)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: Metrics.isPad ? 140 : 104), spacing: 12)], spacing: 16) {
                ForEach(model.items, id: \.key) { t in
                    NavigationLink(value: Route.title(t)) {
                        RemoteImage(url: Img.poster(t.posterPath))
                            .aspectRatio(2 / 3, contentMode: .fit)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .onAppear { if t.key == model.items.last?.key { Task { await model.more() } } }
                }
            }
            .padding(.horizontal, Metrics.margin)
            if model.loading { ProgressView().tint(Hub.amber).padding() }
        }
        .navigationTitle([genre?.rawValue, kind == "tv" ? "Shows" : "Movies"].compactMap { $0 }.joined(separator: " "))
        .navigationBarTitleDisplayMode(.inline)
        .task { if model.items.isEmpty { await model.more() } }
        .onChange(of: sort) { _, s in Task { await model.reset(sort: s) } }
    }
}
