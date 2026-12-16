import Foundation

struct Cue: Hashable { let start: Double; let end: Double; let text: String }

/// English subtitles from OpenSubtitles (no key), as on the TV.
enum Subtitles {
    private static var cache: [String: [Cue]] = [:]

    static func load(imdb: String, season: Int?, episode: Int?, cc: Bool, runtimeMin: Int?) async -> [Cue]? {
        let digits = String(imdb.drop { !$0.isNumber }.drop { $0 == "0" })
        guard !digits.isEmpty else { return nil }
        let tag = [digits, season.map { "s\($0)" }, episode.map { "e\($0)" }, cc ? "cc" : "en"].compactMap { $0 }.joined(separator: "-")
        if let c = cache[tag] { return c }
        // The site wants at least 7 digits (it redirects otherwise).
        let id = String(repeating: "0", count: max(0, 7 - digits.count)) + digits
        let path = season != nil && episode != nil ? "episode-\(episode!)/imdbid-\(id)/season-\(season!)" : "imdbid-\(id)"
        let data = await get("https://rest.opensubtitles.org/search/\(path)/sublanguageid-eng")
        guard let data, let list = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            PlayerModel.diag("subtitles search: \(data == nil ? "no answer" : "not a list")")
            return nil
        }
        PlayerModel.diag("subtitles search: \(list.count) results")
        var results = list.filter { ($0["SubFormat"] as? String)?.lowercased() == "srt" && !(($0["SubDownloadLink"] as? String) ?? "").isEmpty }
        if let rt = runtimeMin, rt > 0 {
            let fits = results.filter { r in
                let p = ((r["SubLastTS"] as? String) ?? "").split(separator: ":").compactMap { Int($0) }
                guard p.count == 3 else { return true }
                let m = Double(p[0] * 60 + p[1]) + Double(p[2]) / 60
                return m >= Double(rt) * 0.6 && m <= Double(rt) * 1.1
            }
            if !fits.isEmpty { results = fits }
        }
        results.sort { a, b in
            let ha = ((a["SubHearingImpaired"] as? String) == "1") == cc
            let hb = ((b["SubHearingImpaired"] as? String) == "1") == cc
            if ha != hb { return ha }
            return Int((a["SubDownloadsCnt"] as? String) ?? "0") ?? 0 > Int((b["SubDownloadsCnt"] as? String) ?? "0") ?? 0
        }
        for r in results.prefix(3) {
            guard let link = r["SubDownloadLink"] as? String, let raw = await get(link) else { continue }
            let bytes = gunzip(raw) ?? raw
            let enc = String.Encoding.from(name: r["SubEncoding"] as? String)
            guard let text = String(data: bytes, encoding: enc) ?? String(data: bytes, encoding: .isoLatin1) else { continue }
            let cues = parseSrt(text)
            PlayerModel.diag("subtitle file: \(raw.count) bytes, \(cues.count) cues")
            if cues.count >= 20 { cache[tag] = cues; return cues }
        }
        return nil
    }

    private static func get(_ url: String) async -> Data? {
        guard let u = URL(string: url) else { return nil }
        var req = URLRequest(url: u)
        req.setValue("TemporaryUserAgent", forHTTPHeaderField: "User-Agent")
        req.setValue("TemporaryUserAgent", forHTTPHeaderField: "X-User-Agent")
        req.timeoutInterval = 15
        guard let (d, r) = try? await URLSession.shared.data(for: req) else { PlayerModel.diag("subtitles: request failed"); return nil }
        guard (r as? HTTPURLResponse)?.statusCode == 200 else { PlayerModel.diag("subtitles: HTTP \((r as? HTTPURLResponse)?.statusCode ?? 0)"); return nil }
        return d
    }

    /// gzip → bytes (header skipped, then raw DEFLATE, which Apple's .zlib reads).
    static func gunzip(_ d: Data) -> Data? {
        let b = [UInt8](d)
        guard b.count > 18, b[0] == 0x1f, b[1] == 0x8b, b[2] == 8 else { return nil }
        let flags = b[3]
        var i = 10
        if flags & 4 != 0 { guard b.count > i + 2 else { return nil }; i += 2 + Int(b[i]) + Int(b[i + 1]) << 8 }
        if flags & 8 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }
        if flags & 16 != 0 { while i < b.count && b[i] != 0 { i += 1 }; i += 1 }
        if flags & 2 != 0 { i += 2 }
        guard i < b.count - 8 else { return nil }
        return try? (Data(b[i..<(b.count - 8)]) as NSData).decompressed(using: .zlib) as Data
    }

    private static let ads = try! NSRegularExpression(pattern: "opensubtitles|osdb\\.link|subtitles by|synced (and|&) corrected|advertise your product|become vip|www\\.|\\.com\\b|\\.org\\b", options: .caseInsensitive)
    private static let tags = try! NSRegularExpression(pattern: "<[^>]+>|\\{\\\\[^}]*\\}")
    private static let time = try! NSRegularExpression(pattern: "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")

    static func parseSrt(_ text: String) -> [Cue] {
        var cues: [Cue] = []
        let blocks = text.replacingOccurrences(of: "\r", with: "").replacingOccurrences(of: "\u{feff}", with: "")
            .components(separatedBy: "\n\n")
        for block in blocks {
            let lines = block.trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: "\n")
            guard let ti = lines.firstIndex(where: { $0.contains("-->") }) else { continue }
            let parts = lines[ti].components(separatedBy: "-->")
            guard parts.count == 2, let a = seconds(parts[0]), let b = seconds(parts[1]) else { continue }
            let body = lines.dropFirst(ti + 1).map { l -> String in
                let ns = l as NSString
                return tags.stringByReplacingMatches(in: l, range: NSRange(location: 0, length: ns.length), withTemplate: "").trimmingCharacters(in: .whitespaces)
            }.filter { !$0.isEmpty }
            if body.isEmpty || body.contains(where: { ads.firstMatch(in: $0, range: NSRange(location: 0, length: ($0 as NSString).length)) != nil }) { continue }
            cues.append(Cue(start: a, end: b, text: body.joined(separator: "\n")))
        }
        return cues.sorted { $0.start < $1.start }
    }

    private static func seconds(_ s: String) -> Double? {
        let ns = s as NSString
        guard let m = time.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)) else { return nil }
        func g(_ i: Int) -> Double { Double(ns.substring(with: m.range(at: i))) ?? 0 }
        let frac = ns.substring(with: m.range(at: 4)).padding(toLength: 3, withPad: "0", startingAt: 0)
        return g(1) * 3600 + g(2) * 60 + g(3) + (Double(frac) ?? 0) / 1000
    }

    /// Cues as WebVTT (for Chromecast).
    static func vtt(_ cues: [Cue], offset: Double = 0) -> String {
        func t(_ x: Double) -> String {
            let v = max(0, x)
            return String(format: "%02d:%02d:%02d.%03d", Int(v) / 3600, Int(v) / 60 % 60, Int(v) % 60, Int((v - floor(v)) * 1000))
        }
        return "WEBVTT\n\n" + cues.map { "\(t($0.start + offset)) --> \(t($0.end + offset))\n\($0.text)\n" }.joined(separator: "\n")
    }

    /// The cue showing at [time] (seconds), if any.
    static func at(_ cues: [Cue], _ time: Double) -> String? {
        var lo = 0, hi = cues.count - 1, found: Int?
        while lo <= hi {
            let mid = (lo + hi) / 2
            if cues[mid].start <= time { found = mid; lo = mid + 1 } else { hi = mid - 1 }
        }
        guard let f = found else { return nil }
        var i = f
        while i >= 0 && i > f - 4 {
            if cues[i].end > time { return cues[i].text }
            i -= 1
        }
        return nil
    }
}

