import Foundation

// MARK: - Models (TMDB's JSON, snake_case keys converted)

struct Title: Codable, Identifiable, Hashable {
    let id: Int
    var mediaType: String?
    var title: String?
    var name: String?
    var overview: String?
    var posterPath: String?
    var backdropPath: String?
    var releaseDate: String?
    var firstAirDate: String?
    var voteAverage: Double?
    var voteCount: Int?
    var popularity: Double?
    var originalLanguage: String?

    var displayTitle: String { title ?? name ?? "" }
    var kind: String { mediaType ?? (title != nil ? "movie" : "tv") }
    var isTV: Bool { kind == "tv" }
    var key: String { "\(kind)-\(id)" }
    var year: String? {
        guard let d = releaseDate ?? firstAirDate, d.count >= 4 else { return nil }
        return String(d.prefix(4))
    }
}

struct Page: Codable { var results: [Title]; var totalPages: Int? }

struct GenreTag: Codable, Hashable { let id: Int; let name: String }
struct SeasonInfo: Codable, Hashable { let seasonNumber: Int; var name: String?; var episodeCount: Int? }
struct Video: Codable { let key: String; let site: String; let type: String; var official: Bool? }
struct Videos: Codable { var results: [Video] }
struct ExternalIds: Codable { var imdbId: String? }

struct Detail: Codable {
    let id: Int
    var title: String?
    var name: String?
    var overview: String?
    var tagline: String?
    var posterPath: String?
    var backdropPath: String?
    var releaseDate: String?
    var firstAirDate: String?
    var voteAverage: Double?
    var runtime: Int?
    var episodeRunTime: [Int]?
    var numberOfSeasons: Int?
    var genres: [GenreTag]?
    var seasons: [SeasonInfo]?
    var videos: Videos?
    var recommendations: Page?
    var externalIds: ExternalIds?
    var imdbId: String?

    var displayTitle: String { title ?? name ?? "" }
    var year: String? {
        guard let d = releaseDate ?? firstAirDate, d.count >= 4 else { return nil }
        return String(d.prefix(4))
    }
    var imdb: String? { imdbId ?? externalIds?.imdbId }
    var runtimeMinutes: Int? { runtime ?? episodeRunTime?.first }
    /// Real seasons (Specials last, if any).
    var seasonList: [SeasonInfo] {
        let s = (seasons ?? []).filter { ($0.episodeCount ?? 0) > 0 }
        return s.filter { $0.seasonNumber > 0 } + s.filter { $0.seasonNumber == 0 }
    }
    var trailerKey: String? {
        let v = (videos?.results ?? []).filter { $0.site == "YouTube" }
        return (v.first { $0.type == "Trailer" && $0.official == true } ?? v.first { $0.type == "Trailer" } ?? v.first)?.key
    }
}

struct Episode: Codable, Identifiable, Hashable {
    let id: Int
    let episodeNumber: Int
    let seasonNumber: Int
    var name: String?
    var overview: String?
    var stillPath: String?
    var runtime: Int?
    var airDate: String?
}
struct Season: Codable { var episodes: [Episode] }

struct LogoImage: Codable { let filePath: String; let aspectRatio: Double; var iso6391: String?; var voteAverage: Double? }
struct ImageSet: Codable { var logos: [LogoImage]? }

enum Img {
    private static let base = "https://image.tmdb.org/t/p/"
    static func poster(_ p: String?) -> URL? { p.flatMap { URL(string: base + "w342" + $0) } }
    static func backdrop(_ p: String?) -> URL? { p.flatMap { URL(string: base + "w1280" + $0) } }
    static func card(_ p: String?) -> URL? { p.flatMap { URL(string: base + "w780" + $0) } }
    static func still(_ p: String?) -> URL? { p.flatMap { URL(string: base + "w300" + $0) } }
    static func logo(_ p: String?) -> URL? { p.flatMap { URL(string: base + "w500" + $0) } }
}

