import Foundation
import Network
import UIKit

/// A tiny web server on the phone that hands out a stream's playlists.
///
/// The stream's playlists only answer requests that name the player's site (Referer). The
/// phone's own player could send that, but a TV playing over AirPlay or Chromecast fetches the
/// video itself and can't. So every player (the phone's too) asks this server for playlists; it
/// fetches them with the Referer and rewrites the links inside: playlists come back through
/// here, video pieces go straight to the video server (they don't need a Referer). Subtitles
/// for Chromecast are served here too (as WebVTT). Every answer allows any origin (CORS), which
/// Chromecast's player needs.
///
/// DASH streams (.mpd), which Apple's player can't play, are turned into HLS here (DashToHLS):
/// /dash/ answers with HLS playlists made from the .mpd. Their video pieces go direct too, unless
/// the video server wants the Referer for them; then they come through /seg/.
final class StreamProxy: @unchecked Sendable {
    static let shared = StreamProxy()

    private struct Session { let referer: String; var vtt: String? }
    private var sessions: [String: Session] = [:]
    private var dashManifests: [String: DashManifest] = [:]   // session|mpd
    private var dashPlaylists: [String: String] = [:]         // session|mpd|host|track
    private var dashDirect: [String: Bool] = [:]              // session|mpd: pieces load without the Referer
    private let lock = NSLock()
    private var listener: NWListener?
    private(set) var port: UInt16 = 0
    private let queue = DispatchQueue(label: "reaper.proxy")
    private let http: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 15
        return URLSession(configuration: c)
    }()
    private let ua = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"

    func start() {
        guard listener == nil else { return }
        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            let l = try NWListener(using: params)
            l.newConnectionHandler = { [weak self] c in self?.serve(c) }
            l.stateUpdateHandler = { [weak self] state in
                if case .ready = state, let p = l.port?.rawValue { self?.port = p }
                if case .failed = state { self?.listener = nil }
            }
            l.start(queue: queue)
            listener = l
        } catch {}
    }

    /// Waits (briefly) until the server has its port.
    func ready() async -> Bool {
        start()
        for _ in 0..<40 where port == 0 { try? await Task.sleep(nanoseconds: 50_000_000) }
        return port != 0
    }

    /// A session for one stream; returns its id.
    func open(referer: String, vtt: String? = nil) -> String {
        let id = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(12).description
        lock.lock(); sessions[id] = Session(referer: referer, vtt: vtt); lock.unlock()
        return id
    }

    func setSubtitles(_ id: String, vtt: String?) {
        lock.lock(); sessions[id]?.vtt = vtt; lock.unlock()
    }

    /// The playlist address for a player: the phone's own (127.0.0.1), or its Wi-Fi address for a TV.
    /// A DASH stream ([dash]) gets an HLS playlist made from it, with qualities up to [maxHeight].
    func playlistURL(_ upstream: URL, session: String, forTV: Bool, dash: Bool = false, maxHeight: Int = 0) -> URL? {
        guard let host = forTV ? Self.wifiAddress() : "127.0.0.1" else { return nil }
        if dash {
            return URL(string: "http://\(host):\(port)/dash/\(session).m3u8?u=\(Self.enc(upstream.absoluteString))&h=\(maxHeight)")
        }
        return URL(string: "http://\(host):\(port)/hls/\(session).m3u8?u=\(Self.enc(upstream.absoluteString))")
    }

    func subtitlesURL(session: String) -> URL? {
        guard let host = Self.wifiAddress() else { return nil }
        return URL(string: "http://\(host):\(port)/subs/\(session).vtt")
    }

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }

    /// The phone's IPv4 address on Wi-Fi (en0), if connected.
    static func wifiAddress() -> String? {
        var addr: String?
        var ifs: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifs) == 0, let first = ifs else { return nil }
        defer { freeifaddrs(ifs) }
        for p in sequence(first: first, next: { $0.pointee.ifa_next }) {
            let i = p.pointee
            guard i.ifa_addr.pointee.sa_family == UInt8(AF_INET), String(cString: i.ifa_name) == "en0" else { continue }
            var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            getnameinfo(i.ifa_addr, socklen_t(i.ifa_addr.pointee.sa_len), &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST)
            addr = String(cString: host)
        }
        return addr
    }

    // MARK: HTTP

    private func serve(_ c: NWConnection) {
        c.start(queue: queue)
        receiveHead(c, buffer: Data())
    }

    private func receiveHead(_ c: NWConnection, buffer: Data) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 16_384) { [weak self] data, _, done, error in
            guard let self else { return }
            var buf = buffer
            if let data { buf.append(data) }
            if let r = buf.range(of: Data("\r\n\r\n".utf8)) {
                let head = String(decoding: buf[..<r.lowerBound], as: UTF8.self)
                Task { await self.respond(c, head: head) }
            } else if error != nil || done || buf.count > 16_384 {
                c.cancel()
            } else {
                self.receiveHead(c, buffer: buf)
            }
        }
    }

    private func respond(_ c: NWConnection, head: String) async {
        let first = head.components(separatedBy: "\r\n").first ?? ""
        let parts = first.split(separator: " ")
        let method = parts.first.map(String.init) ?? "GET"
        let target = parts.count > 1 ? String(parts[1]) : "/"
        if method == "OPTIONS" { return send(c, 204, type: "text/plain", body: Data()) }
        guard let comps = URLComponents(string: "http://x" + target) else { return send(c, 400, type: "text/plain", body: Data()) }
        let path = comps.path
        if path.hasPrefix("/subs/") {
            let id = String(path.dropFirst(6).prefix { $0 != "." })
            lock.lock(); let vtt = sessions[id]?.vtt; lock.unlock()
            guard let vtt else { return send(c, 404, type: "text/plain", body: Data()) }
            return send(c, 200, type: "text/vtt", body: Data(vtt.utf8))
        }
        let route = ["hls", "dash", "seg"].first { path.hasPrefix("/\($0)/") } ?? ""
        guard !route.isEmpty,
              let u = comps.queryItems?.first(where: { $0.name == "u" })?.value, let upstream = URL(string: u) else {
            return send(c, 404, type: "text/plain", body: Data())
        }
        let id = String(path.dropFirst(route.count + 2).prefix { $0 != "." })
        lock.lock(); let session = sessions[id]; lock.unlock()
        guard let session else { return send(c, 404, type: "text/plain", body: Data()) }
        let host = Self.header(head, "host") ?? "127.0.0.1:\(port)"
        if route == "dash" {
            return await dashPlaylist(c, id: id, session: session, mpd: upstream, query: comps.queryItems ?? [], host: host)
        }
        if route == "seg" { return await piece(c, session: session, url: upstream, range: Self.header(head, "range")) }
        var req = URLRequest(url: upstream)
        req.setValue(session.referer, forHTTPHeaderField: "Referer")
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await http.data(for: req), let code = (resp as? HTTPURLResponse)?.statusCode, code == 200 else {
            return send(c, 502, type: "text/plain", body: Data())
        }
        let text = String(decoding: data, as: UTF8.self)
        if text.hasPrefix("#EXTM3U") {
            let out = rewrite(text, base: (resp.url ?? upstream), session: id, host: host)
            send(c, 200, type: "application/vnd.apple.mpegurl", body: Data(out.utf8))
        } else {
            // A key or anything else that came through: hand it over as it is.
            send(c, 200, type: (resp as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Type") ?? "application/octet-stream", body: data)
        }
    }

    /// Absolute links; playlists (and keys) through this server, video pieces direct.
    private func rewrite(_ text: String, base: URL, session: String, host: String) -> String {
        func proxied(_ s: String) -> String {
            guard let abs = URL(string: s, relativeTo: base)?.absoluteURL else { return s }
            return "http://\(host)/hls/\(session).m3u8?u=\(Self.enc(abs.absoluteString))"
        }
        func direct(_ s: String) -> String { URL(string: s, relativeTo: base)?.absoluteURL.absoluteString ?? s }
        var out: [String] = []
        var nextIsPlaylist = false
        for raw in text.components(separatedBy: "\n") {
            let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { out.append(line); continue }
            if line.hasPrefix("#") {
                if line.hasPrefix("#EXT-X-STREAM-INF") { nextIsPlaylist = true }
                // URI="..." inside tags: renditions and I-frame lists are playlists; keys go
                // through here too (they may need the Referer); init segments go direct.
                if let r = line.range(of: "URI=\"[^\"]*\"", options: .regularExpression) {
                    let uri = String(line[r].dropFirst(5).dropLast())
                    let isPlaylist = line.hasPrefix("#EXT-X-MEDIA") || line.hasPrefix("#EXT-X-I-FRAME-STREAM-INF")
                    let isKey = line.hasPrefix("#EXT-X-KEY") || line.hasPrefix("#EXT-X-SESSION-KEY")
                    let new = (isPlaylist || isKey) ? proxied(uri) : direct(uri)
                    out.append(line.replacingCharacters(in: r, with: "URI=\"\(new)\""))
                } else {
                    out.append(line)
                }
                continue
            }
            let isPlaylist = nextIsPlaylist || line.lowercased().contains(".m3u8")
            out.append(isPlaylist ? proxied(line) : direct(line))
            nextIsPlaylist = false
        }
        return out.joined(separator: "\n")
    }

    // MARK: DASH

    /// An HLS playlist made from a DASH manifest: the list of qualities, or (with r=) one track's pieces.
    private func dashPlaylist(_ c: NWConnection, id: String, session: Session, mpd: URL, query: [URLQueryItem], host: String) async {
        let key = id + "|" + mpd.absoluteString
        let track = query.first { $0.name == "r" }?.value
        lock.lock(); var manifest = dashManifests[key]; let cached = dashPlaylists[key + "|" + host + "|" + (track ?? "")]; lock.unlock()
        if let cached { return send(c, 200, type: "application/vnd.apple.mpegurl", body: Data(cached.utf8)) }
        if manifest == nil {
            guard let (data, resp) = await fetch(mpd, session: session, range: nil) else {
                PlayerModel.diag("dash: manifest didn't load")
                return send(c, 502, type: "text/plain", body: Data())
            }
            do {
                let m = try DashToHLS.parse(data, url: resp.url ?? mpd)
                manifest = m
                lock.lock(); dashManifests[key] = m; lock.unlock()
                let v = m.tracks.filter { $0.kind == .video }.count
                PlayerModel.diag("dash: \(v) video, \(m.tracks.count - v) audio, \(Int(m.duration)) s")
            } catch {
                PlayerModel.diag("dash: can't play: \(error)")
                return send(c, 502, type: "text/plain", body: Data())
            }
        }
        guard let m = manifest else { return send(c, 502, type: "text/plain", body: Data()) }
        let text: String
        if let track {
            guard let t = m.tracks.first(where: { $0.key == track }) else { return send(c, 404, type: "text/plain", body: Data()) }
            var initURL: URL?, initRange: String?, pieces: [DashManifest.Piece] = []
            switch t.pieces {
            case let .listed(u, r, p):
                initURL = u
                initRange = r
                pieces = p
            case let .indexed(u, r, start, end):
                guard let (data, _) = await fetch(u, session: session, range: "bytes=\(start)-\(end)"),
                      let p = try? DashToHLS.indexedPieces(url: u, data: data.count > end - start + 1 ? data.subdata(in: start..<(end + 1)) : data,
                                                           indexStart: start) else {
                    PlayerModel.diag("dash: index of \(track) didn't load")
                    return send(c, 502, type: "text/plain", body: Data())
                }
                initURL = u
                initRange = r
                pieces = p
            }
            let direct = await piecesLoadDirect(key, sample: pieces[0])
            text = DashToHLS.media(initURL: initURL, initRange: initRange, pieces: pieces) { u in
                direct ? u.absoluteString : "http://\(host)/seg/\(id).mp4?u=\(Self.enc(u.absoluteString))"
            }
        } else {
            let h = Int(query.first { $0.name == "h" }?.value ?? "") ?? 0
            text = DashToHLS.master(m, maxHeight: h) { r in
                "http://\(host)/dash/\(id).m3u8?u=\(Self.enc(mpd.absoluteString))&r=\(r)"
            }
        }
        lock.lock(); dashPlaylists[key + "|" + host + "|" + (track ?? "")] = text; lock.unlock()
        send(c, 200, type: "application/vnd.apple.mpegurl", body: Data(text.utf8))
    }

    /// Whether the video server hands out pieces without the Referer (checked once per stream on
    /// two bytes of one piece). If it doesn't, pieces come through /seg/, which adds it.
    private func piecesLoadDirect(_ key: String, sample: DashManifest.Piece) async -> Bool {
        lock.lock(); let known = dashDirect[key]; lock.unlock()
        if let known { return known }
        var req = URLRequest(url: sample.url)
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        let offset = sample.range.flatMap { $0.split(separator: "@").last }.flatMap { Int($0) } ?? 0
        req.setValue("bytes=\(offset)-\(offset + 1)", forHTTPHeaderField: "Range")
        let code = (try? await http.data(for: req)).flatMap { ($0.1 as? HTTPURLResponse)?.statusCode } ?? 0
        let direct = code == 200 || code == 206
        PlayerModel.diag("dash: pieces \(direct ? "direct" : "through the phone") (\(code))")
        lock.lock(); dashDirect[key] = direct; lock.unlock()
        return direct
    }

    /// One video piece fetched with the Referer, for a server that wants it.
    private func piece(_ c: NWConnection, session: Session, url: URL, range: String?) async {
        guard let (data, resp) = await fetch(url, session: session, range: range) else {
            return send(c, 502, type: "text/plain", body: Data())
        }
        var extra: [String] = []
        if let cr = resp.value(forHTTPHeaderField: "Content-Range") { extra.append("Content-Range: \(cr)") }
        send(c, resp.statusCode, type: resp.value(forHTTPHeaderField: "Content-Type") ?? "video/mp4", body: data, extra: extra)
    }

    private func fetch(_ url: URL, session: Session, range: String?) async -> (Data, HTTPURLResponse)? {
        var req = URLRequest(url: url)
        req.setValue(session.referer, forHTTPHeaderField: "Referer")
        req.setValue(ua, forHTTPHeaderField: "User-Agent")
        if let range { req.setValue(range, forHTTPHeaderField: "Range") }
        guard let (data, resp) = try? await http.data(for: req), let r = resp as? HTTPURLResponse,
              r.statusCode == 200 || r.statusCode == 206 else { return nil }
        return (data, r)
    }

    /// A request header's value ([name] in lower case).
    private static func header(_ head: String, _ name: String) -> String? {
        head.components(separatedBy: "\r\n").first { $0.lowercased().hasPrefix(name + ":") }?
            .dropFirst(name.count + 1).trimmingCharacters(in: .whitespaces)
    }

    private func send(_ c: NWConnection, _ status: Int, type: String, body: Data, extra: [String] = []) {
        let reason = status == 200 ? "OK" : status == 204 ? "No Content" : status == 206 ? "Partial Content" : "Error"
        let head = "HTTP/1.1 \(status) \(reason)\r\nContent-Type: \(type)\r\nContent-Length: \(body.count)\r\n" +
            extra.map { $0 + "\r\n" }.joined() +
            "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
            "Cache-Control: no-cache\r\nConnection: close\r\n\r\n"
        var d = Data(head.utf8); d.append(body)
        c.send(content: d, completion: .contentProcessed { _ in c.cancel() })
    }
}
