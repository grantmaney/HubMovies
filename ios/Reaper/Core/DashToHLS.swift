import Foundation

/// Turns a DASH stream (.mpd) into HLS playlists, so Apple's player (which plays HLS only) can
/// play it. Nothing is re-encoded: DASH and HLS can both point at the same fragmented-MP4 video
/// pieces, so only the list of pieces is rewritten. StreamProxy serves the result.
///
/// Handles on-demand (static) streams with one period, in MP4, with the pieces listed in any of
/// the three DASH ways: a SegmentTemplate (numbered, or with a SegmentTimeline), a SegmentList,
/// or a SegmentBase (one file whose "sidx" index gives the byte ranges). Live streams, several
/// periods, encrypted (DRM) streams and WebM aren't playable and throw DashError.
///
/// Kept to plain Foundation and older Swift syntax so it can be checked on a Mac without Xcode.
struct DashError: Error, CustomStringConvertible {
    let description: String
    init(_ s: String) { description = s }
}

final class DashManifest {
    enum Kind { case video, audio }

    struct Piece {
        let url: URL
        let range: String?     // HLS byte range "length@offset", or nil for the whole file
        let duration: Double   // seconds
    }

    enum Pieces {
        /// Every piece is known from the manifest.
        case listed(initURL: URL?, initRange: String?, pieces: [Piece])
        /// One file; its "sidx" index (at indexRange) lists the pieces. Needs those bytes fetched.
        case indexed(url: URL, initRange: String, indexStart: Int, indexEnd: Int)
    }

    struct Track {
        let key: String        // "v0", "a1": names the track in playlist links
        let kind: Kind
        let group: Int         // which AdaptationSet it came from
        let bandwidth: Int
        let width: Int
        let height: Int
        let frameRate: Double
        let codecs: String?
        let lang: String?
        let isMain: Bool
        let pieces: Pieces
    }

    let tracks: [Track]
    let duration: Double

    init(tracks: [Track], duration: Double) {
        self.tracks = tracks
        self.duration = duration
    }
}

enum DashToHLS {

    // MARK: Reading the manifest

    static func parse(_ data: Data, url: URL) throws -> DashManifest {
        let tree = XTree()
        let parser = XMLParser(data: data)
        parser.delegate = tree
        guard parser.parse(), let mpd = tree.root, mpd.name == "MPD" else { throw DashError("not a DASH manifest") }
        if (mpd["type"] ?? "static") != "static" { throw DashError("live stream") }
        let periods = mpd.all("Period")
        guard periods.count == 1, let period = periods.first else {
            throw DashError(periods.isEmpty ? "no period" : "\(periods.count) periods")
        }
        let total = period["duration"].flatMap(isoSeconds)
            ?? mpd["mediaPresentationDuration"].flatMap(isoSeconds).map { $0 - (period["start"].flatMap(isoSeconds) ?? 0) }
            ?? 0
        let mpdBase = resolveBase(url, mpd)
        let periodBase = resolveBase(mpdBase, period)

        var tracks: [DashManifest.Track] = []
        var drm = false
        var videoN = 0, audioN = 0
        for (gi, set) in period.all("AdaptationSet").enumerated() {
            let setBase = resolveBase(periodBase, set)
            let setProtected = !set.all("ContentProtection").isEmpty
            for rep in set.all("Representation") {
                if setProtected || !rep.all("ContentProtection").isEmpty { drm = true; continue }
                let mime = (rep["mimeType"] ?? set["mimeType"] ?? "").lowercased()
                let codecs = rep["codecs"] ?? set["codecs"]
                let kind = contentKind(set["contentType"], mime: mime, codecs: codecs)
                guard let k = kind else { continue }
                if !mime.isEmpty && !mime.contains("mp4") { continue }   // WebM, text, images
                if let c = codecs, !codecOK(c, kind: k) { continue }
                let id = rep["id"] ?? ""
                let bw = Int(rep["bandwidth"] ?? "") ?? 0
                let base = resolveBase(setBase, rep)
                let pieces = try piecesFor(levels: [period, set, rep], base: base, id: id, bandwidth: bw, total: total)
                let key: String
                if k == .video { key = "v\(videoN)"; videoN += 1 } else { key = "a\(audioN)"; audioN += 1 }
                let isMain = (set.all("Role") + rep.all("Role")).contains { $0["value"] == "main" }
                tracks.append(DashManifest.Track(
                    key: key, kind: k, group: gi, bandwidth: bw,
                    width: Int(rep["width"] ?? set["width"] ?? "") ?? 0,
                    height: Int(rep["height"] ?? set["height"] ?? "") ?? 0,
                    frameRate: frameRate(rep["frameRate"] ?? set["frameRate"]),
                    codecs: codecs, lang: rep["lang"] ?? set["lang"], isMain: isMain, pieces: pieces))
            }
        }
        if tracks.isEmpty { throw DashError(drm ? "encrypted (DRM)" : "no MP4 video or audio Apple can play") }
        return DashManifest(tracks: tracks, duration: total)
    }

