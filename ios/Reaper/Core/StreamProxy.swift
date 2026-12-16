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
final class StreamProxy: @unchecked Sendable {
    static let shared = StreamProxy()

    private struct Session { let referer: String; var vtt: String? }
    private var sessions: [String: Session] = [:]
    private let lock = NSLock()
    private var listener: NWListener?
    private(set) var port: UInt16 = 0
    private let queue = DispatchQueue(label: "reaper.proxy")
    private let http: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 15
        return URLSession(configuration: c)
    }()
    private let ua = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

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
    func playlistURL(_ upstream: URL, session: String, forTV: Bool) -> URL? {
        guard let host = forTV ? Self.wifiAddress() : "127.0.0.1" else { return nil }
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
        guard path.hasPrefix("/hls/"),
              let u = comps.queryItems?.first(where: { $0.name == "u" })?.value, let upstream = URL(string: u) else {
            return send(c, 404, type: "text/plain", body: Data())
        }
        let id = String(path.dropFirst(5).prefix { $0 != "." })
        lock.lock(); let session = sessions[id]; lock.unlock()
        guard let session else { return send(c, 404, type: "text/plain", body: Data()) }
        let host = head.components(separatedBy: "\r\n").first { $0.lowercased().hasPrefix("host:") }?
            .dropFirst(5).trimmingCharacters(in: .whitespaces) ?? "127.0.0.1:\(port)"
        var req = URLRequest(url: upstream)
        req.setValue(session.referer, forHTTPHeaderField: "Referer")
        if let o = URL(string: session.referer), let s = o.scheme, let h = o.host { req.setValue("\(s)://\(h)", forHTTPHeaderField: "Origin") }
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

    private func send(_ c: NWConnection, _ status: Int, type: String, body: Data) {
        let reason = status == 200 ? "OK" : status == 204 ? "No Content" : "Error"
        let head = "HTTP/1.1 \(status) \(reason)\r\nContent-Type: \(type)\r\nContent-Length: \(body.count)\r\n" +
            "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
            "Cache-Control: no-cache\r\nConnection: close\r\n\r\n"
        var d = Data(head.utf8); d.append(body)
        c.send(content: d, completion: .contentProcessed { _ in c.cancel() })
    }
}