extension String.Encoding {
    static func from(name: String?) -> String.Encoding {
        guard let n = name, !n.isEmpty else { return .utf8 }
        let cf = CFStringConvertIANACharSetNameToEncoding(n as CFString)
        if cf == kCFStringEncodingInvalidId { return .utf8 }
        return String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(cf))
    }
}

/// Intro / recap / credits times (TheIntroDB by TMDB id, IntroDB by IMDb id; free, no keys).
struct Segments { var intro: ClosedRange<Double>?; var recap: ClosedRange<Double>?; var creditsStart: Double? }

enum SegmentsAPI {
    static func load(tmdbId: Int, imdb: String?, season: Int, episode: Int) async -> Segments {
        var out = Segments()
        if let o = await get("https://api.theintrodb.org/v2/media?tmdb_id=\(tmdbId)&season=\(season)&episode=\(episode)") {
            func span(_ k: String) -> (Double, Double?)? {
                guard let a = (o[k] as? [[String: Any]])?.first, let s = a["start_ms"] as? Double else { return nil }
                return (s / 1000, (a["end_ms"] as? Double).map { $0 / 1000 })
            }
            if let i = span("intro"), let e = i.1, e > i.0 { out.intro = i.0...e }
            if let r = span("recap"), let e = r.1, e > r.0 { out.recap = r.0...e }
            if let c = span("credits") { out.creditsStart = c.0 }
        }
        if (out.intro == nil || out.creditsStart == nil), let imdb, let o = await get("https://api.introdb.app/segments?imdb_id=\(imdb)&season=\(season)&episode=\(episode)") {
            func span(_ k: String) -> (Double, Double?)? {
                guard let a = o[k] as? [String: Any], let s = a["start_ms"] as? Double else { return nil }
                return (s / 1000, (a["end_ms"] as? Double).map { $0 / 1000 })
            }
            if out.intro == nil, let i = span("intro"), let e = i.1, e > i.0 { out.intro = i.0...e }
            if out.recap == nil, let r = span("recap"), let e = r.1, e > r.0 { out.recap = r.0...e }
            if out.creditsStart == nil, let c = span("outro") { out.creditsStart = c.0 }
        }
        return out
    }

    private static func get(_ url: String) async -> [String: Any]? {
        guard let u = URL(string: url) else { return nil }
        var req = URLRequest(url: u)
        req.setValue("Reaper/1.0", forHTTPHeaderField: "User-Agent")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.timeoutInterval = 10
        guard let (d, r) = try? await URLSession.shared.data(for: req) else { PlayerModel.diag("segments: request failed \(u.host ?? "")"); return nil }
        let code = (r as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else { PlayerModel.diag("segments: HTTP \(code) \(u.host ?? "")"); return nil }
        let o = try? JSONSerialization.jsonObject(with: d) as? [String: Any]
        PlayerModel.diag("segments: \(u.host ?? "") keys \(o?.keys.sorted().joined(separator: ",") ?? "none")")
        return o
    }
}