    private static func contentKind(_ contentType: String?, mime: String, codecs: String?) -> DashManifest.Kind? {
        let ct = contentType ?? (mime.hasPrefix("video") ? "video" : mime.hasPrefix("audio") ? "audio" : "")
        if ct == "video" { return .video }
        if ct == "audio" { return .audio }
        let c = (codecs ?? "").lowercased()
        if ["avc", "hvc", "hev", "dvh"].contains(where: { c.hasPrefix($0) }) { return .video }
        if ["mp4a", "ac-3", "ec-3"].contains(where: { c.hasPrefix($0) }) { return .audio }
        return nil
    }

    /// Codecs Apple's player plays from HLS fragmented MP4 (VP9, AV1, Opus and the like are left out).
    private static func codecOK(_ codecs: String, kind: DashManifest.Kind) -> Bool {
        // HEVC/Dolby Vision only as hvc1/dvh1: Apple's HLS refuses the hev1/dvhe forms.
        let ok = ["avc1", "avc3", "hvc1", "dvh1", "mp4a", "ac-3", "ec-3"]
        return codecs.lowercased().split(separator: ",").allSatisfy { c in
            ok.contains { c.trimmingCharacters(in: .whitespaces).hasPrefix($0) }
        }
    }

    /// The pieces of one Representation. SegmentTemplate/List/Base may sit on the Period, the
    /// AdaptationSet or the Representation; the closest one wins, and its attributes are merged
    /// with the same element on the levels above it.
    private static func piecesFor(levels: [XNode], base: URL, id: String, bandwidth: Int, total: Double) throws -> DashManifest.Pieces {
        var type = ""
        for l in levels {
            for t in ["SegmentTemplate", "SegmentList", "SegmentBase"] where l.first(t) != nil { type = t }
        }
        let nodes = levels.compactMap { $0.first(type) }
        var a: [String: String] = [:]
        for n in nodes { for (k, v) in n.attrs { a[k] = v } }
        let timeline = nodes.reversed().compactMap { $0.first("SegmentTimeline") }.first
        let initNode = nodes.reversed().compactMap { $0.first("Initialization") }.first
        let ts = Double(a["timescale"] ?? "") ?? 1
        let pto = Int64(a["presentationTimeOffset"] ?? "") ?? 0
        let startNumber = Int(a["startNumber"] ?? "") ?? 1

        switch type {
        case "SegmentTemplate":
            guard let media = a["media"] else { throw DashError("template without media") }
            var initURL: URL?
            if let i = a["initialization"] {
                initURL = URL(string: fill(i, id: id, number: 0, time: 0, bandwidth: bandwidth), relativeTo: base)?.absoluteURL
            } else if let s = initNode?["sourceURL"] {
                initURL = URL(string: s, relativeTo: base)?.absoluteURL
            }
            var pieces: [DashManifest.Piece] = []
            func add(_ number: Int, _ time: Int64, _ d: Int64) throws {
                guard let u = URL(string: fill(media, id: id, number: number, time: time, bandwidth: bandwidth), relativeTo: base)?.absoluteURL
                else { throw DashError("bad piece link") }
                pieces.append(DashManifest.Piece(url: u, range: nil, duration: Double(d) / ts))
            }
            if let tl = timeline {
                let ss = tl.all("S")
                let end = pto + Int64(total * ts)
                var t: Int64 = 0
                var number = startNumber
                for (i, s) in ss.enumerated() {
                    if let st = s["t"].flatMap({ Int64($0) }) { t = st }
                    guard let d = s["d"].flatMap({ Int64($0) }), d > 0 else { throw DashError("timeline without durations") }
                    var r = Int(s["r"] ?? "") ?? 0
                    if r < 0 {
                        let until = i + 1 < ss.count ? (ss[i + 1]["t"].flatMap { Int64($0) } ?? end) : end
                        r = max(0, Int((Double(until - t) / Double(d)).rounded(.up)) - 1)
                    }
                    if pieces.count + r > 200_000 { throw DashError("too many pieces") }
                    for _ in 0...r {
                        try add(number, t, d)
                        t += d
                        number += 1
                    }
                }
            } else {
                guard let d = Int64(a["duration"] ?? ""), d > 0, total > 0 else { throw DashError("template without timing") }
                let all = Int64(total * ts)
                let count = Int((Double(all) / Double(d)).rounded(.up))
                if count > 200_000 { throw DashError("too many pieces") }
                for k in 0..<count {
                    let start = Int64(k) * d
                    try add(startNumber + k, pto + start, min(d, all - start))
                }
            }
            if pieces.isEmpty { throw DashError("no pieces") }
            return .listed(initURL: initURL, initRange: nil, pieces: pieces)

        case "SegmentList":
            let urls = nodes.reversed().map { $0.all("SegmentURL") }.first { !$0.isEmpty } ?? []
            var durations: [Double] = []
            if let tl = timeline {
                for s in tl.all("S") {
                    let d = Double(s["d"] ?? "") ?? 0
                    for _ in 0...max(0, Int(s["r"] ?? "") ?? 0) { durations.append(d / ts) }
                }
            }
            let each = (Double(a["duration"] ?? "") ?? 0) / ts
            var pieces: [DashManifest.Piece] = []
            for (i, su) in urls.enumerated() {
                guard let u = su["media"].flatMap({ URL(string: $0, relativeTo: base)?.absoluteURL }) ?? Optional(base) else { continue }
                let d = i < durations.count ? durations[i] : each
                pieces.append(DashManifest.Piece(url: u, range: su["mediaRange"].flatMap(hlsRange), duration: d))
            }
            if pieces.isEmpty || pieces.contains(where: { $0.duration <= 0 }) { throw DashError("list without pieces or timing") }
            let initURL = initNode.map { n in n["sourceURL"].flatMap { URL(string: $0, relativeTo: base)?.absoluteURL } ?? base }
            return .listed(initURL: initURL, initRange: initNode?["range"].flatMap(hlsRange), pieces: pieces)

        case "SegmentBase":
            guard let ir = a["indexRange"], let r = byteRange(ir) else { throw DashError("one file without an index") }
            let initRange = initNode?["range"].flatMap(hlsRange) ?? "\(r.0)@0"
            return .indexed(url: base, initRange: initRange, indexStart: r.0, indexEnd: r.1)

        default:
            throw DashError("no piece list")
        }
    }

