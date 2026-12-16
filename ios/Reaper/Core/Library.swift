import Foundation

/// Where someone got to in a movie or episode.
struct Progress: Codable, Hashable {
    var title: Title
    var season: Int?
    var episode: Int?
    var episodeName: String?
    var positionMs: Int64
    var durationMs: Int64
    var updated: Date

    var fraction: Double { durationMs > 0 ? min(1, Double(positionMs) / Double(durationMs)) : 0 }
    var finished: Bool { durationMs > 0 && Double(positionMs) > Double(durationMs) * 0.95 }
    var minutesLeft: Int { max(0, Int((durationMs - positionMs) / 60_000)) }
    var label: String {
        if let s = season, let e = episode { return "S\(s) E\(e) · \(minutesLeft) min left" }
        return minutesLeft >= 60 ? "\(minutesLeft / 60) h \(minutesLeft % 60) min left" : "\(minutesLeft) min left"
    }
}

/// Continue watching and My List, saved on this device.
@MainActor
final class Library: ObservableObject {
    static let shared = Library()

    /// Latest progress per title key ("tv-1399"), plus per-episode points ("tv-1399-s1e2").
    @Published private(set) var progress: [String: Progress] = [:]
    @Published private(set) var myList: [Title] = []

    private let store = UserDefaults.standard

    private init() {
        if let d = store.data(forKey: "progress"), let p = try? JSONDecoder().decode([String: Progress].self, from: d) { progress = p }
        if let d = store.data(forKey: "mylist"), let l = try? JSONDecoder().decode([Title].self, from: d) { myList = l }
    }

    private func save() {
        store.set(try? JSONEncoder().encode(progress), forKey: "progress")
        store.set(try? JSONEncoder().encode(myList), forKey: "mylist")
    }

    static func episodeKey(_ t: Title, _ s: Int, _ e: Int) -> String { "\(t.key)-s\(s)e\(e)" }

    /// Continue watching: the latest point per title, newest first, finished films left out.
    var continueWatching: [Progress] {
        progress.filter { !$0.key.contains("-s") }.values
            .filter { !($0.finished && $0.season == nil) && $0.positionMs > 60_000 }
            .sorted { $0.updated > $1.updated }
    }

    func record(_ t: Title, season: Int?, episode: Int?, episodeName: String?, positionMs: Int64, durationMs: Int64) {
        guard durationMs > 0 else { return }
        let p = Progress(title: t, season: season, episode: episode, episodeName: episodeName,
                         positionMs: positionMs, durationMs: durationMs, updated: Date())
        progress[t.key] = p
        if let s = season, let e = episode { progress[Self.episodeKey(t, s, e)] = p }
        save()
    }

    func resume(_ t: Title, season: Int? = nil, episode: Int? = nil) -> Progress? {
        if let s = season, let e = episode { return progress[Self.episodeKey(t, s, e)] }
        return progress[t.key]
    }

    func remove(_ t: Title) {
        progress = progress.filter { $0.key != t.key && !$0.key.hasPrefix(t.key + "-s") }
        save()
    }

    func inList(_ t: Title) -> Bool { myList.contains { $0.key == t.key } }

    func toggleList(_ t: Title) {
        if inList(t) { myList.removeAll { $0.key == t.key } } else { myList.insert(t, at: 0) }
        save()
    }
}