/// Genres as on the TV app's Movies and Shows pages (TMDB's movie / TV genre ids).
enum Genre: String, CaseIterable, Identifiable {
    case action = "Action", adventure = "Adventure", animation = "Animation", comedy = "Comedy", crime = "Crime",
         documentary = "Documentary", drama = "Drama", family = "Family", kids = "Kids", fantasy = "Fantasy",
         scifi = "Sci-Fi", horror = "Horror", mystery = "Mystery", romance = "Romance", thriller = "Thriller",
         reality = "Reality", war = "War", western = "Western"
    var id: String { rawValue }
    var movieId: Int? {
        switch self {
        case .action: 28; case .adventure: 12; case .animation: 16; case .comedy: 35; case .crime: 80
        case .documentary: 99; case .drama: 18; case .family, .kids: 10751; case .fantasy: 14; case .scifi: 878
        case .horror: 27; case .mystery: 9648; case .romance: 10749; case .thriller: 53; case .reality: nil
        case .war: 10752; case .western: 37
        }
    }
    var tvId: Int? {
        switch self {
        case .action, .adventure: 10759; case .animation: 16; case .comedy: 35; case .crime: 80; case .documentary: 99
        case .drama: 18; case .family: 10751; case .kids: 10762; case .fantasy, .scifi: 10765; case .horror, .romance, .thriller: nil
        case .mystery: 9648; case .reality: 10764; case .war: 10768; case .western: 37
        }
    }
    static let movieRows: [Genre] = [.action, .comedy, .drama, .thriller, .scifi, .horror, .animation, .family, .romance, .documentary]
    static let showRows: [Genre] = [.drama, .comedy, .crime, .reality, .scifi, .action, .animation, .kids, .mystery, .documentary]
}

enum SortOption: String, CaseIterable { case popular = "Popular", topRated = "Top rated", newest = "Newest" }

// MARK: - Client

enum TMDBError: Error { case notPaired, http(Int) }

enum TMDB {
    private static let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.keyDecodingStrategy = .convertFromSnakeCase
        return d
    }()
    private static let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.requestCachePolicy = .returnCacheDataElseLoad
        c.urlCache = URLCache(memoryCapacity: 16 << 20, diskCapacity: 128 << 20)
        c.timeoutIntervalForRequest = 15
        return URLSession(configuration: c)
    }()

    /// "trending/all/week" + query → a fixture file name for demo mode.
    static func fixtureName(_ path: String, _ query: [String: String]) -> String {
        let q = query.keys.sorted().map { "\($0)=\(query[$0]!)" }.joined(separator: "&")
        let raw = q.isEmpty ? path : path + "?" + q
        return String(raw.map { $0.isLetter || $0.isNumber ? $0 : "_" })
    }

    static func get<T: Decodable>(_ path: String, _ query: [String: String] = [:], as: T.Type = T.self) async throws -> T {
        if await AppState.shared.demo {
            let name = fixtureName(path, query)
            guard let url = Bundle.main.url(forResource: name, withExtension: "json", subdirectory: "Fixtures") else {
                throw TMDBError.http(404)
            }
            return try decoder.decode(T.self, from: Data(contentsOf: url))
        }
        guard let token = await AppState.shared.config?.tmdbToken else { throw TMDBError.notPaired }
        var c = URLComponents(string: "https://api.themoviedb.org/3/" + path)!
        var items = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        items.append(URLQueryItem(name: "language", value: "en-US"))
        c.queryItems = items
        var req = URLRequest(url: c.url!)
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, resp) = try await session.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else { throw TMDBError.http(code) }
        return try decoder.decode(T.self, from: data)
    }

    // Lists
    static func trending(_ kind: String = "all", window: String = "week") async throws -> [Title] {
        let p: Page = try await get("trending/\(kind)/\(window)")
        return p.results.filter { $0.kind != "person" }.map { t in var t = t; if t.mediaType == nil && kind != "all" { t.mediaType = kind }; return t }
    }

    static func discover(_ kind: String, genre: Genre? = nil, sort: SortOption = .popular, page: Int = 1) async throws -> [Title] {
        let isTV = kind == "tv"
        var q = ["page": "\(page)", "include_adult": "false", "watch_region": "US",
                 "with_watch_monetization_types": "flatrate|free|ads|rent|buy"]
        let dateField = isTV ? "first_air_date" : "primary_release_date"
        switch sort {
        case .popular: q["sort_by"] = "popularity.desc"
        case .topRated: q["sort_by"] = "vote_average.desc"; q["vote_count.gte"] = "200"
        case .newest:
            q["sort_by"] = "\(dateField).desc"; q["vote_count.gte"] = "15"
            q["\(dateField).lte"] = demoSafeToday
        }
        if let g = genre, let id = isTV ? g.tvId : g.movieId { q["with_genres"] = "\(id)" }
        let p: Page = try await get("discover/\(kind)", q)
        return p.results.map { t in var t = t; t.mediaType = kind; return t }
    }

    /// Today as yyyy-MM-dd (a fixed date in demo mode, so fixture names stay stable).
    static var demoSafeToday: String {
        if ProcessInfo.processInfo.arguments.contains("-demo") { return "2026-12-16" }
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; f.locale = Locale(identifier: "en_US_POSIX")
        return f.string(from: Date())
    }

    static func search(_ text: String) async throws -> [Title] {
        let p: Page = try await get("search/multi", ["query": text, "include_adult": "false"])
        let words = text.lowercased().split(separator: " ").map(String.init)
        let found = p.results.filter { $0.kind == "movie" || $0.kind == "tv" }
        // Titles with every typed word first, then US popularity (as on the TV).
        func score(_ t: Title) -> Double {
            let name = t.displayTitle.lowercased()
            let all = words.allSatisfy { name.contains($0) }
            var s = (t.popularity ?? 0) * (t.originalLanguage == "en" ? 1.0 : 0.35)
            s *= 1 + min(Double(t.voteCount ?? 0), 5000) / 2500
            return (all ? 1_000_000 : 0) + s
        }
        return found.sorted { score($0) > score($1) }
    }

    static func detail(_ kind: String, _ id: Int) async throws -> Detail {
        let extra = kind == "tv" ? "videos,recommendations,external_ids" : "videos,recommendations,external_ids"
        return try await get("\(kind)/\(id)", ["append_to_response": extra])
    }

    static func season(_ id: Int, _ number: Int) async throws -> Season {
        try await get("tv/\(id)/season/\(number)")
    }

    /// The title's own logo lettering (English, wide enough for a hero), or nil.
    static func logo(_ kind: String, _ id: Int) async -> URL? {
        guard let set: ImageSet = try? await get("\(kind)/\(id)/images", ["include_image_language": "en,null"]) else { return nil }
        let best = (set.logos ?? []).filter { $0.aspectRatio >= 1.2 }
            .sorted { (($0.iso6391 == "en") ? 1 : 0, $0.voteAverage ?? 0) > (($1.iso6391 == "en") ? 1 : 0, $1.voteAverage ?? 0) }
            .first
        return Img.logo(best?.filePath)
    }
}