    /// The pieces of a one-file track, from its "sidx" index box ([data] = the bytes at indexStart...).
    static func indexedPieces(url: URL, data: Data, indexStart: Int) throws -> [DashManifest.Piece] {
        let b = [UInt8](data)
        func u32(_ p: Int) -> UInt64 { UInt64(b[p]) << 24 | UInt64(b[p + 1]) << 16 | UInt64(b[p + 2]) << 8 | UInt64(b[p + 3]) }
        func u64(_ p: Int) -> UInt64 { u32(p) << 32 | u32(p + 4) }
        // Some manifests are a byte or two off: start where "sidx" actually appears.
        var pos = 0
        if b.count >= 8, String(bytes: b[4..<8], encoding: .ascii) != "sidx" {
            for i in 0..<min(b.count - 8, 64) where b[i + 4] == 0x73 && b[i + 5] == 0x69 && b[i + 6] == 0x64 && b[i + 7] == 0x78 {
                pos = i
                break
            }
        }
        while pos + 8 <= b.count {
            var size = Int(u32(pos))
            let type = String(bytes: b[(pos + 4)..<(pos + 8)], encoding: .ascii) ?? ""
            var header = 8
            if size == 1, pos + 16 <= b.count { size = Int(u64(pos + 8)); header = 16 }
            if size < header { break }
            if type != "sidx" { pos += size; continue }
            var p = pos + header
            guard p + 12 <= b.count else { break }
            let version = b[p]
            p += 4 + 4                              // version, flags, reference_ID
            let timescale = Double(u32(p)); p += 4
            let firstOffset: UInt64
            if version == 0 { firstOffset = u32(p + 4); p += 8 } else { firstOffset = u64(p + 8); p += 16 }
            p += 2                                  // reserved
            guard p + 2 <= b.count, timescale > 0 else { break }
            let count = Int(b[p]) << 8 | Int(b[p + 1]); p += 2
            guard p + count * 12 <= b.count else { throw DashError("index cut short") }
            var offset = indexStart + pos + size + Int(firstOffset)
            var pieces: [DashManifest.Piece] = []
            for _ in 0..<count {
                let ref = u32(p)
                if ref >> 31 == 1 { throw DashError("nested index") }
                let length = Int(ref & 0x7fff_ffff)
                let d = Double(u32(p + 4)) / timescale
                pieces.append(DashManifest.Piece(url: url, range: "\(length)@\(offset)", duration: d))
                offset += length
                p += 12
            }
            if pieces.isEmpty { throw DashError("empty index") }
            return pieces
        }
        throw DashError("no index box")
    }

