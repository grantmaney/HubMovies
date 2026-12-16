import Foundation
import Network
import UIKit

/// A Reaper TV found on the Wi-Fi.
struct FoundTV: Identifiable, Hashable {
    let name: String
    let endpoint: NWEndpoint
    var id: String { name }
    var displayName: String { name.hasPrefix("Reaper on ") ? String(name.dropFirst(10)) : name }
}

/// Finds Reaper on TVs (Bonjour "_reaper._tcp", announced by the TV app), pairs with one using
/// the code it shows, and sends titles to it.
@MainActor
final class TVLink: ObservableObject {
    static let shared = TVLink()

    @Published private(set) var tvs: [FoundTV] = []
    @Published private(set) var searching = false
    private var browser: NWBrowser?

    func startBrowsing() {
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjour(type: "_reaper._tcp", domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            let found = results.compactMap { r -> FoundTV? in
                if case let .service(name, _, _, _) = r.endpoint { return FoundTV(name: name, endpoint: r.endpoint) }
                return nil
            }.sorted { $0.name < $1.name }
            Task { @MainActor in self?.tvs = found }
        }
        b.stateUpdateHandler = { [weak self] state in
            Task { @MainActor in
                switch state {
                case .ready: self?.searching = true
                case .failed, .cancelled: self?.searching = false; self?.browser = nil
                default: break
                }
            }
        }
        b.start(queue: .main)
        browser = b
    }

    func stopBrowsing() {
        browser?.cancel()
        browser = nil
    }

    enum LinkError: LocalizedError {
        case message(String)
        var errorDescription: String? { if case let .message(m) = self { return m }; return nil }
    }

    /// Pairs with [tv] using the code on its screen; saves what it sends.
    func pair(_ tv: FoundTV, code: String) async throws {
        let device = UIDevice.current.name
        let body = try JSONSerialization.data(withJSONObject: ["code": code, "device": device])
        let (status, data) = try await Self.request(tv.endpoint, method: "POST", path: "/pair", body: body, headers: [:])
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        guard status == 200, let key = json["key"] as? String, let token = json["tmdbToken"] as? String,
              let site = json["siteUrl"] as? String else {
            throw LinkError.message((json["error"] as? String) ?? "The TV didn't answer. Is Reaper open on it?")
        }
        AppState.shared.setConfig(LinkConfig(tmdbToken: token, siteUrl: site, playerOrigin: json["playerOrigin"] as? String,
                                             tvName: (json["name"] as? String) ?? tv.displayName, tvKey: key))
    }

    /// Sends a title to the paired TV. Returns whether Reaper was on the TV's screen.
    func send(to tv: FoundTV, kind: String, id: Int, season: Int?, episode: Int?, startMs: Int64) async throws -> Bool {
        guard let key = AppState.shared.config?.tvKey else { throw LinkError.message("Pair with a TV first.") }
        let body = try JSONSerialization.data(withJSONObject: ["mediaType": kind, "id": id, "season": season ?? 0,
                                                               "episode": episode ?? 0, "startMs": startMs])
        let (status, data) = try await Self.request(tv.endpoint, method: "POST", path: "/play", body: body, headers: ["X-Reaper-Key": key])
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        guard status == 200 else { throw LinkError.message((json["error"] as? String) ?? "The TV didn't answer.") }
        return (json["onScreen"] as? Bool) ?? true
    }

    /// One small HTTP/1.1 request over a Bonjour endpoint (Network framework resolves it).
    nonisolated static func request(_ endpoint: NWEndpoint, method: String, path: String, body: Data, headers: [String: String]) async throws -> (Int, Data) {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<(Int, Data), Error>) in
            let c = NWConnection(to: endpoint, using: .tcp)
            let q = DispatchQueue(label: "reaper.tvlink")
            let box = Box()
            func done(_ r: Result<(Int, Data), Error>) {
                guard !box.finished else { return }
                box.finished = true
                c.cancel()
                cont.resume(with: r)
            }
            func readAll() {
                c.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { data, _, isDone, error in
                    if let data { box.buffer.append(data) }
                    if isDone || error != nil {
                        guard let r = box.buffer.range(of: Data("\r\n\r\n".utf8)) else { return done(.failure(LinkError.message("The TV didn't answer."))) }
                        let head = String(decoding: box.buffer[..<r.lowerBound], as: UTF8.self)
                        let status = Int(head.split(separator: " ").dropFirst().first ?? "") ?? 0
                        done(.success((status, Data(box.buffer[r.upperBound...]))))
                    } else {
                        readAll()
                    }
                }
            }
            c.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    var head = "\(method) \(path) HTTP/1.1\r\nHost: reaper\r\nContent-Type: application/json\r\nContent-Length: \(body.count)\r\nConnection: close\r\n"
                    for (k, v) in headers { head += "\(k): \(v)\r\n" }
                    var d = Data((head + "\r\n").utf8); d.append(body)
                    c.send(content: d, completion: .contentProcessed { e in if let e { done(.failure(e)) } else { readAll() } })
                case .failed(let e): done(.failure(e))
                case .waiting: done(.failure(LinkError.message("Can't reach the TV. Are you on the same Wi-Fi?")))
                default: break
                }
            }
            c.start(queue: q)
            q.asyncAfter(deadline: .now() + 10) { done(.failure(LinkError.message("The TV didn't answer in time."))) }
        }
    }
}

/// Mutable state shared by one request's callbacks (they all run on its own queue).
private final class Box: @unchecked Sendable {
    var finished = false
    var buffer = Data()
}