/// Today's Top 10 in the US from JustWatch's popularity chart (free, no key), details from TMDB.
enum TopTen {
    static func load(_ kind: String) async -> [Title] {
        if await AppState.shared.demo {
            return ((try? await TMDB.trending(kind, window: "day")) ?? []).prefix(10).map { $0 }
        }
        let jw = kind == "tv" ? "SHOW" : "MOVIE"
        let query = "query P($country: Country!, $first: Int!, $filter: TitleFilter, $sortBy: PopularTitlesSorting!) { popularTitles(country: $country, first: $first, filter: $filter, sortBy: $sortBy) { edges { node { content(country: $country, language: \"en\") { externalIds { tmdbId } } } } } }"
        let body: [String: Any] = ["query": query, "variables": ["country": "US", "first": 14, "sortBy": "POPULAR", "filter": ["objectTypes": [jw]]]]
        var req = URLRequest(url: URL(string: "https://apis.justwatch.com/graphql")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let edges = ((root["data"] as? [String: Any])?["popularTitles"] as? [String: Any])?["edges"] as? [[String: Any]]
        else { return ((try? await TMDB.trending(kind, window: "day")) ?? []).prefix(10).map { $0 } }
        var ids: [Int] = []
        for e in edges {
            if let s = (((e["node"] as? [String: Any])?["content"] as? [String: Any])?["externalIds"] as? [String: Any])?["tmdbId"] {
                if let i = Int("\(s)"), !ids.contains(i) { ids.append(i) }
            }
        }
        let items = await withTaskGroup(of: (Int, Title?).self) { group in
            for (i, id) in ids.enumerated() {
                group.addTask {
                    guard let d = try? await TMDB.detail(kind, id) else { return (i, nil) }
                    return (i, Title(id: id, mediaType: kind, title: d.title, name: d.name, overview: d.overview,
                                     posterPath: d.posterPath, backdropPath: d.backdropPath, releaseDate: d.releaseDate,
                                     firstAirDate: d.firstAirDate, voteAverage: d.voteAverage))
                }
            }
            var out: [(Int, Title?)] = []
            for await r in group { out.append(r) }
            return out.sorted { $0.0 < $1.0 }.compactMap { $0.1 }.filter { $0.posterPath != nil }
        }
        return Array(items.prefix(10))
    }
}