    // MARK: Writing HLS

    /// The HLS master playlist: one variant per video quality (up to [maxHeight] when that leaves
    /// any), with one audio track per language. [link] gives a track's playlist address.
    static func master(_ m: DashManifest, maxHeight: Int, link: (String) -> String) -> String {
        var videos = m.tracks.filter { $0.kind == .video }.sorted { $0.bandwidth > $1.bandwidth }
        if maxHeight > 0 {
            let fit = videos.filter { $0.height <= maxHeight }
            videos = fit.isEmpty ? Array(videos.suffix(1)) : fit
        }
        // One audio codec family (mixing them in one group confuses players); AAC first: every device has it.
        var audios = m.tracks.filter { $0.kind == .audio }
        let fam: (DashManifest.Track) -> String = { String(($0.codecs ?? "mp4a").lowercased().prefix(4)) }
        if let pick = ["mp4a", "ec-3", "ac-3"].first(where: { f in audios.contains { fam($0) == f } }) {
            audios = audios.filter { fam($0) == pick }
        }
        // The best one in each AdaptationSet (normally one set per language).
        var best: [Int: DashManifest.Track] = [:]
        for t in audios where (best[t.group]?.bandwidth ?? -1) < t.bandwidth { best[t.group] = t }
        audios = audios.filter { best[$0.group]?.key == $0.key }

        var out = ["#EXTM3U", "#EXT-X-VERSION:7", "#EXT-X-INDEPENDENT-SEGMENTS"]
        if videos.isEmpty {
            for a in audios.sorted(by: { $0.bandwidth > $1.bandwidth }) {
                var attrs = ["BANDWIDTH=\(max(a.bandwidth, 1))"]
                if let c = a.codecs { attrs.append("CODECS=\"\(c)\"") }
                out.append("#EXT-X-STREAM-INF:" + attrs.joined(separator: ","))
                out.append(link(a.key))
            }
            return out.joined(separator: "\n") + "\n"
        }
        let defaultAudio = audios.first { $0.isMain } ?? audios.first { ($0.lang ?? "").lowercased().hasPrefix("en") } ?? audios.first
        var names = Set<String>()
        for a in audios {
            var name = a.lang.map { Locale.current.localizedString(forLanguageCode: $0) ?? $0 } ?? "Audio"
            if names.contains(name) { name += " \(a.key)" }
            names.insert(name)
            var attrs = ["TYPE=AUDIO", "GROUP-ID=\"aud\"", "NAME=\"\(name)\""]
            if let l = a.lang { attrs.append("LANGUAGE=\"\(l)\"") }
            attrs.append("DEFAULT=\(a.key == defaultAudio?.key ? "YES" : "NO")")
            attrs.append("AUTOSELECT=YES")
            attrs.append("URI=\"\(link(a.key))\"")
            out.append("#EXT-X-MEDIA:" + attrs.joined(separator: ","))
        }
        let audioBW = audios.map { $0.bandwidth }.max() ?? 0
        let audioCodecs = audios.first?.codecs
        for v in videos {
            var attrs = ["BANDWIDTH=\(max(v.bandwidth + audioBW, 1))"]
            if let vc = v.codecs, audios.isEmpty || audioCodecs != nil {
                attrs.append("CODECS=\"\([vc, audioCodecs].compactMap { $0 }.joined(separator: ","))\"")
            }
            if v.width > 0 && v.height > 0 { attrs.append("RESOLUTION=\(v.width)x\(v.height)") }
            if v.frameRate > 0 { attrs.append(String(format: "FRAME-RATE=%.3f", v.frameRate)) }
            if !audios.isEmpty { attrs.append("AUDIO=\"aud\"") }
            out.append("#EXT-X-STREAM-INF:" + attrs.joined(separator: ","))
            out.append(link(v.key))
        }
        return out.joined(separator: "\n") + "\n"
    }

    /// One track's HLS playlist. [piece] gives the address a piece (or the init part) is fetched from.
    static func media(initURL: URL?, initRange: String?, pieces: [DashManifest.Piece], piece: (URL) -> String) -> String {
        let target = Int((pieces.map { $0.duration }.max() ?? 1).rounded(.up))
        var out = ["#EXTM3U", "#EXT-X-VERSION:7", "#EXT-X-TARGETDURATION:\(max(target, 1))",
                   "#EXT-X-MEDIA-SEQUENCE:0", "#EXT-X-PLAYLIST-TYPE:VOD", "#EXT-X-INDEPENDENT-SEGMENTS"]
        if let u = initURL {
            out.append("#EXT-X-MAP:URI=\"\(piece(u))\"" + (initRange.map { ",BYTERANGE=\"\($0)\"" } ?? ""))
        }
        for p in pieces {
            out.append(String(format: "#EXTINF:%.3f,", p.duration))
            if let r = p.range { out.append("#EXT-X-BYTERANGE:\(r)") }
            out.append(piece(p.url))
        }
        out.append("#EXT-X-ENDLIST")
        return out.joined(separator: "\n") + "\n"
    }

    // MARK: Small helpers

    /// "$RepresentationID$", "$Number%05d$", "$Time$", "$Bandwidth$" and "$$" in a template.
    static func fill(_ t: String, id: String, number: Int, time: Int64, bandwidth: Int) -> String {
        var out = ""
        var i = t.startIndex
        while i < t.endIndex {
            let c = t[i]
            let after = t.index(after: i)
            guard c == "$", let j = t[after...].firstIndex(of: "$") else { out.append(c); i = after; continue }
            let tag = String(t[after..<j])
            let parts = tag.split(separator: "%", maxSplits: 1).map(String.init)
            let width = parts.count > 1 ? Int(parts[1].trimmingCharacters(in: CharacterSet(charactersIn: "0d"))) ?? 0 : 0
            func pad(_ n: Int64) -> String {
                let s = String(n)
                return s.count < width ? String(repeating: "0", count: width - s.count) + s : s
            }
            switch parts.first ?? "" {
            case "": out += "$"
            case "RepresentationID": out += id
            case "Number": out += pad(Int64(number))
            case "Time": out += pad(time)
            case "Bandwidth": out += pad(Int64(bandwidth))
            default: out += "$" + tag + "$"
            }
            i = t.index(after: j)
        }
        return out
    }

    /// ISO 8601 durations as DASH writes them ("PT1H2M3.5S", "P0DT10M0S"), in seconds.
    static func isoSeconds(_ s: String) -> Double? {
        guard s.hasPrefix("P") else { return nil }
        var total = 0.0, num = "", inTime = false
        for c in s.dropFirst() {
            if c == "T" { inTime = true; continue }
            if c.isNumber || c == "." { num.append(c); continue }
            guard let v = Double(num) else { return nil }
            num = ""
            switch (c, inTime) {
            case ("Y", false): total += v * 365 * 86400
            case ("M", false): total += v * 30 * 86400
            case ("W", false): total += v * 7 * 86400
            case ("D", false): total += v * 86400
            case ("H", true): total += v * 3600
            case ("M", true): total += v * 60
            case ("S", true): total += v
            default: return nil
            }
        }
        return total
    }

    private static func frameRate(_ s: String?) -> Double {
        guard let s = s else { return 0 }
        let p = s.split(separator: "/").compactMap { Double($0) }
        if p.count == 2 && p[1] > 0 { return p[0] / p[1] }
        return p.first ?? 0
    }

    /// "start-end" → (start, end).
    private static func byteRange(_ s: String) -> (Int, Int)? {
        let p = s.split(separator: "-").compactMap { Int($0.trimmingCharacters(in: .whitespaces)) }
        return p.count == 2 && p[1] >= p[0] ? (p[0], p[1]) : nil
    }

    /// DASH "start-end" → HLS "length@start".
    private static func hlsRange(_ s: String) -> String? {
        byteRange(s).map { "\($0.1 - $0.0 + 1)@\($0.0)" }
    }

    private static func resolveBase(_ base: URL, _ node: XNode) -> URL {
        guard let b = node.first("BaseURL")?.text.trimmingCharacters(in: .whitespacesAndNewlines), !b.isEmpty,
              let u = URL(string: b, relativeTo: base)?.absoluteURL else { return base }
        return u
    }
}

/// A small XML tree (element names without namespace prefixes).
final class XNode {
    let name: String
    let attrs: [String: String]
    var children: [XNode] = []
    var text = ""
    init(name: String, attrs: [String: String]) { self.name = name; self.attrs = attrs }
    subscript(_ a: String) -> String? { attrs[a] }
    func all(_ n: String) -> [XNode] { children.filter { $0.name == n } }
    func first(_ n: String) -> XNode? { children.first { $0.name == n } }
}

final class XTree: NSObject, XMLParserDelegate {
    private(set) var root: XNode?
    private var stack: [XNode] = []

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        let local = elementName.split(separator: ":").last.map(String.init) ?? elementName
        let n = XNode(name: local, attrs: attributeDict)
        if let top = stack.last { top.children.append(n) } else { root = n }
        stack.append(n)
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        _ = stack.popLast()
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        stack.last?.text += string
    }
}
